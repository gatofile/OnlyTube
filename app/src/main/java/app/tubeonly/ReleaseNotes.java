package app.tubeonly;

import org.json.JSONArray;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.List;

/** What a published version added, as written on its GitHub release and saved in assets/whats-new.json. */
record ReleaseNotes(String version, boolean beta, String date, String text) {
    static List<ReleaseNotes> parse(String response) throws org.json.JSONException {
        JSONArray releases = new JSONArray(response);
        List<ReleaseNotes> found = new ArrayList<>();
        for (int i=0; i<releases.length(); i++) {
            JSONObject release=releases.optJSONObject(i);
            if (release==null || release.optBoolean("draft",true)) continue;
            String tag=release.optString("tag_name");
            if (!tag.startsWith("v") || !UpdateInfo.validVersionName(tag.substring(1))) continue;
            String text=release.isNull("body") ? "" : release.optString("body").replace("\r\n","\n").trim();
            String published=release.optString("published_at");
            found.add(new ReleaseNotes(tag.substring(1),release.optBoolean("prerelease"),
                published.matches("\\d{4}-\\d{2}-\\d{2}T.*") ? published.substring(0,10) : "",
                text.isEmpty() ? "No notes for this version." : text));
        }
        return found;
    }

    /** Versions published after this one, then the saved ones, which stay when their release is deleted. */
    static List<ReleaseNotes> merged(List<ReleaseNotes> saved, List<ReleaseNotes> published) {
        if (published==null) return saved;
        java.util.Set<String> known=new java.util.HashSet<>();
        for (ReleaseNotes release:saved) known.add(release.version());
        List<ReleaseNotes> all=new ArrayList<>();
        for (ReleaseNotes release:published) if (known.add(release.version())) all.add(release);
        all.addAll(saved);
        return all;
    }

    /** Either the betas or the stable versions. */
    static List<ReleaseNotes> only(List<ReleaseNotes> all, boolean betas) {
        List<ReleaseNotes> shown=new ArrayList<>();
        for (ReleaseNotes release:all) if (release.beta()==betas) shown.add(release);
        return shown;
    }
}
