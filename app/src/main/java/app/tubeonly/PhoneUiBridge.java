package app.tubeonly;

import android.net.Uri;
import org.json.JSONException;
import org.json.JSONObject;
import org.mozilla.geckoview.WebExtension;

/** Tells YouTube's page about the choices made in the app: colors, words, volume and the update dot. */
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
        sendSleepTimer();
        sendUpdate();
        if (app.sleepTimer.volume() < 1) sendVolume();
    }

    @Override public void onPortMessage(Object message, WebExtension.Port from) {
        if (from != port || !(message instanceof JSONObject state)) return;
        if (state.has("language") && Texts.youTubeUses(app, state.optString("language"))) app.languageChanged();
    }

    @Override public void onDisconnect(WebExtension.Port from) {
        if (from == port) port = null;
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

    void sendTexts() { send("texts", "texts", Texts.page()); }
    void sendAnimations() { send("animations", "enabled", app.animations()); }
    void sendTheme() { send("theme", "black", Theme.black(), "accent", Theme.pageAccent()); }
    void sendSleepTimer() { send("sleepTimer", "active", app.sleepTimer.active()); }
    /** The sleep timer makes the page's players quieter, or as loud as they were. */
    void sendVolume() { send("volume", "level", app.sleepTimer.volume()); }
    /** A dot on the way to OnlyTube settings, for a new version found while the app was in use. */
    void sendUpdate() {
        MainActivity phone = app.activity.get();
        send("update", "available", phone != null && phone.updates != null && phone.updates.waiting() != null);
    }
}
