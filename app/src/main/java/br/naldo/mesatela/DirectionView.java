package br.naldo.mesatela;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.drawable.GradientDrawable;
import android.view.View;

/** Mostra a mesa e a parte dela que vira a tela, com uma seta para o topo da tela. */
final class DirectionView extends View {
    /** {canto x, canto y, largura, altura} da área usada, em frações, do ponto de vista da tela. */
    interface Area { double[] of(int direction); }

    private final int direction;
    private double tabletRatio;
    private final Area area;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private boolean chosen;

    DirectionView(Context c, int direction, double tabletRatio, Area area) {
        super(c);
        this.direction = direction;
        this.tabletRatio = tabletRatio;
        this.area = area;
    }

    void setRatio(double r) { tabletRatio = r; }

    void setChosen(boolean on) {
        chosen = on;
        setSelected(on);
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(Ui.dp(getContext(), 10));
        g.setColor(Ui.BG);
        g.setStroke(Ui.dp(getContext(), on ? 2 : 1), on ? Ui.ACCENT : Ui.LINE);
        setBackground(g);
        invalidate();
    }

    @Override protected void onDraw(Canvas c) {
        float pad = Ui.dp(getContext(), 12), w = getWidth() - 2 * pad, h = getHeight() - 2 * pad;
        if (w / h > tabletRatio) w = (float) (h * tabletRatio); else h = (float) (w / tabletRatio);
        float l = (getWidth() - w) / 2, t = (getHeight() - h) / 2;
        float line = Ui.dp(getContext(), 2);

        // Cantos da tela dentro da mesa, na direção desta opção.
        Corners k = new Corners(0, 0, 1, 0, 0, 1).turned(direction);
        double[] a = area.of(direction);
        float[] p = new float[8];
        double[][] q = {{a[0], a[1]}, {a[0] + a[2], a[1]}, {a[0] + a[2], a[1] + a[3]}, {a[0], a[1] + a[3]}};
        for (int i = 0; i < 4; i++) {
            p[2 * i] = l + w * (float) (k.ax + q[i][0] * (k.bx - k.ax) + q[i][1] * (k.cx - k.ax));
            p[2 * i + 1] = t + h * (float) (k.ay + q[i][0] * (k.by - k.ay) + q[i][1] * (k.cy - k.ay));
        }
        Path screen = new Path();
        screen.moveTo(p[0], p[1]);
        for (int i = 1; i < 4; i++) screen.lineTo(p[2 * i], p[2 * i + 1]);
        screen.close();
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(chosen ? 0x66FFB454 : 0x33A9B2BF);
        c.drawPath(screen, paint);

        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(line);
        paint.setColor(Ui.DIM);
        c.drawRoundRect(l, t, l + w, t + h, line * 2, line * 2, paint);

        // Seta do centro da tela até perto do topo dela.
        float cx = (p[0] + p[4]) / 2, cy = (p[1] + p[5]) / 2;
        float tx = (p[0] + p[2]) / 2, ty = (p[1] + p[3]) / 2;
        float dx = tx - cx, dy = ty - cy, len = (float) Math.hypot(dx, dy);
        if (len < 1) return;
        dx /= len;
        dy /= len;
        float reach = len * .75f, head = Ui.dp(getContext(), 6);
        float ex = cx + dx * reach, ey = cy + dy * reach;
        paint.setColor(chosen ? Ui.ACCENT : Ui.TEXT);
        paint.setStrokeCap(Paint.Cap.ROUND);
        c.drawLine(cx - dx * reach * .6f, cy - dy * reach * .6f, ex, ey, paint);
        c.drawLine(ex, ey, ex - dx * head - dy * head, ey - dy * head + dx * head, paint);
        c.drawLine(ex, ey, ex - dx * head + dy * head, ey - dy * head - dx * head, paint);
        paint.setStrokeCap(Paint.Cap.BUTT);
    }
}
