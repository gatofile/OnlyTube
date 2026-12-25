package app.tubeonly;

import android.accessibilityservice.AccessibilityService;
import android.app.Instrumentation;
import android.content.Intent;
import android.graphics.Bitmap;
import android.os.SystemClock;
import android.util.Base64;
import android.util.Log;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import org.json.JSONObject;
import org.mozilla.geckoview.GeckoSession;
import org.mozilla.geckoview.GeckoView;

/** Finds out what stands still in picture-in-picture, and what gets it going. */
final class PipLab {
    private static volatile String title = "";
    private static Instrumentation test;
    private static MainActivity activity;
    private static TubeApp app;

    static void run(Instrumentation by, MainActivity on, boolean texture) throws Exception {
        test = by; activity = on; app = (TubeApp)on.getApplication();
        long end = SystemClock.elapsedRealtime() + 60_000L;
        while (!(app.navigationStarted && app.pagePainted) && SystemClock.elapsedRealtime() < end) SystemClock.sleep(250L);
        SystemClock.sleep(8_000L);
        java.lang.reflect.Field field = MainActivity.class.getDeclaredField("view");
        field.setAccessible(true);
        GeckoView view = (GeckoView)field.get(on);
        String clip;
        try (InputStream in = by.getContext().getAssets().open("pip-test.webm")) { clip = Base64.encodeToString(in.readAllBytes(), Base64.NO_WRAP); }
        String html = "<html style='background:#0f0f0f;color:#fff'><body style='margin:0'><video style='width:100%' autoplay loop playsinline src='data:video/webm;base64," + clip +
            "'></video><h1 id=a style='font-size:90px;margin:0'></h1><h1 id=b style='font-size:90px;margin:0'></h1><script>let ticks=0,drawn=0;const v=document.querySelector('video');" +
            "(function draw(){drawn++;a.textContent='drawn '+drawn;requestAnimationFrame(draw)})();" +
            "setInterval(()=>{ticks++;const q=v.getVideoPlaybackQuality();b.textContent='tick '+ticks;document.title='tick '+ticks+' drawn '+drawn+' frames '+q.totalVideoFrames+' dropped '+q.droppedVideoFrames+' time '+v.currentTime.toFixed(1)+(v.paused?' PAUSED ':' ')+document.visibilityState+' focus '+document.hasFocus()+' '+innerWidth+'x'+innerHeight},500);v.play();</script></body></html>";
        test.runOnMainSync(() -> {
            if (texture) { view.releaseSession(); view.setViewBackend(GeckoView.BACKEND_TEXTURE_VIEW); view.setSession(app.session); }
            app.session.setNavigationDelegate(null);
            app.session.setContentDelegate(new GeckoSession.ContentDelegate() {
                @Override public void onTitleChange(GeckoSession session, String now) { title = now; }
            });
            app.session.loadUri("data:text/html;base64," + Base64.encodeToString(html.getBytes(), Base64.NO_WRAP));
        });
        watch("1 in the app", 8);
        JSONObject shown = new JSONObject().put("width", 320).put("height", 180).put("left", 0).put("top", 0).put("right", 1080).put("bottom", 608);
        test.runOnMainSync(() -> activity.pictureInPicture.showsVideo(shown));
        SystemClock.sleep(1_000L);
        test.getUiAutomation().performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME);
        watch("2 small window", 9);
        test.runOnMainSync(() -> activity.wakePicture());
        watch("3 after wakePicture", 5);
        test.runOnMainSync(() -> { view.releaseSession(); view.setSession(app.session); app.session.setActive(true); });
        watch("4 after attaching the view again", 5);
        test.runOnMainSync(() -> { app.session.getSessionPictureInPicture().setKeepActive(false); app.session.setActive(false); app.session.setActive(true); app.session.setFocused(true); });
        watch("5 without keepActive", 5);
        test.getTargetContext().startActivity(new Intent(test.getTargetContext(), MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP));
        watch("6 back in the app", 5);
        // Again, to see whether the second time differs.
        test.getUiAutomation().performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME);
        watch("7 small window again", 6);
    }

    private static void watch(String name, int seconds) throws Exception {
        for (int i = 0; i < seconds; i++) {
            SystemClock.sleep(1_000L);
            Log.i("PipLab", name + " | " + title + " | playing " + app.playing + " pip " + activity.isInPictureInPictureMode());
            if (i == seconds - 3) shot(name + " a");
        }
        shot(name + " b");
    }

    private static void shot(String name) throws Exception {
        Bitmap screen = test.getUiAutomation().takeScreenshot();
        if (screen == null) return;
        File folder = new File(test.getTargetContext().getExternalFilesDir(null), "menus");
        folder.mkdirs();
        try (FileOutputStream out = new FileOutputStream(new File(folder, "lab " + name + ".png"))) { screen.compress(Bitmap.CompressFormat.PNG, 100, out); }
        screen.recycle();
    }
}
