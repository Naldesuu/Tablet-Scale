package br.naldo.mesatela;

/** O que cada botão faz com a tela de desenho. */
final class Actions {
    static final int DEFAULT = 0, ZOOM_IN = 1, ZOOM_OUT = 2, TURN_LEFT = 3, TURN_RIGHT = 4,
            DRAG_FREE = 5, DRAG_TURN = 6, DRAG_ZOOM = 7, DRAG_MOVE = 8,
            UNDO = 9, REDO = 10, KEY_UNDO = 11, KEY_REDO = 12, BACK = 13, NOTHING = 14;

    static final String[] NAMES = {
        "Padrão da mesa",
        "Aumentar o zoom", "Diminuir o zoom", "Girar para a esquerda", "Girar para a direita",
        "Segurar e arrastar: girar e zoom", "Segurar e arrastar: só girar",
        "Segurar e arrastar: só zoom (para os lados)", "Segurar e arrastar: mover a tela",
        "Desfazer (toque de 2 dedos)", "Refazer (toque de 3 dedos)",
        "Desfazer (Ctrl+Z)", "Refazer (Ctrl+Shift+Z)", "Voltar do Android", "Não fazer nada"};

    private static final double TURN_STEP = Math.toRadians(15), ZOOM_STEP = Math.log(1.25);
    private static final double TURN_SPEED = Math.toRadians(100), ZOOM_SPEED = Math.log(1.25) / .15;
    private static final long HOLD = 300, REST = 60;

    private final Fingers fingers;
    private float w = 720, h = 1600;
    private String owner;           // botão que está segurando a ação
    private int action;
    private long since, last, still;
    private double todoTurn, todoZoom;
    private int taps, tapFingers;
    private boolean penSeen;
    /** Se arrastar também vale com a caneta no ar. */
    boolean inAir;
    private double px, py;

    Actions(Fingers f) { fingers = f; }

    static boolean isCanvas(int a) { return a >= ZOOM_IN && a <= REDO; }

    private static boolean isDrag(int a) { return a >= DRAG_FREE && a <= DRAG_MOVE; }

    void size(float w, float h) {
        if (this.w == w && this.h == h) return;
        cancel();
        this.w = w;
        this.h = h;
        fingers.size(w, h);
    }

    /** Com isto ligado a caneta não desenha. */
    boolean busy() {
        return owner != null || todoTurn != 0 || todoZoom != 0 || taps > 0 || fingers.busy();
    }

    boolean dragging() { return owner != null && isDrag(action); }

    /** wheel: passo de roda, mais curto e sem segurar. */
    void press(String id, int a, boolean wheel, long now) {
        if (a == UNDO || a == REDO) {
            int f = a == UNDO ? 2 : 3;
            if (taps > 0 && tapFingers != f) return;
            tapFingers = f;
            taps = Math.min(taps + 1, 5);
            return;
        }
        double part = wheel ? .4 : 1;
        if (isDrag(a)) {
            if (wheel) return;
            finish(now);
            penSeen = false;
        } else if (dragging()) return;
        else {
            // Mudou de ideia no meio: o passo antigo não continua.
            if (a == TURN_LEFT || a == TURN_RIGHT) todoZoom = 0; else todoTurn = 0;
            if (a == TURN_RIGHT) todoTurn = Math.max(0, todoTurn) + TURN_STEP * part;
            if (a == TURN_LEFT) todoTurn = Math.min(0, todoTurn) - TURN_STEP * part;
            if (a == ZOOM_IN) todoZoom = Math.max(0, todoZoom) + ZOOM_STEP * part;
            if (a == ZOOM_OUT) todoZoom = Math.min(0, todoZoom) - ZOOM_STEP * part;
        }
        if (!busyBefore(now)) last = now;
        if (!wheel) { owner = id; action = a; since = now; }
        still = now;
    }

    private boolean busyBefore(long now) { return now - last < 100; }

    void release(String id, long now) {
        if (!id.equals(owner)) return;
        boolean drag = isDrag(action);
        owner = null;
        if (drag) fingers.end(now);
        still = now;
    }

    /** Posição da caneta na tela. near: perto da mesa; touching: encostada. */
    void pen(double x, double y, boolean near, boolean touching, long now) {
        if (!dragging()) return;
        if (!(touching || inAir && near)) {
            // Levantou: para aqui. O próximo toque começa de onde encostar, sem pular.
            if (penSeen) fingers.end(now);
            penSeen = false;
            return;
        }
        if (!penSeen) { penSeen = true; px = x; py = y; return; }
        double dx = x - px, dy = y - py, side = Math.min(w, h);
        if (action == DRAG_MOVE) fingers.move(dx, dy, 0, 0, now);
        else if (action == DRAG_ZOOM) fingers.move(0, 0, 0, dx / (side * .4), now); // direita amplia
        else {
            // A caneta puxa a tela em volta do centro, como se fosse um dos dedos.
            double ax = px - w / 2, ay = py - h / 2, bx = x - w / 2, by = y - h / 2;
            double floor = side * .08, a = Math.hypot(ax, ay), b = Math.hypot(bx, by);
            if (a > floor && b > floor) {
                double turn = Math.atan2(ax * by - ay * bx, ax * bx + ay * by);
                fingers.move(0, 0, turn, action == DRAG_FREE ? Math.log(b / a) : 0, now);
            }
        }
        px = x;
        py = y;
    }

    void tick(long now) {
        double dt = Math.min(50, Math.max(0, now - last)) / 1000.0;
        last = now;
        fingers.tick(now);
        if (taps > 0 && !fingers.busy() && fingers.tap(tapFingers, now)) taps--;
        if (dragging()) return;
        if (owner != null && now - since > HOLD) {
            if (action == TURN_RIGHT) todoTurn = Math.max(todoTurn, TURN_SPEED * dt);
            if (action == TURN_LEFT) todoTurn = Math.min(todoTurn, -TURN_SPEED * dt);
            if (action == ZOOM_IN) todoZoom = Math.max(todoZoom, ZOOM_SPEED * dt);
            if (action == ZOOM_OUT) todoZoom = Math.min(todoZoom, -ZOOM_SPEED * dt);
        }
        if (todoTurn != 0 || todoZoom != 0) {
            double t = limit(todoTurn, TURN_SPEED * dt), z = limit(todoZoom, ZOOM_SPEED * dt);
            todoTurn -= t;
            todoZoom -= z;
            if (t != 0 || z != 0) fingers.move(0, 0, t, z, now);
            still = now;
        } else if (owner == null && fingers.moving() && now - still >= REST) {
            // Um instante parado antes de soltar, para a tela não sair deslizando.
            fingers.end(now);
        }
    }

    private static double limit(double v, double max) { return Math.max(-max, Math.min(max, v)); }

    private void finish(long now) {
        todoTurn = todoZoom = 0;
        fingers.end(now);
    }

    void cancel() {
        owner = null;
        todoTurn = todoZoom = 0;
        taps = 0;
        fingers.cancel();
    }
}
