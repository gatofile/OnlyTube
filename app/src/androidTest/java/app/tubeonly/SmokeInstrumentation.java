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
    private boolean menus, reply;
    private volatile String pageTitle = "";

    /** With "-e menus true" it goes through the menus instead of playing a video, with "-e reply true" it writes a reply. */
    @Override public void onCreate(Bundle arguments) {
        super.onCreate(arguments);
        menus = arguments != null && "true".equals(arguments.getString("menus"));
        reply = arguments != null && "true".equals(arguments.getString("reply"));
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

    /** A page that is replaced while it loads is not what happens to anyone who uses the app. */
    private static void awaitYouTube() {
        long settled = SystemClock.elapsedRealtime() + 40_000L;
        while (!youTubeLoaded() && SystemClock.elapsedRealtime() < settled) SystemClock.sleep(250L);
        SystemClock.sleep(1_000L);
    }

    /** Visible, focused, times drawn, frames of the video, paused, AV1 offered. */
    private String[] noticed() { return pageTitle.split(" "); }

    private static boolean movedOn(String[] before, String[] after) {
        return before.length == 6 && after.length == 6 && Integer.parseInt(after[2]) > Integer.parseInt(before[2]) + 10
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

    private static boolean keptByAndroid(MainActivity activity) {
        for (android.service.notification.StatusBarNotification shown : activity.getSystemService(android.app.NotificationManager.class).getActiveNotifications())
            if ((shown.getNotification().flags & android.app.Notification.FLAG_FOREGROUND_SERVICE) != 0) return true;
        return false;
    }

    /** As with a call behind a locked screen: the video waits and plays on. Android refuses a player that left the foreground meanwhile. */
    private void soundOfAnotherApp(MainActivity activity, TubeApp app) {
        await(() -> keptByAndroid(activity), "Playing in the background needs a foreground service");
        android.media.AudioManager audio = activity.getSystemService(android.media.AudioManager.class);
        android.media.AudioFocusRequest call = new android.media.AudioFocusRequest.Builder(android.media.AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
            .setOnAudioFocusChangeListener(change -> {}, new android.os.Handler(android.os.Looper.getMainLooper())).build();
        check(audio.requestAudioFocus(call) == android.media.AudioManager.AUDIOFOCUS_REQUEST_GRANTED, "The test did not get the sound");
        await(() -> !app.playing, "The video did not stop for another sound");
        SystemClock.sleep(3_000L);
        check(keptByAndroid(activity), "The player left the foreground while it waits to play on");
        audio.abandonAudioFocusRequest(call);
        await(() -> app.playing, "The video did not play on after another sound");
        await(() -> keptByAndroid(activity), "The player is not in the foreground after another sound");
    }

    /** With a real keyboard. The page is YouTube's, and tests/reply-box.js puts the box on it. */
    private void writeReply(MainActivity activity, TubeApp app) throws java.io.IOException {
        await(() -> app.ready && app.navigationStarted && app.pagePainted, "YouTube did not open before the reply");
        awaitYouTube();
        runOnMainSync(() -> {
            readTitles(app.session);
            app.session.loadUri("https://m.youtube.com/?onlytube-reply=1");
        });
        await(() -> pageTitle.startsWith("REPLY ") && youTubeLoaded(), "The box for a reply is not there");
        SystemClock.sleep(5_000L);
        picture(activity, "reply-before");
        String[] before = noticed();
        android.util.Log.i("OnlyTubeTest", "Before the keyboard: " + pageTitle);
        int[] corner = new int[2];
        runOnMainSync(() -> activity.root.getLocationOnScreen(corner));
        float size = (float)(activity.root.getWidth() - activity.root.getPaddingLeft() - activity.root.getPaddingRight()) / Integer.parseInt(before[5]);
        float x = corner[0] + activity.root.getWidth() / 2f, y = corner[1] + activity.root.getPaddingTop() + (Integer.parseInt(before[1]) + 25) * size;
        long down = SystemClock.uptimeMillis();
        for (int action : new int[]{android.view.MotionEvent.ACTION_DOWN, android.view.MotionEvent.ACTION_UP}) {
            android.view.MotionEvent touch = android.view.MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, x, y, 0);
            touch.setSource(android.view.InputDevice.SOURCE_TOUCHSCREEN);
            getUiAutomation().injectInputEvent(touch, true);
            touch.recycle();
            SystemClock.sleep(60L);
        }
        await(() -> activity.getWindow().getDecorView().getRootWindowInsets().isVisible(android.view.WindowInsets.Type.ime()), "The keyboard did not open");
        SystemClock.sleep(4_000L);
        picture(activity, "reply-keyboard");
        String[] after = noticed();
        android.util.Log.i("OnlyTubeTest", "With the keyboard: " + pageTitle);
        check(Integer.parseInt(after[3]) < Integer.parseInt(before[3]) - 100, "The page does not know of the keyboard: " + pageTitle);
        check(Integer.parseInt(after[1]) >= 0 && Integer.parseInt(after[2]) <= Integer.parseInt(after[3]), "The keyboard covers the box for a reply: " + pageTitle);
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
            if (reply) {
                writeReply(activity, app);
                result.putString("stream", "PASS: the box for a reply is above the keyboard.\n");
                finish(Activity.RESULT_OK, result);
                return;
            }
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
            awaitYouTube();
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
                "[document.visibilityState,document.hasFocus(),drawn,frames,v.paused,MediaSource.isTypeSupported('video/mp4; codecs=\"av01.0.08M.08\"')].join(' ')},500);" +
                "document.querySelector('video').play();</script></body></html>";
            String uri = "data:text/html;base64," + Base64.encodeToString(html.getBytes(java.nio.charset.StandardCharsets.UTF_8), Base64.NO_WRAP);
            runOnMainSync(() -> {
                app.session.setNavigationDelegate(null);
                // A video starts without waiting for the app's permission, which a slow device gives too late.
                app.session.setPermissionDelegate(new org.mozilla.geckoview.GeckoSession.PermissionDelegate() {
                    @Override public org.mozilla.geckoview.GeckoResult<Integer> onContentPermissionRequest(
                            org.mozilla.geckoview.GeckoSession session, ContentPermission permission) {
                        android.util.Log.i("OnlyTubeTest", "Asked for permission " + permission.permission);
                        return new org.mozilla.geckoview.GeckoResult<>();
                    }
                });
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
            org.json.JSONObject tall = new org.json.JSONObject().put("width", 180).put("height", 320)
                .put("left", 0).put("top", 0).put("right", 1080).put("bottom", 608);
            runOnMainSync(() -> {
                activity.pictureInPicture.showsVideo(tall);
                check(activity.pictureInPicture.upright(), "A tall video must be upright in fullscreen");
            });
            // The page of the test is not YouTube's, so say what that would say.
            org.json.JSONObject shown = new org.json.JSONObject().put("width", 320).put("height", 180)
                .put("left", 0).put("top", 0).put("right", 1080).put("bottom", 608);
            runOnMainSync(() -> {
                activity.pictureInPicture.showsVideo(shown);
                check(!activity.pictureInPicture.upright(), "A wide video must be wide in fullscreen");
            });
            SystemClock.sleep(1_000L);
            check(getUiAutomation().performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME), "Home did not work");
            await(activity::isInPictureInPictureMode, "Leaving the app did not open picture-in-picture");
            SystemClock.sleep(3_000L);
            await(() -> app.playing && activity.isInPictureInPictureMode(), "The video did not play on in picture-in-picture");
            // Playing is not enough: the page has to be drawn, and the picture has to move.
            await(() -> noticed().length == 6, "The test page said nothing: " + pageTitle);
            // A phone that decodes AV1 with its processor must not be sent any.
            await(() -> app.decoding != null, "The app does not know what the phone decodes");
            android.util.Log.i("OnlyTubeTest", "Video decoding: " + app.decoding + ", the page is offered AV1: " + noticed()[5]);
            check(noticed()[5].equals(String.valueOf(app.decoding.offersAv1())), "The page is offered the wrong videos: " + pageTitle + ", " + app.decoding);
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
            // Android's home screen may start anew after the way back. Leaving in that moment can show no small window.
            SystemClock.sleep(5_000L);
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
            await(() -> app.phoneUi.away(), "The page was not told that nobody looks");
            check(app.playing, "The sound stopped when the picture got smaller");
            controller.getTransportControls().pause();
            await(() -> !app.playing, "Lock-screen pause did not pause the browser video");
            await(() -> controller.getPlaybackState().getState() == android.media.session.PlaybackState.STATE_PAUSED,
                "Android player did not report paused");
            controller.getTransportControls().play();
            await(() -> app.playing, "Lock-screen play did not resume the browser video in the background");
            await(() -> controller.getPlaybackState().getState() == android.media.session.PlaybackState.STATE_PLAYING,
                "Android player did not report resumed playback");
            soundOfAnotherApp(activity, app);
            runOnMainSync(() -> activity.startActivity(intent));
            await(() -> app.playing, "Returning interrupted playback");
            await(() -> !app.phoneUi.away(), "The page was not told that someone looks again");
            // The page tells its position just when the time is up.
            runOnMainSync(() -> {
                app.sleepTimer.start(1L);
                SystemClock.sleep(30L);
                app.sleepTimer.playbackChanged();
            });
            await(() -> !app.playing && !app.sleepTimer.active(), "The sleep timer was forgotten when its time was up");
            controller.getTransportControls().play();
            await(() -> app.playing, "The video did not play again after the short sleep timer");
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
