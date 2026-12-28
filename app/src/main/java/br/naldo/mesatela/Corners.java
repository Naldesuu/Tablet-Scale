package br.naldo.mesatela;

/**
 * Três cantos da mesa em coordenadas cruas, do ponto de vista de quem desenha:
 * superior esquerdo, superior direito e inferior esquerdo.
 * Guardam de uma vez a área, a rotação e um eventual espelhamento.
 */
final class Corners {
    final float ax, ay, bx, by, cx, cy;

    Corners(float ax, float ay, float bx, float by, float cx, float cy) {
        this.ax = ax; this.ay = ay; this.bx = bx; this.by = by; this.cx = cx; this.cy = cy;
    }

    static Corners standard(GeteventParser.Pen p) {
        return new Corners(p.minX, p.minY, p.maxX, p.minY, p.minX, p.maxY);
    }

    /** A mesa foi girada 90° no sentido horário. */
    Corners turned() {
        return new Corners(cx, cy, ax, ay, bx + cx - ax, by + cy - ay);
    }

    Corners turned(int times) {
        Corners c = this;
        for (int i = 0; i < times; i++) c = c.turned();
        return c;
    }

    /** Largura dividida pela altura, na direção destes cantos. */
    double ratio(GeteventParser.Pen p) {
        double r = length(p, bx - ax, by - ay) / length(p, cx - ax, cy - ay);
        return Math.max(.3, Math.min(3.4, r));
    }

    /** {largura, altura} em cm, ou null se a mesa não informa medidas. */
    double[] centimeters(GeteventParser.Pen p) {
        if (p.resX <= 0 || p.resY <= 0) return null;
        double w = length(p, bx - ax, by - ay), h = length(p, cx - ax, cy - ay);
        return GeteventParser.plausible(w, h) ? new double[]{w / 10, h / 10} : null;
    }

    /**
     * Direção automática: o lado comprido da mesa acompanha o lado comprido da tela.
     * side (1 ou 3) é para onde a mesa vira quando precisa virar.
     */
    static int autoDirection(double tabletRatio, int sw, int sh, int side) {
        return (tabletRatio >= 1) == (sw >= sh) ? 0 : side;
    }

    /**
     * Direção em que a mesa foi segurada na calibração, pela forma da área tocada.
     * Mantém a atual quando ela combina; senão, supõe a mesa deitada na posição normal ou virada para side.
     */
    static int heldDirection(double heldRatio, int current, int side) {
        boolean lying = heldRatio >= 1;
        return lying == (current % 2 == 0) ? current : lying ? 0 : side;
    }

    /** Para que lado da mesa aponta o topo da tela: 0 cima, 1 esquerda, 2 baixo, 3 direita. */
    int direction() {
        Corners c = this;
        for (int d = 0; d < 4; d++) {
            if (c.bx - c.ax > Math.abs(c.by - c.ay)) return (4 - d) % 4;
            c = c.turned();
        }
        return 0;
    }

    Corners withDirection(int d) { return turned((d - direction() + 4) % 4); }

    /** Endireita os toques feitos à mão. null se não formarem um retângulo razoável. */
    static Corners fromTaps(GeteventParser.Pen p, int[] a, int[] b, int[] c) {
        double rx = p.maxX - p.minX, ry = p.maxY - p.minY;
        double abx = Math.abs(b[0] - a[0]) / rx, aby = Math.abs(b[1] - a[1]) / ry;
        double acx = Math.abs(c[0] - a[0]) / rx, acy = Math.abs(c[1] - a[1]) / ry;
        boolean topAlongX = abx > aby;
        double along = topAlongX ? abx : aby, side = topAlongX ? acy : acx;
        double skew = Math.max(topAlongX ? aby : abx, topAlongX ? acx : acy);
        if (along < .1 || side < .1 || skew > .15) return null;
        if (topAlongX) {
            float y0 = snap((a[1] + b[1]) / 2f, p.minY, p.maxY), x0 = snap((a[0] + c[0]) / 2f, p.minX, p.maxX);
            return new Corners(x0, y0, snap(b[0], p.minX, p.maxX), y0, x0, snap(c[1], p.minY, p.maxY));
        }
        float x0 = snap((a[0] + b[0]) / 2f, p.minX, p.maxX), y0 = snap((a[1] + c[1]) / 2f, p.minY, p.maxY);
        return new Corners(x0, y0, x0, snap(b[1], p.minY, p.maxY), snap(c[0], p.minX, p.maxX), y0);
    }

    /** Perto da borda vira a borda. */
    private static float snap(float v, int lo, int hi) {
        float tol = (hi - lo) * .04f;
        return v - lo < tol ? lo : hi - v < tol ? hi : v;
    }

    private static double length(GeteventParser.Pen p, double dx, double dy) {
        boolean mm = p.resX > 0 && p.resY > 0;
        return Math.hypot(dx / (mm ? p.resX : 1), dy / (mm ? p.resY : 1));
    }

    /**
     * Monta o mapa para PenMap: x = m0*rx + m1*ry + m2; y = m3*rx + m4*ry + m5; depois largura e altura.
     * keep usa só a parte da mesa com a proporção da tela; align vai de 0 (esquerda/cima) a 1.
     */
    float[] toMap(GeteventParser.Pen p, int sw, int sh, boolean keep, float align) {
        double ux = bx - ax, uy = by - ay, vx = cx - ax, vy = cy - ay, det = ux * vy - uy * vx;
        double[] a = area(p, sw, sh, keep, align);
        double ox = a[0], oy = a[1], fw = a[2], fh = a[3];
        double kx = sw / fw, ky = sh / fh;
        double m0 = vy / det * kx, m1 = -vx / det * kx, m3 = -uy / det * ky, m4 = ux / det * ky;
        return new float[]{(float) m0, (float) m1, (float) (-(m0 * ax + m1 * ay) - ox * kx),
                (float) m3, (float) m4, (float) (-(m3 * ax + m4 * ay) - oy * ky), sw, sh};
    }

    /** Parte da mesa que vira a tela, em frações: {x, y, largura, altura}. */
    double[] area(GeteventParser.Pen p, int sw, int sh, boolean keep, float align) {
        double ux = bx - ax, uy = by - ay, vx = cx - ax, vy = cy - ay;
        double vw = length(p, ux, uy), vh = length(p, vx, vy);
        double fw = 1, fh = 1; // fração usada em cada direção
        if (keep) {
            double screen = (double) sw / sh;
            if (vw / vh > screen) fw = vh * screen / vw; else fh = vw / screen / vh;
        }
        return new double[]{(1 - fw) * align, (1 - fh) * align, fw, fh};
    }

    String save() { return ax + ";" + ay + ";" + bx + ";" + by + ";" + cx + ";" + cy; }

    static Corners load(String s) {
        try {
            String[] v = s.split(";");
            return new Corners(Float.parseFloat(v[0]), Float.parseFloat(v[1]), Float.parseFloat(v[2]),
                    Float.parseFloat(v[3]), Float.parseFloat(v[4]), Float.parseFloat(v[5]));
        } catch (RuntimeException e) { return null; }
    }
}
