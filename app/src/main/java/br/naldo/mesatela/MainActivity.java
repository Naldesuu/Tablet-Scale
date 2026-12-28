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
import android.widget.SeekBar;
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
    private Button penButton, calibrateButton, ratioButton, sideLeft, sideRight;
    private TabletView tablet;
    private TextView areaSize, areaPercent, areaWarning;
    private View areaCard, directionCard, buttonsCard;
    private TextView buttonsText;
    private LinearLayout sides;
    private Switch autoSwitch;
    private ScrollView scroll;
    private Runnable showShape;
    private final Runnable onChange = this::refresh;
    private final App.OnTablet onTablet = this::showTablet;
    private LinearLayout directions;
    private final DirectionView[] direction = new DirectionView[4];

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
        app.onChange = onChange;
        app.onTablet = onTablet;
    }

    @Override protected void onDestroy() {
        Shizuku.removeBinderReceivedListener(binderOn);
        Shizuku.removeBinderDeadListener(binderOff);
        Shizuku.removeRequestPermissionResultListener(permission);
        // Ao fechar e reabrir rápido, a tela nova chega antes deste ponto.
        if (app.onChange == onChange) app.onChange = null;
        if (app.onTablet == onTablet) app.onTablet = null;
        super.onDestroy();
    }

    @Override protected void onResume() {
        super.onResume();
        app.visible = true;
        app.pen.watch(tablet);
        app.pen.updateMini();
        app.pen.retryCursor();
        refresh();
        app.scheduleAuto();
    }

    @Override protected void onPause() {
        app.visible = false;
        app.pen.unwatch(tablet);
        app.pen.updateMini();
        super.onPause();
    }

    /** A densidade pode ter mudado: refaz a tela mantendo o que foi digitado. */
    @Override public void onConfigurationChanged(Configuration c) {
        super.onConfigurationChanged(c);
        String w = pxW.getText().toString(), h = pxH.getText().toString();
        // Conectar a mesa também passa por aqui: não pode jogar a pessoa para o topo.
        final int at = scroll.getScrollY();
        build();
        scroll.post(() -> scroll.scrollTo(0, at));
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

        scroll = new ScrollView(this);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(p, p, p, p * 2);
        col.setFocusableInTouchMode(true); // evita que um campo de texto roube o foco ao abrir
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
        message = Ui.text(this, "", 14, Ui.ACCENT);
        message.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        penCard.addView(message, Ui.row(this, 10));
        col.addView(penCard, Ui.row(this, 12));
        areaCard = buildAreaCard();
        directionCard = buildDirectionCard();
        buttonsCard = buildButtonsCard();
        Configuration conf = getResources().getConfiguration();
        if (conf.screenWidthDp >= 560 && conf.screenWidthDp > conf.screenHeightDp) {
            // Celular deitado: lado a lado.
            LinearLayout pair = new LinearLayout(this);
            pair.setBaselineAligned(false);
            pair.addView(areaCard, new LinearLayout.LayoutParams(0, -2, 1.3f));
            pair.addView(directionCard, Ui.cell(this, false));
            col.addView(pair, Ui.row(this, 12));
        } else {
            col.addView(areaCard, Ui.row(this, 12));
            col.addView(directionCard, Ui.row(this, 12));
        }
        col.addView(buttonsCard, Ui.row(this, 12));
        col.addView(cursorCard(), Ui.row(this, 12));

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

    private View buildAreaCard() {
        LinearLayout card = Ui.card(this);
        card.addView(Ui.text(this, "Área da mesa", 19, Ui.TEXT));
        card.addView(Ui.text(this, "Segure a mesa como no desenho. A barra branca marca o lado de cima dela.",
                13, Ui.DIM));
        if (tablet != null) app.pen.unwatch(tablet);
        tablet = app.pen.newView(this);
        tablet.setContentDescription("Área usada da mesa. Arraste com o dedo para mudar de lugar.");
        if (app.visible) app.pen.watch(tablet);
        card.addView(tablet, sized(Ui.row(this, 10), 270));
        LinearLayout r = new LinearLayout(this);
        areaSize = Ui.text(this, "", 15, Ui.TEXT);
        areaPercent = Ui.text(this, "", 15, Ui.TEXT);
        areaPercent.setGravity(android.view.Gravity.END);
        r.addView(areaSize, Ui.cell(this, true));
        r.addView(areaPercent, Ui.cell(this, false));
        card.addView(r, Ui.row(this, 8));
        areaWarning = Ui.text(this, "", 14, Ui.ACCENT);
        card.addView(areaWarning, Ui.row(this, 8));
        ratioButton = Ui.button(this, "", false, v -> { app.pen.setKeepRatio(!app.pen.keepsRatio()); refresh(); });
        card.addView(ratioButton, Ui.row(this, 10));
        calibrateButton = Ui.button(this, "Calibrar pelos cantos", false,
                v -> startActivity(new Intent(this, CalibrateActivity.class)));
        card.addView(calibrateButton, Ui.row(this, 8));
        return card;
    }

    private View buildDirectionCard() {
        LinearLayout card = Ui.card(this);
        autoSwitch = toggle("Direção automática", app.pen.isAuto(), on -> { app.pen.setAuto(on); refresh(); });
        card.addView(autoSwitch);
        card.addView(Ui.text(this, "Segue a orientação da tela do celular.", 13, Ui.DIM));
        sides = new LinearLayout(this);
        sides.setOrientation(LinearLayout.VERTICAL);
        sides.addView(Ui.text(this, "Quando precisar virar, o lado de cima da mesa fica para a:", 14, Ui.DIM));
        LinearLayout r = new LinearLayout(this);
        // Virar a mesa para a direita põe o lado esquerdo dela no topo da tela, e vice-versa.
        sideLeft = Ui.button(this, "Esquerda", false, v -> { app.pen.setSide(3); refresh(); });
        sideRight = Ui.button(this, "Direita", false, v -> { app.pen.setSide(1); refresh(); });
        r.addView(sideLeft, Ui.cell(this, true));
        r.addView(sideRight, Ui.cell(this, false));
        sides.addView(r, Ui.row(this, 8));
        card.addView(sides, Ui.row(this, 12));
        directions = directionPicker();
        card.addView(directions, Ui.row(this, 12));

        final Button corner = Ui.button(this, "", false, null);
        final String[] corners = {"embaixo, à direita", "embaixo, à esquerda", "em cima, à direita", "em cima, à esquerda"};
        corner.setText("Canto: " + corners[app.pen.miniCorner()]);
        corner.setVisibility(app.pen.hasMini() ? View.VISIBLE : View.GONE);
        corner.setOnClickListener(v -> {
            int next = (app.pen.miniCorner() + 1) % 4;
            app.pen.setMiniCorner(next);
            corner.setText("Canto: " + corners[next]);
        });
        card.addView(toggle("Miniatura", app.pen.hasMini(), on -> {
            app.pen.setMini(on);
            corner.setVisibility(on ? View.VISIBLE : View.GONE);
        }), Ui.row(this, 16));
        card.addView(Ui.text(this, "Mostra a área por cima dos outros apps. A caneta passa por ela.", 13, Ui.DIM));
        card.addView(corner, Ui.row(this, 8));
        return card;
    }

    private View buildButtonsCard() {
        LinearLayout card = Ui.card(this);
        card.addView(Ui.text(this, "Botões da mesa", 19, Ui.TEXT));
        buttonsText = Ui.text(this, "", 14, Ui.DIM);
        card.addView(buttonsText, Ui.row(this, 4));
        card.addView(Ui.button(this, "Configurar botões", false,
                v -> startActivity(new Intent(this, ButtonsActivity.class))), Ui.row(this, 10));
        return card;
    }

    private void refreshButtons() {
        StringBuilder s = new StringBuilder();
        for (java.util.Map.Entry<String, Choice> e : app.pen.buttons().entrySet())
            if (!e.getValue().isDefault()) s.append(s.length() > 0 ? "\n" : "")
                    .append(Buttons.name(e.getKey())).append(": ").append(e.getValue().name());
        buttonsText.setText(s.length() > 0 ? s : "Use os botões da mesa e da caneta para dar zoom, girar, desfazer ou fazer qualquer atalho de teclado.");
    }

    private interface Toggled { void to(boolean on); }

    private Switch toggle(String title, boolean on, Toggled t) {
        Switch s = new Switch(this);
        s.setText(title);
        s.setTextSize(18);
        s.setTextColor(Ui.TEXT);
        s.setMinHeight(Ui.dp(this, 48));
        s.setChecked(on);
        s.setOnCheckedChangeListener((v, now) -> t.to(now));
        return s;
    }

    private void refreshArea() {
        int now = app.pen.direction();
        boolean auto = app.pen.isAuto();
        sides.setVisibility(auto ? View.VISIBLE : View.GONE);
        directions.setVisibility(auto ? View.GONE : View.VISIBLE);
        if (autoSwitch.isChecked() != auto) autoSwitch.setChecked(auto);
        Ui.choose(sideLeft, app.pen.side() == 3);
        Ui.choose(sideRight, app.pen.side() == 1);
        double best = 0, used = 0;
        int bestDirection = 0;
        for (int i = 0; i < 4; i++) {
            direction[i].setRatio(app.pen.tabletRatio());
            direction[i].setChosen(i == now);
            double[] a = app.pen.areaFor(i);
            double part = a[2] * a[3];
            if (i == now) used = part;
            if (part > best + .001) { best = part; bestDirection = i; }
        }
        double[] cm = app.pen.areaCentimeters();
        areaSize.setText(cm == null ? "" : String.format(new Locale("pt", "BR"), "Usa %.1f × %.1f cm", cm[0], cm[1]));
        areaPercent.setText(Math.round(used * 100) + "% da mesa");
        boolean wasting = best - used > .15;
        areaWarning.setVisibility(wasting ? View.VISIBLE : View.GONE);
        if (wasting) areaWarning.setText("Boa parte da mesa está sobrando. Na "
                + (bestDirection % 2 == 0 ? "vertical" : "horizontal") + ", o uso sobe para "
                + Math.round(best * 100) + "%.");
        tablet.invalidate();
    }

    /** Quatro desenhos, em duas linhas: para que lado da mesa fica o topo da tela. */
    private LinearLayout directionPicker() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.addView(Ui.text(this, "Direção da tela na mesa", 16, Ui.TEXT));
        box.addView(Ui.text(this, "A seta mostra o topo da tela. O retângulo pintado é a parte da mesa que funciona.",
                13, Ui.DIM));
        int[] order = {0, 2, 1, 3};
        String[] names = {"Vertical para cima", "Horizontal esquerda", "Vertical para baixo", "Horizontal direita"};
        LinearLayout line = null;
        for (int i = 0; i < 4; i++) {
            final int d = order[i];
            if (i % 2 == 0) {
                line = new LinearLayout(this);
                box.addView(line, Ui.row(this, 8));
            }
            LinearLayout cell = new LinearLayout(this);
            cell.setOrientation(LinearLayout.VERTICAL);
            direction[d] = new DirectionView(this, d, app.pen.tabletRatio(), app.pen::areaFor);
            direction[d].setContentDescription(names[d]);
            direction[d].setOnClickListener(v -> { app.pen.setDirection(d); refresh(); });
            cell.addView(direction[d], new LinearLayout.LayoutParams(-1, Ui.dp(this, 92)));
            TextView t = Ui.text(this, names[d], 13, Ui.DIM);
            t.setGravity(android.view.Gravity.CENTER);
            cell.addView(t, Ui.row(this, 4));
            line.addView(cell, Ui.cell(this, i % 2 == 0));
        }
        return box;
    }

    private LinearLayout cursorCard() {
        LinearLayout card = Ui.card(this);
        card.addView(Ui.text(this, "Cursor", 19, Ui.TEXT));
        // Metade clara e metade escura, para ver o cursor nos dois fundos.
        View preview = new View(this) {
            private final android.graphics.Paint bg = new android.graphics.Paint();
            @Override protected void onDraw(android.graphics.Canvas c) {
                float half = getWidth() / 2f;
                bg.setColor(0xFFFFFFFF);
                c.drawRect(0, 0, half, getHeight(), bg);
                bg.setColor(0xFF000000);
                c.drawRect(half, 0, getWidth(), getHeight(), bg);
                CursorStyle s = new CursorStyle(app);
                int size = Ui.dp(getContext(), s.sizeDp);
                // Centraliza a imagem inteira, esteja a ponta onde estiver.
                float x = half / 2 - s.width(size) / 2f + s.tipLeft(size);
                float y = getHeight() / 2f - s.height(size) / 2f + s.tipTop(size);
                int wait = s.draw(c, x, y, size, false);
                s.draw(c, x + half, y, size, false);
                if (wait > 0 && isShown()) postInvalidateDelayed(wait);
            }
        };
        card.addView(preview, sized(Ui.row(this, 10), 80));
        final Runnable changed = () -> { preview.invalidate(); app.pen.restyle(); };

        final Button mode = Ui.button(this, "", false, null);
        mode.setText("Mostrar: " + CursorStyle.MODES[new CursorStyle(app).mode]);
        mode.setOnClickListener(v -> {
            int next = (new CursorStyle(app).mode + 1) % CursorStyle.MODES.length;
            app.prefs.edit().putInt("cursor_mode", next).apply();
            mode.setText("Mostrar: " + CursorStyle.MODES[next]);
            changed.run();
        });
        card.addView(mode, Ui.row(this, 12));

        final TextView colorName = Ui.text(this, "", 15, Ui.TEXT);
        card.addView(colorName, Ui.row(this, 12));
        LinearLayout colors = null;
        final LinearLayout[] rows = new LinearLayout[(CursorStyle.COLORS.length + 3) / 4];
        final View[] dots = new View[CursorStyle.COLORS.length];
        final Runnable mark = () -> {
            int now = new CursorStyle(app).color;
            for (int i = 0; i < dots.length; i++) {
                boolean on = CursorStyle.COLORS[i] == now;
                android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
                g.setCornerRadius(Ui.dp(this, 10));
                g.setColor(CursorStyle.COLORS[i]);
                g.setStroke(Ui.dp(this, on ? 4 : 1), on ? Ui.ACCENT : Ui.LINE);
                dots[i].setBackground(g);
                dots[i].setSelected(on);
                if (on) colorName.setText("Cor: " + CursorStyle.COLOR_NAMES[i]);
            }
        };
        for (int i = 0; i < dots.length; i++) {
            if (i % 4 == 0) {
                colors = new LinearLayout(this);
                rows[i / 4] = colors;
                card.addView(colors, Ui.row(this, 8));
            }
            final int color = CursorStyle.COLORS[i];
            dots[i] = new View(this);
            dots[i].setContentDescription(CursorStyle.COLOR_NAMES[i]);
            dots[i].setOnClickListener(v -> {
                app.prefs.edit().putInt("cursor_color", color).apply();
                mark.run();
                changed.run();
            });
            LinearLayout.LayoutParams lp = Ui.cell(this, i % 4 == 0);
            lp.height = Ui.dp(this, 44);
            colors.addView(dots[i], lp);
        }
        mark.run();

        final Button shape = Ui.button(this, "", false, null);
        final Button tip = Ui.button(this, "", false, null);
        final TextView fileName = Ui.text(this, "", 14, Ui.DIM);
        final LinearLayout[] colorRows = rows;
        showShape = () -> {
            boolean own = new CursorStyle(app).shape == CursorStyle.CUSTOM;
            shape.setText("Formato: " + CursorStyle.SHAPES[new CursorStyle(app).shape]);
            tip.setText("Ponta: " + CursorStyle.TIPS[app.prefs.getInt("cursor_tip", 0) % CursorStyle.TIPS.length]);
            fileName.setText("Usando " + app.prefs.getString("cursor_name", ""));
            tip.setVisibility(own ? View.VISIBLE : View.GONE);
            fileName.setVisibility(own ? View.VISIBLE : View.GONE);
            colorName.setVisibility(own ? View.GONE : View.VISIBLE);
            for (LinearLayout row : colorRows) row.setVisibility(own ? View.GONE : View.VISIBLE);
            changed.run();
        };
        shape.setOnClickListener(v -> {
            int count = app.custom == null ? CursorStyle.CUSTOM : CursorStyle.CUSTOM + 1;
            app.prefs.edit().putInt("cursor_shape", (new CursorStyle(app).shape + 1) % count).apply();
            showShape.run();
        });
        tip.setOnClickListener(v -> {
            app.prefs.edit().putInt("cursor_tip",
                    (app.prefs.getInt("cursor_tip", 0) + 1) % CursorStyle.TIPS.length).apply();
            showShape.run();
        });
        card.addView(shape, Ui.row(this, 12));
        card.addView(Ui.button(this, "Usar um ponteiro do Windows", false, v -> pickCursor()), Ui.row(this, 8));
        card.addView(Ui.text(this, "Aceita .cur, .ani, .png ou um .zip com vários.", 13, Ui.DIM), Ui.row(this, 4));
        card.addView(fileName, Ui.row(this, 4));
        card.addView(tip, Ui.row(this, 8));
        showShape.run();

        card.addView(Ui.text(this, "Tamanho", 15, Ui.TEXT), Ui.row(this, 12));
        SeekBar size = new SeekBar(this);
        size.setContentDescription("Tamanho do cursor");
        size.setMax(CursorStyle.MAX_SIZE - CursorStyle.MIN_SIZE);
        size.setProgress(new CursorStyle(app).sizeDp - CursorStyle.MIN_SIZE);
        size.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar b, int v, boolean user) {
                if (!user) return;
                app.prefs.edit().putInt("cursor_size", v + CursorStyle.MIN_SIZE).apply();
                changed.run();
            }
            @Override public void onStartTrackingTouch(SeekBar b) {}
            @Override public void onStopTrackingTouch(SeekBar b) {}
        });
        card.addView(size, sized(Ui.row(this, 4), 48));
        return card;
    }

    // ---------- ponteiro do usuário ----------

    private static final int PICK_CURSOR = 7;

    private void pickCursor() {
        // Tipo livre: o Android não conhece .cur nem .ani e os esconderia.
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        try { startActivityForResult(i, PICK_CURSOR); }
        catch (android.content.ActivityNotFoundException e) { say("Este celular não tem um seletor de arquivos."); }
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != PICK_CURSOR || result != RESULT_OK || data == null || data.getData() == null) return;
        final android.net.Uri uri = data.getData();
        final java.util.List<CustomCursor.Item> found = new java.util.ArrayList<>();
        say("Abrindo o ponteiro…");
        app.background(() -> {
            try (java.io.InputStream in = getContentResolver().openInputStream(uri)) {
                if (in == null) throw new java.io.IOException();
                found.addAll(CustomCursor.open(fileName(uri), CustomCursor.readAll(in, CustomCursor.MAX_FILE)));
            } catch (CursorFile.Bad e) {
                throw new ScreenControl.ScreenException(e.getMessage());
            } catch (java.io.IOException | RuntimeException e) {
                throw new ScreenControl.ScreenException("Não consegui ler esse arquivo.");
            }
        }, err -> {
            if (err != null) say(err);
            else if (found.size() == 1) useCursor(found.get(0));
            else if (!isFinishing() && !isDestroyed()) { say(""); chooseFrom(found); }
        });
    }

    private String fileName(android.net.Uri uri) {
        try (android.database.Cursor c = getContentResolver().query(uri,
                new String[]{android.provider.OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (c != null && c.moveToFirst() && c.getString(0) != null) return c.getString(0);
        } catch (RuntimeException ignored) { /* o nome é só enfeite */ }
        return "ponteiro";
    }

    private void useCursor(CustomCursor.Item item) {
        app.useCursor(item, err -> {
            say(err == null ? "Ponteiro trocado." : err);
            showShape.run();
        });
    }

    /** Lista do pacote, com a imagem de cada ponteiro. */
    private void chooseFrom(java.util.List<CustomCursor.Item> items) {
        final int side = Ui.dp(this, 40);
        android.widget.ArrayAdapter<CustomCursor.Item> list =
                new android.widget.ArrayAdapter<CustomCursor.Item>(this, 0, items) {
            private final java.util.Map<Integer, CustomCursor> seen = new java.util.HashMap<>();
            @Override public View getView(int at, View old, android.view.ViewGroup parent) {
                CustomCursor c = seen.get(at);
                if (c == null && !seen.containsKey(at)) {
                    try { c = CustomCursor.read(getItem(at).raw); } catch (CursorFile.Bad ignored) { }
                    seen.put(at, c);
                }
                final CustomCursor cursor = c;
                LinearLayout row = new LinearLayout(getContext());
                row.setGravity(android.view.Gravity.CENTER_VERTICAL);
                int p = Ui.dp(getContext(), 12);
                row.setPadding(p * 2, p, p * 2, p);
                View image = new View(getContext()) {
                    private final android.graphics.Paint paint = new android.graphics.Paint();
                    @Override protected void onDraw(android.graphics.Canvas g) {
                        if (cursor == null) return;
                        float s = (float) getWidth() / Math.max(cursor.width, cursor.height);
                        cursor.draw(g, getWidth() / 2f, getHeight() / 2f, s, .5f, .5f, 0, paint);
                    }
                };
                image.setBackgroundColor(0xFF7B8594);
                row.addView(image, new LinearLayout.LayoutParams(side, side));
                TextView name = Ui.text(getContext(), getItem(at).name + (cursor == null ? " (não abre)"
                        : cursor.animated() ? " (animado)" : ""), 15, Ui.TEXT);
                name.setPadding(p, 0, 0, 0);
                row.addView(name, new LinearLayout.LayoutParams(0, -2, 1));
                return row;
            }
        };
        new android.app.AlertDialog.Builder(this).setTitle("Escolha o ponteiro")
                .setAdapter(list, (d, at) -> useCursor(items.get(at)))
                .setNegativeButton("Cancelar", null).show();
    }

    private LinearLayout.LayoutParams sized(LinearLayout.LayoutParams lp, int dp) {
        lp.height = Ui.dp(this, dp);
        return lp;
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
            else say(app.pen.hasCursor() || android.provider.Settings.canDrawOverlays(this)
                    ? "Ligada. Segure a mesa como no desenho abaixo."
                    : "Ligada, mas sem cursor. Permita \"Sobrepor a outros apps\" para o Tablet Scale nas "
                            + "configurações do Android e volte aqui.");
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
        areaCard.setVisibility(pen ? View.VISIBLE : View.GONE);
        directionCard.setVisibility(pen ? View.VISIBLE : View.GONE);
        buttonsCard.setVisibility(pen ? View.VISIBLE : View.GONE);
        if (pen) { refreshArea(); refreshButtons(); }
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
