package de.schroeter.dinoload;

import android.app.Notification;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;

/** Haelt den Download am Leben, auch wenn das Handy gesperrt ist oder eine andere App offen ist. */
public class DownloadService extends Service {

    static final int NOTIZ_ID = 1;

    @Override
    public IBinder onBind(Intent i) { return null; }

    @Override
    public int onStartCommand(Intent i, int flags, int startId) {
        MainActivity.kanaeleAnlegen(this);
        Notification n = MainActivity.laeuftNotiz(this, "Dino Load lädt …", -1);
        if (Build.VERSION.SDK_INT >= 29) startForeground(NOTIZ_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
        else startForeground(NOTIZ_ID, n);
        return START_NOT_STICKY;
    }
}
