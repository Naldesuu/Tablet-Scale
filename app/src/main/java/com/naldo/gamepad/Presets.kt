package com.naldo.gamepad

import android.view.KeyEvent as K
import kotlin.math.min

data class Btn(
    val id: String, val l: String, var x: Int, var y: Int, var s: Int, val shape: Int,
    var tx: Float = -1f, var ty: Float = -1f, var key: Int = 0, var wu: Float = 1f, var pad: Int = 0,
    var kU: Int = 0, var kD: Int = 0, var kL: Int = 0, var kR: Int = 0, var hidden: Boolean = false,
    var gp: Int = -1, var gpAxis: Int = -1, var rep: Boolean = false // botão do controle virtual (0..16) e eixo inicial do analógico (0 = E, 2 = D)
) {
    // shape: 0 = redondo, 1 = retangular (gatilhos), 2 = pílula (start/select), 3 = tecla de teclado (largura = s * wu), 4 = analógico
    // analógico: key = clique (L3/R3), kU/kD/kL/kR = teclas das 4 direções
    val w: Int get() = when (shape) { 1 -> (s * 1.3f).toInt(); 2 -> (s * 1.6f).toInt(); 3 -> (s * wu).toInt(); else -> s }
    val hh: Int get() = when (shape) { 1 -> (s * 0.75f).toInt(); 2 -> (s * 0.5f).toInt(); else -> s }
}

/** name = rótulo, code = keycode do Android, scan = scancode Linux (evdev) — o navegador usa o scancode para event.code. */
class Key(val name: String, val code: Int, val scan: Int)

object Keys {
    val all: List<Key> = buildList {
        add(Key("—", 0, 0))
        val letters = intArrayOf(30, 48, 46, 32, 18, 33, 34, 35, 23, 36, 37, 38, 50, 49, 24, 25, 16, 19, 31, 20, 22, 47, 17, 45, 21, 44)
        for (i in 0..25) add(Key(('A' + i).toString(), K.KEYCODE_A + i, letters[i]))
        val digits = intArrayOf(11, 2, 3, 4, 5, 6, 7, 8, 9, 10)
        for (i in 0..9) add(Key(i.toString(), K.KEYCODE_0 + i, digits[i]))
        add(Key("↑", K.KEYCODE_DPAD_UP, 103)); add(Key("↓", K.KEYCODE_DPAD_DOWN, 108))
        add(Key("←", K.KEYCODE_DPAD_LEFT, 105)); add(Key("→", K.KEYCODE_DPAD_RIGHT, 106))
        add(Key("Enter", K.KEYCODE_ENTER, 28)); add(Key("Espaço", K.KEYCODE_SPACE, 57))
        add(Key("Shift", K.KEYCODE_SHIFT_LEFT, 42)); add(Key("Shift D", K.KEYCODE_SHIFT_RIGHT, 54))
        add(Key("Ctrl", K.KEYCODE_CTRL_LEFT, 29)); add(Key("Ctrl D", K.KEYCODE_CTRL_RIGHT, 97))
        add(Key("Alt", K.KEYCODE_ALT_LEFT, 56)); add(Key("Alt D", K.KEYCODE_ALT_RIGHT, 100))
        add(Key("Win", K.KEYCODE_META_LEFT, 125)); add(Key("Caps", K.KEYCODE_CAPS_LOCK, 58))
        add(Key("Tab", K.KEYCODE_TAB, 15)); add(Key("Esc", K.KEYCODE_ESCAPE, 1))
        add(Key("Bksp", K.KEYCODE_DEL, 14)); add(Key("Del", K.KEYCODE_FORWARD_DEL, 111))
        add(Key("Home", K.KEYCODE_MOVE_HOME, 102)); add(Key("End", K.KEYCODE_MOVE_END, 107))
        add(Key("PgUp", K.KEYCODE_PAGE_UP, 104)); add(Key("PgDn", K.KEYCODE_PAGE_DOWN, 109))
        add(Key("Ins", K.KEYCODE_INSERT, 110))
        add(Key("`", K.KEYCODE_GRAVE, 41)); add(Key("-", K.KEYCODE_MINUS, 12)); add(Key("=", K.KEYCODE_EQUALS, 13))
        add(Key("[", K.KEYCODE_LEFT_BRACKET, 26)); add(Key("]", K.KEYCODE_RIGHT_BRACKET, 27))
        add(Key("\\", K.KEYCODE_BACKSLASH, 43)); add(Key(";", K.KEYCODE_SEMICOLON, 39))
        add(Key("'", K.KEYCODE_APOSTROPHE, 40)); add(Key(",", K.KEYCODE_COMMA, 51))
        add(Key(".", K.KEYCODE_PERIOD, 52)); add(Key("/", K.KEYCODE_SLASH, 53))
        val kp = intArrayOf(82, 79, 80, 81, 75, 76, 77, 71, 72, 73)
        for (i in 0..9) add(Key("N$i", K.KEYCODE_NUMPAD_0 + i, kp[i]))
        add(Key("N*", K.KEYCODE_NUMPAD_MULTIPLY, 55)); add(Key("N/", K.KEYCODE_NUMPAD_DIVIDE, 98))
        val fscan = intArrayOf(59, 60, 61, 62, 63, 64, 65, 66, 67, 68, 87, 88)
        for (i in 0..11) add(Key("F${i + 1}", K.KEYCODE_F1 + i, fscan[i]))
    }
    private val byCode: Map<Int, Key> = HashMap<Int, Key>().also { m -> all.forEach { if (!m.containsKey(it.code)) m[it.code] = it } }
    fun name(code: Int) = byCode[code]?.name ?: "?"
    fun scan(code: Int) = byCode[code]?.scan ?: 0
}

object Presets {
    class D(val l: String, val fx: Float, val fy: Float, val dx: Float = 0f, val dy: Float = 0f,
            val s: Int = 60, val shape: Int = 0, val key: Int = 0,
            val ku: Int = 0, val kd: Int = 0, val kl: Int = 0, val kr: Int = 0,
            val gp: Int = -1, val ax: Int = -1, val rep: Boolean = false)
    class P(val id: String, val name: String, val d: List<D>)

    // gp = índice do botão no mapeamento "standard" do navegador: 0 A, 1 B, 2 X, 3 Y, 4 LB, 5 RB, 6 LT, 7 RT,
    // 8 Back, 9 Start, 10 L3, 11 R3, 12 ↑, 13 ↓, 14 ←, 15 →, 16 Guide
    private fun dpad(fx: Float, fy: Float) = listOf(
        D("▲", fx, fy, 0f, -50f, key = K.KEYCODE_DPAD_UP, gp = 12, rep = true), D("▼", fx, fy, 0f, 50f, key = K.KEYCODE_DPAD_DOWN, gp = 13, rep = true),
        D("◀", fx, fy, -50f, 0f, key = K.KEYCODE_DPAD_LEFT, gp = 14, rep = true), D("▶", fx, fy, 50f, 0f, key = K.KEYCODE_DPAD_RIGHT, gp = 15, rep = true))
    // teclas: padrão de emuladores (RetroArch): A=X, B=Z, X=S, Y=A. Controle: posicional (baixo=A, direita=B, esquerda=X, cima=Y)
    private fun face(fx: Float, fy: Float, t: String, r: String, b: String, l: String) = listOf(
        D(t, fx, fy, 0f, -50f, key = K.KEYCODE_S, gp = 3), D(r, fx, fy, 50f, 0f, key = K.KEYCODE_X, gp = 1),
        D(b, fx, fy, 0f, 50f, key = K.KEYCODE_Z, gp = 0), D(l, fx, fy, -50f, 0f, key = K.KEYCODE_A, gp = 2))
    private fun shoulders(l1: String, l2: String, r1: String, r2: String) = listOf(
        D(l1, 0.07f, 0.21f, shape = 1, key = K.KEYCODE_Q, gp = 4), D(l2, 0.07f, 0.07f, shape = 1, key = K.KEYCODE_E, gp = 6),
        D(r1, 0.93f, 0.21f, shape = 1, key = K.KEYCODE_W, gp = 5), D(r2, 0.93f, 0.07f, shape = 1, key = K.KEYCODE_R, gp = 7))
    // analógicos: teclas esquerdo = I/K/J/L (clique V), direito = numérico 8/2/4/6 (clique N0); controle: eixos 0-1 e 2-3
    private fun lstick(fx: Float, fy: Float) = D("L3", fx, fy, s = 84, shape = 4, key = K.KEYCODE_V,
        ku = K.KEYCODE_I, kd = K.KEYCODE_K, kl = K.KEYCODE_J, kr = K.KEYCODE_L, gp = 10, ax = 0)
    private fun rstick(fx: Float, fy: Float) = D("R3", fx, fy, s = 84, shape = 4, key = K.KEYCODE_NUMPAD_0,
        ku = K.KEYCODE_NUMPAD_8, kd = K.KEYCODE_NUMPAD_2, kl = K.KEYCODE_NUMPAD_4, kr = K.KEYCODE_NUMPAD_6, gp = 11, ax = 2)
    private fun sel2(a: String, b: String, fy: Float) = listOf(
        D(a, 0.41f, fy, s = 48, shape = 2, key = K.KEYCODE_SHIFT_RIGHT, gp = 8),
        D(b, 0.59f, fy, s = 48, shape = 2, key = K.KEYCODE_ENTER, gp = 9))
    private fun shouldersOld() = listOf(
        D("L", .08f, .12f, shape = 1, key = K.KEYCODE_Q, gp = 4), D("R", .92f, .12f, shape = 1, key = K.KEYCODE_W, gp = 5))
    private fun mid(a: String, b: String) = listOf(
        D(a, 0.40f, 0.88f, s = 48, shape = 2, key = K.KEYCODE_SHIFT_RIGHT, gp = 8),
        D(b, 0.60f, 0.88f, s = 48, shape = 2, key = K.KEYCODE_ENTER, gp = 9))

    val all: List<P> = listOf(
        P("ps", "PlayStation", dpad(.17f, .50f) + face(.83f, .50f, "△", "○", "✕", "□") +
            shoulders("L1", "L2", "R1", "R2") + listOf(lstick(.36f, .76f), rstick(.64f, .76f)) +
            sel2("Select", "Start", .28f) + listOf(D("PS", .50f, .46f, s = 44, key = K.KEYCODE_GRAVE, gp = 16))),
        P("xbox", "Xbox", listOf(lstick(.16f, .42f)) + dpad(.34f, .74f) + face(.84f, .42f, "Y", "B", "A", "X") +
            listOf(rstick(.66f, .74f)) + shoulders("LB", "LT", "RB", "RT") + sel2("View", "Menu", .30f) +
            listOf(D("Xbox", .50f, .17f, s = 44, key = K.KEYCODE_GRAVE, gp = 16))),
        P("switch", "Nintendo Switch", listOf(lstick(.16f, .42f)) + dpad(.34f, .74f) + face(.84f, .42f, "X", "A", "B", "Y") +
            listOf(rstick(.66f, .74f)) + shoulders("L", "ZL", "R", "ZR") + sel2("−", "+", .30f) +
            listOf(D("Home", .56f, .50f, s = 40, key = K.KEYCODE_GRAVE, gp = 16),
                D("Capt", .44f, .50f, s = 40, key = K.KEYCODE_BACKSLASH))),
        P("snes", "Super Nintendo", dpad(.18f, .62f) + face(.82f, .62f, "X", "A", "B", "Y") +
            shouldersOld() + mid("Select", "Start")),
        P("nes", "NES", dpad(.18f, .62f) +
            listOf(D("B", .76f, .66f, key = K.KEYCODE_Z, gp = 0), D("A", .90f, .58f, key = K.KEYCODE_X, gp = 1)) +
            mid("Select", "Start")),
        P("md", "Mega Drive", dpad(.18f, .62f) +
            listOf(D("A", .70f, .68f, key = K.KEYCODE_Z, gp = 0), D("B", .82f, .60f, key = K.KEYCODE_X, gp = 1),
                D("C", .94f, .52f, key = K.KEYCODE_C, gp = 2),
                D("Start", .50f, .88f, s = 48, shape = 2, key = K.KEYCODE_ENTER, gp = 9))),
        P("n64", "Nintendo 64", dpad(.16f, .58f) + listOf(lstick(.38f, .74f)) + listOf(
            D("A", .64f, .76f, key = K.KEYCODE_X, gp = 0), D("B", .76f, .62f, key = K.KEYCODE_Z, gp = 2),
            D("C", .90f, .40f, s = 84, shape = 4, key = K.KEYCODE_NUMPAD_0, ku = K.KEYCODE_NUMPAD_8, kd = K.KEYCODE_NUMPAD_2,
                kl = K.KEYCODE_NUMPAD_4, kr = K.KEYCODE_NUMPAD_6, gp = 11, ax = 2),
            D("L", .07f, .12f, shape = 1, key = K.KEYCODE_Q, gp = 4), D("R", .93f, .12f, shape = 1, key = K.KEYCODE_W, gp = 5),
            D("Z", .07f, .28f, shape = 1, key = K.KEYCODE_E, gp = 6),
            D("Start", .56f, .30f, s = 48, shape = 2, key = K.KEYCODE_ENTER, gp = 9))),
        P("gc", "GameCube", listOf(lstick(.16f, .42f)) + dpad(.34f, .76f) + listOf(
            D("A", .82f, .58f, s = 80, key = K.KEYCODE_X, gp = 0), D("B", .68f, .72f, s = 50, key = K.KEYCODE_Z, gp = 2),
            D("X", .94f, .52f, s = 52, key = K.KEYCODE_S, gp = 1), D("Y", .82f, .34f, s = 52, key = K.KEYCODE_A, gp = 3),
            D("C", .62f, .76f, s = 84, shape = 4, key = K.KEYCODE_NUMPAD_0, ku = K.KEYCODE_NUMPAD_8, kd = K.KEYCODE_NUMPAD_2,
                kl = K.KEYCODE_NUMPAD_4, kr = K.KEYCODE_NUMPAD_6, gp = 11, ax = 2),
            D("L", .07f, .21f, shape = 1, key = K.KEYCODE_Q, gp = 6), D("R", .93f, .21f, shape = 1, key = K.KEYCODE_W, gp = 7),
            D("Z", .78f, .10f, s = 48, shape = 2, key = K.KEYCODE_E, gp = 5),
            D("Start", .50f, .30f, s = 48, shape = 2, key = K.KEYCODE_ENTER, gp = 9))),
        P("wii", "Wii (Wiimote)", dpad(.18f, .62f) + listOf(
            D("2", .76f, .66f, key = K.KEYCODE_X, gp = 0), D("1", .90f, .58f, key = K.KEYCODE_Z, gp = 1),
            D("A", .50f, .28f, key = K.KEYCODE_S, gp = 2), D("B", .36f, .28f, key = K.KEYCODE_A, gp = 3),
            D("−", .40f, .88f, s = 48, shape = 2, key = K.KEYCODE_SHIFT_RIGHT, gp = 8),
            D("Home", .50f, .88f, s = 48, shape = 2, key = K.KEYCODE_GRAVE, gp = 16),
            D("+", .60f, .88f, s = 48, shape = 2, key = K.KEYCODE_ENTER, gp = 9))),
        P("dc", "Dreamcast", dpad(.14f, .40f) + listOf(lstick(.32f, .76f)) + face(.84f, .52f, "Y", "B", "A", "X") + listOf(
            D("L", .07f, .12f, shape = 1, key = K.KEYCODE_Q, gp = 6), D("R", .93f, .12f, shape = 1, key = K.KEYCODE_W, gp = 7),
            D("Start", .50f, .16f, s = 48, shape = 2, key = K.KEYCODE_ENTER, gp = 9))),
        P("arc", "Fliperama", dpad(.18f, .62f) + listOf(
            D("B1", .62f, .42f, key = K.KEYCODE_CTRL_LEFT, gp = 0), D("B2", .76f, .42f, key = K.KEYCODE_ALT_LEFT, gp = 1),
            D("B3", .90f, .42f, key = K.KEYCODE_SPACE, gp = 2), D("B4", .62f, .70f, key = K.KEYCODE_SHIFT_LEFT, gp = 3),
            D("B5", .76f, .70f, key = K.KEYCODE_Z, gp = 4), D("B6", .90f, .70f, key = K.KEYCODE_X, gp = 5),
            D("Coin", .40f, .88f, s = 48, shape = 2, key = K.KEYCODE_5, gp = 8),
            D("Start", .60f, .88f, s = 48, shape = 2, key = K.KEYCODE_1, gp = 9))),
        P("neo", "Neo Geo", dpad(.18f, .62f) + listOf(
            D("A", .58f, .74f, key = K.KEYCODE_Z, gp = 0), D("B", .70f, .66f, key = K.KEYCODE_X, gp = 1),
            D("C", .82f, .58f, key = K.KEYCODE_A, gp = 2), D("D", .94f, .50f, key = K.KEYCODE_S, gp = 3),
            D("Select", .40f, .88f, s = 48, shape = 2, key = K.KEYCODE_SHIFT_RIGHT, gp = 8),
            D("Start", .60f, .88f, s = 48, shape = 2, key = K.KEYCODE_ENTER, gp = 9))),
        P("3do", "3DO", dpad(.18f, .62f) + shouldersOld() + listOf(
            D("A", .66f, .66f, key = K.KEYCODE_Z, gp = 0), D("B", .78f, .58f, key = K.KEYCODE_X, gp = 1),
            D("C", .90f, .50f, key = K.KEYCODE_C, gp = 2)) + mid("X", "P")),
        P("dos", "DOS / PC antigo", dpad(.14f, .60f) + listOf(
            D("Esc", .07f, .10f, s = 48, shape = 2, key = K.KEYCODE_ESCAPE),
            D("Ctrl", .62f, .80f, shape = 1, key = K.KEYCODE_CTRL_LEFT), D("Alt", .74f, .80f, shape = 1, key = K.KEYCODE_ALT_LEFT),
            D("Espaço", .88f, .80f, shape = 1, key = K.KEYCODE_SPACE), D("Shift", .62f, .60f, shape = 1, key = K.KEYCODE_SHIFT_LEFT),
            D("Enter", .88f, .60f, shape = 1, key = K.KEYCODE_ENTER),
            D("Y", .74f, .40f, key = K.KEYCODE_Y), D("N", .88f, .40f, key = K.KEYCODE_N))),
        P("java", "Celular (Java)", dpad(.18f, .55f) + listOf(
            D("F1", .08f, .12f, s = 48, shape = 2, key = K.KEYCODE_F1), D("F2", .28f, .12f, s = 48, shape = 2, key = K.KEYCODE_F2),
            D("OK", .40f, .80f, s = 52, key = K.KEYCODE_ENTER),
            D("1", .74f, .22f, s = 52, key = K.KEYCODE_1), D("2", .82f, .22f, s = 52, key = K.KEYCODE_2), D("3", .90f, .22f, s = 52, key = K.KEYCODE_3),
            D("4", .74f, .42f, s = 52, key = K.KEYCODE_4), D("5", .82f, .42f, s = 52, key = K.KEYCODE_5), D("6", .90f, .42f, s = 52, key = K.KEYCODE_6),
            D("7", .74f, .62f, s = 52, key = K.KEYCODE_7), D("8", .82f, .62f, s = 52, key = K.KEYCODE_8), D("9", .90f, .62f, s = 52, key = K.KEYCODE_9),
            D("*", .74f, .82f, s = 52, key = K.KEYCODE_NUMPAD_MULTIPLY), D("0", .82f, .82f, s = 52, key = K.KEYCODE_0),
            D("#", .90f, .82f, s = 52, key = K.KEYCODE_NUMPAD_DIVIDE))),
        P("gh", "Guitar Hero", listOf(
            D("G", .15f, .80f, key = K.KEYCODE_A, gp = 0), D("R", .30f, .80f, key = K.KEYCODE_S, gp = 1),
            D("Y", .45f, .80f, key = K.KEYCODE_D, gp = 3), D("B", .60f, .80f, key = K.KEYCODE_F, gp = 2),
            D("O", .75f, .80f, key = K.KEYCODE_G, gp = 4),
            D("Strum▲", .90f, .50f, shape = 1, key = K.KEYCODE_DPAD_UP, gp = 12),
            D("Strum▼", .90f, .78f, shape = 1, key = K.KEYCODE_DPAD_DOWN, gp = 13),
            D("Start", .50f, .14f, s = 48, shape = 2, key = K.KEYCODE_ENTER, gp = 9),
            D("Star", .90f, .14f, s = 48, shape = 2, key = K.KEYCODE_SPACE, gp = 8))),
        P("kb", "Teclado (WASD)", listOf(
            D("W", .14f, .45f, key = K.KEYCODE_W), D("A", .07f, .65f, key = K.KEYCODE_A),
            D("S", .14f, .85f, key = K.KEYCODE_S), D("D", .21f, .65f, key = K.KEYCODE_D),
            D("Espaço", .86f, .80f, shape = 1, key = K.KEYCODE_SPACE),
            D("Shift", .72f, .80f, shape = 1, key = K.KEYCODE_SHIFT_LEFT),
            D("E", .90f, .50f, key = K.KEYCODE_E), D("Q", .78f, .50f, key = K.KEYCODE_Q))),
        P("kb70", "Teclado 70%", emptyList())
    )

    fun defaultKey(pid: String, label: String): Int =
        all.firstOrNull { it.id == pid }?.d?.firstOrNull { it.l == label }?.key ?: 0
    fun defaultRep(pid: String, label: String): Boolean =
        all.firstOrNull { it.id == pid }?.d?.firstOrNull { it.l == label }?.rep ?: false
    fun defaultGp(pid: String, label: String): Int =
        all.firstOrNull { it.id == pid }?.d?.firstOrNull { it.l == label }?.gp ?: -1
    fun defaultAxis(pid: String, label: String): Int =
        all.firstOrNull { it.id == pid }?.d?.firstOrNull { it.l == label }?.ax ?: -1

    // ---------- teclado 70% (F-row + 65%: setas e coluna PgUp/PgDn/Home/End) ----------
    private class KK(val label: String, val key: Int, val wu: Float = 1f, val gap: Float = 0f)

    private fun kbRows(): List<List<KK>> {
        fun ltr(s: String) = s.map { KK(it.toString(), K.KEYCODE_A + (it - 'A')) }
        val r0 = listOf(KK("Esc", K.KEYCODE_ESCAPE)) + (1..12).map { KK("F$it", K.KEYCODE_F1 + it - 1) } +
            KK("Del", K.KEYCODE_FORWARD_DEL, gap = 2f)
        val r1 = listOf(KK("`", K.KEYCODE_GRAVE)) + "1234567890".map { KK(it.toString(), K.KEYCODE_0 + (it - '0')) } +
            listOf(KK("-", K.KEYCODE_MINUS), KK("=", K.KEYCODE_EQUALS), KK("⌫", K.KEYCODE_DEL, 2f), KK("PgUp", K.KEYCODE_PAGE_UP))
        val r2 = listOf(KK("Tab", K.KEYCODE_TAB, 1.5f)) + ltr("QWERTYUIOP") +
            listOf(KK("[", K.KEYCODE_LEFT_BRACKET), KK("]", K.KEYCODE_RIGHT_BRACKET),
                KK("\\", K.KEYCODE_BACKSLASH, 1.5f), KK("PgDn", K.KEYCODE_PAGE_DOWN))
        val r3 = listOf(KK("Caps", K.KEYCODE_CAPS_LOCK, 1.75f)) + ltr("ASDFGHJKL") +
            listOf(KK(";", K.KEYCODE_SEMICOLON), KK("'", K.KEYCODE_APOSTROPHE),
                KK("Enter", K.KEYCODE_ENTER, 2.25f), KK("Home", K.KEYCODE_MOVE_HOME))
        val r4 = listOf(KK("Shift", K.KEYCODE_SHIFT_LEFT, 2.25f)) + ltr("ZXCVBNM") +
            listOf(KK(",", K.KEYCODE_COMMA), KK(".", K.KEYCODE_PERIOD), KK("/", K.KEYCODE_SLASH),
                KK("Shift", K.KEYCODE_SHIFT_RIGHT, 1.75f), KK("▲", K.KEYCODE_DPAD_UP), KK("End", K.KEYCODE_MOVE_END))
        val r5 = listOf(KK("Ctrl", K.KEYCODE_CTRL_LEFT, 1.25f), KK("Win", K.KEYCODE_META_LEFT, 1.25f),
            KK("Alt", K.KEYCODE_ALT_LEFT, 1.25f), KK("Space", K.KEYCODE_SPACE, 6.25f),
            KK("Alt", K.KEYCODE_ALT_RIGHT), KK("Ctrl", K.KEYCODE_CTRL_RIGHT),
            KK("◀", K.KEYCODE_DPAD_LEFT, gap = 1f), KK("▼", K.KEYCODE_DPAD_DOWN), KK("▶", K.KEYCODE_DPAD_RIGHT))
        return listOf(r0, r1, r2, r3, r4, r5)
    }

    private fun buildKb(W: Int, H: Int): MutableList<Btn> {
        val u = min(W * 0.94f / 16f, H * 0.5f / 6f)
        val s = (u * 0.92f).toInt()
        val x0 = (W - 16f * u) / 2f
        val y0 = H - 6f * u - u * 0.3f
        val out = mutableListOf<Btn>()
        kbRows().forEachIndexed { r, row ->
            var col = 0f
            row.forEachIndexed { i, k ->
                col += k.gap
                val b = Btn("r${r}c$i", k.label, 0, 0, s, 3, key = k.key, wu = k.wu, pad = ((u - s) / 2f).toInt())
                b.x = (x0 + col * u + (u * k.wu - b.w) / 2f).toInt()
                b.y = (y0 + r * u + (u - b.hh) / 2f).toInt()
                out.add(b)
                col += k.wu
            }
        }
        return out
    }

    fun build(id: String, W: Int, H: Int, dens: Float, padDp: Int = 6): MutableList<Btn> {
        if (id == "kb70") return buildKb(W, H)
        val p = all.firstOrNull { it.id == id } ?: all[0]
        return p.d.map { d ->
            val b = Btn(d.l, d.l, 0, 0, (d.s * dens).toInt(), d.shape, key = d.key, pad = (padDp * dens).toInt(),
                kU = d.ku, kD = d.kd, kL = d.kl, kR = d.kr, gp = d.gp, gpAxis = d.ax, rep = d.rep)
            b.x = (d.fx * W + d.dx * dens - b.w / 2).toInt()
            b.y = (d.fy * H + d.dy * dens - b.hh / 2).toInt()
            b
        }.toMutableList()
    }
}
