package br.naldo.mesatela;

import android.app.Application;
import android.content.SharedPreferences;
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
    final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService io = Executors.newSingleThreadExecutor();

    /** Segundos restantes; 0 = nenhum teste em andamento. */
    int secondsLeft;
    Runnable onChange;   // tela principal aberta
    String lastMessage = "";

    @Override public void onCreate() {
        super.onCreate();
        if (Build.VERSION.SDK_INT >= 28) {
            try { HiddenApiBypass.addHiddenApiExemptions("Landroid/view/"); }
            catch (Throwable ignored) { /* cai para o Shizuku */ }
        }
        prefs = getSharedPreferences("mesatela", MODE_PRIVATE);
        screen = new ScreenControl(this, prefs);
        // O processo morreu no meio de um teste: desfaz.
        if (prefs.getBoolean("pending", false)) reset(null);
    }

    void changed() { if (onChange != null) onChange.run(); }

    private interface Work { void run() throws ScreenControl.ScreenException; }

    private void background(Work work, Done cb) {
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
        background(() -> {
            prefs.edit().putBoolean("pending", true).putInt("try_w", w).putInt("try_h", h).commit();
            try { screen.apply(w, h); }
            catch (ScreenControl.ScreenException e) {
                try { if (screen.isChanged()) screen.reset(); } catch (ScreenControl.ScreenException ignored) { }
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
        main.removeCallbacks(tick);
        background(() -> {
            screen.reset();
            prefs.edit().putBoolean("pending", false).commit();
        }, cb);
    }

    boolean hasSaved() { return prefs.getInt("saved_w", 0) > 0; }

    /** Botão rápido: usa a resolução já confirmada, sem contagem. */
    void toggle(Done cb) {
        if (screen.isChanged()) { reset(cb); return; }
        int w = prefs.getInt("saved_w", 0), h = prefs.getInt("saved_h", 0);
        background(() -> screen.apply(w, h), cb);
    }
}
