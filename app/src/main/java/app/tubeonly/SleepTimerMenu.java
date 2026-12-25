package app.tubeonly;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Color;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.NumberPicker;
import android.widget.ScrollView;
import android.widget.TextView;

/** Two wheels for the time, a button for the end of the video, and what the timer is doing now. */
final class SleepTimerMenu {
    private SleepTimerMenu() {}

    static AlertDialog show(Activity activity, TubeApp app) {
        SleepTimer timer = app.sleepTimer;
        LinearLayout content = new LinearLayout(activity);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(activity, 20), dp(activity, 4), dp(activity, 20), dp(activity, 8));
        TextView status = new TextView(activity);
        status.setTag("onlytube-sleep-status");
        status.setTextColor(Theme.BODY);
        status.setTextSize(15);
        status.setGravity(Gravity.CENTER);
        content.addView(status, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout wheels = new LinearLayout(activity);
        wheels.setGravity(Gravity.CENTER);
        // A time reads hours first, also in languages that run from right to left.
        wheels.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        NumberPicker hours = wheel(activity, wheels, "Hours", 24);
        NumberPicker minutes = wheel(activity, wheels, "Minutes", 59);
        content.addView(wheels, new LinearLayout.LayoutParams(-1, -2));
        int last = app.sleepMinutes();
        hours.setValue(last / 60);
        minutes.setValue(last % 60);

        AlertDialog[] dialog = new AlertDialog[1];
        Button start = button(activity, content, "Start timer", true);
        start.setTag("onlytube-sleep-start");
        // A whole day is the most, and no time at all is not a timer.
        Runnable fit = () -> {
            if (hours.getValue() == 24 && minutes.getValue() > 0) minutes.setValue(0);
            boolean offered = SleepTimer.offered(hours.getValue() * 60 + minutes.getValue());
            start.setEnabled(offered);
            start.setAlpha(offered ? 1f : .45f);
        };
        hours.setOnValueChangedListener((wheel, old, now) -> fit.run());
        minutes.setOnValueChangedListener((wheel, old, now) -> fit.run());
        fit.run();
        start.setOnClickListener(v -> {
            // A number that is still being typed counts too.
            hours.clearFocus();
            minutes.clearFocus();
            fit.run();
            int chosen = hours.getValue() * 60 + minutes.getValue();
            if (!SleepTimer.offered(chosen)) return;
            timer.startMinutes(chosen);
            dialog[0].dismiss();
        });
        Button end = button(activity, content, "End of this video", false);
        end.setTag("onlytube-sleep-end");
        end.setOnClickListener(v -> { timer.startEndOfVideo(); dialog[0].dismiss(); });
        // Without a video there is no end to wait for.
        end.setVisibility(app.media != null ? View.VISIBLE : View.GONE);
        Button off = button(activity, content, "Turn off timer", false);
        off.setTag("onlytube-sleep-off");
        off.setOnClickListener(v -> { timer.cancel(); dialog[0].dismiss(); });

        Runnable tell = new Runnable() {
            @Override public void run() {
                off.setVisibility(timer.active() ? View.VISIBLE : View.GONE);
                String text = Texts.t(timer.endOfVideo() ? "Stops at the end of this video" : "The sound fades out at the end.");
                if (timer.left() > 0) {
                    long seconds = (timer.left() + 999) / 1000;
                    text = Texts.t("Stops in %s", seconds < 60 ? String.format(java.util.Locale.ROOT, "0:%02d", seconds)
                        : Texts.duration((int)((seconds + 59) / 60)));
                }
                if (!text.contentEquals(status.getText())) status.setText(text);
                status.postDelayed(this, 1_000L);
            }
        };
        ScrollView scroll = new ScrollView(activity);
        scroll.addView(content);
        scroll.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View view) { tell.run(); }
            @Override public void onViewDetachedFromWindow(View view) { status.removeCallbacks(tell); }
        });
        dialog[0] = new TubeDialog.Builder(activity).setTitle("Sleep timer").setView(scroll).setNegativeButton("Close", null).create();
        dialog[0].show();
        return dialog[0];
    }

    private static int dp(Activity activity, int value) { return TubeDialog.dp(activity, value); }

    private static NumberPicker wheel(Activity activity, LinearLayout row, String name, int most) {
        LinearLayout column = new LinearLayout(activity);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setGravity(Gravity.CENTER_HORIZONTAL);
        TextView label = new TextView(activity);
        label.setText(Texts.t(name));
        label.setTextColor(0xffaeb9c4);
        label.setTextSize(13);
        column.addView(label, new LinearLayout.LayoutParams(-2, -2));
        NumberPicker wheel = new NumberPicker(activity);
        wheel.setMinValue(0);
        wheel.setMaxValue(most);
        wheel.setWrapSelectorWheel(true);
        wheel.setContentDescription(Texts.t(name));
        if (android.os.Build.VERSION.SDK_INT >= 29) wheel.setTextColor(Color.WHITE);
        column.addView(wheel, new LinearLayout.LayoutParams(dp(activity, 96), -2));
        row.addView(column, new LinearLayout.LayoutParams(-2, -2));
        return wheel;
    }

    private static Button button(Activity activity, LinearLayout content, String text, boolean primary) {
        Button button = new Button(activity);
        button.setText(Texts.t(text));
        button.setAllCaps(false);
        button.setMinHeight(dp(activity, 48));
        TubeDialog.button(button, primary);
        LinearLayout.LayoutParams place = new LinearLayout.LayoutParams(-1, -2);
        place.topMargin = dp(activity, 8);
        content.addView(button, place);
        return button;
    }
}
