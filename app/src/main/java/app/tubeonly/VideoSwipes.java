package app.tubeonly;

import android.content.res.ColorStateList;
import android.media.AudioManager;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

/** Holds the page. On a video that fills the screen, a finger up or down the left side changes the brightness, and the right side the volume. */
final class VideoSwipes extends FrameLayout {
    private static final int NONE = 0, WATCHING = 1, BRIGHTNESS = 2, VOLUME = 3;
    private static final long LONG_PRESS = 350L, SHOWN = 700L;
    private final MainActivity activity;
    private final AudioManager audio;
    private final int slop;
    private boolean fullscreen, onVideo;
    private int state = NONE;
    private float downX, downY, startY, startLevel, level;
    private long downAt;
    private LinearLayout sign;
    private ImageView picture;
    private ProgressBar bar;
    private TextView number;
    private final Runnable hide = () -> { if (sign != null) sign.animate().alpha(0).setDuration(150).withEndAction(() -> sign.setVisibility(GONE)); };

    VideoSwipes(MainActivity activity) {
        super(activity);
        this.activity = activity;
        audio = activity.getSystemService(AudioManager.class);
        slop = ViewConfiguration.get(activity).getScaledTouchSlop() * 2;
    }

    void fullscreen(boolean on) {
        fullscreen = on;
        state = NONE;
        if (on) return;
        // The rest of the app has the brightness of the phone.
        setBrightness(WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE);
        removeCallbacks(hide);
        if (sign != null) sign.setVisibility(GONE);
    }

    /** The page says whether the finger that has just come down is on the video, and not on a menu above it. */
    void touchesVideo(boolean video) { onVideo = video; }

    /** The page says that the video no longer fills the screen, which it also does on a phone on its side without fullscreen. */
    void over() { if (!fullscreen) fullscreen(false); }

    @Override public boolean dispatchTouchEvent(MotionEvent event) {
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            onVideo = false;
            downX = event.getX();
            downY = event.getY();
            downAt = event.getEventTime();
            float edge = dp(40), side = downX / Math.max(1, getWidth());
            // Android's own swipes begin at the edges, and the middle belongs to YouTube.
            state = (fullscreen || getWidth() > getHeight()) && activity.app.video.on(VideoChoices.SWIPES) && !activity.isInPictureInPictureMode() &&
                downY > edge && downY < getHeight() - edge && (side < .35f || side > .65f) ? WATCHING : NONE;
        } else if (action == MotionEvent.ACTION_POINTER_DOWN && state == WATCHING) state = NONE;
        else if (action == MotionEvent.ACTION_MOVE && state == WATCHING) {
            float x = Math.abs(event.getX() - downX), y = Math.abs(event.getY() - downY);
            // Resting on the video plays it faster, and sideways is YouTube's.
            if (x > slop && x > y || y < slop && event.getEventTime() - downAt > LONG_PRESS) state = NONE;
            else if (y >= slop && y > x * 1.5f && onVideo) begin(event);
        }
        if (state != BRIGHTNESS && state != VOLUME) return super.dispatchTouchEvent(event);
        if (action == MotionEvent.ACTION_MOVE) move(event.getY());
        else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            state = NONE;
            postDelayed(hide, SHOWN);
        }
        return true;
    }

    private void begin(MotionEvent event) {
        // The page must not take the rest for a tap.
        MotionEvent cancel = MotionEvent.obtain(event.getDownTime(), SystemClock.uptimeMillis(), MotionEvent.ACTION_CANCEL, event.getX(), event.getY(), 0);
        cancel.setSource(event.getSource());
        super.dispatchTouchEvent(cancel);
        cancel.recycle();
        state = downX < getWidth() / 2f ? BRIGHTNESS : VOLUME;
        startY = event.getY();
        level = startLevel = state == BRIGHTNESS ? brightness() : (float)audio.getStreamVolume(AudioManager.STREAM_MUSIC) / loudest();
    }

    private void move(float y) {
        level = Math.max(0, Math.min(1, startLevel + (startY - y) / (getHeight() * .7f)));
        if (state == BRIGHTNESS) setBrightness(Math.max(.01f, level));
        else {
            int wanted = Math.round(level * loudest());
            try { if (wanted != audio.getStreamVolume(AudioManager.STREAM_MUSIC)) audio.setStreamVolume(AudioManager.STREAM_MUSIC, wanted, 0); }
            catch (SecurityException refused) { EventLog.w("OnlyTube", "Android did not let the volume change", refused); }
        }
        show();
    }

    private int loudest() { return Math.max(1, audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)); }

    float brightness() {
        float own = activity.getWindow().getAttributes().screenBrightness;
        if (own >= 0) return own;
        return Math.max(0, Math.min(1, Settings.System.getInt(activity.getContentResolver(), Settings.System.SCREEN_BRIGHTNESS, 128) / 255f));
    }
    private void setBrightness(float value) {
        WindowManager.LayoutParams window = activity.getWindow().getAttributes();
        if (window.screenBrightness == value) return;
        window.screenBrightness = value;
        activity.getWindow().setAttributes(window);
    }

    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }

    private void show() {
        if (sign == null) {
            sign = new LinearLayout(activity);
            sign.setGravity(Gravity.CENTER_VERTICAL);
            sign.setPadding(dp(14), dp(8), dp(14), dp(8));
            sign.setBackground(TubeDialog.shape(activity, 0xb3000000, 0, 22));
            sign.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
            sign.setLayoutDirection(LAYOUT_DIRECTION_LTR);
            picture = new ImageView(activity);
            sign.addView(picture, new LinearLayout.LayoutParams(dp(22), dp(22)));
            bar = new ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal);
            bar.setMax(100);
            bar.setProgressBackgroundTintList(ColorStateList.valueOf(0x66ffffff));
            LinearLayout.LayoutParams middle = new LinearLayout.LayoutParams(dp(130), dp(16));
            middle.setMarginStart(dp(12));
            middle.setMarginEnd(dp(10));
            sign.addView(bar, middle);
            number = new TextView(activity);
            number.setTextColor(0xffffffff);
            number.setTextSize(14);
            number.setGravity(Gravity.END);
            sign.addView(number, new LinearLayout.LayoutParams(dp(42), -2));
            LayoutParams place = new LayoutParams(-2, -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
            place.topMargin = dp(28);
            addView(sign, place);
        }
        removeCallbacks(hide);
        sign.animate().cancel();
        sign.setAlpha(1);
        sign.setVisibility(VISIBLE);
        int percent = Math.round(level * 100);
        picture.setImageResource(state == BRIGHTNESS ? R.drawable.ic_player_brightness : R.drawable.ic_player_volume);
        bar.setProgressTintList(ColorStateList.valueOf(Theme.accent));
        bar.setProgress(percent);
        number.setText(percent + "%");
    }
}
