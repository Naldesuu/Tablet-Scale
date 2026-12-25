package br.naldo.mesatela;

import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.os.SystemClock;

/** Aparência do cursor, usada tanto na tela quanto na prévia. */
final class CursorStyle {
    static final int[] COLORS = {0xFFFF2D78, 0xFFFF7A00, 0xFFFFE100, 0xFF22E05A,
            0xFF00E5FF, 0xFF2979FF, 0xFFFFFFFF, 0xFF000000};
    static final String[] COLOR_NAMES = {"Rosa", "Laranja", "Amarelo", "Verde", "Ciano", "Azul", "Branco", "Preto"};
    static final String[] SHAPES = {"Círculo", "Ponto", "Mira", "Do arquivo"};
    static final int CUSTOM = 3;
    static final String[] TIPS = {"a do arquivo", "canto de cima", "centro"};
    static final String[] MODES = {"sempre", "some ao desenhar", "desligado"};
    static final int MIN_SIZE = 14, MAX_SIZE = 64;

    final int color, shape, sizeDp, mode;
    private final CustomCursor custom;
    private final float tipX, tipY;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

    CursorStyle(App app) {
        SharedPreferences p = app.prefs;
        color = p.getInt("cursor_color", COLORS[0]);
        int s = Math.max(0, Math.min(CUSTOM, p.getInt("cursor_shape", 0)));
        custom = s == CUSTOM ? app.custom : null;
        shape = s == CUSTOM && custom == null ? 0 : s;
        int tip = p.getInt("cursor_tip", 0);
        tipX = custom == null || tip == 2 ? .5f : tip == 1 ? 0 : custom.hotX;
        tipY = custom == null || tip == 2 ? .5f : tip == 1 ? 0 : custom.hotY;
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

    /** size é o lado maior, em pixels. */
    private float scale(float size) { return size / Math.max(custom.width, custom.height); }

    int width(int size) { return custom == null ? size : Math.max(1, Math.round(custom.width * scale(size))); }

    int height(int size) { return custom == null ? size : Math.max(1, Math.round(custom.height * scale(size))); }

    /** Distância do canto da imagem até a ponta. */
    float tipLeft(int size) { return width(size) * tipX; }

    float tipTop(int size) { return height(size) * tipY; }

    /** (cx, cy) é a posição exata da caneta. Devolve em quantos ms redesenhar, ou 0. */
    int draw(Canvas c, float cx, float cy, float size, boolean down) {
        if (custom != null)
            return custom.draw(c, cx, cy, scale(size), tipX, tipY, SystemClock.uptimeMillis(), paint);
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
        return 0;
    }
}
