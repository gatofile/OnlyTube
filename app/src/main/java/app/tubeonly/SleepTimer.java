package app.tubeonly;

import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

/** Fades the sound out and pauses after a while, or when the current video ends. It lives in the
 * app rather than the page, so a reload or a locked phone cannot lose it. */
final class SleepTimer {
    /** Just before the next video would start. */
    private static final long BEFORE_END_MS = 400, NEAR_END_MS = 3_000;
    static final long FADE_MS = 30_000;
    private static final long FADE_STEP_MS = 250;
    private final TubeApp app;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final Runnable due = this::due;
    private long until; // elapsedRealtime, or 0
    private boolean video, unknownLength, played;
    private String current;
    private long videoEnd; // elapsedRealtime, or 0 when unknown
    private final Runnable fade = this::fade, fullVolume = this::fullVolume;
    private long fadeLength; // 0 while the sound is at its normal volume
    private double volume = 1;

    SleepTimer(TubeApp app) { this.app = app; }

    boolean active() { return video || until > 0; }

    double volume() { return volume; }

    /** Up to a whole day. */
    static boolean offered(int minutes) { return minutes >= 1 && minutes <= 24 * 60; }

    void startMinutes(int minutes) {
        app.saveSleepMinutes(minutes);
        EventLog.add("Sleep timer", "set to " + minutes + " minutes");
        start(minutes * 60_000L);
    }

    void start(long milliseconds) {
        clear();
        fullVolume();
        until = SystemClock.elapsedRealtime() + milliseconds;
        played = app.playing;
        ui.postDelayed(due, milliseconds);
        fade();
        app.phoneUi.sendSleepTimer();
    }

    void startEndOfVideo() {
        clear();
        fullVolume();
        video = true;
        EventLog.add("Sleep timer", "set to the end of the video");
        current = track();
        followVideo();
        app.phoneUi.sendSleepTimer();
    }

    void cancel() {
        clear();
        fullVolume();
        app.phoneUi.sendSleepTimer();
    }

    private void clear() {
        ui.removeCallbacks(due);
        ui.removeCallbacks(fade);
        until = 0; video = false; unknownLength = false; current = null; videoEnd = 0;
    }

    /** The last seconds get quieter, evenly to the ear. */
    private void fade() {
        ui.removeCallbacks(fade);
        long end = video ? videoEnd - BEFORE_END_MS : until;
        if (end <= 0) return;
        long left = end - SystemClock.elapsedRealtime();
        if (left > FADE_MS) {
            // Also after moving back, or on to another video, in the middle of a fade.
            fullVolume();
            ui.postDelayed(fade, left - FADE_MS);
            return;
        }
        if (fadeLength == 0) fadeLength = Math.max(1, left);
        double part = Math.max(0, Math.min(1, (double)left / fadeLength));
        setVolume(part * part);
        if (left > 0) ui.postDelayed(fade, Math.min(left, FADE_STEP_MS));
    }

    private void fullVolume() {
        ui.removeCallbacks(fullVolume);
        fadeLength = 0;
        setVolume(1);
    }

    private void setVolume(double wanted) {
        if (volume == wanted) return;
        volume = wanted;
        app.phoneUi.sendVolume();
    }

    private String track() { return app.title + "\n" + app.artist; }

    /** Called for every change of video, position and play state. */
    void playbackChanged() {
        // Paused by the timer: the next video that is played is as loud as before.
        if (!active() && volume < 1 && !app.playing) fullVolume();
        long now = SystemClock.elapsedRealtime();
        boolean before = played;
        played = app.playing;
        if (until > 0 && now >= until) {
            // It ran out while the video was already paused: playing again is a new choice. Otherwise its time is now.
            if (app.playing && before) finish(); else if (app.playing) cancel();
            return;
        }
        if (!video) return;
        boolean nearEnd = videoEnd > 0 && now >= videoEnd - NEAR_END_MS && now < videoEnd + 10_000;
        boolean changed = !track().equals(current);
        // A repeated video starts over without changing its name.
        boolean restarted = nearEnd && app.position < 2 && remaining() > 2 * NEAR_END_MS;
        if (changed && unknownLength || nearEnd && (changed || restarted)) {
            // Between two videos nothing plays for a moment; stop the next one when it starts.
            if (app.playing) finish();
            return;
        }
        if (nearEnd && !app.playing) return;
        // Skipping moves the timer to the video that was chosen instead.
        current = track();
        followVideo();
    }

    /** Milliseconds left in the video, or -1 when YouTube has not said how long it is. */
    private long remaining() {
        if (!Double.isFinite(app.duration) || app.duration <= 0) return -1;
        return (long)(Math.max(0, app.duration - app.currentPosition()) / app.playbackRate * 1000);
    }

    private void followVideo() {
        ui.removeCallbacks(due);
        long left = remaining();
        if (app.playing) unknownLength = left < 0;
        videoEnd = app.playing && left >= 0 ? SystemClock.elapsedRealtime() + left : 0;
        if (videoEnd > 0) ui.postDelayed(due, Math.max(0, left - BEFORE_END_MS));
        fade();
    }

    private void due() {
        if (video) {
            long left = remaining();
            if (!app.playing || left < 0) return;
            if (left > BEFORE_END_MS + 300) { followVideo(); return; }
        } else {
            long left = until - SystemClock.elapsedRealtime();
            if (left > 0) { ui.postDelayed(due, left); return; }
        }
        finish();
    }

    private void finish() {
        EventLog.add("Sleep timer", "stops the video");
        clear();
        app.phoneUi.sendSleepTimer();
        app.cancelFocusResume();
        if (app.media != null && app.playing) {
            // Stay silent until the video has really stopped.
            app.pauseVideo();
            ui.postDelayed(fullVolume, 2_000L);
        } else fullVolume();
    }

    boolean endOfVideo() { return video; }

    /** Milliseconds until it stops, or 0 when it is off or waits for the end of the video. */
    long left() { return until > 0 ? Math.max(1, until - SystemClock.elapsedRealtime()) : 0; }
}
