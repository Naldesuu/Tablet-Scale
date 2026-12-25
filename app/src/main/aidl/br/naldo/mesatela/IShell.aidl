package br.naldo.mesatela;

interface IShell {
    void destroy() = 16777114; // código reservado pelo Shizuku
    String exec(in String[] cmd) = 1;
}
