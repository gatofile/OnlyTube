package app.tubeonly;

import android.content.Context;
import android.content.SharedPreferences;

/** The choices about videos in the settings. The page carries out all of them but the swipes. */
final class VideoChoices {
    static final String HIDE_SHORTS = "hide_shorts", QUALITY = "default_quality", SPEED = "remember_speed", SWIPES = "video_swipes",
        DISLIKES = "dislike_counts", AUDIO = "audio_only", MINI = "mini_player", MINI_LEFT = "mini_player_left", ORIGINAL_TITLES = "original_titles", HOLD = "hold_speed", SKIP = "skip_seconds", WIFI_HEIGHT = "quality_wifi", MOBILE_HEIGHT = "quality_mobile";
    /** The lines of a picture, with YouTube's own names for them. 0 leaves it to YouTube. */
    static final int[] HEIGHTS = {0, 2160, 1440, 1080, 720, 480, 360, 240, 144};
    private static final String[] LEVELS = {"auto", "hd2160", "hd1440", "hd1080", "hd720", "large", "medium", "small", "tiny"};
    /** How far a double tap on the video skips. */
    static final int[] SKIPS = {5, 10, 15, 20, 30, 60};
    private static final String LAST_SPEED = "last_speed";

    private final Context context;

    VideoChoices(Context context) { this.context = context; }

    private SharedPreferences prefs() { return context.getSharedPreferences("onlytube", Context.MODE_PRIVATE); }

    /** All are on until they are turned off, except those that take something away from the page or put it elsewhere. */
    boolean on(String choice) { return prefs().getBoolean(choice, !HIDE_SHORTS.equals(choice) && !AUDIO.equals(choice) && !MINI_LEFT.equals(choice)); }
    void turn(String choice, boolean on) { prefs().edit().putBoolean(choice, on).apply(); }

    /** The place in HEIGHTS. */
    int quality(boolean mobile) {
        int height = prefs().getInt(mobile ? MOBILE_HEIGHT : WIFI_HEIGHT, mobile ? 480 : 1080);
        for (int i = 0; i < HEIGHTS.length; i++) if (HEIGHTS[i] == height) return i;
        return 0;
    }
    void saveQuality(boolean mobile, int which) { prefs().edit().putInt(mobile ? MOBILE_HEIGHT : WIFI_HEIGHT, HEIGHTS[which]).apply(); }
    String level(boolean mobile) { return on(QUALITY) ? LEVELS[quality(mobile)] : ""; }
    static String label(int which) { return HEIGHTS[which] == 0 ? Texts.t("Automatic") : HEIGHTS[which] + "p"; }

    int skip() { return prefs().getInt(SKIP, 10); }
    void saveSkip(int seconds) { prefs().edit().putInt(SKIP, seconds).apply(); }
    static String skipLabel(int seconds) { return Texts.t("%d seconds", seconds); }

    double speed() { return prefs().getFloat(LAST_SPEED, 1); }
    void saveSpeed(double speed) { if (speed >= .1 && speed <= 4) prefs().edit().putFloat(LAST_SPEED, (float)speed).apply(); }

    /** For a problem report. */
    @Override public String toString() {
        return "Quality: " + (on(QUALITY) ? "Wi-Fi " + LEVELS[quality(false)] + ", mobile " + LEVELS[quality(true)] : "off") +
            ", speed: " + (on(SPEED) ? String.valueOf(speed()) : "off") + ", swipes: " + state(SWIPES) + ", skip: " + skip() + ", hold for 2x: " + state(HOLD) + ", mini player: " + state(MINI) + (on(MINI_LEFT) ? " on the left" : "") + ", original titles: " + state(ORIGINAL_TITLES) + ", likes and dislikes: " + state(DISLIKES) +
            ", audio only: " + state(AUDIO) + ", hide Shorts: " + state(HIDE_SHORTS);
    }
    private String state(String choice) { return on(choice) ? "on" : "off"; }
}
