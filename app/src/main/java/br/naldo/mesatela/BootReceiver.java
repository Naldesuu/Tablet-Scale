package br.naldo.mesatela;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

public class BootReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) {
        if (!Intent.ACTION_BOOT_COMPLETED.equals(i.getAction())) return;
        App app = (App) c.getApplicationContext();
        if (!app.prefs.getBoolean("reset_on_boot", true) || !app.screen.isChanged()) return;
        PendingResult r = goAsync();
        app.reset(err -> r.finish());
    }
}
