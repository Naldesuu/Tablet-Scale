package br.naldo.mesatela;

import br.naldo.mesatela.IPenCallback;

interface IShell {
    void destroy() = 16777114; // código reservado pelo Shizuku
    String exec(in String[] cmd) = 1;
    /** Assume o controle da caneta. Devolve a saída do getevent, ou "!" + erro. */
    String penOpen(IPenCallback cb) = 2;
    void penMap(in float[] map) = 3;
    void penCalibrate(boolean on) = 4;
    void penClose() = 5;
    /** "id=ação;id=ação". Detectando, os botões só são avisados, sem agir. */
    void penButtons(String map, boolean detecting) = 6;
}
