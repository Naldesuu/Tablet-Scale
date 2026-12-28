package br.naldo.mesatela;

import java.util.TreeSet;

/**
 * Descobre qual botão da mesa foi apertado. Muitas mesas mandam atalhos de teclado,
 * então um botão pode ser várias teclas juntas, às vezes com alguns ms entre elas.
 */
final class Buttons {
    interface Out { void button(String id, boolean down); }

    /** Tempo para as teclas de um mesmo atalho chegarem. */
    static final long SETTLE = 25;
    private static final int IDLE = 0, PENDING = 1, FIRED = 2, DRAIN = 3;

    private final Out out;
    private final TreeSet<Integer> held = new TreeSet<>(), chord = new TreeSet<>(), sides = new TreeSet<>();
    private int state = IDLE;
    private long deadline;
    private String fired;

    Buttons(Out out) { this.out = out; }

    static boolean isPenSide(int code) { return code == 0x14b || code == 0x14c; }

    /** Toque e ferramentas da caneta não são botões. */
    private static boolean ignored(int code) { return code >= 0x140 && code <= 0x14f; }

    void feed(int type, int code, int value, long now) {
        if (type == 1 && value != 2) key(code, value != 0, now);
        else if (type == 2 && (code == 6 || code == 7 || code == 8) && value != 0) {
            // Roda: cada passo é um clique completo.
            String id = "r" + code + (value > 0 ? "+" : "-");
            for (int i = Math.min(8, Math.abs(value)); i > 0; i--) { out.button(id, true); out.button(id, false); }
        }
    }

    private void key(int code, boolean down, long now) {
        if (isPenSide(code)) {
            if (down ? sides.add(code) : sides.remove(code)) out.button("k" + code, down);
            return;
        }
        if (ignored(code)) return;
        if (down) {
            if (!held.add(code)) return;
            if (state == FIRED) { release(); chord.clear(); }
            if (state != PENDING) chord.clear();
            chord.add(code);
            state = PENDING;
            deadline = now + SETTLE;
        } else {
            if (!held.remove(code)) return;
            if (state == PENDING && chord.contains(code)) { press(); release(); state = DRAIN; }
            else if (state == FIRED && chord.contains(code)) { release(); state = DRAIN; }
            if (held.isEmpty() && state == DRAIN) state = IDLE;
        }
    }

    /** Chamar com frequência enquanto waiting() for true. */
    void tick(long now) {
        if (state == PENDING && now >= deadline) { press(); state = FIRED; }
    }

    boolean waiting() { return state == PENDING; }

    private void press() {
        StringBuilder s = new StringBuilder("k");
        for (int c : chord) s.append(s.length() > 1 ? "." : "").append(c);
        fired = s.toString();
        out.button(fired, true);
    }

    private void release() {
        if (fired != null) out.button(fired, false);
        fired = null;
    }

    /** Solta tudo: a mesa saiu ou eventos se perderam. */
    void clear() {
        release();
        for (int s : sides) out.button("k" + s, false);
        sides.clear();
        held.clear();
        chord.clear();
        state = IDLE;
    }

    // ---------- nomes ----------

    /** Teclas de um identificador, ou null se não for de teclas. */
    static int[] keys(String id) {
        if (!id.startsWith("k")) return null;
        try {
            String[] p = id.substring(1).split("\\.");
            int[] r = new int[p.length];
            for (int i = 0; i < p.length; i++) r[i] = Integer.parseInt(p[i]);
            return r;
        } catch (NumberFormatException e) { return null; }
    }

    static String name(String id) {
        if (id.startsWith("r")) return "Roda " + (id.endsWith("+") ? "para cima" : "para baixo");
        int[] k = keys(id);
        if (k == null) return id;
        if (k.length == 1 && isPenSide(k[0])) return "Botão da caneta " + (k[0] - 0x14a);
        StringBuilder mods = new StringBuilder(), rest = new StringBuilder();
        for (int c : k) {
            StringBuilder to = KeyMap.isModifier(c) ? mods : rest;
            to.append(to.length() > 0 ? "+" : "").append(KeyMap.name(c));
        }
        return "Botão " + mods + (mods.length() > 0 && rest.length() > 0 ? "+" : "") + rest;
    }
}
