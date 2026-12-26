package app.tubeonly;

import android.app.*;
import android.content.*;
import android.net.Uri;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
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
    private static final String BETA_INDEX="https://api.github.com/repos/gatofile/OnlyTube/releases?per_page=30";
    private static final String NOTES_INDEX="https://api.github.com/repos/gatofile/OnlyTube/releases?per_page=100";
    private java.util.List<ReleaseNotes> notes;
    private long notesAt;
    private static final String BETA_PREF="betaUpdates", OLD_BETAS="oldBetas", OLD_BETAS_FOR="oldBetasFor";
    // Not "autoDownload" of older versions: "off" there still checked, and only asked before downloading.
    private static final String AUTOMATIC_PREF="automaticCheck";
    private static final long OFFER_CACHE_MS=30*60_000L;
    private static final long MANUAL_REUSE_MS=60_000L;
    private record CheckResult(UpdateInfo release, boolean beta, boolean failed) {}
    private int channelGeneration;
    private UpdateInfo dialogRelease, downloadingRelease;
    private final Activity activity;
    private final ExecutorService network = Executors.newSingleThreadExecutor();
    private final ExecutorService feeds = Executors.newFixedThreadPool(6);
    private final Handler ui = new Handler(Looper.getMainLooper());
    private boolean running, foreground, closed, startupFinished, manualRequested;
    private long lastAttempt = -1, promptedCode, completedAt;
    private UpdateInfo ready;
    private CheckResult completed, pendingManual;
    private boolean waitingForPermission;
    private Future<?> download;
    private int downloadId;
    private int downloadPercent;
    private UpdatePrompt downloadPrompt;
    private final SharedPreferences preferences;
    private Dialog dialog;

    UpdateChecker(Activity activity) {
        this.activity=activity;
        preferences=activity.getSharedPreferences("onlytube", Context.MODE_PRIVATE);
        FEED = "https://github.com/gatofile/"+REPO+"/releases/latest/download/update.json";
    }
    void prepare() {
        if (automaticUpdatesEnabled()) check(false);
    }

    UpdatePrompt finishStartup(boolean allowOffer) {
        if (!foreground || startupFinished || closed) return null;
        startupFinished=true;
        if (!allowOffer || !automaticUpdatesEnabled() || manualRequested || pendingManual!=null ||
                download!=null || allowed(ready)) return null;
        boolean beta=betaUpdatesEnabled();
        UpdateInfo release=completed!=null && completed.beta()==beta && !completed.failed()
            ? completed.release() : cachedOffer(beta);
        return offer(release,false);
    }

    void resume() {
        foreground=true;
        if (waitingForPermission) {
            waitingForPermission=false;
            if (activity.getPackageManager().canRequestPackageInstalls()) install();
            else Toast.makeText(activity,Texts.t("Installation cancelled. Check for updates to try again."),Toast.LENGTH_LONG).show();
        } else if (download!=null && allowed(downloadingRelease)) {
            showDownloadProgress();
        } else if (allowed(ready) && promptedCode!=ready.versionCode) {
            readyDialog();
        } else if (pendingManual!=null) {
            CheckResult result=pendingManual;
            pendingManual=null;
            showManualResult(result);
        } else prepare();
    }

    boolean automaticUpdatesEnabled() { return preferences.getBoolean(AUTOMATIC_PREF,true); }
    void setAutomaticUpdates(boolean enabled) {
        preferences.edit().putBoolean(AUTOMATIC_PREF,enabled).apply();
        if (enabled) { lastAttempt=-1; promptedCode=0; }
        showWaiting();
    }
    /** A newer version that is known and not installed yet, or null. */
    UpdateInfo waiting() {
        if (!automaticUpdatesEnabled()) return null;
        if (allowed(ready)) return ready;
        boolean beta=betaUpdatesEnabled();
        UpdateInfo release=completed!=null && completed.beta()==beta && !completed.failed()
            ? completed.release() : cachedOffer(beta);
        return allowed(release) ? release : null;
    }
    private void showWaiting() { ((TubeApp)activity.getApplication()).phoneUi.sendUpdate(); }
    boolean betaUpdatesEnabled() { return preferences.getBoolean(BETA_PREF,false); }
    private boolean allowed(UpdateInfo release) { return release!=null && (!release.prerelease || betaUpdatesEnabled()); }
    void setBetaUpdates(boolean enabled) {
        if (enabled==betaUpdatesEnabled()) return;
        preferences.edit().putBoolean(BETA_PREF,enabled).apply();
        channelGeneration++; lastAttempt=-1; promptedCode=0; completed=null; pendingManual=null;
        // Don't let an old, previously downloaded stable prompt suppress
        // a fresh check when the user changes channels.
        if (enabled) { ready=null; waitingForPermission=false; }
        if (!enabled) {
            if (ready!=null && ready.prerelease) { ready=null; waitingForPermission=false; }
            if (downloadingRelease!=null && downloadingRelease.prerelease) {
                cancelDownload();
            }
            if (dialogRelease!=null && dialogRelease.prerelease && dialog!=null) dialog.dismiss();
        }
        showWaiting();
    }
    boolean hasStartedCheck() { return lastAttempt>=0; }
    void pause() { foreground=false; dismissDownloadProgress(); }
    void close() {
        closed=true;
        network.shutdownNow();
        feeds.shutdownNow();
        ui.removeCallbacksAndMessages(null);
        if (dialog!=null) dialog.dismiss();
    }

    void check(boolean manual) {
        long now=SystemClock.elapsedRealtime();
        if (closed || (!manual && !automaticUpdatesEnabled())) return;
        if (manual && allowed(ready) && apk(ready).isFile()) { readyDialog(); return; }
        if (download!=null) {
            if (manual && foreground) showDownloadProgress();
            return;
        }
        if (manual && completed!=null && !completed.failed() && completed.beta()==betaUpdatesEnabled() &&
                now-completedAt<=MANUAL_REUSE_MS) {
            showManualResult(completed);
            return;
        }
        if (manual) {
            if (!manualRequested) Toast.makeText(activity,Texts.t("Checking for updates…"),Toast.LENGTH_SHORT).show();
            manualRequested=true;
        }
        if (running || (!manual && lastAttempt>=0 && now-lastAttempt<5*60_000L)) return;
        running=true; lastAttempt=now;
        final boolean includeBeta=betaUpdatesEnabled();
        final int generation=channelGeneration;
        network.execute(() -> {
            CheckResult result=readReleases(includeBeta);
            ui.post(() -> {
                running=false;
                if (closed || activity.isFinishing() || activity.isDestroyed()) return;
                if (generation!=channelGeneration) {
                    if (manualRequested) check(true);
                    else if (!startupFinished) prepare();
                    return;
                }
                if (!manualRequested && !automaticUpdatesEnabled()) return;
                acceptResult(result.release(),result.beta(),result.failed());
            });
        });
    }

    /** What each published version added, newest first; null when it could not be read. */
    void releaseNotes(java.util.function.Consumer<java.util.List<ReleaseNotes>> result) {
        if (closed) return;
        if (notes!=null && SystemClock.elapsedRealtime()-notesAt<10*60_000L) { result.accept(notes); return; }
        feeds.execute(() -> {
            java.util.List<ReleaseNotes> read=null;
            try { read=ReleaseNotes.parse(fetch(NOTES_INDEX,2*1024*1024)); }
            catch (Exception ignored) {}
            java.util.List<ReleaseNotes> found=read;
            ui.post(() -> {
                if (closed) return;
                if (found!=null) { notes=found; notesAt=SystemClock.elapsedRealtime(); }
                result.accept(found);
            });
        });
    }

    private long installedCode() throws PackageManager.NameNotFoundException {
        PackageInfo installed=activity.getPackageManager().getPackageInfo(activity.getPackageName(),0);
        return Build.VERSION.SDK_INT>=28 ? installed.getLongVersionCode() : installed.versionCode;
    }

    private CheckResult readReleases(boolean includeBeta) {
        UpdateInfo release=null;
        boolean failed=false;
        try {
            long code=installedCode();
            Future<UpdateInfo> stable=feeds.submit(()->readFeed(FEED,code,null,false));
            java.util.Set<String> oldBetas=java.util.Set.of();
            int knownBetas=0;
            java.util.List<Future<UpdateInfo>> betas=new java.util.ArrayList<>();
            if (includeBeta) {
                try {
                    // A published version never changes, so what is not newer than this one is only read once.
                    java.util.Set<String> old=java.util.concurrent.ConcurrentHashMap.newKeySet();
                    if (preferences.getLong(OLD_BETAS_FOR,0)==code) old.addAll(preferences.getStringSet(OLD_BETAS,java.util.Set.of()));
                    java.util.List<String> tags=BetaReleaseIndex.tags(fetch(BETA_INDEX,1024*1024));
                    old.retainAll(tags);
                    int known=old.size();
                    for (String tag:tags) {
                        if (old.contains(tag)) continue;
                        betas.add(feeds.submit(()->{
                            UpdateInfo beta=readFeed("https://github.com/gatofile/"+REPO+
                                "/releases/download/"+tag+"/update.json",code,tag.substring(1),true);
                            if (beta==null) old.add(tag);
                            return beta;
                        }));
                    }
                    oldBetas=old; knownBetas=known;
                } catch (Exception error) { failed=true; EventLog.w("OnlyTube", "Cannot read the list of betas", error); }
            }
            try { release=stable.get(); }
            catch (ExecutionException error) { failed=true; EventLog.w("OnlyTube", "Cannot check for updates", error.getCause()); }
            for (Future<UpdateInfo> beta:betas) {
                try { release=UpdateInfo.newest(release,beta.get(),true); }
                catch (ExecutionException error) { failed=true; }
            }
            if (oldBetas.size()!=knownBetas) preferences.edit().putLong(OLD_BETAS_FOR,code)
                .putStringSet(OLD_BETAS,new java.util.HashSet<>(oldBetas)).apply();
            if (release!=null) failed=false;
            else if (!failed) clearOldFiles();
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
            failed=true;
        } catch (Exception error) {
            failed=true;
            EventLog.w("OnlyTube", "Cannot check for updates", error);
        }
        EventLog.add("Update", release!=null ? "found "+release.versionName : failed ? "check failed" : "nothing newer");
        return new CheckResult(release,includeBeta,failed);
    }

    // Only the startup transition consumes an automatic dialog. A slow check
    // can still serve Settings and the next launch without interrupting playback.
    void acceptResult(UpdateInfo release, boolean beta, boolean failed) {
        completed=new CheckResult(release,beta,failed);
        completedAt=SystemClock.elapsedRealtime();
        if (!failed) cacheOffer(beta,release);
        showWaiting();
        if (!manualRequested) return;
        manualRequested=false;
        if (foreground) showManualResult(completed);
        else pendingManual=completed;
    }

    private void showManualResult(CheckResult result) {
        if (result.beta()!=betaUpdatesEnabled()) return;
        if (allowed(result.release())) {
            promptedCode=0;
            offer(result.release(),true);
            return;
        }
        dialog=new TubeDialog.Builder(activity).setTitle(result.failed()?"Couldn't check for updates":"You're up to date")
            .setMessage(result.failed()?"Check your connection and try again. Updates are available after the GitHub release is published.":
                result.beta()?"You have the latest eligible OnlyTube release or beta.":"You have the latest stable OnlyTube release.")
            .setPositiveButton("OK",null).show();
        dialogRelease=null;
    }

    private String offerCacheKey(boolean beta) {
        return beta?"updateOfferWithBeta":"updateOfferStable";
    }

    private void cacheOffer(boolean beta, UpdateInfo release) {
        String key=offerCacheKey(beta);
        if (release==null) {
            preferences.edit().remove(key).apply();
            return;
        }
        try {
            JSONObject json=new JSONObject().put("time",System.currentTimeMillis())
                .put("versionCode",release.versionCode).put("versionName",release.versionName)
                .put("apkUrl",release.apkUrl).put("sha256",release.sha256).put("prerelease",release.prerelease)
                .put("notes",release.notes);
            preferences.edit().putString(key,json.toString()).apply();
        } catch (org.json.JSONException ignored) {}
    }

    private UpdateInfo cachedOffer(boolean beta) {
        String cached=preferences.getString(offerCacheKey(beta),null);
        if(cached==null)return null;
        try {
            JSONObject json=new JSONObject(cached);
            long age=System.currentTimeMillis()-json.getLong("time");
            if(age<0||age>OFFER_CACHE_MS||json.getBoolean("prerelease")&&!beta)return null;
            String name=activity.getPackageName();
            UpdateInfo release=UpdateInfo.validate(name,REPO,name,installedCode(),json.getLong("versionCode"),
                json.getString("versionName"),json.getString("apkUrl"),json.getString("sha256"));
            if(release==null)return null;
            release=release.withNotes(json.optString("notes"));
            return json.getBoolean("prerelease") ? release.asPrerelease() : release;
        } catch (Exception ignored) {return null;}
    }

    private File directory() { return new File(activity.getCacheDir(),"updates"); }
    private File apk(UpdateInfo release) { return new File(directory(),release.sha256+".apk"); }
    private File partial(UpdateInfo release) { return new File(directory(),release.sha256+".part"); }
    private void clearOldFiles(File... keep) {
        File[] files=directory().listFiles();
        if (files!=null) for (File f:files)
            if (!Arrays.asList(keep).contains(f) && (f.getName().endsWith(".apk") || f.getName().endsWith(".part"))) f.delete();
    }

    UpdatePrompt offer(UpdateInfo release, boolean manual) {
        if (!allowed(release) || (!manual && (!automaticUpdatesEnabled() || release.versionCode==promptedCode)) ||
                (dialog!=null && dialog.isShowing())) return null;
        promptedCode=release.versionCode;
        return showPrompt(UpdatePrompt.Stage.AVAILABLE, release, () -> download(release), null);
    }

    private UpdatePrompt showPrompt(UpdatePrompt.Stage stage, UpdateInfo release, Runnable primary, Runnable cancel) {
        UpdatePrompt prompt = new UpdatePrompt(activity, stage, release.versionName + (release.prerelease ? " (beta)" : ""), release.notes, primary, cancel);
        dialog = prompt;
        dialogRelease=release;
        prompt.show();
        return prompt;
    }

    private void dismissDownloadProgress() {
        if (downloadPrompt!=null) downloadPrompt.dismiss();
        downloadPrompt=null;
    }

    private void cancelDownload() {
        downloadId++;
        if (download!=null) download.cancel(true);
        download=null;
        downloadingRelease=null;
        promptedCode=0;
        dismissDownloadProgress();
    }

    private void showDownloadProgress() {
        if (downloadPrompt!=null && downloadPrompt.isShowing()) return;
        downloadPrompt=showPrompt(UpdatePrompt.Stage.DOWNLOADING, downloadingRelease, null, this::cancelDownload);
        downloadPrompt.setDownloadProgress(downloadPercent);
    }

    private void download(UpdateInfo release) {
        if (!allowed(release) || download!=null || closed) return;
        downloadingRelease=release;
        final int request=++downloadId;
        downloadPercent=-1;
        if (foreground) showDownloadProgress();
        download=network.submit(()->{
            File destination=apk(release);
            boolean success=false;
            try {
                if (!directory().isDirectory() && !directory().mkdirs()) throw new IOException("Cache unavailable");
                clearOldFiles(destination,partial(release));
                if (!destination.isFile()) {
                    // What an earlier try saved is kept, and only the rest is asked for.
                    File part=partial(release);
                    UpdateDownload.resume(part,release.sha256,from->{
                        HttpsURLConnection connection=open(release.apkUrl,false,from);
                        try {
                            return new UpdateDownload.Answer(connection.getInputStream(),connection.getContentLengthLong(),
                                connection.getResponseCode()==206 ? connection.getHeaderField("Content-Range") : null,connection::disconnect);
                        } catch (IOException | RuntimeException error) { connection.disconnect(); throw error; }
                    },percent->{
                        if (!allowed(release)) throw new CancellationException();
                        ui.post(() -> {
                            if (closed || request!=downloadId) return;
                            downloadPercent=percent;
                            if (downloadPrompt!=null) downloadPrompt.setDownloadProgress(percent);
                        });
                    },1_000L);
                    if (!part.renameTo(destination)) throw new IOException("Could not save update");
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
                EventLog.w("OnlyTube", "The update was not downloaded", failed);
                destination.delete();
            }
            boolean verified=success;
            if (Thread.currentThread().isInterrupted()) return;
            ui.post(()->{
                if (closed || download==null || request!=downloadId) return;
                download=null; downloadingRelease=null;
                dismissDownloadProgress();
                if (verified && allowed(release)) {
                    ready=release;
                    if (foreground) readyDialog(); else promptedCode=0;
                } else {
                    promptedCode=0;
                    if (foreground && allowed(release)) {
                        showPrompt(UpdatePrompt.Stage.FAILED, release, () -> download(release), null);
                    }
                }
            });
        });
    }

    private void readyDialog() {
        if (!allowed(ready)) return;
        promptedCode=ready.versionCode;
        showPrompt(UpdatePrompt.Stage.READY, ready, this::install, null);
    }

    private void install() {
        if (!allowed(ready) || !apk(ready).isFile()) { ready=null; check(true); return; }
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
            Toast.makeText(activity,Texts.t("Android could not open the installer. Check app installation permissions."),Toast.LENGTH_LONG).show();
        }
    }

    private UpdateInfo readFeed(String address,long installed,String expectedName,boolean beta) throws Exception {
        JSONObject json=new JSONObject(fetch(address,16384));
        Object rawCode=json.get("versionCode");
        if (!(rawCode instanceof Number) || !rawCode.toString().matches("[0-9]+")) throw new IOException("Invalid version code");
        String name=json.getString("versionName");
        if (expectedName!=null && !expectedName.equals(name)) throw new IOException("Unexpected prerelease version");
        UpdateInfo info=UpdateInfo.validate(json.getString("packageName"),REPO,activity.getPackageName(),installed,
            json.getLong("versionCode"),name,json.getString("apkUrl"),json.getString("sha256"));
        if (info==null) return null;
        info=info.withNotes(json.optString("notes"));
        return beta ? info.asPrerelease() : info;
    }

    private String fetch(String address,int limit) throws IOException {
        HttpsURLConnection connection=open(address,true,0);
        try (InputStream input=connection.getInputStream(); ByteArrayOutputStream bytes=new ByteArrayOutputStream()) {
            byte[] buffer=new byte[2048];
            for (int count; (count=input.read(buffer))!=-1;) {
                if (bytes.size()+count>limit) throw new IOException("Update feed too large");
                bytes.write(buffer,0,count);
            }
            return bytes.toString(StandardCharsets.UTF_8.name());
        } finally { connection.disconnect(); }
    }

    private HttpsURLConnection open(String address, boolean feed, long from) throws IOException {
        URL url=new URL(address);
        for (int redirects=0;redirects<6;redirects++) {
            if (!"https".equalsIgnoreCase(url.getProtocol())) throw new IOException("Insecure update redirect");
            HttpsURLConnection connection=(HttpsURLConnection)url.openConnection();
            connection.setConnectTimeout(8_000); connection.setReadTimeout(feed?8_000:30_000);
            connection.setInstanceFollowRedirects(false); connection.setUseCaches(false);
            connection.setRequestProperty("Accept",feed?"application/json":"application/octet-stream");
            if (from>0) connection.setRequestProperty("Range","bytes="+from+"-");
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
                if (from>0 && status==416) throw new UpdateDownload.StartOver();
                if (status!=200 && !(from>0 && status==206)) throw new IOException("Update feed unavailable: "+status);
                keep=true;
                return connection;
            } finally { if (!keep) connection.disconnect(); }
        }
        throw new IOException("Too many update redirects");
    }
}
