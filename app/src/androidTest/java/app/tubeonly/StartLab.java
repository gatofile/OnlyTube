package app.tubeonly;

import android.app.Instrumentation;
import android.os.SystemClock;
import android.util.Base64;
import android.util.Log;
import java.io.InputStream;
import org.mozilla.geckoview.GeckoResult;
import org.mozilla.geckoview.GeckoSession;

/** Opens the video of the test again and again, and lets the page say why it does not start. */
final class StartLab {
    private static volatile String title = "";

    static void run(Instrumentation test, TubeApp app) throws Exception {
        String clip;
        try (InputStream in = test.getContext().getAssets().open("pip-test.webm")) { clip = Base64.encodeToString(in.readAllBytes(), Base64.NO_WRAP); }
        long end = SystemClock.elapsedRealtime() + 60_000L;
        while (!(app.navigationStarted && app.pagePainted) && SystemClock.elapsedRealtime() < end) SystemClock.sleep(100L);
        for (int trial = 0; trial < 12; trial++) {
            boolean early = trial % 2 == 0;
            if (trial > 0) {
                test.runOnMainSync(() -> app.session.loadUri("https://m.youtube.com/"));
                SystemClock.sleep(early ? 2_000L : 12_000L);
            } else SystemClock.sleep(1_000L);
            String name = "trial " + trial + (early ? " early" : " settled");
            String html = "<html style='background:#0f0f0f'><body style='margin:0'><video style='width:100%' autoplay loop playsinline controls src='data:video/webm;base64," + clip +
                "'></video><script>const v=document.querySelector('video');let said='waiting',events='';navigator.mediaSession.metadata=new MediaMetadata({title:'OnlyTube Test'});" +
                "for(const e of ['loadeddata','canplay','play','playing','pause','stalled','suspend','waiting','error'])v.addEventListener(e,()=>events+=e+Math.round(performance.now())+',');" +
                "setInterval(()=>{document.title='T" + trial + " play() '+said+' | paused '+v.paused+' ready '+v.readyState+' network '+v.networkState+' time '+v.currentTime.toFixed(1)+' frames '+v.getVideoPlaybackQuality().totalVideoFrames+' policy '+(navigator.getAutoplayPolicy?navigator.getAutoplayPolicy(v):'?')+' muted '+v.muted+' '+document.visibilityState+' '+events},500);" +
                "v.play().then(()=>said='ok'+Math.round(performance.now()),e=>said=e.name+':'+e.message)</script></body></html>";
            long began = SystemClock.elapsedRealtime();
            test.runOnMainSync(() -> {
                app.session.setNavigationDelegate(null);
                app.session.setContentDelegate(new GeckoSession.ContentDelegate() {
                    @Override public void onTitleChange(GeckoSession session, String now) { title = now; }
                });
                app.session.setPermissionDelegate(new GeckoSession.PermissionDelegate() {
                    @Override public GeckoResult<Integer> onContentPermissionRequest(GeckoSession s, ContentPermission p) {
                        Log.i("StartLab", name + " | permission " + p.permission + " asked at " + (SystemClock.elapsedRealtime() - began) + " by " + p.uri.substring(0, Math.min(30, p.uri.length())));
                        boolean autoplay = p.permission == PERMISSION_AUTOPLAY_AUDIBLE || p.permission == PERMISSION_AUTOPLAY_INAUDIBLE;
                        return GeckoResult.fromValue(autoplay ? ContentPermission.VALUE_ALLOW : ContentPermission.VALUE_DENY);
                    }
                });
                app.session.loadUri("data:text/html;base64," + Base64.encodeToString(html.getBytes(), Base64.NO_WRAP));
            });
            long heard = -1;
            while (SystemClock.elapsedRealtime() - began < 14_000L) {
                if (heard < 0 && app.playing && title.startsWith("T" + trial + " ")) heard = SystemClock.elapsedRealtime() - began;
                SystemClock.sleep(100L);
            }
            Log.i("StartLab", name + " | app heard it at " + heard + " playing " + app.playing + " media " + (app.media != null) + " | " + title);
        }
        Log.i("StartLab", EventLog.recent(40));
    }
}
