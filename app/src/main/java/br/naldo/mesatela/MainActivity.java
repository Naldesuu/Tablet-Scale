package br.naldo.mesatela;

import android.app.Activity;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Point;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.KeyEvent;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;

import java.util.Locale;

import rikka.shizuku.Shizuku;

public class MainActivity extends Activity {
    private App app;
    private EditText tabletW, tabletH, pxW, pxH;
    private TextView sizeText, accessText, message, countdown;
    private Button accessButton, applyButton, resetButton;
    private LinearLayout confirmBar;
    private boolean busy, filling, penAfterPermission;
    private TextView penText;
    private Button penButton, calibrateButton, turnButton, ratioButton, alignButton;

    private final Shizuku.OnBinderReceivedListener binderOn = () -> runOnUiThread(() -> { refresh(); app.scheduleAuto(); });
    private final Shizuku.OnBinderDeadListener binderOff = () -> runOnUiThread(this::refresh);
    private final Shizuku.OnRequestPermissionResultListener permission =
            (code, result) -> runOnUiThread(() -> {
                refresh();
                if (!ScreenControl.shizukuAllowed()) return;
                if (penAfterPermission) { penAfterPermission = false; startPen(); }
                else grant();
            });

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        app = (App) getApplication();
        build();
        Shizuku.addBinderReceivedListenerSticky(binderOn);
        Shizuku.addBinderDeadListener(binderOff);
        Shizuku.addRequestPermissionResultListener(permission);
        app.onChange = this::refresh;
        app.onTablet = this::showTablet;
    }

    @Override protected void onDestroy() {
        Shizuku.removeBinderReceivedListener(binderOn);
        Shizuku.removeBinderDeadListener(binderOff);
        Shizuku.removeRequestPermissionResultListener(permission);
        app.onChange = null;
        app.onTablet = null;
        super.onDestroy();
    }

    @Override protected void onResume() {
        super.onResume();
        app.visible = true;
        refresh();
        app.scheduleAuto();
    }

    @Override protected void onPause() { app.visible = false; super.onPause(); }

    /** A densidade pode ter mudado: refaz a tela mantendo o que foi digitado. */
    @Override public void onConfigurationChanged(Configuration c) {
        super.onConfigurationChanged(c);
        String w = pxW.getText().toString(), h = pxH.getText().toString();
        build();
        filling = true;
        pxW.setText(w);
        pxH.setText(h);
        filling = false;
        refresh();
    }

    // ---------- montagem ----------

    private void build() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);

        confirmBar = new LinearLayout(this);
        confirmBar.setOrientation(LinearLayout.VERTICAL);
        confirmBar.setBackgroundColor(0xFF33291A);
        int p = Ui.dp(this, 16);
        confirmBar.setPadding(p, p, p, p);
        countdown = Ui.text(this, "", 17, Ui.TEXT);
        confirmBar.addView(countdown);
        LinearLayout cr = new LinearLayout(this);
        cr.addView(Ui.button(this, "Desfazer", false, v -> doReset()), Ui.cell(this, true));
        cr.addView(Ui.button(this, "Manter", true, v -> {
            app.lastMessage = "Resolução salva. Ela também fica no botão das Configurações rápidas.";
            app.keep();
        }), Ui.cell(this, false));
        confirmBar.addView(cr, Ui.row(this, 12));
        root.addView(confirmBar);

        ScrollView scroll = new ScrollView(this);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(p, p, p, p * 2);
        scroll.addView(col);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));

        col.addView(Ui.text(this, "Tablet Scale", 26, Ui.TEXT));
        sizeText = Ui.text(this, "", 15, Ui.DIM);
        col.addView(sizeText, Ui.row(this, 2));

        LinearLayout access = Ui.card(this);
        accessText = Ui.text(this, "", 15, Ui.TEXT);
        access.addView(accessText);
        accessButton = Ui.button(this, "", true, v -> { penAfterPermission = false; accessClick(); });
        access.addView(accessButton, Ui.row(this, 12));
        col.addView(access, Ui.row(this, 16));

        LinearLayout penCard = Ui.card(this);
        penCard.addView(Ui.text(this, "Corrigir a caneta", 19, Ui.TEXT));
        penText = Ui.text(this, "", 14, Ui.DIM);
        penCard.addView(penText, Ui.row(this, 4));
        penButton = Ui.button(this, "", true, v -> penClick());
        penCard.addView(penButton, Ui.row(this, 12));
        LinearLayout r1 = new LinearLayout(this);
        calibrateButton = Ui.button(this, "Calibrar", false,
                v -> startActivity(new Intent(this, CalibrateActivity.class)));
        turnButton = Ui.button(this, "Girar 90°", false, v -> app.pen.turn());
        r1.addView(calibrateButton, Ui.cell(this, true));
        r1.addView(turnButton, Ui.cell(this, false));
        penCard.addView(r1, Ui.row(this, 8));
        ratioButton = Ui.button(this, "", false, v -> { app.pen.setKeepRatio(!app.pen.keepsRatio()); refresh(); });
        penCard.addView(ratioButton, Ui.row(this, 8));
        alignButton = Ui.button(this, "", false, v -> { app.pen.setAlign((app.pen.align() + 1) % 3); refresh(); });
        penCard.addView(alignButton, Ui.row(this, 8));
        message = Ui.text(this, "", 14, Ui.ACCENT);
        message.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        penCard.addView(message, Ui.row(this, 10));
        col.addView(penCard, Ui.row(this, 12));

        LinearLayout card = Ui.card(this);
        card.addView(Ui.text(this, "Mudar a resolução", 19, Ui.TEXT));
        card.addView(Ui.text(this, "Alternativa sem Shizuku ligado. Corrige só a proporção.", 14, Ui.DIM));
        card.addView(Ui.text(this, "Área ativa da mesa (cm)", 17, Ui.TEXT), Ui.row(this, 16));
        card.addView(Ui.text(this, "Largura e altura da parte onde a caneta funciona.", 13, Ui.DIM));
        tabletW = field(app.prefs.getString("tablet_w", "16"), true, "Largura da mesa em centímetros");
        tabletH = field(app.prefs.getString("tablet_h", "10"), true, "Altura da mesa em centímetros");
        card.addView(pair(tabletW, tabletH), Ui.row(this, 8));
        card.addView(Ui.button(this, "Detectar mesa", false, v -> {
            say("Procurando a mesa…");
            app.detect(t -> {
                if (t != null && t.hasSize()) app.remember(t);
                showTablet(t);
            });
        }), Ui.row(this, 8));
        LinearLayout presets = new LinearLayout(this);
        int[][] ratios = {{16, 10}, {16, 9}, {4, 3}};
        for (int i = 0; i < ratios.length; i++) {
            int[] r = ratios[i];
            presets.addView(Ui.button(this, r[0] + ":" + r[1], false, v -> {
                tabletW.setText(String.valueOf(r[0]));
                tabletH.setText(String.valueOf(r[1]));
            }), Ui.cell(this, i == 0));
        }
        card.addView(presets, Ui.row(this, 8));

        card.addView(Ui.text(this, "Resolução a aplicar (px)", 17, Ui.TEXT), Ui.row(this, 20));
        card.addView(Ui.text(this, "Calculada pela mesa. Pode mudar à mão.", 13, Ui.DIM));
        pxW = field("", false, "Largura em pixels");
        pxH = field("", false, "Altura em pixels");
        card.addView(pair(pxW, pxH), Ui.row(this, 8));
        applyButton = Ui.button(this, "Testar por " + App.CONFIRM_SECONDS + " segundos", true, v -> doApply());
        card.addView(applyButton, Ui.row(this, 16));
        resetButton = Ui.button(this, "Voltar ao normal", false, v -> doReset());
        card.addView(resetButton, Ui.row(this, 8));
        col.addView(card, Ui.row(this, 12));

        col.addView(Ui.button(this, "Medir alcance da caneta", false,
                v -> startActivity(new Intent(this, TestActivity.class))), Ui.row(this, 12));

        Switch auto = new Switch(this);
        auto.setText("Usar a resolução salva ao conectar a mesa");
        auto.setTextSize(15);
        auto.setTextColor(Ui.TEXT);
        auto.setMinHeight(Ui.dp(this, 48));
        auto.setChecked(app.prefs.getBoolean("auto", true));
        auto.setOnCheckedChangeListener((v, on) -> app.prefs.edit().putBoolean("auto", on).apply());
        col.addView(auto, Ui.row(this, 12));

        Switch boot = new Switch(this);
        boot.setText("Voltar ao normal ao reiniciar o celular");
        boot.setTextSize(15);
        boot.setTextColor(Ui.TEXT);
        boot.setMinHeight(Ui.dp(this, 48));
        boot.setChecked(app.prefs.getBoolean("reset_on_boot", true));
        boot.setOnCheckedChangeListener((v, on) ->
                app.prefs.edit().putBoolean("reset_on_boot", on).apply());
        col.addView(boot, Ui.row(this, 4));

        TextView sos = Ui.text(this, "Se a tela ficar ruim: aperte volume para baixo durante o teste. "
                + "Pelo PC: adb shell wm size reset", 13, Ui.DIM);
        sos.setTextIsSelectable(true);
        col.addView(sos, Ui.row(this, 8));

        setContentView(root);

        TextWatcher tw = new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(Editable e) { fillFromTablet(); }
        };
        tabletW.addTextChangedListener(tw);
        tabletH.addTextChangedListener(tw);
        fillFromTablet();
    }

    private EditText field(String value, boolean decimal, String label) {
        EditText e = new EditText(this);
        e.setText(value);
        e.setTextColor(Ui.TEXT);
        e.setTextSize(18);
        e.setSingleLine();
        e.setSelectAllOnFocus(true);
        e.setContentDescription(label);
        e.setMinHeight(Ui.dp(this, 48));
        e.setInputType(InputType.TYPE_CLASS_NUMBER
                | (decimal ? InputType.TYPE_NUMBER_FLAG_DECIMAL : 0));
        if (decimal) e.setKeyListener(android.text.method.DigitsKeyListener.getInstance("0123456789.,"));
        return e;
    }

    private LinearLayout pair(EditText a, EditText b) {
        LinearLayout r = new LinearLayout(this);
        r.setGravity(android.view.Gravity.CENTER_VERTICAL);
        r.addView(a, Ui.cell(this, true));
        TextView x = Ui.text(this, "×", 18, Ui.DIM);
        x.setPadding(Ui.dp(this, 8), 0, 0, 0);
        r.addView(x);
        r.addView(b, Ui.cell(this, false));
        return r;
    }

    // ---------- ações ----------

    private void showTablet(TabletDetector.Tablet t) {
        if (t == null) {
            say("Nenhuma mesa encontrada. Confira o cabo OTG.");
        } else if (!t.hasSize()) {
            say(t.name + " não informou o tamanho. Digite a área ativa em cm"
                    + (ScreenControl.shizukuAllowed() ? "." : ", ou ligue o Shizuku e detecte de novo."));
        } else {
            String w = app.prefs.getString("tablet_w", ""), h = app.prefs.getString("tablet_h", "");
            filling = true;
            tabletW.setText(w);
            filling = false;
            tabletH.setText(h); // recalcula a resolução
            say(t.name + (t.inMm ? ": " + w + " × " + h + " cm."
                    : ": só a proporção foi informada, " + w + " × " + h + "."));
        }
    }

    private static double number(EditText e) {
        try { return Double.parseDouble(e.getText().toString().trim().replace(',', '.')); }
        catch (NumberFormatException x) { return 0; }
    }

    private void fillFromTablet() {
        if (filling) return;
        double a = number(tabletW), b = number(tabletH);
        if (a <= 0 || b <= 0) return;
        Point p = app.screen.physical();
        int[] s = Fit.insidePanel(p.x, p.y, a, b);
        pxW.setText(String.valueOf(s[0]));
        pxH.setText(String.valueOf(s[1]));
        app.prefs.edit().putString("tablet_w", tabletW.getText().toString())
                .putString("tablet_h", tabletH.getText().toString()).apply();
    }

    private void penClick() {
        if (app.pen.active) {
            app.pen.stopByUser();
            say("Correção desligada.");
        } else if (!ScreenControl.shizukuAllowed()) {
            penAfterPermission = ScreenControl.shizukuRunning();
            accessClick();
        } else startPen();
    }

    private void startPen() {
        busy = true;
        say("Ligando…");
        app.pen.start(err -> {
            busy = false;
            if (err != null) say(err);
            else say(android.provider.Settings.canDrawOverlays(this)
                    ? "Ligada. Se a direção estiver errada, toque em Calibrar."
                    : "Ligada, mas sem cursor. Permita \"Sobrepor a outros apps\" para o Tablet Scale nas "
                            + "configurações do Android e ligue de novo.");
        });
        refresh();
    }

    private void doApply() {
        if (app.pen.active) { say("Desligue a correção da caneta antes de mudar a resolução."); return; }
        int w = (int) number(pxW), h = (int) number(pxH);
        Point p = app.screen.physical();
        String bad = Fit.problem(p.x, p.y, w, h);
        if (bad != null) { say(bad); return; }
        if (!app.screen.hasPermanentAccess() && !ScreenControl.shizukuAllowed()) {
            say("Primeiro libere o acesso no cartão de cima.");
            return;
        }
        busy = true;
        say("Aplicando…");
        app.tryOut(w, h, err -> { busy = false; say(err == null ? "" : err); });
        refresh();
    }

    private void doReset() {
        busy = true;
        say("Voltando…");
        app.reset(err -> { busy = false; say(err == null ? "Tela no tamanho original." : err); });
        refresh();
    }

    private void accessClick() {
        if (!ScreenControl.shizukuRunning()) {
            Intent i = getPackageManager().getLaunchIntentForPackage("moe.shizuku.privileged.api");
            if (i != null) startActivity(i);
            else say("Não consegui abrir o Shizuku. Abra pelo ícone dele e inicie o serviço.");
        } else if (!ScreenControl.shizukuAllowed()) {
            if (Shizuku.shouldShowRequestPermissionRationale())
                say("O pedido foi negado antes. Libere o Tablet Scale dentro do Shizuku, em Aplicativos autorizados.");
            else Shizuku.requestPermission(1);
        } else grant();
    }

    private void grant() {
        if (app.screen.hasPermanentAccess()) return;
        busy = true;
        say("Liberando…");
        app.grant(err -> { busy = false; say(err == null ? "Pronto. O Shizuku não é mais necessário para trocar a resolução." : err);
            app.scheduleAuto(); });
        refresh();
    }

    private void say(String s) { app.lastMessage = s; message.setText(s); }

    private void refresh() {
        Point phys = app.screen.physical(), cur = app.screen.current();
        sizeText.setText(String.format(Locale.ROOT, phys.equals(cur)
                ? "Tela em %d × %d, tamanho original" : "Tela em %d × %d (original %d × %d)",
                cur.x, cur.y, phys.x, phys.y));

        boolean testing = app.secondsLeft > 0;
        confirmBar.setVisibility(testing ? View.VISIBLE : View.GONE);
        countdown.setText("Ficou bom? Volta sozinho em " + app.secondsLeft + " s");

        boolean ok = app.screen.hasPermanentAccess();
        accessButton.setVisibility(ok ? View.GONE : View.VISIBLE);
        if (ok) {
            accessText.setText("Resolução liberada. O Shizuku só precisa ficar ligado para corrigir a caneta.");
        } else if (!ScreenControl.shizukuRunning()) {
            accessText.setText("O Shizuku não está rodando. Inicie o serviço para usar o app.");
            accessButton.setText("Abrir Shizuku");
        } else {
            accessText.setText("Shizuku encontrado. Falta liberar o acesso.");
            accessButton.setText("Liberar acesso");
        }
        boolean pen = app.pen.active;
        penText.setText(pen ? "Ligada: " + app.pen.name()
                : "Acerta a direção, a área e a proporção em qualquer app, mantendo a pressão. "
                        + "O Shizuku precisa ficar ligado.");
        penButton.setText(pen ? "Desligar" : "Ligar correção");
        penButton.setEnabled(!busy && !testing && !app.pen.starting);
        ratioButton.setText(app.pen.keepsRatio() ? "Área: proporção da tela" : "Área: mesa inteira (estica)");
        alignButton.setText("Posição: " + new String[]{"esquerda ou topo", "centro", "direita ou base"}[app.pen.align()]);
        alignButton.setVisibility(pen && app.pen.keepsRatio() ? View.VISIBLE : View.GONE);
        for (View v : new View[]{calibrateButton, turnButton, ratioButton})
            v.setVisibility(pen ? View.VISIBLE : View.GONE);
        accessButton.setEnabled(!busy);
        applyButton.setEnabled(!busy && !testing);
        resetButton.setEnabled(!busy);
        applyButton.setAlpha(applyButton.isEnabled() ? 1f : .5f);
        message.setText(app.lastMessage);
    }

    @Override public boolean onKeyDown(int code, KeyEvent e) {
        if (app.secondsLeft > 0
                && (code == KeyEvent.KEYCODE_VOLUME_DOWN || code == KeyEvent.KEYCODE_BACK)) {
            doReset();
            return true;
        }
        return super.onKeyDown(code, e);
    }
}
