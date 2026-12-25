package app.tubeonly;

import android.content.*;
import android.media.*;
import android.os.*;

/** Audio focus and a bounded playback wake lock, without notifications or a foreground service. */
final class PlaybackController {
    private final TubeApp app;
    private final AudioManager audio;
    private final AudioFocusRequest focus;
    private final PowerManager.WakeLock wakeLock;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private boolean focusHeld, resumeOnFocus;
    private final Runnable renew = new Runnable() {
        @Override public void run() {
            if (app.playing && !app.closing) {
                wakeLock.acquire(120_000L);
                ui.postDelayed(this, 60_000L);
            }
        }
    };
    private final BroadcastReceiver noisy = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            resumeOnFocus = false;
            if (app.media != null) app.media.pause();
        }
    };

    PlaybackController(TubeApp application) {
        app = application;
        audio = app.getSystemService(AudioManager.class);
        wakeLock = app.getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "OnlyTube:Playback");
        wakeLock.setReferenceCounted(false);
        focus = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE).build())
            .setOnAudioFocusChangeListener(change -> {
                if (app.media == null || app.closing) return;
                if (change == AudioManager.AUDIOFOCUS_GAIN) {
                    focusHeld = true;
                    if (resumeOnFocus) { resumeOnFocus = false; app.media.play(); }
                } else {
                    focusHeld = false;
                    resumeOnFocus = change != AudioManager.AUDIOFOCUS_LOSS && app.playing;
                    app.media.pause();
                }
            }).build();
        IntentFilter filter = new IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY);
        if (Build.VERSION.SDK_INT >= 33) app.registerReceiver(noisy, filter, Context.RECEIVER_NOT_EXPORTED);
        else app.registerReceiver(noisy, filter);
    }

    void play() {
        if (!focusHeld) focusHeld = audio.requestAudioFocus(focus) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
        if (!focusHeld) {
            if (app.media != null) app.media.pause();
            return;
        }
        wakeLock.acquire(120_000L);
        ui.removeCallbacks(renew);
        ui.postDelayed(renew, 60_000L);
    }

    void pause() {
        ui.removeCallbacks(renew);
        if (wakeLock.isHeld()) wakeLock.release();
        if (!resumeOnFocus) { audio.abandonAudioFocusRequest(focus); focusHeld = false; }
    }

    /** The person, or the sleep timer, wants it to stay paused after a call. */
    void cancelResume() { resumeOnFocus = false; }

    void stop() { resumeOnFocus = false; pause(); }

    void dispose() { stop(); app.unregisterReceiver(noisy); }
}
