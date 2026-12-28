package br.naldo.mesatela;

import java.util.ArrayList;
import java.util.List;

/**
 * Lê ponteiros do Windows (.cur, .ico e .ani) sem depender de nada do Android.
 * Os arquivos vêm da internet: todo tamanho e posição é conferido antes de usar.
 */
final class CursorFile {
    private CursorFile() {}

    static final class Bad extends Exception { Bad(String m) { super(m); } }

    static final class Frame {
        int w, h, ms;
        /** Ponta do ponteiro, em pixels da imagem. */
        int hotX, hotY;
        int[] argb;   // ou...
        byte[] png;   // ...um PNG inteiro, com w e h ainda desconhecidos
    }

    private static final int MAX_SIDE = 512, MAX_FRAMES = 200, GOOD_SIDE = 128;

    static boolean isPng(byte[] b, int o) {
        return o >= 0 && o + 8 <= b.length && (b[o] & 255) == 0x89 && b[o + 1] == 'P' && b[o + 2] == 'N' && b[o + 3] == 'G';
    }

    /** true para .cur, .ico ou .ani, pelo conteúdo e não pelo nome. */
    static boolean isWindows(byte[] b) {
        return tag(b, 0, "RIFF") || b.length > 22 && u16(b, 0) == 0 && (u16(b, 2) == 1 || u16(b, 2) == 2);
    }

    static List<Frame> parse(byte[] b) throws Bad {
        try {
            if (tag(b, 0, "RIFF") && tag(b, 8, "ACON")) return ani(b);
            if (!isWindows(b)) throw new Bad("Este arquivo não é um ponteiro .cur ou .ani.");
            List<Frame> one = new ArrayList<>();
            one.add(cur(b, 0, b.length));
            return one;
        } catch (IndexOutOfBoundsException e) {
            throw new Bad("O arquivo está incompleto ou corrompido.");
        }
    }

    // ---------- .ani ----------

    private static List<Frame> ani(byte[] b) throws Bad {
        int steps = 0, rate = 6;
        int[] rates = null, seq = null;
        List<Frame> images = new ArrayList<>();
        // O tamanho total do cabeçalho não é usado: programas antigos o deixam zerado.
        int end = b.length;
        for (int o = 12; o + 8 <= end; ) {
            int size = size(b, o + 4), data = o + 8;
            if (tag(b, o, "anih")) {
                steps = u32(b, data + 8);
                rate = u32(b, data + 28);
                if ((u32(b, data + 32) & 1) == 0) throw new Bad("Este .ani usa um formato antigo, sem suporte.");
            } else if (tag(b, o, "rate")) rates = ints(b, data, size);
            else if (tag(b, o, "seq ")) seq = ints(b, data, size);
            else if (tag(b, o, "LIST") && tag(b, data, "fram")) {
                int listEnd = (int) Math.min(b.length, (long) data + size);
                for (int p = data + 4; p + 8 <= listEnd && images.size() < MAX_FRAMES; ) {
                    int s = size(b, p + 4);
                    if (tag(b, p, "icon")) images.add(cur(b, p + 8, s));
                    p = next(p, s);
                }
            }
            o = next(o, size);
        }
        if (images.isEmpty()) throw new Bad("Este .ani não tem nenhuma imagem.");
        int count = seq != null ? seq.length : images.size();
        if (steps > 0) count = Math.min(count, steps);
        List<Frame> out = new ArrayList<>();
        for (int i = 0; i < count && i < MAX_FRAMES; i++) {
            int n = seq != null ? seq[i] : i;
            if (n < 0 || n >= images.size()) continue;
            Frame src = images.get(n), f = new Frame();
            f.w = src.w; f.h = src.h; f.hotX = src.hotX; f.hotY = src.hotY; f.argb = src.argb; f.png = src.png;
            int jiffies = rates != null && i < rates.length ? rates[i] : rate;
            // 1 jiffy = 1/60 s
            f.ms = Math.max(20, Math.min(10000, (int) (Math.max(1, Math.min(600, jiffies)) * 1000L / 60)));
            out.add(f);
        }
        if (out.isEmpty()) out.add(images.get(0));
        return out;
    }

    private static int next(int o, int size) throws Bad {
        long n = o + 8L + size + (size & 1);
        return n > Integer.MAX_VALUE - 16 ? Integer.MAX_VALUE - 16 : (int) n;
    }

    // ---------- .cur e .ico ----------

    private static Frame cur(byte[] b, int start, int length) throws Bad {
        boolean cursor = u16(b, start + 2) == 2;
        int count = u16(b, start + 4), best = -1, bestSide = 0, bestDepth = -1;
        if (count == 0) throw new Bad("O ponteiro está vazio.");
        for (int i = 0; i < count; i++) {
            int e = start + 6 + 16 * i, at = start + size(b, e + 12);
            int side = (b[e] & 255) == 0 ? 256 : b[e] & 255;
            int depth = isPng(b, at) ? 32 : u16(b, at + 14);
            // A maior até 128 px; se todas passarem disso, a menor.
            boolean fits = side <= GOOD_SIDE, bestFits = bestSide <= GOOD_SIDE;
            boolean better = best < 0 || fits != bestFits ? best < 0 || fits
                    : side != bestSide ? (side > bestSide) == fits : depth > bestDepth;
            if (better) { best = e; bestSide = side; bestDepth = depth; }
        }
        int at = start + size(b, best + 12), size = size(b, best + 8);
        Frame f = isPng(b, at) ? png(b, at, Math.min(size, b.length - at)) : dib(b, at);
        if (cursor) { f.hotX = u16(b, best + 4); f.hotY = u16(b, best + 6); }
        f.ms = 100;
        return f;
    }

    private static Frame png(byte[] b, int at, int size) {
        Frame f = new Frame();
        f.png = java.util.Arrays.copyOfRange(b, at, at + size);
        return f;
    }

    /** Bitmap com a imagem e, logo depois, a máscara de transparência; as linhas vêm de baixo para cima. */
    private static Frame dib(byte[] b, int at) throws Bad {
        int header = u32(b, at), w = u32(b, at + 4), h = u32(b, at + 8) / 2, bits = u16(b, at + 14);
        int compression = u32(b, at + 16), used = u32(b, at + 32);
        if (header < 40 || header > 124 || w < 1 || h < 1 || w > MAX_SIDE || h > MAX_SIDE)
            throw new Bad("O ponteiro tem um formato sem suporte.");
        if (compression != 0 && !(compression == 3 && bits == 32))
            throw new Bad("O ponteiro usa uma compressão sem suporte.");
        if (bits != 1 && bits != 4 && bits != 8 && bits != 16 && bits != 24 && bits != 32)
            throw new Bad("O ponteiro tem cores em um formato sem suporte.");
        int palette = at + header + (compression == 3 && header == 40 ? 12 : 0);
        int colors = bits > 8 ? 0 : used > 0 && used <= 1 << bits ? used : 1 << bits;
        int pixels = palette + colors * 4, stride = (w * bits + 31) / 32 * 4, maskStride = (w + 31) / 32 * 4;
        int mask = pixels + stride * h;
        boolean hasMask = (long) mask + (long) maskStride * h <= b.length;
        Frame f = new Frame();
        f.w = w;
        f.h = h;
        f.argb = new int[w * h];
        boolean alpha = false;
        for (int y = 0; y < h; y++) {
            int row = pixels + stride * (h - 1 - y);
            for (int x = 0; x < w; x++) {
                int c;
                if (bits <= 8) {
                    int v = b[row + x * bits / 8] & 255, n = v >> (8 - bits - x * bits % 8) & (1 << bits) - 1;
                    c = n < colors ? u32(b, palette + n * 4) & 0xFFFFFF : 0;
                } else if (bits == 16) {
                    int v = u16(b, row + x * 2);
                    c = (v >> 10 & 31) * 255 / 31 << 16 | (v >> 5 & 31) * 255 / 31 << 8 | (v & 31) * 255 / 31;
                } else if (bits == 24) {
                    int p = row + x * 3;
                    c = (b[p + 2] & 255) << 16 | (b[p + 1] & 255) << 8 | b[p] & 255;
                } else {
                    c = u32(b, row + x * 4);
                    if (c >>> 24 != 0) alpha = true;
                }
                f.argb[y * w + x] = c;
            }
        }
        if (alpha) return f;
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            int i = y * w + x, c = f.argb[i] & 0xFFFFFF;
            boolean clear = hasMask && (b[mask + maskStride * (h - 1 - y) + x / 8] >> 7 - x % 8 & 1) != 0;
            // Transparente com cor clara quer dizer "inverte o fundo"; aqui vira preto.
            f.argb[i] = !clear ? 0xFF000000 | c : c == 0 ? 0 : 0xFF000000;
        }
        return f;
    }

    // ---------- bytes ----------

    private static boolean tag(byte[] b, int o, String t) {
        if (o < 0 || o + 4 > b.length) return false;
        for (int i = 0; i < 4; i++) if (b[o + i] != t.charAt(i)) return false;
        return true;
    }

    private static int u16(byte[] b, int o) { return b[o] & 255 | (b[o + 1] & 255) << 8; }

    private static int u32(byte[] b, int o) { return u16(b, o) | u16(b, o + 2) << 16; }

    /** Um tamanho ou posição: negativo só acontece em arquivo corrompido. */
    private static int size(byte[] b, int o) throws Bad {
        int v = u32(b, o);
        if (v < 0 || v > b.length) throw new Bad("O arquivo está incompleto ou corrompido.");
        return v;
    }

    private static int[] ints(byte[] b, int o, int size) {
        int[] r = new int[Math.min(size / 4, MAX_FRAMES)];
        for (int i = 0; i < r.length; i++) r[i] = u32(b, o + i * 4);
        return r;
    }
}
