package br.naldo.mesatela;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;

/** Roda dentro do Shizuku, com permissão de shell (ADB). */
public class ShellService extends IShell.Stub {
    public ShellService() {}

    @Override public void destroy() { System.exit(0); }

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
