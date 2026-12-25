package br.naldo.mesatela;

import android.app.Activity;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

/** Aprende área e orientação da mesa com três toques. */
public class CalibrateActivity extends Activity {
    private static final String[] NAMES = {"superior esquerdo", "superior direito", "inferior esquerdo"};
    private App app;
    private final int[][] taps = new int[3][];
    private int step;
    private TextView text;
    private Drawing drawing;
    private final PenController.Tap tap = this::tapped;
    private final Runnable stop = this::finish;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        app = (App) getApplication();
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int p = Ui.dp(this, 24);
        root.setPadding(p, p, p, p);
        root.addView(Ui.text(this, "Calibrar a mesa", 24, Ui.TEXT));
        text = Ui.text(this, "", 17, Ui.TEXT);
        text.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        root.addView(text, Ui.row(this, 12));
        drawing = new Drawing();
        root.addView(drawing, new LinearLayout.LayoutParams(-1, 0, 1));
        TextView hint = Ui.text(this, "Toque na mesa, não na tela do celular.", 14, Ui.DIM);
        hint.setGravity(Gravity.CENTER);
        root.addView(hint);
        root.addView(Ui.button(this, "Cancelar", false, v -> finish()), Ui.row(this, 16));
        setContentView(root);
        show("");
    }

    @Override protected void onStart() {
        super.onStart();
        if (!app.pen.active) { finish(); return; }
        app.pen.onTap = tap;
        app.pen.onStop = stop;
        app.pen.calibrating(true);
    }

    @Override protected void onStop() {
        // Outra tela de calibração pode já ter assumido.
        if (app.pen.onTap == tap) {
            app.pen.onTap = null;
            app.pen.onStop = null;
            app.pen.calibrating(false);
        }
        super.onStop();
    }

    private void show(String before) {
        text.setText(before + "Deixe a mesa e o celular na posição em que vai desenhar. Com a caneta, toque no canto "
                + NAMES[step] + " da área ativa. (" + (step + 1) + " de 3)");
        drawing.invalidate();
    }

    private void tapped(int x, int y) {
        taps[step++] = new int[]{x, y};
        if (step < 3) { show(""); return; }
        step = 0;
        Corners c = Corners.fromTaps(app.pen.device(), taps[0], taps[1], taps[2]);
        if (c == null) {
            show("Os cantos não bateram. Vamos de novo.\n\n");
            return;
        }
        if (!app.pen.active) { finish(); return; }
        boolean kept = app.pen.setCorners(c);
        Toast.makeText(this, kept ? "Mesa calibrada"
                : "Mesa calibrada nesta posição. A direção automática foi desligada.", Toast.LENGTH_LONG).show();
        finish();
    }

    private final class Drawing extends View {
        private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG), dot = new Paint(Paint.ANTI_ALIAS_FLAG);

        Drawing() {
            super(CalibrateActivity.this);
            line.setStyle(Paint.Style.STROKE);
            line.setStrokeWidth(Ui.dp(getContext(), 3));
            line.setColor(Ui.DIM);
            dot.setColor(Ui.ACCENT);
        }

        @Override protected void onDraw(Canvas c) {
            float s = Math.min(getWidth(), getHeight()) * .6f;
            float l = (getWidth() - s) / 2, t = (getHeight() - s) / 2;
            c.drawRoundRect(l, t, l + s, t + s, s * .05f, s * .05f, line);
            c.drawCircle(step == 1 ? l + s : l, step == 2 ? t + s : t, Ui.dp(getContext(), 14), dot);
        }
    }
}
