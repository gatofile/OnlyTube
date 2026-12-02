package app.tubeonly;

import android.app.Service;
import android.content.Intent;
import android.os.IBinder;

/** Observes task dismissal without adding an idle foreground notification. */
public final class TaskLifecycleService extends Service {
    @Override public int onStartCommand(Intent intent, int flags, int id) { return START_NOT_STICKY; }
    @Override public void onTaskRemoved(Intent rootIntent) {
        ((TubeApp)getApplication()).closeApp();
        stopSelf();
    }
    @Override public IBinder onBind(Intent intent) { return null; }
}
