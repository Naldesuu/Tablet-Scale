package br.naldo.mesatela;

/** O que um botão faz: uma das ações prontas ou um atalho de teclado qualquer. */
final class Choice {
    static final Choice DEFAULT = new Choice(Actions.DEFAULT, null);

    final int action;
    /** Teclas do atalho, ou null se for uma ação pronta. */
    final int[] keys;

    private Choice(int action, int[] keys) { this.action = action; this.keys = keys; }

    static Choice of(int action) { return new Choice(action, null); }

    static Choice of(int[] keys) { return new Choice(Actions.NOTHING, keys.clone()); }

    boolean isDefault() { return keys == null && action == Actions.DEFAULT; }

    boolean isCanvas() { return keys == null && Actions.isCanvas(action); }

    String name() { return keys == null ? Actions.NAMES[action] : KeyMap.combo(keys); }

    /** Texto guardado: "5" para ação, "k29.44" para teclas. */
    @Override public String toString() {
        if (keys == null) return String.valueOf(action);
        StringBuilder s = new StringBuilder("k");
        for (int c : keys) s.append(s.length() > 1 ? "." : "").append(c);
        return s.toString();
    }

    /** Qualquer coisa inválida volta ao padrão da mesa. */
    static Choice parse(String s) {
        int[] k = Buttons.keys(s);
        if (k != null) {
            if (k.length > KeyMap.MAX) return DEFAULT;
            for (int c : k) if (KeyMap.android(c) == 0) return DEFAULT;
            return of(k);
        }
        try {
            int a = Integer.parseInt(s);
            return a > 0 && a < Actions.NAMES.length ? of(a) : DEFAULT;
        } catch (NumberFormatException e) { return DEFAULT; }
    }
}
