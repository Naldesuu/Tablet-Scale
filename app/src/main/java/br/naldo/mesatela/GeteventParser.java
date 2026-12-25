package br.naldo.mesatela;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Lê a saída de "getevent -lp" sem depender de nada do Android. */
final class GeteventParser {
    private GeteventParser() {}

    private static final Pattern AXIS = Pattern.compile(
            "\\bABS_(X|Y)\\s*:.*?min (-?\\d+), max (-?\\d+)(?:.*?resolution (\\d+))?");

    /** {largura, altura, 1 se em mm ou 0 se só proporção}, ou null se não houver caneta. */
    static double[] findPen(String out) {
        double[] ratioOnly = null;
        for (String block : out.split("add device")) {
            if (!block.contains("BTN_TOOL_PEN") && !block.contains("ABS_PRESSURE")) continue;
            double[] range = new double[2], res = new double[2];
            Matcher m = AXIS.matcher(block);
            while (m.find()) {
                int i = m.group(1).equals("X") ? 0 : 1;
                range[i] = Double.parseDouble(m.group(3)) - Double.parseDouble(m.group(2));
                res[i] = m.group(4) == null ? 0 : Double.parseDouble(m.group(4));
            }
            if (range[0] <= 0 || range[1] <= 0) continue;
            if (res[0] > 0 && res[1] > 0) {
                double w = range[0] / res[0], h = range[1] / res[1];
                if (plausible(w, h)) return new double[]{w, h, 1};
            }
            double r = range[0] / range[1];
            if (ratioOnly == null && r > 0.3 && r < 3.4) ratioOnly = new double[]{range[0], range[1], 0};
        }
        return ratioOnly;
    }

    /** Tamanho de mesa que existe de verdade, em mm. */
    static boolean plausible(double w, double h) {
        return Math.min(w, h) >= 40 && Math.max(w, h) <= 800 && Math.max(w, h) / Math.min(w, h) < 3.4;
    }
}
