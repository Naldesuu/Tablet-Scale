package br.naldo.mesatela;

/** Garante que os outros apps só recebam sequências completas, mesmo ao entrar e sair da calibração. */
final class PenGate implements PenEngine.Sink {
    interface Taps { void tap(int x, int y); }

    private final PenEngine.Sink out;
    private final Taps taps;
    volatile boolean calibrating;
    /** Antes de receber o mapa nada pode sair, nem ser contado como enviado. */
    volatile boolean ready;
    /** Um botão está mexendo na tela de desenho: a caneta não pode riscar. */
    boolean blocked;
    private boolean down, hover, tapping;
    private int tapX, tapY;

    PenGate(PenEngine.Sink out, Taps taps) { this.out = out; this.taps = taps; }

    @Override public void motion(int a, int x, int y, float p, boolean eraser, int buttons) {
        if (calibrating) {
            if (down) out.motion(PenEngine.CANCEL, x, y, 0, eraser, 0);
            else if (hover) out.motion(PenEngine.HOVER_EXIT, x, y, 0, eraser, 0);
            down = hover = false;
            if (a == PenEngine.DOWN) { tapping = true; tapX = x; tapY = y; }
            else if (a == PenEngine.UP && tapping) { tapping = false; taps.tap(tapX, tapY); }
            else if (a == PenEngine.CANCEL) tapping = false;
            return;
        }
        tapping = false;
        if (!ready) return;
        if (blocked) {
            if (down) out.motion(PenEngine.CANCEL, x, y, 0, eraser, 0);
            else if (hover) out.motion(PenEngine.HOVER_EXIT, x, y, 0, eraser, 0);
            down = hover = false;
            return;
        }
        switch (a) {
            case PenEngine.DOWN: down = true; hover = false; break;
            case PenEngine.MOVE: if (!down) return; break;
            case PenEngine.UP:
            case PenEngine.CANCEL: if (!down) return; down = false; break;
            case PenEngine.HOVER_ENTER: hover = true; break;
            case PenEngine.HOVER_MOVE: if (!hover) { hover = true; a = PenEngine.HOVER_ENTER; } break;
            case PenEngine.HOVER_EXIT: if (!hover) return; hover = false; break;
        }
        out.motion(a, x, y, p, eraser, buttons);
    }
}
