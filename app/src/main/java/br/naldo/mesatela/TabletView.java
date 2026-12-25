package br.naldo.mesatela;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.drawable.GradientDrawable;
import android.view.MotionEvent;
import android.view.View;

/** A mesa na posição em que deve ser segurada, com a área usada e a caneta ao vivo. */
final class TabletView extends View {
    interface Source {
        /** Lado da mesa em que está o topo da tela: 0 cima, 1 esquerda, 2 baixo, 3 direita. */
        int direction();
        /** Largura dividida pela altura, já na posição de uso. */
        double heldRatio();
        /** {x, y, largura, altura} da área, em frações da mesa na posição de uso. */
        double[] area();
        int color();
        /** Nova posição da área: 0 = esquerda ou cima, 1 = direita ou baixo. */
        void moveTo(float align);
    }

    private static final int TRAIL = 48;

    private final Source source;
    private final boolean mini;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float[] trail = new float[TRAIL * 2];
    private int count;
    private float penX, penY, left, top, wide, high;
    private boolean penVisible;
    private float grabAt, grabAlign;

    TabletView(Context c, Source source, boolean mini) {
        super(c);
        this.source = source;
        this.mini = mini;
        if (mini) {
            GradientDrawable g = new GradientDrawable();
            g.setCornerRadius(Ui.dp(c, 12));
            g.setColor(Ui.CARD);
            setBackground(g);
        }
    }

    /** Posição da caneta em frações da tela. */
    void pen(float fx, float fy, boolean visible, boolean down) {
        penX = fx;
        penY = fy;
        penVisible = visible;
        if (down) {
            if (count == TRAIL) System.arraycopy(trail, 2, trail, 0, --count * 2);
            trail[count * 2] = fx;
            trail[count * 2 + 1] = fy;
            count++;
        } else count = 0;
        invalidate();
    }

    private void fill(int color) { paint.setStyle(Paint.Style.FILL); paint.setColor(color); }

    private void stroke(int color, float width) {
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(width);
        paint.setColor(color);
    }

    @Override protected void onDraw(Canvas c) {
        float d = Ui.dp(getContext(), 1), rim = d * (mini ? 5 : 10), mark = d * (mini ? 3 : 5);
        float pad = rim + mark + d * (mini ? 6 : 4);
        double ratio = source.heldRatio();
        wide = getWidth() - 2 * pad;
        high = getHeight() - 2 * pad;
        if (wide <= 0 || high <= 0) return;
        if (wide / high > ratio) wide = (float) (high * ratio); else high = (float) (wide / ratio);
        left = (getWidth() - wide) / 2;
        top = (getHeight() - high) / 2;
        float right = left + wide, bottom = top + high;

        // Corpo da mesa e a barra que marca o lado de cima dela.
        fill(0xFF333B47);
        c.drawRoundRect(left - rim, top - rim, right + rim, bottom + rim, rim, rim, paint);
        fill(Ui.TEXT);
        float cx = (left + right) / 2, cy = (top + bottom) / 2, half = Math.min(wide, high) * .22f;
        switch (source.direction()) {
            case 0: c.drawRect(cx - half, top - rim - mark, cx + half, top - rim, paint); break;
            case 1: c.drawRect(right + rim, cy - half, right + rim + mark, cy + half, paint); break;
            case 2: c.drawRect(cx - half, bottom + rim, cx + half, bottom + rim + mark, paint); break;
            default: c.drawRect(left - rim - mark, cy - half, left - rim, cy + half, paint);
        }
        fill(Ui.BG);
        c.drawRect(left, top, right, bottom, paint);

        double[] a = source.area();
        float x = left + (float) a[0] * wide, y = top + (float) a[1] * high;
        float w = (float) a[2] * wide, h = (float) a[3] * high;
        fill(0x40FFB454);
        c.drawRect(x, y, x + w, y + h, paint);
        stroke(Ui.ACCENT, d * (mini ? 1.5f : 2));
        c.drawRect(x, y, x + w, y + h, paint);
        fill(Ui.ACCENT);
        float bar = Math.min(w * .3f, d * 40);
        c.drawRect(x + w / 2 - bar / 2, y + d * (mini ? 3 : 7), x + w / 2 + bar / 2, y + d * (mini ? 5 : 11), paint);
        if (!mini) {
            paint.setTextSize(Ui.dp(getContext(), 13));
            paint.setTextAlign(Paint.Align.CENTER);
            c.drawText("topo", x + w / 2, y + d * 26, paint);
        }

        stroke(Ui.TEXT, d * (mini ? 1.2f : 2.5f));
        paint.setStrokeCap(Paint.Cap.ROUND);
        for (int i = 1; i < count; i++)
            c.drawLine(x + trail[2 * i - 2] * w, y + trail[2 * i - 1] * h,
                    x + trail[2 * i] * w, y + trail[2 * i + 1] * h, paint);
        paint.setStrokeCap(Paint.Cap.BUTT);
        if (penVisible) {
            float px = x + penX * w, py = y + penY * h, r = d * (mini ? 3.5f : 7);
            fill(CursorStyle.outline(source.color()));
            c.drawCircle(px, py, r + d * 1.5f, paint);
            fill(source.color());
            c.drawCircle(px, py, r, paint);
        }
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        // Só o dedo arrasta: com a caneta, a área fugiria debaixo dela.
        if (mini || e.getToolType(0) != MotionEvent.TOOL_TYPE_FINGER) return false;
        double[] a = source.area();
        double freeX = 1 - a[2], freeY = 1 - a[3];
        boolean sideways = freeX >= freeY;
        double free = sideways ? freeX : freeY;
        if (free < .01) return false;
        float at = sideways ? e.getX() : e.getY();
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                grabAt = at;
                grabAlign = (float) ((sideways ? a[0] : a[1]) / free);
                getParent().requestDisallowInterceptTouchEvent(true);
                return true;
            case MotionEvent.ACTION_MOVE:
                float to = grabAlign + (at - grabAt) / (float) (free * (sideways ? wide : high));
                // Gruda no centro e nas pontas.
                if (Math.abs(to - .5f) < .06f) to = .5f;
                source.moveTo(Math.max(0, Math.min(1, to)));
                return true;
            default:
                return true;
        }
    }
}
