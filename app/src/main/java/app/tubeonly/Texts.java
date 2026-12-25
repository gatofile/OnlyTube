package app.tubeonly;

import android.content.Context;
import android.content.SharedPreferences;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.json.JSONException;
import org.json.JSONObject;

/** What OnlyTube says, in the language of YouTube or the one chosen in the settings. The code holds the English. */
final class Texts {
    static final String SAME_AS_YOUTUBE = "youtube";
    /** The languages OnlyTube has texts in. YouTube has more, and those get English. */
    static final List<String> CODES = List.of(
        "en", "id", "cs", "da", "de", "es", "es-419", "fil",
        "fr", "it", "hu", "nl", "nb", "pl", "pt-BR", "pt",
        "ro", "fi", "sv", "vi", "tr", "el", "ru", "uk",
        "he", "ar", "hi", "th", "ja", "zh-CN", "zh-TW", "ko");
    /** Every language under its own name, so that it can always be found again. */
    static final List<String> NAMES = List.of(
        "English", "Bahasa Indonesia", "Čeština", "Dansk", "Deutsch", "Español (España)", "Español (Latinoamérica)", "Filipino",
        "Français", "Italiano", "Magyar", "Nederlands", "Norsk", "Polski", "Português (Brasil)", "Português (Portugal)",
        "Română", "Suomi", "Svenska", "Tiếng Việt", "Türkçe", "Ελληνικά", "Русский", "Українська",
        "עברית", "العربية", "हिन्दी", "ไทย", "日本語", "简体中文", "繁體中文", "한국어");
    private static volatile String code = "en";
    private static volatile Map<String, String> texts = Map.of();
    private static volatile JSONObject page = new JSONObject();

    private Texts() {}

    static String t(String english) {
        return english == null ? null : texts.getOrDefault(english, english);
    }

    static CharSequence t(CharSequence english) {
        return english instanceof String ? t((String)english) : english;
    }

    static String t(String english, Object... parts) {
        return String.format(Locale.ROOT, t(english), parts);
    }

    /** The texts that OnlyTube adds to YouTube's page; empty in English. */
    static JSONObject page() { return page; }

    static String code() { return code; }

    static Locale locale() {
        return "en".equals(code) || code.equals(match(Locale.getDefault().toLanguageTag())) ? Locale.getDefault() : Locale.forLanguageTag(code);
    }

    /** Whether the words run from right to left, whatever the phone itself does. */
    static boolean rightToLeft() { return "ar".equals(code) || "he".equals(code); }

    /** A length of time such as "1 h 19 min". */
    static String duration(int minutes) {
        String hours = minutes >= 60 ? t("%s h", minutes / 60) : "", rest = minutes % 60 > 0 ? t("%s min", minutes % 60) : "";
        return (hours + " " + rest).trim();
    }

    /** The one of CODES that a language tag such as "pt-BR" or "zh-Hant-HK" stands for; English when there is none. */
    static String match(String tag) {
        List<String> parts = Arrays.asList(tag.replace('_', '-').toUpperCase(Locale.ROOT).split("-"));
        String language = parts.get(0).toLowerCase(Locale.ROOT);
        switch (language) {
            // Android still uses some of the old names.
            case "iw": language = "he"; break;
            case "in": language = "id"; break;
            case "tl": language = "fil"; break;
            case "no": case "nn": language = "nb"; break;
            case "es": if (parts.size() > 1 && parts.lastIndexOf("ES") == 0) language = "es-419"; break;
            case "pt": if (parts.contains("BR")) language = "pt-BR"; break;
            case "zh":
                boolean traditional = parts.contains("HANT") || !parts.contains("HANS") &&
                    (parts.contains("TW") || parts.contains("HK") || parts.contains("MO"));
                language = traditional ? "zh-TW" : "zh-CN";
                break;
            default:
        }
        return CODES.contains(language) ? language : "en";
    }

    private static SharedPreferences saved(Context context) {
        return context.getSharedPreferences("onlytube", Context.MODE_PRIVATE);
    }

    static String chosen(Context context) {
        return saved(context).getString("language", SAME_AS_YOUTUBE);
    }

    /** Each of these answers whether the language on screen changed. */
    static boolean choose(Context context, String language) {
        saved(context).edit().putString("language", language).apply();
        return load(context);
    }

    static boolean youTubeUses(Context context, String language) {
        if (!language.matches("[A-Za-z]{2,3}(?:[-_][A-Za-z0-9]{2,8})*") || language.equals(saved(context).getString("youtube_language", null))) return false;
        saved(context).edit().putString("youtube_language", language).apply();
        return load(context);
    }

    static boolean load(Context context) {
        String wanted = chosen(context);
        // Until YouTube's page has opened once, the phone's language is the best guess.
        if (SAME_AS_YOUTUBE.equals(wanted)) wanted = saved(context).getString("youtube_language", Locale.getDefault().toLanguageTag());
        wanted = match(wanted);
        if (wanted.equals(code)) return false;
        Map<String, String> app = new HashMap<>();
        JSONObject forPage = new JSONObject();
        if (!"en".equals(wanted)) try {
            // One file for each language, so that only the one in use is read.
            JSONObject all = new JSONObject(read(context, wanted));
            for (String part : Arrays.asList("app", "page")) {
                JSONObject entries = all.getJSONObject(part);
                for (Iterator<String> names = entries.keys(); names.hasNext();) {
                    String english = names.next(), translated = entries.getString(english);
                    app.put(english, translated);
                    if ("page".equals(part)) forPage.put(english, translated);
                }
            }
        } catch (IOException | JSONException error) {
            EventLog.w("OnlyTube", "Cannot read the translations", error);
            return false;
        }
        code = wanted;
        texts = app;
        page = forPage;
        return true;
    }

    private static String read(Context context, String language) throws IOException {
        try (InputStream input = context.getAssets().open("languages/" + language + ".json"); ByteArrayOutputStream bytes = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192];
            for (int count; (count = input.read(buffer)) != -1;) bytes.write(buffer, 0, count);
            return bytes.toString("UTF-8");
        }
    }
}
