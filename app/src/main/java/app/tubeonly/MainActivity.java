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
    private TubeApp app;
    private GeckoView view;
    private FrameLayout root;
    private LinearLayout startup;
    private TextView startupStatus;
    private boolean fullscreen;
    private GeckoSession optionsSession;
    private GeckoView optionsView;
    private LinearLayout optionsPanel;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private UpdateChecker updates;
    private AlertDialog firstLinkPrompt;
    private boolean activityResumed;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        updates = new UpdateChecker(this);
        app = (TubeApp)getApplication();
        app.activity = new WeakReference<>(this);
        root = new FrameLayout(this); root.setBackgroundColor(Color.rgb(15,15,15));
        view = new GeckoView(this);
        view.setBackgroundColor(Color.rgb(15,15,15));
        root.addView(view, new FrameLayout.LayoutParams(-1,-1));
        startup = new LinearLayout(this);
        startup.setOrientation(LinearLayout.VERTICAL);
        startup.setGravity(Gravity.CENTER);
        startup.setPadding(dp(24), dp(24), dp(24), dp(24));
        startup.setBackgroundColor(Color.rgb(15,15,15));
        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.loading_logo);
        logo.setContentDescription("OnlyTube play logo");
        LinearLayout.LayoutParams logoSize = new LinearLayout.LayoutParams(dp(96), dp(96));
        logoSize.bottomMargin = dp(20);
        startup.addView(logo, logoSize);
        ImageView wordmark = new ImageView(this);
        wordmark.setImageResource(R.drawable.onlytube_wordmark);
        wordmark.setScaleType(ImageView.ScaleType.FIT_CENTER);
        wordmark.setContentDescription("OnlyTube");
        startup.addView(wordmark, new LinearLayout.LayoutParams(dp(240), dp(64)));
        startupStatus = new TextView(this);
        startupStatus.setTextColor(Color.rgb(148,158,168));
        startupStatus.setTextSize(14);
        startupStatus.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams statusSize = new LinearLayout.LayoutParams(-1, -2);
        statusSize.topMargin = dp(20);
        startup.addView(startupStatus, statusSize);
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
        view.coverUntilFirstPaint(Color.rgb(15,15,15));
        app.session.setNavigationDelegate(new GeckoSession.NavigationDelegate() {
            @Override public void onLocationChange(GeckoSession session, String url,
                    List<GeckoSession.PermissionDelegate.ContentPermission> permissions, Boolean hasGesture) {
                Uri location = url == null ? Uri.EMPTY : Uri.parse(url);
                app.homePage = "https".equals(location.getScheme()) && "m.youtube.com".equals(location.getHost())
                        && "/".equals(location.getPath());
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
                runOnUiThread(() -> new AlertDialog.Builder(MainActivity.this)
                    .setTitle("Couldn't load YouTube")
                    .setMessage("Check your connection, then try again.")
                    .setPositiveButton("Retry", (d,w) -> app.session.reload())
                    .setNegativeButton("Close", null).show());
                return null;
            }
        });
        app.session.setContentDelegate(new GeckoSession.ContentDelegate() {
            @Override public void onFirstContentfulPaint(GeckoSession s) {
                app.pagePainted = true; showStartupState();
            }
            @Override public void onPaintStatusReset(GeckoSession s) {
                view.coverUntilFirstPaint(Color.rgb(15,15,15));
            }
            @Override public void onFullScreen(GeckoSession s, boolean enabled) {
                setPlayerFullscreen(enabled);
            }
            @Override public void onCrash(GeckoSession s) {
                new AlertDialog.Builder(MainActivity.this).setTitle("Playback stopped")
                    .setMessage("The browser engine stopped. Reopen OnlyTube to continue; your sign-in is saved.")
                    .setPositiveButton("Close", (d,w) -> { finishAndRemoveTask(); android.os.Process.killProcess(android.os.Process.myPid()); }).show();
            }
        });
        app.session.setProgressDelegate(new GeckoSession.ProgressDelegate() {
            @Override public void onPageStop(GeckoSession s, boolean success) {
                // Error pages may not send a contentful-paint event.
                if (!success) { app.pagePainted = true; showStartupState(); }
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
                new AlertDialog.Builder(MainActivity.this).setTitle(p.title).setMessage(p.message)
                    .setPositiveButton("OK", (d,w) -> result.complete(p.dismiss()))
                    .setOnCancelListener(d -> result.complete(p.dismiss())).show();
                return result;
            }
            @Override public GeckoResult<PromptResponse> onButtonPrompt(GeckoSession s, ButtonPrompt p) {
                GeckoResult<PromptResponse> result = new GeckoResult<>();
                new AlertDialog.Builder(MainActivity.this).setTitle(p.title).setMessage(p.message)
                    .setPositiveButton("OK", (d,w) -> result.complete(p.confirm(ButtonPrompt.Type.POSITIVE)))
                    .setNegativeButton("Cancel", (d,w) -> result.complete(p.dismiss()))
                    .setOnCancelListener(d -> result.complete(p.dismiss())).show();
                return result;
            }
            @Override public GeckoResult<PromptResponse> onTextPrompt(GeckoSession s, TextPrompt p) {
                GeckoResult<PromptResponse> result = new GeckoResult<>();
                EditText text = new EditText(MainActivity.this); text.setText(p.defaultValue);
                new AlertDialog.Builder(MainActivity.this).setTitle(p.title).setMessage(p.message).setView(text)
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
                new AlertDialog.Builder(MainActivity.this).setTitle(p.title).setItems(labels, (d,w) -> {
                    if (choices.get(w).disabled) result.complete(p.dismiss());
                    else result.complete(p.confirm(choices.get(w)));
                }).setOnCancelListener(d -> result.complete(p.dismiss())).show();
                return result;
            }
        });
        showStartupState();
        handleIntent(getIntent());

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
        return isYouTubeHost(host) || host.equals("accounts.google.com") || host.equals("myaccount.google.com")
            || host.equals("consent.google.com") || host.equals("accounts.google.pt");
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
        catch (ActivityNotFoundException e) { Toast.makeText(this, "No browser available for this link", Toast.LENGTH_SHORT).show(); }
    }

    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }

    void setPlayerFullscreen(boolean enabled) {
        fullscreen = enabled;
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
        setRequestedOrientation(enabled ? android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            : android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED);
    }

    void showStartupState() {
        if (startup == null) return;
        startup.setVisibility(app.navigationStarted && app.pagePainted && app.error == null ? View.GONE : View.VISIBLE);
        startupStatus.setText(app.error != null ? app.error + "\n\nTap to retry" : "Loading…");
        startup.setOnClickListener(v -> { if (app.error != null) { app.installExtensions(); showStartupState(); } });
    }

    @Override protected void onNewIntent(Intent intent) { super.onNewIntent(intent); setIntent(intent); handleIntent(intent); }
    private void handleIntent(Intent intent) {
        if (intent == null) return;
        String action = intent.getAction();
        if ("app.tubeonly.SETTINGS".equals(action)) root.post(this::showSettings);
        if ("app.tubeonly.HOME".equals(action)) app.openIncomingLink("https://m.youtube.com/");
        String target = null;
        if (Intent.ACTION_VIEW.equals(action)) target = YouTubeLink.normalize(intent.getDataString());
        if (Intent.ACTION_SEND.equals(action)) target = YouTubeLink.fromSharedText(intent.getCharSequenceExtra(Intent.EXTRA_TEXT));
        if (target != null) {
            closeExtensionOptions();
            if (fullscreen) app.session.exitFullScreen();
            app.openIncomingLink(target);
        } else if (Intent.ACTION_VIEW.equals(action) || Intent.ACTION_SEND.equals(action)) {
            Toast.makeText(this, "No supported YouTube link found", Toast.LENGTH_SHORT).show();
        }
        intent.setAction(Intent.ACTION_MAIN);
        intent.setData(null);
        intent.removeExtra(Intent.EXTRA_TEXT);
    }

    void showSettings() {
        if (isFinishing() || isDestroyed() || fullscreen || optionsSession != null) return;
        String[] entries = {"Extensions", "About OnlyTube", "Check for updates", "Automatic updates", "Open YouTube links by default"};
        new AlertDialog.Builder(this).setTitle("OnlyTube settings").setItems(entries, (d, which) -> {
            if (which == 0) extensions();
            if (which == 1) new AlertDialog.Builder(this).setTitle("About OnlyTube 1.7.4")
                .setMessage("An independent mobile YouTube browser.\n\nGeckoView · Mozilla Public License 2.0\nuBlock Origin · GPLv3\nSponsorBlock · LGPLv3\nVideo Background Play Fix · MIT\n\nSponsorBlock sends the video's ID to sponsor.ajay.app to retrieve community skip segments.")
                .setPositiveButton("Close", null).show();
            if (which == 2) updates.check(true);
            if (which == 3) updates.preferences();
            if (which == 4) openLinkSettings();
        }).show();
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
        firstLinkPrompt = new AlertDialog.Builder(this)
            .setTitle("Open YouTube links in OnlyTube")
            .setMessage("Watch YouTube links from messages directly in OnlyTube. Tap Enable links, turn on Open supported links, and select all four YouTube domains. If another YouTube app owns the links, turn off its supported links first.")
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

    private void openLinkSettings() {
        new AlertDialog.Builder(this).setTitle("Open YouTube links in OnlyTube")
            .setMessage("Enable Open supported links in Android settings, then select youtube.com, www.youtube.com, m.youtube.com and youtu.be. Android may require you to disable those links for the official YouTube app first.")
            .setPositiveButton("Enable links", (d,w) -> openAndroidLinkSettings())
            .setNegativeButton("Later", null).show();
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
            Toast.makeText(this, "Open Android Settings, then Apps > OnlyTube > Open by default.", Toast.LENGTH_LONG).show();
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
            startActivity(Intent.createChooser(send, "Share"));
            return true;
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, "No app is available to share this link", Toast.LENGTH_SHORT).show();
            return false;
        }
    }

    private void extensions() {
        if (!app.ready) {
            Toast.makeText(this, "Extensions are still loading", Toast.LENGTH_SHORT).show();
            return;
        }
        String[] keys = {"sponsorblock", "ublock", "background"};
        String[] names = {"SponsorBlock", "uBlock Origin", "Video Background Play Fix"};
        String[] labels = names.clone();
        for (int i = 0; i < keys.length; i++) {
            WebExtension extension = app.extensions.get(keys[i]);
            labels[i] += extensionEnabled(extension) ? " · On" : " · Off";
        }
        new AlertDialog.Builder(this).setTitle("Extensions").setItems(labels, (d, which) ->
            extensionActions(keys[which], names[which])).setNegativeButton("Close", null).show();
    }

    private static boolean extensionEnabled(WebExtension extension) {
        return extension != null && extension.metaData != null && extension.metaData.disabledFlags == 0;
    }

    private void extensionActions(String key, String name) {
        WebExtension extension = app.extensions.get(key);
        if (extension == null || extension.metaData == null) return;
        boolean enabled = extensionEnabled(extension);
        String url = extension.metaData.optionsPageUrl;
        AlertDialog.Builder dialog = new AlertDialog.Builder(this).setTitle(name)
                .setMessage(enabled ? "Enabled" : "Disabled")
                .setNegativeButton("Back", (d, w) -> extensions())
                .setNeutralButton(enabled ? "Disable" : "Enable", (d, w) -> {
                    app.setExtensionEnabled(key, !enabled, () -> {
                        if (!isFinishing() && !isDestroyed()) extensions();
                    }, () -> Toast.makeText(this, "Could not change " + name, Toast.LENGTH_SHORT).show());
                });
        if (enabled && url != null) dialog.setPositiveButton("Options", (d, w) -> showExtension(name, url));
        dialog.show();
    }

    private void showExtension(String name, String url) {
        Uri origin = Uri.parse(url);
        if (!"moz-extension".equals(origin.getScheme()) || origin.getHost() == null) return;
        closeExtensionOptions();
        optionsPanel = new LinearLayout(this);
        optionsPanel.setOrientation(LinearLayout.VERTICAL);
        optionsPanel.setBackgroundColor(Color.rgb(15,15,15));
        LinearLayout toolbar = new LinearLayout(this);
        toolbar.setGravity(Gravity.CENTER_VERTICAL);
        toolbar.setPadding(dp(16), 0, dp(8), 0);
        TextView heading = new TextView(this);
        heading.setText(name);
        heading.setTextSize(18);
        heading.setTextColor(Color.WHITE);
        toolbar.addView(heading, new LinearLayout.LayoutParams(0, -2, 1));
        Button done = new Button(this);
        done.setText("Done");
        done.setOnClickListener(v -> closeExtensionOptions());
        toolbar.addView(done);
        optionsPanel.addView(toolbar);
        optionsView = new GeckoView(this);
        optionsView.setBackgroundColor(Color.rgb(15,15,15));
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

    private void closeExtensionOptions() {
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
        if (optionsSession != null) { closeExtensionOptions(); return; }
        if (fullscreen) { app.session.exitFullScreen(); return; }
        if (app.canGoBack) app.session.goBack(); else moveTaskToBack(true);
    }

    @Override protected void onResume() {
        super.onResume();
        activityResumed = true;
        if (!maybeShowFirstLinkPrompt()) updates.resume();
        startService(new Intent(this, TaskLifecycleService.class));
        app.session.setPriorityHint(GeckoSession.PRIORITY_HIGH);
        app.session.setActive(true);
        if (optionsSession == null) app.session.setFocused(true);
        else optionsSession.setFocused(true);
    }
    @Override protected void onPause() {
        activityResumed = false;
        updates.pause();
        app.session.setFocused(false);
        if (optionsSession != null) optionsSession.setFocused(false);
        super.onPause();
    }
    @Override protected void onStop() {
        if (!app.playing) app.session.setPriorityHint(GeckoSession.PRIORITY_DEFAULT);
        super.onStop();
    }
    @Override protected void onDestroy() {
        activityResumed = false;
        if (firstLinkPrompt != null) firstLinkPrompt.dismiss();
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
