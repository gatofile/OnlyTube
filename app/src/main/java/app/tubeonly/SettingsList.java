package app.tubeonly;

import android.app.Activity;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.RippleDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;

/** The rows of a settings menu, in cards with an optional name above each. */
final class SettingsList {
    private static final int LINE = 0xff2c323b, MUTED = 0xffaeb9c4;
    private final Activity activity;
    private final LinearLayout content;
    private LinearLayout card;

    SettingsList(Activity activity) {
        this.activity = activity;
        content = new LinearLayout(activity);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(16), dp(2), dp(16), dp(8));
    }

    private int dp(int value) { return TubeDialog.dp(activity, value); }

    ScrollView view() {
        ScrollView scroll = new ScrollView(activity);
        scroll.addView(content);
        return scroll;
    }

    void group(String name) {
        if (name != null) {
            TextView label = new TextView(activity);
            label.setText(Texts.t(name));
            label.setTextColor(Theme.icon);
            label.setTextSize(13);
            label.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            label.setPadding(dp(6), dp(4), dp(6), dp(6));
            if (android.os.Build.VERSION.SDK_INT >= 28) label.setAccessibilityHeading(true);
            content.addView(label, new LinearLayout.LayoutParams(-1, -2));
        }
        card = new LinearLayout(activity);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(TubeDialog.shape(activity, Theme.secondary, Color.TRANSPARENT, 18));
        card.setClipToOutline(true);
        LinearLayout.LayoutParams place = new LinearLayout.LayoutParams(-1, -2);
        place.bottomMargin = dp(14);
        content.addView(card, place);
    }

    /** A row that opens something. */
    View entry(int icon, String title, String summary, String tag, Runnable action) {
        ImageView arrow = new ImageView(activity);
        arrow.setImageResource(R.drawable.ic_settings_open);
        arrow.setImageTintList(ColorStateList.valueOf(0xff7d8894));
        LinearLayout row = row(icon, title, summary, arrow, new LinearLayout.LayoutParams(dp(20), dp(20)));
        row.setTag(tag);
        row.setOnClickListener(v -> action.run());
        row.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override public void onInitializeAccessibilityNodeInfo(View host, android.view.accessibility.AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(host, info);
                info.setClassName(android.widget.Button.class.getName());
            }
        });
        return row;
    }

    /** A row that shows or hides a view right below it. */
    void expands(int icon, String title, String summary, String tag, View hidden) {
        LinearLayout[] row = new LinearLayout[1];
        row[0] = (LinearLayout)entry(icon, title, summary, tag, () -> {
            boolean open = hidden.getVisibility() != View.VISIBLE;
            hidden.setVisibility(open ? View.VISIBLE : View.GONE);
            row[0].getChildAt(row[0].getChildCount() - 1).setRotation(open ? -90 : 90);
        });
        // The arrow points down, to where the view appears.
        row[0].getChildAt(row[0].getChildCount() - 1).setRotation(90);
        hidden.setVisibility(View.GONE);
        card.addView(hidden, new LinearLayout.LayoutParams(-1, -2));
    }

    /** A row that is turned on and off, by tapping it anywhere. */
    Switch toggle(int icon, String title, String summary, String tag, boolean checked) {
        Switch toggle = new Switch(activity);
        toggle.setTag(tag);
        toggle.setChecked(checked);
        toggle.setContentDescription(Texts.t(title));
        toggle.setMinHeight(dp(48));
        ColorStateList thumb = new ColorStateList(new int[][]{new int[]{android.R.attr.state_checked}, new int[]{}},
            new int[]{Theme.accent, 0xffb0b7c0});
        toggle.setThumbTintList(thumb);
        toggle.setTrackTintList(thumb.withAlpha(110));
        LinearLayout row = row(icon, title, summary, toggle, new LinearLayout.LayoutParams(-2, -2));
        row.setOnClickListener(v -> toggle.toggle());
        // The switch itself is what a screen reader should find.
        row.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return toggle;
    }

    /** A view of its own below the cards. */
    void add(View view) {
        LinearLayout.LayoutParams place = new LinearLayout.LayoutParams(-1, -2);
        place.bottomMargin = dp(6);
        content.addView(view, place);
    }

    private LinearLayout row(int icon, String title, String summary, View end, LinearLayout.LayoutParams endSize) {
        if (card.getChildCount() > 0) {
            View line = new View(activity);
            line.setBackgroundColor(LINE);
            LinearLayout.LayoutParams place = new LinearLayout.LayoutParams(-1, Math.max(1, dp(1)));
            place.setMarginStart(dp(62));
            card.addView(line, place);
        }
        LinearLayout row = new LinearLayout(activity);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(62));
        row.setPadding(dp(12), dp(9), dp(12), dp(9));
        row.setBackground(new RippleDrawable(ColorStateList.valueOf(0x24ffffff), null, new android.graphics.drawable.ColorDrawable(Color.WHITE)));

        FrameLayout badge = new FrameLayout(activity);
        badge.setBackground(TubeDialog.shape(activity, Theme.iconBack, Color.TRANSPARENT, 11));
        ImageView picture = new ImageView(activity);
        picture.setImageResource(icon);
        picture.setImageTintList(ColorStateList.valueOf(Theme.icon));
        badge.addView(picture, new FrameLayout.LayoutParams(dp(21), dp(21), Gravity.CENTER));
        row.addView(badge, new LinearLayout.LayoutParams(dp(38), dp(38)));

        LinearLayout words = new LinearLayout(activity);
        words.setOrientation(LinearLayout.VERTICAL);
        TextView name = new TextView(activity);
        name.setText(Texts.t(title));
        name.setTextColor(Color.WHITE);
        name.setTextSize(16);
        words.addView(name);
        if (summary != null) {
            TextView more = new TextView(activity);
            more.setText(Texts.t(summary));
            more.setTextColor(MUTED);
            more.setTextSize(13);
            words.addView(more);
        }
        LinearLayout.LayoutParams middle = new LinearLayout.LayoutParams(0, -2, 1);
        middle.setMarginStart(dp(12));
        middle.setMarginEnd(dp(8));
        row.addView(words, middle);
        row.addView(end, endSize);
        card.addView(row, new LinearLayout.LayoutParams(-1, -2));
        return row;
    }
}
