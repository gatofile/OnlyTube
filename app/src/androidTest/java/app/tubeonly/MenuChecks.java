package app.tubeonly;

import android.app.ActivityManager;
import android.app.AlertDialog;
import android.app.Instrumentation;
import android.graphics.Bitmap;
import android.os.SystemClock;
import android.util.Log;
import android.view.View;
import android.widget.Button;
import android.widget.Switch;
import android.widget.TextView;
import java.io.File;
import java.io.FileOutputStream;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/** Opens every menu by its own buttons, uses what is in them, and takes a picture of each. */
final class MenuChecks {
    private final Instrumentation test;
    private final MainActivity activity;
    private final TubeApp app;
    private final File pictures;
    private int picture;

    MenuChecks(Instrumentation test, MainActivity activity) {
        this.test = test;
        this.activity = activity;
        app = (TubeApp)activity.getApplication();
        pictures = new File(activity.getExternalFilesDir(null), "menus");
        pictures.mkdirs();
    }

    private <T> T onMain(Supplier<T> what) {
        AtomicReference<T> value = new AtomicReference<>();
        test.runOnMainSync(() -> value.set(what.get()));
        return value.get();
    }

    private static void check(boolean value, String message) { if (!value) throw new AssertionError(message); }

    private void await(BooleanSupplier condition, String message) {
        long deadline = SystemClock.elapsedRealtime() + 60_000L;
        while (SystemClock.elapsedRealtime() < deadline) {
            if (onMain(condition::getAsBoolean)) return;
            SystemClock.sleep(100L);
        }
        shot("failed");
        throw new AssertionError(message + "\n" + EventLog.recent(40));
    }

    private void shot(String name) {
        SystemClock.sleep(700L);
        Bitmap screen = test.getUiAutomation().takeScreenshot();
        if (screen == null) return;
        File file = new File(pictures, String.format(java.util.Locale.ROOT, "%02d-%s.png", ++picture, name));
        try (FileOutputStream out = new FileOutputStream(file)) { screen.compress(Bitmap.CompressFormat.PNG, 100, out); }
        catch (java.io.IOException error) { throw new AssertionError("Cannot save " + file, error); }
        screen.recycle();
        Log.i("OnlyTubeTest", "Reached " + name);
    }

    private static boolean open(AlertDialog menu) { return menu != null && menu.isShowing(); }

    private void press(Supplier<AlertDialog> menu, String tag) {
        await(() -> open(menu.get()) && menu.get().getWindow().getDecorView().findViewWithTag(tag) != null, "No menu with " + tag);
        check(onMain(() -> menu.get().getWindow().getDecorView().findViewWithTag(tag).performClick()), tag + " does nothing");
    }

    private void button(Supplier<AlertDialog> menu, int which) {
        await(() -> open(menu.get()) && menu.get().getButton(which) != null, "No menu with a button " + which);
        Button button = onMain(() -> menu.get().getButton(which));
        check(onMain(button::performClick), button.getText() + " does nothing");
    }

    private AlertDialog main() { return activity.settingsDialog; }
    private AlertDialog more() { return activity.moreSettingsDialog; }
    private AlertDialog opened() { return activity.openedDialog; }

    private void openMain() {
        test.runOnMainSync(activity::showSettings);
        await(() -> open(main()), "OnlyTube settings did not open");
    }

    /** Opens an entry of a menu, takes a picture, and goes back to that menu. */
    private void visit(Supplier<AlertDialog> menu, String tag, int leave) {
        press(menu, tag);
        await(() -> open(opened()) && !open(menu.get()), tag + " did not open");
        shot(tag.replace("onlytube-", ""));
        button(this::opened, leave);
        await(() -> open(menu.get()), tag + " did not go back to its menu");
    }

    private void setSwitch(String tag, boolean on) {
        await(() -> open(more()) && more().getWindow().getDecorView().findViewWithTag(tag) != null, "No " + tag);
        test.runOnMainSync(() -> {
            Switch toggle = more().getWindow().getDecorView().findViewWithTag(tag);
            if (toggle.isChecked() != on) toggle.toggle();
        });
        await(() -> open(more()) && ((Switch)more().getWindow().getDecorView().findViewWithTag(tag)).isChecked() == on, tag + " did not change");
    }

    private boolean pageConnected() {
        try {
            java.lang.reflect.Field port = PhoneUiBridge.class.getDeclaredField("port");
            port.setAccessible(true);
            return port.get(app.phoneUi) != null;
        } catch (ReflectiveOperationException error) { throw new AssertionError(error); }
    }

    private void awaitPage(String message) {
        await(() -> app.session.isOpen() && app.pagePainted && pageConnected(), message);
    }

    private void load(String address, String name) {
        test.runOnMainSync(() -> app.session.loadUri(address));
        SystemClock.sleep(8_000L);
        awaitPage(name + " did not open");
        shot(name);
    }

    /** YouTube must use its dark colors: no large light areas, and text that can be read. */
    private void checkDarkPage(String name) {
        // A slow phone may still be loading the page. It has to be there within this time.
        long deadline = SystemClock.elapsedRealtime() + 45_000L;
        while (!looksDark(name, false) && SystemClock.elapsedRealtime() < deadline) SystemClock.sleep(2_000L);
        looksDark(name, true);
    }
    private boolean looksDark(String name, boolean must) {
        Bitmap screen = test.getUiAutomation().takeScreenshot();
        check(screen != null, "No picture of " + name);
        Bitmap seen = screen.copy(Bitmap.Config.ARGB_8888, false);
        int light = 0, readable = 0, all = 0;
        // Without Android's own bars at the top and bottom.
        for (int y = seen.getHeight() / 14; y < seen.getHeight() * 24 / 25; y += 2)
            for (int x = 0; x < seen.getWidth(); x += 2) {
                float brightness = android.graphics.Color.luminance(seen.getPixel(x, y));
                all++;
                if (brightness > .7f) light++;
                if (brightness > .35f) readable++;
            }
        Log.i("OnlyTubeTest", name + ": light " + light + ", readable " + readable + " of " + all);
        if (!must) return light < all * .06f && readable > all * .002f;
        check(light < all * .06f, name + " has light areas on a dark page: " + light + " of " + all);
        check(readable > all * .002f, name + " has no text that can be read: " + readable + " of " + all);
        return true;
    }

    private Set<Integer> webPages() {
        Set<Integer> found = new HashSet<>();
        for (ActivityManager.RunningAppProcessInfo process : activity.getSystemService(ActivityManager.class).getRunningAppProcesses())
            if (process.processName.contains(":") && process.processName.contains("tab")) found.add(process.pid);
        return found;
    }

    void run() {
        shot("loading");
        await(() -> app.ready, "Extensions did not become ready");
        awaitPage("YouTube's page did not connect to the app");
        SystemClock.sleep(4_000L);
        shot("youtube-home");
        checkDarkPage("YouTube");
        menus();
        looks();
        videoSettings();
        swipes();
        extension();
        sleepTimer();
        recovery();
        restore();
        leaveVideo();
        realVideo();
    }

    private void menus() {
        openMain();
        shot("settings");
        visit(this::main, "onlytube-links", AlertDialog.BUTTON_NEGATIVE);
        visit(this::main, "onlytube-whats-new", AlertDialog.BUTTON_POSITIVE);
        visit(this::main, "onlytube-extensions", AlertDialog.BUTTON_POSITIVE);
        press(this::main, "onlytube-report");
        await(() -> open(activity.problemDialog), "Report a problem did not open");
        report();
        button(() -> activity.problemDialog, AlertDialog.BUTTON_POSITIVE);
        await(() -> open(main()), "The report did not go back to the settings");
        press(this::main, "onlytube-more");
        await(() -> open(more()), "More settings did not open");
        shot("more");
        visit(this::more, "onlytube-background", AlertDialog.BUTTON_NEGATIVE);
        visit(this::more, "onlytube-language", AlertDialog.BUTTON_NEGATIVE);
        visit(this::more, "onlytube-accent", AlertDialog.BUTTON_NEGATIVE);
        visit(this::more, "onlytube-reload", AlertDialog.BUTTON_NEGATIVE);
        visit(this::more, "onlytube-restore", AlertDialog.BUTTON_NEGATIVE);
        visit(this::more, "onlytube-about", AlertDialog.BUTTON_POSITIVE);
        setSwitch("onlytube-automatic", false);
        check(!activity.updates.automaticUpdatesEnabled(), "The automatic check stayed on");
        setSwitch("onlytube-automatic", true);
        setSwitch("onlytube-animations", false);
        check(!app.animations(), "Animations stayed on");
        setSwitch("onlytube-animations", true);
        setSwitch("onlytube-beta-updates", true);
        check(activity.updates.betaUpdatesEnabled(), "Beta updates stayed off");
        button(this::more, AlertDialog.BUTTON_POSITIVE);
        await(() -> open(main()), "More settings did not go back");
        press(this::main, "onlytube-whats-new");
        press(this::opened, "onlytube-whats-new-stable");
        shot("whats-new-stable");
        press(this::opened, "onlytube-whats-new-betas");
        shot("whats-new-betas");
        button(this::opened, AlertDialog.BUTTON_POSITIVE);
        await(() -> open(main()), "What's new did not go back");
        press(this::main, "onlytube-more");
        // Starting the app after an update cleans too, so only a later time counts.
        android.content.SharedPreferences storage = activity.getSharedPreferences("storage-maintenance", 0);
        long before = storage.getLong("cache-cleaned", 0);
        press(this::more, "onlytube-storage");
        shot("storage");
        await(() -> storage.getLong("cache-cleaned", 0) > before, "Free up space did not finish");
    }

    private String installedVersion() {
        try { return activity.getPackageManager().getPackageInfo(activity.getPackageName(), 0).versionName; }
        catch (android.content.pm.PackageManager.NameNotFoundException impossible) { throw new AssertionError(impossible); }
    }

    private View inReport(String tag) { return activity.problemDialog.getWindow().getDecorView().findViewWithTag(tag); }

    private void report() {
        for (String tag : new String[]{"onlytube-report-save", "onlytube-report-share", "onlytube-report-github"})
            check(onMain(() -> inReport(tag) != null && inReport(tag).isShown()), tag + " is missing");
        check(!onMain(() -> inReport("onlytube-report-details").isShown()), "The long text of the report should start closed");
        check(onMain(() -> activity.problemDialog.getButton(AlertDialog.BUTTON_NEGATIVE).getVisibility() != View.VISIBLE &&
            activity.problemDialog.getButton(AlertDialog.BUTTON_NEUTRAL).getVisibility() != View.VISIBLE), "The report has more than one button at the bottom");
        shot("report");
        press(() -> activity.problemDialog, "onlytube-report-show");
        await(() -> inReport("onlytube-report-details").isShown(), "The text of the report cannot be read");
        shot("report-text");
        String version = installedVersion(), details = onMain(() -> ((TextView)inReport("onlytube-report-details")).getText().toString());
        check(details.contains("OnlyTube " + version) && details.contains(android.os.Build.MODEL) && details.contains("Log, newest last:") &&
            details.contains("App: started"), "The report should show everything it contains: " + details);
        String url = ProblemReport.issueUrl("It & breaks?\nBadly", version, details + "\nlast line".repeat(2000));
        check(url.length() <= 7000 && url.startsWith("https://github.com/gatofile/OnlyTube/issues/new?title=It%20%26%20breaks%3F&body=It%20%26%20breaks%3F%0ABadly") &&
            url.contains("last%20line"), "Wrong report address: " + url.length() + " " + url.substring(0, 200));
        savedReport(version);
        press(() -> activity.problemDialog, "onlytube-report-show");
        await(() -> !inReport("onlytube-report-details").isShown(), "The text of the report did not close");
    }

    /** The file in Downloads has what was typed and the whole log, more than the menu shows. */
    private void savedReport(String version) {
        for (int i = 0; i < 700; i++) EventLog.add("Test", "line " + i);
        android.content.ContentResolver files = activity.getContentResolver();
        android.net.Uri downloads = android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI;
        String mine = "_display_name LIKE 'OnlyTube-report-%'";
        files.delete(downloads, mine, null);
        test.runOnMainSync(() -> ((TextView)inReport("onlytube-report-text")).setText("It stopped – twice"));
        press(() -> activity.problemDialog, "onlytube-report-save");
        String[] saved = new String[3];
        await(() -> {
            try (android.database.Cursor found = files.query(downloads, new String[]{"_id", "_display_name", "relative_path"}, mine + " AND is_pending = 0", null, null)) {
                if (found == null || !found.moveToFirst()) return false;
                for (int i = 0; i < 3; i++) saved[i] = found.getString(i);
                return true;
            }
        }, "The report was not saved in Downloads");
        check(saved[1].startsWith("OnlyTube-report-" + version + "-") && saved[1].endsWith(".txt") && saved[2].startsWith("Download"),
            "The report has a wrong name or place: " + saved[2] + saved[1]);
        android.net.Uri file = android.net.Uri.withAppendedPath(downloads, saved[0]);
        try (java.io.InputStream in = files.openInputStream(file)) {
            String text = new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
            check(text.startsWith("It stopped – twice\n\nOnlyTube " + version) && text.contains(android.os.Build.MODEL) &&
                text.contains("Test: line 0\n") && text.contains("Test: line 699\n"), "The saved report misses something: " + text.length() + " " + text.substring(0, Math.min(600, text.length())));
        } catch (java.io.IOException error) { throw new AssertionError(error); }
        check(onMain(() -> open(activity.problemDialog)), "Saving the report closed its menu");
        shot("report-saved");
        files.delete(file, null, null);
    }

    private void looks() {
        openMain();
        press(this::main, "onlytube-more");
        setSwitch("onlytube-black", true);
        shot("more-black");
        check(Theme.black() && Theme.page == 0xff000000, "The theme did not turn black");
        press(this::more, "onlytube-accent");
        await(() -> open(opened()) && opened().getListView() != null, "The colors did not open");
        test.runOnMainSync(() -> opened().getListView().performItemClick(null, 2, 2));
        await(() -> open(more()) && Theme.choice() == 2, "The accent color did not change");
        shot("more-black-purple");
        press(this::more, "onlytube-language");
        await(() -> open(opened()) && opened().getListView() != null, "The languages did not open");
        int portuguese = Texts.CODES.indexOf("pt") + 1;
        test.runOnMainSync(() -> opened().getListView().performItemClick(null, portuguese, portuguese));
        await(() -> open(more()) && "pt".equals(Texts.code()), "The language did not change");
        shot("more-portuguese");
        button(this::more, AlertDialog.BUTTON_POSITIVE);
        await(() -> open(main()), "More settings did not go back");
        shot("settings-portuguese");
        button(this::main, AlertDialog.BUTTON_POSITIVE);
        shot("home-black");
        load("https://m.youtube.com/select_site", "youtube-settings-black");
        checkDarkPage("YouTube settings with the black theme");
        test.runOnMainSync(() -> { if (Texts.choose(activity, "ar")) app.languageChanged(); });
        openMain();
        shot("settings-arabic");
        button(this::main, AlertDialog.BUTTON_POSITIVE);
        test.runOnMainSync(() -> { if (Texts.choose(activity, "en")) app.languageChanged(); });
        load("https://m.youtube.com/", "youtube-home-black");
        checkDarkPage("YouTube with the black theme");
    }

    private static final String[] CHOICES = {VideoChoices.QUALITY, VideoChoices.SPEED, VideoChoices.SWIPES, VideoChoices.HOLD, VideoChoices.MINI_LEFT, VideoChoices.MINI, VideoChoices.ORIGINAL_TITLES, VideoChoices.DISLIKES, VideoChoices.AUDIO, VideoChoices.HIDE_SHORTS};
    private static final String[] SWITCHES = {"onlytube-quality", "onlytube-speed", "onlytube-swipes", "onlytube-hold", "onlytube-mini-left", "onlytube-mini", "onlytube-original-titles", "onlytube-dislikes", "onlytube-audio", "onlytube-hide-shorts"};
    private static boolean byDefault(String choice) { return !VideoChoices.AUDIO.equals(choice) && !VideoChoices.HIDE_SHORTS.equals(choice) && !VideoChoices.MINI_LEFT.equals(choice); }

    private void show(String tag) {
        test.runOnMainSync(() -> {
            View row = more().getWindow().getDecorView().findViewWithTag(tag);
            row.requestRectangleOnScreen(new android.graphics.Rect(0, 0, row.getWidth(), row.getHeight()), true);
        });
    }

    private void videoSettings() {
        openMain();
        press(this::main, "onlytube-more");
        await(() -> open(more()), "More settings did not open");
        show("onlytube-hide-shorts");
        shot("more-video");
        for (int i = 0; i < CHOICES.length; i++) {
            String choice = CHOICES[i];
            check(app.video.on(choice) == byDefault(choice), choice + " starts the wrong way");
            setSwitch(SWITCHES[i], !byDefault(choice));
            check(app.video.on(choice) != byDefault(choice), choice + " did not change");
        }
        check(!onMain(() -> more().getWindow().getDecorView().findViewWithTag("onlytube-quality-wifi").isEnabled()), "The qualities can be chosen while they are off");
        check(app.video.level(false).isEmpty(), "There is a quality while it is off");
        shot("more-video-changed");
        for (int i = 0; i < CHOICES.length; i++) if (byDefault(CHOICES[i])) setSwitch(SWITCHES[i], true);
        check("hd1080".equals(app.video.level(false)) && "large".equals(app.video.level(true)), "The first qualities are wrong");
        press(this::more, "onlytube-quality-mobile");
        await(() -> open(opened()) && opened().getListView() != null, "The qualities did not open");
        shot("quality-mobile");
        test.runOnMainSync(() -> opened().getListView().performItemClick(null, 6, 6));
        await(() -> open(more()) && "medium".equals(app.video.level(true)), "The quality did not change");
        check("hd1080".equals(app.video.level(false)), "The quality on Wi-Fi changed too");
        check(app.video.skip() == 10, "A double tap skips " + app.video.skip() + " seconds at first");
        press(this::more, "onlytube-skip");
        await(() -> open(opened()) && opened().getListView() != null, "The seconds to skip did not open");
        shot("skip");
        test.runOnMainSync(() -> opened().getListView().performItemClick(null, 4, 4));
        await(() -> open(more()) && app.video.skip() == 30, "The seconds to skip did not change");
        button(this::more, AlertDialog.BUTTON_POSITIVE);
        button(this::main, AlertDialog.BUTTON_POSITIVE);
        load("https://m.youtube.com/results?search_query=music", "results-without-shorts");
        fromPage("{\"speed\":1.5}");
        await(() -> app.video.speed() == 1.5, "The speed was not kept");
        test.runOnMainSync(() -> { app.title = "Ein Lied"; app.artist = "Someone"; });
        fromPage("{\"titles\":{\"was\":\"Ein Lied\",\"now\":\"A song\"}}");
        await(() -> "A song".equals(app.shownTitle()), "The original title is not shown");
        test.runOnMainSync(() -> app.title = "Another one");
        check("Another one".equals(app.shownTitle()), "The next video has the title of the one before");
        fromPage("{\"titles\":{\"was\":\"\",\"now\":\"\"}}");
        await(() -> !app.shownTitle().equals("A song"), "The original title stayed");
    }

    /** A message like the page's own. */
    private void fromPage(String message) {
        test.runOnMainSync(() -> {
            try {
                java.lang.reflect.Field port = PhoneUiBridge.class.getDeclaredField("port");
                port.setAccessible(true);
                app.phoneUi.onPortMessage(new org.json.JSONObject(message), (org.mozilla.geckoview.WebExtension.Port)port.get(app.phoneUi));
            } catch (ReflectiveOperationException | org.json.JSONException error) { throw new AssertionError(error); }
        });
    }

    /** One finger from one height to another, both as parts of the screen. */
    private void swipe(float side, float from, float to, boolean onVideo, String name) {
        int[] corner = new int[2];
        test.runOnMainSync(() -> activity.root.getLocationOnScreen(corner));
        float x = corner[0] + activity.root.getWidth() * side, top = corner[1], height = activity.root.getHeight();
        long down = SystemClock.uptimeMillis();
        touch(down, android.view.MotionEvent.ACTION_DOWN, x, top + height * from);
        if (onVideo) fromPage("{\"swipe\":true}");
        // The finger has the same speed on every phone. A busy one would otherwise make it rest first, which is the hold for 2x.
        long third = 0;
        for (int i = 1; i <= 20; i++) {
            touch(down, down + i * 10L, android.view.MotionEvent.ACTION_MOVE, x, top + height * (from + (to - from) * i / 20));
            if (i == 3) third = SystemClock.uptimeMillis() - down;
            SystemClock.sleep(10);
        }
        touch(down, down + 210L, android.view.MotionEvent.ACTION_UP, x, top + height * to);
        test.waitForIdleSync();
        Log.i("OnlyTubeTest", "Swipe at " + side + ": the phone needed " + third + " ms for the first steps");
        if (name != null) {
            Bitmap screen = test.getUiAutomation().takeScreenshot();
            if (screen == null) return;
            try (FileOutputStream out = new FileOutputStream(new File(pictures, String.format(java.util.Locale.ROOT, "%02d-%s.png", ++picture, name)))) { screen.compress(Bitmap.CompressFormat.PNG, 100, out); }
            catch (java.io.IOException error) { throw new AssertionError(error); }
            screen.recycle();
        }
    }
    private void touch(long down, int action, float x, float y) { touch(down, SystemClock.uptimeMillis(), action, x, y); }
    private void touch(long down, long at, int action, float x, float y) {
        android.view.MotionEvent event = android.view.MotionEvent.obtain(down, at, action, x, y, 0);
        event.setSource(android.view.InputDevice.SOURCE_TOUCHSCREEN);
        check(test.getUiAutomation().injectInputEvent(event, true), "Android did not take the touch");
        event.recycle();
    }

    private void swipes() {
        android.media.AudioManager audio = activity.getSystemService(android.media.AudioManager.class);
        int stream = android.media.AudioManager.STREAM_MUSIC, first = audio.getStreamVolume(stream), loudest = audio.getStreamMaxVolume(stream);
        audio.setStreamVolume(stream, loudest / 2, 0);
        int middle = audio.getStreamVolume(stream);
        java.util.function.Supplier<Float> brightness = () -> onMain(() -> activity.getWindow().getAttributes().screenBrightness);
        swipe(.2f, .4f, .6f, false, null);
        check(brightness.get() < 0, "A swipe on a page changed the brightness");
        test.runOnMainSync(() -> activity.setPlayerFullscreen(true));
        SystemClock.sleep(3_000L);
        swipe(.2f, .4f, .6f, false, null);
        swipe(.5f, .4f, .6f, true, null);
        check(brightness.get() < 0 && audio.getStreamVolume(stream) == middle, "A swipe beside the video or in its middle changed something");
        for (float edge : new float[]{.05f, .95f}) swipe(edge, .8f, .2f, true, null);
        check(brightness.get() < 0 && audio.getStreamVolume(stream) == middle, "A swipe at the edge of the screen changed something");
        swipe(.2f, .8f, .2f, true, "swipe-brightness");
        float bright = brightness.get();
        check(bright > .5f, "The brightness did not go up: " + bright);
        swipe(.2f, .2f, .7f, true, null);
        check(brightness.get() >= 0 && brightness.get() < bright - .3f, "The brightness did not go down: " + brightness.get());
        SystemClock.sleep(1_200L);
        swipe(.8f, .7f, .35f, true, "swipe-volume");
        check(audio.getStreamVolume(stream) > middle, "The volume did not go up");
        swipe(.8f, .2f, .85f, true, null);
        check(audio.getStreamVolume(stream) < middle, "The volume did not go down");
        app.video.turn(VideoChoices.SWIPES, false);
        int now = audio.getStreamVolume(stream);
        swipe(.8f, .8f, .3f, true, null);
        check(audio.getStreamVolume(stream) == now, "A swipe did something while that is off");
        app.video.turn(VideoChoices.SWIPES, true);
        test.runOnMainSync(() -> activity.setPlayerFullscreen(false));
        check(brightness.get() < 0, "The brightness stayed after the video");
        // Turned on its side, in fullscreen as well.
        test.runOnMainSync(() -> activity.setRequestedOrientation(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE));
        SystemClock.sleep(3_000L);
        if (onMain(() -> activity.root.getWidth() > activity.root.getHeight())) {
            swipe(.2f, .2f, .7f, false, null);
            check(brightness.get() < 0, "A swipe on a page on its side changed the brightness");
            swipe(.2f, .8f, .2f, true, "swipe-on-its-side");
            check(brightness.get() > .5f, "The brightness did not go up on a phone on its side: " + brightness.get());
            fromPage("{\"swipesOver\":true}");
            check(brightness.get() < 0, "The brightness stayed after the video on its side");
        }
        test.runOnMainSync(() -> activity.setRequestedOrientation(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED));
        audio.setStreamVolume(stream, first, 0);
        SystemClock.sleep(2_000L);
        load("https://m.youtube.com/", "youtube-after-swipes");
    }

    private void extension() {
        for (boolean on : new boolean[]{false, true}) {
            openMain();
            press(this::main, "onlytube-extensions");
            await(() -> open(opened()), "Extensions did not open");
            AlertDialog before = opened();
            test.runOnMainSync(() -> ((Switch)before.getWindow().getDecorView().findViewWithTag("onlytube-extension-sponsorblock")).toggle());
            await(() -> (app.extensions.get("sponsorblock").metaData.disabledFlags == 0) == on, "SponsorBlock did not turn " + (on ? "on" : "off"));
            await(() -> opened() != before && open(opened()), "Extensions did not open again");
            shot("extension-" + (on ? "on" : "off"));
            button(this::opened, AlertDialog.BUTTON_POSITIVE);
            button(this::main, AlertDialog.BUTTON_POSITIVE);
        }
        awaitPage("The page did not come back after changing an extension");
    }

    private void sleepTimer() {
        openMain();
        press(this::main, "onlytube-sleep");
        await(() -> open(activity.sleepDialog), "The sleep timer did not open");
        shot("sleep");
        press(() -> activity.sleepDialog, "onlytube-sleep-start");
        await(() -> app.sleepTimer.active() && open(main()), "The sleep timer did not start");
        shot("settings-sleep-on");
        press(this::main, "onlytube-sleep");
        press(() -> activity.sleepDialog, "onlytube-sleep-off");
        await(() -> !app.sleepTimer.active() && open(main()), "The sleep timer did not turn off");
        button(this::main, AlertDialog.BUTTON_POSITIVE);
    }

    /** Ends the process of the page, as Android does when memory runs out. */
    private void recovery() {
        Set<Integer> before = webPages();
        check(!before.isEmpty(), "No process of a web page was found");
        for (int page : before) android.os.Process.killProcess(page);
        await(() -> EventLog.recent(60).contains("Reload: the browser had stopped"), "The stopped page was not noticed");
        awaitPage("The page did not come back after it was stopped");
        SystemClock.sleep(3_000L);
        shot("recovered");
        openMain();
        press(this::main, "onlytube-more");
        press(this::more, "onlytube-reload");
        await(() -> open(opened()), "Reload player did not open");
        button(this::opened, AlertDialog.BUTTON_POSITIVE);
        await(() -> EventLog.recent(60).contains("Reload: asked for in settings"), "Reload player did nothing");
        awaitPage("The page did not come back after Reload player");
    }

    /** Android's back closes a video and shows the page it came from. A video that plays goes on in the corner. */
    private void leaveVideo() {
        load("https://m.youtube.com/", "youtube-before-video");
        test.runOnMainSync(() -> app.session.loadUri("https://m.youtube.com/watch?v=aqz-KE-bpKQ"));
        await(() -> app.videoPage, "The page of a video did not open");
        SystemClock.sleep(5_000L);
        awaitPage("The page of a video did not connect to the app");
        long deadline = SystemClock.elapsedRealtime() + 20_000L;
        while (SystemClock.elapsedRealtime() < deadline && !onMain(() -> app.playing)) SystemClock.sleep(500L);
        boolean played = onMain(() -> app.playing);
        Log.i("OnlyTubeTest", "Leaving a video that " + (played ? "plays" : "does not play"));
        if (played) {
            // The page itself speaks here. Without fullscreen the video has no brightness to swipe for, and stays large.
            boolean swipes = onMain(() -> app.video.on(VideoChoices.SWIPES));
            test.runOnMainSync(() -> app.video.turn(VideoChoices.SWIPES, true));
            SystemClock.sleep(1_000L);
            swipe(.2f, .25f, .18f, false, "swipe-on-youtube-video");
            check(onMain(() -> activity.getWindow().getAttributes().screenBrightness) < 0, "A swipe without fullscreen changed the brightness");
            check(onMain(() -> app.videoPage), "A swipe up on the video left it");
            test.runOnMainSync(() -> app.video.turn(VideoChoices.SWIPES, swipes));
        }
        test.runOnMainSync(activity::onBackPressed);
        await(() -> !app.videoPage, "Back did not leave the video");
        SystemClock.sleep(3_000L);
        shot("youtube-after-video");
        check(onMain(() -> app.homePage), "Back did not show the page before the video");
        check(onMain(() -> activity.getWindow().getAttributes().screenBrightness) < 0, "The brightness of the video stayed after it");
        if (!played) return;
        check(onMain(() -> app.playing), "The video stopped when it moved to the corner");
        // A touch on the small video opens it again, and it plays on.
        int[] corner = new int[2];
        test.runOnMainSync(() -> activity.root.getLocationOnScreen(corner));
        float x = corner[0] + activity.root.getWidth() * .75f, y = corner[1] + activity.root.getHeight() * .82f;
        long down = SystemClock.uptimeMillis();
        touch(down, android.view.MotionEvent.ACTION_DOWN, x, y);
        SystemClock.sleep(60L);
        touch(down, android.view.MotionEvent.ACTION_UP, x, y);
        await(() -> app.videoPage, "The small video did not open again");
        SystemClock.sleep(6_000L);
        shot("youtube-video-again");
        check(onMain(() -> app.playing), "The video stopped when it opened again");
    }

    /** YouTube does not play videos for every computer that asks. Where it does, one must go on in the small window. */
    private void realVideo() {
        test.runOnMainSync(() -> app.session.loadUri("https://m.youtube.com/watch?v=aqz-KE-bpKQ"));
        long deadline = SystemClock.elapsedRealtime() + 40_000L;
        while (SystemClock.elapsedRealtime() < deadline && !onMain(() -> app.playing)) SystemClock.sleep(500L);
        SystemClock.sleep(4_000L);
        shot("youtube-video");
        if (!onMain(() -> app.playing && activity.pictureInPicture.holds())) {
            Log.w("OnlyTubeTest", "YouTube did not play a video here, so picture-in-picture was not tried with one");
            return;
        }
        test.getUiAutomation().performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME);
        await(activity::isInPictureInPictureMode, "A YouTube video did not open picture-in-picture");
        SystemClock.sleep(8_000L);
        shot("youtube-picture-in-picture");
        Log.i("OnlyTubeTest", "YouTube in picture-in-picture:\n" + EventLog.recent(12));
        check(onMain(() -> app.playing), "A YouTube video stopped in picture-in-picture\n" + EventLog.recent(40));
        test.runOnMainSync(() -> activity.moveTaskToBack(true));
        await(() -> !app.playing, "Closing picture-in-picture did not pause a YouTube video");
    }

    private void restore() {
        openMain();
        press(this::main, "onlytube-more");
        press(this::more, "onlytube-restore");
        await(() -> open(opened()), "Restore defaults did not open");
        button(this::opened, AlertDialog.BUTTON_POSITIVE);
        await(() -> !Theme.black() && Theme.choice() == 0, "The defaults did not come back");
        check(Texts.SAME_AS_YOUTUBE.equals(Texts.chosen(activity)), "The language did not go back");
        check(activity.updates.betaUpdatesEnabled(), "Beta updates must stay on");
        for (String choice : CHOICES) check(app.video.on(choice) == byDefault(choice), choice + " did not go back");
        check(app.video.quality(true) == 5 && app.video.speed() == 1, "The quality or speed did not go back");
        check(app.video.skip() == 10, "The seconds to skip did not go back");
        shot("restored");
    }
}
