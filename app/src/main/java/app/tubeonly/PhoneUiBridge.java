package app.tubeonly;

import android.net.Uri;
import org.json.JSONException;
import org.json.JSONObject;
import org.mozilla.geckoview.WebExtension;

/** Tells YouTube's page about the choices made in the app: colors, words, volume and the update dot. */
final class PhoneUiBridge implements WebExtension.MessageDelegate, WebExtension.PortDelegate {
    private final TubeApp app;
    private WebExtension.Port port;
    private boolean videoSounds;
    private int unheard;
    private final Runnable checkHeard = this::checkHeard;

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
        unheard = 0;
        incoming.setDelegate(this);
        sendTexts();
        sendAnimations();
        sendTheme();
        sendUpdate();
        MainActivity phone = app.activity.get();
        if (phone != null && phone.isInPictureInPictureMode()) sendPictureInPicture(true);
        if (app.sleepTimer.volume() < 1) sendVolume();
    }

    @Override public void onPortMessage(Object message, WebExtension.Port from) {
        if (from != port || !(message instanceof JSONObject state)) return;
        if (state.has("language") && Texts.youTubeUses(app, state.optString("language"))) app.languageChanged();
        if (state.has("video")) showsVideo(state.optJSONObject("video"));
        if (state.has("smallVideo")) smallVideo(state.optString("smallVideo"));
    }

    private void showsVideo(JSONObject video) {
        boolean sounds = video != null && !video.optBoolean("silent");
        if (sounds != videoSounds) {
            videoSounds = sounds;
            app.ui.removeCallbacks(checkHeard);
            if (sounds) app.ui.postDelayed(checkHeard, 1_500L);
        }
        MainActivity phone = app.activity.get();
        if (phone != null) phone.pictureInPicture.showsVideo(video);
    }

    /** The page plays a video with sound. If the browser did not tell the app, the page starts it again. */
    private void checkHeard() {
        if (app.playing) unheard = 0;
        if (!videoSounds || app.playing || app.closing || unheard >= 5) return;
        if (unheard++ == 0) EventLog.add("Player", "the browser did not say that the video plays");
        send("unheard", "asked", unheard);
        app.ui.postDelayed(checkHeard, 2_000L);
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
    void sendSleepTimer() { send("sleepTimer", "active", app.sleepTimer.active(), "left", app.sleepTimer.left(),
        "label", app.sleepTimer.endOfVideo() ? Texts.t("End of this video") : ""); }
    /** The page shows nothing but its video in the small window. */
    void sendPictureInPicture(boolean on) { send("pip", "enabled", on); }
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
