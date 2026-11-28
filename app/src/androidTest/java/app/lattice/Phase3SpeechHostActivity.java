package app.lattice;

import android.app.Activity;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.ResultReceiver;

/** Test APK only. Gives the non-default recognizer a legitimate while-in-use capability.
 * Android 16 does not lend system-recognizer privileges to arbitrary test components.
 * This normal foreground service opens NO microphone, AudioRecord, file or network connection. */
public final class Phase3SpeechHostActivity extends Activity {
    static volatile boolean foregroundActive;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        setTitle("Synthetic dictation test service — no audio capture");
    }
    private boolean launched;
    @Override protected void onResume() {
        super.onResume();
        if (launched) return;
        launched = true;
        // Start from a resumed, visible activity, not a shell-granted background exemption.
        getWindow().getDecorView().post(() -> {
            Intent intent = new Intent(this, MicrophoneCapabilityService.class);
            intent.putExtra("ready",new ResultReceiver(new Handler(Looper.getMainLooper())) {
                @Override protected void onReceiveResult(int code, Bundle data) { finish(); }
            });
            startForegroundService(intent);
        });
    }
    public static final class MicrophoneCapabilityService extends Service {
        @Override public int onStartCommand(Intent intent, int flags, int startId) {
            String channel = "phase3-synthetic-dictation";
            getSystemService(NotificationManager.class).createNotificationChannel(
                    new NotificationChannel(channel,"Synthetic dictation tests",NotificationManager.IMPORTANCE_LOW));
            Notification notification = new Notification.Builder(this,channel)
                    .setSmallIcon(android.R.drawable.ic_btn_speak_now)
                    .setContentTitle("Synthetic dictation test — no audio capture")
                    .setContentText("Test-only permission/lifecycle fixture; no microphone is opened.")
                    .build();
            startForeground(4103,notification,ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE);
            foregroundActive = true;
            @SuppressWarnings("deprecation") ResultReceiver ready = intent.getParcelableExtra("ready");
            if (ready != null) ready.send(1,null);
            return START_NOT_STICKY;
        }
        @Override public void onDestroy() { foregroundActive = false; super.onDestroy(); }
        @Override public IBinder onBind(Intent intent) { return null; }
    }
}
