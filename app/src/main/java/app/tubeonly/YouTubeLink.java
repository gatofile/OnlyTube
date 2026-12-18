package app.tubeonly;

import java.net.URI;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Only URLs on the declared YouTube domains may enter the browser through external intents. */
final class YouTubeLink {
    private static final Pattern TEXT_LINK = Pattern.compile("https?://[^\\s<>\"']+", Pattern.CASE_INSENSITIVE);
    private static final Pattern SHORT_PATH = Pattern.compile("/([A-Za-z0-9_-]{11})/?");

    static String normalize(String value) {
        if (value == null || value.length() > 8192) return null;
        try {
            URI uri = new URI(value.trim());
            String scheme = uri.getScheme(), host = uri.getHost();
            if (scheme == null || host == null || uri.getRawUserInfo() != null || uri.getPort() != -1) return null;
            if (!"https".equalsIgnoreCase(scheme) && !"http".equalsIgnoreCase(scheme)) return null;
            host = host.toLowerCase(Locale.ROOT);
            String path = uri.getRawPath(), query = uri.getRawQuery(), fragment = uri.getRawFragment();
            if (path == null || path.isEmpty()) path = "/";
            if (path.startsWith("//")) return null;
            String result;
            if ("youtu.be".equals(host)) {
                Matcher match = SHORT_PATH.matcher(path);
                if (!match.matches()) return null;
                result = "https://m.youtube.com/watch?v=" + match.group(1);
                if (query != null && !query.isEmpty()) result += "&" + query;
            } else if ("youtube.com".equals(host) || "www.youtube.com".equals(host) || "m.youtube.com".equals(host)) {
                result = "https://m.youtube.com" + path;
                if (query != null) result += "?" + query;
            } else return null;
            return fragment == null ? result : result + "#" + fragment;
        } catch (Exception malformed) {
            return null;
        }
    }

    /** Android's text share target accepts a URL or a message containing one. */
    static String fromSharedText(CharSequence text) {
        if (text == null) return null;
        String direct = normalize(text.toString());
        if (direct != null) return direct;
        Matcher links = TEXT_LINK.matcher(text);
        while (links.find()) {
            String result = normalize(links.group().replaceFirst("[)\\]}.!,;]+$", ""));
            if (result != null) return result;
        }
        return null;
    }
}
