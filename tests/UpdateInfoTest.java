package app.tubeonly;

public final class UpdateInfoTest {
    private static final String PKG="app.tubeonly", REPO="OnlyTube", VERSION="1.6.0";
    private static final String URL="https://github.com/gatofile/"+REPO+"/releases/download/v"+VERSION+"/"+REPO+"-"+VERSION+".apk";
    private static int cases;
    private static UpdateInfo validate(long installed, long code, String version, String url, String pkg) throws Exception {
        cases++;
        return UpdateInfo.validate(pkg,REPO,PKG,installed,code,version,url);
    }
    private static void reject(long code,String name,String url,String pkg) throws Exception {
        try { validate(1,code,name,url,pkg); throw new AssertionError("Accepted invalid release: "+url); }
        catch(java.io.IOException expected) { }
    }
    public static void main(String[] args) throws Exception {
        if(validate(1,2,VERSION,URL,PKG)==null)throw new AssertionError("New release was ignored");
        if(validate(2,2,VERSION,URL,PKG)!=null)throw new AssertionError("Equal version prompted");
        if(validate(3,2,VERSION,URL,PKG)!=null)throw new AssertionError("Downgrade prompted");
        reject(2,VERSION,URL.replace("https:","http:"),PKG);
        reject(2,VERSION,URL.replace("github.com","github.com.evil.example"),PKG);
        reject(2,VERSION,URL.replace("gatofile","other-owner"),PKG);
        reject(2,VERSION,URL.replace("/"+REPO+"/","/OtherApp/"),PKG);
        reject(2,VERSION,URL+"?download=1",PKG);
        reject(2,VERSION,URL+"#fragment",PKG);
        reject(2,VERSION,URL.replace("github.com","name@github.com"),PKG);
        reject(2,VERSION,URL.replace("github.com","github.com:443"),PKG);
        reject(2,VERSION,URL.replace(".apk",".zip"),PKG);
        reject(2,VERSION,URL.replace("/v"+VERSION+"/","/v0.0.1/"),PKG);
        reject(2,"New version\nDownload now",URL,PKG);
        reject(0,VERSION,URL,PKG);
        reject(Long.MAX_VALUE,VERSION,URL,PKG);
        reject(2,VERSION,URL,"app.different");
        System.out.println("PASS: "+cases+" update version and trusted download cases for "+REPO);
    }
}
