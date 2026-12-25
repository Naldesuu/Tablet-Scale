package br.naldo.mesatela;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.os.IBinder;

/** Mantém o app vivo enquanto a correção da caneta está ligada. */
public class PenService extends Service {
    private static final String STOP = "stop", CHANNEL = "caneta";

    private static PenService live;

    /**
     * Só encerra depois de startForeground: parar antes disso derruba o app.
     * Se o serviço ainda não subiu, onStartCommand vê que a correção parou e sai sozinho.
     */
    static void stop() { if (live != null) live.stopSelf(); }

    @Override public void onDestroy() {
        if (live == this) live = null;
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent i) { return null; }

    @Override public int onStartCommand(Intent i, int flags, int id) {
        App app = (App) getApplication();
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel(
                CHANNEL, "Correção da caneta", NotificationManager.IMPORTANCE_LOW));
        PendingIntent open = PendingIntent.getActivity(this, 0,
                new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
        PendingIntent stop = PendingIntent.getService(this, 1,
                new Intent(this, PenService.class).setAction(STOP), PendingIntent.FLAG_IMMUTABLE);
        Notification n = new Notification.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_tile)
                .setContentTitle("Correção da caneta ligada")
                .setContentText(app.pen.name())
                .setContentIntent(open)
                .setOngoing(true)
                .addAction(new Notification.Action.Builder(null, "Desligar", stop).build())
                .build();
        startForeground(1, n);
        live = this;
        if (i != null && STOP.equals(i.getAction())) app.pen.stopByUser();
        if (!app.pen.active) stopSelf();
        return START_NOT_STICKY;
    }
}
