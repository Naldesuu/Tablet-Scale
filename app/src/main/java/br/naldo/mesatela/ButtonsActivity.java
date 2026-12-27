package br.naldo.mesatela;

import android.app.Activity;
import android.os.Bundle;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.HashMap;
import java.util.Map;

/** Reconhece os botões da mesa e escolhe o que cada um faz. */
public class ButtonsActivity extends Activity {
    private App app;
    private LinearLayout list;
    private TextView empty;
    private final Map<String, TextView> names = new HashMap<>();
    private final PenController.ButtonSeen seen = this::pressed;
    private final Runnable stop = this::finish;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        app = (App) getApplication();
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        ScrollView scroll = new ScrollView(this);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        int p = Ui.dp(this, 16);
        col.setPadding(p, p, p, p * 2);
        scroll.addView(col);
        col.addView(Ui.text(this, "Botões da mesa", 26, Ui.TEXT));
        col.addView(Ui.text(this, "Aperte cada botão da mesa e da caneta, com a caneta perto da mesa. "
                + "Gire a roda, se houver. Eles aparecem aqui; depois escolha o que cada um faz.",
                15, Ui.DIM), Ui.row(this, 4));

        empty = Ui.text(this, "Nenhum botão reconhecido ainda. Se nada aparecer ao apertar, "
                + "a mesa não envia esse botão ao Android.", 15, Ui.ACCENT);
        col.addView(empty, Ui.row(this, 20));
        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        col.addView(list, Ui.row(this, 8));

        col.addView(Ui.text(this, "Em \"Segurar e arrastar\", segure o botão e mova a caneta, encostada ou no ar. "
                + "Enquanto isso ela não risca.", 14, Ui.DIM), Ui.row(this, 20));
        col.addView(Ui.button(this, "Pronto", true, v -> finish()), Ui.row(this, 16));
        col.addView(Ui.button(this, "Esquecer todos os botões", false, v -> {
            app.pen.forgetButtons();
            fill();
        }), Ui.row(this, 8));
        setContentView(scroll);
        fill();
    }

    @Override protected void onStart() {
        super.onStart();
        if (!app.pen.active) { finish(); return; }
        app.pen.onButton = seen;
        app.pen.onStop = stop;
        app.pen.sendButtons();
    }

    @Override protected void onStop() {
        // Outra tela igual pode já ter assumido.
        if (app.pen.onButton == seen) {
            app.pen.onButton = null;
            if (app.pen.onStop == stop) app.pen.onStop = null;
            app.pen.sendButtons();
        }
        super.onStop();
    }

    private void pressed(String id, boolean down) {
        if (!names.containsKey(id)) fill();
        final TextView t = names.get(id);
        if (t == null) return;
        if (down) t.setTextColor(Ui.ACCENT);
        // A roda solta no mesmo instante; assim o destaque dá para ver.
        else app.main.postDelayed(() -> t.setTextColor(Ui.TEXT), 250);
    }

    private void fill() {
        list.removeAllViews();
        names.clear();
        for (Map.Entry<String, Integer> e : app.pen.buttons().entrySet()) {
            final String id = e.getKey();
            LinearLayout card = Ui.card(this);
            TextView name = Ui.text(this, Buttons.name(id), 17, Ui.TEXT);
            names.put(id, name);
            card.addView(name);
            Button action = Ui.button(this, Actions.NAMES[e.getValue()], false, null);
            action.setContentDescription(Buttons.name(id) + ": " + Actions.NAMES[e.getValue()]);
            action.setOnClickListener(v -> choose(id));
            card.addView(action, Ui.row(this, 8));
            list.addView(card, Ui.row(this, 10));
        }
        empty.setVisibility(names.isEmpty() ? View.VISIBLE : View.GONE);
    }

    private void choose(String id) {
        new android.app.AlertDialog.Builder(this).setTitle(Buttons.name(id))
                .setItems(Actions.NAMES, (d, at) -> {
                    app.pen.setButton(id, at);
                    fill();
                }).show();
    }
}
