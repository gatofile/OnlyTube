package app.tubeonly;

import android.app.*;
import android.content.*;
import android.net.Uri;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.net.ConnectivityManager;
import android.provider.Settings;
import androidx.core.content.FileProvider;
import java.util.Arrays;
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
    private final String FEED;
    private final Activity activity;
    private final ExecutorService network = Executors.newSingleThreadExecutor();
    private final Handler ui = new Handler(Looper.getMainLooper());
    private boolean running, foreground, closed;
    private long lastAttempt = -1, promptedCode;
    private UpdateInfo pending, ready;
    private boolean waitingForPermission;
    private Future<?> download;
    private int downloadId;
    private final SharedPreferences preferences;
    private Dialog dialog;

    UpdateChecker(Activity activity) {
        this.activity=activity;
        preferences=activity.getSharedPreferences("onlytube", Context.MODE_PRIVATE);
        FEED = "https://github.com/gatofile/"+REPO+"/releases/latest/download/update.json";
    }
    void resume() {
        foreground=true;
        if (waitingForPermission) {
            waitingForPermission=false;
            if (activity.getPackageManager().canRequestPackageInstalls()) install();
            else Toast.makeText(activity,"Installation cancelled. Check for updates to try again.",Toast.LENGTH_LONG).show();
        } else if (ready!=null && promptedCode!=ready.versionCode) {
            readyDialog();
        } else if (pending!=null) {
            UpdateInfo release=pending; pending=null; offer(release,false);
        } else check(false);
    }

    void preferences() {
        String[] options={"Ask before downloading", "Download automatically on unmetered networks"};
        dialog=new AlertDialog.Builder(activity).setTitle("Automatic updates")
            .setSingleChoiceItems(options,preferences.getBoolean("autoDownload",false)?1:0,(d,index)->{
                preferences.edit().putBoolean("autoDownload",index==1).apply();
                d.dismiss();
                if (index==1) { lastAttempt=-1; promptedCode=0; check(false); }
            }).setNegativeButton("Cancel",null).show();
    }
    void pause() { foreground=false; }
    void close() { closed=true; network.shutdownNow(); ui.removeCallbacksAndMessages(null); if (dialog!=null) dialog.dismiss(); }

    void check(boolean manual) {
        long now=SystemClock.elapsedRealtime();
        if (closed) return;
        if (manual && ready!=null && apk(ready).isFile()) { if (dialog==null || !dialog.isShowing()) readyDialog(); return; }
        if (download!=null) {
            if (manual) Toast.makeText(activity,"An update is downloading.",Toast.LENGTH_SHORT).show();
            return;
        }
        if (running && manual) Toast.makeText(activity,"Already checking for updates…",Toast.LENGTH_SHORT).show();
        if (running || (!manual && lastAttempt>=0 && now-lastAttempt<5*60_000L)) return;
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
                    json.getLong("versionCode"),json.getString("versionName"),json.getString("apkUrl"),json.getString("sha256"));
                if (release==null) clearOldFiles(null);
            } catch (Exception error) { failure=error; }
            UpdateInfo result=release; Exception error=failure;
            ui.post(() -> {
                running=false;
                if (closed || activity.isFinishing() || activity.isDestroyed()) return;
                if (result!=null) {
                    if (manual) promptedCode=0;
                    if (foreground) offer(result,manual); else pending=result;
                } else if (manual && foreground) {
                    new AlertDialog.Builder(activity).setTitle(error==null ? "You're up to date" : "Couldn't check for updates")
                        .setMessage(error==null ? "You have the latest OnlyTube release." : "Check your connection and try again. Updates are available after the GitHub release is published.")
                        .setPositiveButton("OK",null).show();
                }
            });
        });
    }

    private File directory() { return new File(activity.getCacheDir(),"updates"); }
    private File apk(UpdateInfo release) { return new File(directory(),release.sha256+".apk"); }
    private void clearOldFiles(File keep) {
        File[] files=directory().listFiles();
        if (files!=null) for (File f:files)
            if (!f.equals(keep) && (f.getName().endsWith(".apk") || f.getName().endsWith(".part"))) f.delete();
    }

    private void offer(UpdateInfo release, boolean manual) {
        if (release.versionCode==promptedCode || (dialog!=null && dialog.isShowing())) return;
        promptedCode=release.versionCode;
        ConnectivityManager network=activity.getSystemService(ConnectivityManager.class);
        if (!manual && preferences.getBoolean("autoDownload",false) &&
                network!=null && !network.isActiveNetworkMetered()) {
            download(release,true);
            return;
        }
        showPrompt(UpdatePrompt.Stage.AVAILABLE, release, () -> download(release,false), null);
    }

    private UpdatePrompt showPrompt(UpdatePrompt.Stage stage, UpdateInfo release, Runnable primary, Runnable cancel) {
        UpdatePrompt prompt = new UpdatePrompt(activity, stage, release.versionName, primary, cancel);
        dialog = prompt;
        prompt.show();
        return prompt;
    }

    private void download(UpdateInfo release, boolean automatic) {
        if (download!=null || closed) return;
        final int request=++downloadId;
        UpdatePrompt progress = automatic ? null : showPrompt(UpdatePrompt.Stage.DOWNLOADING, release, null, () -> {
            downloadId++;
            promptedCode=0; lastAttempt=-1;
            if (download!=null) download.cancel(true);
            download=null;
        });
        download=network.submit(()->{
            File destination=apk(release);
            File tmp=null;
            boolean success=false;
            try {
                if (!directory().isDirectory() && !directory().mkdirs()) throw new IOException("Cache unavailable");
                clearOldFiles(destination);
                if (!destination.isFile()) {
                    tmp=File.createTempFile("onlytube-", ".part",directory());
                    HttpsURLConnection connection=open(release.apkUrl,false);
                    try (InputStream input=connection.getInputStream(); OutputStream out=new FileOutputStream(tmp)) {
                        UpdateDownload.copy(input,out,connection.getContentLengthLong(),release.sha256,percent->{
                            if (automatic && (activity.getSystemService(ConnectivityManager.class)==null || activity.getSystemService(ConnectivityManager.class).isActiveNetworkMetered()))
                                throw new CancellationException();
                            if (progress!=null) ui.post(() -> {
                                if (!closed && request==downloadId && progress.isShowing())
                                    progress.setDownloadProgress(percent);
                            });
                        });
                    } finally { connection.disconnect(); }
                    if (!tmp.renameTo(destination)) throw new IOException("Could not save update");
                } else {
                    try (InputStream cached=new FileInputStream(destination)) {
                        UpdateDownload.copy(cached,new OutputStream(){
                            public void write(int b) {}
                            public void write(byte[] b,int off,int len) {}
                        },destination.length(),release.sha256,p->{});
                    }
                }
                PackageManager pm=activity.getPackageManager();
                PackageInfo installed=pm.getPackageInfo(activity.getPackageName(),PackageManager.GET_SIGNATURES);
                PackageInfo candidate=pm.getPackageArchiveInfo(destination.getPath(),PackageManager.GET_SIGNATURES);
                if (candidate==null || !installed.packageName.equals(candidate.packageName) ||
                    candidate.versionCode!=release.versionCode || !release.versionName.equals(candidate.versionName) ||
                    installed.signatures==null || installed.signatures.length==0 ||
                    !Arrays.equals(installed.signatures,candidate.signatures)) throw new IOException("Incorrect APK");
                success=true;
            } catch (Exception failed) {
                destination.delete();
            } finally { if (tmp!=null) tmp.delete(); }
            boolean verified=success;
            if (Thread.currentThread().isInterrupted()) return;
            ui.post(()->{
                if (closed || download==null || request!=downloadId) return;
                download=null;
                if (progress!=null) progress.dismiss();
                if (verified) {
                    ready=release;
                    if (foreground) readyDialog(); else promptedCode=0;
                } else {
                    promptedCode=0;
                    if (foreground && !automatic) {
                        showPrompt(UpdatePrompt.Stage.FAILED, release, () -> download(release,false), null);
                    }
                }
            });
        });
    }

    private void readyDialog() {
        promptedCode=ready.versionCode;
        showPrompt(UpdatePrompt.Stage.READY, ready, this::install, null);
    }

    private void install() {
        if (ready==null || !apk(ready).isFile()) { ready=null; check(true); return; }
        try {
            if (!activity.getPackageManager().canRequestPackageInstalls()) {
                waitingForPermission=true;
                activity.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:"+activity.getPackageName())));
                return;
            }
            Uri uri=FileProvider.getUriForFile(activity,activity.getPackageName()+".updates",apk(ready));
            activity.startActivity(new Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri,"application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
        } catch (RuntimeException error) {
            waitingForPermission=false;
            Toast.makeText(activity,"Android could not open the installer. Check app installation permissions.",Toast.LENGTH_LONG).show();
        }
    }

    private String fetch() throws IOException {
        HttpsURLConnection connection=open(FEED,true);
        try (InputStream input=connection.getInputStream(); ByteArrayOutputStream bytes=new ByteArrayOutputStream()) {
            byte[] buffer=new byte[2048];
            for (int count; (count=input.read(buffer))!=-1;) {
                if (bytes.size()+count>16384) throw new IOException("Update feed too large");
                bytes.write(buffer,0,count);
            }
            return bytes.toString(StandardCharsets.UTF_8.name());
        } finally { connection.disconnect(); }
    }

    private HttpsURLConnection open(String address, boolean feed) throws IOException {
        URL url=new URL(address);
        for (int redirects=0;redirects<6;redirects++) {
            if (!"https".equalsIgnoreCase(url.getProtocol())) throw new IOException("Insecure update redirect");
            HttpsURLConnection connection=(HttpsURLConnection)url.openConnection();
            connection.setConnectTimeout(8_000); connection.setReadTimeout(feed?8_000:30_000);
            connection.setInstanceFollowRedirects(false); connection.setUseCaches(false);
            connection.setRequestProperty("Accept",feed?"application/json":"application/octet-stream");
            connection.setRequestProperty("User-Agent","OnlyTube-UpdateChecker");
            boolean keep=false;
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
                keep=true;
                return connection;
            } finally { if (!keep) connection.disconnect(); }
        }
        throw new IOException("Too many update redirects");
    }
}
