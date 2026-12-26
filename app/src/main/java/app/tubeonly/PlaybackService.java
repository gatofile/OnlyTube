package app.tubeonly;

import android.app.*;
import android.content.*;
import android.media.MediaMetadata;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.os.*;
import org.mozilla.geckoview.MediaSession.Feature;

/** One silent media notification and Android media session for active YouTube playback. */
public final class PlaybackService extends Service {
    private static final int NOTIFICATION_ID = 1;
    private static final String CHANNEL = "media_playback";
    private static PlaybackService current;
    private TubeApp app;
    private MediaSession session;
    private boolean foreground, stateKnown, lastPlaying;
    private String lastTitle, lastArtist;
    private long lastDuration = -1;
    private android.graphics.Bitmap lastArtwork;
    private boolean waitingForNext;
    private long lastActions, lastPositionAt;
    private double lastPosition, lastRate;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final Runnable endSession = () -> { if (!app.playing) stopSelf(); waitingForNext = false; };

    static void playing(TubeApp app) {
        if (current != null) {
            current.waitingForNext = false; current.ui.removeCallbacks(current.endSession);
            current.update(true); return;
        }
        try { app.startForegroundService(new Intent(app, PlaybackService.class)); }
        catch (RuntimeException error) {
            EventLog.w("OnlyTube", "Playback service start restricted", error);
            app.holdPlaybackFocus();
        }
    }
    static void refresh() { if (current != null) current.update(false); }
    static void ended() {
        if (current == null) return;
        current.waitingForNext = true;
        current.ui.removeCallbacks(current.endSession);
        current.ui.postDelayed(current.endSession, 2_000L);
    }
    static MediaSession.Token sessionToken() { return current == null ? null : current.session.getSessionToken(); }

    @Override public void onCreate() {
        super.onCreate();
        app = (TubeApp)getApplication();
        createChannel();
        session = new MediaSession(this, "OnlyTube");
        session.setPlaybackToLocal(new android.media.AudioAttributes.Builder()
            .setUsage(android.media.AudioAttributes.USAGE_MEDIA).setContentType(android.media.AudioAttributes.CONTENT_TYPE_MOVIE).build());
        session.setSessionActivity(openApp());
        session.setCallback(new MediaSession.Callback() {
            @Override public void onPlay() { command("play"); }
            @Override public void onPause() { app.pauseVideo(); }
            @Override public void onStop() { stopPlayback(); }
            @Override public void onSeekTo(long milliseconds) {
                if (app.media != null) app.media.seekTo(Math.max(0, milliseconds)/1000.0, false);
            }
            @Override public void onSkipToNext() { if (app.media != null) app.media.nextTrack(); }
            @Override public void onSkipToPrevious() { if (app.media != null) app.media.previousTrack(); }
        });
        session.setFlags(MediaSession.FLAG_HANDLES_MEDIA_BUTTONS | MediaSession.FLAG_HANDLES_TRANSPORT_CONTROLS);
        session.setActive(true);
        current = this;
    }

    /** Also gives an existing channel its name in another language. */
    private void createChannel() {
        NotificationChannel channel = new NotificationChannel(CHANNEL, Texts.t("Media playback"), NotificationManager.IMPORTANCE_LOW);
        channel.setDescription(Texts.t("Silent playback controls for the lock screen and notification shade"));
        channel.setSound(null, null); channel.enableVibration(false); channel.setShowBadge(false);
        channel.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
        getSystemService(NotificationManager.class).createNotificationChannel(channel);
    }

    static void languageChanged() {
        if (current == null) return;
        current.createChannel();
        lookChanged();
    }

    /** The notification is drawn again with the new words or color. */
    static void lookChanged() {
        if (current == null) return;
        current.stateKnown = false;
        current.update(false);
    }

    private void command(String action) {
        startForegroundService(new Intent(this, PlaybackService.class).setAction(action));
    }

    @Override public int onStartCommand(Intent intent, int flags, int id) {
        // Publish immediately; foreground status must precede audio focus and background resume.
        startForeground(NOTIFICATION_ID, notification());
        foreground = true;
        if (app.closing || app.media == null) { stopSelf(); return START_NOT_STICKY; }
        String action = intent == null ? null : intent.getAction();
        if ("stop".equals(action)) { stopPlayback(); return START_NOT_STICKY; }
        if ("play".equals(action)) app.media.play();
        else if ("pause".equals(action)) app.pauseVideo();
        else if ("next".equals(action)) app.media.nextTrack();
        else if ("previous".equals(action)) app.media.previousTrack();
        update(app.playing && !"pause".equals(action));
        return START_NOT_STICKY;
    }

    // Media-session notifications are exempt from POST_NOTIFICATIONS on Android 13+.
    @android.annotation.SuppressLint({"MissingPermission", "NotificationPermission"})
    private void update(boolean acquireFocus) {
        if (app.closing) return;
        boolean metadataChanged = !java.util.Objects.equals(lastTitle, app.title) ||
            !java.util.Objects.equals(lastArtist, app.artist) || lastDuration != durationMs() || lastArtwork != app.artwork;
        if (metadataChanged) {
            MediaMetadata.Builder metadata = new MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, app.title)
                .putString(MediaMetadata.METADATA_KEY_ARTIST, app.artist)
                .putLong(MediaMetadata.METADATA_KEY_DURATION, durationMs());
            if (app.artwork != null) metadata.putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, app.artwork);
            session.setMetadata(metadata.build());
            lastTitle = app.title; lastArtist = app.artist; lastDuration = durationMs(); lastArtwork = app.artwork;
        }
        long actions = PlaybackState.ACTION_PLAY | PlaybackState.ACTION_PAUSE |
            PlaybackState.ACTION_PLAY_PAUSE | PlaybackState.ACTION_STOP;
        if ((app.mediaFeatures & Feature.SEEK_TO) != 0) actions |= PlaybackState.ACTION_SEEK_TO;
        if ((app.mediaFeatures & Feature.NEXT_TRACK) != 0) actions |= PlaybackState.ACTION_SKIP_TO_NEXT;
        if ((app.mediaFeatures & Feature.PREVIOUS_TRACK) != 0) actions |= PlaybackState.ACTION_SKIP_TO_PREVIOUS;
        if (!metadataChanged && !acquireFocus && stateKnown && lastPlaying == app.playing && foreground == (app.playing || waitingForNext) &&
            actions == lastActions && asExpected()) return;
        lastActions = actions; lastPosition = app.position; lastPositionAt = app.positionUpdatedAt; lastRate = app.playbackRate;
        session.setPlaybackState(new PlaybackState.Builder().setActions(actions)
            .setState(app.playing ? PlaybackState.STATE_PLAYING : PlaybackState.STATE_PAUSED,
                Math.max(0, (long)(app.position*1000)), app.playing ? (float)app.playbackRate : 0f,
                app.positionUpdatedAt).build());
        boolean changed = metadataChanged || !stateKnown || lastPlaying != app.playing;
        if (app.playing || waitingForNext) {
            if (!foreground || changed) startForeground(NOTIFICATION_ID, notification());
            foreground = true;
            if (acquireFocus && app.playing) app.holdPlaybackFocus();
        } else {
            // Keep pause/resume controls available, without an idle foreground service.
            if (foreground) stopForeground(STOP_FOREGROUND_DETACH);
            foreground = false;
            if (changed) getSystemService(NotificationManager.class).notify(NOTIFICATION_ID, notification());
        }
        stateKnown = true; lastPlaying = app.playing;
    }

    /** The page tells its position again and again. Android counts on by itself, and wakes the notification for each new one. */
    private boolean asExpected() {
        if (app.playbackRate != lastRate) return false;
        double counted = lastPosition + (app.playing ? (app.positionUpdatedAt - lastPositionAt) / 1000.0 * lastRate : 0);
        return Math.abs(counted - app.position) < 1;
    }
    private long durationMs() { return Double.isFinite(app.duration) && app.duration > 0 ? (long)(app.duration*1000) : 0; }
    private PendingIntent openApp() {
        return PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }
    private PendingIntent action(String action) {
        return PendingIntent.getForegroundService(this, action.hashCode(), new Intent(this, PlaybackService.class)
            .setAction(action), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }
    private Notification notification() {
        Notification.Builder builder = new Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_play).setContentTitle(app.title).setContentText(app.artist)
            .setCategory(Notification.CATEGORY_TRANSPORT).setVisibility(Notification.VISIBILITY_PUBLIC)
            .setContentIntent(openApp()).setOnlyAlertOnce(true).setShowWhen(false)
            .setOngoing(app.playing || waitingForNext).setColor(Theme.accent)
            .addAction(new Notification.Action.Builder(app.playing ? R.drawable.ic_pause : R.drawable.ic_play,
                Texts.t(app.playing ? "Pause" : "Play"), action(app.playing ? "pause" : "play")).build())
            .addAction(new Notification.Action.Builder(R.drawable.ic_close, Texts.t("Stop"), action("stop")).build())
            .setStyle(new Notification.MediaStyle().setMediaSession(session.getSessionToken()).setShowActionsInCompactView(0, 1));
        if (app.artwork != null) builder.setLargeIcon(app.artwork);
        return builder.build();
    }
    private void stopPlayback() {
        app.pauseVideo();
        app.playing = false;
        stopSelf();
    }
    @Override public void onTaskRemoved(Intent rootIntent) { app.closeApp(); stopSelf(); }
    @Override public void onDestroy() {
        current = null;
        ui.removeCallbacksAndMessages(null);
        session.setActive(false); session.release();
        stopForeground(STOP_FOREGROUND_REMOVE);
        getSystemService(NotificationManager.class).cancel(NOTIFICATION_ID);
        if (app.playing && !app.closing) app.pauseVideo();
        super.onDestroy();
    }
    @Override public IBinder onBind(Intent intent) { return null; }
}
