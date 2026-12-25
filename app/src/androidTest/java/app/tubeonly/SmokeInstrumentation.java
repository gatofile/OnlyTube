package app.tubeonly;

import android.app.Instrumentation;
import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.os.SystemClock;
import android.util.Base64;
import java.util.concurrent.atomic.AtomicBoolean;

/** Device integration check: real Gecko video playback and Android lock-screen media controls. */
public final class SmokeInstrumentation extends Instrumentation {
    private static int opened() { return EventLog.recent(5000).split("Picture-in-picture: opened", -1).length; }
    private boolean menus, lab;
    private volatile String pageTitle = "";

    /** With "-e menus true" it goes through the menus instead of playing a video. */
    @Override public void onCreate(Bundle arguments) {
        super.onCreate(arguments);
        lab = arguments != null && "true".equals(arguments.getString("lab"));
        menus = arguments != null && "true".equals(arguments.getString("menus"));
        start();
    }

    private void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }

    private void await(java.util.function.BooleanSupplier condition, String message) {
        long deadline = SystemClock.elapsedRealtime() + 60_000L;
        while (SystemClock.elapsedRealtime() < deadline) {
            AtomicBoolean value = new AtomicBoolean();
            runOnMainSync(() -> value.set(condition.getAsBoolean()));
            if (value.get()) return;
            SystemClock.sleep(200L);
        }
        throw new AssertionError(message + "\n" + EventLog.recent(40));
    }

    private void openAgain(MainActivity activity) {
        getTargetContext().startActivity(new Intent(getTargetContext(), MainActivity.class)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP));
        await(() -> !activity.isInPictureInPictureMode() && activity.hasWindowFocus(), "OnlyTube did not come back");
        SystemClock.sleep(1_000L);
    }

    private static boolean youTubeLoaded() {
        String log = EventLog.recent(40);
        return log.substring(Math.max(0, log.lastIndexOf("App: started, version"))).contains("Page: loaded");
    }

    /** Visible, focused, times drawn, frames of the video, paused. */
    private String[] noticed() { return pageTitle.split(" "); }

    private static boolean movedOn(String[] before, String[] after) {
        return before.length == 5 && after.length == 5 && Integer.parseInt(after[2]) > Integer.parseInt(before[2]) + 10
            && Integer.parseInt(after[3]) > Integer.parseInt(before[3]) + 10;
    }

    /** Hears the page's titles, and passes everything on to the app. */
    private void readTitles(org.mozilla.geckoview.GeckoSession session) {
        org.mozilla.geckoview.GeckoSession.ContentDelegate app = session.getContentDelegate();
        session.setContentDelegate((org.mozilla.geckoview.GeckoSession.ContentDelegate)java.lang.reflect.Proxy.newProxyInstance(
            org.mozilla.geckoview.GeckoSession.ContentDelegate.class.getClassLoader(),
            new Class<?>[]{org.mozilla.geckoview.GeckoSession.ContentDelegate.class}, (proxy, method, arguments) -> {
                if ("onTitleChange".equals(method.getName()) && arguments[1] != null) pageTitle = (String)arguments[1];
                try { return method.invoke(app, arguments); }
                catch (java.lang.reflect.InvocationTargetException failed) { throw failed.getCause(); }
            }));
    }

    private void picture(MainActivity activity, String name) throws java.io.IOException {
        Bitmap screen = getUiAutomation().takeScreenshot();
        if (screen == null) return;
        java.io.File folder = activity.getExternalFilesDir("menus");
        try (java.io.OutputStream out = new java.io.FileOutputStream(new java.io.File(folder, name + ".png"))) {
            screen.compress(Bitmap.CompressFormat.PNG, 100, out);
        }
    }

    /** Writes down where the app is stuck: a frozen app cannot say it itself, and Android ends the test. */
    private static void watchForFreezes() {
        android.os.Looper main = android.os.Looper.getMainLooper();
        android.os.Handler handler = new android.os.Handler(main);
        Thread watch = new Thread(() -> {
            while (true) {
                java.util.concurrent.CountDownLatch answered = new java.util.concurrent.CountDownLatch(1);
                handler.post(answered::countDown);
                try {
                    if (!answered.await(15, java.util.concurrent.TimeUnit.SECONDS)) {
                        StringBuilder where = new StringBuilder("FROZEN for 15 seconds at");
                        for (StackTraceElement line : main.getThread().getStackTrace()) where.append("\n  ").append(line);
                        android.util.Log.e("OnlyTubeTest", where.toString());
                    }
                    Thread.sleep(2_000L);
                } catch (InterruptedException stopped) { return; }
            }
        }, "onlytube-test-watch");
        watch.setDaemon(true);
        watch.start();
    }

    @Override public void onStart() {
        Bundle result = new Bundle();
        try {
            Intent intent = new Intent(getTargetContext(), MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            MainActivity activity = (MainActivity)startActivitySync(intent);
            TubeApp app = (TubeApp)activity.getApplication();
            watchForFreezes();
            if (menus) {
                new MenuChecks(this, activity).run();
                result.putString("stream", "PASS: every menu, theme, color, language, extension switch, sleep timer, recovery, reload and restore.\n");
                finish(Activity.RESULT_OK, result);
                return;
            }
            Bitmap launch = getUiAutomation().takeScreenshot();
            if (launch != null) {
                int pixel = launch.getPixel(Math.max(1, launch.getWidth()/16), launch.getHeight()/2);
                check(android.graphics.Color.red(pixel) < 100 && android.graphics.Color.green(pixel) < 100 && android.graphics.Color.blue(pixel) < 100, "Launch canvas must be dark");
                launch.recycle();
            }
            await(() -> app.ready, "Extensions did not become ready: " + app.error);
            check(app.extensions.size() == 4, "All four extensions must load");
            // YouTube's own page must not arrive after the test page and replace it.
            await(() -> app.navigationStarted && app.pagePainted, "YouTube did not open before the video test");
            // A page that is replaced while it loads is not what happens to anyone who watches a video.
            long settled = SystemClock.elapsedRealtime() + 40_000L;
            while (!youTubeLoaded() && SystemClock.elapsedRealtime() < settled) SystemClock.sleep(250L);
            SystemClock.sleep(1_000L);
            android.util.Log.i("OnlyTubeTest", "YouTube finished loading: " + youTubeLoaded());
            byte[] clip;
            try (java.io.InputStream stream = getContext().getAssets().open("pip-test.webm")) {
                java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream();
                byte[] buffer = new byte[4096]; int n;
                while ((n = stream.read(buffer)) != -1) bytes.write(buffer, 0, n);
                clip = bytes.toByteArray();
            }
            String html = "<html style='background:#0f0f0f'><body style='margin:0;background:#0f0f0f'>" +
                "<video style='width:100%' autoplay loop playsinline controls></video><script>" +
                // The page hands the video over in parts, as YouTube does. With a plain address the engine takes a video that
                // is started before its length is known for a mere sound effect, and never says that it plays.
                "const media=new MediaSource();media.addEventListener('sourceopen',()=>{" +
                "const part=media.addSourceBuffer('video/webm; codecs=\"vp8,opus\"');" +
                "part.addEventListener('updateend',()=>media.endOfStream(),{once:true});" +
                "part.appendBuffer(Uint8Array.from(atob('" + Base64.encodeToString(clip, Base64.NO_WRAP) + "'),c=>c.charCodeAt(0)))},{once:true});" +
                "document.querySelector('video').src=URL.createObjectURL(media);" +
                "navigator.mediaSession.metadata=new MediaMetadata({title:'OnlyTube Test'});" +
                "navigator.mediaSession.setActionHandler('play',()=>document.querySelector('video').play());" +
                "navigator.mediaSession.setActionHandler('pause',()=>document.querySelector('video').pause());" +
                "let drawn=0;(function draw(){drawn++;requestAnimationFrame(draw)})();" +
                // What the page notices, in its title, where the test can read it.
                // The browser counts the frames from zero again when the video starts over.
                "let frames=0,counted=0;setInterval(()=>{const v=document.querySelector('video'),now=v.getVideoPlaybackQuality().totalVideoFrames;" +
                "frames+=now<counted?now:now-counted;counted=now;document.title=" +
                "[document.visibilityState,document.hasFocus(),drawn,frames,v.paused].join(' ')},500);" +
                "document.querySelector('video').play();</script></body></html>";
            String uri = "data:text/html;base64," + Base64.encodeToString(html.getBytes(java.nio.charset.StandardCharsets.UTF_8), Base64.NO_WRAP);
            runOnMainSync(() -> {
                app.session.setNavigationDelegate(null);
                readTitles(app.session);
            });
            runOnMainSync(() -> app.session.loadUri(uri));
            await(() -> app.playing, "Local video did not play");
            await(() -> PlaybackService.sessionToken() != null, "Android media session was not created");
            android.media.session.MediaController controller = new android.media.session.MediaController(activity, PlaybackService.sessionToken());
            await(() -> controller.getPlaybackState() != null && controller.getPlaybackState().getState() == android.media.session.PlaybackState.STATE_PLAYING,
                "Android player did not report playing");
            await(() -> controller.getMetadata() != null && "OnlyTube Test".equals(controller.getMetadata().getString(android.media.MediaMetadata.METADATA_KEY_TITLE)),
                "Lock-screen metadata did not contain the video title");
            // Android posts and removes notifications a moment after it is asked to.
            await(() -> activity.getSystemService(android.app.NotificationManager.class).getActiveNotifications().length == 1,
                "Playback must expose exactly one media notification");
            android.app.Notification posted = activity.getSystemService(android.app.NotificationManager.class).getActiveNotifications()[0].getNotification();
            android.media.session.MediaSession.Token postedToken = posted.extras.getParcelable(android.app.Notification.EXTRA_MEDIA_SESSION);
            check(controller.getSessionToken().equals(postedToken), "The notification must link to the active Android media session");
            android.app.NotificationChannel channel = activity.getSystemService(android.app.NotificationManager.class).getNotificationChannel("media_playback");
            check(channel != null && channel.getSound() == null && channel.getImportance() <= android.app.NotificationManager.IMPORTANCE_LOW,
                "The playback notification must be silent");
            // The page of the test is not YouTube's, so say what that would say.
            org.json.JSONObject shown = new org.json.JSONObject().put("width", 320).put("height", 180)
                .put("left", 0).put("top", 0).put("right", 1080).put("bottom", 608);
            runOnMainSync(() -> activity.pictureInPicture.showsVideo(shown));
            SystemClock.sleep(1_000L);
            if (lab) {
                long[] waits = {1_000L, 3_000L, 6_000L};
                long end = SystemClock.elapsedRealtime() + 330_000L;
                for (int turn = 0; SystemClock.elapsedRealtime() < end; turn++) {
                    int opened = opened();
                    long wait = waits[turn % 3];
                    SystemClock.sleep(wait);
                    android.util.Log.i("PipLab", "HOME turn " + turn + " wait " + wait);
                    getUiAutomation().performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME);
                    long limit = SystemClock.elapsedRealtime() + 8_000L, at = SystemClock.elapsedRealtime();
                    while (opened() == opened && SystemClock.elapsedRealtime() < limit) SystemClock.sleep(50L);
                    long took = SystemClock.elapsedRealtime() - at;
                    SystemClock.sleep(1_500L);
                    android.util.Log.i("PipLab", "RESULT wait " + wait + (opened() == opened ? " MISS" : " ok") + " took " + took + " flag " + activity.isInPictureInPictureMode() +
                        " playing " + app.playing + " focus " + activity.hasWindowFocus() + " page " + pageTitle);
                    getTargetContext().startActivity(new Intent(getTargetContext(), MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP));
                    limit = SystemClock.elapsedRealtime() + 10_000L;
                    while ((activity.isInPictureInPictureMode() || !activity.hasWindowFocus()) && SystemClock.elapsedRealtime() < limit) SystemClock.sleep(50L);
                    android.util.Log.i("PipLab", "BACK flag " + activity.isInPictureInPictureMode() + " focus " + activity.hasWindowFocus());
                }
                result.putString("stream", "PASS: lab\n");
                finish(Activity.RESULT_OK, result);
                return;
            }
            check(getUiAutomation().performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME), "Home did not work");
            await(activity::isInPictureInPictureMode, "Leaving the app did not open picture-in-picture");
            SystemClock.sleep(3_000L);
            await(() -> app.playing && activity.isInPictureInPictureMode(), "The video did not play on in picture-in-picture");
            // Playing is not enough: the page has to be drawn, and the picture has to move.
            await(() -> noticed().length == 5, "The test page said nothing: " + pageTitle);
            for (int round = 0; round < 2; round++) {
                String[] before = noticed();
                // A slow device tells it late; a picture that stands still never gets further.
                long late = SystemClock.elapsedRealtime() + 20_000L;
                while (!movedOn(before, noticed()) && SystemClock.elapsedRealtime() < late) SystemClock.sleep(250L);
                String[] after = noticed();
                String both = String.join(" ", before) + " / " + String.join(" ", after);
                android.util.Log.i("OnlyTubeTest", "In picture-in-picture: " + both);
                check(movedOn(before, after), "The page or its picture stands still in picture-in-picture: " + both);
                check("visible".equals(after[0]) && "true".equals(after[1]), "The page noticed that the app is in the background: " + both);
                check("false".equals(after[4]), "The video is paused in picture-in-picture: " + both);
                check(activity.isInPictureInPictureMode(), "The small window closed by itself");
            }
            picture(activity, "picture-in-picture");
            openAgain(activity);
            await(() -> app.playing && !activity.isInPictureInPictureMode(), "The video did not play on after picture-in-picture");
            // Closing the small window.
            check(getUiAutomation().performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME), "Home did not work again");
            await(activity::isInPictureInPictureMode, "Picture-in-picture did not open again");
            SystemClock.sleep(2_000L);
            runOnMainSync(() -> activity.moveTaskToBack(true));
            await(() -> !activity.isInPictureInPictureMode() && !app.playing, "Closing picture-in-picture did not pause the video");
            openAgain(activity);
            controller.getTransportControls().play();
            await(() -> app.playing, "The video did not play again after picture-in-picture");
            runOnMainSync(() -> activity.pictureInPicture.showsVideo(null));
            SystemClock.sleep(1_000L);
            AtomicBoolean movedBack = new AtomicBoolean();
            runOnMainSync(() -> movedBack.set(activity.moveTaskToBack(true)));
            check(movedBack.get(), "The activity could not move to the background");
            await(() -> activity.getWindow().getDecorView().getWindowVisibility() != android.view.View.VISIBLE,
                "The activity must be hidden before testing background audio");
            SystemClock.sleep(3_000L);
            AtomicBoolean stillPlaying = new AtomicBoolean();
            runOnMainSync(() -> stillPlaying.set(app.playing && !activity.isInPictureInPictureMode()));
            check(stillPlaying.get(), "Audio must continue in the background without PiP");
            controller.getTransportControls().pause();
            await(() -> !app.playing, "Lock-screen pause did not pause the browser video");
            await(() -> controller.getPlaybackState().getState() == android.media.session.PlaybackState.STATE_PAUSED,
                "Android player did not report paused");
            controller.getTransportControls().play();
            await(() -> app.playing, "Lock-screen play did not resume the browser video in the background");
            await(() -> controller.getPlaybackState().getState() == android.media.session.PlaybackState.STATE_PLAYING,
                "Android player did not report resumed playback");
            runOnMainSync(() -> activity.startActivity(intent));
            await(() -> app.playing, "Returning interrupted playback");
            // The sleep timer pauses the video, and the next one is as loud as before.
            runOnMainSync(() -> app.sleepTimer.start(3_000L));
            await(() -> app.sleepTimer.volume() < 1, "The sleep timer did not fade the sound");
            await(() -> !app.playing && !app.sleepTimer.active(), "The sleep timer did not pause the video");
            await(() -> app.sleepTimer.volume() == 1, "The sound stayed quiet after the sleep timer");
            controller.getTransportControls().play();
            await(() -> app.playing, "The video did not play again after the sleep timer");
            controller.getTransportControls().stop();
            await(() -> PlaybackService.sessionToken() == null, "Stopping playback did not release the Android media session");
            // Android posts and removes notifications a moment after it is asked to.
            await(() -> activity.getSystemService(android.app.NotificationManager.class).getActiveNotifications().length == 0,
                "Stopping playback must remove the media notification");
            result.putString("stream", "PASS: dark launch, extensions, silent media notification, video title, background playback, Android player pause/resume, picture-in-picture, sleep timer and notification cleanup.\n");
            activity.runOnUiThread(() -> new android.os.Handler(android.os.Looper.getMainLooper())
                .postDelayed(activity::finishAndRemoveTask, 2_000L));
            finish(Activity.RESULT_OK, result);
        } catch (Throwable error) {
            result.putString("stream", "FAIL: " + android.util.Log.getStackTraceString(error));
            finish(Activity.RESULT_CANCELED, result);
        }
    }
}
