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
import android.view.KeyEvent;
import android.view.MotionEvent;

import java.io.FileDescriptor;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Roda no processo do Shizuku. Lê a mesa com exclusividade e injeta a caneta corrigida.
 * Se este processo morrer, o Linux solta a mesa sozinho e ela volta a funcionar como antes.
 */
final class PenReader implements PenEngine.Sink {
    /** Item do mapa de botões que liga o arrastar com a caneta no ar. */
    static final String AIR = "air=";
    private static final int EVIOCGRAB = 0x40044590;

    private final GeteventParser.Pen pen;
    private final IPenCallback cb;
    private final FileDescriptor fd;
    private final List<String> padPaths;
    private final PenEngine engine;
    private final PenGate gate;
    private final int deviceId, touchId;
    private final Object inputManager;
    private final Method inject;
    private final Thread thread;
    private final IBinder.DeathRecipient ownerDied = this::close;

    private volatile boolean running = true;
    private volatile float[] map;
    private volatile String error;

    // ---- botões: tudo abaixo só é usado na thread de leitura, menos "wanted" ----
    private static final class Config {
        final Map<String, Choice> actions = new HashMap<>();
        boolean detecting, inAir;
        boolean on() { return detecting || !actions.isEmpty(); }
        /** Os botões da caneta chegam junto com ela; só os outros exigem as entradas extras. */
        boolean needsPads() {
            if (detecting) return true;
            for (String id : actions.keySet()) {
                int[] k = Buttons.keys(id);
                if (k == null || k.length != 1 || !Buttons.isPenSide(k[0])) return true;
            }
            return false;
        }
    }
    private volatile Config wanted = new Config();
    private Config config = wanted;
    private final List<FileDescriptor> pads = new ArrayList<>();
    private final Buttons buttons = new Buttons(this::button);
    private final Actions actions = new Actions(new Fingers(this::touch));
    /** O que cada botão apertado está fazendo, para soltar a mesma coisa mesmo se a escolha mudar. */
    private final Map<String, Choice> pressed = new HashMap<>();
    /** Ctrl, Shift e afins presos por botão; a caneta também os informa aos apps. */
    private final Map<String, Integer> heldMeta = new HashMap<>();
    private int keyMeta;
    private long fingersDown;
    private float penX, penY;
    /** Sem travar na borda da tela: ao arrastar, a mesa inteira vale, até a parte que não desenha. */
    private float freeX, freeY;
    private int rawX, rawY;
    private boolean penNear, penTouching;
    private long downTime, lastCursor;
    private int checks = 20;
    private float lastX = -1, lastY = -1;

    PenReader(GeteventParser.Pen pen, List<String> padPaths, IPenCallback cb) throws Exception {
        this.pen = pen;
        this.cb = cb;
        this.padPaths = padPaths;
        gate = new PenGate(this, (x, y) -> {
            try { cb.onTap(x, y); } catch (RemoteException ignored) { }
        });
        engine = new PenEngine(pen, this::fromPen);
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
        touchId = findTouchscreen();
        // Só leitura: o SELinux proíbe o shell de abrir a entrada para escrita, e EVIOCGRAB não exige.
        fd = Os.open(pen.path, OsConstants.O_RDONLY, 0);
        try {
            grab(fd);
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

    /** A tela do próprio celular, de onde os gestos vão parecer vir. */
    private int findTouchscreen() {
        for (int id : InputDevice.getDeviceIds()) {
            InputDevice d = InputDevice.getDevice(id);
            if (d != null && !d.getName().equals(pen.name)
                    && d.supportsSource(InputDevice.SOURCE_TOUCHSCREEN)) return id;
        }
        return 0;
    }

    /**
     * Impede o Android de receber também os eventos sem correção.
     * ioctlInt passa um ponteiro, e o kernel só confere se ele não é nulo.
     */
    private static void grab(FileDescriptor fd) throws Exception {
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

    void setButtons(String map, boolean detecting) {
        Config c = new Config();
        c.detecting = detecting;
        for (String part : map.split(";")) {
            int eq = part.lastIndexOf('=');
            if (eq <= 0) continue;
            if (part.startsWith(AIR)) { c.inAir = true; continue; }
            Choice a = Choice.parse(part.substring(eq + 1));
            if (!a.isDefault()) c.actions.put(part.substring(0, eq), a);
        }
        wanted = c;
    }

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
        String reason = "";
        try {
            while (running) {
                if (config != wanted) applyConfig();
                boolean lively = buttons.waiting() || actions.busy();
                StructPollfd[] polls = new StructPollfd[1 + pads.size()];
                for (int i = 0; i < polls.length; i++) {
                    polls[i] = new StructPollfd();
                    polls[i].fd = i == 0 ? fd : pads.get(i - 1);
                    polls[i].events = (short) OsConstants.POLLIN;
                }
                int ready;
                try { ready = Os.poll(polls, lively ? 8 : 250); }
                catch (ErrnoException e) {
                    if (e.errno == OsConstants.EINTR) continue;
                    throw e;
                }
                // Botões antes da caneta: apertar e arrastar já começa valendo.
                for (int i = 1; ready > 0 && i < polls.length; i++) {
                    if (polls[i].revents == 0) continue;
                    if (!readPad(polls[i], buf, time, size)) dropPad(polls[i].fd);
                }
                if (ready > 0 && polls[0].revents != 0) {
                    if ((polls[0].revents & OsConstants.POLLIN) == 0) { reason = "Mesa desconectada."; break; }
                    buf.clear();
                    int n = Os.read(fd, buf.array(), 0, buf.capacity());
                    if (n <= 0) { reason = "Mesa desconectada."; break; }
                    long now = SystemClock.uptimeMillis();
                    for (int o = 0; o + size <= n; o += size) {
                        int type = buf.getShort(o + time) & 0xffff, code = buf.getShort(o + time + 2) & 0xffff;
                        int value = buf.getInt(o + time + 4);
                        if (config.on()) buttons.feed(type, code, value, now);
                        engine.feed(type, code, value);
                    }
                }
                long now = SystemClock.uptimeMillis();
                buttons.tick(now);
                actions.tick(now);
                if (!actions.busy()) gate.blocked = false;
                if (error != null) { reason = error; break; }
            }
        } catch (ErrnoException e) {
            reason = e.errno == OsConstants.ENODEV ? "Mesa desconectada." : "Erro ao ler a mesa: " + e.getMessage();
        } catch (Throwable t) {
            reason = "Erro ao ler a mesa: " + t;
        }
        running = false;
        buttons.clear();
        actions.cancel();
        gate.blocked = false;
        engine.release();
        while (!pads.isEmpty()) dropPad(pads.get(0));
        try { Os.close(fd); } catch (ErrnoException ignored) { }
        try {
            cb.asBinder().unlinkToDeath(ownerDied, 0);
            cb.onStopped(reason);
        } catch (Exception ignored) { /* o app já fechou */ }
    }

    // ---------- botões ----------

    /** Só toma os botões do Android quando há algo para fazer com eles. */
    private void applyConfig() {
        Config next = wanted;
        if (next.detecting != config.detecting || next.on() != config.on()) {
            buttons.clear();
            actions.cancel();
            gate.blocked = false;
        }
        config = next;
        actions.inAir = next.inAir;
        int hide = 0;
        for (int i = 0; i < 2; i++)
            if (next.detecting || next.actions.containsKey("k" + (0x14b + i))) hide |= 32 << i;
        engine.hiddenButtons = hide;
        if (next.needsPads() && pads.isEmpty()) {
            for (String path : padPaths) {
                FileDescriptor f = null;
                try {
                    f = Os.open(path, OsConstants.O_RDONLY, 0);
                    grab(f);
                    pads.add(f);
                } catch (Exception e) {
                    // Sem esta entrada ainda dá para usar as outras.
                    if (f != null) try { Os.close(f); } catch (ErrnoException ignored) { }
                }
            }
        } else if (!next.needsPads()) while (!pads.isEmpty()) dropPad(pads.get(0));
    }

    private void dropPad(FileDescriptor f) {
        pads.remove(f);
        buttons.clear();
        try { Os.close(f); } catch (ErrnoException ignored) { }
    }

    private boolean readPad(StructPollfd p, ByteBuffer buf, int time, int size) {
        if ((p.revents & OsConstants.POLLIN) == 0) return false;
        try {
            buf.clear();
            int n = Os.read(p.fd, buf.array(), 0, buf.capacity());
            long now = SystemClock.uptimeMillis();
            for (int o = 0; o + size <= n; o += size) {
                int type = buf.getShort(o + time) & 0xffff, code = buf.getShort(o + time + 2) & 0xffff;
                if (type == 0 && code == 3) buttons.clear();
                else buttons.feed(type, code, buf.getInt(o + time + 4), now);
            }
            return n > 0;
        } catch (ErrnoException | java.io.InterruptedIOException e) { return false; }
    }

    private void button(String id, boolean down) {
        long now = SystemClock.uptimeMillis();
        if (config.detecting) {
            try { cb.onButton(id, down); } catch (RemoteException ignored) { }
            return;
        }
        if (!down) {
            Choice a = pressed.remove(id);
            if (a == null) return;
            if (a.isCanvas()) actions.release(id, now);
            else keys(id, a, false);
            return;
        }
        Choice a = config.actions.get(id);
        if (a == null) a = Choice.DEFAULT;
        pressed.put(id, a);
        if (!a.isCanvas()) { keys(id, a, true); return; }
        float[] m = map;
        if (m == null || gate.calibrating) return;
        actions.size(m[6], m[7]);
        // Tira a caneta de cena antes de os dedos entrarem.
        gate.blocked = true;
        if (penNear) gate.motion(PenEngine.HOVER_MOVE, rawX, rawY, 0, false, 0);
        actions.press(id, a.action, id.startsWith("r"), now);
        actions.pen(freeX, freeY, penNear, penTouching, now);
        actions.tick(now);
    }

    private int[] keysOf(String id, Choice c) {
        if (c.keys != null) return c.keys;
        switch (c.action) {
            case Actions.KEY_UNDO: return new int[]{KeyMap.CTRL, KeyMap.Z};
            case Actions.KEY_REDO: return new int[]{KeyMap.CTRL, KeyMap.SHIFT, KeyMap.Z};
            case Actions.BACK: return new int[]{158};
            case Actions.DEFAULT: return Buttons.keys(id); // repete o próprio atalho da mesa
            default: return null;
        }
    }

    /** Aperta ou solta as teclas de um botão. Elas ficam presas enquanto o botão estiver. */
    private void keys(String id, Choice choice, boolean down) {
        int[] k = keysOf(id, choice);
        if (k == null || k.length == 1 && Buttons.isPenSide(k[0])) return;
        int own = 0;
        for (int c : k) own |= KeyMap.meta(c);
        if (down) heldMeta.put(id, own); else heldMeta.remove(id);
        keyMeta = 0;
        for (int m : heldMeta.values()) keyMeta |= m;
        int meta = keyMeta | own;
        long now = SystemClock.uptimeMillis();
        // Modificadores entram primeiro e saem por último.
        for (int pass = 0; pass < 2; pass++) for (int c : k) {
            int code = KeyMap.android(c);
            if (code == 0 || KeyMap.isModifier(c) != (pass == (down ? 0 : 1))) continue;
            send(new KeyEvent(now, now, down ? KeyEvent.ACTION_DOWN : KeyEvent.ACTION_UP, code, 0,
                    meta, -1, c, 0, InputDevice.SOURCE_KEYBOARD));
        }
    }

    /** Dedos virtuais. */
    private void touch(int action, int index, float[] x, float[] y, int count) {
        long now = SystemClock.uptimeMillis();
        if (action == Fingers.DOWN) fingersDown = now;
        MotionEvent.PointerProperties[] pp = new MotionEvent.PointerProperties[count];
        MotionEvent.PointerCoords[] pc = new MotionEvent.PointerCoords[count];
        for (int i = 0; i < count; i++) {
            pp[i] = new MotionEvent.PointerProperties();
            pp[i].id = i;
            pp[i].toolType = MotionEvent.TOOL_TYPE_FINGER;
            pc[i] = new MotionEvent.PointerCoords();
            pc[i].x = x[i];
            pc[i].y = y[i];
            pc[i].pressure = 1;
            pc[i].size = .1f;
        }
        MotionEvent e = MotionEvent.obtain(fingersDown, now, action | index << MotionEvent.ACTION_POINTER_INDEX_SHIFT,
                count, pp, pc, 0, 0, 1, 1, touchId, 0, InputDevice.SOURCE_TOUCHSCREEN, 0);
        send(e);
        e.recycle();
    }

    private void send(InputEvent e) {
        try { inject.invoke(inputManager, e, 0); }
        catch (InvocationTargetException t) {
            error = t.getCause() instanceof SecurityException ? ScreenControl.MIUI_HINT
                    : "O sistema recusou o botão: " + t.getCause();
        } catch (Exception t) { error = "O sistema recusou o botão: " + t; }
    }

    // ---------- caneta ----------

    private void fromPen(int action, int rx, int ry, float pressure, boolean eraser, int side) {
        float[] m = map;
        rawX = rx;
        rawY = ry;
        penNear = action != PenEngine.HOVER_EXIT && action != PenEngine.CANCEL;
        penTouching = action == PenEngine.DOWN || action == PenEngine.MOVE;
        if (m != null) {
            freeX = m[0] * rx + m[1] * ry + m[2];
            freeY = m[3] * rx + m[4] * ry + m[5];
            penX = clamp(freeX, m[6] - 1);
            penY = clamp(freeY, m[7] - 1);
        }
        if (gate.blocked && m != null && !gate.calibrating) {
            long now = SystemClock.uptimeMillis();
            actions.pen(freeX, freeY, penNear, penTouching, now);
            showCursor(penX, penY, penNear, false, action == PenEngine.MOVE || action == PenEngine.HOVER_MOVE, now);
        }
        gate.motion(action, rx, ry, pressure, eraser, side);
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
                keyMeta, buttons, 1, 1, deviceId, 0,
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
        if (gate.blocked) return; // o cursor já foi atualizado
        showCursor(x, y, visible, action == PenEngine.DOWN || action == PenEngine.MOVE,
                action == PenEngine.MOVE || action == PenEngine.HOVER_MOVE, now);
    }

    private void showCursor(float x, float y, boolean visible, boolean down, boolean frequent, long now) {
        if (frequent && (now - lastCursor < 8 || (x == lastX && y == lastY))) return;
        lastCursor = now;
        lastX = x;
        lastY = y;
        try { cb.onCursor(x, y, visible, down); }
        catch (RemoteException ignored) { }
    }

    private static float clamp(float v, float max) { return Math.max(0, Math.min(max, v)); }
}
