package br.naldo.mesatela;

import android.os.IBinder;
import android.os.Process;
import android.os.RemoteException;
import android.os.SystemClock;
import android.system.ErrnoException;
import android.system.Os;
import android.system.OsConstants;
import android.system.StructPollfd;
import android.view.InputDevice;
import android.view.InputEvent;
import android.view.MotionEvent;

import java.io.FileDescriptor;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * Roda no processo do Shizuku. Lê a mesa com exclusividade e injeta a caneta corrigida.
 * Se este processo morrer, o Linux solta a mesa sozinho e ela volta a funcionar como antes.
 */
final class PenReader implements PenEngine.Sink {
    private static final int EVIOCGRAB = 0x40044590;

    private final GeteventParser.Pen pen;
    private final IPenCallback cb;
    private final FileDescriptor fd;
    private final PenEngine engine;
    private final PenGate gate;
    private final int deviceId;
    private final Object inputManager;
    private final Method inject;
    private final Thread thread;
    private final IBinder.DeathRecipient ownerDied = this::close;

    private volatile boolean running = true;
    private volatile float[] map;
    private volatile String error;
    private long downTime, lastCursor;
    private int checks = 20;
    private float lastX = -1, lastY = -1;

    PenReader(GeteventParser.Pen pen, IPenCallback cb) throws Exception {
        this.pen = pen;
        this.cb = cb;
        gate = new PenGate(this, (x, y) -> {
            try { cb.onTap(x, y); } catch (RemoteException ignored) { }
        });
        engine = new PenEngine(pen, gate);
        if (android.os.Build.VERSION.SDK_INT >= 28) {
            try { org.lsposed.hiddenapibypass.HiddenApiBypass.addHiddenApiExemptions("L"); }
            catch (Throwable ignored) { }
        }
        Class<?> im;
        try { im = Class.forName("android.hardware.input.InputManagerGlobal"); }
        catch (ClassNotFoundException e) { im = Class.forName("android.hardware.input.InputManager"); }
        inputManager = im.getMethod("getInstance").invoke(null);
        inject = im.getMethod("injectInputEvent", InputEvent.class, int.class);
        deviceId = findDevice();
        // Só leitura: o SELinux proíbe o shell de abrir a entrada para escrita, e EVIOCGRAB não exige.
        fd = Os.open(pen.path, OsConstants.O_RDONLY, 0);
        try {
            grab();
            cb.asBinder().linkToDeath(ownerDied, 0);
        } catch (Exception e) {
            Os.close(fd);
            throw e;
        }
        thread = new Thread(this::loop, "caneta");
        thread.start();
    }

    private int findDevice() {
        for (int id : InputDevice.getDeviceIds()) {
            InputDevice d = InputDevice.getDevice(id);
            if (d != null && d.getName().equals(pen.name)
                    && (d.getSources() & InputDevice.SOURCE_CLASS_POINTER) != 0) return id;
        }
        return -1;
    }

    /**
     * Impede o Android de receber também os eventos sem correção.
     * ioctlInt passa um ponteiro, e o kernel só confere se ele não é nulo.
     */
    private void grab() throws Exception {
        for (Method m : Os.class.getDeclaredMethods()) {
            if (!m.getName().equals("ioctlInt")) continue;
            m.setAccessible(true);
            Class<?>[] t = m.getParameterTypes();
            try {
                if (t.length == 2) m.invoke(null, fd, EVIOCGRAB);
                else m.invoke(null, fd, EVIOCGRAB, t[2].getConstructor(int.class).newInstance(1));
                return;
            } catch (InvocationTargetException e) {
                Throwable c = e.getCause();
                throw c instanceof Exception ? (Exception) c : e;
            }
        }
        throw new Exception("este Android não permite controlar a mesa (ioctl)");
    }

    void setMap(float[] m) { map = m; gate.ready = true; }

    void setCalibrating(boolean on) { gate.calibrating = on; }

    void close() { running = false; }

    /** Espera a mesa ser solta, para dar para religar em seguida. */
    void closeAndWait() {
        close();
        try { thread.join(1000); } catch (InterruptedException ignored) { }
    }

    private void loop() {
        Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_DISPLAY);
        // struct input_event: 16 bytes em 32 bits, 24 em 64 bits.
        int time = Process.is64Bit() ? 16 : 8, size = time + 8;
        ByteBuffer buf = ByteBuffer.allocate(size * 64).order(ByteOrder.nativeOrder());
        StructPollfd poll = new StructPollfd();
        poll.fd = fd;
        poll.events = (short) OsConstants.POLLIN;
        String reason = "";
        try {
            while (running) {
                poll.revents = 0;
                try { if (Os.poll(new StructPollfd[]{poll}, 250) == 0) continue; }
                catch (ErrnoException e) {
                    if (e.errno == OsConstants.EINTR) continue;
                    throw e;
                }
                if ((poll.revents & OsConstants.POLLIN) == 0) { reason = "Mesa desconectada."; break; }
                buf.clear();
                int n = Os.read(fd, buf.array(), 0, buf.capacity());
                if (n <= 0) { reason = "Mesa desconectada."; break; }
                for (int o = 0; o + size <= n; o += size)
                    engine.feed(buf.getShort(o + time) & 0xffff, buf.getShort(o + time + 2) & 0xffff,
                            buf.getInt(o + time + 4));
                if (error != null) { reason = error; break; }
            }
        } catch (ErrnoException e) {
            reason = e.errno == OsConstants.ENODEV ? "Mesa desconectada." : "Erro ao ler a mesa: " + e.getMessage();
        } catch (Throwable t) {
            reason = "Erro ao ler a mesa: " + t;
        }
        running = false;
        engine.release();
        try { Os.close(fd); } catch (ErrnoException ignored) { }
        try {
            cb.asBinder().unlinkToDeath(ownerDied, 0);
            cb.onStopped(reason);
        } catch (Exception ignored) { /* o app já fechou */ }
    }

    @Override public void motion(int action, int rx, int ry, float pressure, boolean eraser, int buttons) {
        float[] m = map;
        if (m == null) return;
        float x = clamp(m[0] * rx + m[1] * ry + m[2], m[6] - 1), y = clamp(m[3] * rx + m[4] * ry + m[5], m[7] - 1);
        long now = SystemClock.uptimeMillis();
        if (action == PenEngine.DOWN) downTime = now;

        MotionEvent.PointerProperties pp = new MotionEvent.PointerProperties();
        pp.id = 0;
        pp.toolType = eraser ? MotionEvent.TOOL_TYPE_ERASER : MotionEvent.TOOL_TYPE_STYLUS;
        MotionEvent.PointerCoords pc = new MotionEvent.PointerCoords();
        pc.x = x;
        pc.y = y;
        pc.pressure = pressure;
        pc.size = pressure;
        boolean touching = action <= PenEngine.CANCEL;
        MotionEvent e = MotionEvent.obtain(touching ? downTime : now, now, action, 1,
                new MotionEvent.PointerProperties[]{pp}, new MotionEvent.PointerCoords[]{pc},
                0, buttons, 1, 1, deviceId, 0,
                InputDevice.SOURCE_STYLUS | InputDevice.SOURCE_TOUCHSCREEN, 0);
        try {
            // No modo assíncrono o Android 10 descarta sem avisar quando falta permissão.
            // Os primeiros eventos esperam a resposta (modo 1), para o erro aparecer.
            Object ok = inject.invoke(inputManager, e, checks > 0 ? 1 : 0);
            if (checks > 0) checks = Boolean.TRUE.equals(ok) ? 0 : checks - 1;
        } catch (InvocationTargetException t) {
            error = t.getCause() instanceof SecurityException ? ScreenControl.MIUI_HINT
                    : "O sistema recusou a caneta: " + t.getCause();
        } catch (Exception t) {
            error = "O sistema recusou a caneta: " + t;
        } finally {
            e.recycle();
        }
        boolean visible = action != PenEngine.HOVER_EXIT && action != PenEngine.CANCEL;
        boolean frequent = action == PenEngine.MOVE || action == PenEngine.HOVER_MOVE;
        if (frequent && (now - lastCursor < 8 || (x == lastX && y == lastY))) return;
        lastCursor = now;
        lastX = x;
        lastY = y;
        try { cb.onCursor(x, y, visible, action == PenEngine.DOWN || action == PenEngine.MOVE); }
        catch (RemoteException ignored) { }
    }

    private static float clamp(float v, float max) { return Math.max(0, Math.min(max, v)); }
}
