package br.naldo.mesatela;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/** Ponteiro escolhido pelo usuário, pronto para desenhar. */
final class CustomCursor {
    static final int MAX_FILE = 40 << 20;
    private static final int MAX_ITEM = 4 << 20, MAX_ITEMS = 150, MAX_MEMORY = 24 << 20, MAX_SIDE = 256;

    /** Um ponteiro dentro de um pacote. */
    static final class Item {
        final String name;
        final byte[] raw;
        Item(String name, byte[] raw) { this.name = name; this.raw = raw; }
    }

    private final List<Bitmap> frames = new ArrayList<>();
    private final List<Integer> ends = new ArrayList<>();
    final int width, height;
    /** Ponta indicada pelo arquivo, em frações da imagem. PNG não traz: vale o canto de cima. */
    final float hotX, hotY;
    private int total;

    private CustomCursor(List<CursorFile.Frame> from) throws CursorFile.Bad {
        long memory = 0;
        for (CursorFile.Frame f : from) {
            Bitmap b = f.png != null ? decode(f.png)
                    : Bitmap.createBitmap(f.argb, f.w, f.h, Bitmap.Config.ARGB_8888);
            if (b == null) throw new CursorFile.Bad("Não consegui abrir a imagem do ponteiro.");
            memory += 4L * b.getWidth() * b.getHeight();
            if (memory > MAX_MEMORY && !frames.isEmpty()) break;
            frames.add(b);
            total += Math.max(1, f.ms);
            ends.add(total);
        }
        width = frames.get(0).getWidth();
        height = frames.get(0).getHeight();
        hotX = Math.max(0, Math.min(1, (float) from.get(0).hotX / width));
        hotY = Math.max(0, Math.min(1, (float) from.get(0).hotY / height));
    }

    static CustomCursor read(byte[] raw) throws CursorFile.Bad {
        List<CursorFile.Frame> frames;
        if (CursorFile.isWindows(raw)) frames = CursorFile.parse(raw);
        else {
            // PNG e outras imagens comuns
            CursorFile.Frame f = new CursorFile.Frame();
            f.png = raw;
            frames = new ArrayList<>();
            frames.add(f);
        }
        try { return new CustomCursor(frames); }
        catch (OutOfMemoryError e) { throw new CursorFile.Bad("A imagem é grande demais."); }
    }

    private static Bitmap decode(byte[] png) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(png, 0, png.length, o);
        int sample = 1;
        while (Math.max(o.outWidth, o.outHeight) / sample > MAX_SIDE) sample *= 2;
        o.inJustDecodeBounds = false;
        o.inSampleSize = sample;
        return BitmapFactory.decodeByteArray(png, 0, png.length, o);
    }

    boolean animated() { return frames.size() > 1; }

    /** Desenha com a ponta em (x, y). Devolve em quantos ms trocar de quadro, ou 0 se for parado. */
    int draw(Canvas c, float x, float y, float scale, float tipX, float tipY, long now, Paint paint) {
        int i = 0, wait = 0;
        if (animated()) {
            int t = (int) (now % total);
            while (i < ends.size() - 1 && ends.get(i) <= t) i++;
            wait = Math.max(16, ends.get(i) - t);
        }
        float w = width * scale, h = height * scale, l = x - tipX * w, top = y - tipY * h;
        // Ponteiro pequeno ampliado fica nítido, sem borrar os pixels.
        paint.setFilterBitmap(scale < 1.5f || width > 64);
        c.drawBitmap(frames.get(i), null, new RectF(l, top, l + w, top + h), paint);
        return wait;
    }

    // ---------- arquivo ou pacote ----------

    static byte[] readAll(InputStream in, int max) throws IOException, CursorFile.Bad {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[16384];
        for (int n; (n = in.read(buf)) > 0; ) {
            if (out.size() + n > max) throw new CursorFile.Bad("O arquivo é grande demais.");
            out.write(buf, 0, n);
        }
        return out.toByteArray();
    }

    /** O próprio arquivo, ou os ponteiros de dentro do .zip. */
    static List<Item> open(String name, byte[] raw) throws CursorFile.Bad {
        List<Item> items = new ArrayList<>();
        if (raw.length > 4 && raw[0] == 'R' && raw[1] == 'a' && raw[2] == 'r' && raw[3] == '!'
                || raw.length > 4 && raw[0] == '7' && raw[1] == 'z' && (raw[2] & 255) == 0xBC)
            throw new CursorFile.Bad("Pacotes .rar e .7z não abrem aqui. Extraia no celular e escolha o .cur ou .ani.");
        if (!(raw.length > 4 && raw[0] == 'P' && raw[1] == 'K')) {
            items.add(new Item(name, raw));
            return items;
        }
        long total = 0;
        // Latin-1 aceita qualquer nome; pacotes antigos do Windows não usam UTF-8.
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(raw),
                java.nio.charset.StandardCharsets.ISO_8859_1)) {
            for (ZipEntry e; items.size() < MAX_ITEMS && (e = zip.getNextEntry()) != null; ) {
                String path = e.getName(), low = path.toLowerCase(Locale.ROOT);
                if (e.isDirectory() || path.contains("__MACOSX")
                        || !(low.endsWith(".cur") || low.endsWith(".ani") || low.endsWith(".png"))) continue;
                byte[] one;
                try { one = readAll(zip, MAX_ITEM); } catch (CursorFile.Bad big) { continue; }
                total += one.length;
                if (total > MAX_FILE) break;
                items.add(new Item(path.substring(Math.max(path.lastIndexOf('/'), path.lastIndexOf('\\')) + 1), one));
            }
        } catch (IOException | IllegalArgumentException e) {
            if (items.isEmpty()) throw new CursorFile.Bad("Não consegui abrir este .zip. Ele pode ter senha ou estar corrompido.");
        }
        // Havendo ponteiros de verdade, as imagens costumam ser só a capa do pacote.
        List<Item> real = new ArrayList<>();
        for (Item i : items) if (CursorFile.isWindows(i.raw)) real.add(i);
        if (!real.isEmpty()) items = real;
        if (items.isEmpty()) throw new CursorFile.Bad("Não há nenhum ponteiro .cur, .ani ou .png neste .zip.");
        return items;
    }
}
