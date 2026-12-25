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
        check(light < all * .06f, name + " has light areas on a dark page: " + light + " of " + all);
        check(readable > all * .002f, name + " has no text that can be read: " + readable + " of " + all);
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
        extension();
        sleepTimer();
        recovery();
        restore();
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
        shot("report");
        button(() -> activity.problemDialog, AlertDialog.BUTTON_NEGATIVE);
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
        shot("restored");
    }
}
