package app.tubeonly;

import java.net.URI;

/** Validated public release metadata; never accepts downloads outside this app's repository. */
final class UpdateInfo {
    final long versionCode;
    final String versionName, apkUrl, sha256, notes;
    final boolean prerelease;
    private UpdateInfo(long code, String name, String url, String digest, boolean beta, String notes) {
        versionCode=code; versionName=name; apkUrl=url; sha256=digest; prerelease=beta; this.notes=notes;
    }

    static boolean validVersionName(String name) {
        return name != null && name.matches("[0-9]+\\.[0-9]+\\.[0-9]+(?:\\.[0-9]+)?(?:b[0-9]*)?(?:[-+][0-9A-Za-z.-]+)?");
    }

    UpdateInfo asPrerelease() { return new UpdateInfo(versionCode,versionName,apkUrl,sha256,true,notes); }

    /** Plain text about the version, shown before downloading; "" when a release has none. */
    UpdateInfo withNotes(String text) {
        String clean=text==null ? "" : text.replace("\r\n","\n").replaceAll("[\\p{Cntrl}&&[^\n]]"," ").trim();
        if (clean.length()>1500) clean=clean.substring(0,1500).trim()+"…";
        return new UpdateInfo(versionCode,versionName,apkUrl,sha256,prerelease,clean);
    }

    private static boolean validDigest(String digest) { return digest!=null && digest.matches("[a-f0-9]{64}"); }

    private static boolean trustedUrl(String repo, String name, String url) {
        if (url==null) return false;
        try {
            URI uri = new URI(url);
            return "https".equals(uri.getScheme()) && "github.com".equalsIgnoreCase(uri.getHost()) &&
                uri.getPort()==-1 && uri.getUserInfo()==null && uri.getQuery()==null && uri.getFragment()==null &&
                ("/gatofile/"+repo+"/releases/download/v"+name+"/"+repo+"-"+name+".apk").equals(uri.getRawPath());
        } catch (java.net.URISyntaxException error) { return false; }
    }

    // Android versionCode determines upgrade order, not a suffix or release date.
    static UpdateInfo newest(UpdateInfo stable, UpdateInfo beta, boolean allowBeta) {
        if (!allowBeta || beta==null) return stable;
        return stable==null || beta.versionCode>stable.versionCode ? beta : stable;
    }

    static UpdateInfo validate(String packageName, String repo, String expectedPackage, long installed,
            long code, String name, String url, String digest) throws java.io.IOException {
        try {
            if (!validDigest(digest) || !expectedPackage.equals(packageName) || code <= 0 || code > Integer.MAX_VALUE ||
                !validVersionName(name))
                throw new IllegalArgumentException("Invalid version metadata");
            if (!trustedUrl(repo,name,url)) throw new IllegalArgumentException("Unexpected APK download URL");
            return code > installed ? new UpdateInfo(code, name, url, digest, false, "") : null;
        } catch (Exception error) { throw new java.io.IOException("Invalid update information", error); }
    }
}
