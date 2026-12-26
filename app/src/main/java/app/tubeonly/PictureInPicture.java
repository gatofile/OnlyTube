package app.tubeonly;

import android.app.PictureInPictureParams;
import android.content.pm.PackageManager;
import android.graphics.Rect;
import android.os.Build;
import android.util.Rational;
import android.view.View;
import java.util.function.Supplier;
import org.json.JSONObject;

/** Keeps a playing video in a small window when the person leaves the app. Android adds the buttons of the media session. */
final class PictureInPicture {
    /** The widest and tallest shape that Android allows. */
    private static final double WIDEST = 2.39;
    private final MainActivity activity;
    private final Supplier<View> page;
    private final boolean offered;
    private boolean video;
    private Rational shape;
    private Rect place;

    PictureInPicture(MainActivity activity, Supplier<View> page) {
        this.activity = activity;
        this.page = page;
        offered = activity.getPackageManager().hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE);
    }

    /** What the page says: the size of the playing video and its place on the page, or null when nothing plays. */
    void showsVideo(JSONObject state) {
        int width = state == null ? 0 : state.optInt("width"), height = state == null ? 0 : state.optInt("height");
        video = width > 0 && height > 0;
        if (video) {
            shape = shape(width, height);
            int[] corner = new int[2];
            page.get().getLocationOnScreen(corner);
            place = new Rect(state.optInt("left"), state.optInt("top"), state.optInt("right"), state.optInt("bottom"));
            place.offset(corner[0], corner[1]);
        }
        activity.turnForVideo();
        if (!offered || activity.isDestroyed()) return;
        try { activity.setPictureInPictureParams(params()); }
        catch (IllegalStateException | IllegalArgumentException refused) { EventLog.w("OnlyTube", "Picture-in-picture was refused", refused); }
    }

    /** A video plays that goes on in the small window. */
    boolean holds() { return offered && video; }

    /** Taller than wide, as videos made with a phone are. */
    boolean upright() { return shape != null && shape.getNumerator() < shape.getDenominator(); }

    private static Rational shape(int width, int height) {
        double ratio = (double)width / height;
        if (ratio > WIDEST) return new Rational(238, 100);
        if (ratio < 1 / WIDEST) return new Rational(100, 238);
        return new Rational(width, height);
    }

    private PictureInPictureParams params() {
        PictureInPictureParams.Builder params = new PictureInPictureParams.Builder();
        if (shape != null) params.setAspectRatio(shape);
        if (place != null && !place.isEmpty()) params.setSourceRectHint(place);
        // From Android 12 on the system opens it by itself, also with a swipe.
        if (Build.VERSION.SDK_INT >= 31) params.setAutoEnterEnabled(video);
        return params.build();
    }

    /** Before Android 12 the app has to ask when the person goes to another app. */
    void leaving() { if (Build.VERSION.SDK_INT < 31) enter(); }

    /** False when no video plays, or the person turned it off in Android's settings. */
    boolean enter() {
        if (!offered || !video) return false;
        try { return activity.enterPictureInPictureMode(params()); }
        catch (IllegalStateException | IllegalArgumentException refused) { return false; }
    }
}
