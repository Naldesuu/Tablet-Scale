package br.naldo.mesatela;

/** Teclas do Linux: nome para mostrar e código equivalente do Android. */
final class KeyMap {
    private KeyMap() {}

    static final int CTRL = 29, SHIFT = 42, Z = 44;
    /** Quantas teclas cabem em um atalho. */
    static final int MAX = 6;

    /** Uma parte do teclado, para a tela de escolha: título, teclas por linha e as teclas. */
    static final class Group {
        final String title;
        final int perRow;
        final int[] keys;
        Group(String title, int perRow, int... keys) { this.title = title; this.perRow = perRow; this.keys = keys; }
    }

    static final Group[] GROUPS = {
        new Group("Para combinar", 4, 29, 42, 56, 125, 97, 54, 100, 126),
        new Group("Letras", 10, 16, 17, 18, 19, 20, 21, 22, 23, 24, 25, 30, 31, 32, 33, 34, 35, 36, 37, 38,
                0, 44, 45, 46, 47, 48, 49, 50),
        new Group("Números", 10, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11),
        new Group("Símbolos", 7, 41, 12, 13, 26, 27, 43, 39, 40, 51, 52, 53, 89),
        new Group("Edição", 4, 57, 28, 14, 111, 15, 1, 110, 58),
        new Group("Setas e navegação", 4, 105, 103, 108, 106, 102, 107, 104, 109),
        new Group("Funções", 6, 59, 60, 61, 62, 63, 64, 65, 66, 67, 68, 87, 88),
        new Group("Teclado numérico", 4, 71, 72, 73, 98, 75, 76, 77, 55, 79, 80, 81, 74, 82, 83, 121, 78,
                69, 117, 96),
        new Group("Outras", 4, 99, 70, 119, 127, 133, 137, 135, 217),
        new Group("Som, brilho e Android", 3, 114, 115, 113, 165, 164, 163, 166, 224, 225, 158, 172, 580)
    };

    // código do Linux, código do Android, nome
    private static final Object[][] KEYS = {
        {1, 111, "Esc"}, {12, 69, "-"}, {13, 70, "="}, {14, 67, "Apagar"}, {15, 61, "Tab"},
        {26, 71, "["}, {27, 72, "]"}, {28, 66, "Enter"}, {29, 113, "Ctrl"}, {39, 74, ";"}, {40, 75, "'"},
        {41, 68, "`"}, {42, 59, "Shift"}, {43, 73, "\\"}, {51, 55, ","}, {52, 56, "."}, {53, 76, "/"},
        {54, 60, "Shift dir."}, {55, 155, "* num."}, {56, 57, "Alt"}, {57, 62, "Espaço"},
        {58, 115, "Caps Lock"}, {69, 143, "Num Lock"}, {70, 116, "Scroll Lock"},
        {71, 151, "7 num."}, {72, 152, "8 num."}, {73, 153, "9 num."}, {74, 156, "- num."},
        {75, 148, "4 num."}, {76, 149, "5 num."}, {77, 150, "6 num."}, {78, 157, "+ num."},
        {79, 145, "1 num."}, {80, 146, "2 num."}, {81, 147, "3 num."}, {82, 144, "0 num."}, {83, 158, ". num."},
        {86, 73, "\\ (102ª)"}, {87, 141, "F11"}, {88, 142, "F12"}, {89, 217, "/ ABNT"},
        {96, 160, "Enter num."}, {97, 114, "Ctrl dir."}, {98, 154, "/ num."}, {99, 120, "Print Screen"},
        {100, 58, "Alt dir."}, {102, 122, "Home"}, {103, 19, "Seta cima"}, {104, 92, "Page Up"},
        {105, 21, "Seta esq."}, {106, 22, "Seta dir."}, {107, 123, "End"}, {108, 20, "Seta baixo"},
        {109, 93, "Page Down"}, {110, 124, "Insert"}, {111, 112, "Delete"}, {113, 164, "Mudo"},
        {114, 25, "Volume -"}, {115, 24, "Volume +"}, {117, 161, "= num."}, {119, 121, "Pause"},
        {121, 159, ", num."}, {125, 117, "Win"}, {126, 118, "Win dir."}, {127, 82, "Menu"},
        {133, 278, "Copiar"}, {135, 279, "Colar"}, {137, 277, "Recortar"},
        {158, 4, "Voltar"}, {163, 87, "Próxima"}, {164, 85, "Tocar/pausar"}, {165, 88, "Anterior"},
        {166, 86, "Parar"}, {172, 3, "Tela inicial"}, {217, 84, "Buscar"},
        {224, 220, "Brilho -"}, {225, 221, "Brilho +"}, {580, 187, "Apps recentes"}
    };
    private static final String ROW1 = "qwertyuiop", ROW2 = "asdfghjkl", ROW3 = "zxcvbnm";

    private static char letter(int c) {
        if (c >= 16 && c <= 25) return ROW1.charAt(c - 16);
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
            default:
                // Sem Num Lock, os números do teclado numérico virariam setas.
                return c >= 71 && c <= 83 ? 0x200000 : 0;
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

    /** "Ctrl + Shift + Z" */
    static String combo(int[] keys) {
        StringBuilder s = new StringBuilder();
        for (int c : keys) s.append(s.length() > 0 ? " + " : "").append(name(c));
        return s.toString();
    }
}
