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
    private boolean waitingForNext, starting, refused;
    private long lastActions, lastPositionAt;
    private double lastPosition, lastRate;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final Runnable endSession = () -> { if (!app.playing) stopSelf(); waitingForNext = false; };
    private final Runnable notStarted = () -> { starting = false; update(false); };
    /** How long the next video may take. Behind a locked screen Android would not let the player come back after it was gone. */
    private static final long NEXT_SEEN_MS = 2_000L, NEXT_UNSEEN_MS = 30_000L, START_MS = 15_000L;

    /** Android 12 and newer end an app that asks to be a player again from the background, so it stays one while it will play on. */
    private boolean stays() { return app.playing || waitingForNext || starting || app.resumesAfterFocus(); }

    static void playing(TubeApp app) {
        if (current != null) {
            current.waitingForNext = current.starting = current.refused = false;
            current.ui.removeCallbacks(current.endSession); current.ui.removeCallbacks(current.notStarted);
            current.update(true); return;
        }
        try { app.startForegroundService(new Intent(app, PlaybackService.class)); }
        catch (RuntimeException error) {
            EventLog.w("OnlyTube", "Playback service start restricted", error);
            app.holdPlaybackFocus();
        }
    }
    /** The page was asked to play and answers later. Until then this must not leave the foreground. */
    static void starting() {
        if (current == null || current.app.playing) return;
        current.starting = true;
        current.ui.removeCallbacks(current.notStarted);
        current.ui.postDelayed(current.notStarted, START_MS);
    }
    static void refresh() { if (current != null) current.update(false); }
    static void ended() {
        if (current == null) return;
        current.waitingForNext = true;
        current.ui.removeCallbacks(current.endSession);
        long wait = current.app.onScreen() ? NEXT_SEEN_MS : NEXT_UNSEEN_MS;
        current.app.stayAwake(wait);
        current.ui.postDelayed(current.endSession, wait);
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
            @Override public void onPause() { pause(); }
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
        try { startForegroundService(new Intent(this, PlaybackService.class).setAction(action)); }
        catch (IllegalStateException error) {
            EventLog.w("OnlyTube", "Playback command restricted", error);
            if ("play".equals(action) && app.media != null) app.media.play();
        }
    }

    @Override public int onStartCommand(Intent intent, int flags, int id) {
        // Publish immediately; foreground status must precede audio focus and background resume.
        startForeground(NOTIFICATION_ID, notification());
        foreground = true; refused = false;
        if (app.closing || app.media == null) { stopSelf(); return START_NOT_STICKY; }
        String action = intent == null ? null : intent.getAction();
        if ("stop".equals(action)) { stopPlayback(); return START_NOT_STICKY; }
        if ("play".equals(action)) {
            starting();
            app.media.play();
        }
        else if ("pause".equals(action)) pause();
        else if ("next".equals(action)) app.media.nextTrack();
        else if ("previous".equals(action)) app.media.previousTrack();
        update(app.playing && !"pause".equals(action));
        return START_NOT_STICKY;
    }

    // Media-session notifications are exempt from POST_NOTIFICATIONS on Android 13+.
    @android.annotation.SuppressLint({"MissingPermission", "NotificationPermission"})
    private void update(boolean acquireFocus) {
        if (app.closing) return;
        boolean metadataChanged = !java.util.Objects.equals(lastTitle, app.shownTitle()) ||
            !java.util.Objects.equals(lastArtist, app.artist) || lastDuration != durationMs() || lastArtwork != app.artwork;
        if (metadataChanged) {
            MediaMetadata.Builder metadata = new MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, app.shownTitle())
                .putString(MediaMetadata.METADATA_KEY_ARTIST, app.artist)
                .putLong(MediaMetadata.METADATA_KEY_DURATION, durationMs());
            if (app.artwork != null) metadata.putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, app.artwork);
            session.setMetadata(metadata.build());
            lastTitle = app.shownTitle(); lastArtist = app.artist; lastDuration = durationMs(); lastArtwork = app.artwork;
        }
        long actions = PlaybackState.ACTION_PLAY | PlaybackState.ACTION_PAUSE |
            PlaybackState.ACTION_PLAY_PAUSE | PlaybackState.ACTION_STOP;
        if ((app.mediaFeatures & Feature.SEEK_TO) != 0) actions |= PlaybackState.ACTION_SEEK_TO;
        if ((app.mediaFeatures & Feature.NEXT_TRACK) != 0) actions |= PlaybackState.ACTION_SKIP_TO_NEXT;
        if ((app.mediaFeatures & Feature.PREVIOUS_TRACK) != 0) actions |= PlaybackState.ACTION_SKIP_TO_PREVIOUS;
        if (!metadataChanged && !acquireFocus && stateKnown && lastPlaying == app.playing && foreground == (stays() && !refused) &&
            actions == lastActions && asExpected()) return;
        lastActions = actions; lastPosition = app.position; lastPositionAt = app.positionUpdatedAt; lastRate = app.playbackRate;
        session.setPlaybackState(new PlaybackState.Builder().setActions(actions)
            .setState(app.playing ? PlaybackState.STATE_PLAYING : PlaybackState.STATE_PAUSED,
                Math.max(0, (long)(app.position*1000)), app.playing ? (float)app.playbackRate : 0f,
                app.positionUpdatedAt).build());
        boolean changed = metadataChanged || !stateKnown || lastPlaying != app.playing;
        if (stays()) {
            if (!foreground && !refused || changed) try {
                startForeground(NOTIFICATION_ID, notification());
                foreground = true;
            } catch (IllegalStateException error) {
                // Without it the sound still plays for as long as Android lets it.
                EventLog.w("OnlyTube", "Playback in the foreground restricted", error);
                foreground = false; refused = true;
                getSystemService(NotificationManager.class).notify(NOTIFICATION_ID, notification());
            }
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
            .setSmallIcon(R.drawable.ic_play).setContentTitle(app.shownTitle()).setContentText(app.artist)
            .setCategory(Notification.CATEGORY_TRANSPORT).setVisibility(Notification.VISIBILITY_PUBLIC)
            .setContentIntent(openApp()).setOnlyAlertOnce(true).setShowWhen(false)
            .setOngoing(stays()).setColor(Theme.accent)
            .addAction(new Notification.Action.Builder(app.playing ? R.drawable.ic_pause : R.drawable.ic_play,
                Texts.t(app.playing ? "Pause" : "Play"), action(app.playing ? "pause" : "play")).build())
            .addAction(new Notification.Action.Builder(R.drawable.ic_close, Texts.t("Stop"), action("stop")).build())
            .setStyle(new Notification.MediaStyle().setMediaSession(session.getSessionToken()).setShowActionsInCompactView(0, 1));
        if (app.artwork != null) builder.setLargeIcon(app.artwork);
        return builder.build();
    }
    /** By hand, so it also stays paused after a call. */
    private void pause() {
        if (starting) { starting = false; ui.removeCallbacks(notStarted); }
        app.cancelFocusResume();
        app.pauseVideo();
    }
    private void stopPlayback() {
        pause();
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
