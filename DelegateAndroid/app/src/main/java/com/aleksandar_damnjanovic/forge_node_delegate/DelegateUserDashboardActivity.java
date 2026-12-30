package com.aleksandar_damnjanovic.forge_node_delegate;

import android.annotation.SuppressLint;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.net.http.SslError;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.webkit.ConsoleMessage;
import android.webkit.JavascriptInterface;
import android.webkit.SslErrorHandler;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import org.json.JSONObject;

import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Full-screen Android container for Forge Node User Dashboards (/u/<slug>),
 * pre-authenticating saved multi-user tokens and adapting layout to phone & tablet screens.
 */
public class DelegateUserDashboardActivity extends AppCompatActivity {

    public static final String EXTRA_PROFILE_ID = "profile_id";
    public static final String EXTRA_INLINE_PROFILE_JSON = "inline_profile_json";

    private DelegateSession session;
    private DelegateSession.DelegateProfile profile;
    private final DelegateApiClient apiClient = new DelegateApiClient();
    private final AtomicBoolean reauthAttempted = new AtomicBoolean(false);
    private volatile boolean activityDestroyed = false;

    private LinearLayout rootLayout;
    private LinearLayout headerLayout;
    private View dividerView;
    private ImageView btnBack;
    private ImageView btnStyle;
    private ImageView btnRefresh;
    private TextView txtTitle;
    private TextView txtSubtitle;
    private WebView webView;
    private ProgressBar progressBar;
  private DelegateTheme.StylePalette activePalette;
  private String serverThemeMode = DelegateTheme.STYLE_LIGHT;
  private volatile boolean cardFocusOpen = false;

    @SuppressLint({"SetJavaScriptEnabled", "AddJavascriptInterface"})
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        session = new DelegateSession(this);
        serverThemeMode = session.getAppStyle();
        activePalette = resolveActivePalette();
        DelegateTheme.applySystemBars(this, activePalette);

        String profileId = getIntent().getStringExtra(EXTRA_PROFILE_ID);
        profile = session.getProfileById(profileId);
        if (profile == null && getIntent() != null) {
            profile = DelegateSession.parseInlineProfile(getIntent().getStringExtra(EXTRA_INLINE_PROFILE_JSON));
        }
        if (profile == null || !profile.isUserDashboardProfile()) {
            Toast.makeText(this, "User dashboard configuration not found", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        buildUi();
        prepareAndLoadDashboard(false);
    }

    @Override
    public void onBackPressed() {
        if (cardFocusOpen && webView != null) {
            webView.evaluateJavascript("window.__udCloseCardFocus && window.__udCloseCardFocus();", null);
            return;
        }
        if (webView != null && webView.canGoBack()) {
            webView.goBack();
            return;
        }
        super.onBackPressed();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (webView != null) {
            webView.onResume();
            webView.resumeTimers();
            webView.evaluateJavascript("window.__udOnAppResume && window.__udOnAppResume();", null);
        }
    }

    @Override
    protected void onPause() {
        if (webView != null) {
            webView.onPause();
            webView.pauseTimers();
        }
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        activityDestroyed = true;
        if (webView != null) {
            try {
                webView.stopLoading();
                webView.removeJavascriptInterface("FnDelegateAndroid");
                webView.destroy();
            } catch (Exception ignored) {
            }
            webView = null;
        }
        super.onDestroy();
    }

    @SuppressLint({"SetJavaScriptEnabled", "AddJavascriptInterface"})
    private void buildUi() {
        DelegateTheme.StylePalette pal = activePalette != null ? activePalette : DelegateTheme.getPalette(DelegateTheme.STYLE_LIGHT);

        rootLayout = new LinearLayout(this);
        rootLayout.setOrientation(LinearLayout.VERTICAL);
        rootLayout.setBackgroundColor(Color.parseColor(pal.bgApp));

        // Compact Android Header
        headerLayout = new LinearLayout(this);
        headerLayout.setOrientation(LinearLayout.HORIZONTAL);
        headerLayout.setGravity(Gravity.CENTER_VERTICAL);
        headerLayout.setPadding(dp(12), dp(10), dp(12), dp(10));
        headerLayout.setBackgroundColor(Color.parseColor(pal.bgPanel));

        btnBack = DelegateTheme.makePapirusIconButton(
                this, R.drawable.ic_papirus_back, "Back",
                pal.bgHover, pal.border, 38, 38, 8);
        LinearLayout.LayoutParams backLp = new LinearLayout.LayoutParams(dp(38), dp(38));
        backLp.rightMargin = dp(10);
        btnBack.setLayoutParams(backLp);
        btnBack.setOnClickListener(v -> finish());
        headerLayout.addView(btnBack);

        ImageView badge = DelegateIcons.createBadgeView(this, profile.iconKey, 36);
        LinearLayout.LayoutParams badgeLp = new LinearLayout.LayoutParams(dp(36), dp(36));
        badgeLp.rightMargin = dp(10);
        badge.setLayoutParams(badgeLp);
        headerLayout.addView(badge);

        LinearLayout titleCol = new LinearLayout(this);
        titleCol.setOrientation(LinearLayout.VERTICAL);
        titleCol.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        txtTitle = new TextView(this);
        txtTitle.setText(profile.getDisplayTitle());
        txtTitle.setTextColor(Color.parseColor(pal.textMain));
        txtTitle.setTextSize(16f);
        txtTitle.setTypeface(Typeface.DEFAULT_BOLD);
        txtTitle.setSingleLine(true);
        titleCol.addView(txtTitle);

        txtSubtitle = new TextView(this);
        String slug = DelegateApiClient.normalizeDashboardSlug(profile.dashboardSlug);
        String host = DelegateApiClient.extractHost(profile.serverUrl);
        String userNote = "numpad".equalsIgnoreCase(profile.dashboardAuthMode)
                ? " · 🔒 Numpad"
                : ((profile.username != null && !profile.username.trim().isEmpty())
                ? (" · " + profile.username.trim())
                : " · public");
        txtSubtitle.setText("/u/" + slug + userNote + (host.isEmpty() ? "" : (" · " + host)));
        txtSubtitle.setTextColor(Color.parseColor(pal.textMuted));
        txtSubtitle.setTextSize(11.5f);
        txtSubtitle.setSingleLine(true);
        titleCol.addView(txtSubtitle);
        headerLayout.addView(titleCol);

        btnStyle = DelegateTheme.makePapirusIconButton(
                this, R.drawable.ic_del_palette, "Switch Visual Style",
                pal.bgHover, pal.border, 38, 38, 8);
        LinearLayout.LayoutParams stLp = new LinearLayout.LayoutParams(dp(38), dp(38));
        stLp.leftMargin = dp(8);
        btnStyle.setLayoutParams(stLp);
        btnStyle.setOnClickListener(v -> openDashboardStylePicker());
        headerLayout.addView(btnStyle);

        btnRefresh = DelegateTheme.makePapirusIconButton(
                this, R.drawable.ic_papirus_refresh, "Reload Dashboard",
                pal.bgHover, pal.border, 38, 38, 8);
        LinearLayout.LayoutParams refLp = new LinearLayout.LayoutParams(dp(38), dp(38));
        refLp.leftMargin = dp(6);
        btnRefresh.setLayoutParams(refLp);
        btnRefresh.setOnClickListener(v -> {
            reauthAttempted.set(false);
            prepareAndLoadDashboard(true);
        });
        headerLayout.addView(btnRefresh);

        if (profile.dashboardRequiresAuth || profile.ephemeral || (profile.username != null && !profile.username.trim().isEmpty())) {
            ImageView btnLogout = DelegateTheme.makePapirusIconButton(
                    this, R.drawable.ic_papirus_disconnect, "Sign Out",
                    DelegateTheme.BADGE_RED_BG, DelegateTheme.DANGER, 38, 38, 8);
            LinearLayout.LayoutParams loLp = new LinearLayout.LayoutParams(dp(38), dp(38));
            loLp.leftMargin = dp(6);
            btnLogout.setLayoutParams(loLp);
            btnLogout.setOnClickListener(v -> confirmLogout());
            headerLayout.addView(btnLogout);
        }

        rootLayout.addView(headerLayout);

        dividerView = new View(this);
        dividerView.setBackgroundColor(Color.parseColor(pal.border));
        dividerView.setLayoutParams(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(1)));
        rootLayout.addView(dividerView);

        FrameLayout contentHost = new FrameLayout(this);
        contentHost.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        webView = new WebView(this);
        webView.setBackgroundColor(Color.parseColor(pal.bgApp));
        webView.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        WebSettings ws = webView.getSettings();
        ws.setJavaScriptEnabled(true);
        ws.setDomStorageEnabled(true);
        ws.setCacheMode(WebSettings.LOAD_DEFAULT);
        ws.setUseWideViewPort(true);
        ws.setLoadWithOverviewMode(true);
        ws.setSupportZoom(true);
        ws.setBuiltInZoomControls(true);
        ws.setDisplayZoomControls(false);
        ws.setMixedContentMode(WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE);
        ws.setMediaPlaybackRequiresUserGesture(false);

        webView.addJavascriptInterface(new FnDelegateBridge(), "FnDelegateAndroid");

        webView.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onProgressChanged(WebView view, int newProgress) {
                if (progressBar == null) return;
                if (newProgress >= 100) {
                    progressBar.setVisibility(View.GONE);
                } else {
                    progressBar.setVisibility(View.VISIBLE);
                    progressBar.setProgress(newProgress);
                }
            }

            @Override
            public boolean onConsoleMessage(ConsoleMessage cm) {
                if (cm != null && cm.messageLevel() == ConsoleMessage.MessageLevel.ERROR) {
                    android.util.Log.w("FnDelegateWeb", cm.message() + " (" + cm.sourceId() + ":" + cm.lineNumber() + ")");
                }
                return super.onConsoleMessage(cm);
            }
        });

        final String expectedHost = DelegateApiClient.extractHost(profile.serverUrl);
        final Set<String> bundledVegaFiles = new HashSet<>(Arrays.asList(
                "vega.min.js",
                "vega-lite.min.js",
                "vega-embed.min.js",
                "vega-themes.min.js"
        ));
        webView.setWebViewClient(new WebViewClient() {
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                Uri uri = request != null ? request.getUrl() : null;
                String method = request != null ? request.getMethod() : null;
                if (uri != null && (method == null || "GET".equalsIgnoreCase(method))) {
                    String path = uri.getPath();
                    if (path != null && path.startsWith("/vendor/vega/")) {
                        String fileName = path.substring("/vendor/vega/".length());
                        if (bundledVegaFiles.contains(fileName)) {
                            try {
                                InputStream is = getAssets().open("vendor/vega/" + fileName);
                                Map<String, String> headers = new HashMap<>();
                                headers.put("Cache-Control", "public, max-age=2592000");
                                headers.put("Access-Control-Allow-Origin", "*");
                                return new WebResourceResponse("application/javascript", "UTF-8", 200, "OK", headers, is);
                            } catch (IOException ignored) {
                            }
                        }
                    }
                }
                return super.shouldInterceptRequest(view, request);
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                Uri uri = request != null ? request.getUrl() : null;
                if (uri == null) return false;
                String reqHost = uri.getHost();
                if (reqHost != null && expectedHost.equalsIgnoreCase(reqHost)) {
                    return false;
                }
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW, uri));
                } catch (Exception ignored) {
                }
                return true;
            }

            @Override
            public void onReceivedSslError(WebView view, SslErrorHandler handler, SslError error) {
                String url = error != null ? error.getUrl() : "";
                String sslHost = DelegateApiClient.extractHost(url);
                if (!expectedHost.isEmpty() && expectedHost.equalsIgnoreCase(sslHost)) {
                    handler.proceed();
                } else {
                    handler.cancel();
                }
            }

            @Override
            public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
                if (request != null && error != null) {
                    android.util.Log.w("FnDelegateWeb", "HTTP/WebView error on " + request.getUrl() + ": " + error.getDescription());
                }
            }
        });

        contentHost.addView(webView);

        progressBar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progressBar.setMax(100);
        progressBar.setVisibility(View.VISIBLE);
        FrameLayout.LayoutParams pbLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(3), Gravity.TOP);
        progressBar.setLayoutParams(pbLp);
        contentHost.addView(progressBar);

        rootLayout.addView(contentHost);
        setContentView(rootLayout);
        updateOrientationUi(getResources().getConfiguration().orientation);
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        updateOrientationUi(newConfig.orientation);
        if (webView != null) {
            webView.postDelayed(() -> {
                if (!activityDestroyed && webView != null) {
                    webView.evaluateJavascript("window.__udRefitLayouts && window.__udRefitLayouts();", null);
                }
            }, 180);
        }
    }

    private void updateOrientationUi(int orientation) {
        boolean landscape = orientation == Configuration.ORIENTATION_LANDSCAPE;
        if (headerLayout != null) {
            headerLayout.setVisibility(landscape ? View.GONE : View.VISIBLE);
        }
        if (dividerView != null) {
            dividerView.setVisibility(landscape ? View.GONE : View.VISIBLE);
        }
        if (getWindow() != null) {
            if (landscape) {
                getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
            } else {
                getWindow().clearFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
            }
        }
    }

    private DelegateTheme.StylePalette resolveActivePalette() {
        String pref = profile != null ? profile.dashboardPreferredStyle : "";
        if (pref != null && !pref.trim().isEmpty() && !"auto".equalsIgnoreCase(pref.trim())) {
            return DelegateTheme.getPalette(pref);
        }
        return DelegateTheme.getPalette(serverThemeMode);
    }

    private void applyNativePalette(DelegateTheme.StylePalette pal) {
        if (pal == null || activityDestroyed) return;
        activePalette = pal;
        DelegateTheme.applySystemBars(this, pal);
        if (rootLayout != null) rootLayout.setBackgroundColor(Color.parseColor(pal.bgApp));
        if (headerLayout != null) headerLayout.setBackgroundColor(Color.parseColor(pal.bgPanel));
        if (dividerView != null) dividerView.setBackgroundColor(Color.parseColor(pal.border));
        if (txtTitle != null) txtTitle.setTextColor(Color.parseColor(pal.textMain));
        if (txtSubtitle != null) txtSubtitle.setTextColor(Color.parseColor(pal.textMuted));
        if (btnBack != null) DelegateTheme.styleSurface(btnBack, pal.bgHover, pal.border, DelegateTheme.BTN_RADIUS_DP, 1, 1f);
        if (btnStyle != null) DelegateTheme.styleSurface(btnStyle, pal.bgHover, pal.border, DelegateTheme.BTN_RADIUS_DP, 1, 1f);
        if (btnRefresh != null) DelegateTheme.styleSurface(btnRefresh, pal.bgHover, pal.border, DelegateTheme.BTN_RADIUS_DP, 1, 1f);
        if (webView != null) webView.setBackgroundColor(Color.parseColor(pal.bgApp));
    }

    private void openDashboardStylePicker() {
        final String[] keys = new String[DelegateTheme.STYLE_KEYS.length + 1];
        final String[] labels = new String[DelegateTheme.STYLE_LABELS.length + 1];
        keys[0] = "auto";
        labels[0] = "Auto (Match Dashboard Default)";
        for (int i = 0; i < DelegateTheme.STYLE_KEYS.length; i++) {
            keys[i + 1] = DelegateTheme.STYLE_KEYS[i];
            labels[i + 1] = DelegateTheme.STYLE_LABELS[i];
        }
        String current = (profile.dashboardPreferredStyle == null || profile.dashboardPreferredStyle.trim().isEmpty())
                ? "auto"
                : profile.dashboardPreferredStyle.trim();
        int checked = 0;
        for (int i = 0; i < keys.length; i++) {
            if (keys[i].equalsIgnoreCase(current)) {
                checked = i;
                break;
            }
        }
        new android.app.AlertDialog.Builder(this)
                .setTitle("Dashboard Visual Style")
                .setSingleChoiceItems(labels, checked, (dialog, which) -> {
                    String chosen = keys[which];
                    profile.dashboardPreferredStyle = "auto".equals(chosen) ? "" : chosen;
                    if (!profile.ephemeral) {
                        session.updateProfile(profile);
                    }
                    applyNativePalette(resolveActivePalette());
                    dialog.dismiss();
                    prepareAndLoadDashboard(true);
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void prepareAndLoadDashboard(boolean forceReload) {
        final String baseUrl = DelegateApiClient.normalizeBaseUrl(profile.serverUrl);
        final String slug = DelegateApiClient.normalizeDashboardSlug(profile.dashboardSlug);
        String styleParam = (profile.dashboardPreferredStyle != null && !profile.dashboardPreferredStyle.trim().isEmpty())
                ? ("&style=" + android.net.Uri.encode(profile.dashboardPreferredStyle.trim()))
                : "";
        String reloadParam = forceReload ? "&reload=1" : "";
        final String targetUrl = baseUrl + "/u/" + slug + "?android=1" + styleParam + reloadParam;

        if (progressBar != null) {
            progressBar.setVisibility(View.VISIBLE);
            progressBar.setProgress(15);
        }

        new Thread(() -> {
            boolean launchNumpadGate = false;
            String gateNumpadId = profile.numpadId != null ? profile.numpadId : "";
            String gateNumpadName = profile.numpadName != null ? profile.numpadName : "";
            try {
                String knownHash = (!forceReload && profile.dashboardConfigJson != null && !profile.dashboardConfigJson.isEmpty())
                        ? profile.dashboardConfigHash : "";
                JSONObject respCfg = apiClient.getUserDashboardConfig(baseUrl, slug, profile.token, knownHash, forceReload);
                JSONObject effectiveCfg = respCfg;
                boolean reqAuth = respCfg.optBoolean("requiresAuth", false);
                boolean authed = respCfg.optBoolean("authenticated", !reqAuth);
                String authMode = respCfg.optString("authMode", reqAuth ? "credentials" : "none");
                String cfgHash = respCfg.optString("hash", "").trim();

                if (respCfg.optBoolean("unchanged", false)
                        && profile.dashboardConfigJson != null && !profile.dashboardConfigJson.isEmpty()) {
                    effectiveCfg = new JSONObject(profile.dashboardConfigJson);
                    reqAuth = respCfg.optBoolean("requiresAuth", effectiveCfg.optBoolean("requiresAuth", false));
                    authed = respCfg.optBoolean("authenticated", !reqAuth);
                    authMode = respCfg.optString("authMode", effectiveCfg.optString("authMode", reqAuth ? "credentials" : "none"));
                } else {
                    profile.dashboardConfigJson = respCfg.toString();
                    if (!cfgHash.isEmpty()) {
                        profile.dashboardConfigHash = cfgHash;
                    }
                }

                String title = effectiveCfg.optString("title", "").trim();
                profile.dashboardRequiresAuth = reqAuth;
                profile.dashboardAuthMode = authMode;
                if (!effectiveCfg.optString("numpadId", "").trim().isEmpty()) {
                    gateNumpadId = effectiveCfg.optString("numpadId", "").trim();
                    profile.numpadId = gateNumpadId;
                }
                if (!effectiveCfg.optString("numpadName", "").trim().isEmpty()) {
                    gateNumpadName = effectiveCfg.optString("numpadName", "").trim();
                    profile.numpadName = gateNumpadName;
                }
                if (!title.isEmpty()) {
                    profile.dashboardTitle = title;
                }
                JSONObject themeObj = effectiveCfg.optJSONObject("theme");
                if (themeObj != null) {
                    serverThemeMode = DelegateTheme.resolveStyleKey(themeObj.optString("mode", DelegateTheme.STYLE_LIGHT));
                }
                if ("numpad".equalsIgnoreCase(authMode) && !authed) {
                    profile.token = "";
                    if (!profile.ephemeral) {
                        session.updateProfile(profile);
                    }
                    launchNumpadGate = true;
                } else if (reqAuth && !authed && profile.username != null && !profile.username.trim().isEmpty()
                        && profile.password != null && !profile.password.isEmpty()) {
                    JSONObject loginRes = apiClient.loginUserDashboard(baseUrl, slug, profile.username, profile.password);
                    String newToken = loginRes.optString("token", "");
                    if (!newToken.isEmpty()) {
                        profile.token = newToken;
                    }
                    JSONObject dashObj = loginRes.optJSONObject("dashboard");
                    if (dashObj != null) {
                        profile.dashboardConfigJson = dashObj.toString();
                        String dh = dashObj.optString("hash", "").trim();
                        if (!dh.isEmpty()) {
                            profile.dashboardConfigHash = dh;
                        }
                        String t2 = dashObj.optString("title", "").trim();
                        if (!t2.isEmpty()) {
                            profile.dashboardTitle = t2;
                        }
                    }
                }
                if (!profile.ephemeral) {
                    session.updateProfile(profile);
                }
            } catch (Exception ignored) {
                if ("numpad".equalsIgnoreCase(profile.dashboardAuthMode)
                        && (profile.token == null || profile.token.isEmpty())
                        && !gateNumpadId.isEmpty()) {
                    launchNumpadGate = true;
                }
            }

            final boolean openNumpadNow = launchNumpadGate;
            final String finalNpId = gateNumpadId;
            final String finalNpName = gateNumpadName;

            runOnUiThread(() -> {
                if (activityDestroyed) return;
                if (openNumpadNow && !finalNpId.isEmpty()) {
                    openNumpadGateForDashboard(finalNpId, finalNpName);
                    return;
                }
                if (webView == null) return;
                applyNativePalette(resolveActivePalette());
                if (txtTitle != null) {
                    txtTitle.setText(profile.getDisplayTitle());
                }
                if (txtSubtitle != null) {
                    String host = DelegateApiClient.extractHost(profile.serverUrl);
                    String userNote = "numpad".equalsIgnoreCase(profile.dashboardAuthMode)
                            ? " · 🔒 Numpad"
                            : ((profile.username != null && !profile.username.trim().isEmpty())
                            ? (" · " + profile.username.trim())
                            : " · public");
                    txtSubtitle.setText("/u/" + slug + userNote + (host.isEmpty() ? "" : (" · " + host)));
                }
                if (forceReload) {
                    webView.getSettings().setCacheMode(WebSettings.LOAD_NO_CACHE);
                    webView.clearCache(true);
                } else {
                    webView.getSettings().setCacheMode(WebSettings.LOAD_DEFAULT);
                }
                if (forceReload && targetUrl.equals(webView.getUrl())) {
                    webView.reload();
                } else {
                    webView.loadUrl(targetUrl);
                }
            });
        }).start();
    }

    private void openNumpadGateForDashboard(String numpadId, String numpadName) {
        DelegateSession.DelegateProfile np = new DelegateSession.DelegateProfile();
        np.ephemeral = true;
        np.profileType = DelegateSession.DelegateProfile.TYPE_NUMPAD;
        np.serverUrl = profile.serverUrl;
        np.numpadId = numpadId;
        np.numpadName = (numpadName != null && !numpadName.trim().isEmpty())
                ? numpadName.trim()
                : profile.getDisplayTitle();
        np.numpadTargetType = "dashboard";
        np.numpadTargetLabel = profile.getDisplayTitle();
        np.iconKey = profile.iconKey;

        Intent intent = new Intent(this, DelegateNumpadActivity.class);
        intent.putExtra(DelegateNumpadActivity.EXTRA_INLINE_PROFILE_JSON, np.toJson().toString());
        startActivity(intent);
        finish();
    }

    private void confirmLogout() {
        DelegateDialogs.showConfirmDialog(
                this,
                R.drawable.ic_papirus_disconnect,
                DelegateTheme.DANGER,
                DelegateTheme.BADGE_RED_BG,
                "Sign Out of Dashboard",
                "Sign out of \"" + profile.getDisplayTitle() + "\" on this device?",
                "Sign Out",
                DelegateTheme.DANGER,
                () -> {
                    final String url = profile.serverUrl;
                    final String slug = profile.dashboardSlug;
                    final String tok = profile.token;
                    profile.token = "";
                    profile.password = "";
                    session.updateProfile(profile);
                    new Thread(() -> apiClient.logoutUserDashboard(url, slug, tok)).start();
                    if (webView != null) {
                        String cleanSlug = DelegateApiClient.normalizeDashboardSlug(slug);
                        webView.evaluateJavascript("localStorage.removeItem('forge_ud_token_" + cleanSlug + "');", null);
                    }
                    Toast.makeText(this, "Signed out", Toast.LENGTH_SHORT).show();
                    finish();
                }
        );
    }

    private final class FnDelegateBridge {
        @JavascriptInterface
        public String getToken() {
            return profile != null && profile.token != null ? profile.token : "";
        }

        @JavascriptInterface
        public String getStyleOverride() {
            return profile != null && profile.dashboardPreferredStyle != null ? profile.dashboardPreferredStyle : "";
        }

        @JavascriptInterface
        public void onFocusOpenChanged(boolean open) {
            cardFocusOpen = open;
        }

        @JavascriptInterface
        public void launchDashboardWidget(String widgetId) {
            if (activityDestroyed || profile == null || widgetId == null || widgetId.trim().isEmpty()) {
                return;
            }
            final String baseUrl = DelegateApiClient.normalizeBaseUrl(profile.serverUrl);
            final String slug = DelegateApiClient.normalizeDashboardSlug(profile.dashboardSlug);
            final String tok = profile.token;
            final String cleanWid = widgetId.trim();
            new Thread(() -> {
                try {
                    JSONObject resp = apiClient.launchUserDashboardWidget(baseUrl, slug, tok, cleanWid);
                    String targetType = resp.optString("targetType", "").toLowerCase(java.util.Locale.ROOT);
                    String token = resp.optString("token", "");
                    if ("delegate".equals(targetType)) {
                        JSONObject delObj = resp.optJSONObject("delegate");
                        if (delObj == null || token.isEmpty()) return;
                        DelegateSession.DelegateProfile target = new DelegateSession.DelegateProfile();
                        target.ephemeral = true;
                        target.profileType = DelegateSession.DelegateProfile.TYPE_DELEGATE;
                        target.serverUrl = profile.serverUrl;
                        target.username = resp.optString("username", profile.username);
                        target.token = token;
                        target.iconKey = profile.iconKey;
                        target.applyDelegateJson(delObj.toString(), resp.optString("hash", ""));
                        runOnUiThread(() -> {
                            if (activityDestroyed) return;
                            Intent intent = new Intent(DelegateUserDashboardActivity.this, DelegateDashboardActivity.class);
                            intent.putExtra(DelegateDashboardActivity.EXTRA_INLINE_PROFILE_JSON, target.toJson().toString());
                            startActivity(intent);
                        });
                    } else if ("viz2d".equals(targetType)) {
                        JSONObject vizObj = resp.optJSONObject("visual");
                        if (vizObj == null || token.isEmpty()) return;
                        DelegateSession.DelegateProfile target = new DelegateSession.DelegateProfile();
                        target.ephemeral = true;
                        target.profileType = DelegateSession.DelegateProfile.TYPE_VISUAL;
                        target.serverUrl = profile.serverUrl;
                        target.username = resp.optString("username", profile.username);
                        target.token = token;
                        target.iconKey = profile.iconKey;
                        target.visualSetName = vizObj.optString("name", "2D Visual");
                        target.delegateName = target.visualSetName;
                        target.visualJson = vizObj.toString();
                        target.visualHash = resp.optString("hash", "");
                        runOnUiThread(() -> {
                            if (activityDestroyed) return;
                            Intent intent = new Intent(DelegateUserDashboardActivity.this, DelegateVisualActivity.class);
                            intent.putExtra(DelegateVisualActivity.EXTRA_INLINE_PROFILE_JSON, target.toJson().toString());
                            startActivity(intent);
                        });
                    }
                } catch (Exception e) {
                    runOnUiThread(() -> {
                        if (!activityDestroyed) {
                            Toast.makeText(DelegateUserDashboardActivity.this,
                                    "Could not open widget: " + e.getMessage(), Toast.LENGTH_SHORT).show();
                        }
                    });
                }
            }).start();
        }

        @JavascriptInterface
        public void onTokenUpdated(String newToken) {
            if (profile == null || newToken == null) return;
            profile.token = newToken.trim();
            profile.dashboardRequiresAuth = !profile.token.isEmpty();
            if (!profile.ephemeral && !"numpad".equalsIgnoreCase(profile.dashboardAuthMode)) {
                session.updateProfile(profile);
            }
        }

        @JavascriptInterface
        public void onTitleChanged(String title) {
            if (profile == null || title == null) return;
            String clean = title.trim();
            if (!clean.isEmpty() && !clean.equals(profile.dashboardTitle)) {
                profile.dashboardTitle = clean;
                session.updateProfile(profile);
                runOnUiThread(() -> {
                    if (!activityDestroyed && txtTitle != null) {
                        txtTitle.setText(clean);
                    }
                });
            }
        }

        @JavascriptInterface
        public void onAuthExpired() {
            if (activityDestroyed || profile == null) return;
            profile.token = "";
            if (!profile.ephemeral) {
                session.updateProfile(profile);
            }
            if ("numpad".equalsIgnoreCase(profile.dashboardAuthMode)
                    && profile.numpadId != null && !profile.numpadId.trim().isEmpty()) {
                runOnUiThread(() -> {
                    if (!activityDestroyed) {
                        openNumpadGateForDashboard(profile.numpadId, profile.numpadName);
                    }
                });
                return;
            }
            if (profile.username != null && !profile.username.trim().isEmpty()
                    && profile.password != null && !profile.password.isEmpty()
                    && reauthAttempted.compareAndSet(false, true)) {
                prepareAndLoadDashboard(true);
            }
        }
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
