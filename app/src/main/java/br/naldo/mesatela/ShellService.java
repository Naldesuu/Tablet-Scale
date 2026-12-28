package br.naldo.mesatela;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;

/** Roda dentro do Shizuku, com permissão de shell (ADB). */
public class ShellService extends IShell.Stub {
    public ShellService() {}

    private PenReader reader;

    @Override public void destroy() { System.exit(0); }

    @Override public synchronized String penOpen(IPenCallback cb) {
        penClose();
        String r = exec(new String[]{"getevent", "-lip"});
        GeteventParser.Pen pen = GeteventParser.pen(r);
        if (pen == null || pen.path.isEmpty())
            return "!Nenhuma caneta encontrada. Conecte a mesa pelo adaptador OTG e tente de novo.";
        try { reader = new PenReader(pen, GeteventParser.padPaths(r, pen), cb); }
        catch (Throwable t) {
            Throwable c = t.getCause() == null ? t : t.getCause();
            return "!Não consegui assumir o controle da mesa: " + c.getMessage();
        }
        return r;
    }

    @Override public synchronized void penMap(float[] map) { if (reader != null) reader.setMap(map); }

    @Override public synchronized void penCalibrate(boolean on) { if (reader != null) reader.setCalibrating(on); }

    @Override public synchronized void penButtons(String map, boolean detecting) {
        if (reader != null) reader.setButtons(map, detecting);
    }

    @Override public synchronized void penClose() {
        if (reader != null) reader.closeAndWait();
        reader = null;
    }

    /** Devolve "código de saída\ntexto". */
    @Override public String exec(String[] cmd) {
        try {
            Process p = new ProcessBuilder(cmd).redirectErrorStream(true).start();
            p.getOutputStream().close();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            try (InputStream in = p.getInputStream()) {
                for (int n; (n = in.read(buf)) > 0; ) out.write(buf, 0, n);
            }
            return p.waitFor() + "\n" + out.toString("UTF-8").trim();
        } catch (Exception e) {
            return "-1\n" + e;
        }
    }
}
