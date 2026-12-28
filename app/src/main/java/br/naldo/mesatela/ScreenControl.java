package br.naldo.mesatela;

import android.Manifest;
import android.content.ComponentName;
import android.content.Context;
import android.content.ServiceConnection;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Point;
import android.os.IBinder;
import android.util.Log;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import rikka.shizuku.Shizuku;

/**
 * Muda a resolução. Dois caminhos:
 *  1. direto, quando o app já tem WRITE_SECURE_SETTINGS (não depende do Shizuku);
 *  2. pelo Shizuku, que também concede essa permissão para as próximas vezes.
 * apply() e reset() bloqueiam: chame fora da thread principal.
 */
final class ScreenControl {
    private static final String TAG = "TabletScale";
    private static final String DENSITY_BEFORE = "density_before";
    private static final String SIZE_BEFORE = "size_before", APPLIED = "applied";
    // O número do próprio usuário: com USER_CURRENT o sistema exigiria outra permissão.
    private static final int USER = android.os.Process.myUid() / 100000;
    static final String MIUI_HINT = "O sistema recusou. Em Xiaomi/Redmi, ligue \"Depuração USB "
            + "(configurações de segurança)\" nas Opções do desenvolvedor, "
            + "reinicie o Shizuku e tente de novo.";

    static final class ScreenException extends Exception {
        ScreenException(String m) { super(m); }
    }

    private final Context ctx;
    private final SharedPreferences prefs;
    private volatile IShell shell;

    ScreenControl(Context ctx, SharedPreferences prefs) {
        this.ctx = ctx;
        this.prefs = prefs;
    }

    // ---------- leitura ----------

    private static Object wm() throws Exception {
        return Class.forName("android.view.WindowManagerGlobal")
                .getMethod("getWindowManagerService").invoke(null);
    }

    private static Object call(String name, Class<?>[] types, Object... args) throws Exception {
        try {
            Method m = Class.forName("android.view.IWindowManager").getMethod(name, types);
            return m.invoke(wm(), args);
        } catch (InvocationTargetException e) {
            Throwable c = e.getCause();
            throw c instanceof Exception ? (Exception) c : e;
        }
    }

    private Point size(String method) {
        try {
            Point p = new Point();
            call(method, new Class<?>[]{int.class, Point.class}, 0, p);
            if (p.x > 0 && p.y > 0) return p;
        } catch (Exception e) {
            Log.w(TAG, method, e);
        }
        return null;
    }

    /** Tamanho real do painel, na orientação natural. */
    Point physical() {
        Point p = size("getInitialDisplaySize");
        if (p != null) return p;
        android.view.Display.Mode m = ctx.getSystemService(
                android.hardware.display.DisplayManager.class).getDisplay(0).getMode();
        return new Point(m.getPhysicalWidth(), m.getPhysicalHeight());
    }

    /** Tamanho em uso agora, na orientação natural. */
    Point current() {
        Point p = size("getBaseDisplaySize");
        if (p != null) return p;
        p = new Point();
        android.view.Display d = ctx.getSystemService(
                android.hardware.display.DisplayManager.class).getDisplay(0);
        d.getRealSize(p);
        int r = d.getRotation();
        return r == 1 || r == 3 ? new Point(p.y, p.x) : p;
    }

    /**
     * true só se a troca atual foi feita por este app. Alguns celulares já usam uma
     * resolução diferente do painel por escolha do usuário, e essa não é nossa para desfazer.
     */
    boolean isOurs() { return prefs.getBoolean(APPLIED, false) && !physical().equals(current()); }

    private int density(String method) {
        try {
            return (Integer) call(method, new Class<?>[]{int.class}, 0);
        } catch (Exception e) {
            Log.w(TAG, method, e);
            return 0;
        }
    }

    // ---------- acesso ----------

    boolean hasPermanentAccess() {
        return ctx.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS)
                == PackageManager.PERMISSION_GRANTED;
    }

    static boolean shizukuRunning() {
        try { return Shizuku.pingBinder() && !Shizuku.isPreV11(); }
        catch (Throwable t) { return false; }
    }

    static boolean shizukuAllowed() {
        try {
            return shizukuRunning()
                    && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED;
        } catch (Throwable t) { return false; }
    }

    private volatile CountDownLatch waiting;

    /** Uma só para sempre: o Shizuku guarda a lista e a percorre na thread principal. */
    private final ServiceConnection connection = new ServiceConnection() {
        @Override public void onServiceConnected(ComponentName n, IBinder b) {
            shell = IShell.Stub.asInterface(b);
            CountDownLatch w = waiting;
            if (w != null) w.countDown();
        }
        @Override public void onServiceDisconnected(ComponentName n) {
            // O aviso pode ser do processo antigo, com o novo já conectado.
            IShell s = shell;
            if (s != null && !s.asBinder().pingBinder()) shell = null;
        }
    };

    private void bind() throws ScreenException {
        final CountDownLatch w = new CountDownLatch(1);
        final String[] failed = new String[1];
        waiting = w;
        new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> {
            try {
                Shizuku.bindUserService(new Shizuku.UserServiceArgs(
                        new ComponentName(ctx.getPackageName(), ShellService.class.getName()))
                        .daemon(false).processNameSuffix("shell").debuggable(false).version(15), connection);
            } catch (Throwable t) {
                failed[0] = String.valueOf(t.getMessage());
                w.countDown();
            }
        });
        try { w.await(8, TimeUnit.SECONDS); }
        catch (InterruptedException e) { throw new ScreenException("Operação interrompida."); }
        if (failed[0] != null) throw new ScreenException("Falha ao falar com o Shizuku: " + failed[0]);
    }

    /** Bloqueia; nunca chame na thread principal, que é quem entrega a resposta. */
    private IShell connect() throws ScreenException {
        IShell s = shell;
        if (s != null && s.asBinder().pingBinder()) return s;
        shell = null;
        if (!shizukuRunning())
            throw new ScreenException("O Shizuku não está rodando. Abra o Shizuku e inicie o serviço.");
        if (!shizukuAllowed())
            throw new ScreenException("Falta autorizar este app no Shizuku.");
        // Se o serviço acabou de cair, o Shizuku pode descartar o primeiro pedido junto com o antigo.
        for (int attempt = 0; attempt < 2 && shell == null; attempt++) bind();
        s = shell;
        if (s == null) throw new ScreenException("O Shizuku não respondeu. Reinicie o serviço dele.");
        return s;
    }

    private String sh(String... cmd) throws ScreenException {
        String r;
        try { r = connect().exec(cmd); }
        catch (android.os.RemoteException e) {
            shell = null;
            throw new ScreenException("O Shizuku caiu no meio do comando.");
        }
        int nl = r.indexOf('\n');
        String text = r.substring(nl + 1);
        if (!r.startsWith("0\n") || text.contains("Exception")) {
            if (text.contains("SecurityException"))
                throw new ScreenException(MIUI_HINT);
            throw new ScreenException("Erro do sistema: "
                    + (text.length() > 300 ? text.substring(0, 300) : text));
        }
        return text;
    }

    IShell service() throws ScreenException { return connect(); }

    /** Libera o cursor por cima dos outros apps. */
    void allowOverlay() throws ScreenException {
        sh("appops", "set", ctx.getPackageName(), "SYSTEM_ALERT_WINDOW", "allow");
    }

    /** Dispositivos de entrada como o kernel os vê. */
    String rawInputInfo() throws ScreenException { return sh("getevent", "-lip"); }

    /** Usa o Shizuku uma vez para o app não precisar mais dele. */
    void grantPermanentAccess() throws ScreenException {
        if (hasPermanentAccess()) return;
        sh("pm", "grant", ctx.getPackageName(), Manifest.permission.WRITE_SECURE_SETTINGS);
        if (!hasPermanentAccess())
            throw new ScreenException("O sistema não concedeu o acesso permanente.");
    }

    // ---------- escrita ----------

    private interface Direct { void run() throws Exception; }

    private void run(Direct direct, String... fallback) throws ScreenException {
        if (hasPermanentAccess()) {
            try { direct.run(); return; }
            catch (Exception e) { Log.w(TAG, "caminho direto falhou", e); }
        }
        sh(fallback);
    }

    private void setSize(int w, int h) throws ScreenException {
        run(() -> call("setForcedDisplaySize",
                new Class<?>[]{int.class, int.class, int.class}, 0, w, h),
                "wm", "size", w + "x" + h);
    }

    private void setDensity(int d) throws ScreenException {
        run(() -> call("setForcedDisplayDensityForUser",
                new Class<?>[]{int.class, int.class, int.class}, 0, d, USER),
                "wm", "density", String.valueOf(d));
    }

    private void restoreDensity() throws ScreenException {
        int before = prefs.getInt(DENSITY_BEFORE, 0);
        if (before == 0) return;
        if (before == density("getInitialDisplayDensity"))
            run(() -> call("clearForcedDisplayDensityForUser",
                    new Class<?>[]{int.class, int.class}, 0, USER),
                    "wm", "density", "reset");
        else setDensity(before);
        prefs.edit().remove(DENSITY_BEFORE).commit();
    }

    /** A densidade só muda se a largura mudar, para os botões manterem o tamanho relativo. */
    void apply(int w, int h) throws ScreenException {
        // Garante que dá para desfazer mesmo que o Shizuku caia depois da troca.
        if (!hasPermanentAccess()) grantPermanentAccess();
        Point phys = physical();
        if (!isOurs()) {
            Point cur = current();
            SharedPreferences.Editor e = prefs.edit().putBoolean(APPLIED, true).remove(SIZE_BEFORE);
            if (!cur.equals(phys)) e.putString(SIZE_BEFORE, cur.x + "x" + cur.y);
            e.commit();
        }
        setSize(w, h);
        int shortNew = Math.min(w, h), shortPhys = Math.min(phys.x, phys.y);
        if (shortNew == shortPhys) {
            restoreDensity();
        } else {
            int base = prefs.getInt(DENSITY_BEFORE, 0);
            if (base == 0) base = density("getBaseDisplayDensity");
            if (base > 0) {
                prefs.edit().putInt(DENSITY_BEFORE, base).commit();
                setDensity(Math.max(80, Math.round(base * (float) shortNew / shortPhys)));
            }
        }
    }

    void reset() throws ScreenException {
        String before = prefs.getString(SIZE_BEFORE, "");
        if (before.isEmpty()) {
            run(() -> call("clearForcedDisplaySize", new Class<?>[]{int.class}, 0),
                    "wm", "size", "reset");
        } else {
            String[] v = before.split("x");
            setSize(Integer.parseInt(v[0]), Integer.parseInt(v[1]));
        }
        restoreDensity();
        prefs.edit().remove(SIZE_BEFORE).putBoolean(APPLIED, false).commit();
    }
}
