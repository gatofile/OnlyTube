package app.tubeonly;

import android.app.Application;
import android.content.Intent;
import android.net.Uri;
import android.util.Log;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.graphics.Bitmap;
import java.lang.ref.WeakReference;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.List;
import org.mozilla.geckoview.*;

public final class TubeApp extends Application {
    GeckoRuntime runtime;
    GeckoSession session;
    org.mozilla.geckoview.MediaSession media;
    private PlaybackController playback;
    boolean playing, ready, loading, pagePainted, closing, navigationStarted;
    private String pendingIncomingLink;
    String title = "YouTube", artist = "", error;
    double position, duration, playbackRate = 1;
    long positionUpdatedAt = SystemClock.elapsedRealtime(), mediaFeatures, artworkGeneration;
    Bitmap artwork;
    boolean canGoBack, homePage;
    WeakReference<MainActivity> activity = new WeakReference<>(null);
    final Map<String, WebExtension> extensions = new LinkedHashMap<>();
    int pending;
    private final Handler ui = new Handler(Looper.getMainLooper());

    void initialize() {
        if (runtime != null) return;
        runtime = GeckoRuntime.create(this, new GeckoRuntimeSettings.Builder()
            .preferredColorScheme(GeckoRuntimeSettings.COLOR_SCHEME_DARK)
            .webManifest(false).remoteDebuggingEnabled(false).consoleOutput(false).build());
        runtime.warmUp();
        GeckoWebExecutor network = new GeckoWebExecutor(runtime);
        network.speculativeConnect("https://m.youtube.com/");
        network.speculativeConnect("https://www.youtube.com/");
        network.speculativeConnect("https://i.ytimg.com/");
        session = new GeckoSession(new GeckoSessionSettings.Builder()
            .usePrivateMode(false).suspendMediaWhenInactive(false)
            .userAgentMode(GeckoSessionSettings.USER_AGENT_MODE_MOBILE)
            .viewportMode(GeckoSessionSettings.VIEWPORT_MODE_MOBILE).build());
        session.setMediaSessionDelegate(new org.mozilla.geckoview.MediaSession.Delegate() {
            @Override public void onActivated(GeckoSession s, org.mozilla.geckoview.MediaSession m) { media = m; }
            @Override public void onDeactivated(GeckoSession s, org.mozilla.geckoview.MediaSession m) {
                playing = false; media = null; if (playback != null) playback.stop();
                PlaybackService.ended();
                session.setPriorityHint(GeckoSession.PRIORITY_DEFAULT);
            }
            @Override public void onPlay(GeckoSession s, org.mozilla.geckoview.MediaSession m) {
                if (closing) return;
                media = m; playing = true; positionUpdatedAt = SystemClock.elapsedRealtime();
                PlaybackService.playing(TubeApp.this);
                session.setPriorityHint(GeckoSession.PRIORITY_HIGH);
            }
            @Override public void onPause(GeckoSession s, org.mozilla.geckoview.MediaSession m) {
                position = currentPosition(); positionUpdatedAt = SystemClock.elapsedRealtime();
                playing = false; if (playback != null) playback.pause();
                PlaybackService.refresh();
                session.setPriorityHint(GeckoSession.PRIORITY_DEFAULT);
            }
            @Override public void onStop(GeckoSession s, org.mozilla.geckoview.MediaSession m) {
                playing = false; if (playback != null) playback.stop();
                PlaybackService.ended();
                session.setPriorityHint(GeckoSession.PRIORITY_DEFAULT);
            }
            @Override public void onMetadata(GeckoSession s, org.mozilla.geckoview.MediaSession m, org.mozilla.geckoview.MediaSession.Metadata data) {
                String nextTitle = data.title == null ? "YouTube" : data.title;
                if (!title.equals(nextTitle)) artwork = null;
                title = nextTitle;
                artist = data.artist == null ? "" : data.artist;
                PlaybackService.refresh();
                long request = ++artworkGeneration;
                if (data.artwork != null) data.artwork.getBitmap(384).accept(bitmap -> ui.post(() -> {
                    if (!closing && request == artworkGeneration) { artwork = bitmap; PlaybackService.refresh(); }
                }), error -> { /* Metadata and controls still work without artwork. */ });
            }
            @Override public void onPositionState(GeckoSession s, org.mozilla.geckoview.MediaSession m, org.mozilla.geckoview.MediaSession.PositionState state) {
                position = Double.isFinite(state.position) ? Math.max(0, state.position) : 0;
                duration = state.duration;
                playbackRate = Double.isFinite(state.playbackRate) && state.playbackRate > 0 ? state.playbackRate : 1;
                positionUpdatedAt = SystemClock.elapsedRealtime();
                PlaybackService.refresh();
            }
            @Override public void onFeatures(GeckoSession s, org.mozilla.geckoview.MediaSession m, long features) {
                mediaFeatures = features; PlaybackService.refresh();
            }
        });
        session.open(runtime);
        session.setPriorityHint(GeckoSession.PRIORITY_HIGH);
        installExtensions();
    }

    void installExtensions() {
        if (loading) return;
        error = null; loading = true; pending = 4;
        runtime.getWebExtensionController().list().accept(installed -> ui.post(() -> useInstalled(installed)),
            exception -> ui.post(() -> useInstalled(java.util.Collections.emptyList())));
    }

    private void useInstalled(List<WebExtension> installed) {
        reuseOrInstall(installed, "ublock", "uBlock0@raymondhill.net", "1.76.0");
        reuseOrInstall(installed, "sponsorblock", "sponsorBlocker@ajay.app", "6.1.7");
        reuseOrInstall(installed, "background", "video-bg-play@timdream.org", "1.8.1");
        reuseOrInstall(installed, "appearance", "appearance@tubeonly.app", "1.4.0");
    }

    private void reuseOrInstall(List<WebExtension> installed, String folder, String id, String version) {
        for (WebExtension extension : installed) {
            if (id.equals(extension.id) && extension.metaData != null &&
                version.equals(extension.metaData.version)) {
                register(folder, extension);
                return;
            }
        }
        install(folder, id);
    }

    private void register(String folder, WebExtension extension) {
        if (closing) return;
        extensions.put(folder, extension);
        if ("appearance".equals(folder)) {
            session.getWebExtensionController().setMessageDelegate(extension,
                new WebExtension.MessageDelegate() {
                    @Override public GeckoResult<Object> onMessage(String nativeApp, Object message,
                            WebExtension.MessageSender sender) {
                        if (sender.session != session || sender.url == null) return GeckoResult.fromValue(null);
                        Uri url = Uri.parse(sender.url);
                        if (!"https".equals(url.getScheme()) || !"m.youtube.com".equals(url.getHost())) {
                            return GeckoResult.fromValue(null);
                        }
                        if ("open-settings".equals(message)) {
                            ui.post(() -> {
                                MainActivity current = activity.get();
                                if (!closing && current != null) current.showSettings();
                            });
                        } else if ("refresh-home".equals(message)) {
                            ui.post(() -> {
                                if (!closing && homePage) session.reload(GeckoSession.LOAD_FLAGS_BYPASS_CACHE);
                            });
                        }
                        return GeckoResult.fromValue(null);
                    }
                }, "onlytube_settings");
        }
        Log.i("OnlyTube", "Started extension: " + folder);
        startPageWhenProtected();
        completeInstall();
    }

    void setExtensionEnabled(String key, boolean enabled, Runnable success, Runnable failure) {
        WebExtension extension = extensions.get(key);
        if (extension == null || closing) { failure.run(); return; }
        WebExtensionController controller = runtime.getWebExtensionController();
        GeckoResult<WebExtension> result = enabled
                ? controller.enable(extension, WebExtensionController.EnableSource.USER)
                : controller.disable(extension, WebExtensionController.EnableSource.USER);
        result.accept(updated -> ui.post(() -> {
            if (closing) return;
            extensions.put(key, updated);
            session.reload();
            success.run();
        }), error -> ui.post(() -> {
            Log.e("OnlyTube", "Could not change extension: " + key, error);
            if (!closing) failure.run();
        }));
    }

    void openIncomingLink(String target) {
        if (closing || target == null) return;
        if (!navigationStarted) {
            pendingIncomingLink = target;
            return;
        }
        loadIncomingLink(target);
    }

    private void loadIncomingLink(String target) {
        session.loadUri(target);
        // Never log the URL or its identifying query parameters.
        Log.i("OnlyTube", "Opened incoming YouTube link");
    }

    private void startPageWhenProtected() {
        // Start networking and rendering as soon as blocking and dark canvas support are ready.
        // SponsorBlock and background support can finish starting in parallel with the page.
        if (!navigationStarted && error == null && extensions.containsKey("ublock") && extensions.containsKey("appearance")) {
            navigationStarted = true;
            runtime.getWebExtensionController().setTabActive(session, true);
            if (pendingIncomingLink != null) {
                String target = pendingIncomingLink;
                pendingIncomingLink = null;
                loadIncomingLink(target);
            } else session.loadUri("https://m.youtube.com/");
        }
    }

    private void install(String folder, String id) {
        runtime.getWebExtensionController().ensureBuiltIn("resource://android/assets/" + folder + "/", id).accept(extension -> ui.post(() -> {
            register(folder, extension);
        }), exception -> ui.post(() -> {
            Log.e("OnlyTube", "Extension installation failed: " + folder, exception);
            error = "Could not start " + folder + ". Tap Retry to try again.";
            completeInstall();
        }));
    }

    private void completeInstall() {
        if (closing) return;
        if (--pending > 0) return;
        loading = false;
        if (error == null) {
            ready = true;
            startPageWhenProtected();
        }
        MainActivity a = activity.get(); if (a != null) a.showStartupState();
    }

    void holdPlaybackFocus() {
        if (closing || !playing) return;
        if (playback == null) playback = new PlaybackController(this);
        playback.play();
    }

    double currentPosition() {
        double value = position + (playing ? (SystemClock.elapsedRealtime() - positionUpdatedAt) * playbackRate / 1000.0 : 0);
        return Double.isFinite(duration) && duration > 0 ? Math.min(duration, value) : value;
    }

    void closeApp() {
        if (closing) return;
        closing = true;
        playing = false;
        if (media != null) media.stop();
        if (playback != null) { playback.dispose(); playback = null; }
        stopService(new Intent(this, TaskLifecycleService.class));
        stopService(new Intent(this, PlaybackService.class));
        if (runtime == null) { android.os.Process.killProcess(android.os.Process.myPid()); return; }
        // Let Gecko close its profile and cookie database before terminating this process.
        runtime.setDelegate(new GeckoRuntime.Delegate() {
            @Override public void onShutdown() {
                android.os.Process.killProcess(android.os.Process.myPid());
            }
        });
        session.close();
        runtime.shutdown();
        ui.postDelayed(() -> android.os.Process.killProcess(android.os.Process.myPid()), 5_000L);
    }
}
