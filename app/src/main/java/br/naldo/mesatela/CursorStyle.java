package br.naldo.mesatela;

import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;

/** Aparência do cursor, usada tanto na tela quanto na prévia. */
final class CursorStyle {
    static final int[] COLORS = {0xFFFF2D78, 0xFFFF7A00, 0xFFFFE100, 0xFF22E05A,
            0xFF00E5FF, 0xFF2979FF, 0xFFFFFFFF, 0xFF000000};
    static final String[] COLOR_NAMES = {"Rosa", "Laranja", "Amarelo", "Verde", "Ciano", "Azul", "Branco", "Preto"};
    static final String[] SHAPES = {"Círculo", "Ponto", "Mira"};
    static final String[] MODES = {"sempre", "some ao desenhar", "desligado"};
    static final int MIN_SIZE = 14, MAX_SIZE = 64;

    final int color, shape, sizeDp, mode;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

    CursorStyle(SharedPreferences p) {
        color = p.getInt("cursor_color", COLORS[0]);
        shape = Math.max(0, Math.min(SHAPES.length - 1, p.getInt("cursor_shape", 0)));
        mode = Math.max(0, Math.min(MODES.length - 1, p.getInt("cursor_mode", 0)));
        sizeDp = Math.max(MIN_SIZE, Math.min(MAX_SIZE, p.getInt("cursor_size", 32)));
    }

    /** Preto sobre cor clara, branco sobre cor escura: o cursor aparece em qualquer fundo. */
    static int outline(int c) {
        double light = .299 * Color.red(c) + .587 * Color.green(c) + .114 * Color.blue(c);
        return light > 110 ? 0xFF000000 : 0xFFFFFFFF;
    }

    boolean shows(boolean penNear, boolean drawing) {
        return penNear && (mode == 0 || mode == 1 && !drawing);
    }

    /** O centro do desenho é sempre a posição exata da caneta. */
    void draw(Canvas c, float cx, float cy, float size, boolean down) {
        float edge = Math.max(1.5f, size * .05f), line = Math.max(2.5f, size * .11f);
        float r = (size - line) / 2 - edge;
        if (down) r *= .8f;
        for (int pass = 0; pass < 2; pass++) {
            float extra = pass == 0 ? edge : 0;
            paint.setColor(pass == 0 ? outline(color) : color);
            paint.setStrokeWidth(line + 2 * extra);
            if (shape == 1) {
                paint.setStyle(Paint.Style.FILL);
                c.drawCircle(cx, cy, r * .75f + extra, paint);
                continue;
            }
            paint.setStyle(Paint.Style.STROKE);
            if (shape == 0) {
                c.drawCircle(cx, cy, r, paint);
            } else {
                float gap = r * .35f;
                c.drawLine(cx - r - extra, cy, cx - gap + extra, cy, paint);
                c.drawLine(cx + gap - extra, cy, cx + r + extra, cy, paint);
                c.drawLine(cx, cy - r - extra, cx, cy - gap + extra, paint);
                c.drawLine(cx, cy + gap - extra, cx, cy + r + extra, paint);
            }
            paint.setStyle(Paint.Style.FILL);
            c.drawCircle(cx, cy, line * .6f + extra, paint);
        }
    }
}
