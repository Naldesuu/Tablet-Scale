package br.naldo.mesatela;

import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.PixelFormat;
import android.graphics.Point;
import android.hardware.display.DisplayManager;
import android.os.Build;
import android.os.IBinder;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;

/** Lado do app na correção da caneta: liga, configura e desenha o cursor. */
final class PenController {
    interface Tap { void at(int x, int y); }

    private final App app;
    private final WindowManager wm;
    private final DisplayManager dm;
    private IShell shell;
    private GeteventParser.Pen pen;
    private Corners corners;
    private Cursor cursor;
    private int session;
    boolean active, starting;
    Tap onTap;
    Runnable onStop;

    PenController(App app) {
        this.app = app;
        wm = app.getSystemService(WindowManager.class);
        dm = app.getSystemService(DisplayManager.class);
        dm.registerDisplayListener(new DisplayManager.DisplayListener() {
            @Override public void onDisplayAdded(int id) {}
            @Override public void onDisplayRemoved(int id) {}
            @Override public void onDisplayChanged(int id) { if (id == 0) push(); }
        }, app.main);
    }

    String name() { return pen == null ? "" : pen.name; }

    GeteventParser.Pen device() { return pen; }

    void start(App.Done done) {
        if (active || starting) { if (done != null) done.done(null); return; }
        starting = true;
        app.cancelTest();
        final int id = ++session;
        final IShell[] s = new IShell[1];
        final String[] out = new String[1];
        app.background(() -> {
            // A proporção passa a ser corrigida na caneta; a tela volta ao tamanho original.
            if (app.screen.isOurs()) app.screen.reset();
            app.prefs.edit().putBoolean("pending", false).commit();
            if (!Settings.canDrawOverlays(app)) {
                try { app.screen.allowOverlay(); } catch (ScreenControl.ScreenException ignored) { }
            }
            s[0] = app.screen.service();
            try {
                out[0] = s[0].penOpen(callback(id));
                if (!out[0].startsWith("!")) s[0].asBinder().linkToDeath(died(id), 0);
            } catch (android.os.RemoteException e) {
                throw new ScreenControl.ScreenException("O Shizuku caiu. Inicie o serviço de novo.");
            }
            if (out[0].startsWith("!")) throw new ScreenControl.ScreenException(out[0].substring(1));
        }, err -> {
            starting = false;
            if (err == null) {
                shell = s[0];
                pen = GeteventParser.pen(out[0]);
                corners = Corners.load(app.prefs.getString("corners_" + pen.name, ""));
                if (corners == null) corners = Corners.standard(pen);
                active = true;
                app.prefs.edit().putBoolean("pen_on", true).apply();
                push();
                showCursor();
                try { app.startForegroundService(new Intent(app, PenService.class)); }
                catch (RuntimeException ignored) { /* segue enquanto o app estiver aberto */ }
            }
            if (done != null) done.done(err);
        });
    }

    void stopByUser() {
        app.prefs.edit().putBoolean("pen_on", false).apply();
        IShell s = shell;
        finish("");
        if (s != null) try { s.penClose(); } catch (android.os.RemoteException ignored) { }
    }

    private void finish(String reason) {
        session++;
        active = false;
        shell = null;
        if (cursor != null) { wm.removeView(cursor); cursor = null; }
        PenService.stop();
        if (onStop != null) onStop.run();
        if (!reason.isEmpty()) app.lastMessage = reason;
        app.changed();
    }

    private IBinder.DeathRecipient died(int id) {
        return () -> app.main.post(() -> {
            if (id == session && active) finish("O Shizuku caiu e a correção parou. Inicie o Shizuku de novo.");
        });
    }

    private IPenCallback callback(int id) {
        return new IPenCallback.Stub() {
            @Override public void onCursor(float x, float y, boolean visible, boolean down) {
                app.main.post(() -> { if (id == session && cursor != null) cursor.move(x, y, visible, down); });
            }
            @Override public void onTap(int x, int y) {
                app.main.post(() -> { if (id == session && onTap != null) onTap.at(x, y); });
            }
            @Override public void onStopped(String reason) {
                app.main.post(() -> { if (id == session && active) finish(reason); });
            }
        };
    }

    // ---------- mapa ----------

    boolean keepsRatio() { return app.prefs.getBoolean("keep_ratio", true); }

    /** 0 = esquerda ou cima, 1 = centro, 2 = direita ou baixo. */
    int align() { return app.prefs.getInt("align", 0); }

    void setKeepRatio(boolean on) { app.prefs.edit().putBoolean("keep_ratio", on).apply(); push(); }

    void setAlign(int a) { app.prefs.edit().putInt("align", a).apply(); push(); }

    int direction() { return corners == null ? 0 : corners.direction(); }

    void setDirection(int d) { if (active) setCorners(corners.withDirection(d)); }

    /** Largura dividida pela altura da mesa, na posição normal dela. */
    double tabletRatio() {
        return pen == null ? 1.6 : Math.max(.3, Math.min(3.4, pen.lengthX() / pen.lengthY()));
    }

    /** Área que seria usada em cada direção, para o desenho das opções. */
    double[] areaFor(int d) {
        if (pen == null) return new double[]{0, 0, 1, 1};
        Point p = new Point();
        dm.getDisplay(0).getRealSize(p);
        return corners.withDirection(d).area(pen, p.x, p.y, keepsRatio(), align() / 2f);
    }

    void setCorners(Corners c) {
        corners = c;
        app.prefs.edit().putString("corners_" + pen.name, c.save()).apply();
        push();
    }

    void calibrating(boolean on) {
        if (shell != null) try { shell.penCalibrate(on); } catch (android.os.RemoteException ignored) { }
    }

    /** Envia o mapa para o tamanho e a rotação atuais da tela. */
    private void push() {
        if (!active || shell == null) return;
        Point p = new Point();
        dm.getDisplay(0).getRealSize(p);
        try { shell.penMap(corners.toMap(pen, p.x, p.y, keepsRatio(), align() / 2f)); }
        catch (android.os.RemoteException ignored) { }
    }

    // ---------- cursor ----------

    private void showCursor() {
        if (cursor != null || !Settings.canDrawOverlays(app)) return;
        cursor = new Cursor(app);
        try { wm.addView(cursor, cursor.lp); }
        catch (RuntimeException e) { cursor = null; }
    }

    /** Aplica na hora a aparência escolhida. */
    void restyle() { if (cursor != null) cursor.restyle(); }

    private final class Cursor extends View {
        final WindowManager.LayoutParams lp;
        private CursorStyle style;
        private int size;
        private float x, y;
        private boolean down, queued;

        Cursor(Context c) {
            super(c);
            style = new CursorStyle(app.prefs);
            size = Ui.dp(c, style.sizeDp);
            lp = new WindowManager.LayoutParams(size, size,
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                            | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                            | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                            | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                    PixelFormat.TRANSLUCENT);
            lp.gravity = Gravity.TOP | Gravity.LEFT;
            // Acima de 0,8 o Android 12 ou mais novo bloqueia toques por baixo.
            lp.alpha = Build.VERSION.SDK_INT >= 31 ? .79f : 1;
            lp.windowAnimations = 0;
            if (Build.VERSION.SDK_INT >= 28) lp.layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            setVisibility(INVISIBLE);
        }

        void restyle() {
            style = new CursorStyle(app.prefs);
            size = Ui.dp(getContext(), style.sizeDp);
            lp.width = lp.height = size;
            place.run();
            invalidate();
        }

        private final Runnable place = new Runnable() {
            @Override public void run() {
                queued = false;
                if (cursor != Cursor.this) return;
                lp.x = Math.round(x - size / 2f);
                lp.y = Math.round(y - size / 2f);
                wm.updateViewLayout(Cursor.this, lp);
            }
        };

        void move(float nx, float ny, boolean visible, boolean nowDown) {
            x = nx;
            y = ny;
            int v = visible ? VISIBLE : INVISIBLE;
            if (getVisibility() != v) setVisibility(v);
            if (down != nowDown) { down = nowDown; invalidate(); }
            if (!queued) { queued = true; postOnAnimation(place); }
        }

        @Override protected void onDraw(Canvas c) {
            style.draw(c, getWidth() / 2f, getHeight() / 2f, getWidth(), down);
        }
    }
}
