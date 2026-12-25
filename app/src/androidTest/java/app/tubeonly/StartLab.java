package app.tubeonly;

import android.app.Instrumentation;
import android.os.SystemClock;
import android.util.Log;
import org.mozilla.geckoview.GeckoSession;

/** Temporary: whether the app hears of the first video after every start, and gets it right when it does not. */
final class StartLab {
    private static volatile String title = "";

    static void run(Instrumentation test, TubeApp app, String kind) throws Exception {
        test.runOnMainSync(() -> {
            for (String log : new String[] {"MediaControl", "AudioChannel"}) org.mozilla.geckoview.GeckoPreferenceController.setGeckoPref("logging." + log, 5, org.mozilla.geckoview.GeckoPreferenceController.PREF_BRANCH_USER);
        });
        test.runOnMainSync(() -> app.session.setContentDelegate(new GeckoSession.ContentDelegate() {
            @Override public void onTitleChange(GeckoSession session, String now) { title = now == null ? "" : now; }
        }));
        long limit = SystemClock.elapsedRealtime() + 50_000L;
        while (!title.startsWith("LAB play() ok") && SystemClock.elapsedRealtime() < limit) SystemClock.sleep(50L);
        boolean ran = title.startsWith("LAB play() ok");
        String atHeard = "";
        long began = SystemClock.elapsedRealtime(), heard = -1;
        while (SystemClock.elapsedRealtime() - began < 14_000L) {
            if (heard < 0 && app.playing) { heard = SystemClock.elapsedRealtime() - began; SystemClock.sleep(700L); atHeard = title; }
            SystemClock.sleep(50L);
        }
        String log = EventLog.recent(40);
        log = log.substring(Math.max(0, log.lastIndexOf("App: started, version")));
        boolean missed = log.contains("did not say");
        Log.i("StartLab", "RESULT page ran " + ran + " | missed " + missed + " | heard at " + heard + " playing " + app.playing + " | when heard: " + atHeard + " | " + title);
        if (missed) for (String line : log.split("\n")) if (line.contains("Player")) Log.i("StartLab", "   " + line);
    }
}
