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
    /** Cantos com a mesa na posição normal; a direção de uso é aplicada por cima. */
    private Corners base;
    private TabletView mini;
    private final java.util.List<TabletView> views = new java.util.ArrayList<>();
    private Cursor cursor;
    private int session;
    private String stoppedEarly;
    private int cursorTries;
    boolean active, starting;
    Tap onTap;
    interface ButtonSeen { void at(String id, boolean down); }
    /** Enquanto houver quem escute, os botões só são reconhecidos, sem agir. */
    ButtonSeen onButton;
    Runnable onStop;

    PenController(App app) {
        this.app = app;
        wm = app.getSystemService(WindowManager.class);
        dm = app.getSystemService(DisplayManager.class);
        dm.registerDisplayListener(new DisplayManager.DisplayListener() {
            @Override public void onDisplayAdded(int id) {}
            @Override public void onDisplayRemoved(int id) {}
            @Override public void onDisplayChanged(int id) { if (id == 0) screenTurned(); }
        }, app.main);
    }

    String name() { return pen == null ? "" : pen.name; }

    GeteventParser.Pen device() { return pen; }

    void start(App.Done done) {
        if (active || starting) {
            if (done != null) done.done(active ? null : "Já estou ligando a correção…");
            return;
        }
        starting = true;
        stoppedEarly = null;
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
            if (err == null && stoppedEarly != null)
                err = stoppedEarly.isEmpty() ? "A mesa parou de responder." : stoppedEarly;
            if (err == null) {
                shell = s[0];
                pen = GeteventParser.pen(out[0]);
                loadBase();
                active = true;
                app.prefs.edit().putBoolean("pen_on", true).apply();
                push();
                sendButtons();
                cursorTries = 5;
                showCursor();
                updateMini();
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
        // Espera a mesa ser solta, então não pode rodar na thread da tela.
        if (s != null) app.background(() -> {
            try { s.penClose(); } catch (android.os.RemoteException ignored) { }
        }, null);
    }

    private void finish(String reason) {
        session++;
        active = false;
        shell = null;
        if (cursor != null) { wm.removeView(cursor); cursor = null; }
        updateMini();
        PenService.stop();
        if (onStop != null) onStop.run();
        if (!reason.isEmpty()) app.lastMessage = reason;
        app.changed();
    }

    private IBinder.DeathRecipient died(int id) {
        return () -> app.main.post(() -> {
            String why = "O Shizuku caiu e a correção parou. Inicie o Shizuku de novo.";
            if (id != session) return;
            if (active) finish(why); else if (starting) stoppedEarly = why;
        });
    }

    private IPenCallback callback(int id) {
        return new IPenCallback.Stub() {
            @Override public void onCursor(float x, float y, boolean visible, boolean down) {
                app.main.post(() -> {
                    if (id != session) return;
                    if (cursor != null) cursor.move(x, y, visible, down);
                    if (views.isEmpty()) return;
                    Point p = screen();
                    for (TabletView v : views) v.pen(x / p.x, y / p.y, visible, down);
                });
            }
            @Override public void onTap(int x, int y) {
                app.main.post(() -> { if (id == session && onTap != null) onTap.at(x, y); });
            }
            @Override public void onButton(String b, boolean down) {
                app.main.post(() -> {
                    if (id != session || onButton == null) return;
                    java.util.Map<String, Choice> all = buttons();
                    if (!all.containsKey(b)) { all.put(b, Choice.DEFAULT); saveButtons(all); }
                    onButton.at(b, down);
                });
            }
            @Override public void onStopped(String reason) {
                app.main.post(() -> {
                    if (id != session) return;
                    if (active) finish(reason); else if (starting) stoppedEarly = reason;
                });
            }
        };
    }

    // ---------- mapa ----------

    boolean keepsRatio() { return app.prefs.getBoolean("keep_ratio", true); }

    /** 0 = esquerda ou cima, 1 = direita ou baixo. */
    private float align() { return app.prefs.getFloat("align_f", .5f); }

    void setKeepRatio(boolean on) { app.prefs.edit().putBoolean("keep_ratio", on).apply(); push(); }

    private void loadBase() {
        base = Corners.load(app.prefs.getString("base_" + pen.name, ""));
        if (base != null) return;
        // Calibração feita até a versão 1.7, que guardava a direção junto.
        Corners old = Corners.load(app.prefs.getString("corners_" + pen.name, ""));
        if (old == null) { base = Corners.standard(pen); return; }
        base = old.withDirection(0);
        app.prefs.edit().putString("base_" + pen.name, base.save())
                .putInt("manual_dir", old.direction()).apply();
    }

    boolean isAuto() { return app.prefs.getBoolean("auto_dir", true); }

    void setAuto(boolean on) {
        // Ao desligar, continua na direção em que estava.
        app.prefs.edit().putInt("manual_dir", direction()).putBoolean("auto_dir", on).apply();
        push();
    }

    /** Para onde a mesa vira no automático: 1 esquerda, 3 direita. */
    int side() { return app.prefs.getInt("auto_side", 1); }

    void setSide(int s) { app.prefs.edit().putInt("auto_side", s).apply(); push(); }

    int direction() {
        if (!isAuto()) return app.prefs.getInt("manual_dir", 0) & 3;
        if (base == null) return 0;
        Point p = screen();
        return Corners.autoDirection(base.ratio(pen), p.x, p.y, side());
    }

    void setDirection(int d) { app.prefs.edit().putInt("manual_dir", d).apply(); push(); }

    /**
     * Os cantos valem para a posição em que a mesa está agora, seja ela a do desenho ou não.
     * Devolve false se foi preciso desligar a direção automática para respeitar essa posição.
     */
    boolean setCorners(Corners c) {
        int held = Corners.heldDirection(c.ratio(pen), direction(), side());
        base = c.turned((4 - held) % 4);
        app.prefs.edit().putString("base_" + pen.name, base.save()).apply();
        boolean kept = direction() == held;
        if (!kept) app.prefs.edit().putBoolean("auto_dir", false)
                .putInt("manual_dir", held).apply();
        push();
        return kept;
    }

    private Point screen() {
        Point p = new Point();
        dm.getDisplay(0).getRealSize(p);
        return p;
    }

    private void screenTurned() {
        push();
        app.changed();
    }

    /** Largura dividida pela altura da mesa, na posição normal dela. */
    double tabletRatio() { return base == null ? 1.6 : base.ratio(pen); }

    /** Área que seria usada em cada direção. */
    double[] areaFor(int d) {
        if (base == null) return new double[]{0, 0, 1, 1};
        Point p = screen();
        return base.turned(d).area(pen, p.x, p.y, keepsRatio(), align());
    }

    /** {largura, altura} da área em cm, ou null se a mesa não informa medidas. */
    double[] areaCentimeters() {
        if (base == null) return null;
        int d = direction();
        double[] cm = base.turned(d).centimeters(pen), a = areaFor(d);
        return cm == null ? null : new double[]{cm[0] * a[2], cm[1] * a[3]};
    }

    // ---------- visualizador ----------

    private final TabletView.Source source = new TabletView.Source() {
        @Override public int direction() { return PenController.this.direction(); }
        @Override public double heldRatio() {
            return base == null ? 1.6 : base.turned(PenController.this.direction()).ratio(pen);
        }
        @Override public double[] area() { return areaFor(PenController.this.direction()); }
        @Override public int color() { return app.prefs.getInt("cursor_color", CursorStyle.COLORS[0]); }
        @Override public void moveTo(float a) {
            if (a == align()) return;
            app.prefs.edit().putFloat("align_f", a).apply();
            push();
        }
    };

    TabletView newView(Context c) { return new TabletView(c, source, false); }

    void watch(TabletView v) { if (!views.contains(v)) views.add(v); }

    void unwatch(TabletView v) { views.remove(v); }

    boolean hasMini() { return app.prefs.getBoolean("mini", false); }

    void setMini(boolean on) { app.prefs.edit().putBoolean("mini", on).apply(); updateMini(); }

    /** 0 e 1 embaixo, 2 e 3 em cima; os pares à direita. */
    int miniCorner() { return app.prefs.getInt("mini_corner", 0) & 3; }

    void setMiniCorner(int c) { app.prefs.edit().putInt("mini_corner", c).apply(); }

    /** Só aparece por cima dos outros apps; dentro deste já existe o visualizador grande. */
    void updateMini() {
        boolean show = active && hasMini() && !app.visible;
        if (!show) {
            if (mini != null) { views.remove(mini); wm.removeView(mini); mini = null; }
            return;
        }
        if (mini != null) return;
        TabletView v = new TabletView(app, source, true);
        int size = Ui.dp(app, 116), corner = miniCorner();
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(size, size,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
                PixelFormat.TRANSLUCENT);
        lp.gravity = (corner < 2 ? Gravity.BOTTOM : Gravity.TOP) | (corner % 2 == 0 ? Gravity.RIGHT : Gravity.LEFT);
        lp.x = lp.y = Ui.dp(app, 12);
        // Somada ao cursor, precisa ficar abaixo de 0,8 no Android 12 ou mais novo.
        lp.alpha = Build.VERSION.SDK_INT >= 31 ? .4f : .85f;
        try { wm.addView(v, lp); }
        catch (RuntimeException e) { return; }
        mini = v;
        views.add(v);
    }

    void calibrating(boolean on) {
        if (shell != null) try { shell.penCalibrate(on); } catch (android.os.RemoteException ignored) { }
    }

    /** Envia o mapa para o tamanho e a rotação atuais da tela. */
    private void push() {
        for (TabletView v : views) v.invalidate();
        if (!active || shell == null) return;
        Point p = screen();
        try { shell.penMap(base.turned(direction()).toMap(pen, p.x, p.y, keepsRatio(), align())); }
        catch (android.os.RemoteException ignored) { }
    }

    // ---------- botões ----------

    private String buttonsKey() { return "buttons_" + name(); }

    /** Botões conhecidos desta mesa, na ordem em que apareceram, com a ação de cada um. */
    java.util.Map<String, Choice> buttons() {
        java.util.Map<String, Choice> all = new java.util.LinkedHashMap<>();
        for (String part : app.prefs.getString(buttonsKey(), "").split(";")) {
            int eq = part.lastIndexOf('=');
            if (eq <= 0) continue;
            all.put(part.substring(0, eq), Choice.parse(part.substring(eq + 1)));
        }
        return all;
    }

    private void saveButtons(java.util.Map<String, Choice> all) {
        StringBuilder s = new StringBuilder();
        for (java.util.Map.Entry<String, Choice> e : all.entrySet())
            s.append(e.getKey()).append('=').append(e.getValue()).append(';');
        app.prefs.edit().putString(buttonsKey(), s.toString()).apply();
    }

    void setButton(String id, Choice action) {
        java.util.Map<String, Choice> all = buttons();
        all.put(id, action);
        saveButtons(all);
        sendButtons();
    }

    void forgetButtons() {
        app.prefs.edit().remove(buttonsKey()).apply();
        sendButtons();
    }

    boolean dragsInAir() { return app.prefs.getBoolean("drag_air", false); }

    void setDragsInAir(boolean on) {
        app.prefs.edit().putBoolean("drag_air", on).apply();
        sendButtons();
    }

    void sendButtons() {
        if (!active || shell == null) return;
        try { shell.penButtons(app.prefs.getString(buttonsKey(), "") + (dragsInAir() ? PenReader.AIR + "1" : ""),
                onButton != null); }
        catch (android.os.RemoteException ignored) { }
    }

    // ---------- cursor ----------

    private void showCursor() {
        if (cursor != null || !active) return;
        // Sem perguntar antes: logo após liberar, o Android ainda pode responder que não.
        cursor = new Cursor(app);
        try { wm.addView(cursor, cursor.lp); }
        catch (RuntimeException e) {
            cursor = null;
            if (cursorTries-- > 0) app.main.postDelayed(this::showCursor, 1000);
        }
    }

    boolean hasCursor() { return cursor != null; }

    /** A permissão pode ter sido dada enquanto o app estava em segundo plano. */
    void retryCursor() { showCursor(); }

    /** Aplica na hora a aparência escolhida. */
    void restyle() {
        if (cursor != null) cursor.restyle();
        for (TabletView v : views) v.invalidate();
    }

    private final class Cursor extends View {
        final WindowManager.LayoutParams lp;
        private CursorStyle style;
        private int size;
        private float x, y;
        private boolean near, down, queued;

        Cursor(Context c) {
            super(c);
            style = new CursorStyle(app);
            size = Ui.dp(c, style.sizeDp);
            lp = new WindowManager.LayoutParams(style.width(size), style.height(size),
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                            | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                            | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                            | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                    PixelFormat.TRANSLUCENT);
            lp.gravity = Gravity.TOP | Gravity.LEFT;
            // Acima de 0,8 o Android 12 ou mais novo bloqueia toques por baixo.
            lp.alpha = Build.VERSION.SDK_INT >= 31 ? .65f : 1;
            lp.windowAnimations = 0;
            if (Build.VERSION.SDK_INT >= 28) lp.layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            setVisibility(INVISIBLE);
        }

        void restyle() {
            style = new CursorStyle(app);
            size = Ui.dp(getContext(), style.sizeDp);
            lp.width = style.width(size);
            lp.height = style.height(size);
            place.run();
            setVisibility(style.shows(near, down) ? VISIBLE : INVISIBLE);
            invalidate();
        }

        private final Runnable place = new Runnable() {
            @Override public void run() {
                queued = false;
                if (cursor != Cursor.this) return;
                lp.x = Math.round(x - style.tipLeft(size));
                lp.y = Math.round(y - style.tipTop(size));
                wm.updateViewLayout(Cursor.this, lp);
            }
        };

        void move(float nx, float ny, boolean visible, boolean nowDown) {
            x = nx;
            y = ny;
            near = visible;
            boolean show = style.shows(visible, nowDown);
            int v = show ? VISIBLE : INVISIBLE;
            if (getVisibility() != v) {
                // Vai para o lugar certo antes de aparecer, senão pisca na posição antiga.
                if (show) place.run();
                setVisibility(v);
            }
            if (down != nowDown) { down = nowDown; invalidate(); }
            if (show && !queued) { queued = true; postOnAnimation(place); }
        }

        @Override protected void onDraw(Canvas c) {
            int wait = style.draw(c, style.tipLeft(size), style.tipTop(size), size, down);
            if (wait > 0 && getVisibility() == VISIBLE) postInvalidateDelayed(wait);
        }
    }
}
