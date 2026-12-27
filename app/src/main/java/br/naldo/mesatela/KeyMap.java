package br.naldo.mesatela;

/** Teclas do Linux: nome para mostrar e código equivalente do Android. */
final class KeyMap {
    private KeyMap() {}

    static final int CTRL = 29, SHIFT = 42, Z = 44;

    // código do Linux, código do Android, nome
    private static final Object[][] KEYS = {
        {1, 111, "Esc"}, {12, 69, "-"}, {13, 70, "="}, {14, 67, "Apagar"}, {15, 61, "Tab"},
        {26, 71, "["}, {27, 72, "]"}, {28, 66, "Enter"}, {29, 113, "Ctrl"}, {39, 74, ";"}, {40, 75, "'"},
        {41, 68, "`"}, {42, 59, "Shift"}, {43, 73, "\\"}, {51, 55, ","}, {52, 56, "."}, {53, 76, "/"},
        {54, 60, "Shift dir."}, {55, 155, "* num."}, {56, 57, "Alt"}, {57, 62, "Espaço"}, {74, 156, "- num."},
        {78, 157, "+ num."}, {87, 141, "F11"}, {88, 142, "F12"}, {96, 160, "Enter num."}, {97, 114, "Ctrl dir."},
        {100, 58, "Alt dir."}, {102, 122, "Home"}, {103, 19, "Seta cima"}, {104, 92, "Page Up"},
        {105, 21, "Seta esq."}, {106, 22, "Seta dir."}, {107, 123, "End"}, {108, 20, "Seta baixo"},
        {109, 93, "Page Down"}, {110, 124, "Insert"}, {111, 112, "Delete"}, {113, 164, "Mudo"},
        {114, 25, "Volume -"}, {115, 24, "Volume +"}, {125, 117, "Win"}, {126, 118, "Win dir."},
        {158, 4, "Voltar"}, {164, 85, "Tocar/pausar"}
    };
    private static final String ROWS = "qwertyuiop", ROW2 = "asdfghjkl", ROW3 = "zxcvbnm";

    private static char letter(int c) {
        if (c >= 16 && c <= 25) return ROWS.charAt(c - 16);
        if (c >= 30 && c <= 38) return ROW2.charAt(c - 30);
        if (c >= 44 && c <= 50) return ROW3.charAt(c - 44);
        return 0;
    }

    static boolean isModifier(int c) {
        return c == 29 || c == 97 || c == 42 || c == 54 || c == 56 || c == 100 || c == 125 || c == 126;
    }

    /** 0 se não houver equivalente. */
    static int android(int c) {
        char l = letter(c);
        if (l != 0) return 29 + l - 'a';
        if (c >= 2 && c <= 10) return 8 + c - 2;    // 1 a 9
        if (c == 11) return 7;                      // 0
        if (c >= 59 && c <= 68) return 131 + c - 59; // F1 a F10
        for (Object[] k : KEYS) if ((Integer) k[0] == c) return (Integer) k[1];
        return 0;
    }

    /** Bits de KeyEvent.META_* enquanto a tecla está presa. */
    static int meta(int c) {
        switch (c) {
            case 29: return 0x1000 | 0x2000;
            case 97: return 0x1000 | 0x4000;
            case 42: return 0x1 | 0x40;
            case 54: return 0x1 | 0x80;
            case 56: return 0x2 | 0x10;
            case 100: return 0x2 | 0x20;
            case 125: return 0x10000 | 0x20000;
            case 126: return 0x10000 | 0x40000;
            default: return 0;
        }
    }

    static String name(int c) {
        char l = letter(c);
        if (l != 0) return String.valueOf(Character.toUpperCase(l));
        if (c >= 2 && c <= 10) return String.valueOf(c - 1);
        if (c == 11) return "0";
        if (c >= 59 && c <= 68) return "F" + (c - 58);
        if (c >= 0x100 && c <= 0x109) return "nº " + (c - 0x100 + 1);
        if (c == 0x110) return "do mouse esq.";
        if (c == 0x111) return "do mouse dir.";
        if (c == 0x112) return "do mouse meio";
        for (Object[] k : KEYS) if ((Integer) k[0] == c) return (String) k[2];
        return "código " + c;
    }
}
