package app.tubeonly;

import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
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
    private boolean fullscreen, showingOptions;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private String optionsUrl;
    private UpdateChecker updates;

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
            @Override public void onLocationChange(GeckoSession s, String url, List<GeckoSession.PermissionDelegate.ContentPermission> permissions, Boolean hasGesture) {
                if (url != null && allowed(url)) showingOptions = false;
            }
            @Override public void onCanGoBack(GeckoSession s, boolean value) { app.canGoBack = value; }
            @Override public GeckoResult<AllowOrDeny> onLoadRequest(GeckoSession s, LoadRequest request) {
                if (allowed(request.uri) || (showingOptions && optionsUrl != null && request.uri.startsWith(Uri.parse(optionsUrl).getScheme() + "://" + Uri.parse(optionsUrl).getHost() + "/"))) return GeckoResult.fromValue(AllowOrDeny.ALLOW);
                if (request.hasUserGesture) openExternal(request.uri);
                return GeckoResult.fromValue(AllowOrDeny.DENY);
            }
            @Override public GeckoResult<GeckoSession> onNewSession(GeckoSession s, String uri) {
                // Google sign-in links and YouTube links stay in this single persistent session.
                if (allowed(uri)) new Handler(Looper.getMainLooper()).post(() -> app.session.loadUri(uri));
                else openExternal(uri);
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
                // Some error/extension pages do not send a contentful-paint event.
                if (!success || showingOptions) { app.pagePainted = true; showStartupState(); }
            }
        });
        app.session.setPermissionDelegate(new GeckoSession.PermissionDelegate() {
            @Override public GeckoResult<Integer> onContentPermissionRequest(GeckoSession s, ContentPermission p) {
                boolean autoplay = p.permission == PERMISSION_AUTOPLAY_AUDIBLE || p.permission == PERMISSION_AUTOPLAY_INAUDIBLE;
                return GeckoResult.fromValue(autoplay ? ContentPermission.VALUE_ALLOW : ContentPermission.VALUE_DENY);
            }
        });
        app.session.setPromptDelegate(new GeckoSession.PromptDelegate() {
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
        return host.equals("youtube.com") || host.endsWith(".youtube.com") || host.equals("youtu.be")
            || host.equals("accounts.google.com") || host.equals("myaccount.google.com")
            || host.equals("consent.google.com") || host.equals("consent.youtube.com")
            || host.equals("accounts.google.pt");
    }

    private void openExternal(String url) {
        Uri uri = Uri.parse(url);
        if (!"https".equalsIgnoreCase(uri.getScheme()) && !"http".equalsIgnoreCase(uri.getScheme())) return;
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
        if ("app.tubeonly.SETTINGS".equals(intent.getAction())) root.post(this::settings);
        if ("app.tubeonly.HOME".equals(intent.getAction()) && app.ready) app.session.loadUri("https://m.youtube.com/");
        intent.setAction(Intent.ACTION_MAIN);
    }

    private void settings() {
        if (!app.ready) return;
        String[] entries = {"YouTube home", "uBlock Origin settings", "SponsorBlock settings", "Background playback", "About OnlyTube", "Check for updates"};
        new AlertDialog.Builder(this).setTitle("OnlyTube").setItems(entries, (d, which) -> {
            if (which == 0) app.session.loadUri("https://m.youtube.com/");
            if (which == 1) showExtension("ublock");
            if (which == 2) showExtension("sponsorblock");
            if (which == 3) new AlertDialog.Builder(this).setTitle("Background playback")
                .setMessage("A silent media player appears on the lock screen and in the notification shade during playback. You can pause and resume there. Paused controls remain available until the session ends. Swiping OnlyTube away from Recents stops playback and closes the app.")
                .setPositiveButton("App settings", (x,w) -> startActivity(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName()))))
                .setNegativeButton("Close", null).show();
            if (which == 5) updates.check(true);
            if (which == 4) new AlertDialog.Builder(this).setTitle("OnlyTube 1.6.1")
                .setMessage("An independent mobile YouTube browser. Not affiliated with YouTube or Google.\n\nGeckoView — Mozilla Public License 2.0\nuBlock Origin — GPLv3\nSponsorBlock — LGPLv3\nVideo Background Play Fix — MIT\n\nSponsorBlock sends the video's ID to sponsor.ajay.app to retrieve community skip segments.\n\nChecks for GitHub updates when opened and asks before downloading. Installation is confirmed by Android. Extension versions are bundled; uBlock filter lists update through uBlock itself.\n\nSource and license notices are provided with this app.")
                .setPositiveButton("Close", null).show();
        }).show();
    }

    private void showExtension(String key) {
        WebExtension ext = app.extensions.get(key);
        if (ext == null || ext.metaData == null || ext.metaData.optionsPageUrl == null) return;
        optionsUrl = ext.metaData.optionsPageUrl; showingOptions = true;
        app.session.loadUri(optionsUrl);
    }

    @Override public void onBackPressed() {
        if (showingOptions) {
            // Reattach normal delegates without destroying the persistent browser profile.
            showingOptions = false; app.session.loadUri("https://m.youtube.com/"); return;
        }
        if (fullscreen) { app.session.exitFullScreen(); return; }
        if (app.canGoBack) app.session.goBack(); else moveTaskToBack(true);
    }

    @Override public boolean onKeyLongPress(int keyCode, android.view.KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_BACK) { settings(); return true; }
        return super.onKeyLongPress(keyCode, event);
    }

    @Override protected void onResume() {
        super.onResume();
        updates.resume();
        startService(new Intent(this, TaskLifecycleService.class));
        app.session.setPriorityHint(GeckoSession.PRIORITY_HIGH);
        app.session.setActive(true);
        app.session.setFocused(true);
    }
    @Override protected void onPause() { updates.pause(); app.session.setFocused(false); super.onPause(); }
    @Override protected void onStop() {
        if (!app.playing) app.session.setPriorityHint(GeckoSession.PRIORITY_DEFAULT);
        super.onStop();
    }
    @Override protected void onDestroy() {
        updates.close();
        ui.removeCallbacksAndMessages(null);
        view.releaseSession();
        if (app.activity.get() == this) {
            app.activity.clear(); app.session.setNavigationDelegate(null); app.session.setContentDelegate(null); app.session.setProgressDelegate(null); app.session.setPromptDelegate(null);
            app.session.setPermissionDelegate(null);
        }
        super.onDestroy();
        if (isFinishing() && !isChangingConfigurations()) app.closeApp();
    }
}
