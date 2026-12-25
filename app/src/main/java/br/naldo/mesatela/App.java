package br.naldo.mesatela;

import android.app.Application;
import android.content.SharedPreferences;
import android.graphics.Point;
import android.hardware.input.InputManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;

import org.lsposed.hiddenapibypass.HiddenApiBypass;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Guarda o estado do teste de 15 s fora da tela, para a reversão não depender dela. */
public class App extends Application {
    static final int CONFIRM_SECONDS = 15;

    interface Done { void done(String error); }

    SharedPreferences prefs;
    ScreenControl screen;
    PenController pen;
    /** Ponteiro importado; null se não houver ou enquanto carrega. */
    volatile CustomCursor custom;
    final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService io = Executors.newSingleThreadExecutor();

    /** Segundos restantes; 0 = nenhum teste em andamento. */
    int secondsLeft;
    Runnable onChange;   // tela principal aberta
    String lastMessage = "";
    boolean visible;     // tela principal em primeiro plano
    interface OnTablet { void found(TabletDetector.Tablet t); }
    OnTablet onTablet;
    private String handled;      // mesa que já foi tratada nesta conexão
    private boolean autoApplied; // a troca atual veio do ajuste automático

    @Override public void onCreate() {
        super.onCreate();
        // Alguns Shizuku criam o Application dentro do processo do shell; lá não há nada a fazer.
        if (android.os.Process.myUid() != getApplicationInfo().uid) return;
        if (Build.VERSION.SDK_INT >= 28) {
            try { HiddenApiBypass.addHiddenApiExemptions("Landroid/view/"); }
            catch (Throwable ignored) { /* cai para o Shizuku */ }
        }
        prefs = getSharedPreferences("mesatela", MODE_PRIVATE);
        screen = new ScreenControl(this, prefs);
        pen = new PenController(this);
        final java.io.File saved = cursorFile();
        if (saved.exists()) background(() -> {
            try (java.io.InputStream in = new java.io.FileInputStream(saved)) {
                custom = CustomCursor.read(CustomCursor.readAll(in, CustomCursor.MAX_FILE));
            } catch (Exception e) { android.util.Log.w("TabletScale", "ponteiro", e); }
        }, err -> pen.restyle());
        // O processo morreu no meio de um teste: desfaz.
        if (prefs.getBoolean("pending", false)) reset(null);
        getSystemService(InputManager.class).registerInputDeviceListener(
                new InputManager.InputDeviceListener() {
                    @Override public void onInputDeviceAdded(int id) { scheduleAuto(); }
                    @Override public void onInputDeviceRemoved(int id) { scheduleAuto(); }
                    @Override public void onInputDeviceChanged(int id) { }
                }, main);
    }

    // ---------- mesa ----------

    private final Runnable auto = () -> detect(this::autoAdjust);

    /** Espera a mesa terminar de se registrar; ela costuma aparecer como vários dispositivos. */
    void scheduleAuto() {
        main.removeCallbacks(auto);
        main.postDelayed(auto, 1000);
    }

    void detect(OnTablet cb) {
        io.execute(() -> {
            TabletDetector.Tablet t = null;
            try { t = TabletDetector.detect(screen); } catch (Throwable ignored) { }
            final TabletDetector.Tablet found = t;
            main.post(() -> cb.found(found));
        });
    }

    /** Guarda o tamanho nos campos da tela principal. */
    void remember(TabletDetector.Tablet t) {
        double w = t.w / 10, h = t.h / 10;
        if (!t.inMm) { h = 10 * Math.min(t.w, t.h) / Math.max(t.w, t.h); w = 10; }
        prefs.edit().putString("tablet_w", String.format(java.util.Locale.ROOT, t.inMm ? "%.1f" : "%.2f", w))
                .putString("tablet_h", String.format(java.util.Locale.ROOT, t.inMm ? "%.1f" : "%.2f", h)).commit();
    }

    private void autoAdjust(TabletDetector.Tablet t) {
        if (t == null) {
            handled = null;
            if (autoApplied) reset(err -> lastMessage = err == null
                    ? "Mesa desconectada: tela no tamanho original." : err);
            return;
        }
        if (prefs.getBoolean("pen_on", false)) {
            // Com a correção ligada, a resolução não precisa mudar, nem quando ela for desligada.
            handled = t.descriptor;
            if (!pen.active && !ScreenControl.shizukuAllowed()) {
                lastMessage = "Mesa conectada. Inicie o Shizuku para a correção da caneta voltar.";
                changed();
            } else if (!pen.active && !pen.starting)
                pen.start(err -> lastMessage = err == null ? "Mesa conectada: correção ligada." : err);
            return;
        }
        if (t.descriptor.equals(handled)) return;
        if (!t.hasSize()) {
            handled = t.descriptor;
            if (onTablet != null) onTablet.found(t);
            return;
        }
        remember(t);
        if (onTablet != null) onTablet.found(t);
        if (!prefs.getBoolean("auto", true) || !screen.hasPermanentAccess() || secondsLeft > 0) return;
        Point p = screen.physical();
        int[] s = Fit.insidePanel(p.x, p.y, t.w, t.h);
        boolean confirmed = prefs.getInt("saved_w", 0) == s[0] && prefs.getInt("saved_h", 0) == s[1];
        if (new Point(s[0], s[1]).equals(screen.current())) {
            handled = t.descriptor;
        } else if (confirmed) {
            handled = t.descriptor;
            background(() -> screen.apply(s[0], s[1]), err -> {
                autoApplied = err == null;
                lastMessage = err == null ? "Mesa conectada: resolução ajustada." : err;
            });
        } else if (visible && hasSaved()) {
            // Só para quem já usa a troca de resolução; os demais começam pela correção da caneta.
            // Resolução nova: passa pelo teste de 15 s, que precisa da tela aberta.
            handled = t.descriptor;
            tryOut(s[0], s[1], err -> {
                autoApplied = err == null;
                if (err != null) lastMessage = err;
            });
        }
    }

    // ---------- ponteiro do usuário ----------

    private java.io.File cursorFile() { return new java.io.File(getFilesDir(), "ponteiro.bin"); }

    /** Confere, guarda e passa a usar o ponteiro. */
    void useCursor(CustomCursor.Item item, Done cb) {
        background(() -> {
            try {
                CustomCursor c = CustomCursor.read(item.raw);
                java.io.File tmp = new java.io.File(getFilesDir(), "ponteiro.tmp");
                try (java.io.OutputStream o = new java.io.FileOutputStream(tmp)) { o.write(item.raw); }
                if (!tmp.renameTo(cursorFile())) throw new java.io.IOException("renomear");
                custom = c;
                prefs.edit().putString("cursor_name", item.name)
                        .putInt("cursor_shape", CursorStyle.CUSTOM).putInt("cursor_tip", 0).commit();
            } catch (CursorFile.Bad e) {
                throw new ScreenControl.ScreenException(e.getMessage());
            } catch (java.io.IOException e) {
                throw new ScreenControl.ScreenException("Não consegui guardar o ponteiro: " + e.getMessage());
            }
        }, err -> { pen.restyle(); cb.done(err); });
    }

    void changed() { if (onChange != null) onChange.run(); }

    interface Work { void run() throws ScreenControl.ScreenException; }

    void background(Work work, Done cb) {
        io.execute(() -> {
            String error = null;
            try { work.run(); }
            catch (ScreenControl.ScreenException e) { error = e.getMessage(); }
            catch (Throwable t) { error = t.toString(); }
            final String err = error;
            main.post(() -> {
                if (cb != null) cb.done(err);
                changed();
            });
        });
    }

    void grant(Done cb) { background(screen::grantPermanentAccess, cb); }

    /** Aplica e começa a contagem: sem confirmação, volta sozinho. */
    void tryOut(int w, int h, Done cb) {
        main.removeCallbacks(tick);
        secondsLeft = 0;
        autoApplied = false;
        background(() -> {
            prefs.edit().putBoolean("pending", true).putInt("try_w", w).putInt("try_h", h).commit();
            try { screen.apply(w, h); }
            catch (ScreenControl.ScreenException e) {
                try { if (screen.isOurs()) screen.reset(); } catch (ScreenControl.ScreenException ignored) { }
                prefs.edit().putBoolean("pending", false).commit();
                throw e;
            }
        }, err -> {
            if (err == null) {
                secondsLeft = CONFIRM_SECONDS;
                main.postDelayed(tick, 1000);
            }
            if (cb != null) cb.done(err);
        });
    }

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (secondsLeft <= 0) return;
            if (--secondsLeft == 0) {
                reset(err -> lastMessage = err == null
                        ? "Sem confirmação: voltei ao normal." : "Não consegui voltar: " + err);
            } else {
                main.postDelayed(this, 1000);
            }
            changed();
        }
    };

    void cancelTest() {
        secondsLeft = 0;
        autoApplied = false;
        main.removeCallbacks(tick);
    }

    void keep() {
        if (secondsLeft <= 0) return;
        secondsLeft = 0;
        main.removeCallbacks(tick);
        prefs.edit().putBoolean("pending", false)
                .putInt("saved_w", prefs.getInt("try_w", 0))
                .putInt("saved_h", prefs.getInt("try_h", 0)).commit();
        changed();
    }

    void reset(Done cb) {
        secondsLeft = 0;
        autoApplied = false;
        main.removeCallbacks(tick);
        background(() -> {
            screen.reset();
            prefs.edit().putBoolean("pending", false).commit();
        }, cb);
    }

    boolean hasSaved() { return prefs.getInt("saved_w", 0) > 0; }

    /** Botão rápido: usa a resolução já confirmada, sem contagem. */
    void toggle(Done cb) {
        if (screen.isOurs()) { reset(cb); return; }
        int w = prefs.getInt("saved_w", 0), h = prefs.getInt("saved_h", 0);
        background(() -> screen.apply(w, h), cb);
    }
}
