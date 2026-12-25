package br.naldo.mesatela;

/** Contas de proporção, sem nada de Android. */
final class Fit {
    private Fit() {}

    /** Maior tamanho com a proporção a:b que cabe no painel, em pé ou deitado como o painel. */
    static int[] insidePanel(int panelW, int panelH, double a, double b) {
        double ratio = Math.max(a, b) / Math.min(a, b);
        int s = Math.min(panelW, panelH), l = Math.max(panelW, panelH);
        int ns = s, nl = even(s * ratio);
        if (nl > l) { nl = l; ns = even(l / ratio); }
        return panelW <= panelH ? new int[]{ns, nl} : new int[]{nl, ns};
    }

    private static int even(double v) { return (int) Math.round(v / 2) * 2; }

    /** null se o valor for aceitável; senão, o motivo da recusa. */
    static String problem(int panelW, int panelH, int w, int h) {
        int minS = Math.min(panelW, panelH) / 2;
        if (w < minS || h < minS) return "Muito pequeno: o mínimo aqui é " + minS + " em cada lado.";
        if (w > panelW * 2 || h > panelH * 2)
            return "Muito grande: o máximo é " + panelW * 2 + " × " + panelH * 2 + ".";
        return null;
    }
}
