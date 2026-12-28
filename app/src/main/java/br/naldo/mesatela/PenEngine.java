package br.naldo.mesatela;

/** Transforma os eventos crus do Linux em ações de caneta do Android. */
final class PenEngine {
    // Mesmos valores de MotionEvent.
    static final int DOWN = 0, UP = 1, MOVE = 2, CANCEL = 3, HOVER_MOVE = 7, HOVER_ENTER = 9, HOVER_EXIT = 10;

    interface Sink { void motion(int action, int rawX, int rawY, float pressure, boolean eraser, int buttons); }

    private final Sink sink;
    /** Botões laterais com função própria, que os apps não devem ver. */
    int hiddenButtons;
    private final int minP, maxP;
    private final boolean hasTouchKey;

    private int x, y, p;
    private boolean gotX, gotY, moved, touch, pen, rubber, toolKnown, side1, side2, dropped;
    private boolean in, down, hover;

    PenEngine(GeteventParser.Pen d, Sink sink) {
        this.sink = sink;
        minP = d.minP;
        maxP = d.maxP;
        hasTouchKey = d.hasTouchKey;
    }

    void feed(int type, int code, int value) {
        if (type == 0) {
            if (code == 3) { dropped = true; release(); }     // SYN_DROPPED
            else if (code == 0) { if (dropped) dropped = false; else sync(); }
            return;
        }
        if (dropped) return;
        if (type == 3) {
            if (code == 0) { x = value; gotX = moved = true; }
            else if (code == 1) { y = value; gotY = moved = true; }
            else if (code == 0x18) { p = value; moved = true; }
        } else if (type == 1) {
            boolean on = value != 0;
            switch (code) {
                case 0x14a: touch = on; moved = true; break;                 // BTN_TOUCH
                case 0x140: pen = on; toolKnown = true; moved = true; break; // BTN_TOOL_PEN
                case 0x141: rubber = on; toolKnown = true; moved = true; break;
                case 0x14b: side1 = on; moved = true; break;                 // botões da caneta
                case 0x14c: side2 = on; moved = true; break;
            }
        }
    }

    private void sync() {
        if (!moved) return;
        moved = false;
        in = gotX && gotY && (!toolKnown || pen || rubber);
        boolean now = in && (hasTouchKey ? touch : p - minP > (maxP - minP) * .02f);
        if (now && !down) {
            if (hover) { emit(HOVER_EXIT); hover = false; }
            down = true;
            emit(DOWN);
        } else if (!now && down) {
            down = false;
            emit(UP);
            if (in) { hover = true; emit(HOVER_ENTER); }
        } else if (down) {
            emit(MOVE);
        } else if (in) {
            emit(hover ? HOVER_MOVE : HOVER_ENTER);
            hover = true;
        } else if (hover) {
            hover = false;
            emit(HOVER_EXIT);
        }
    }

    /** Solta tudo, para nenhum app ficar com um toque preso. */
    void release() {
        if (down) emit(CANCEL);
        else if (hover) emit(HOVER_EXIT);
        down = hover = in = touch = pen = rubber = toolKnown = gotX = gotY = side1 = side2 = false;
    }

    private void emit(int action) {
        float pr = maxP > minP ? (float) (p - minP) / (maxP - minP) : 1;
        pr = action == DOWN || action == MOVE ? Math.max(.005f, Math.min(1, pr)) : 0;
        // BUTTON_STYLUS_PRIMARY = 32, BUTTON_STYLUS_SECONDARY = 64
        sink.motion(action, x, y, pr, rubber, ((side1 ? 32 : 0) | (side2 ? 64 : 0)) & ~hiddenButtons);
    }
}
