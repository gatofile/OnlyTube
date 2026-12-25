package app.tubeonly;

import org.json.JSONArray;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;

/** Only discover public prereleases that actually publish updater metadata.
 * Asset URLs from the API are not trusted; the caller builds the repo URL. */
final class BetaReleaseIndex {
    static List<String> tags(String response) throws org.json.JSONException {
        JSONArray releases = new JSONArray(response);
        LinkedHashSet<String> tags = new LinkedHashSet<>();
        for (int i=0; i<Math.min(releases.length(),30); i++) {
            JSONObject release=releases.optJSONObject(i);
            if (release==null || release.optBoolean("draft",true) || !release.optBoolean("prerelease")) continue;
            String tag=release.optString("tag_name");
            if (!tag.startsWith("v") || !UpdateInfo.validVersionName(tag.substring(1)) || tag.length()>80) continue;
            JSONArray assets=release.optJSONArray("assets");
            if (assets==null) continue;
            for (int j=0; j<assets.length(); j++) {
                JSONObject asset=assets.optJSONObject(j);
                if (asset!=null && "update.json".equals(asset.optString("name")) &&
                    "uploaded".equals(asset.optString("state"))) { tags.add(tag); break; }
            }
        }
        return new ArrayList<>(tags);
    }
    private BetaReleaseIndex() {}
}
