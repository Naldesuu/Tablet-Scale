package br.naldo.mesatela;

import android.app.Activity;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Monta um atalho: cada espaço recebe uma tecla, e o "+" abre mais um espaço. */
public class KeyPickerActivity extends Activity {
    static final String BUTTON = "button";
    private static final int EMPTY = 0;

    private App app;
    private String id;
    private final List<Integer> slots = new ArrayList<>();
    private int selected;
    private LinearLayout slotRows;
    private TextView hint;
    private Button save, remove;
    private final Map<Integer, Button> keys = new HashMap<>();

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        app = (App) getApplication();
        id = getIntent() == null ? null : getIntent().getStringExtra(BUTTON);
        if (id == null || !app.pen.active) { finish(); return; }
        Choice now = app.pen.buttons().get(id);
        if (now != null && now.keys != null) for (int c : now.keys) slots.add(c);
        if (slots.isEmpty()) slots.add(EMPTY);
        selected = slots.size() - 1;
        build();
        show();
    }

    private void build() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int p = Ui.dp(this, 16);

        // O atalho e os botões ficam fixos em cima; só o teclado rola.
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.VERTICAL);
        head.setPadding(p, p, p, p / 2);
        head.setBackgroundColor(Ui.CARD);
        head.addView(Ui.text(this, Buttons.name(id), 20, Ui.TEXT));
        hint = Ui.text(this, "", 14, Ui.DIM);
        hint.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        head.addView(hint, Ui.row(this, 2));
        slotRows = new LinearLayout(this);
        slotRows.setOrientation(LinearLayout.VERTICAL);
        head.addView(slotRows, Ui.row(this, 4));
        LinearLayout r = new LinearLayout(this);
        r.addView(Ui.button(this, "Cancelar", false, v -> finish()), Ui.cell(this, true));
        remove = Ui.button(this, "Tirar tecla", false, v -> removeSelected());
        r.addView(remove, Ui.cell(this, false));
        save = Ui.button(this, "Salvar", true, v -> save());
        r.addView(save, Ui.cell(this, false));
        head.addView(r, Ui.row(this, 10));
        root.addView(head);

        ScrollView scroll = new ScrollView(this);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(p, 0, p, p * 2);
        scroll.addView(col);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        for (KeyMap.Group g : KeyMap.GROUPS) {
            col.addView(Ui.text(this, g.title, 15, Ui.DIM), Ui.row(this, 18));
            LinearLayout line = null;
            for (int i = 0; i < g.keys.length; i++) {
                if (i % g.perRow == 0) {
                    line = new LinearLayout(this);
                    col.addView(line, Ui.row(this, 6));
                }
                line.addView(g.keys[i] == 0 ? new View(this) : key(g.keys[i], g.perRow), small(i % g.perRow == 0));
            }
            // Completa a última linha para as teclas não esticarem.
            for (int i = g.keys.length; i % g.perRow != 0; i++) line.addView(new View(this), small(false));
        }
        setContentView(root);
    }

    private LinearLayout.LayoutParams small(boolean first) {
        LinearLayout.LayoutParams lp = Ui.cell(this, first);
        if (!first) lp.leftMargin = Ui.dp(this, 4);
        lp.height = Ui.dp(this, 46);
        return lp;
    }

    private Button key(int code, int perRow) {
        Button b = Ui.button(this, KeyMap.name(code), false, v -> pick(code));
        b.setTextSize(perRow >= 6 ? 15 : 13);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setMinHeight(0);
        b.setPadding(0, 0, 0, 0);
        keys.put(code, b);
        return b;
    }

    // ---------- atalho ----------

    private void show() {
        slotRows.removeAllViews();
        LinearLayout line = null;
        int perRow = 4, cells = slots.size() + (slots.size() < KeyMap.MAX ? 1 : 0);
        for (int i = 0; i < cells; i++) {
            if (i % perRow == 0) {
                line = new LinearLayout(this);
                slotRows.addView(line, Ui.row(this, 6));
            }
            final int at = i;
            Button b;
            if (i == slots.size()) {
                b = Ui.button(this, "+", false, v -> addSlot());
                b.setTextSize(22);
                b.setContentDescription("Juntar mais uma tecla");
            } else {
                int c = slots.get(i);
                b = Ui.button(this, c == EMPTY ? "?" : KeyMap.name(c), false, v -> { selected = at; show(); });
                b.setTextSize(14);
                Ui.choose(b, i == selected);
                b.setContentDescription((c == EMPTY ? "Espaço vazio" : KeyMap.name(c)) + ", posição " + (i + 1));
            }
            b.setPadding(0, 0, 0, 0);
            line.addView(b, small(i % perRow == 0));
        }
        for (int i = cells; i % perRow != 0; i++) line.addView(new View(this), small(false));

        int[] now = chosen();
        hint.setText(slots.get(selected) == EMPTY ? "Escolha a tecla no teclado abaixo."
                : now.length == 1 ? "Toque no + para juntar outra tecla." : "Vai apertar " + KeyMap.combo(now) + ".");
        save.setEnabled(now.length > 0);
        save.setAlpha(now.length > 0 ? 1 : .5f);
        remove.setEnabled(slots.size() > 1 || slots.get(0) != EMPTY);
        for (Map.Entry<Integer, Button> e : keys.entrySet()) Ui.choose(e.getValue(), slots.contains(e.getKey()));
    }

    private int[] chosen() {
        int n = 0;
        int[] r = new int[slots.size()];
        for (int c : slots) if (c != EMPTY) r[n++] = c;
        return java.util.Arrays.copyOf(r, n);
    }

    private void pick(int code) {
        int already = slots.indexOf(code);
        if (already >= 0) selected = already; // a mesma tecla duas vezes não faz sentido
        else slots.set(selected, code);
        show();
    }

    private void addSlot() {
        // Reaproveita um espaço vazio, se houver.
        int empty = slots.indexOf(EMPTY);
        if (empty >= 0) selected = empty;
        else if (slots.size() < KeyMap.MAX) { slots.add(EMPTY); selected = slots.size() - 1; }
        show();
    }

    private void removeSelected() {
        slots.remove(selected);
        if (slots.isEmpty()) slots.add(EMPTY);
        selected = Math.min(selected, slots.size() - 1);
        show();
    }

    private void save() {
        int[] now = chosen();
        if (now.length > 0 && app.pen.active) app.pen.setButton(id, Choice.of(now));
        finish();
    }
}
