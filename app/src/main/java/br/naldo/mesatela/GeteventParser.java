package br.naldo.mesatela;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Lê a saída de "getevent -lip" sem depender de nada do Android. */
final class GeteventParser {
    private GeteventParser() {}

    static final class Pen {
        String path = "", name = "";
        int minX, maxX, minY, maxY, minP, maxP;
        double resX, resY;     // unidades por mm; 0 = não informado
        boolean hasTouchKey;
        double lengthX() { return (maxX - minX) / (resX > 0 && resY > 0 ? resX : 1); }
        double lengthY() { return (maxY - minY) / (resX > 0 && resY > 0 ? resY : 1); }
    }

    private static final Pattern AXIS = Pattern.compile(
            "\\bABS_(X|Y|PRESSURE)\\s*:.*?min (-?\\d+), max (-?\\d+)(?:.*?resolution (\\d+))?");
    private static final Pattern PATH = Pattern.compile("(/dev/input/event\\d+)");
    private static final Pattern NAME = Pattern.compile("name:\\s*\"(.*)\"");

    /** A caneta com mais sinais de ser caneta, ou null. */
    static Pen pen(String out) {
        Pen best = null;
        int bestScore = 0;
        for (String block : out.split("add device")) {
            boolean tool = block.contains("BTN_TOOL_PEN"), press = block.contains("ABS_PRESSURE");
            // Sem BTN_TOOL_PEN pode ser a tela do celular, que usa ABS_MT.
            int score = (tool ? 2 : 0) + (press && !block.contains("ABS_MT_POSITION") ? 1 : 0);
            if (score <= bestScore) continue;
            Pen p = new Pen();
            Matcher m = AXIS.matcher(block);
            while (m.find()) {
                int lo = Integer.parseInt(m.group(2)), hi = Integer.parseInt(m.group(3));
                double res = m.group(4) == null ? 0 : Double.parseDouble(m.group(4));
                switch (m.group(1)) {
                    case "X": p.minX = lo; p.maxX = hi; p.resX = res; break;
                    case "Y": p.minY = lo; p.maxY = hi; p.resY = res; break;
                    default: p.minP = lo; p.maxP = hi;
                }
            }
            if (p.maxX <= p.minX || p.maxY <= p.minY) continue;
            Matcher f = PATH.matcher(block);
            if (f.find()) p.path = f.group(1);
            Matcher n = NAME.matcher(block);
            if (n.find()) p.name = n.group(1);
            p.hasTouchKey = block.contains("BTN_TOUCH");
            best = p;
            bestScore = score;
        }
        return best;
    }

    private static final Pattern VENDOR = Pattern.compile("(?m)^\\s*vendor\\s+([0-9a-fA-F]{4})\\s*$");
    private static final Pattern PRODUCT = Pattern.compile("(?m)^\\s*product\\s+([0-9a-fA-F]{4})\\s*$");

    private static String find(Pattern p, String s) {
        Matcher m = p.matcher(s);
        return m.find() ? m.group(1) : "";
    }

    /** As outras entradas da mesma mesa, por onde chegam os botões e a roda. */
    static java.util.List<String> padPaths(String out, Pen pen) {
        java.util.List<String> r = new java.util.ArrayList<>();
        String vendor = "", product = "";
        String[] blocks = out.split("add device");
        for (String b : blocks) if (find(PATH, b).equals(pen.path)) {
            vendor = find(VENDOR, b);
            product = find(PRODUCT, b);
        }
        if (vendor.isEmpty() || vendor.equals("0000")) return r;
        for (String b : blocks) {
            String path = find(PATH, b);
            if (path.isEmpty() || path.equals(pen.path) || r.contains(path)) continue;
            if (!find(VENDOR, b).equals(vendor) || !find(PRODUCT, b).equals(product)) continue;
            // Mesas que também aceitam dedo têm uma tela de toque própria, que deve continuar livre.
            if (b.contains("ABS_MT_POSITION") || !b.contains("KEY (0001)") && !b.contains("REL (0002)")) continue;
            r.add(path);
        }
        return r;
    }

    /** {largura, altura, 1 se em mm ou 0 se só proporção}, ou null se não houver caneta. */
    static double[] findPen(String out) {
        Pen p = pen(out);
        if (p == null) return null;
        double w = p.lengthX(), h = p.lengthY();
        if (p.resX > 0 && p.resY > 0 && plausible(w, h)) return new double[]{w, h, 1};
        w = p.maxX - p.minX;
        h = p.maxY - p.minY;
        return w / h > 0.3 && w / h < 3.4 ? new double[]{w, h, 0} : null;
    }

    /** Tamanho de mesa que existe de verdade, em mm. */
    static boolean plausible(double w, double h) {
        return Math.min(w, h) >= 40 && Math.max(w, h) <= 800 && Math.max(w, h) / Math.min(w, h) < 3.4;
    }
}
