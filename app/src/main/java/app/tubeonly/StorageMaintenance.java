package app.tubeonly;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.widget.Toast;
import java.io.File;
import org.mozilla.geckoview.StorageController;

/** Remove redundant installers and browser cache, never account or extension data. */
final class StorageMaintenance {
    // YouTube opens faster with what it saved before, so it is not cleared often. The browser limits its size itself.
    private static final long MONTH = 30L * 24 * 60 * 60 * 1000;
    static void start(TubeApp app) {
        SharedPreferences prefs = app.getSharedPreferences("storage-maintenance", Context.MODE_PRIVATE);
        int code;
        try { code = app.getPackageManager().getPackageInfo(app.getPackageName(), 0).versionCode; }
        catch (Exception e) { return; }
        boolean upgraded = prefs.getInt("version", -1) != code;
        if (upgraded) {
            File[] files = new File(app.getCacheDir(), "updates").listFiles();
            if (files != null) for (File file : files)
                if (file.getName().endsWith(".apk") || file.getName().endsWith(".part")) file.delete();
            prefs.edit().putInt("version", code).apply();
        }
        long now = System.currentTimeMillis();
        long cleaned = prefs.getLong("cache-cleaned", 0);
        if (cleaned == 0) prefs.edit().putLong("cache-cleaned", now).apply();
        else if (now - cleaned >= MONTH) clear(app, prefs, null);
    }
    static void manual(TubeApp app, Activity activity) {
        if (app.playing) { Toast.makeText(activity, Texts.t("Pause the video before clearing cache."), Toast.LENGTH_SHORT).show(); return; }
        if (app.runtime != null) clear(app, app.getSharedPreferences("storage-maintenance", Context.MODE_PRIVATE), activity);
    }
    private static void clear(TubeApp app, SharedPreferences prefs, Activity activity) {
        app.runtime.getStorageController().clearData(StorageController.ClearFlags.NETWORK_CACHE |
                StorageController.ClearFlags.IMAGE_CACHE).accept(ignored -> {
            prefs.edit().putLong("cache-cleaned", System.currentTimeMillis()).apply();
            if (activity != null) activity.runOnUiThread(() -> Toast.makeText(activity, Texts.t("Browser cache cleared. Your account and settings are kept."), Toast.LENGTH_LONG).show());
        }, error -> {
            if (activity != null) activity.runOnUiThread(() -> Toast.makeText(activity, Texts.t("Could not clear cache. Try again later."), Toast.LENGTH_SHORT).show());
        });
    }
}
