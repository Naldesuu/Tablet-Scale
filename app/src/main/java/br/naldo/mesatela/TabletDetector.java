package br.naldo.mesatela;

import android.view.InputDevice;
import android.view.MotionEvent;

/** Descobre a mesa conectada e o tamanho da área ativa dela. */
final class TabletDetector {
    private TabletDetector() {}

    static final class Tablet {
        String name, descriptor;
        double w, h;      // 0 = a mesa não informou
        boolean inMm;     // false = só a proporção é confiável
        boolean hasSize() { return w > 0 && h > 0; }
    }

    private static boolean knownVendor(int v) {
        return v == 0x256c || v == 0x28bd || v == 0x056a || v == 0x5543 || v == 0x2feb || v == 0x08f2;
    }

    /** null se nenhuma mesa estiver conectada. Pode bloquear: chame fora da thread principal. */
    static Tablet detect(ScreenControl screen) {
        InputDevice best = null;
        for (int id : InputDevice.getDeviceIds()) {
            InputDevice d = InputDevice.getDevice(id);
            // Fabricante 0 = tela do próprio celular.
            if (d == null || d.isVirtual() || d.getVendorId() == 0) continue;
            if ((d.getSources() & InputDevice.SOURCE_CLASS_POINTER) == 0) continue;
            boolean pen = d.supportsSource(InputDevice.SOURCE_STYLUS);
            if (!pen && !knownVendor(d.getVendorId())) continue;
            Tablet t = fromAndroid(d);
            if (pen && t.hasSize()) return t;
            if (best == null || pen) best = d;
        }
        if (best == null) return null;
        Tablet t = fromAndroid(best);
        if (t.hasSize()) return t;
        // O Android não repassou o tamanho: pergunta direto ao driver, se o Shizuku estiver ligado.
        if (ScreenControl.shizukuAllowed()) {
            try {
                double[] r = GeteventParser.findPen(screen.rawInputInfo());
                if (r != null) { t.w = r[0]; t.h = r[1]; t.inMm = r[2] == 1; }
            } catch (ScreenControl.ScreenException ignored) { /* fica sem tamanho */ }
        }
        return t;
    }

    private static Tablet fromAndroid(InputDevice d) {
        Tablet t = new Tablet();
        t.name = d.getName();
        t.descriptor = d.getDescriptor();
        InputDevice.MotionRange x = d.getMotionRange(MotionEvent.AXIS_X), y = d.getMotionRange(MotionEvent.AXIS_Y);
        if (x != null && y != null && x.getResolution() > 0 && y.getResolution() > 0) {
            // resolução = unidades por milímetro
            double w = x.getRange() / x.getResolution(), h = y.getRange() / y.getResolution();
            if (GeteventParser.plausible(w, h)) { t.w = w; t.h = h; t.inMm = true; }
        }
        return t;
    }
}
