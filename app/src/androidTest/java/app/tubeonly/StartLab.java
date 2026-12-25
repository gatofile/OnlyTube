package app.tubeonly;

import android.app.Instrumentation;
import android.os.SystemClock;
import android.util.Base64;
import android.util.Log;
import java.io.InputStream;
import org.mozilla.geckoview.GeckoPreferenceController;
import org.mozilla.geckoview.GeckoSession;

/** Temporary: how often the app hears of a video that plays, and what helps when it does not. */
final class StartLab {
    private static volatile String title = "";

    static void run(Instrumentation test, TubeApp app, String kind) throws Exception {
        boolean youtube = kind.startsWith("youtube");
        String clip;
        try (InputStream in = test.getContext().getAssets().open("pip-test.webm")) { clip = Base64.encodeToString(in.readAllBytes(), Base64.NO_WRAP); }
        String page = "data:text/html;base64," + Base64.encodeToString(("<body><video autoplay loop playsinline controls src='data:video/webm;base64," + clip +
            "'></video><script>const v=document.querySelector('video');let said='waiting';" +
            "setInterval(()=>{document.title='LAB play() '+said+' paused '+v.paused+' time '+v.currentTime.toFixed(1)},500);" +
            "v.play().then(()=>said='ok',e=>said=e.name);setTimeout(()=>v.pause(),18500);setTimeout(()=>v.play(),19500)</script>").getBytes(), Base64.NO_WRAP);
        long end = SystemClock.elapsedRealtime() + 60_000L;
        test.runOnMainSync(() -> {
            GeckoPreferenceController.setGeckoPref("geckoview.logging", "Debug", GeckoPreferenceController.PREF_BRANCH_USER);
            GeckoSession.ContentDelegate none = new GeckoSession.ContentDelegate() {
                @Override public void onTitleChange(GeckoSession session, String now) { title = now == null ? "" : now; }
            };
            app.session.setContentDelegate(none);
        });
        while (!app.navigationStarted && SystemClock.elapsedRealtime() < end) SystemClock.sleep(100L);
        int heardOf = 0, trials = 0;
        for (int trial = 0; trial < 14; trial++) {
            String how = "first page";
            if (!youtube) {
                how = "youtube to data";
                if (trial > 0) { test.runOnMainSync(() -> app.session.loadUri("https://m.youtube.com/")); SystemClock.sleep(6_000L); }
                else SystemClock.sleep(8_000L);
                title = "";
                test.runOnMainSync(() -> { app.session.setNavigationDelegate(null); app.session.loadUri(page); });
            } else if (trial > 0) {
                if (trial % 3 == 1) { how = "reload"; title = ""; test.runOnMainSync(() -> app.session.reload()); }
                else if (trial % 3 == 2) {
                    how = "blank to youtube";
                    test.runOnMainSync(() -> { app.session.setNavigationDelegate(null); app.session.loadUri("data:text/html,blank"); });
                    SystemClock.sleep(2_000L); title = "";
                    test.runOnMainSync(() -> app.session.loadUri("https://m.youtube.com/"));
                } else { how = "youtube to youtube"; title = ""; test.runOnMainSync(() -> app.session.loadUri("https://m.youtube.com/?persist_app=1&trial=" + SystemClock.elapsedRealtime())); }
            }
            Log.i("StartLab", "--- " + trial + " " + how);
            long limit = SystemClock.elapsedRealtime() + 45_000L;
            while (!title.startsWith("LAB play() ok") && SystemClock.elapsedRealtime() < limit) SystemClock.sleep(100L);
            boolean ran = title.startsWith("LAB play() ok");
            SystemClock.sleep(8_000L);
            boolean heard = app.playing;
            String now = title, after = "";
            if (ran) { trials++; if (heard) heardOf++; }
            if (ran && !heard) {
                org.mozilla.geckoview.MediaSession.Delegate delegate = app.session.getMediaSessionDelegate();
                test.runOnMainSync(() -> app.session.setMediaSessionDelegate(null));
                SystemClock.sleep(500L);
                test.runOnMainSync(() -> app.session.setMediaSessionDelegate(delegate));
                SystemClock.sleep(2_000L);
                after = " | delegate again: media " + (app.media != null) + " playing " + app.playing;
                SystemClock.sleep(11_000L);
                after += " | paused and played: media " + (app.media != null) + " playing " + app.playing + " " + title;
            }
            Log.i("StartLab", "RESULT " + trial + " " + how + " | page ran " + ran + " | heard " + heard + " | " + now + after);
        }
        Log.i("StartLab", "SUM " + kind + " heard " + heardOf + " of " + trials);
    }
}
