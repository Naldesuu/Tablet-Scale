package br.naldo.mesatela;

/**
 * Dedos virtuais no meio da tela. Recebe quanto a tela de desenho deve mover, girar e ampliar,
 * e faz o gesto de dois dedos. Quando os dedos chegam ao limite, levanta e recomeça.
 */
final class Fingers {
    // Mesmos valores de MotionEvent; o índice do dedo vai em separado.
    static final int DOWN = 0, UP = 1, MOVE = 2, CANCEL = 3, MORE_DOWN = 5, MORE_UP = 6;

    interface Out { void touch(int action, int index, float[] x, float[] y, int count); }

    /** Pausa entre levantar e tocar de novo, para os apps não juntarem os dois gestos. */
    private static final long GAP = 50;

    private final Out out;
    private float w = 720, h = 1600;
    private boolean down;
    private double cx, cy, radius, angle;
    private double pendX, pendY, pendAngle, pendLog;
    private long notBefore;
    private int tapping;
    private long tapEnds;
    private final float[] xs = new float[3], ys = new float[3];

    Fingers(Out out) { this.out = out; }

    private double side() { return Math.min(w, h); }

    void size(float w, float h) {
        if (this.w == w && this.h == h) return;
        cancel();
        this.w = w;
        this.h = h;
    }

    boolean busy() { return down || tapping > 0; }

    boolean moving() { return down || pendX != 0 || pendY != 0 || pendAngle != 0 || pendLog != 0; }

    /** Deslocamento em pixels, ângulo em radianos (horário) e logaritmo do zoom. */
    void move(double dx, double dy, double da, double dl, long now) {
        if (tapping > 0) return;
        pendX += dx; pendY += dy; pendAngle += da; pendLog += dl;
        flush(now);
    }

    private void flush(long now) {
        if (!down) {
            // Só encosta quando há movimento de verdade: dois dedos parados seriam um toque de "desfazer".
            double amount = Math.hypot(pendX, pendY) + side() * .24 * (Math.abs(pendAngle) + Math.abs(pendLog));
            if (now < notBefore || amount < side() / 30) return;
            cx = w / 2;
            cy = h / 2;
            radius = side() * (pendLog > 0 ? .13 : pendLog < 0 ? .34 : .22);
            angle = Math.PI / 4;
            down = true;
            place();
            out.touch(DOWN, 0, xs, ys, 1);
            out.touch(MORE_DOWN, 1, xs, ys, 2);
        }
        double nx = cx + pendX, ny = cy + pendY, r = radius * Math.exp(pendLog);
        double margin = side() * .05, reach = r + margin;
        boolean fits = r >= side() * .1 && r <= side() * .42
                && nx - reach >= 0 && nx + reach <= w && ny - reach >= 0 && ny + reach <= h;
        if (!fits) {
            boolean fresh = cx == w / 2 && cy == h / 2 && angle == Math.PI / 4;
            if (!fresh) { lift(now); return; }   // o que falta continua no próximo toque
            // Um único salto maior que a tela: faz o que cabe.
            r = Math.max(side() * .1, Math.min(side() * .42, r));
            reach = r + margin;
            nx = Math.max(reach, Math.min(w - reach, nx));
            ny = Math.max(reach, Math.min(h - reach, ny));
        }
        cx = nx;
        cy = ny;
        radius = r;
        angle += pendAngle + 1e-9;
        pendX = pendY = pendAngle = pendLog = 0;
        place();
        out.touch(MOVE, 0, xs, ys, 2);
    }

    private void place() {
        float c = (float) (Math.cos(angle) * radius), s = (float) (Math.sin(angle) * radius);
        xs[0] = (float) cx - c; ys[0] = (float) cy - s;
        xs[1] = (float) cx + c; ys[1] = (float) cy + s;
    }

    private void lift(long now) {
        if (!down) return;
        down = false;
        out.touch(MORE_UP, 1, xs, ys, 2);
        out.touch(UP, 0, xs, ys, 1);
        notBefore = now + GAP;
    }

    /** Fim do gesto: esquece o que não chegou a mover. */
    void end(long now) {
        lift(now);
        pendX = pendY = pendAngle = pendLog = 0;
    }

    /** Toque rápido com 2 ou 3 dedos. Devolve false se ainda não dá. */
    boolean tap(int count, long now) {
        if (busy() || now < notBefore) return false;
        for (int i = 0; i < count; i++) {
            xs[i] = (float) (w / 2 + (i - (count - 1) / 2.0) * side() * .16);
            ys[i] = h / 2;
        }
        out.touch(DOWN, 0, xs, ys, 1);
        for (int i = 1; i < count; i++) out.touch(MORE_DOWN, i, xs, ys, i + 1);
        tapping = count;
        tapEnds = now + 50;
        return true;
    }

    void tick(long now) {
        if (tapping > 0 && now >= tapEnds) {
            for (int i = tapping - 1; i > 0; i--) out.touch(MORE_UP, i, xs, ys, i + 1);
            out.touch(UP, 0, xs, ys, 1);
            tapping = 0;
            notBefore = now + GAP;
        } else if (tapping == 0 && !down && (pendX != 0 || pendY != 0 || pendAngle != 0 || pendLog != 0)) flush(now);
    }

    void cancel() {
        if (busy()) out.touch(CANCEL, 0, xs, ys, down ? 2 : tapping);
        down = false;
        tapping = 0;
        pendX = pendY = pendAngle = pendLog = 0;
    }
}
