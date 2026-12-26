package app.tubeonly;

import java.net.URI;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Only URLs on the declared YouTube domains may enter the browser through external intents. */
final class YouTubeLink {
    private static final Pattern TEXT_LINK = Pattern.compile("https?://[^\\s<>\"']+", Pattern.CASE_INSENSITIVE);
    private static final Pattern SHORT_PATH = Pattern.compile("/([A-Za-z0-9_-]{11})/?");

    /** Signing in also passes through Google's address of the country. */
    private static final java.util.Set<String> COUNTRIES = java.util.Set.of((
        "com ad ae al am as at az ba be bf bg bi bj bs bt by ca cat cd cf cg ch ci cl cm cn cv cz de dj dk dm dz ee es fi fm fr " +
        "ga ge gg gl gm gr gy hn hr ht hu ie im iq is it je jo kg ki kz la li lk lt lu lv md me mg mk ml mn mu mv mw ne nl no nr " +
        "nu pl pn ps pt ro rs ru rw sc se sh si sk sm sn so sr st td tg tl tm tn to tt vu ws " +
        "co.ao co.bw co.ck co.cr co.id co.il co.in co.jp co.ke co.kr co.ls co.ma co.mz co.nz co.th co.tz co.ug co.uk co.uz co.ve " +
        "co.vi co.za co.zm co.zw com.af com.ag com.ar com.au com.bd com.bh com.bn com.bo com.br com.bz com.co com.cu com.cy com.do " +
        "com.ec com.eg com.et com.fj com.gh com.gi com.gt com.hk com.jm com.kh com.kw com.lb com.ly com.mm com.mt com.mx com.my " +
        "com.na com.ng com.ni com.np com.om com.pa com.pe com.pg com.ph com.pk com.pr com.py com.qa com.sa com.sb com.sg com.sl " +
        "com.sv com.tj com.tr com.tw com.ua com.uy com.vc com.vn").split(" "));

    static boolean signIn(String host) {
        return host != null && host.startsWith("accounts.google.") && COUNTRIES.contains(host.substring("accounts.google.".length()));
    }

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
