package br.naldo.mesatela;

import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;
import android.widget.Toast;

public class ScreenTile extends TileService {
    private App app() { return (App) getApplicationContext(); }

    @Override public void onStartListening() { refresh(); }

    private void refresh() {
        Tile t = getQsTile();
        if (t == null) return;
        t.setState(app().screen.isChanged() ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE);
        t.updateTile();
    }

    @Override public void onClick() {
        App app = app();
        if (!app.screen.isChanged() && !app.hasSaved()) {
            toast("Abra o Tablet Scale e confirme uma resolução primeiro.");
            return;
        }
        app.toggle(err -> {
            if (err != null) toast(err);
            refresh();
        });
    }

    private void toast(String s) { Toast.makeText(getApplicationContext(), s, Toast.LENGTH_LONG).show(); }
}
