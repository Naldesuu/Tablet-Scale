package br.naldo.mesatela;

oneway interface IPenCallback {
    void onCursor(float x, float y, boolean visible, boolean down);
    void onTap(int rawX, int rawY);
    void onStopped(String reason);
    void onButton(String id, boolean down);
}
