package app.tubeonly;

import android.app.*;
import android.content.*;
import android.net.Uri;
import android.os.*;
import android.widget.Toast;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.*;
import org.json.JSONObject;
import javax.net.ssl.HttpsURLConnection;

/** Optional GitHub update prompt. Page loading and audio never wait for network checks. */
final class UpdateChecker {
    private static final String REPO = "OnlyTube";
    private static final String FEED = "https://github.com/gatofile/"+REPO+"/releases/latest/download/update.json";
    private final Activity activity;
    private final ExecutorService network = Executors.newSingleThreadExecutor();
    private final Handler ui = new Handler(Looper.getMainLooper());
    private boolean running, foreground, closed;
    private long lastAttempt = -1, promptedCode;
    private UpdateInfo pending;
    private AlertDialog dialog;

    UpdateChecker(Activity activity) { this.activity=activity; }
    void resume() { foreground=true; if (pending!=null) { UpdateInfo release=pending; pending=null; offer(release); } check(false); }
    void pause() { foreground=false; }
    void close() { closed=true; network.shutdownNow(); ui.removeCallbacksAndMessages(null); if (dialog!=null) dialog.dismiss(); }

    void check(boolean manual) {
        long now=SystemClock.elapsedRealtime();
        if (closed || running || (!manual && lastAttempt>=0 && now-lastAttempt<5*60_000L)) return;
        running=true; lastAttempt=now;
        if (manual) Toast.makeText(activity,"Checking for updates…",Toast.LENGTH_SHORT).show();
        network.execute(() -> {
            UpdateInfo release=null; Exception failure=null;
            try {
                JSONObject json=new JSONObject(fetch());
                android.content.pm.PackageInfo installed=activity.getPackageManager().getPackageInfo(activity.getPackageName(),0);
                long code=Build.VERSION.SDK_INT>=28 ? installed.getLongVersionCode() : installed.versionCode;
                Object rawCode=json.get("versionCode");
                if (!(rawCode instanceof Number) || !rawCode.toString().matches("[0-9]+")) throw new IOException("Invalid version code");
                release=UpdateInfo.validate(json.getString("packageName"),REPO,activity.getPackageName(),code,
                    json.getLong("versionCode"),json.getString("versionName"),json.getString("apkUrl"));
            } catch (Exception error) { failure=error; }
            UpdateInfo result=release; Exception error=failure;
            ui.post(() -> {
                running=false;
                if (closed || activity.isFinishing() || activity.isDestroyed()) return;
                if (result!=null) {
                    if (manual) promptedCode=0;
                    if (foreground) offer(result); else pending=result;
                } else if (manual && foreground) {
                    new AlertDialog.Builder(activity).setTitle(error==null ? "You're up to date" : "Couldn't check for updates")
                        .setMessage(error==null ? "You have the latest OnlyTube release." : "Check your connection and try again. Updates are available after the GitHub release is published.")
                        .setPositiveButton("OK",null).show();
                }
            });
        });
    }

    private void offer(UpdateInfo release) {
        if (release.versionCode==promptedCode || (dialog!=null && dialog.isShowing())) return;
        promptedCode=release.versionCode;
        dialog=new AlertDialog.Builder(activity).setTitle("Update available")
            .setMessage("OnlyTube "+release.versionName+" is available. Download it from GitHub?\n\nInstall over this app to keep your login. Android will ask you to confirm installation.")
            .setPositiveButton("Download",(d,w) -> {
                try { activity.startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(release.apkUrl)).addCategory(Intent.CATEGORY_BROWSABLE)); }
                catch (ActivityNotFoundException error) { Toast.makeText(activity,"Install a browser to download the update",Toast.LENGTH_LONG).show(); }
            }).setNegativeButton("Later",null).show();
    }

    private static String fetch() throws IOException {
        URL url=new URL(FEED);
        for (int redirects=0;redirects<6;redirects++) {
            if (!"https".equalsIgnoreCase(url.getProtocol())) throw new IOException("Insecure update redirect");
            HttpsURLConnection connection=(HttpsURLConnection)url.openConnection();
            connection.setConnectTimeout(8_000); connection.setReadTimeout(8_000);
            connection.setInstanceFollowRedirects(false); connection.setUseCaches(false);
            connection.setRequestProperty("Accept","application/json");
            connection.setRequestProperty("User-Agent","OnlyTube-UpdateChecker");
            try {
                int status=connection.getResponseCode();
                if (status==301 || status==302 || status==303 || status==307 || status==308) {
                    String location=connection.getHeaderField("Location");
                    if (location==null) throw new IOException("Missing redirect location");
                    URL next=new URL(url,location);
                    String host=next.getHost().toLowerCase(java.util.Locale.ROOT);
                    if (!"https".equalsIgnoreCase(next.getProtocol()) || !(host.equals("github.com") ||
                        host.equals("release-assets.githubusercontent.com") || host.equals("objects.githubusercontent.com") ||
                        host.equals("github-releases.githubusercontent.com"))) throw new IOException("Unexpected update host");
                    url=next; continue;
                }
                if (status!=200) throw new IOException("Update feed unavailable: "+status);
                try (InputStream input=connection.getInputStream(); ByteArrayOutputStream bytes=new ByteArrayOutputStream()) {
                    byte[] buffer=new byte[2048]; int count;
                    while ((count=input.read(buffer))!=-1) {
                        if (bytes.size()+count>16_384) throw new IOException("Update feed too large");
                        bytes.write(buffer,0,count);
                    }
                    return bytes.toString(StandardCharsets.UTF_8.name());
                }
            } finally { connection.disconnect(); }
        }
        throw new IOException("Too many update redirects");
    }
}
