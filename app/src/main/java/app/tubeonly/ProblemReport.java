package app.tubeonly;

import android.net.Uri;
import android.os.Build;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.util.ArrayDeque;
import java.util.concurrent.TimeUnit;

/** The text of a problem report. The user sees all of it before it goes anywhere. */
final class ProblemReport {
    private static final int MAX_ERRORS = 25, MAX_LOG = 300, MAX_URL = 7000;
    private static final String LOG = "\n\nLog, newest last:\n";

    static String details(TubeApp app, String version, boolean betas, String errors) {
        return "OnlyTube " + version +
            "\nPhone: " + Build.MANUFACTURER + " " + Build.MODEL +
            "\nAndroid " + Build.VERSION.RELEASE + " (" + Build.SUPPORTED_ABIS[0] + ")" +
            "\nBrowser engine: " + org.mozilla.geckoview.BuildConfig.MOZ_APP_VERSION +
            "\nNetwork: " + app.network() +
            "\nMemory: " + memory(app) +
            "\nBattery: " + battery(app) +
            "\nVideo decoding: " + (app.decoding == null ? "unknown" : app.decoding) +
            "\nLanguage: " + Texts.code() +
            "\nBlack theme: " + onOff(Theme.black()) + ", accent: " + Theme.NAMES[Theme.choice()] + ", animations: " + onOff(app.animations()) +
            "\n" + app.video +
            "\nExtensions: " + app.extensionStates() +
            "\nBeta updates: " + onOff(betas) +
            "\nNow: " + (app.playing ? "video playing" : app.media != null ? "video paused" : "no video") +
                ", page " + (app.pagePainted ? "shown" : "not shown") + (app.sleepTimer.active() ? ", sleep timer on" : "") +
            (errors.isEmpty() ? "" : "\n\nCrashes Android still remembers, also old ones:\n" + errors) +
            LOG + EventLog.recent(MAX_LOG);
    }

    private static String memory(TubeApp app) {
        android.app.ActivityManager.MemoryInfo info = new android.app.ActivityManager.MemoryInfo();
        app.getSystemService(android.app.ActivityManager.class).getMemoryInfo(info);
        return (info.availMem >> 20) + " MB free of " + (info.totalMem >> 20) + " MB" + (info.lowMemory ? ", low" : "");
    }
    private static String battery(TubeApp app) {
        android.os.PowerManager power = app.getSystemService(android.os.PowerManager.class);
        return (power.isIgnoringBatteryOptimizations(app.getPackageName()) ? "no limits for OnlyTube" : "Android may limit OnlyTube") +
            (power.isPowerSaveMode() ? ", battery saver on" : "");
    }

    private static String onOff(boolean on) { return on ? "on" : "off"; }

    /** Crashes from before OnlyTube kept a log, and those of the browser engine. Android only lets an app read its own. Call away from the main thread. */
    static String recentErrors() {
        ArrayDeque<String> lines = new ArrayDeque<>();
        Process process = null;
        try {
            process = new ProcessBuilder("logcat", "-d", "-v", "time", "-b", "main,crash", "-t", "2000",
                "AndroidRuntime:E", "libc:F", "DEBUG:F", "*:S").redirectErrorStream(true).start();
            Process running = process;
            Thread guard = new Thread(() -> {
                try { if (!running.waitFor(3, TimeUnit.SECONDS)) running.destroy(); }
                catch (InterruptedException ignored) {}
            });
            guard.start();
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream()))) {
                for (String line; (line = reader.readLine()) != null;) {
                    if (line.startsWith("---------") || line.isBlank()) continue;
                    lines.add(clean(line));
                    if (lines.size() > MAX_ERRORS) lines.remove();
                }
            }
        } catch (java.io.IOException | RuntimeException unavailable) {
            // The rest of the report is still useful.
        } finally { if (process != null) process.destroy(); }
        return String.join("\n", lines);
    }

    /** No addresses, video links or e-mail addresses, and no endless lines. */
    static String clean(String line) {
        String text = line.replaceAll("(?i)\\b[a-z][a-z0-9+.-]*://\\S+", "[link]")
            .replaceAll("(?i)\\b(?:[\\w-]+\\.)*(?:youtube\\.com|youtu\\.be)/\\S*", "[link]")
            .replaceAll("[\\w.+-]+@[\\w-]+\\.[\\w.-]+", "[e-mail]");
        return text.length() > 220 ? text.substring(0, 220) + "…" : text;
    }

    static String text(String description, String details) {
        String problem = description.trim();
        return (problem.isEmpty() ? "" : problem + "\n\n") + details;
    }

    /** A new issue, already filled in. GitHub refuses very long addresses, so the oldest part of the log goes first. */
    static String issueUrl(String description, String version, String details) {
        String problem = description.trim();
        if (problem.length() > 1500) problem = problem.substring(0, 1500) + "…";
        String first = problem.split("\n", 2)[0];
        String title = first.isEmpty() ? "Problem in OnlyTube " + version : first.length() > 80 ? first.substring(0, 80) + "…" : first;
        int log = details.indexOf(LOG);
        String head = log < 0 ? details : details.substring(0, log), tail = log < 0 ? "" : details.substring(log + LOG.length());
        // Every letter takes at least one in the address.
        if (tail.length() > MAX_URL) tail = tail.substring(tail.length() - MAX_URL);
        if (head.length() > MAX_URL / 3) head = head.substring(0, MAX_URL / 3) + "…";
        while (true) {
            String url = "https://github.com/gatofile/OnlyTube/issues/new?title=" + Uri.encode(title) +
                "&body=" + Uri.encode(problem + "\n\n```\n" + head + (tail.isEmpty() ? "" : LOG + tail) + "\n```");
            if (url.length() <= MAX_URL || tail.isEmpty()) return url;
            int next = tail.indexOf('\n');
            tail = next < 0 ? "" : tail.substring(next + 1);
        }
    }

    private ProblemReport() {}
}
