package app.tubeonly;

import android.app.*;
import android.content.*;
import android.graphics.Color;
import android.net.Uri;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.lang.ref.WeakReference;
import java.util.List;
import org.mozilla.geckoview.*;

public final class MainActivity extends Activity {
    TubeApp app;
    private GeckoView view;
    VideoSwipes root;
    private LinearLayout startup;
    private TextView startupStatus;
    private ProgressBar startupProgress;
    // -1 until the page says how far it is.
    private int startupPageProgress = -1;
    private boolean startupSlow, startupRetried, documentLoaded;
    // A page gets this long after its last sign of progress.
    private static final long LOAD_WAIT_MS = 18_000L;
    private static final int SAVE_REPORT = 33;
    /** Waits for the place that the phone's file picker asks for, before Android 10. */
    private String reportText;
    private final Runnable startupWatchdog = this::checkStartup;
    private android.net.ConnectivityManager.NetworkCallback networkBack;
    private String lastPage, failedPage;
    private AlertDialog loadProblem;
    private boolean fullscreen;
    private boolean stopped, held, startupShown = true;
    PictureInPicture pictureInPicture;
    private GeckoSession optionsSession;
    private GeckoView optionsView;
    private LinearLayout optionsPanel;
    // The menu that the options of an extension were opened from.
    private Runnable optionsBack;
    private final Handler ui = new Handler(Looper.getMainLooper());
    UpdateChecker updates;
    private AlertDialog firstLinkPrompt;
    AlertDialog settingsDialog, moreSettingsDialog, openedDialog, problemDialog, sleepDialog;
    static final String KOFI = "https://ko-fi.com/gatofile";
    static final String GITHUB = "https://github.com/gatofile/OnlyTube", PROJECTS = "https://github.com/gatofile";
    private boolean activityResumed;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        app = (TubeApp)getApplication();
        app.activity = new WeakReference<>(this);
        pictureInPicture = new PictureInPicture(this, () -> view);
        updates = new UpdateChecker(this);
        updates.prepare();
        useThemeInWindow();
        root = new VideoSwipes(this); root.setBackgroundColor(Theme.page);
        view = new GeckoView(this);
        view.setBackgroundColor(Theme.page);
        root.addView(view, new FrameLayout.LayoutParams(-1,-1));
        startup = new LinearLayout(this);
        startup.setOrientation(LinearLayout.VERTICAL);
        startup.setGravity(Gravity.CENTER);
        startup.setPadding(dp(24), dp(24), dp(24), dp(24));
        startup.setBackgroundColor(Theme.page);
        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.loading_logo);
        logo.setContentDescription(null);
        LinearLayout.LayoutParams logoSize = new LinearLayout.LayoutParams(dp(96), dp(96));
        logoSize.bottomMargin = dp(20);
        startup.addView(logo, logoSize);
        ImageView wordmark = new ImageView(this);
        wordmark.setImageResource(R.drawable.onlytube_wordmark);
        wordmark.setScaleType(ImageView.ScaleType.FIT_CENTER);
        wordmark.setContentDescription("OnlyTube");
        startup.addView(wordmark, new LinearLayout.LayoutParams(dp(240), dp(64)));
        startupProgress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        startupProgress.setContentDescription(Texts.t("YouTube page loading progress"));
        startupProgress.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(0xff303840));
        startupProgress.setIndeterminate(true);
        colorProgress();
        LinearLayout.LayoutParams progressSize = new LinearLayout.LayoutParams(dp(220), dp(8));
        progressSize.topMargin = dp(22);
        startup.addView(startupProgress, progressSize);
        startupStatus = new TextView(this);
        startupStatus.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        startupStatus.setTextColor(Color.rgb(148,158,168));
        startupStatus.setTextSize(14);
        startupStatus.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams statusSize = new LinearLayout.LayoutParams(-1, -2);
        statusSize.topMargin = dp(10);
        startup.addView(startupStatus, statusSize);
        startup.setOnClickListener(v -> retryStartup());
        root.addView(startup, new FrameLayout.LayoutParams(-1,-1));
        setContentView(root);
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            if (fullscreen) v.setPadding(0, 0, 0, 0);
            else v.setPadding(insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(), insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom());
            // The fullscreen player owns the entire display, including the camera edge.
            if (fullscreen && Build.VERSION.SDK_INT >= 30) return WindowInsets.CONSUMED;
            if (fullscreen && Build.VERSION.SDK_INT >= 28) return insets.consumeDisplayCutout().consumeSystemWindowInsets();
            return insets.consumeSystemWindowInsets();
        });
        app.initialize();
        view.setSession(app.session);
        view.coverUntilFirstPaint(Theme.page);
        app.session.setNavigationDelegate(new GeckoSession.NavigationDelegate() {
            @Override public void onLocationChange(GeckoSession session, String url,
                    List<GeckoSession.PermissionDelegate.ContentPermission> permissions, Boolean hasGesture) {
                Uri location = url == null ? Uri.EMPTY : Uri.parse(url);
                app.homePage = "https".equals(location.getScheme()) && "m.youtube.com".equals(location.getHost())
                        && "/".equals(location.getPath());
                app.videoPage = "m.youtube.com".equals(location.getHost()) && location.getPath() != null && location.getPath().matches("/(?:watch|live/.+)");
                // Where to go on if the browser engine stops.
                if ("https".equals(location.getScheme()) && isYouTubeHost(location.getHost())) lastPage = url;
            }

            @Override public void onCanGoBack(GeckoSession s, boolean value) { app.canGoBack = value; }
            @Override public GeckoResult<AllowOrDeny> onLoadRequest(GeckoSession s, LoadRequest request) {
                String link = descriptionDestination(request.uri);
                if (link != null && (request.hasUserGesture || request.target == TARGET_WINDOW_NEW)) {
                    ui.post(() -> openLink(link));
                    return GeckoResult.fromValue(AllowOrDeny.DENY);
                }
                if (allowed(request.uri)) return GeckoResult.fromValue(AllowOrDeny.ALLOW);
                if (request.hasUserGesture || (request.isRedirect && descriptionDestination(request.triggerUri) != null)) {
                    ui.post(() -> openExternal(request.uri));
                }
                return GeckoResult.fromValue(AllowOrDeny.DENY);
            }
            @Override public GeckoResult<GeckoSession> onNewSession(GeckoSession s, String uri) {
                String link = descriptionDestination(uri);
                ui.post(() -> openLink(link == null ? uri : link));
                return null;
            }
            @Override public GeckoResult<String> onLoadError(GeckoSession s, String uri, WebRequestError error) {
                EventLog.w("OnlyTube", "Page NOT loaded: error " + error.code);
                ui.post(() -> pageFailed(uri));
                return null;
            }
        });
        app.session.setContentDelegate(new GeckoSession.ContentDelegate() {
            @Override public void onFirstContentfulPaint(GeckoSession s) {
                if (!app.pagePainted) EventLog.i("OnlyTube", "Page drawn " + (android.os.SystemClock.elapsedRealtime() - android.os.Process.getStartElapsedRealtime()) + " ms after the app started");
                app.pagePainted = true; showStartupState();
            }
            @Override public void onPaintStatusReset(GeckoSession s) {
                view.coverUntilFirstPaint(Theme.page);
            }
            @Override public void onFullScreen(GeckoSession s, boolean enabled) {
                setPlayerFullscreen(enabled);
            }
            @Override public void onCrash(GeckoSession s) {
                EventLog.e("OnlyTube", "The web page crashed");
                recoverClosedBrowser();
            }
            @Override public void onKill(GeckoSession s) {
                EventLog.w("OnlyTube", "Android ended the web page");
                recoverClosedBrowser();
            }
        });
        app.session.setProgressDelegate(new GeckoSession.ProgressDelegate() {
            private boolean blank;
            @Override public void onPageStart(GeckoSession s, String url) {
                // The browser's own empty first page says nothing about YouTube.
                blank = "about:blank".equals(url);
                if (blank) return;
                EventLog.add("Page", "loading " + Uri.parse(url).getHost());
                documentLoaded = startupSlow = false;
                failedPage = null;
                startupPageProgress = 0;
                showStartupState();
                watchStartup();
            }
            @Override public void onProgressChange(GeckoSession s, int progress) {
                if (blank || app.pagePainted) return;
                if (progress > startupPageProgress) watchStartup();
                startupPageProgress = Math.max(startupPageProgress, Math.min(100, progress));
                showStartupState();
            }
            @Override public void onPageStop(GeckoSession s, boolean success) {
                if (blank) return;
                documentLoaded = success;
                if (success) startupRetried = false;
                EventLog.add("Page", success ? "loaded" : "NOT loaded, at " + startupPageProgress + "%");
                if (!success && !app.pagePainted) startupSlow = true;
                showStartupState();
            }
        });
        app.session.setPermissionDelegate(new GeckoSession.PermissionDelegate() {
            @Override public GeckoResult<Integer> onContentPermissionRequest(GeckoSession s, ContentPermission p) {
                boolean autoplay = p.permission == PERMISSION_AUTOPLAY_AUDIBLE || p.permission == PERMISSION_AUTOPLAY_INAUDIBLE;
                return GeckoResult.fromValue(autoplay ? ContentPermission.VALUE_ALLOW : ContentPermission.VALUE_DENY);
            }
        });
        app.session.setPromptDelegate(new GeckoSession.PromptDelegate() {
            @Override public GeckoResult<PromptResponse> onSharePrompt(GeckoSession session, SharePrompt prompt) {
                boolean launched = startShare(prompt.title, prompt.text, prompt.uri);
                return GeckoResult.fromValue(prompt.confirm(launched ? SharePrompt.Result.SUCCESS : SharePrompt.Result.FAILURE));
            }
            @Override public GeckoResult<PromptResponse> onAlertPrompt(GeckoSession s, AlertPrompt p) {
                GeckoResult<PromptResponse> result = new GeckoResult<>();
                new TubeDialog.Builder(MainActivity.this).setTitle(p.title).setMessage(p.message)
                    .setPositiveButton("OK", (d,w) -> result.complete(p.dismiss()))
                    .setOnCancelListener(d -> result.complete(p.dismiss())).show();
                return result;
            }
            @Override public GeckoResult<PromptResponse> onButtonPrompt(GeckoSession s, ButtonPrompt p) {
                GeckoResult<PromptResponse> result = new GeckoResult<>();
                new TubeDialog.Builder(MainActivity.this).setTitle(p.title).setMessage(p.message)
                    .setPositiveButton("OK", (d,w) -> result.complete(p.confirm(ButtonPrompt.Type.POSITIVE)))
                    .setNegativeButton("Cancel", (d,w) -> result.complete(p.dismiss()))
                    .setOnCancelListener(d -> result.complete(p.dismiss())).show();
                return result;
            }
            @Override public GeckoResult<PromptResponse> onTextPrompt(GeckoSession s, TextPrompt p) {
                GeckoResult<PromptResponse> result = new GeckoResult<>();
                EditText text = new EditText(MainActivity.this); text.setText(p.defaultValue);
                new TubeDialog.Builder(MainActivity.this).setTitle(p.title).setMessage(p.message).setView(text)
                    .setPositiveButton("OK", (d,w) -> result.complete(p.confirm(text.getText().toString())))
                    .setNegativeButton("Cancel", (d,w) -> result.complete(p.dismiss()))
                    .setOnCancelListener(d -> result.complete(p.dismiss())).show();
                return result;
            }
            @Override public GeckoResult<PromptResponse> onChoicePrompt(GeckoSession s, ChoicePrompt p) {
                GeckoResult<PromptResponse> result = new GeckoResult<>();
                java.util.ArrayList<ChoicePrompt.Choice> choices = new java.util.ArrayList<>();
                flatten(p.choices, choices);
                String[] labels = new String[choices.size()];
                for (int i=0;i<labels.length;i++) labels[i] = choices.get(i).label;
                new TubeDialog.Builder(MainActivity.this).setTitle(p.title).setItems(labels, (d,w) -> {
                    if (choices.get(w).disabled) result.complete(p.dismiss());
                    else result.complete(p.confirm(choices.get(w)));
                }).setOnCancelListener(d -> result.complete(p.dismiss())).show();
                return result;
            }
        });
        showStartupState();
        // Android gives the link that once opened the app again when it brings the app back.
        if (state == null && (getIntent().getFlags() & Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) == 0) handleIntent(getIntent());
    }

    private static void flatten(GeckoSession.PromptDelegate.ChoicePrompt.Choice[] input, java.util.ArrayList<GeckoSession.PromptDelegate.ChoicePrompt.Choice> out) {
        for (GeckoSession.PromptDelegate.ChoicePrompt.Choice c : input) {
            if (c.items != null) flatten(c.items, out); else if (!c.separator) out.add(c);
        }
    }

    static boolean allowed(String url) {
        if (url == null) return false;
        Uri uri = Uri.parse(url);
        if ("about:blank".equals(url)) return true;
        String host = uri.getHost();
        if (!"https".equalsIgnoreCase(uri.getScheme()) || host == null) return false;
        host = host.toLowerCase(java.util.Locale.ROOT);
        return isYouTubeHost(host) || host.equals("myaccount.google.com") || host.equals("consent.google.com")
            || host.equals("gds.google.com") || YouTubeLink.signIn(host);
    }

    private static boolean isYouTubeHost(String host) {
        if (host == null) return false;
        String lower = host.toLowerCase(java.util.Locale.ROOT);
        return lower.equals("youtube.com") || lower.endsWith(".youtube.com") || lower.equals("youtu.be");
    }

    static String descriptionDestination(String url) {
        if (url == null || !allowed(url)) return null;
        Uri uri = Uri.parse(url);
        if (!isYouTubeHost(uri.getHost()) || !"/redirect".equals(uri.getPath())) return null;
        String link = uri.getQueryParameter("q");
        return isWebLink(link) ? link : null;
    }

    private static boolean isWebLink(String url) {
        if (url == null) return false;
        Uri uri = Uri.parse(url);
        String host = uri.getHost();
        return host != null && !host.isEmpty() && uri.getUserInfo() == null
                && ("https".equalsIgnoreCase(uri.getScheme()) || "http".equalsIgnoreCase(uri.getScheme()));
    }

    private void openLink(String url) {
        if (!isWebLink(url)) return;
        if (allowed(url)) app.session.loadUri(url);
        else openExternal(url);
    }

    private void openExternal(String url) {
        if (!isWebLink(url) || isFinishing() || isDestroyed()) return;
        Uri uri = Uri.parse(url);
        try { startActivity(new Intent(Intent.ACTION_VIEW, uri).addCategory(Intent.CATEGORY_BROWSABLE)); }
        catch (ActivityNotFoundException e) { Toast.makeText(this, Texts.t("No browser available for this link"), Toast.LENGTH_SHORT).show(); }
    }

    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }

    void setPlayerFullscreen(boolean enabled) {
        fullscreen = enabled;
        root.fullscreen(enabled);
        Window window = getWindow();
        if (Build.VERSION.SDK_INT >= 28) {
            WindowManager.LayoutParams attributes = window.getAttributes();
            attributes.layoutInDisplayCutoutMode = enabled
                ? (Build.VERSION.SDK_INT >= 30 ? WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                    : WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES)
                : WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_DEFAULT;
            window.setAttributes(attributes);
        }
        if (Build.VERSION.SDK_INT >= 30) {
            window.setDecorFitsSystemWindows(!enabled);
            WindowInsetsController controller = window.getInsetsController();
            if (controller != null) {
                if (enabled) {
                    controller.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
                    controller.hide(WindowInsets.Type.systemBars());
                } else controller.show(WindowInsets.Type.systemBars());
            }
        } else {
            window.getDecorView().setSystemUiVisibility(enabled
                ? View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                    | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                : 0);
        }
        if (enabled) root.setPadding(0, 0, 0, 0);
        root.requestApplyInsets();
        turnForVideo();
    }

    /** Fullscreen has the shape of the video, also when the next one in a list is another. */
    void turnForVideo() {
        int wanted = !fullscreen ? android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            : pictureInPicture.upright() ? android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            : android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE;
        if (getRequestedOrientation() != wanted && !isDestroyed()) setRequestedOrientation(wanted);
    }

    boolean onScreen() { return !stopped; }

    private boolean pageVisible() { return app.navigationStarted && app.pagePainted && app.error == null; }

    void showStartupState() {
        if (startup == null) return;
        boolean loaded = pageVisible();
        showStartup(!loaded);
        if (loaded) {
            ui.removeCallbacks(startupWatchdog);
            if (activityResumed) updates.finishStartup(firstLinkPrompt == null || !firstLinkPrompt.isShowing());
            return;
        }
        boolean retry = canRetry();
        startup.setClickable(retry);
        startup.setFocusable(retry);
        boolean finishing = documentLoaded || startupPageProgress >= 100;
        startupProgress.setIndeterminate(app.error == null && !startupSlow && (startupPageProgress < 0 || finishing));
        if (!startupProgress.isIndeterminate()) startupProgress.setProgress(Math.max(0, startupPageProgress));
        String status = app.error != null ? app.error : startupSlow ? Texts.t("YouTube is taking longer to load.") :
            !app.navigationStarted ? Texts.t("Starting OnlyTube…") : finishing ? Texts.t("Almost ready…") : Texts.t("Loading YouTube…");
        if (retry) status += "\n" + Texts.t("Tap to retry");
        // Said aloud by a screen reader, so only when it is new.
        if (!android.text.TextUtils.equals(startupStatus.getText(), status)) startupStatus.setText(status);
    }

    /** The page appears from behind the loading screen. */
    private void showStartup(boolean on) {
        if (on == startupShown) return;
        startupShown = on;
        startup.animate().cancel();
        startup.setAlpha(1);
        startup.setScaleX(1); startup.setScaleY(1);
        startup.setVisibility(View.VISIBLE);
        if (on) return;
        startup.setClickable(false);
        startup.setFocusable(false);
        if (!app.animations()) { startup.setVisibility(View.GONE); return; }
        startup.animate().alpha(0).scaleX(1.05f).scaleY(1.05f).setDuration(300).withEndAction(() -> { if (!startupShown) startup.setVisibility(View.GONE); });
    }

    private boolean canRetry() {
        return app.error != null ? !app.loading : startupSlow && app.navigationStarted;
    }

    private void retryStartup() {
        if (!canRetry()) return;
        if (app.error == null) { reloadBrowser("asked for on the loading screen"); return; }
        startupSlow = startupRetried = false;
        startupPageProgress = -1;
        app.installExtensions();
        showStartupState();
        watchStartup();
    }

    private void watchStartup() {
        ui.removeCallbacks(startupWatchdog);
        if (activityResumed && !pageVisible()) ui.postDelayed(startupWatchdog, LOAD_WAIT_MS);
    }

    private void checkStartup() {
        if (!activityResumed || isFinishing() || pageVisible() || !app.navigationStarted) return;
        // Without a connection another try is useless; it comes by itself when the connection is back.
        if (!startupRetried && failedPage == null) {
            startupRetried = true;
            reloadBrowser("nothing showed on the screen in time");
        } else {
            startupSlow = true;
            showStartupState();
        }
    }

    private void pageFailed(String url) {
        if (isFinishing() || isDestroyed()) return;
        failedPage = url == null ? homeOr(lastPage) : url;
        if (!pageVisible()) {
            startupSlow = true;
            showStartupState();
            return;
        }
        // The page before it is still there.
        if (loadProblem != null && loadProblem.isShowing()) return;
        loadProblem = new TubeDialog.Builder(this).setTitle("Couldn’t load YouTube")
            .setMessage("Check your connection, then try again.")
            .setPositiveButton("Retry", (d, w) -> reloadBrowser("asked for after a failed page"))
            .setNegativeButton("Close", (d, w) -> failedPage = null)
            .setOnCancelListener(d -> failedPage = null).show();
    }

    private static String homeOr(String url) { return url == null ? "https://m.youtube.com/" : url; }

    /** A page that failed without a connection loads again when the connection is back. */
    private void watchNetwork(boolean watch) {
        android.net.ConnectivityManager manager = getSystemService(android.net.ConnectivityManager.class);
        try {
            if (networkBack != null) manager.unregisterNetworkCallback(networkBack);
            networkBack = null;
            if (!watch) return;
            networkBack = new android.net.ConnectivityManager.NetworkCallback() {
                @Override public void onAvailable(android.net.Network network) {
                    ui.postDelayed(() -> {
                        if (!activityResumed || app.playing || failedPage == null) return;
                        startupRetried = false;
                        reloadBrowser("the connection is back");
                    }, 1_500L);
                }
            };
            manager.registerDefaultNetworkCallback(networkBack);
        } catch (RuntimeException error) {
            networkBack = null;
            EventLog.w("OnlyTube", "Cannot watch the connection", error);
        }
    }

    /** The reason goes in the log: a page that loads again for no visible reason is hard to explain later. */
    private void reloadBrowser(String why) {
        if (app.closing || !app.navigationStarted) return;
        EventLog.i("OnlyTube", "Reload: " + why);
        if (loadProblem != null) loadProblem.dismiss();
        String failed = failedPage;
        failedPage = null;
        startupSlow = documentLoaded = false;
        startupPageProgress = -1;
        if (!app.session.isOpen()) {
            app.pagePainted = false;
            app.openSession();
            app.session.loadUri(homeOr(lastPage));
        } else if (failed != null) app.session.loadUri(failed);
        else if (lastPage == null) app.session.loadUri(homeOr(null));
        else app.session.reload();
        attachPage();
        showStartupState();
        watchStartup();
    }

    /** A page that came back needs its place on the screen again. */
    private void attachPage() {
        if (view.getSession() != app.session) view.setSession(app.session);
        app.session.setActive(true);
        app.session.setFocused((activityResumed || held) && optionsSession == null);
    }

    /** While a video plays in the small window, or is on its way there, the page must not notice that the app is not in front:
     * the browser stops drawing a page in the background, and tells it that it lost the focus. */
    private void hold(boolean on) {
        held = on;
        app.session.getSessionPictureInPicture().setKeepActive(on);
        if (on && app.session.isOpen() && view.getSession() == app.session) attachPage();
    }

    /** A slow phone takes the focus away, or stops the app for a moment, after the small window has opened. */
    private final Runnable keepHeld = () -> {
        if (isInPictureInPictureMode() && !activityResumed && screenOn()) hold(true);
    };

    private void keepHeldSoon() {
        ui.removeCallbacks(keepHeld);
        ui.postDelayed(keepHeld, 700);
    }

    private boolean screenOn() { return getSystemService(android.os.PowerManager.class).isInteractive(); }

    /** Nothing of the video is on the screen any more. */
    private void letGo() {
        ui.removeCallbacks(keepHeld);
        hold(false);
        app.session.setFocused(false);
        app.session.setActive(false);
    }

    @Override public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        if (!focused && held) keepHeldSoon();
    }

    /** The browser thinks the page is hidden although it is not. */
    void wakePicture() {
        if (!held || !app.session.isOpen()) return;
        app.session.setActive(false);
        attachPage();
    }

    private void recoverClosedBrowser() {
        app.browserProcessStopped();
        app.pagePainted = false;
        startupPageProgress = -1;
        startupSlow = true;
        if (fullscreen) setPlayerFullscreen(false);
        view.releaseSession();
        showStartupState();
        // Behind other apps it waits until OnlyTube is back in front. A page that keeps stopping waits for a tap.
        if (activityResumed && !startupRetried) {
            startupRetried = true;
            ui.post(() -> {
                if (activityResumed && !app.closing && !app.session.isOpen()) reloadBrowser("the browser had stopped");
            });
        }
    }

    private void colorProgress() {
        android.content.res.ColorStateList accent = android.content.res.ColorStateList.valueOf(Theme.accent);
        startupProgress.setProgressTintList(accent);
        startupProgress.setIndeterminateTintList(accent);
    }

    /** The parts that stay; menus take the colors when they open. */
    void themeChanged() {
        for (View part : new View[]{root, view, startup}) part.setBackgroundColor(Theme.page);
        colorProgress();
        useThemeInWindow();
        app.phoneUi.sendTheme();
        PlaybackService.lookChanged();
    }

    private void useThemeInWindow() {
        getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Theme.page));
        getWindow().setStatusBarColor(Theme.page);
        getWindow().setNavigationBarColor(Theme.page);
    }

    void languageChanged() {
        startupProgress.setContentDescription(Texts.t("YouTube page loading progress"));
        showStartupState();
    }

    @Override protected void onNewIntent(Intent intent) { super.onNewIntent(intent); setIntent(intent); handleIntent(intent); }
    private void handleIntent(Intent intent) {
        if (intent == null) return;
        String action = intent.getAction();
        if ("app.tubeonly.SETTINGS".equals(action)) {
            // The settings do not open above a fullscreen video, which takes a moment to leave.
            if (fullscreen) { app.session.exitFullScreen(); ui.postDelayed(this::showSettings, 700L); }
            else root.post(this::showSettings);
        }
        if ("app.tubeonly.HOME".equals(action)) {
            closeExtensionOptions();
            closeMenus();
            if (fullscreen) app.session.exitFullScreen();
            app.openIncomingLink("https://m.youtube.com/");
        }
        String target = null;
        if (Intent.ACTION_VIEW.equals(action)) target = YouTubeLink.normalize(intent.getDataString());
        if (Intent.ACTION_SEND.equals(action)) target = YouTubeLink.fromSharedText(intent.getCharSequenceExtra(Intent.EXTRA_TEXT));
        if (target != null) {
            closeExtensionOptions();
            closeMenus();
            if (fullscreen) app.session.exitFullScreen();
            app.openIncomingLink(target);
        } else if (Intent.ACTION_VIEW.equals(action) || Intent.ACTION_SEND.equals(action)) {
            Toast.makeText(this, Texts.t("No supported YouTube link found"), Toast.LENGTH_SHORT).show();
        }
        intent.setAction(Intent.ACTION_MAIN);
        intent.setData(null);
        intent.removeExtra(Intent.EXTRA_TEXT);
    }

    /** Settings that are open must not stay over a video or a page that was asked for. */
    private void closeMenus() {
        for (AlertDialog menu : new AlertDialog[]{settingsDialog, moreSettingsDialog, openedDialog, problemDialog, sleepDialog}) {
            if (menu == null) continue;
            menu.setOnDismissListener(null);
            menu.dismiss();
        }
        settingsDialog = moreSettingsDialog = openedDialog = problemDialog = sleepDialog = null;
    }

    void showSettings() {
        if (isFinishing() || isDestroyed() || fullscreen || optionsSession != null) return;
        if (settingsDialog != null && settingsDialog.isShowing() || moreSettingsDialog != null && moreSettingsDialog.isShowing()) return;
        AlertDialog[] menu = new AlertDialog[1];
        java.util.function.Function<Runnable,Runnable> leave = action -> () -> { menu[0].dismiss(); ui.post(action); };
        java.util.function.Function<java.util.function.Supplier<AlertDialog>,Runnable> open = next -> leave.apply(() -> goesBack(next.get(), this::showSettings));
        SettingsList list = new SettingsList(this);
        UpdateInfo update = updates.waiting();
        if (update != null) {
            list.group(null);
            list.entry(R.drawable.ic_settings_download, "Update available", Texts.t("Version %s", update.versionName),
                "onlytube-update", leave.apply(() -> updates.offer(update,true)));
        }
        list.group(null);
        list.entry(R.drawable.ic_settings_sleep, "Sleep timer", sleepSummary(), "onlytube-sleep", leave.apply(() -> showSleepTimer(this::showSettings)));
        list.entry(R.drawable.ic_settings_shield, "Extensions", "Ad blocker, SponsorBlock and background play", "onlytube-extensions", leave.apply(() -> extensions(this::showSettings)));
        list.entry(R.drawable.ic_settings_link, "Open links", "Open YouTube links in OnlyTube", "onlytube-links", open.apply(this::openLinkSettings));
        list.group(null);
        list.entry(R.drawable.ic_settings_news, "What's new", "What every version added", "onlytube-whats-new", open.apply(this::whatsNew));
        list.entry(R.drawable.ic_settings_more, "More settings", "Updates, playback, look and tools", "onlytube-more", leave.apply(() -> settings(this::showSettings,0)));
        list.entry(R.drawable.ic_settings_report, "Report a problem", "Tell us what went wrong", "onlytube-report", leave.apply(() -> reportProblem(this::showSettings)));
        Button support = settingsButton("\u2665  Support OnlyTube on Ko-fi","onlytube-kofi",true);
        support.setContentDescription(Texts.t("Support OnlyTube on Ko-fi"));
        support.setOnClickListener(v -> { menu[0].dismiss(); openExternal(KOFI); });
        list.add(support);
        Button github = settingsButton("OnlyTube GitHub","onlytube-github",false);
        github.setOnClickListener(v -> { menu[0].dismiss(); openExternal(GITHUB); });
        Button projects = settingsButton("Other projects","onlytube-projects",false);
        projects.setOnClickListener(v -> { menu[0].dismiss(); openExternal(PROJECTS); });
        list.add(sideBySide(github,projects));
        settingsDialog = menu[0] = new TubeDialog.Builder(this).setTitle("OnlyTube settings")
            .setSubtitle(Texts.t("Version %s", installedVersion())).setView(list.view()).setPositiveButton("Done",null).create();
        settingsDialog.show();
    }

    private String installedVersion() {
        try { return getPackageManager().getPackageInfo(getPackageName(), 0).versionName; }
        catch (android.content.pm.PackageManager.NameNotFoundException impossible) { return ""; }
    }

    private String sleepSummary() {
        return app.sleepTimer.endOfVideo() ? "Stops at the end of this video" :
            app.sleepTimer.active() ? Texts.t("Stops in %s", Texts.duration(minutesLeft())) : "Stop playing after a while";
    }

    private int minutesLeft() { return (int)Math.max(1, (app.sleepTimer.left() + 59_999) / 60_000); }

    /** Also opened from YouTube's page: its settings, and the menu of the player, which can be fullscreen. */
    void showSleepTimer(Runnable back) {
        if (isFinishing() || isDestroyed() || optionsSession != null || sleepDialog != null && sleepDialog.isShowing()) return;
        sleepDialog = SleepTimerMenu.show(this, app);
        if (back != null) goesBack(sleepDialog, back);
    }

    private void addSettingsRow(LinearLayout content, View row) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1,-2);
        lp.bottomMargin = dp(10);
        content.addView(row, lp);
    }

    /** Leaving this menu goes back to the one it was opened from, unless a button in it leads elsewhere. */
    private void goesBack(AlertDialog menu, Runnable back) {
        openedDialog = menu;
        for (int which : new int[]{AlertDialog.BUTTON_POSITIVE, AlertDialog.BUTTON_NEGATIVE}) {
            Button button = menu.getButton(which);
            String text = button == null ? "" : button.getText().toString();
            if (text.equals(Texts.t("Close")) || text.equals(Texts.t("Done"))) button.setText(Texts.t("Back"));
        }
        menu.setOnDismissListener(closed -> { if (!isFinishing() && !isDestroyed()) back.run(); });
    }

    /** A button that leads out of the menus. */
    private static android.content.DialogInterface.OnClickListener leaves(Runnable action) {
        return (menu, which) -> {
            ((AlertDialog)menu).setOnDismissListener(null);
            action.run();
        };
    }

    private Button settingsButton(String text, String tag, boolean primary) {
        Button button = new Button(this);
        button.setText(Texts.t(text));
        button.setAllCaps(false);
        button.setTag(tag);
        button.setMinHeight(dp(48));
        TubeDialog.button(button,primary);
        return button;
    }

    /** Two buttons of the same width in one row; a long text gets smaller instead of taking a second line. */
    private LinearLayout sideBySide(Button first, Button second) {
        LinearLayout row = new LinearLayout(this);
        for (Button button : new Button[]{first, second}) {
            button.setMaxLines(1);
            button.setPadding(dp(8),0,dp(8),0);
            button.setAutoSizeTextTypeUniformWithConfiguration(9,14,1,android.util.TypedValue.COMPLEX_UNIT_SP);
            LinearLayout.LayoutParams place = new LinearLayout.LayoutParams(0,dp(48),1);
            if (button == second) place.setMarginStart(dp(8));
            row.addView(button,place);
        }
        return row;
    }

    /** Reads the recent errors first: a pop-up that fills in later would jump. */
    private void reportProblem(Runnable back) {
        new Thread(() -> {
            String errors = ProblemReport.recentErrors();
            ui.post(() -> {
                if (!isFinishing() && !isDestroyed()) goesBack(showProblemReport(errors),back);
            });
        },"onlytube-report").start();
    }

    AlertDialog showProblemReport(String errors) {
        if (problemDialog != null && problemDialog.isShowing()) return problemDialog;
        String version = installedVersion();
        String details = ProblemReport.details(app,version,updates.betaUpdatesEnabled(),errors);
        EditText description = new EditText(this);
        description.setTag("onlytube-report-text");
        description.setHint(Texts.t("What went wrong, and what were you doing?"));
        description.setHintTextColor(0xffaeb9c4);
        description.setTextColor(Color.WHITE);
        description.setTextSize(16);
        description.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE |
            android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        description.setGravity(Gravity.TOP | Gravity.START);
        description.setMinLines(3);
        description.setMaxLines(6);
        description.setPadding(dp(12),dp(10),dp(12),dp(10));
        description.setBackground(TubeDialog.shape(this,Theme.secondary,Theme.secondaryBorder,14));
        SettingsList list = new SettingsList(this);
        list.add(description);
        ((LinearLayout.LayoutParams)description.getLayoutParams()).bottomMargin = dp(14);
        AlertDialog[] menu = new AlertDialog[1];
        java.util.function.Function<Runnable,Runnable> leave = action -> () -> {
            menu[0].setOnDismissListener(null);
            menu[0].dismiss();
            action.run();
        };
        list.group(null);
        // First, because sharing and GitHub have a limit for the length of a text, and a file has none.
        list.entry(R.drawable.ic_settings_download, "Save to Downloads", "A .txt file with the whole log", "onlytube-report-save",
            () -> saveReport(description.getText().toString(),version,errors));
        list.entry(R.drawable.ic_settings_share, "Share", "Send it with another app", "onlytube-report-share",
            leave.apply(() -> startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("text/plain")
                .putExtra(Intent.EXTRA_SUBJECT,"Problem in OnlyTube " + version)
                .putExtra(Intent.EXTRA_TEXT,ProblemReport.text(description.getText().toString(),details)),Texts.t("Share report")))));
        list.entry(R.drawable.ic_settings_link, "Open GitHub", "Public, and needs a free account", "onlytube-report-github",
            leave.apply(() -> openExternal(ProblemReport.issueUrl(description.getText().toString(),version,details))));
        list.group(null);
        TextView added = settingsText(details);
        added.setTag("onlytube-report-details");
        added.setTextSize(13);
        added.setTextIsSelectable(true);
        added.setPadding(dp(14),dp(4),dp(14),dp(14));
        list.expands(R.drawable.ic_settings_info, "What is in the report", "Your phone, settings and the log", "onlytube-report-show", added);
        problemDialog = menu[0] = new TubeDialog.Builder(this).setTitle("Report a problem").setSubtitle("Nothing is sent until you choose where")
            .setView(list.view()).setPositiveButton("Close",null).show();
        return problemDialog;
    }

    private void saveReport(String description, String version, String errors) {
        String name = ProblemReport.fileName(version), about = ProblemReport.about(app,version,updates.betaUpdatesEnabled(),errors);
        new Thread(() -> {
            String text = ProblemReport.wholeText(description,about);
            if (android.os.Build.VERSION.SDK_INT >= 29) {
                writeReport(name,() -> ProblemReport.saveToDownloads(app,name,text));
                return;
            }
            // Before Android 10, the phone's own file picker asks where it goes.
            ui.post(() -> {
                if (isFinishing() || isDestroyed()) return;
                reportText = text;
                try {
                    startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                        .setType("text/plain").putExtra(Intent.EXTRA_TITLE,name),SAVE_REPORT);
                } catch (ActivityNotFoundException none) { reportSaved(name,none); }
            });
        },"onlytube-report").start();
    }

    private interface Saving { void run() throws java.io.IOException; }

    private void writeReport(String name, Saving saving) {
        Exception problem = null;
        try { saving.run(); } catch (java.io.IOException | RuntimeException failed) { problem = failed; }
        Exception result = problem;
        ui.post(() -> reportSaved(name,result));
    }

    private void reportSaved(String name, Exception problem) {
        if (problem != null) EventLog.w("OnlyTube","The report was not saved",problem);
        if (isFinishing() || isDestroyed()) return;
        Toast.makeText(this,problem == null ? Texts.t("Report saved as %s",name) : Texts.t("Couldn't save the report"),Toast.LENGTH_LONG).show();
    }

    @Override protected void onActivityResult(int from, int result, Intent data) {
        super.onActivityResult(from,result,data);
        if (from != SAVE_REPORT) return;
        String text = reportText;
        reportText = null;
        if (result != RESULT_OK || data == null || data.getData() == null) return;
        Uri file = data.getData();
        // Android can close OnlyTube while the file picker is open.
        if (text == null) { reportSaved("",new java.io.IOException("The text was lost")); return; }
        new Thread(() -> writeReport("OnlyTube-report.txt",() -> ProblemReport.write(app,file,text)),"onlytube-report").start();
    }

    private TextView settingsText(String text) {
        TextView view = new TextView(this);
        view.setText(Texts.t(text));
        view.setTextColor(Theme.BODY);
        view.setTextSize(15);
        view.setLineSpacing(dp(3),1f);
        view.setPadding(dp(4),dp(2),dp(4),dp(2));
        return view;
    }

    AlertDialog whatsNew() {
        LinearLayout content = new LinearLayout(this);
        content.setTag("onlytube-whats-new");
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(20),dp(4),dp(20),dp(8));
        ScrollView scroll = new ScrollView(this);
        scroll.addView(content);
        // One height from the start, so that the pop-up stays still when the list arrives.
        LinearLayout frame = new LinearLayout(this);
        frame.setOrientation(LinearLayout.VERTICAL);
        java.util.List<ReleaseNotes> saved = savedNotes();
        java.util.concurrent.atomic.AtomicReference<java.util.List<ReleaseNotes>> releases = new java.util.concurrent.atomic.AtomicReference<>(saved);
        boolean betas = updates.betaUpdatesEnabled();
        String installed = installedVersion();
        boolean[] beta = {betas && saved.stream().anyMatch(release -> release.beta() && release.version().equals(installed))};
        if (betas) {
            LinearLayout tabs = new LinearLayout(this);
            tabs.setPadding(dp(20),dp(4),dp(20),dp(8));
            Button stableTab = settingsButton("Stable","onlytube-whats-new-stable",!beta[0]);
            Button betaTab = settingsButton("Betas","onlytube-whats-new-betas",beta[0]);
            java.util.function.Consumer<Boolean> select = chosen -> {
                beta[0] = chosen;
                TubeDialog.button(stableTab,!chosen);
                TubeDialog.button(betaTab,chosen);
                stableTab.setSelected(!chosen);
                betaTab.setSelected(chosen);
                showWhatsNew(content,releases.get(),chosen);
                scroll.scrollTo(0,0);
            };
            stableTab.setSelected(!beta[0]);
            betaTab.setSelected(beta[0]);
            stableTab.setOnClickListener(v -> select.accept(false));
            betaTab.setOnClickListener(v -> select.accept(true));
            tabs.addView(stableTab,new LinearLayout.LayoutParams(0,-2,1));
            LinearLayout.LayoutParams second = new LinearLayout.LayoutParams(0,-2,1);
            second.setMarginStart(dp(8));
            tabs.addView(betaTab,second);
            frame.addView(tabs,new LinearLayout.LayoutParams(-1,-2));
        }
        frame.addView(scroll,new LinearLayout.LayoutParams(-1,Math.round(getResources().getDisplayMetrics().heightPixels*.5f)));
        AlertDialog dialog = new TubeDialog.Builder(this).setTitle("What's new").setView(frame).setPositiveButton("Close",null).show();
        // The versions saved in the app show at once; GitHub only adds newer ones.
        showWhatsNew(content,saved,beta[0]);
        updates.releaseNotes(published -> {
            releases.set(ReleaseNotes.merged(saved,published));
            if (dialog.isShowing() && !releases.get().equals(saved)) showWhatsNew(content,releases.get(),beta[0]);
        });
        return dialog;
    }

    java.util.List<ReleaseNotes> savedNotes() {
        try (java.io.InputStream input = getAssets().open("whats-new.json"); java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192];
            for (int count; (count = input.read(buffer)) != -1;) bytes.write(buffer,0,count);
            return ReleaseNotes.parse(bytes.toString("UTF-8"));
        } catch (java.io.IOException | org.json.JSONException error) {
            EventLog.w("OnlyTube", "Cannot read the saved release notes",error);
            return java.util.List.of();
        }
    }

    /** One tab: the stable versions, or the betas. */
    void showWhatsNew(LinearLayout content, java.util.List<ReleaseNotes> releases, boolean betas) {
        content.removeAllViews();
        String installed = installedVersion();
        for (ReleaseNotes release : ReleaseNotes.only(releases,betas)) {
            TextView name = settingsText(release.version() +
                (release.version().equals(installed) ? " · " + Texts.t("Installed") : ""));
            name.setTextColor(Color.WHITE);
            name.setTextSize(17);
            name.setTypeface(null,android.graphics.Typeface.BOLD);
            if (Build.VERSION.SDK_INT >= 28) name.setAccessibilityHeading(true);
            content.addView(name,new LinearLayout.LayoutParams(-1,-2));
            if (!release.date().isEmpty()) {
                TextView date = settingsText(java.time.LocalDate.parse(release.date())
                    .format(java.time.format.DateTimeFormatter.ofLocalizedDate(java.time.format.FormatStyle.MEDIUM).withLocale(Texts.locale())));
                date.setTextColor(0xffaeb9c4);
                date.setTextSize(13);
                content.addView(date,new LinearLayout.LayoutParams(-1,-2));
            }
            TextView text = settingsText(release.text());
            text.setPadding(dp(4),dp(2),dp(4),dp(14));
            content.addView(text,new LinearLayout.LayoutParams(-1,-2));
        }
        if (!updates.betaUpdatesEnabled()) addSettingsRow(content,settingsText("Betas get their own tab here when Beta updates is on."));
    }

    /** More settings: where leaving it goes back to, if anywhere, and how far down its list to start. */
    private AlertDialog settings(Runnable back, int scrolled) {
        AlertDialog[] dialog = new AlertDialog[1];
        ScrollView[] rows = new ScrollView[1];
        java.util.function.Function<Runnable,Runnable> leave = action -> () -> {
            dialog[0].setOnDismissListener(null);
            dialog[0].dismiss();
            action.run();
        };
        java.util.function.Function<java.util.function.Supplier<AlertDialog>,Runnable> open = next -> leave.apply(() -> {
            int place = rows[0].getScrollY();
            goesBack(next.get(),() -> settings(back,place));
        });
        SettingsList list = new SettingsList(this);
        list.group("Updates");
        list.entry(R.drawable.ic_settings_download, "Check for updates", "Look for a new version now", "onlytube-check", leave.apply(() -> ui.post(() -> updates.check(true))));
        Switch automatic = list.toggle(R.drawable.ic_settings_refresh, "Automatic check", "Look for updates when OnlyTube opens", "onlytube-automatic", updates.automaticUpdatesEnabled());
        automatic.setOnCheckedChangeListener((button, checked) -> updates.setAutomaticUpdates(checked));
        Switch betas = list.toggle(R.drawable.ic_settings_beta, "Beta updates", "Get new things early, with more bugs", "onlytube-beta-updates", updates.betaUpdatesEnabled());
        betas.setOnCheckedChangeListener((button, checked) -> updates.setBetaUpdates(checked));
        list.group("Playback");
        list.entry(R.drawable.ic_settings_background, "Background playback", "How videos keep playing", "onlytube-background", open.apply(() -> new TubeDialog.Builder(this).setTitle("Background playback")
            .setMessage("A silent media player appears on the lock screen and in the notification shade during playback. You can pause and resume there. Paused controls remain available until the session ends. Swiping OnlyTube away from Recents stops playback and closes the app.")
            .setPositiveButton("App settings", leaves(() -> startActivity(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName())))))
            .setNegativeButton("Close", null).show()));
        list.group("Video");
        VideoChoices video = app.video;
        View[] qualities = new View[2];
        Runnable showQualities = () -> { for (View row : qualities) { row.setEnabled(video.on(VideoChoices.QUALITY)); row.setAlpha(row.isEnabled() ? 1 : .4f); } };
        videoToggle(list.toggle(R.drawable.ic_settings_quality, "Default video quality", "Videos start in the quality you choose", "onlytube-quality", video.on(VideoChoices.QUALITY)), VideoChoices.QUALITY, showQualities);
        qualities[0] = list.entry(R.drawable.ic_settings_wifi, "Quality on Wi-Fi", VideoChoices.label(video.quality(false)), "onlytube-quality-wifi", open.apply(() -> qualitySettings(false)));
        qualities[1] = list.entry(R.drawable.ic_settings_mobile, "Quality on mobile data", VideoChoices.label(video.quality(true)), "onlytube-quality-mobile", open.apply(() -> qualitySettings(true)));
        showQualities.run();
        videoToggle(list.toggle(R.drawable.ic_settings_speed, "Remember playback speed", "New videos play at the speed you last chose", "onlytube-speed", video.on(VideoChoices.SPEED)), VideoChoices.SPEED, null);
        videoToggle(list.toggle(R.drawable.ic_settings_swipe, "Swipe for brightness and volume", "In full screen: brightness on the left, volume on the right", "onlytube-swipes", video.on(VideoChoices.SWIPES)), VideoChoices.SWIPES, null);
        videoToggle(list.toggle(R.drawable.ic_settings_hold, "Hold for 2x speed", "Hold a finger on the video to play it twice as fast", "onlytube-hold", video.on(VideoChoices.HOLD)), VideoChoices.HOLD, null);
        list.entry(R.drawable.ic_settings_skip, "Double tap to skip", VideoChoices.skipLabel(video.skip()), "onlytube-skip", open.apply(this::skipSettings));
        View[] side = new View[1];
        Runnable showSide = () -> {
            // The whole line, which turns the switch too.
            View line = (View)side[0].getParent();
            for (View part : new View[]{side[0], line}) part.setEnabled(video.on(VideoChoices.MINI));
            line.setAlpha(line.isEnabled() ? 1 : .4f);
        };
        videoToggle(list.toggle(R.drawable.ic_settings_mini, "Mini player", "When you leave a video, it keeps playing small in the corner", "onlytube-mini", video.on(VideoChoices.MINI)), VideoChoices.MINI, showSide);
        side[0] = list.toggle(R.drawable.ic_settings_mini_left, "Mini player on the left", "In the left corner instead of the right one", "onlytube-mini-left", video.on(VideoChoices.MINI_LEFT));
        videoToggle((Switch)side[0], VideoChoices.MINI_LEFT, null);
        showSide.run();
        videoToggle(list.toggle(R.drawable.ic_settings_titles, "Original titles", "Titles as they were written, not translated", "onlytube-original-titles", video.on(VideoChoices.ORIGINAL_TITLES)), VideoChoices.ORIGINAL_TITLES, null);
        videoToggle(list.toggle(R.drawable.ic_settings_dislike, "Like and dislike counts", "How many people liked or disliked a video", "onlytube-dislikes", video.on(VideoChoices.DISLIKES)), VideoChoices.DISLIKES, null);
        videoToggle(list.toggle(R.drawable.ic_settings_audio, "Audio only", "A cover instead of the video, to save data", "onlytube-audio", video.on(VideoChoices.AUDIO)), VideoChoices.AUDIO, null);
        videoToggle(list.toggle(R.drawable.ic_settings_shorts, "Hide Shorts", "No Shorts in lists, search and the bar below", "onlytube-hide-shorts", video.on(VideoChoices.HIDE_SHORTS)), VideoChoices.HIDE_SHORTS, null);
        list.group("Look");
        int language = Texts.CODES.indexOf(Texts.chosen(this));
        list.entry(R.drawable.ic_settings_language, "Language", language < 0 ? "Same as YouTube" : Texts.NAMES.get(language), "onlytube-language", open.apply(this::languageSettings));
        // These menus have the colors too, so they open again with the new ones.
        java.util.function.Consumer<Runnable> recolor = change -> leave.apply(() -> {
            int place = rows[0].getScrollY();
            change.run();
            themeChanged();
            settings(back,place);
        }).run();
        Switch black = list.toggle(R.drawable.ic_settings_black, "Black theme", "Full black, for OLED screens", "onlytube-black", Theme.black());
        black.setOnCheckedChangeListener((button, checked) -> recolor.accept(() -> Theme.saveBlack(this,checked)));
        list.entry(R.drawable.ic_settings_color, "Accent color", Theme.NAMES[Theme.choice()], "onlytube-accent", open.apply(this::colorSettings));
        Switch animation = list.toggle(R.drawable.ic_settings_animation, "Animations", "Movement in menus", "onlytube-animations", app.animations());
        animation.setOnCheckedChangeListener((button, checked) -> {
            app.saveAnimations(checked);
            app.phoneUi.sendAnimations();
            TubeDialog.animate(dialog[0].getWindow());
        });
        list.group("Tools");
        list.entry(R.drawable.ic_settings_storage, "Free up space", "Delete temporary files", "onlytube-storage", leave.apply(() -> StorageMaintenance.manual(app, this)));
        list.entry(R.drawable.ic_settings_refresh, "Reload player", "If the page gets stuck", "onlytube-reload", open.apply(() -> new TubeDialog.Builder(this).setTitle("Reload player?")
            .setMessage("Reload the YouTube page without closing OnlyTube. Playback may stop, but you stay signed in.")
            .setPositiveButton("Reload", leaves(() -> reloadBrowser("asked for in settings")))
            .setNegativeButton("Cancel",null).show()));
        list.entry(R.drawable.ic_settings_restore, "Restore defaults", "Put every setting back", "onlytube-restore", open.apply(this::confirmRestore));
        list.entry(R.drawable.ic_settings_info, "About OnlyTube", "Version and licenses", "onlytube-about", open.apply(() -> new TubeDialog.Builder(this).setTitle("OnlyTube " + installedVersion())
            .setMessage(Texts.t("An independent mobile YouTube browser. Not affiliated with YouTube or Google.") +
                "\n\nGeckoView — Mozilla Public License 2.0\nuBlock Origin — GPLv3\nSponsorBlock — LGPLv3\nVideo Background Play Fix — MIT\n\n" +
                Texts.t("SponsorBlock sends the video’s ID to sponsor.ajay.app to get the parts to skip.") + "\n\n" +
                Texts.t("Dislike counts come from returnyoutubedislikeapi.com, which gets the video’s ID."))
            .setPositiveButton("Close", null).show()));
        AlertDialog menu = moreSettingsDialog = dialog[0] = new TubeDialog.Builder(this).setTitle("More settings")
            .setSubtitle("OnlyTube " + installedVersion()).setView(rows[0] = list.view()).setPositiveButton("Done",null).create();
        menu.show();
        if (back != null) goesBack(menu,back);
        // Back in the list where it was left, before it is first drawn.
        if (scrolled > 0) rows[0].getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
            @Override public boolean onPreDraw() {
                rows[0].getViewTreeObserver().removeOnPreDrawListener(this);
                rows[0].scrollTo(0,scrolled);
                return true;
            }
        });
        return menu;
    }

    private AlertDialog confirmRestore() {
        String message = Texts.t("All settings of OnlyTube go back to how they were when it was installed. You stay signed in to YouTube, and the extensions keep their own settings.");
        if (updates.betaUpdatesEnabled()) message += "\n\n" + Texts.t("Beta updates will stay on. To go back to the normal version, uninstall OnlyTube and install a stable release.");
        return new TubeDialog.Builder(this).setTitle("Restore all defaults?").setMessage(message)
            .setPositiveButton("Restore", leaves(this::restoreDefaults))
            .setNegativeButton("Cancel",null).show();
    }

    // Not choices of the person, except beta updates: an installed beta has no normal version to go back to.
    private static final java.util.Set<String> KEPT = java.util.Set.of("betaUpdates", "updateOfferWithBeta", "updateOfferStable",
        "youtube_language", "linkSetupPromptShown");

    void restoreDefaults() {
        SharedPreferences prefs = getSharedPreferences("onlytube", MODE_PRIVATE);
        boolean checked = updates.automaticUpdatesEnabled();
        SharedPreferences.Editor edit = prefs.edit();
        for (String name : prefs.getAll().keySet()) if (!KEPT.contains(name)) edit.remove(name);
        edit.apply();
        if (!checked) updates.setAutomaticUpdates(true);
        app.sleepTimer.cancel();
        Theme.load(this);
        themeChanged();
        app.phoneUi.sendAnimations();
        app.phoneUi.sendChoices();
        if (Texts.load(this)) app.languageChanged();
        Toast.makeText(this, Texts.t("All settings are back to their defaults"), Toast.LENGTH_LONG).show();
    }

    /** Each color beside its name. */
    AlertDialog colorSettings() {
        String[] names = new String[Theme.NAMES.length];
        for (int i = 0; i < names.length; i++) names[i] = Texts.t(Theme.NAMES[i]);
        android.widget.ArrayAdapter<String> colors = new android.widget.ArrayAdapter<>(this, android.R.layout.simple_list_item_single_choice, names) {
            @Override public View getView(int position, View old, android.view.ViewGroup parent) {
                TextView row = (TextView)super.getView(position, old, parent);
                row.setTextColor(Color.WHITE);
                android.graphics.drawable.GradientDrawable dot = TubeDialog.shape(MainActivity.this, Theme.swatch(position), 0x40ffffff, 14);
                dot.setSize(dp(28), dp(28));
                row.setCompoundDrawablesRelativeWithIntrinsicBounds(dot, null, row.getCompoundDrawablesRelative()[2], null);
                row.setCompoundDrawablePadding(dp(16));
                return row;
            }
        };
        AlertDialog dialog = new TubeDialog.Builder(this).setTitle("Accent color")
            .setSingleChoiceItems(colors, Theme.choice(), (choice,which) -> {
                Theme.saveChoice(this,which);
                themeChanged();
                choice.dismiss();
            }).setNegativeButton("Cancel",null).create();
        dialog.show();
        return dialog;
    }

    private void videoToggle(Switch toggle, String choice, Runnable then) {
        toggle.setOnCheckedChangeListener((button, checked) -> {
            app.video.turn(choice, checked);
            app.phoneUi.sendChoices();
            if (then != null) then.run();
        });
    }

    AlertDialog qualitySettings(boolean mobile) {
        String[] names = new String[VideoChoices.HEIGHTS.length];
        for (int i = 0; i < names.length; i++) names[i] = VideoChoices.label(i);
        AlertDialog dialog = new TubeDialog.Builder(this).setTitle(mobile ? "Quality on mobile data" : "Quality on Wi-Fi")
            .setSingleChoiceItems(names, app.video.quality(mobile), (choice,which) -> {
                app.video.saveQuality(mobile, which);
                app.phoneUi.sendChoices();
                choice.dismiss();
            }).setNegativeButton("Cancel",null).create();
        dialog.show();
        return dialog;
    }

    AlertDialog skipSettings() {
        String[] names = new String[VideoChoices.SKIPS.length];
        int now = 1;
        for (int i = 0; i < names.length; i++) {
            names[i] = VideoChoices.skipLabel(VideoChoices.SKIPS[i]);
            if (VideoChoices.SKIPS[i] == app.video.skip()) now = i;
        }
        AlertDialog dialog = new TubeDialog.Builder(this).setTitle("Double tap to skip")
            .setSingleChoiceItems(names, now, (choice,which) -> {
                app.video.saveSkip(VideoChoices.SKIPS[which]);
                app.phoneUi.sendChoices();
                choice.dismiss();
            }).setNegativeButton("Cancel",null).create();
        dialog.show();
        return dialog;
    }

    AlertDialog languageSettings() {
        java.util.ArrayList<String> names = new java.util.ArrayList<>(Texts.NAMES);
        names.add(0, Texts.t("Same as YouTube"));
        AlertDialog dialog = new TubeDialog.Builder(this).setTitle("Language")
            .setSingleChoiceItems(names.toArray(new String[0]), Texts.CODES.indexOf(Texts.chosen(this)) + 1, (choice,which) -> {
                choice.dismiss();
                if (Texts.choose(this, which == 0 ? Texts.SAME_AS_YOUTUBE : Texts.CODES.get(which - 1))) app.languageChanged();
            }).setNegativeButton("Cancel",null).create();
        dialog.show();
        return dialog;
    }

    private boolean allYouTubeLinksEnabled() {
        if (Build.VERSION.SDK_INT < 31) return false;
        try {
            android.content.pm.verify.domain.DomainVerificationManager manager =
                    getSystemService(android.content.pm.verify.domain.DomainVerificationManager.class);
            if (manager == null) return false;
            android.content.pm.verify.domain.DomainVerificationUserState state =
                    manager.getDomainVerificationUserState(getPackageName());
            if (state == null || !state.isLinkHandlingAllowed()) return false;
            for (String domain : new String[]{"youtube.com", "www.youtube.com", "m.youtube.com", "youtu.be"}) {
                Integer value = state.getHostToStateMap().get(domain);
                if (value == null || (value != android.content.pm.verify.domain.DomainVerificationUserState.DOMAIN_STATE_SELECTED
                        && value != android.content.pm.verify.domain.DomainVerificationUserState.DOMAIN_STATE_VERIFIED)) return false;
            }
            return true;
        } catch (Exception unavailable) {
            return false;
        }
    }

    private boolean maybeShowFirstLinkPrompt() {
        if (firstLinkPrompt != null && firstLinkPrompt.isShowing()) return true;
        SharedPreferences prefs = getSharedPreferences("onlytube", MODE_PRIVATE);
        if (prefs.getBoolean("linkSetupPromptShown", false)) return false;
        if (allYouTubeLinksEnabled()) {
            prefs.edit().putBoolean("linkSetupPromptShown", true).apply();
            return false;
        }
        firstLinkPrompt = new TubeDialog.Builder(this)
            .setTitle("Open YouTube links in OnlyTube")
            .setMessage("Turn on Open supported links and select the four YouTube addresses. If the YouTube app has them, turn off its supported links first.")
            .setPositiveButton("Enable links", (d,w) -> openAndroidLinkSettings())
            .setNegativeButton("Later", null)
            .create();
        firstLinkPrompt.setOnDismissListener(d -> {
            firstLinkPrompt = null;
            if (activityResumed && !isFinishing() && !isDestroyed()) updates.resume();
        });
        firstLinkPrompt.show();
        prefs.edit().putBoolean("linkSetupPromptShown", true).apply();
        return true;
    }

    private AlertDialog openLinkSettings() {
        return new TubeDialog.Builder(this).setTitle("Open YouTube links in OnlyTube")
            .setMessage("Turn on Open supported links and select the four YouTube addresses. If the YouTube app has them, turn off its supported links first.")
            .setPositiveButton("Enable links", leaves(this::openAndroidLinkSettings))
            .setNegativeButton("Close", null).show();
    }

    private void openAndroidLinkSettings() {
        Uri pkg = Uri.parse("package:" + getPackageName());
        try {
            if (Build.VERSION.SDK_INT >= 31) {
                startActivity(new Intent(android.provider.Settings.ACTION_APP_OPEN_BY_DEFAULT_SETTINGS, pkg));
                return;
            }
        } catch (ActivityNotFoundException | SecurityException unavailable) {
            // Fall back to the app info screen on devices with custom settings.
        }
        try {
            startActivity(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkg));
        } catch (ActivityNotFoundException | SecurityException unavailable) {
            Toast.makeText(this, Texts.t("Open Android Settings, then Apps > OnlyTube > Open by default."), Toast.LENGTH_LONG).show();
        }
    }

    private boolean startShare(String title, String text, String url) {
        if (isFinishing() || isDestroyed()) return false;
        String payload = text == null ? "" : text;
        if (isWebLink(url) && !payload.contains(url)) payload += payload.isEmpty() ? url : "\n" + url;
        if (payload.trim().isEmpty()) return false;
        Intent send = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, payload);
        if (title != null && !title.isEmpty()) send.putExtra(Intent.EXTRA_SUBJECT, title);
        try {
            startActivity(Intent.createChooser(send, Texts.t("Share")));
            return true;
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, Texts.t("No app is available to share this link"), Toast.LENGTH_SHORT).show();
            return false;
        }
    }

    private void extensions(Runnable back) {
        if (!app.ready) {
            Toast.makeText(this, Texts.t("Still loading. Try again in a moment."), Toast.LENGTH_SHORT).show();
            // After a start that took too long, this is the next try.
            app.installExtensions();
            if (back != null) back.run();
            return;
        }
        String[] keys = {"sponsorblock", "ublock", "background"};
        String[] names = {"SponsorBlock", "uBlock Origin", "Video Background Play Fix"};
        String[] uses = {"Skips sponsors inside videos", "Blocks ads", "Keeps videos playing in the background"};
        AlertDialog[] menu = new AlertDialog[1];
        SettingsList list = new SettingsList(this);
        list.group(null);
        for (int i = 0; i < keys.length; i++) {
            String key = keys[i], name = names[i];
            WebExtension extension = app.extensions.get(key);
            boolean on = extensionEnabled(extension);
            Switch toggle = list.toggle(R.drawable.ic_settings_shield, name, uses[i], "onlytube-extension-" + key, on);
            toggle.setOnCheckedChangeListener((button, checked) -> {
                if (!button.isEnabled()) return;
                button.setEnabled(false);
                app.setExtensionEnabled(key, checked, () -> extensionChanged(menu[0], back), () -> {
                    Toast.makeText(this, Texts.t("Could not change %s", name), Toast.LENGTH_SHORT).show();
                    extensionChanged(menu[0], back);
                });
            });
        }
        boolean options = false;
        for (int i = 0; i < keys.length; i++) {
            String name = names[i];
            WebExtension extension = app.extensions.get(keys[i]);
            // An extension has no options page while it is off.
            String url = extensionEnabled(extension) ? extension.metaData.optionsPageUrl : null;
            if (url == null) continue;
            if (!options) list.group("Options");
            options = true;
            list.entry(R.drawable.ic_settings_more, name, null, "onlytube-options-" + keys[i], () -> {
                menu[0].setOnDismissListener(null);
                menu[0].dismiss();
                optionsBack = () -> extensions(back);
                showExtension(name, url);
            });
        }
        menu[0] = openedDialog = new TubeDialog.Builder(this).setTitle("Extensions")
            .setSubtitle("Turning it on or off reloads the player").setView(list.view()).setPositiveButton("Done", null).create();
        menu[0].show();
        if (back != null) goesBack(menu[0], back);
    }

    /** The menu opens again with what is really on, unless it was closed while waiting. */
    private void extensionChanged(AlertDialog menu, Runnable back) {
        if (isFinishing() || isDestroyed() || menu == null || !menu.isShowing()) return;
        menu.setOnDismissListener(null);
        menu.dismiss();
        extensions(back);
    }

    private static boolean extensionEnabled(WebExtension extension) {
        return extension != null && extension.metaData != null && extension.metaData.disabledFlags == 0;
    }

    private void showExtension(String name, String url) {
        Uri origin = Uri.parse(url);
        if (!"moz-extension".equals(origin.getScheme()) || origin.getHost() == null) return;
        optionsPanel = new LinearLayout(this);
        optionsPanel.setOrientation(LinearLayout.VERTICAL);
        optionsPanel.setBackgroundColor(Theme.page);
        LinearLayout toolbar = new LinearLayout(this);
        toolbar.setGravity(Gravity.CENTER_VERTICAL);
        toolbar.setPadding(dp(16), 0, dp(8), 0);
        TextView heading = new TextView(this);
        heading.setText(name);
        heading.setTextSize(18);
        heading.setTextColor(Color.WHITE);
        toolbar.addView(heading, new LinearLayout.LayoutParams(0, -2, 1));
        Button done = new Button(this);
        done.setText(Texts.t("Done"));
        done.setAllCaps(false);
        TubeDialog.button(done, false);
        done.setOnClickListener(v -> leaveExtensionOptions());
        toolbar.addView(done);
        optionsPanel.addView(toolbar);
        optionsView = new GeckoView(this);
        optionsView.setBackgroundColor(Theme.page);
        optionsPanel.addView(optionsView, new LinearLayout.LayoutParams(-1, 0, 1));

        optionsSession = new GeckoSession();
        optionsSession.setPromptDelegate(app.session.getPromptDelegate());
        optionsSession.setNavigationDelegate(new GeckoSession.NavigationDelegate() {
            @Override public GeckoResult<AllowOrDeny> onLoadRequest(GeckoSession session, LoadRequest request) {
                Uri requested = Uri.parse(request.uri);
                if (origin.getScheme().equals(requested.getScheme()) && origin.getHost().equals(requested.getHost())) {
                    return GeckoResult.fromValue(AllowOrDeny.ALLOW);
                }
                if (request.hasUserGesture) ui.post(() -> openExternal(request.uri));
                return GeckoResult.fromValue(AllowOrDeny.DENY);
            }

            @Override public GeckoResult<GeckoSession> onNewSession(GeckoSession session, String uri) {
                Uri requested = Uri.parse(uri);
                if (origin.getScheme().equals(requested.getScheme()) && origin.getHost().equals(requested.getHost())) {
                    ui.post(() -> { if (optionsSession == session) session.loadUri(uri); });
                } else {
                    ui.post(() -> openExternal(uri));
                }
                return null;
            }
        });
        optionsSession.open(app.runtime);
        app.session.setFocused(false);
        root.addView(optionsPanel, new FrameLayout.LayoutParams(-1,-1));
        optionsView.setSession(optionsSession);
        optionsView.requestFocus();
        optionsSession.loadUri(url);
    }

    private void leaveExtensionOptions() {
        Runnable back = optionsBack;
        closeExtensionOptions();
        if (back != null) back.run();
    }

    private void closeExtensionOptions() {
        optionsBack = null;
        if (optionsSession == null) return;
        optionsView.releaseSession();
        optionsSession.close();
        root.removeView(optionsPanel);
        optionsSession = null;
        optionsView = null;
        optionsPanel = null;
        view.requestFocus();
    }

    @Override public void onBackPressed() {
        if (optionsSession != null) { leaveExtensionOptions(); return; }
        if (fullscreen) { app.session.exitFullScreen(); return; }
        if (app.canGoBack && app.videoPage) app.phoneUi.closeVideo();
        else if (app.canGoBack) app.session.goBack(); else if (!pictureInPicture.enter()) moveTaskToBack(true);
    }

    @Override protected void onUserLeaveHint() {
        super.onUserLeaveHint();
        pictureInPicture.leaving();
    }

    @Override public void onPictureInPictureModeChanged(boolean on, android.content.res.Configuration configuration) {
        super.onPictureInPictureModeChanged(on, configuration);
        EventLog.add("Picture-in-picture", on ? "opened" : stopped ? "closed" : "back to the app");
        if (on) {
            closeMenus();
            if (optionsSession != null) leaveExtensionOptions();
            hold(true);
        }
        app.phoneUi.sendPictureInPicture(on);
        if (on) keepHeldSoon();
        else if (stopped && held) letGo();
        if (!on && stopped) app.phoneUi.seen(false);
        // Closing the small window ends the video; opening the app from it does not.
        if (!on && stopped) app.pauseVideo();
    }

    @Override protected void onStart() {
        super.onStart();
        stopped = false;
        app.phoneUi.seen(true);
        // The small window comes back after the screen was off, without the app being in front.
        if (isInPictureInPictureMode()) hold(true);
    }

    @Override protected void onResume() {
        super.onResume();
        activityResumed = true;
        if (!maybeShowFirstLinkPrompt()) updates.resume();
        startService(new Intent(this, TaskLifecycleService.class));
        app.session.setPriorityHint(GeckoSession.PRIORITY_HIGH);
        if (held) hold(false);
        startupRetried = false;
        if (!app.session.isOpen() && app.navigationStarted) reloadBrowser("back on screen after the browser stopped");
        attachPage();
        showStartupState();
        watchStartup();
        watchNetwork(true);
        if (optionsSession == null) app.session.setFocused(true);
        else optionsSession.setFocused(true);
    }
    @Override protected void onPause() {
        activityResumed = false;
        ui.removeCallbacks(startupWatchdog);
        watchNetwork(false);
        updates.pause();
        if (isInPictureInPictureMode() || optionsSession == null && pictureInPicture.holds()) hold(true);
        else app.session.setFocused(false);
        if (optionsSession != null) optionsSession.setFocused(false);
        super.onPause();
    }
    @Override protected void onStop() {
        stopped = true;
        if (held) {
            // Android also stops the app in between, while the small window opens. That it was closed is told right after this.
            boolean opening = isInPictureInPictureMode() && screenOn();
            EventLog.i("OnlyTube", "Stopped with a video, small window " + (opening ? "stays" : "gone"));
            if (opening) keepHeldSoon(); else letGo();
        }
        if (!isInPictureInPictureMode() || !screenOn()) app.phoneUi.seen(false);
        if (!app.playing) app.session.setPriorityHint(GeckoSession.PRIORITY_DEFAULT);
        super.onStop();
    }
    @Override protected void onDestroy() {
        activityResumed = false;
        if (firstLinkPrompt != null) firstLinkPrompt.dismiss();
        if (loadProblem != null) loadProblem.dismiss();
        closeMenus();
        updates.close();
        ui.removeCallbacksAndMessages(null);
        closeExtensionOptions();
        view.releaseSession();
        if (app.activity.get() == this) {
            app.activity.clear(); app.session.setNavigationDelegate(null); app.session.setContentDelegate(null); app.session.setProgressDelegate(null); app.session.setPromptDelegate(null);
            app.session.setPermissionDelegate(null);
        }
        super.onDestroy();
        if (isFinishing() && !isChangingConfigurations()) app.closeApp();
    }
}
