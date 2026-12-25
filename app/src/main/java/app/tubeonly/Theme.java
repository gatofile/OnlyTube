package app.tubeonly;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;

/** The colors of OnlyTube's own menus, and of the page: gray or black, and with a color of the person's choice. */
final class Theme {
    private static final int ONLYTUBE_BLUE = 0xff00aff0, RED = 1;
    /** Names in the menu, and the color for each. The first is OnlyFy's blue. */
    static final String[] NAMES = {"Blue", "Red", "Purple", "Pink", "Green", "Orange", "Yellow", "Turquoise", "White"};
    private static final int[] COLORS = {ONLYTUBE_BLUE, 0xffff0033, 0xffa970ff, 0xffff6fb5, 0xff3ddc84, 0xffff9240, 0xfff5d32f, 0xff2fd6c3, 0xffffffff};
    static final int BODY = 0xffc7d0d9;

    static int page, card, border, secondary, secondaryBorder, accent, icon, iconBack, button;
    private static boolean black;
    private static int choice;
    static { colors(); }

    private Theme() {}

    private static SharedPreferences saved(Context context) { return context.getSharedPreferences("onlytube", Context.MODE_PRIVATE); }

    static void load(Context context) {
        black = saved(context).getBoolean("black_theme", false);
        choice = Math.max(0, java.util.Arrays.asList(NAMES).indexOf(saved(context).getString("accent_color", NAMES[0])));
        colors();
    }

    static boolean black() { return black; }
    static int choice() { return choice; }

    static void saveBlack(Context context, boolean on) {
        saved(context).edit().putBoolean("black_theme", on).apply();
        black = on;
        colors();
    }

    static void saveChoice(Context context, int chosen) {
        saved(context).edit().putString("accent_color", NAMES[chosen]).apply();
        choice = chosen;
        colors();
    }

    /** For the page: a color such as #00aff0, or nothing for YouTube's own red. */
    static String pageAccent() { return choice == RED ? "" : String.format(java.util.Locale.ROOT, "#%06x", COLORS[choice] & 0xffffff); }

    static int swatch(int which) { return COLORS[which]; }

    private static void colors() {
        page = black ? 0xff000000 : 0xff0f0f0f;
        card = black ? 0xff060708 : 0xff181b21;
        border = black ? 0xff2a2f37 : 0xff323943;
        secondary = black ? 0xff121418 : 0xff20242b;
        secondaryBorder = black ? 0xff2a2f37 : 0xff363e49;
        if (choice == 0) {
            accent = ONLYTUBE_BLUE; icon = 0xff6fd0f7; iconBack = 0xff17303c; button = 0xff007eae;
        } else {
            accent = COLORS[choice];
            icon = mix(accent, Color.WHITE, .3f);
            iconBack = mix(accent, 0xff181b21, .82f);
            // Dark enough for the white text on it.
            button = accent;
            while (Color.luminance(button) > .17f) button = mix(button, Color.BLACK, .06f);
        }
    }

    private static int mix(int from, int to, float part) {
        return Color.rgb(Math.round(Color.red(from) + (Color.red(to) - Color.red(from)) * part),
            Math.round(Color.green(from) + (Color.green(to) - Color.green(from)) * part),
            Math.round(Color.blue(from) + (Color.blue(to) - Color.blue(from)) * part));
    }
}
