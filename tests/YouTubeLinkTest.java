package app.tubeonly;

public final class YouTubeLinkTest {
    private static int cases;
    private static void expect(String input, String expected) {
        cases++;
        String actual = YouTubeLink.normalize(input);
        if (!java.util.Objects.equals(actual, expected)) throw new AssertionError(input + " -> " + actual + " expected " + expected);
    }
    private static void signIn(String host, boolean expected) {
        cases++;
        if (YouTubeLink.signIn(host) != expected) throw new AssertionError(host + " must " + (expected ? "" : "not ") + "be a sign-in page");
    }
    public static void main(String[] args) {
        for (String host : new String[]{"accounts.google.com", "accounts.google.pt", "accounts.google.de", "accounts.google.co.uk", "accounts.google.com.br"})
            signIn(host, true);
        for (String host : new String[]{null, "", "accounts.google.", "accounts.google.evil", "accounts.google.com.evil.com", "accounts.google.co", "google.com", "xaccounts.google.com"})
            signIn(host, false);
        expect("https://www.youtube.com/watch?v=dQw4w9WgXcQ&t=30s", "https://m.youtube.com/watch?v=dQw4w9WgXcQ&t=30s");
        expect("https://youtu.be/dQw4w9WgXcQ?si=abc&t=5", "https://m.youtube.com/watch?v=dQw4w9WgXcQ&si=abc&t=5");
        expect("http://youtube.com/shorts/dQw4w9WgXcQ", "https://m.youtube.com/shorts/dQw4w9WgXcQ");
        expect("https://m.youtube.com/live/dQw4w9WgXcQ", "https://m.youtube.com/live/dQw4w9WgXcQ");
        expect("https://youtube.com/playlist?list=PLabc%2Fdef#x", "https://m.youtube.com/playlist?list=PLabc%2Fdef#x");
        expect("https://www.youtube.com/@channel", "https://m.youtube.com/@channel");
        expect("https://YOUTUBE.COM", "https://m.youtube.com/");
        expect("https://youtu.be/too-short", null);
        expect("https://youtube.com.evil.example/watch?v=x", null);
        expect("https://youtube.com@evil.example/watch?v=x", null);
        expect("https://evil.example@youtube.com/watch?v=x", null);
        expect("https://youtube.com:8080/watch?v=x", null);
        expect("https://youtube.com//evil.example", null);
        expect("javascript:alert(1)", null);
        expect("file:///data/local/test", null);
        expect(null, null);
        cases++;
        if (!"https://m.youtube.com/watch?v=dQw4w9WgXcQ&t=5".equals(YouTubeLink.fromSharedText("Watch this! (https://youtu.be/dQw4w9WgXcQ?t=5)"))) throw new AssertionError("Shared text");
        cases++;
        if (YouTubeLink.fromSharedText("https://example.com") != null) throw new AssertionError("Non-YouTube share");
        System.out.println("PASS: " + cases + " incoming YouTube link cases");
    }
}
