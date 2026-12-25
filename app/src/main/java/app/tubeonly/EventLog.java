package app.tubeonly;

import android.app.ActivityManager;
import android.app.ApplicationExitInfo;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.os.Build;
import android.util.Log;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * What OnlyTube did, in order, for a problem report. It stays on the phone, survives a crash and an update,
 * and never holds the names of videos or lists, searches, links or accounts.
 */
final class EventLog {
    /** Two files of this size at most: the older one goes when the newer one is full. */
    private static final int MAX_FILE = 96 * 1024;
    private static final int FRAMES = 14;
    private static final ExecutorService WRITER = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "onlytube-log");
        thread.setDaemon(true);
        return thread;
    });
    // Only GeckoView's own processes never set this; they must not write into the same file.
    private static volatile File folder;
    // Used by the writer alone.
    private static String last;
    private static int repeats;

    static void start(Context context) {
        folder = new File(context.getFilesDir(), "log");
        Thread.UncaughtExceptionHandler before = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread, error) -> {
            try { crash(thread, error); } catch (Throwable ignored) { /* The crash itself matters more. */ }
            if (before != null) before.uncaughtException(thread, error);
        });
        SharedPreferences saved = context.getSharedPreferences("event-log", Context.MODE_PRIVATE);
        String version = "?";
        try {
            PackageInfo installed = context.getPackageManager().getPackageInfo(context.getPackageName(), 0);
            version = installed.versionName;
        } catch (android.content.pm.PackageManager.NameNotFoundException ignored) {}
        String previous = saved.getString("version", null);
        String started = version;
        WRITER.execute(() -> {
            try { exits(context, saved); } catch (RuntimeException unavailable) { Log.w("OnlyTube", "No exit reasons", unavailable); }
        });
        add("App", previous == null || previous.equals(started) ? "started, version " + started
            : "started, updated from " + previous + " to " + started);
        saved.edit().putString("version", started).apply();
    }

    static void i(String tag, String message) { Log.i(tag, message); add(area(tag), message); }
    static void w(String tag, String message) { Log.w(tag, message); add(area(tag), "WARNING " + message); }
    static void w(String tag, String message, Throwable error) { Log.w(tag, message, error); add(area(tag), "WARNING " + message + ": " + shortly(error)); }
    static void e(String tag, String message) { Log.e(tag, message); add(area(tag), "ERROR " + message); }
    static void e(String tag, String message, Throwable error) { Log.e(tag, message, error); add(area(tag), "ERROR " + message + ": " + shortly(error)); }
    private static String area(String tag) { return "App"; }

    /** One thing that happened. Nothing personal: no titles, names, searches or addresses. */
    static void add(String area, String what) {
        if (folder == null) return;
        long now = System.currentTimeMillis();
        String text = area + ": " + ProblemReport.clean(what.replace('\n', ' '));
        WRITER.execute(() -> {
            if (text.equals(last)) { repeats++; return; }
            countRepeats();
            last = text;
            write(time(now) + " " + text + "\n");
        });
    }

    private static void countRepeats() {
        if (repeats > 0) write("    (the same " + repeats + " more times)\n");
        repeats = 0;
    }

    /** The process ends right after this, so it waits until the crash is saved. */
    static void crash(Thread thread, Throwable error) throws Exception {
        if (folder == null) return;
        StringBuilder text = new StringBuilder(time(System.currentTimeMillis())).append(" CRASH in ").append(thread.getName()).append(": ");
        int causes = 0;
        for (Throwable cause = error; cause != null && causes < 4; cause = cause.getCause(), causes++) {
            text.append(causes == 0 ? "" : "    caused by ").append(ProblemReport.clean(cause.toString().replace('\n', ' '))).append('\n');
            StackTraceElement[] frames = cause.getStackTrace();
            for (int i = 0, shown = 0; i < frames.length && shown < FRAMES; i++) {
                // The top says what failed, and OnlyTube's own lines say where it came from.
                if (i >= 6 && !frames[i].getClassName().startsWith("app.tubeonly")) continue;
                text.append("    at ").append(frames[i]).append('\n');
                shown++;
            }
        }
        Runnable save = () -> { countRepeats(); last = null; write(text.toString()); };
        if ("onlytube-log".equals(thread.getName())) save.run();
        else WRITER.submit(save).get(2, TimeUnit.SECONDS);
    }

    private static String shortly(Throwable error) {
        if (error == null) return "no details";
        String text = error.toString();
        for (StackTraceElement frame : error.getStackTrace())
            if (frame.getClassName().startsWith("app.tubeonly")) return text + " at " + frame.getFileName() + ":" + frame.getLineNumber();
        return text;
    }

    /** Android remembers why OnlyTube or its web page ended, also when OnlyTube itself could not say anything any more. */
    private static void exits(Context context, SharedPreferences saved) {
        if (Build.VERSION.SDK_INT < 30) return;
        long seen = saved.getLong("exits", 0), newest = seen;
        List<ApplicationExitInfo> exits = new ArrayList<>(
            context.getSystemService(ActivityManager.class).getHistoricalProcessExitReasons(null, 0, 12));
        java.util.Collections.reverse(exits);
        for (ApplicationExitInfo exit : exits) {
            if (exit.getTimestamp() <= seen) continue;
            newest = Math.max(newest, exit.getTimestamp());
            boolean app = context.getPackageName().equals(exit.getProcessName());
            // A page's process ends whenever it is not needed any more.
            if (!app && !unexpected(exit.getReason())) continue;
            String why = exit.getDescription() == null || exit.getDescription().isEmpty() ? "" : " (" + ProblemReport.clean(exit.getDescription().replace('\n', ' ')) + ")";
            write(time(exit.getTimestamp()) + " " + (app ? "App" : "Web page process") + " ended: " + reason(exit.getReason()) + why + "\n");
        }
        if (newest != seen) saved.edit().putLong("exits", newest).apply();
    }
    private static boolean unexpected(int reason) {
        return reason == ApplicationExitInfo.REASON_CRASH || reason == ApplicationExitInfo.REASON_CRASH_NATIVE ||
            reason == ApplicationExitInfo.REASON_ANR || reason == ApplicationExitInfo.REASON_LOW_MEMORY ||
            reason == ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE || reason == ApplicationExitInfo.REASON_INITIALIZATION_FAILURE;
    }
    private static String reason(int reason) {
        return switch (reason) {
            case ApplicationExitInfo.REASON_EXIT_SELF -> "closed itself";
            case ApplicationExitInfo.REASON_SIGNALED -> "stopped by the system";
            case ApplicationExitInfo.REASON_LOW_MEMORY -> "the phone was low on memory";
            case ApplicationExitInfo.REASON_CRASH -> "crash";
            case ApplicationExitInfo.REASON_CRASH_NATIVE -> "crash in the browser engine";
            case ApplicationExitInfo.REASON_ANR -> "did not respond";
            case ApplicationExitInfo.REASON_INITIALIZATION_FAILURE -> "could not start";
            case ApplicationExitInfo.REASON_PERMISSION_CHANGE -> "a permission changed";
            case ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "used too much battery or memory";
            case ApplicationExitInfo.REASON_USER_REQUESTED -> "closed by the user or an update";
            case ApplicationExitInfo.REASON_USER_STOPPED -> "the phone's user was stopped";
            case ApplicationExitInfo.REASON_DEPENDENCY_DIED -> "something it needs ended";
            // Names newer than the oldest Android with this list.
            case 14 -> "the phone put it to sleep and it did not wake up in time";
            case 15 -> "the app was turned off or changed";
            case 16 -> "an update was installed";
            default -> "reason " + reason;
        };
    }

    private static String time(long when) { return new SimpleDateFormat("MM-dd HH:mm:ss", Locale.ROOT).format(new Date(when)); }

    private static void write(String text) {
        try {
            if (!folder.isDirectory() && !folder.mkdirs()) return;
            File file = new File(folder, "log.txt");
            if (file.length() > MAX_FILE)
                Files.move(file.toPath(), new File(folder, "log-old.txt").toPath(), StandardCopyOption.REPLACE_EXISTING);
            try (FileOutputStream out = new FileOutputStream(file, true)) { out.write(text.getBytes(StandardCharsets.UTF_8)); }
        } catch (IOException | RuntimeException full) { Log.w("OnlyTube", "Cannot write the log", full); }
    }

    /** The newest lines, oldest first. Waits for what is still being written. */
    static String recent(int lines) {
        if (folder == null) return "";
        try {
            return WRITER.submit(() -> {
                countRepeats();
                java.util.ArrayDeque<String> found = new java.util.ArrayDeque<>();
                for (String name : new String[]{"log-old.txt", "log.txt"}) {
                    File file = new File(folder, name);
                    if (!file.isFile()) continue;
                    try (BufferedReader reader = new BufferedReader(new InputStreamReader(new java.io.FileInputStream(file), StandardCharsets.UTF_8))) {
                        for (String line; (line = reader.readLine()) != null;) {
                            found.add(line);
                            if (found.size() > lines) found.remove();
                        }
                    }
                }
                return String.join("\n", found);
            }).get(3, TimeUnit.SECONDS);
        } catch (Exception unavailable) { return ""; }
    }

    private EventLog() {}
}
