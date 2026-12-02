package app.tubeonly;

import java.net.URI;

/** Validated public release metadata; never accepts downloads outside this app's repository. */
final class UpdateInfo {
    final long versionCode;
    final String versionName, apkUrl;
    private UpdateInfo(long code, String name, String url) { versionCode=code; versionName=name; apkUrl=url; }

    static UpdateInfo validate(String packageName, String repo, String expectedPackage, long installed,
            long code, String name, String url) throws java.io.IOException {
        try {
            if (!expectedPackage.equals(packageName) || code <= 0 || code > Integer.MAX_VALUE ||
                name == null || !name.matches("[0-9]+\\.[0-9]+\\.[0-9]+(?:[-+][0-9A-Za-z.-]+)?"))
                throw new IllegalArgumentException("Invalid version metadata");
            URI uri = new URI(url);
            String path = "/gatofile/"+repo+"/releases/download/v"+name+"/"+repo+"-"+name+".apk";
            if (!"https".equals(uri.getScheme()) || !"github.com".equalsIgnoreCase(uri.getHost()) ||
                uri.getPort()!=-1 || uri.getUserInfo()!=null || uri.getQuery()!=null || uri.getFragment()!=null ||
                !path.equals(uri.getRawPath())) throw new IllegalArgumentException("Unexpected APK download URL");
            return code > installed ? new UpdateInfo(code, name, url) : null;
        } catch (Exception error) { throw new java.io.IOException("Invalid update information", error); }
    }
}
