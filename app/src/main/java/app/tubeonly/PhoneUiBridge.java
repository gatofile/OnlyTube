package app.tubeonly;

import android.net.Uri;
import org.json.JSONException;
import org.json.JSONObject;
import org.mozilla.geckoview.WebExtension;

/** Tells YouTube's page about the choices made in the app: colors, words, videos, volume and the update dot. */
final class PhoneUiBridge implements WebExtension.MessageDelegate, WebExtension.PortDelegate {
    private final TubeApp app;
    private WebExtension.Port port;

    PhoneUiBridge(TubeApp app) { this.app = app; }

    @Override public void onConnect(WebExtension.Port incoming) {
        WebExtension.MessageSender sender = incoming.sender;
        Uri uri = Uri.parse(sender.url == null ? "" : sender.url);
        if (sender.session != app.session || !sender.isTopLevel() ||
                !"https".equals(uri.getScheme()) || !"m.youtube.com".equals(uri.getHost())) {
            incoming.disconnect();
            return;
        }
        port = incoming;
        incoming.setDelegate(this);
        sendTexts();
        sendAnimations();
        sendTheme();
        sendChoices();
        sendUpdate();
        MainActivity phone = app.activity.get();
        if (phone != null && phone.isInPictureInPictureMode()) sendPictureInPicture(true);
        if (app.sleepTimer.volume() < 1) sendVolume();
        if (away) sendAway();
    }

    @Override public void onPortMessage(Object message, WebExtension.Port from) {
        if (from != port || !(message instanceof JSONObject state)) return;
        if (state.has("language") && Texts.youTubeUses(app, state.optString("language"))) app.languageChanged();
        if (state.has("video")) showsVideo(state.optJSONObject("video"));
        if (state.has("speed")) app.video.saveSpeed(state.optDouble("speed", 1));
        if (state.has("audio")) app.video.turn(VideoChoices.AUDIO, state.optBoolean("audio"));
        if (state.has("swipe")) {
            MainActivity phone = app.activity.get();
            if (phone != null) phone.root.touchesVideo(state.optBoolean("swipe"));
        }
        if (state.has("swipesOver")) {
            MainActivity phone = app.activity.get();
            if (phone != null) phone.root.over();
        }
        JSONObject titles = state.optJSONObject("titles");
        if (titles != null) app.showOriginalTitle(titles.optString("was"), titles.optString("now"));
        if (state.has("back")) app.ui.removeCallbacks(goBack);
        if (state.has("smallVideo")) smallVideo(state.optString("smallVideo"));
    }

    private void showsVideo(JSONObject video) {
        MainActivity phone = app.activity.get();
        if (phone != null) phone.pictureInPicture.showsVideo(video);
    }

    /** What the page sees of the video in the small window; also for the log in a problem report. */
    private void smallVideo(String happened) {
        MainActivity phone = app.activity.get();
        if (phone == null || !phone.isInPictureInPictureMode()) return;
        if ("resumed".equals(happened)) EventLog.add("Picture-in-picture", "the video had stopped and plays again");
        else if ("stuck".equals(happened)) {
            EventLog.w("OnlyTube", "The picture stood still in picture-in-picture");
            phone.wakePicture();
        } else if ("moving".equals(happened)) EventLog.add("Picture-in-picture", "the picture moves");
    }

    @Override public void onDisconnect(WebExtension.Port from) {
        if (from != port) return;
        port = null;
        showsVideo(null);
    }

    /** A page that is still loading gets everything on connecting, so a failed send is not a loss. */
    private void send(String type, String name, Object value, Object... more) {
        if (port == null) return;
        try {
            JSONObject message = new JSONObject().put("type", type).put(name, value);
            for (int i = 0; i < more.length; i += 2) message.put((String)more[i], more[i + 1]);
            port.postMessage(message);
        } catch (JSONException | RuntimeException closed) {
            // The next page that connects gets it.
        }
    }

    void sendTexts() { send("texts", "texts", Texts.page()); sendSleepTimer(); }
    void sendAnimations() { send("animations", "enabled", app.animations()); }
    void sendTheme() { send("theme", "black", Theme.black(), "accent", Theme.pageAccent()); }
    /** What videos and lists look like, with the quality for the connection there is now. */
    void sendChoices() {
        VideoChoices video = app.video;
        send("choices", "hideShorts", video.on(VideoChoices.HIDE_SHORTS), "quality", video.level(app.onMobileData()),
            "remember", video.on(VideoChoices.SPEED), "speed", video.on(VideoChoices.SPEED) ? video.speed() : 0,
            "dislikes", video.on(VideoChoices.DISLIKES), "swipe", video.on(VideoChoices.SWIPES), "audio", video.on(VideoChoices.AUDIO),
            "mini", video.on(VideoChoices.MINI), "miniLeft", video.on(VideoChoices.MINI_LEFT),
            "originalTitles", video.on(VideoChoices.ORIGINAL_TITLES), "skip", video.skip(), "hold", video.on(VideoChoices.HOLD));
    }
    void sendSleepTimer() { send("sleepTimer", "active", app.sleepTimer.active(), "left", app.sleepTimer.left(),
        "label", app.sleepTimer.endOfVideo() ? Texts.t("End of this video") : ""); }
    /** Closes the video like a swipe down does. The page answers first, and without an answer it goes one page back. */
    private final Runnable goBack = this::goBack;
    private void goBack() { app.session.goBack(); }
    void closeVideo() {
        app.ui.removeCallbacks(goBack);
        if (port == null) { goBack.run(); return; }
        send("back", "asked", true);
        app.ui.postDelayed(goBack, 1_000);
    }
    /** The page shows nothing but its video in the small window. */
    void sendPictureInPicture(boolean on) { send("pip", "enabled", on); }
    /** Nobody sees the video: the screen is off, or another app is in front. Only the sound matters then, so the page asks for
     * a smaller picture, which the phone does not have to download and unpack in full. Not at once: many come right back. */
    private static final long AWAY_MS = 30_000;
    private boolean away;
    private final Runnable goAway = () -> { away = true; sendAway(); };
    boolean away() { return away; }
    void seen(boolean seen) {
        app.ui.removeCallbacks(goAway);
        if (!seen) { if (!away) app.ui.postDelayed(goAway, AWAY_MS); return; }
        if (!away) return;
        away = false;
        sendAway();
    }
    private void sendAway() { send("away", "enabled", away); }
    /** The next pause is meant. */
    void sendRest() { send("rest", "asked", true); }
    /** The sleep timer makes the page's players quieter, or as loud as they were. */
    void sendVolume() { send("volume", "level", app.sleepTimer.volume()); }
    /** A dot on the way to OnlyTube settings, for a new version found while the app was in use. */
    void sendUpdate() {
        MainActivity phone = app.activity.get();
        send("update", "available", phone != null && phone.updates != null && phone.updates.waiting() != null);
    }
}
