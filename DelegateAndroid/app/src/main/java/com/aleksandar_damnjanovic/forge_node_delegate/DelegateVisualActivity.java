package com.aleksandar_damnjanovic.forge_node_delegate;

import android.app.AlertDialog;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Interactive 2D Visual viewer for FN Delegate Android.
 * Supports widescreen / landscape rotation, multi-set bottom switching,
 * real-time MQTT telemetry for sensors & variables, and forceVar-only control
 * of switches and interactive elements without needing a [DELEGATE] block.
 */
public class DelegateVisualActivity extends AppCompatActivity {

    public static final String EXTRA_PROFILE_ID = "profile_id";
    public static final String EXTRA_INLINE_PROFILE_JSON = "inline_profile_json";

    private DelegateSession session;
    private DelegateSession.DelegateProfile profile;
    private final DelegateApiClient apiClient = new DelegateApiClient();
    private final AtomicBoolean reauthInProgress = new AtomicBoolean(false);
    private volatile boolean activityDestroyed = false;

    private FrameLayout rootLayout;
    private LinearLayout floatingMenuBtn;
    private View floatingStatusDot;
    private TextView txtSetToastPill;
    private FrameLayout stageContainer;
    private FrameLayout imageBox;
    private ImageView bgImageView;
    private FrameLayout pinsLayer;
    private LinearLayout placeholderOverlay;
    private TextView txtPlaceholder;
    private ProgressBar loadingSpinner;

    private String visualTitle = "";
    private String statusSummaryText = "● Connecting...";
    private String statusColorHex = DelegateTheme.WARNING;
    private boolean keepScreenFull = true;
    private final Runnable hideFloatingBtnRunnable = this::hideFloatingMenuButton;
    private final Runnable hideSetToastRunnable = this::hideSetToastPill;

    private JSONObject currentVisualObj;
    private final List<JSONObject> pagesList = new ArrayList<>();
    private final Map<Integer, JSONObject> nodeMetaByIndex = new HashMap<>();
    private final ConcurrentHashMap<String, String> liveValues = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, JSONObject> topicActivity = new ConcurrentHashMap<>();
    private final Map<String, Bitmap> bitmapCache = new ConcurrentHashMap<>();
    private final Map<String, String> bitmapHashCache = new ConcurrentHashMap<>();
    private final Map<String, Boolean> fetchingImages = new ConcurrentHashMap<>();
    private final List<Runnable> activeDialogRefreshes = new ArrayList<>();

    private String cacheScopeKey = "default";
    private volatile boolean bypassDiskCacheOnce = false;
    private int activePageIndex = 0;
    private Bitmap activeBitmap = null;
    private volatile boolean mqttConnected = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        session = new DelegateSession(this);
        DelegateTheme.applyLightSystemBars(this);
        if (getWindow() != null) {
            getWindow().setStatusBarColor(Color.parseColor("#E6ECF7"));
            getWindow().setNavigationBarColor(Color.parseColor("#E6ECF7"));
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        }

        String profileId = getIntent().getStringExtra(EXTRA_PROFILE_ID);
        profile = session.getProfileById(profileId);
        if (profile == null && getIntent() != null) {
            profile = DelegateSession.parseInlineProfile(getIntent().getStringExtra(EXTRA_INLINE_PROFILE_JSON));
        }
        if (profile == null || !profile.isVisualProfile()) {
            Toast.makeText(this, "2D Visual configuration not found", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }
        cacheScopeKey = VisualDiskCache.resolveScopeKey(profile);
        visualTitle = profile.getDisplayTitle();

        buildUi();
        parseAndApplyVisualJson(profile.visualJson, true);
        startConnectionAndLoad();
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        stageContainer.post(this::layoutImageBoxToStage);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (profile != null && profile.token != null && !profile.token.isEmpty()) {
            startStream();
            refreshConfigAndPoll();
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        apiClient.stopVisualStream();
    }

    @Override
    protected void onDestroy() {
        activityDestroyed = true;
        apiClient.stopVisualStream();
        super.onDestroy();
    }

    private void buildUi() {
        rootLayout = new FrameLayout(this);
        rootLayout.setBackgroundColor(Color.parseColor("#E6ECF7"));
        rootLayout.setLayoutParams(new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // Full-screen stage container - fills entire screen across portrait and landscape while preserving image aspect ratio
        stageContainer = new StageFrameLayout(this);
        stageContainer.setBackgroundColor(Color.parseColor("#E6ECF7"));
        stageContainer.setClipChildren(false);
        stageContainer.setClipToPadding(false);
        stageContainer.setLayoutParams(new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        stageContainer.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if ((r - l) != (or - ol) || (b - t) != (ob - ot)) {
                stageContainer.post(this::layoutImageBoxToStage);
            }
        });

        imageBox = new FrameLayout(this);
        imageBox.setClipChildren(false);
        imageBox.setClipToPadding(false);
        imageBox.setVisibility(View.GONE);
        FrameLayout.LayoutParams boxLp = new FrameLayout.LayoutParams(dp(200), dp(200), Gravity.CENTER);
        imageBox.setLayoutParams(boxLp);

        bgImageView = new ImageView(this);
        bgImageView.setScaleType(ImageView.ScaleType.FIT_XY);
        bgImageView.setLayoutParams(new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        imageBox.addView(bgImageView);

        pinsLayer = new FrameLayout(this);
        pinsLayer.setClipChildren(false);
        pinsLayer.setClipToPadding(false);
        pinsLayer.setLayoutParams(new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        imageBox.addView(pinsLayer);

        stageContainer.addView(imageBox);

        placeholderOverlay = new LinearLayout(this);
        placeholderOverlay.setOrientation(LinearLayout.VERTICAL);
        placeholderOverlay.setGravity(Gravity.CENTER);
        placeholderOverlay.setPadding(dp(24), dp(24), dp(24), dp(24));
        placeholderOverlay.setLayoutParams(new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        loadingSpinner = new ProgressBar(this);
        loadingSpinner.setLayoutParams(new LinearLayout.LayoutParams(dp(36), dp(36)));
        placeholderOverlay.addView(loadingSpinner);

        txtPlaceholder = new TextView(this);
        txtPlaceholder.setText("Loading 2D visual...");
        txtPlaceholder.setTextColor(Color.parseColor(DelegateTheme.TEXT_MUTED));
        txtPlaceholder.setTextSize(14f);
        txtPlaceholder.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams phLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        phLp.topMargin = dp(10);
        txtPlaceholder.setLayoutParams(phLp);
        placeholderOverlay.addView(txtPlaceholder);

        stageContainer.addView(placeholderOverlay);
        rootLayout.addView(stageContainer);

        // Floating Menu button (hidden by default; appears when user taps on screen)
        floatingMenuBtn = new LinearLayout(this);
        floatingMenuBtn.setOrientation(LinearLayout.HORIZONTAL);
        floatingMenuBtn.setGravity(Gravity.CENTER_VERTICAL);
        floatingMenuBtn.setPadding(dp(14), dp(9), dp(14), dp(9));
        floatingMenuBtn.setElevation(dp(8));
        floatingMenuBtn.setVisibility(View.GONE);
        GradientDrawable floatBg = new GradientDrawable();
        floatBg.setColor(Color.parseColor("#E0151B26"));
        floatBg.setCornerRadius(dp(999));
        floatBg.setStroke(dp(1), Color.parseColor("#475569"));
        floatingMenuBtn.setBackground(floatBg);

        floatingStatusDot = new View(this);
        GradientDrawable dotBg = new GradientDrawable();
        dotBg.setShape(GradientDrawable.OVAL);
        dotBg.setColor(Color.parseColor(statusColorHex));
        floatingStatusDot.setBackground(dotBg);
        LinearLayout.LayoutParams dotLp = new LinearLayout.LayoutParams(dp(8), dp(8));
        dotLp.rightMargin = dp(8);
        floatingStatusDot.setLayoutParams(dotLp);
        floatingMenuBtn.addView(floatingStatusDot);

        TextView tvMenuLbl = new TextView(this);
        tvMenuLbl.setText("☰  Menu");
        tvMenuLbl.setTextColor(Color.parseColor("#FFFFFF"));
        tvMenuLbl.setTextSize(13.5f);
        tvMenuLbl.setTypeface(Typeface.DEFAULT_BOLD);
        floatingMenuBtn.addView(tvMenuLbl);

        FrameLayout.LayoutParams fbLp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP | Gravity.END);
        fbLp.setMargins(dp(14), dp(14), dp(14), dp(14));
        floatingMenuBtn.setLayoutParams(fbLp);
        floatingMenuBtn.setOnClickListener(v -> {
            floatingMenuBtn.removeCallbacks(hideFloatingBtnRunnable);
            openFloatingMenuDialog();
        });
        rootLayout.addView(floatingMenuBtn);

        // Transient swipe indicator pill (shown briefly on set swipe, takes zero permanent space)
        txtSetToastPill = new TextView(this);
        txtSetToastPill.setTextColor(Color.parseColor("#FFFFFF"));
        txtSetToastPill.setTextSize(12.5f);
        txtSetToastPill.setTypeface(Typeface.DEFAULT_BOLD);
        txtSetToastPill.setPadding(dp(14), dp(7), dp(14), dp(7));
        txtSetToastPill.setElevation(dp(6));
        txtSetToastPill.setVisibility(View.GONE);
        GradientDrawable stBg = new GradientDrawable();
        stBg.setColor(Color.parseColor("#CC151B26"));
        stBg.setCornerRadius(dp(999));
        stBg.setStroke(dp(1), Color.parseColor("#475569"));
        txtSetToastPill.setBackground(stBg);
        FrameLayout.LayoutParams stLp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        stLp.bottomMargin = dp(18);
        txtSetToastPill.setLayoutParams(stLp);
        rootLayout.addView(txtSetToastPill);

        setContentView(rootLayout);
    }

    private class StageFrameLayout extends FrameLayout {
        private final int touchSlop;
        private float downX;
        private float downY;
        private boolean interceptingSwipe;

        StageFrameLayout(android.content.Context ctx) {
            super(ctx);
            touchSlop = ViewConfiguration.get(ctx).getScaledTouchSlop();
        }

        @Override
        public boolean onInterceptTouchEvent(MotionEvent ev) {
            int action = ev.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                downX = ev.getX();
                downY = ev.getY();
                interceptingSwipe = false;
                return false;
            }
            if (action == MotionEvent.ACTION_MOVE) {
                float dx = ev.getX() - downX;
                float dy = ev.getY() - downY;
                if (pagesList.size() > 1
                        && Math.abs(dx) > touchSlop * 1.35f
                        && Math.abs(dx) > Math.abs(dy) * 1.25f) {
                    interceptingSwipe = true;
                    return true;
                }
            } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                interceptingSwipe = false;
            }
            return false;
        }

        @Override
        public boolean onTouchEvent(MotionEvent ev) {
            int action = ev.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                downX = ev.getX();
                downY = ev.getY();
                return true;
            }
            if (action == MotionEvent.ACTION_MOVE) {
                if (pagesList.size() > 1 && imageBox != null && imageBox.getVisibility() == View.VISIBLE) {
                    float dx = ev.getX() - downX;
                    float dy = ev.getY() - downY;
                    if (interceptingSwipe || (Math.abs(dx) > touchSlop && Math.abs(dx) > Math.abs(dy))) {
                        interceptingSwipe = true;
                        imageBox.setTranslationX(dx * 0.25f);
                    }
                }
                return true;
            }
            if (action == MotionEvent.ACTION_UP) {
                float dx = ev.getX() - downX;
                float dy = ev.getY() - downY;
                float swipeThreshold = Math.max(dp(48), Math.max(1, getWidth()) * 0.14f);
                if (pagesList.size() > 1
                        && Math.abs(dx) > swipeThreshold
                        && Math.abs(dx) > Math.abs(dy)) {
                    if (dx < 0) {
                        // Swipe right-to-left -> next set
                        switchToPageWithAnim(activePageIndex + 1, 1);
                    } else {
                        // Swipe left-to-right -> previous set
                        switchToPageWithAnim(activePageIndex - 1, -1);
                    }
                } else {
                    if (imageBox != null) {
                        imageBox.animate().translationX(0f).setDuration(140).start();
                    }
                    if (!interceptingSwipe
                            && Math.abs(dx) <= touchSlop * 1.5f
                            && Math.abs(dy) <= touchSlop * 1.5f) {
                        toggleFloatingMenuButton();
                    }
                }
                interceptingSwipe = false;
                return true;
            }
            if (action == MotionEvent.ACTION_CANCEL) {
                if (imageBox != null) {
                    imageBox.animate().translationX(0f).setDuration(140).start();
                }
                interceptingSwipe = false;
                return true;
            }
            return super.onTouchEvent(ev);
        }
    }

    private void toggleFloatingMenuButton() {
        if (floatingMenuBtn == null) return;
        floatingMenuBtn.removeCallbacks(hideFloatingBtnRunnable);
        if (floatingMenuBtn.getVisibility() == View.VISIBLE) {
            hideFloatingMenuButton();
        } else {
            showFloatingMenuButtonTemporarily();
        }
    }

    private void showFloatingMenuButtonTemporarily() {
        if (floatingMenuBtn == null || activityDestroyed) return;
        floatingMenuBtn.removeCallbacks(hideFloatingBtnRunnable);
        if (floatingMenuBtn.getVisibility() != View.VISIBLE) {
            floatingMenuBtn.setAlpha(0f);
            floatingMenuBtn.setVisibility(View.VISIBLE);
            floatingMenuBtn.animate().alpha(1f).setDuration(160).start();
        }
        floatingMenuBtn.postDelayed(hideFloatingBtnRunnable, 4500);
    }

    private void hideFloatingMenuButton() {
        if (floatingMenuBtn == null || activityDestroyed) return;
        floatingMenuBtn.removeCallbacks(hideFloatingBtnRunnable);
        if (floatingMenuBtn.getVisibility() == View.VISIBLE) {
            floatingMenuBtn.animate().alpha(0f).setDuration(160).withEndAction(() -> {
                if (!activityDestroyed && floatingMenuBtn != null) {
                    floatingMenuBtn.setVisibility(View.GONE);
                }
            }).start();
        }
    }

    private void showSetIndicatorBriefly(String prefixNote) {
        if (txtSetToastPill == null || pagesList.isEmpty() || activityDestroyed) return;
        txtSetToastPill.removeCallbacks(hideSetToastRunnable);
        JSONObject p = pagesList.get(activePageIndex);
        String pageName = p.optString("name", "Set " + (activePageIndex + 1)).trim();
        if (pageName.isEmpty()) pageName = "Set " + (activePageIndex + 1);
        String text = (prefixNote != null && !prefixNote.isEmpty() ? prefixNote + " · " : "")
                + (activePageIndex + 1) + " / " + pagesList.size() + " · " + pageName;
        txtSetToastPill.setText(text);
        txtSetToastPill.setAlpha(1f);
        txtSetToastPill.setVisibility(View.VISIBLE);
        txtSetToastPill.postDelayed(hideSetToastRunnable, 1800);
    }

    private void hideSetToastPill() {
        if (txtSetToastPill == null || activityDestroyed) return;
        txtSetToastPill.animate().alpha(0f).setDuration(220).withEndAction(() -> {
            if (!activityDestroyed && txtSetToastPill != null) {
                txtSetToastPill.setVisibility(View.GONE);
            }
        }).start();
    }

    private void openFloatingMenuDialog() {
        ScrollView scroll = new ScrollView(this);
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(20), dp(18), dp(20), dp(10));

        TextView tvTitle = new TextView(this);
        tvTitle.setText(visualTitle.isEmpty() ? profile.getDisplayTitle() : visualTitle);
        tvTitle.setTextSize(19f);
        tvTitle.setTypeface(Typeface.DEFAULT_BOLD);
        tvTitle.setTextColor(Color.parseColor(DelegateTheme.TEXT_MAIN));
        body.addView(tvTitle);

        TextView tvStatus = new TextView(this);
        tvStatus.setText(statusSummaryText);
        tvStatus.setTextSize(13f);
        tvStatus.setTypeface(Typeface.DEFAULT_BOLD);
        tvStatus.setTextColor(Color.parseColor(statusColorHex));
        LinearLayout.LayoutParams stLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        stLp.topMargin = dp(4);
        tvStatus.setLayoutParams(stLp);
        body.addView(tvStatus);

        if (pagesList.size() > 1 && activePageIndex >= 0 && activePageIndex < pagesList.size()) {
            String pName = pagesList.get(activePageIndex).optString("name", "Set " + (activePageIndex + 1)).trim();
            if (pName.isEmpty()) pName = "Set " + (activePageIndex + 1);
            TextView tvPage = new TextView(this);
            tvPage.setText("Set " + (activePageIndex + 1) + " / " + pagesList.size() + ": " + pName + "  (swipe left/right)");
            tvPage.setTextSize(12.5f);
            tvPage.setTextColor(Color.parseColor(DelegateTheme.TEXT_MUTED));
            LinearLayout.LayoutParams pgLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            pgLp.topMargin = dp(4);
            tvPage.setLayoutParams(pgLp);
            body.addView(tvPage);
        }

        scroll.addView(body);
        AlertDialog[] dlgHolder = new AlertDialog[1];

        java.util.function.BiConsumer<String, Runnable> addMenuRow = (label, action) -> {
            Button btn = new Button(this);
            btn.setText(label);
            btn.setAllCaps(false);
            btn.setTextSize(14f);
            btn.setTypeface(Typeface.DEFAULT_BOLD);
            btn.setTextColor(Color.parseColor(DelegateTheme.TEXT_MAIN));
            btn.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            btn.setPadding(dp(14), dp(10), dp(14), dp(10));
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(Color.parseColor(DelegateTheme.BG_APP));
            bg.setCornerRadius(dp(10));
            bg.setStroke(dp(1), Color.parseColor(DelegateTheme.BORDER));
            btn.setBackground(bg);
            LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            bLp.topMargin = dp(10);
            btn.setLayoutParams(bLp);
            btn.setOnClickListener(v -> {
                if (dlgHolder[0] != null) dlgHolder[0].dismiss();
                action.run();
            });
            body.addView(btn);
        };

        addMenuRow.accept("🔄  Refresh Live Values", () -> {
            refreshConfigAndPoll();
            Toast.makeText(this, "Refreshing live values...", Toast.LENGTH_SHORT).show();
        });

        if (pagesList.size() > 1) {
            addMenuRow.accept("📑  Switch Set (" + (activePageIndex + 1) + "/" + pagesList.size() + ")", this::openSetPickerDialog);
        }

        addMenuRow.accept("⚙️  Settings & Connection Info", this::openVisualSettingsDialog);
        addMenuRow.accept("←  Back to Delegates", this::finish);

        AlertDialog dlg = new AlertDialog.Builder(this)
                .setView(scroll)
                .setNegativeButton("Close", null)
                .create();
        dlgHolder[0] = dlg;
        dlg.setOnShowListener(d -> DelegateDialogs.applyDarkTheme(dlg, this));
        dlg.setOnDismissListener(d -> showFloatingMenuButtonTemporarily());
        dlg.show();
    }

    private void openSetPickerDialog() {
        if (pagesList.isEmpty()) return;
        String[] labels = new String[pagesList.size()];
        for (int i = 0; i < pagesList.size(); i++) {
            String n = pagesList.get(i).optString("name", "Set " + (i + 1)).trim();
            if (n.isEmpty()) n = "Set " + (i + 1);
            labels[i] = (i + 1) + ". " + n + (i == activePageIndex ? "  ✓" : "");
        }
        AlertDialog dlg = new AlertDialog.Builder(this)
                .setTitle("Select Set")
                .setItems(labels, (d, which) -> switchToPageWithAnim(which, Integer.compare(which, activePageIndex)))
                .setNegativeButton("Cancel", null)
                .create();
        dlg.setOnShowListener(d -> DelegateDialogs.applyDarkTheme(dlg, this));
        dlg.show();
    }

    private void openVisualSettingsDialog() {
        ScrollView scroll = new ScrollView(this);
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(20), dp(16), dp(20), dp(10));

        TextView tvInfo = new TextView(this);
        String infoText = "Visual Set: " + (visualTitle.isEmpty() ? profile.getDisplayTitle() : visualTitle)
                + "\nServer: " + (profile.serverUrl != null ? profile.serverUrl : "—")
                + "\nUsername: " + (profile.username != null && !profile.username.isEmpty() ? profile.username : "—")
                + "\nStatus: " + statusSummaryText
                + "\nSets: " + Math.max(1, pagesList.size());
        tvInfo.setText(infoText);
        tvInfo.setTextSize(13.5f);
        tvInfo.setLineSpacing(dp(4), 1f);
        tvInfo.setTextColor(Color.parseColor(DelegateTheme.TEXT_MAIN));
        body.addView(tvInfo);
        scroll.addView(body);

        AlertDialog dlg = new AlertDialog.Builder(this)
                .setTitle("Visual Settings & Info")
                .setView(scroll)
                .setPositiveButton(keepScreenFull ? "Show Status Bar" : "Hide Status Bar (Fullscreen)", (d, w) -> {
                    keepScreenFull = !keepScreenFull;
                    if (getWindow() != null) {
                        if (keepScreenFull) {
                            getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
                        } else {
                            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
                        }
                    }
                    stageContainer.post(this::layoutImageBoxToStage);
                })
                .setNeutralButton("Reload Images", (d, w) -> {
                    bitmapCache.clear();
                    bitmapHashCache.clear();
                    bypassDiskCacheOnce = true;
                    VisualDiskCache.deleteScope(this, cacheScopeKey);
                    refreshConfigAndPoll(true);
                })
                .setNegativeButton("Close", null)
                .create();
        dlg.setOnShowListener(d -> DelegateDialogs.applyDarkTheme(dlg, this));
        dlg.show();
    }

    private void startConnectionAndLoad() {
        refreshConfigAndPoll(false);
        startStream();
    }

    private void refreshConfigAndPoll() {
        refreshConfigAndPoll(false);
    }

    private void refreshConfigAndPoll(boolean ignoreCache) {
        new Thread(() -> {
            try {
                String knownHash = (!ignoreCache && profile.visualJson != null && !profile.visualJson.isEmpty())
                        ? profile.visualHash : "";
                JSONObject resp = apiClient.getVisualConfig(profile.serverUrl, profile.token, knownHash, ignoreCache);
                handleConfigPayload(resp);
                apiClient.requestVisualRead(profile.serverUrl, profile.token);
            } catch (DelegateApiClient.ApiHttpException httpEx) {
                if (httpEx.isUnauthorized()) {
                    trySilentReauth(true);
                } else {
                    updateStatusUi("● " + httpEx.getMessage(), DelegateTheme.DANGER);
                }
            } catch (Exception e) {
                updateStatusUi("● Connection issue", DelegateTheme.WARNING);
            }
        }).start();
    }

    private void handleConfigPayload(JSONObject resp) {
        if (resp == null) return;
        JSONObject visual = resp.optJSONObject("visual");
        JSONObject values = resp.optJSONObject("values");
        JSONObject topics = resp.optJSONObject("topics");
        String hash = resp.optString("hash", "").trim();
        boolean unchanged = resp.optBoolean("unchanged", false);
        boolean conn = resp.optBoolean("mqttConnected", mqttConnected);

        if (values != null) {
            mergeValuesJson(values);
        }
        if (topics != null) {
            mergeTopicsJson(topics);
        }
        mqttConnected = conn;

        if (visual != null) {
            profile.visualJson = visual.toString();
            if (!hash.isEmpty()) {
                profile.visualHash = hash;
            }
            String resolvedName = visual.optString("name", "").trim();
            if (!resolvedName.isEmpty()) {
                profile.visualSetName = resolvedName;
                profile.delegateName = resolvedName;
            }
            session.updateProfile(profile);
        } else if (unchanged && !hash.isEmpty() && !hash.equals(profile.visualHash)) {
            profile.visualHash = hash;
            session.updateProfile(profile);
        }

        final boolean shouldApplyVisual = (visual != null);
        runOnUiThread(() -> {
            if (activityDestroyed) return;
            if (shouldApplyVisual) {
                parseAndApplyVisualJson(visual.toString(), false);
            } else {
                renderPinsOverlay();
            }
            updateMqttBadge();
        });
    }

    private void startStream() {
        apiClient.startVisualStream(profile.serverUrl, profile.token, new DelegateApiClient.VisualStreamListener() {
            @Override
            public void onSnapshot(JSONObject data) {
                mqttConnected = data.optBoolean("mqttConnected", false);
                mergeValuesJson(data.optJSONObject("values"));
                mergeTopicsJson(data.optJSONObject("topics"));
                runOnUiThread(() -> {
                    if (activityDestroyed) return;
                    updateMqttBadge();
                    renderPinsOverlay();
                });
            }

            @Override
            public void onTelemetry(JSONObject data) {
                int nodeIdx = data.optInt("nodeIndex", -1);
                String varName = data.optString("varName", "").trim();
                String value = data.optString("value", "");
                if (nodeIdx >= 0 && !varName.isEmpty()) {
                    liveValues.put(nodeIdx + ":" + normalizeVarKey(varName), value);
                    runOnUiThread(() -> {
                        if (!activityDestroyed) renderPinsOverlay();
                    });
                }
            }

            @Override
            public void onTopic(JSONObject data) {
                String topic = data.optString("topic", "").trim();
                if (!topic.isEmpty()) {
                    topicActivity.put(topic, data);
                    runOnUiThread(() -> {
                        if (!activityDestroyed) renderPinsOverlay();
                    });
                }
            }

            @Override
            public void onStatus(boolean connected) {
                mqttConnected = connected;
                runOnUiThread(() -> {
                    if (!activityDestroyed) updateMqttBadge();
                });
            }

            @Override
            public void onDisconnected(String reason, boolean authError) {
                if (authError) {
                    trySilentReauth(true);
                } else {
                    mqttConnected = false;
                    updateStatusUi("● Reconnecting...", DelegateTheme.WARNING);
                }
            }
        });
    }

    private void trySilentReauth(boolean restartStreamAfter) {
        if (!reauthInProgress.compareAndSet(false, true)) {
            return;
        }
        new Thread(() -> {
            try {
                if (profile.username == null || profile.username.isEmpty()
                        || profile.password == null || profile.password.isEmpty()
                        || profile.visualSetName == null || profile.visualSetName.isEmpty()) {
                    updateStatusUi("● Credentials missing", DelegateTheme.DANGER);
                    return;
                }
                JSONObject resp = apiClient.loginVisual(
                        profile.serverUrl, profile.visualSetName, profile.username, profile.password);
                String newToken = resp.getString("token");
                profile.token = newToken;
                JSONObject visual = resp.optJSONObject("visual");
                if (visual != null) {
                    profile.visualJson = visual.toString();
                }
                session.updateProfile(profile);
                handleConfigPayload(resp);
                if (restartStreamAfter && !activityDestroyed) {
                    startStream();
                }
            } catch (Exception e) {
                updateStatusUi("● Login rejected / disabled on server", DelegateTheme.DANGER);
            } finally {
                reauthInProgress.set(false);
            }
        }).start();
    }

    private void mergeValuesJson(JSONObject values) {
        if (values == null) return;
        Iterator<String> it = values.keys();
        while (it.hasNext()) {
            String key = it.next();
            liveValues.put(key, values.optString(key, ""));
        }
    }

    private void mergeTopicsJson(JSONObject topics) {
        if (topics == null) return;
        Iterator<String> it = topics.keys();
        while (it.hasNext()) {
            String topic = it.next();
            JSONObject obj = topics.optJSONObject(topic);
            if (obj != null) {
                topicActivity.put(topic, obj);
            }
        }
    }

    private void parseAndApplyVisualJson(String jsonStr, boolean resetPageIndex) {
        pagesList.clear();
        nodeMetaByIndex.clear();
        if (jsonStr == null || jsonStr.trim().isEmpty()) {
            return;
        }
        try {
            currentVisualObj = new JSONObject(jsonStr);
            String title = currentVisualObj.optString("name", "").trim();
            if (!title.isEmpty()) {
                visualTitle = title;
            }

            JSONArray nodesArr = currentVisualObj.optJSONArray("nodesMeta");
            if (nodesArr != null) {
                for (int i = 0; i < nodesArr.length(); i++) {
                    JSONObject nm = nodesArr.optJSONObject(i);
                    if (nm == null) continue;
                    int idx = nm.optInt("index", -1);
                    if (idx >= 0) {
                        nodeMetaByIndex.put(idx, nm);
                        JSONObject initVars = nm.optJSONObject("initialVars");
                        if (initVars != null) {
                            Iterator<String> it = initVars.keys();
                            while (it.hasNext()) {
                                String vk = it.next();
                                liveValues.putIfAbsent(idx + ":" + normalizeVarKey(vk), initVars.optString(vk, ""));
                            }
                        }
                    }
                }
            }

            JSONArray pagesArr = currentVisualObj.optJSONArray("pages");
            if (pagesArr != null && pagesArr.length() > 0) {
                for (int i = 0; i < pagesArr.length(); i++) {
                    JSONObject p = pagesArr.optJSONObject(i);
                    if (p != null) {
                        pagesList.add(p);
                    }
                }
            } else {
                JSONObject single = new JSONObject();
                single.put("id", "page_1");
                single.put("name", title.isEmpty() ? "Set 1" : title);
                single.put("imageUrl", currentVisualObj.optString("imageUrl", ""));
                JSONArray items = currentVisualObj.optJSONArray("items");
                single.put("items", items != null ? items : new JSONArray());
                pagesList.add(single);
            }

            if (resetPageIndex || activePageIndex >= pagesList.size() || activePageIndex < 0) {
                activePageIndex = 0;
            }
            pruneCachedImagesForCurrentPages();
            if (resetPageIndex && pagesList.size() > 1) {
                showSetIndicatorBriefly("Swipe ⇄");
            }
            renderActivePage();
        } catch (Exception e) {
            txtPlaceholder.setText("Invalid visual data");
            loadingSpinner.setVisibility(View.GONE);
            placeholderOverlay.setVisibility(View.VISIBLE);
            showFloatingMenuButtonTemporarily();
        }
    }

    private void switchToPageWithAnim(int idx, int direction) {
        if (pagesList.isEmpty()) return;
        int clamped = Math.max(0, Math.min(pagesList.size() - 1, idx));
        if (clamped == activePageIndex) {
            if (imageBox != null) {
                imageBox.animate().translationX(0f).setDuration(140).start();
            }
            if (pagesList.size() > 1 && direction != 0) {
                showSetIndicatorBriefly(direction > 0 ? "Last set" : "First set");
            }
            return;
        }
        activePageIndex = clamped;
        if (imageBox != null && direction != 0) {
            imageBox.setTranslationX(direction > 0 ? dp(48) : -dp(48));
            imageBox.setAlpha(0.35f);
            imageBox.animate().translationX(0f).alpha(1f).setDuration(180).start();
        }
        renderActivePage();
        showSetIndicatorBriefly(null);
    }

    private void renderActivePage() {
        if (activePageIndex < 0 || activePageIndex >= pagesList.size()) {
            imageBox.setVisibility(View.GONE);
            placeholderOverlay.setVisibility(View.VISIBLE);
            loadingSpinner.setVisibility(View.GONE);
            txtPlaceholder.setText("No sets in this visual");
            return;
        }
        JSONObject page = pagesList.get(activePageIndex);
        String imageUrl = page.optString("imageUrl", "").trim();
        String expectedImageHash = page.optString("imageHash", "").trim().toLowerCase(Locale.ROOT);
        if (imageUrl.isEmpty()) {
            activeBitmap = null;
            imageBox.setVisibility(View.GONE);
            placeholderOverlay.setVisibility(View.VISIBLE);
            loadingSpinner.setVisibility(View.GONE);
            txtPlaceholder.setText("No image configured for this set");
            return;
        }

        Bitmap cached = bitmapCache.get(imageUrl);
        String cachedBmpHash = bitmapHashCache.get(imageUrl);
        boolean memoryHitValid = cached != null && !bypassDiskCacheOnce
                && (expectedImageHash.isEmpty() || expectedImageHash.equalsIgnoreCase(cachedBmpHash));
        if (memoryHitValid) {
            activeBitmap = cached;
            bgImageView.setImageBitmap(cached);
            placeholderOverlay.setVisibility(View.GONE);
            imageBox.setVisibility(View.VISIBLE);
            layoutImageBoxToStage();
            renderPinsOverlay();
            return;
        } else if (cached != null && !expectedImageHash.isEmpty() && !expectedImageHash.equalsIgnoreCase(cachedBmpHash)) {
            bitmapCache.remove(imageUrl);
            bitmapHashCache.remove(imageUrl);
        }

        imageBox.setVisibility(View.GONE);
        placeholderOverlay.setVisibility(View.VISIBLE);
        loadingSpinner.setVisibility(View.VISIBLE);
        txtPlaceholder.setText("Loading image...");

        if (fetchingImages.putIfAbsent(imageUrl, Boolean.TRUE) != null) {
            return;
        }

        final boolean forceNetwork = bypassDiskCacheOnce;
        new Thread(() -> {
            try {
                byte[] bytes = null;
                String resolvedHash = expectedImageHash;
                if (!forceNetwork) {
                    bytes = VisualDiskCache.readValidImageBytes(
                            DelegateVisualActivity.this, cacheScopeKey, imageUrl, expectedImageHash);
                    if (bytes != null && resolvedHash.isEmpty()) {
                        resolvedHash = VisualDiskCache.getStoredImageHash(
                                DelegateVisualActivity.this, cacheScopeKey, imageUrl);
                    }
                }
                if (bytes == null) {
                    String knownEtag = forceNetwork ? "" : VisualDiskCache.getStoredImageHash(
                            DelegateVisualActivity.this, cacheScopeKey, imageUrl);
                    DelegateApiClient.ImageFetchResult res = apiClient.fetchVisualImageResult(
                            profile.serverUrl, profile.token, imageUrl, knownEtag, forceNetwork);
                    if (res.notModified) {
                        bytes = VisualDiskCache.readValidImageBytes(
                                DelegateVisualActivity.this, cacheScopeKey, imageUrl, "");
                        if (bytes == null) {
                            res = apiClient.fetchVisualImageResult(
                                    profile.serverUrl, profile.token, imageUrl, "", true);
                            bytes = res.bytes;
                        }
                    } else {
                        bytes = res.bytes;
                    }
                    if (!res.contentHash.isEmpty()) {
                        resolvedHash = res.contentHash;
                    } else if (bytes != null && resolvedHash.isEmpty()) {
                        resolvedHash = DelegateApiClient.sha256Hex(bytes);
                    }
                    if (bytes != null && bytes.length > 0) {
                        VisualDiskCache.storeImageBytes(
                                DelegateVisualActivity.this, cacheScopeKey, imageUrl, resolvedHash, bytes);
                    }
                }
                if (bytes == null || bytes.length == 0) {
                    throw new Exception("Empty image payload");
                }
                Bitmap bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
                if (bmp == null) {
                    throw new Exception("Unsupported or corrupted image");
                }
                bypassDiskCacheOnce = false;
                bitmapCache.put(imageUrl, bmp);
                if (resolvedHash != null && !resolvedHash.isEmpty()) {
                    bitmapHashCache.put(imageUrl, resolvedHash);
                }
                runOnUiThread(() -> {
                    if (activityDestroyed) return;
                    JSONObject curPage = (activePageIndex < pagesList.size()) ? pagesList.get(activePageIndex) : null;
                    if (curPage != null && imageUrl.equals(curPage.optString("imageUrl", "").trim())) {
                        activeBitmap = bmp;
                        bgImageView.setImageBitmap(bmp);
                        placeholderOverlay.setVisibility(View.GONE);
                        imageBox.setVisibility(View.VISIBLE);
                        layoutImageBoxToStage();
                        renderPinsOverlay();
                    }
                });
            } catch (DelegateApiClient.ApiHttpException httpEx) {
                if (httpEx.isUnauthorized()) {
                    trySilentReauth(true);
                } else {
                    showImageLoadError("Failed to load image: " + httpEx.getMessage());
                }
            } catch (Exception e) {
                showImageLoadError("Failed to load image: " + (e.getMessage() != null ? e.getMessage() : "error"));
            } finally {
                fetchingImages.remove(imageUrl);
            }
        }).start();
    }

    private void pruneCachedImagesForCurrentPages() {
        Map<String, String> activeImages = new LinkedHashMap<>();
        if (currentVisualObj != null) {
            String topUrl = currentVisualObj.optString("imageUrl", "").trim();
            if (!topUrl.isEmpty()) {
                activeImages.put(topUrl, currentVisualObj.optString("imageHash", "").trim().toLowerCase(Locale.ROOT));
            }
        }
        for (JSONObject page : pagesList) {
            if (page == null) continue;
            String url = page.optString("imageUrl", "").trim();
            if (!url.isEmpty()) {
                activeImages.put(url, page.optString("imageHash", "").trim().toLowerCase(Locale.ROOT));
            }
        }
        for (String cachedKey : new ArrayList<>(bitmapCache.keySet())) {
            String expected = activeImages.get(cachedKey);
            String curHash = bitmapHashCache.get(cachedKey);
            if (!activeImages.containsKey(cachedKey)
                    || (expected != null && !expected.isEmpty() && !expected.equalsIgnoreCase(curHash))) {
                bitmapCache.remove(cachedKey);
                bitmapHashCache.remove(cachedKey);
            }
        }
        VisualDiskCache.pruneUnusedImages(this, cacheScopeKey, activeImages);
    }

    private void showImageLoadError(String msg) {
        runOnUiThread(() -> {
            if (activityDestroyed) return;
            loadingSpinner.setVisibility(View.GONE);
            txtPlaceholder.setText(msg);
            placeholderOverlay.setVisibility(View.VISIBLE);
            showFloatingMenuButtonTemporarily();
        });
    }

    private void layoutImageBoxToStage() {
        if (activeBitmap == null || stageContainer == null) {
            return;
        }
        int availW = stageContainer.getWidth();
        int availH = stageContainer.getHeight();
        int imgW = activeBitmap.getWidth();
        int imgH = activeBitmap.getHeight();
        if (availW <= 0 || availH <= 0 || imgW <= 0 || imgH <= 0) {
            return;
        }

        float scale = Math.min((float) availW / imgW, (float) availH / imgH);
        int fitW = Math.max(1, Math.round(imgW * scale));
        int fitH = Math.max(1, Math.round(imgH * scale));

        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(fitW, fitH, Gravity.CENTER);
        imageBox.setLayoutParams(lp);
        renderPinsOverlayWithDimensions(fitW, fitH);
    }

    private void renderPinsOverlay() {
        int fitW = imageBox.getWidth();
        int fitH = imageBox.getHeight();
        if (fitW <= 0 || fitH <= 0) {
            ViewGroup.LayoutParams lp = imageBox.getLayoutParams();
            if (lp != null) {
                fitW = lp.width;
                fitH = lp.height;
            }
        }
        if (fitW > 0 && fitH > 0) {
            renderPinsOverlayWithDimensions(fitW, fitH);
        }
        if (!activeDialogRefreshes.isEmpty()) {
            for (Runnable r : new ArrayList<>(activeDialogRefreshes)) {
                r.run();
            }
        }
    }

    private void renderPinsOverlayWithDimensions(int fitW, int fitH) {
        pinsLayer.removeAllViews();
        if (activePageIndex < 0 || activePageIndex >= pagesList.size()) {
            return;
        }
        JSONObject page = pagesList.get(activePageIndex);
        JSONArray items = page.optJSONArray("items");
        if (items == null) {
            return;
        }

        float density = Math.max(1f, getResources().getDisplayMetrics().density);
        float fitWDp = fitW / density;
        float fitHDp = fitH / density;
        float pinScale = Math.max(0.42f, Math.min(1.0f, Math.min(fitWDp / 380f, fitHDp / 460f)));

        for (int i = 0; i < items.length(); i++) {
            JSONObject item = items.optJSONObject(i);
            if (item == null) continue;
            View pinView = buildPinView(item, pinScale);

            double xPct = clampPercent(item.optDouble("x", 50.0));
            double yPct = clampPercent(item.optDouble("y", 50.0));
            int px = (int) Math.round((xPct / 100.0) * fitW);
            int py = (int) Math.round((yPct / 100.0) * fitH);

            FrameLayout.LayoutParams pinLp = new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT);
            pinLp.leftMargin = px;
            pinLp.topMargin = py;
            pinView.setLayoutParams(pinLp);

            pinView.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
                v.setTranslationX(-(r - l) / 2f);
                v.setTranslationY(-(b - t) / 2f);
            });
            pinsLayer.addView(pinView);
        }
    }

    private View buildPinView(JSONObject item, float pinScale) {
        String kind = item.optString("kind", "sensor").trim().toLowerCase(Locale.ROOT);
        int nodeIndex = item.optInt("nodeIndex", 0);
        String readingVar = normalizeVarKey(item.optString("readingVar", ""));
        String forceVar = resolveEffectiveForceVar(item);
        String elementType = item.optString("elementType", "").trim().toLowerCase(Locale.ROOT);
        String onVal = item.optString("onValue", "1").trim();
        if (onVal.isEmpty()) onVal = "1";
        String offVal = item.optString("offValue", "0").trim();
        if (offVal.isEmpty()) offVal = "0";
        String unit = item.optString("unit", "").trim();
        String icon = item.optString("icon", "").trim();
        String colorHex = safeColorHex(item.optString("color", ""), defaultColorForKind(kind));
        String size = item.optString("size", "md").trim().toLowerCase(Locale.ROOT);
        boolean showNodeMeta = !item.has("showNodeMeta") || item.optBoolean("showNodeMeta", true);

        if (icon.isEmpty()) {
            icon = defaultIconForKind(kind);
        }

        float baseTextSp = "sm".equals(size) ? 10.5f : ("lg".equals(size) ? 13.5f : 11.5f);
        float textSize = Math.max(6.2f, baseTextSp * pinScale);
        int padH = Math.max(2, scaledDp("sm".equals(size) ? 6f : ("lg".equals(size) ? 10f : 8f), pinScale));
        int padV = Math.max(1, scaledDp("sm".equals(size) ? 3f : ("lg".equals(size) ? 6f : 4f), pinScale));

        LinearLayout pin = new LinearLayout(this);
        pin.setOrientation(LinearLayout.VERTICAL);
        pin.setGravity(Gravity.CENTER_HORIZONTAL);
        pin.setPadding(padH, padV, padH, padV);
        pin.setElevation(Math.max(1, scaledDp(4f, pinScale)));

        LinearLayout topRow = new LinearLayout(this);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setGravity(Gravity.CENTER_VERTICAL);

        if (!icon.isEmpty()) {
            TextView tvIcon = new TextView(this);
            tvIcon.setText(icon);
            tvIcon.setTextSize(Math.max(6.8f, (baseTextSp + 1f) * pinScale));
            tvIcon.setPadding(0, 0, Math.max(1, scaledDp(3f, pinScale)), 0);
            topRow.addView(tvIcon);
        }

        String strokeColor = colorHex;
        String bgColor = "#F0FFFFFF";

        if ("switch".equals(kind)) {
            String rVal = readingVar.isEmpty() ? "" : liveValues.getOrDefault(nodeIndex + ":" + readingVar, "");
            String fVal = forceVar.isEmpty() ? "" : liveValues.getOrDefault(nodeIndex + ":" + forceVar, "");
            String fTrim = fVal.trim();
            boolean isForced = !forceVar.isEmpty() && !fTrim.isEmpty() && !"null".equalsIgnoreCase(fTrim);
            String activeVal = isForced ? fTrim : rVal.trim();
            boolean isOn = activeVal.equals(onVal);

            strokeColor = isOn ? DelegateTheme.SUCCESS : colorHex;
            bgColor = isOn ? "#F0DCFCE7" : "#F0FFFFFF";

            TextView tvState = new TextView(this);
            tvState.setText((isOn ? "ON" : "OFF") + (isForced ? " ⚡" : ""));
            tvState.setTextColor(Color.parseColor("#FFFFFF"));
            tvState.setTextSize(Math.max(5.6f, (baseTextSp - 1f) * pinScale));
            tvState.setTypeface(Typeface.DEFAULT_BOLD);
            int stPadH = Math.max(3, scaledDp(6f, pinScale));
            int stPadV = Math.max(1, scaledDp(1f, pinScale));
            tvState.setPadding(stPadH, stPadV, stPadH, stPadV);
            GradientDrawable badgeBg = new GradientDrawable();
            badgeBg.setColor(Color.parseColor(isOn ? DelegateTheme.SUCCESS : "#64748B"));
            badgeBg.setCornerRadius(dp(999));
            tvState.setBackground(badgeBg);
            topRow.addView(tvState);

            final String nextVal = (isForced && isOn) ? "null" : (isOn ? offVal : onVal);
            pin.setOnClickListener(v -> openElementDetailDialog(item));
            if (!forceVar.isEmpty()) {
                pin.setOnLongClickListener(v -> {
                    v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                    sendForceWrite(nodeIndex, forceVar, nextVal);
                    return true;
                });
            }
        } else if ("group".equals(kind)) {
            List<JSONObject> members = collectLeafMembers(item);
            String memberKind = resolveGroupMemberKind(item, members);
            if ("switch".equals(memberKind) && !members.isEmpty()) {
                int onCount = 0;
                boolean anyForced = false;
                for (JSONObject m : members) {
                    if (isMemberSwitchOn(m)) onCount++;
                    if (isMemberForced(m)) anyForced = true;
                }
                boolean allOn = onCount == members.size();
                boolean anyOn = onCount > 0;
                strokeColor = allOn ? DelegateTheme.SUCCESS : (anyOn ? DelegateTheme.WARNING : colorHex);
                bgColor = allOn ? "#F0DCFCE7" : "#F0FFFFFF";

                TextView tvState = new TextView(this);
                tvState.setText((allOn ? "ON" : (anyOn ? ("MIX " + onCount + "/" + members.size()) : "OFF"))
                        + (anyForced ? " ⚡" : ""));
                tvState.setTextColor(Color.parseColor("#FFFFFF"));
                tvState.setTextSize(Math.max(5.6f, (baseTextSp - 1f) * pinScale));
                tvState.setTypeface(Typeface.DEFAULT_BOLD);
                int stPadH = Math.max(3, scaledDp(6f, pinScale));
                int stPadV = Math.max(1, scaledDp(1f, pinScale));
                tvState.setPadding(stPadH, stPadV, stPadH, stPadV);
                GradientDrawable badgeBg = new GradientDrawable();
                badgeBg.setColor(Color.parseColor(allOn ? DelegateTheme.SUCCESS : (anyOn ? DelegateTheme.WARNING : "#64748B")));
                badgeBg.setCornerRadius(dp(999));
                tvState.setBackground(badgeBg);
                topRow.addView(tvState);

                pin.setOnClickListener(v -> openElementDetailDialog(item));
                pin.setOnLongClickListener(v -> {
                    v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                    toggleGroupSwitches(members, null);
                    return true;
                });
            } else {
                String summary = formatGroupPinSummary(members, memberKind);
                boolean anyForced = anyMemberForced(members);
                TextView tvVal = new TextView(this);
                tvVal.setText(summary + (anyForced ? " ⚡" : ""));
                tvVal.setTextColor(Color.parseColor(anyForced ? DelegateTheme.WARNING : DelegateTheme.TEXT_MAIN));
                tvVal.setTextSize(textSize);
                tvVal.setTypeface(Typeface.DEFAULT_BOLD);
                topRow.addView(tvVal);
                pin.setOnClickListener(v -> openElementDetailDialog(item));
            }
        } else if ("array".equals(kind)) {
            JSONArray rawMembers = item.optJSONArray("members");
            int count = rawMembers != null ? rawMembers.length() : 0;
            boolean anyForced = anyMemberForced(collectLeafMembers(item));
            if (anyForced) strokeColor = DelegateTheme.WARNING;

            TextView tvCount = new TextView(this);
            tvCount.setText(count + "×" + (anyForced ? " ⚡" : ""));
            tvCount.setTextColor(Color.parseColor("#FFFFFF"));
            tvCount.setTextSize(Math.max(5.6f, (baseTextSp - 1f) * pinScale));
            tvCount.setTypeface(Typeface.DEFAULT_BOLD);
            int stPadH = Math.max(3, scaledDp(6f, pinScale));
            int stPadV = Math.max(1, scaledDp(1f, pinScale));
            tvCount.setPadding(stPadH, stPadV, stPadH, stPadV);
            GradientDrawable badgeBg = new GradientDrawable();
            badgeBg.setColor(Color.parseColor(anyForced ? DelegateTheme.WARNING : colorHex));
            badgeBg.setCornerRadius(dp(999));
            tvCount.setBackground(badgeBg);
            topRow.addView(tvCount);
            pin.setOnClickListener(v -> openElementDetailDialog(item));
        } else if ("node".equals(kind)) {
            JSONObject nodeMeta = nodeMetaByIndex.get(nodeIndex);
            String nodeTopic = nodeMeta != null ? nodeMeta.optString("topic", "") : "";
            String nodeType = nodeMeta != null ? nodeMeta.optString("type", "").trim() : "";
            JSONObject act = nodeTopic.isEmpty() ? null : topicActivity.get(nodeTopic);
            boolean activeTopic = act != null && act.optInt("count", 0) > 0;
            if (activeTopic) {
                strokeColor = DelegateTheme.SUCCESS;
            }
            if (showNodeMeta) {
                TextView tvMeta = new TextView(this);
                tvMeta.setText("#" + nodeIndex + (nodeType.isEmpty() ? "" : (" " + nodeType)));
                tvMeta.setTextColor(Color.parseColor(DelegateTheme.TEXT_MAIN));
                tvMeta.setTextSize(textSize);
                tvMeta.setTypeface(Typeface.DEFAULT_BOLD);
                topRow.addView(tvMeta);
            }
            View dot = new View(this);
            GradientDrawable dotBg = new GradientDrawable();
            dotBg.setShape(GradientDrawable.OVAL);
            dotBg.setColor(Color.parseColor(activeTopic ? DelegateTheme.SUCCESS : colorHex));
            dot.setBackground(dotBg);
            int dotPx = Math.max(3, scaledDp(7f, pinScale));
            LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(dotPx, dotPx);
            dLp.leftMargin = Math.max(2, scaledDp(4f, pinScale));
            dot.setLayoutParams(dLp);
            topRow.addView(dot);

            pin.setOnClickListener(v -> openElementDetailDialog(item));
        } else if ("element".equals(kind) || "list".equals(kind) || "trigger".equals(kind)) {
            List<Map.Entry<String, String>> listOpts = findListOptions(nodeIndex, readingVar, forceVar);
            boolean isTrigger = "trigger".equals(kind) || "trigger".equals(elementType);
            boolean isList = "list".equals(kind) || (!listOpts.isEmpty());
            String rVal = readingVar.isEmpty() ? "" : liveValues.getOrDefault(nodeIndex + ":" + readingVar, "");
            String fVal = forceVar.isEmpty() ? "" : liveValues.getOrDefault(nodeIndex + ":" + forceVar, "");
            String fTrim = fVal.trim();
            boolean isForced = !forceVar.isEmpty() && !fTrim.isEmpty() && !"null".equalsIgnoreCase(fTrim);
            String activeVal = isForced ? fTrim : rVal.trim();

            if (isList && !listOpts.isEmpty()) {
                String displayLabel = activeVal.isEmpty() ? "—" : activeVal;
                for (Map.Entry<String, String> opt : listOpts) {
                    if (opt.getKey().equals(activeVal)) {
                        displayLabel = opt.getValue();
                        break;
                    }
                }
                TextView tvVal = new TextView(this);
                tvVal.setText(displayLabel + (isForced ? " ⚡" : ""));
                tvVal.setTextColor(Color.parseColor(isForced ? DelegateTheme.WARNING : DelegateTheme.PRIMARY));
                tvVal.setTextSize(textSize);
                tvVal.setTypeface(Typeface.DEFAULT_BOLD);
                topRow.addView(tvVal);
            } else if (isTrigger) {
                TextView tvVal = new TextView(this);
                String unitSuffix = unit.isEmpty() ? "" : (" " + unit);
                tvVal.setText((activeVal.isEmpty() ? "—" : (activeVal + unitSuffix)) + (isForced ? " ⚡" : ""));
                tvVal.setTextColor(Color.parseColor(isForced ? DelegateTheme.WARNING : DelegateTheme.PRIMARY));
                tvVal.setTextSize(textSize);
                tvVal.setTypeface(Typeface.DEFAULT_BOLD);
                topRow.addView(tvVal);
            } else {
                TextView tvVal = new TextView(this);
                String unitSuffix = unit.isEmpty() ? "" : (" " + unit);
                tvVal.setText((activeVal.isEmpty() ? "—" : (activeVal + unitSuffix)) + (isForced ? " ⚡" : ""));
                tvVal.setTextColor(Color.parseColor(isForced ? DelegateTheme.WARNING : DelegateTheme.TEXT_MAIN));
                tvVal.setTextSize(textSize);
                tvVal.setTypeface(Typeface.DEFAULT_BOLD);
                topRow.addView(tvVal);
            }
            pin.setOnClickListener(v -> openElementDetailDialog(item));
        } else {
            // sensor or variable — icon + value only
            String rVal = readingVar.isEmpty() ? "" : liveValues.getOrDefault(nodeIndex + ":" + readingVar, "");
            String fVal = forceVar.isEmpty() ? "" : liveValues.getOrDefault(nodeIndex + ":" + forceVar, "");
            String fTrim = fVal.trim();
            boolean isForced = !forceVar.isEmpty() && !fTrim.isEmpty() && !"null".equalsIgnoreCase(fTrim);
            String activeVal = isForced ? fTrim : rVal.trim();

            TextView tvVal = new TextView(this);
            String unitSuffix = unit.isEmpty() ? "" : (" " + unit);
            tvVal.setText((activeVal.isEmpty() ? "—" : (activeVal + unitSuffix)) + (isForced ? " ⚡" : ""));
            tvVal.setTextColor(Color.parseColor(isForced ? DelegateTheme.WARNING : DelegateTheme.TEXT_MAIN));
            tvVal.setTextSize(textSize);
            tvVal.setTypeface(Typeface.DEFAULT_BOLD);
            topRow.addView(tvVal);

            pin.setOnClickListener(v -> openElementDetailDialog(item));
        }

        pin.addView(topRow);

        GradientDrawable cardBg = new GradientDrawable();
        cardBg.setColor(Color.parseColor(bgColor));
        cardBg.setCornerRadius(Math.max(4, scaledDp(12f, pinScale)));
        cardBg.setStroke(Math.max(1, scaledDp(1.6f, pinScale)), Color.parseColor(strokeColor));
        pin.setBackground(cardBg);

        return pin;
    }

    private int scaledDp(float baseDp, float scale) {
        return Math.max(1, Math.round(baseDp * scale * getResources().getDisplayMetrics().density));
    }

    private void openElementDetailDialog(JSONObject item) {
        String kind = item.optString("kind", "sensor").trim().toLowerCase(Locale.ROOT);
        if ("group".equals(kind)) {
            openGroupDetailDialog(item, null);
            return;
        }
        if ("array".equals(kind)) {
            openArrayDetailDialog(item);
            return;
        }
        int nodeIndex = item.optInt("nodeIndex", 0);
        String rawLabel = item.optString("label", "").trim();
        String description = item.optString("description", "").trim();
        String readingVar = normalizeVarKey(item.optString("readingVar", ""));
        String forceVar = resolveEffectiveForceVar(item);
        String elementType = item.optString("elementType", "").trim().toLowerCase(Locale.ROOT);
        String onVal = item.optString("onValue", "1").trim();
        if (onVal.isEmpty()) onVal = "1";
        String offVal = item.optString("offValue", "0").trim();
        if (offVal.isEmpty()) offVal = "0";
        String unit = item.optString("unit", "").trim();
        String icon = item.optString("icon", "").trim();
        if (icon.isEmpty()) icon = defaultIconForKind(kind);
        String colorHex = safeColorHex(item.optString("color", ""), defaultColorForKind(kind));
        boolean writable = item.optBoolean("writable", false);

        JSONObject nodeMeta = nodeMetaByIndex.get(nodeIndex);
        String nodeName = nodeMeta != null ? nodeMeta.optString("name", "").trim() : "";
        String nodeType = nodeMeta != null ? nodeMeta.optString("type", "").trim() : "";
        String nodeTopic = nodeMeta != null ? nodeMeta.optString("topic", "").trim() : "";

        String displayTitle = !rawLabel.isEmpty()
                ? rawLabel
                : ("node".equals(kind) && !nodeName.isEmpty()
                        ? nodeName
                        : (!readingVar.isEmpty() ? readingVar : capitalizeWord(kind)));

        String rVal = readingVar.isEmpty() ? "" : liveValues.getOrDefault(nodeIndex + ":" + readingVar, "");
        String fVal = forceVar.isEmpty() ? "" : liveValues.getOrDefault(nodeIndex + ":" + forceVar, "");
        String fTrim = fVal.trim();
        boolean isForced = !forceVar.isEmpty() && !fTrim.isEmpty() && !"null".equalsIgnoreCase(fTrim);
        String activeVal = isForced ? fTrim : rVal.trim();

        ScrollView scroll = new ScrollView(this);
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(20), dp(16), dp(20), dp(8));

        // Top Title Row: Icon badge + large Name + Type subtitle
        LinearLayout headRow = new LinearLayout(this);
        headRow.setOrientation(LinearLayout.HORIZONTAL);
        headRow.setGravity(Gravity.CENTER_VERTICAL);

        TextView badgeIcon = new TextView(this);
        badgeIcon.setText(icon);
        badgeIcon.setTextSize(26f);
        badgeIcon.setGravity(Gravity.CENTER);
        GradientDrawable badgeBg = new GradientDrawable();
        badgeBg.setColor(Color.parseColor(DelegateTheme.BG_HOVER));
        badgeBg.setCornerRadius(dp(12));
        badgeBg.setStroke(dp(2), Color.parseColor(colorHex));
        badgeIcon.setBackground(badgeBg);
        LinearLayout.LayoutParams biLp = new LinearLayout.LayoutParams(dp(50), dp(50));
        biLp.rightMargin = dp(12);
        badgeIcon.setLayoutParams(biLp);
        headRow.addView(badgeIcon);

        LinearLayout titleCol = new LinearLayout(this);
        titleCol.setOrientation(LinearLayout.VERTICAL);
        titleCol.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView tvTitle = new TextView(this);
        tvTitle.setText(displayTitle);
        tvTitle.setTextSize(20f);
        tvTitle.setTypeface(Typeface.DEFAULT_BOLD);
        tvTitle.setTextColor(Color.parseColor(DelegateTheme.TEXT_MAIN));
        titleCol.addView(tvTitle);

        TextView tvSub = new TextView(this);
        StringBuilder subSb = new StringBuilder();
        subSb.append("node".equals(kind) ? "Microcontroller" : capitalizeWord(kind));
        if (nodeIndex > 0) {
            subSb.append(" · Node #").append(nodeIndex);
        }
        if (!nodeType.isEmpty()) {
            subSb.append(" [").append(nodeType).append("]");
        }
        if (!nodeName.isEmpty() && !"node".equals(kind)) {
            subSb.append(" · ").append(nodeName);
        }
        tvSub.setText(subSb.toString());
        tvSub.setTextSize(12.5f);
        tvSub.setTextColor(Color.parseColor(DelegateTheme.TEXT_MUTED));
        titleCol.addView(tvSub);

        headRow.addView(titleCol);
        body.addView(headRow);

        if (!description.isEmpty()) {
            TextView tvDesc = new TextView(this);
            tvDesc.setText(description);
            tvDesc.setTextSize(14f);
            tvDesc.setTextColor(Color.parseColor(DelegateTheme.TEXT_MAIN));
            tvDesc.setPadding(dp(12), dp(10), dp(12), dp(10));
            GradientDrawable descBg = new GradientDrawable();
            descBg.setColor(Color.parseColor(DelegateTheme.BG_APP));
            descBg.setCornerRadius(dp(10));
            descBg.setStroke(dp(1), Color.parseColor(DelegateTheme.BORDER));
            tvDesc.setBackground(descBg);
            LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            dLp.topMargin = dp(12);
            tvDesc.setLayoutParams(dLp);
            body.addView(tvDesc);
        }

        // Value / Status Summary Box
        LinearLayout valBox = new LinearLayout(this);
        valBox.setOrientation(LinearLayout.VERTICAL);
        valBox.setPadding(dp(14), dp(12), dp(14), dp(12));
        GradientDrawable vbBg = new GradientDrawable();
        vbBg.setColor(Color.parseColor(DelegateTheme.BG_APP));
        vbBg.setCornerRadius(dp(12));
        vbBg.setStroke(dp(1), Color.parseColor(DelegateTheme.BORDER));
        valBox.setBackground(vbBg);
        LinearLayout.LayoutParams vbLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        vbLp.topMargin = dp(12);
        valBox.setLayoutParams(vbLp);

        TextView tvValCap = new TextView(this);
        tvValCap.setText("CURRENT STATE / VALUE");
        tvValCap.setTextSize(10.5f);
        tvValCap.setTypeface(Typeface.DEFAULT_BOLD);
        tvValCap.setTextColor(Color.parseColor(DelegateTheme.TEXT_DIM));
        valBox.addView(tvValCap);

        TextView tvBigVal = new TextView(this);
        tvBigVal.setTextSize(22f);
        tvBigVal.setTypeface(Typeface.DEFAULT_BOLD);
        LinearLayout.LayoutParams bvLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        bvLp.topMargin = dp(4);
        tvBigVal.setLayoutParams(bvLp);

        if ("switch".equals(kind)) {
            boolean isOn = activeVal.equals(onVal);
            tvBigVal.setText((isOn ? "ON" : "OFF") + (isForced ? "  (FORCED)" : ""));
            tvBigVal.setTextColor(Color.parseColor(isOn ? DelegateTheme.SUCCESS : DelegateTheme.TEXT_MAIN));
        } else if ("node".equals(kind)) {
            JSONObject act = nodeTopic.isEmpty() ? null : topicActivity.get(nodeTopic);
            int pktCount = act != null ? act.optInt("count", 0) : 0;
            String updatedAt = act != null ? act.optString("updatedAt", "") : "";
            String nodeStatus = pktCount > 0
                    ? ("Active · " + pktCount + " msg" + (updatedAt.isEmpty() ? "" : (" (" + updatedAt + ")")))
                    : "Listening on MQTT";
            tvBigVal.setText(nodeStatus);
            tvBigVal.setTextSize(17f);
            tvBigVal.setTextColor(Color.parseColor(pktCount > 0 ? DelegateTheme.SUCCESS : DelegateTheme.TEXT_MAIN));
        } else {
            String unitSuffix = unit.isEmpty() ? "" : (" " + unit);
            String shown = activeVal.isEmpty() ? "—" : (activeVal + unitSuffix);
            if ("element".equals(kind) || "list".equals(kind)) {
                List<Map.Entry<String, String>> listOpts = findListOptions(nodeIndex, readingVar, forceVar);
                for (Map.Entry<String, String> opt : listOpts) {
                    if (opt.getKey().equals(activeVal)) {
                        shown = opt.getValue() + " (#" + activeVal + ")";
                        break;
                    }
                }
            }
            if (isForced) shown += "  (FORCED)";
            tvBigVal.setText(shown);
            tvBigVal.setTextColor(Color.parseColor(isForced ? DelegateTheme.WARNING : DelegateTheme.TEXT_MAIN));
        }
        valBox.addView(tvBigVal);

        boolean listSliderEmbedded = false;
        if ("element".equals(kind) || "list".equals(kind)) {
            List<Map.Entry<String, String>> sliderOpts = findListOptions(nodeIndex, readingVar, forceVar);
            if (!forceVar.isEmpty() && isNumericRangeList(sliderOpts)) {
                listSliderEmbedded = true;
                int curIdx = 0;
                try {
                    int parsed = Integer.parseInt(activeVal);
                    if (parsed >= 0 && parsed < sliderOpts.size()) {
                        curIdx = parsed;
                    }
                } catch (NumberFormatException ignored) {
                }

                SeekBar seekBar = new SeekBar(this);
                seekBar.setMax(Math.max(0, sliderOpts.size() - 1));
                seekBar.setProgress(curIdx);
                LinearLayout.LayoutParams sbLp = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                sbLp.topMargin = dp(10);
                seekBar.setLayoutParams(sbLp);
                valBox.addView(seekBar);

                LinearLayout boundsRow = new LinearLayout(this);
                boundsRow.setOrientation(LinearLayout.HORIZONTAL);
                LinearLayout.LayoutParams brLp = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                brLp.topMargin = dp(2);
                boundsRow.setLayoutParams(brLp);

                TextView tvMin = new TextView(this);
                tvMin.setText(sliderOpts.get(0).getValue());
                tvMin.setTextSize(11f);
                tvMin.setTextColor(Color.parseColor(DelegateTheme.TEXT_MUTED));
                tvMin.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
                boundsRow.addView(tvMin);

                TextView tvMax = new TextView(this);
                tvMax.setText(sliderOpts.get(sliderOpts.size() - 1).getValue());
                tvMax.setTextSize(11f);
                tvMax.setTextColor(Color.parseColor(DelegateTheme.TEXT_MUTED));
                tvMax.setGravity(Gravity.END);
                tvMax.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
                boundsRow.addView(tvMax);
                valBox.addView(boundsRow);

                seekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                    @Override
                    public void onProgressChanged(SeekBar sb, int progress, boolean fromUser) {
                        if (fromUser && progress >= 0 && progress < sliderOpts.size()) {
                            Map.Entry<String, String> opt = sliderOpts.get(progress);
                            tvBigVal.setText(opt.getValue() + " (#" + opt.getKey() + ")");
                            tvBigVal.setTextColor(Color.parseColor(DelegateTheme.WARNING));
                        }
                    }

                    @Override
                    public void onStartTrackingTouch(SeekBar sb) {
                    }

                    @Override
                    public void onStopTrackingTouch(SeekBar sb) {
                        int p = Math.max(0, Math.min(sliderOpts.size() - 1, sb.getProgress()));
                        String idxStr = sliderOpts.get(p).getKey();
                        sendForceWrite(nodeIndex, forceVar, idxStr);
                        tvBigVal.setText(sliderOpts.get(p).getValue() + " (#" + idxStr + ")  (FORCED)");
                        tvBigVal.setTextColor(Color.parseColor(DelegateTheme.WARNING));
                    }
                });
            }
        }

        StringBuilder techSb = new StringBuilder();
        if (!nodeTopic.isEmpty()) {
            techSb.append("Topic: ").append(nodeTopic);
        }
        if (!readingVar.isEmpty()) {
            if (techSb.length() > 0) techSb.append("  ·  ");
            techSb.append("Read: ").append(readingVar);
        }
        if (!forceVar.isEmpty()) {
            if (techSb.length() > 0) techSb.append("  ·  ");
            techSb.append("Force: ").append(forceVar);
        }
        if (techSb.length() > 0) {
            TextView tvTech = new TextView(this);
            tvTech.setText(techSb.toString());
            tvTech.setTextSize(11.5f);
            tvTech.setTypeface(Typeface.MONOSPACE);
            tvTech.setTextColor(Color.parseColor(DelegateTheme.TEXT_MUTED));
            LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            tLp.topMargin = dp(6);
            tvTech.setLayoutParams(tLp);
            valBox.addView(tvTech);
        }
        body.addView(valBox);

        scroll.addView(body);

        AlertDialog.Builder builder = new AlertDialog.Builder(this).setView(scroll);

        if ("switch".equals(kind) && !forceVar.isEmpty()) {
            boolean isOn = activeVal.equals(onVal);
            final String nextVal = (isForced && isOn) ? "null" : (isOn ? offVal : onVal);
            String actionLabel = (isForced && isOn) ? "Turn OFF (Release)" : (isOn ? "Turn OFF" : "Turn ON");
            builder.setPositiveButton(actionLabel,
                    (d, w) -> sendForceWrite(nodeIndex, forceVar, nextVal));
            if (isForced && !isOn) {
                builder.setNeutralButton("↺ Release Force",
                        (d, w) -> sendForceWrite(nodeIndex, forceVar, "null"));
            }
            builder.setNegativeButton("Close", null);
        } else if ("element".equals(kind) || "list".equals(kind) || "trigger".equals(kind)) {
            List<Map.Entry<String, String>> listOpts = findListOptions(nodeIndex, readingVar, forceVar);
            boolean isTrigger = "trigger".equals(kind) || "trigger".equals(elementType);
            if (listSliderEmbedded) {
                if (isForced) {
                    builder.setNeutralButton("↺ Release Force",
                            (d, w) -> sendForceWrite(nodeIndex, forceVar, "null"));
                }
                builder.setPositiveButton("Close", null);
            } else if (!listOpts.isEmpty() && !forceVar.isEmpty()) {
                builder.setPositiveButton("Select Option",
                        (d, w) -> openListPickerDialog(displayTitle, nodeIndex, forceVar, activeVal, isForced, listOpts));
                if (isForced) {
                    builder.setNeutralButton("↺ Release Force",
                            (d, w) -> sendForceWrite(nodeIndex, forceVar, "null"));
                }
                builder.setNegativeButton("Close", null);
            } else if (isTrigger && !forceVar.isEmpty()) {
                builder.setPositiveButton("Set Force Text",
                        (d, w) -> openForceValueDialog(displayTitle, nodeIndex, forceVar, activeVal, isForced));
                if (isForced) {
                    builder.setNeutralButton("↺ Release Force",
                            (d, w) -> sendForceWrite(nodeIndex, forceVar, "null"));
                }
                builder.setNegativeButton("Close", null);
            } else if (!forceVar.isEmpty()) {
                builder.setPositiveButton("Set Force Value",
                        (d, w) -> openForceValueDialog(displayTitle, nodeIndex, forceVar, activeVal, isForced));
                if (isForced) {
                    builder.setNeutralButton("↺ Release Force",
                            (d, w) -> sendForceWrite(nodeIndex, forceVar, "null"));
                }
                builder.setNegativeButton("Close", null);
            } else {
                builder.setPositiveButton("Close", null);
            }
        } else if ("variable".equals(kind) && writable && !forceVar.isEmpty()) {
            builder.setPositiveButton("Set Force Value",
                    (d, w) -> openForceValueDialog(displayTitle, nodeIndex, forceVar, activeVal, isForced));
            if (isForced) {
                builder.setNeutralButton("↺ Release Force",
                        (d, w) -> sendForceWrite(nodeIndex, forceVar, "null"));
            }
            builder.setNegativeButton("Close", null);
        } else {
            builder.setPositiveButton("Close", null);
        }

        AlertDialog dlg = builder.create();
        dlg.setOnShowListener(d -> DelegateDialogs.applyDarkTheme(dlg, this));
        dlg.show();
    }

    private List<JSONObject> collectLeafMembers(JSONObject container) {
        List<JSONObject> out = new ArrayList<>();
        if (container == null) return out;
        collectLeafMembersRecursive(container.optJSONArray("members"), 0, out);
        return out;
    }

    private void collectLeafMembersRecursive(JSONArray arr, int depth, List<JSONObject> out) {
        if (arr == null || depth > 4) return;
        for (int i = 0; i < arr.length(); i++) {
            JSONObject obj = arr.optJSONObject(i);
            if (obj == null) continue;
            String k = obj.optString("kind", "sensor").trim().toLowerCase(Locale.ROOT);
            if ("group".equals(k) || "array".equals(k)) {
                collectLeafMembersRecursive(obj.optJSONArray("members"), depth + 1, out);
            } else {
                out.add(obj);
            }
        }
    }

    private String resolveGroupMemberKind(JSONObject groupItem, List<JSONObject> members) {
        if (members != null && !members.isEmpty()) {
            for (JSONObject m : members) {
                if (m == null) continue;
                String mk = m.optString("kind", "").trim().toLowerCase(Locale.ROOT);
                String elType = m.optString("elementType", "").trim().toLowerCase(Locale.ROOT);
                if ("list".equals(mk) || ("element".equals(mk) && "list".equals(elType))
                        || !findListOptions(
                                m.optInt("nodeIndex", 0),
                                normalizeVarKey(m.optString("readingVar", "")),
                                resolveEffectiveForceVar(m)).isEmpty()) {
                    return "list";
                }
            }
        }
        String mk = groupItem != null ? groupItem.optString("memberKind", "").trim().toLowerCase(Locale.ROOT) : "";
        if (!mk.isEmpty() && !"element".equals(mk)) return mk;
        if (members != null && !members.isEmpty()) {
            String firstEl = members.get(0).optString("elementType", "").trim().toLowerCase(Locale.ROOT);
            if (!firstEl.isEmpty()) return firstEl;
            return members.get(0).optString("kind", "switch").trim().toLowerCase(Locale.ROOT);
        }
        return "switch";
    }

    private String resolveEffectiveForceVar(JSONObject item) {
        if (item == null) return "";
        String explicit = normalizeVarKey(item.optString("forceVar", ""));
        if (!explicit.isEmpty() && !"$null".equalsIgnoreCase(explicit)) {
            return explicit;
        }
        String kind = item.optString("kind", "").trim().toLowerCase(Locale.ROOT);
        String elType = item.optString("elementType", "").trim().toLowerCase(Locale.ROOT);
        if ("list".equals(kind) || "list".equals(elType) || "element".equals(kind)) {
            int nIdx = item.optInt("nodeIndex", 0);
            String rVar = normalizeVarKey(item.optString("readingVar", ""));
            JSONObject nodeMeta = nodeMetaByIndex.get(nIdx);
            JSONArray lists = nodeMeta != null ? nodeMeta.optJSONArray("lists") : null;
            if (lists != null && !rVar.isEmpty()) {
                for (int i = 0; i < lists.length(); i++) {
                    JSONObject lObj = lists.optJSONObject(i);
                    if (lObj == null) continue;
                    String st = normalizeVarKey(lObj.optString("state", ""));
                    if (rVar.equals(st)) {
                        String fc = normalizeVarKey(lObj.optString("force", ""));
                        if (!fc.isEmpty() && !"$null".equalsIgnoreCase(fc)) {
                            return fc;
                        }
                    }
                }
            }
        }
        return "";
    }

    private boolean isMemberForced(JSONObject m) {
        int nodeIndex = m.optInt("nodeIndex", 0);
        String forceVar = resolveEffectiveForceVar(m);
        if (forceVar.isEmpty()) return false;
        String fTrim = liveValues.getOrDefault(nodeIndex + ":" + forceVar, "").trim();
        return !fTrim.isEmpty() && !"null".equalsIgnoreCase(fTrim);
    }

    private boolean anyMemberForced(List<JSONObject> members) {
        for (JSONObject m : members) {
            if (isMemberForced(m)) return true;
        }
        return false;
    }

    private String readMemberActiveValue(JSONObject m) {
        int nodeIndex = m.optInt("nodeIndex", 0);
        String readingVar = normalizeVarKey(m.optString("readingVar", ""));
        String forceVar = resolveEffectiveForceVar(m);
        String rVal = readingVar.isEmpty() ? "" : liveValues.getOrDefault(nodeIndex + ":" + readingVar, "");
        String fVal = forceVar.isEmpty() ? "" : liveValues.getOrDefault(nodeIndex + ":" + forceVar, "");
        String fTrim = fVal.trim();
        boolean isForced = !forceVar.isEmpty() && !fTrim.isEmpty() && !"null".equalsIgnoreCase(fTrim);
        return isForced ? fTrim : rVal.trim();
    }

    private boolean isMemberSwitchOn(JSONObject m) {
        String onVal = m.optString("onValue", "1").trim();
        if (onVal.isEmpty()) onVal = "1";
        return readMemberActiveValue(m).equals(onVal);
    }

    private List<Map.Entry<String, String>> findGroupListOptions(List<JSONObject> members) {
        for (JSONObject m : members) {
            int nIdx = m.optInt("nodeIndex", 0);
            String rVar = normalizeVarKey(m.optString("readingVar", ""));
            String fVar = resolveEffectiveForceVar(m);
            List<Map.Entry<String, String>> opts = findListOptions(nIdx, rVar, fVar);
            if (!opts.isEmpty()) return opts;
        }
        return List.of();
    }

    private String formatGroupPinSummary(List<JSONObject> members, String memberKind) {
        if (members.isEmpty()) return "0 items";
        if ("list".equals(memberKind)) {
            List<Map.Entry<String, String>> opts = findGroupListOptions(members);
            String first = readMemberActiveValue(members.get(0));
            boolean allSame = true;
            for (JSONObject m : members) {
                if (!readMemberActiveValue(m).equals(first)) {
                    allSame = false;
                    break;
                }
            }
            if (!allSame) return "MIX (" + members.size() + ")";
            for (Map.Entry<String, String> opt : opts) {
                if (opt.getKey().equals(first)) return opt.getValue();
            }
            return first.isEmpty() ? "—" : first;
        }
        String first = readMemberActiveValue(members.get(0));
        String unit = members.get(0).optString("unit", "").trim();
        String unitSuffix = unit.isEmpty() ? "" : (" " + unit);
        boolean allSame = true;
        for (JSONObject m : members) {
            if (!readMemberActiveValue(m).equals(first)) {
                allSame = false;
                break;
            }
        }
        if (allSame && !first.isEmpty()) return first + unitSuffix;
        if (!first.isEmpty()) return first + unitSuffix + " · +" + (members.size() - 1);
        return members.size() + "×";
    }

    private void openGroupDetailDialog(JSONObject groupItem, Runnable onAfterWrite) {
        List<JSONObject> members = collectLeafMembers(groupItem);
        String memberKind = resolveGroupMemberKind(groupItem, members);
        String rawGrpTitle = groupItem.optString("label", "").trim();
        final String title = rawGrpTitle.isEmpty() ? "Sync Group" : rawGrpTitle;
        String icon = groupItem.optString("icon", "").trim();
        if (icon.isEmpty()) icon = defaultIconForKind("group");
        String colorHex = safeColorHex(groupItem.optString("color", ""), defaultColorForKind("group"));

        ScrollView scroll = new ScrollView(this);
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(20), dp(16), dp(20), dp(8));

        LinearLayout headRow = new LinearLayout(this);
        headRow.setOrientation(LinearLayout.HORIZONTAL);
        headRow.setGravity(Gravity.CENTER_VERTICAL);

        TextView badgeIcon = new TextView(this);
        badgeIcon.setText(icon);
        badgeIcon.setTextSize(26f);
        badgeIcon.setGravity(Gravity.CENTER);
        GradientDrawable badgeBg = new GradientDrawable();
        badgeBg.setColor(Color.parseColor(DelegateTheme.BG_HOVER));
        badgeBg.setCornerRadius(dp(12));
        badgeBg.setStroke(dp(2), Color.parseColor(colorHex));
        badgeIcon.setBackground(badgeBg);
        LinearLayout.LayoutParams biLp = new LinearLayout.LayoutParams(dp(50), dp(50));
        biLp.rightMargin = dp(12);
        badgeIcon.setLayoutParams(biLp);
        headRow.addView(badgeIcon);

        LinearLayout titleCol = new LinearLayout(this);
        titleCol.setOrientation(LinearLayout.VERTICAL);
        titleCol.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        TextView tvTitle = new TextView(this);
        tvTitle.setText(title);
        tvTitle.setTextSize(20f);
        tvTitle.setTypeface(Typeface.DEFAULT_BOLD);
        tvTitle.setTextColor(Color.parseColor(DelegateTheme.TEXT_MAIN));
        titleCol.addView(tvTitle);

        TextView tvSub = new TextView(this);
        tvSub.setText("Sync Group · " + members.size() + " " + memberKind + (members.size() == 1 ? "" : "s"));
        tvSub.setTextSize(12.5f);
        tvSub.setTextColor(Color.parseColor(DelegateTheme.TEXT_MUTED));
        titleCol.addView(tvSub);
        headRow.addView(titleCol);
        body.addView(headRow);

        boolean anyForced = anyMemberForced(members);
        int onCount = 0;
        for (JSONObject m : members) {
            if (isMemberSwitchOn(m)) onCount++;
        }
        boolean allOn = !members.isEmpty() && onCount == members.size();

        LinearLayout valBox = new LinearLayout(this);
        valBox.setOrientation(LinearLayout.VERTICAL);
        valBox.setPadding(dp(14), dp(12), dp(14), dp(12));
        GradientDrawable vbBg = new GradientDrawable();
        vbBg.setColor(Color.parseColor(DelegateTheme.BG_APP));
        vbBg.setCornerRadius(dp(12));
        vbBg.setStroke(dp(1), Color.parseColor(DelegateTheme.BORDER));
        valBox.setBackground(vbBg);
        LinearLayout.LayoutParams vbLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        vbLp.topMargin = dp(12);
        valBox.setLayoutParams(vbLp);

        TextView tvGroupVal = new TextView(this);
        tvGroupVal.setTextSize(18f);
        tvGroupVal.setTypeface(Typeface.DEFAULT_BOLD);
        if ("switch".equals(memberKind)) {
            String stLabel = allOn ? "ALL ON" : (onCount > 0 ? ("MIXED (" + onCount + "/" + members.size() + " ON)") : "ALL OFF");
            tvGroupVal.setText(stLabel + (anyForced ? "  (FORCED)" : ""));
            tvGroupVal.setTextColor(Color.parseColor(allOn ? DelegateTheme.SUCCESS : DelegateTheme.TEXT_MAIN));
        } else {
            String sum = formatGroupPinSummary(members, memberKind);
            tvGroupVal.setText(sum + (anyForced ? "  (FORCED)" : ""));
            tvGroupVal.setTextColor(Color.parseColor(anyForced ? DelegateTheme.WARNING : DelegateTheme.TEXT_MAIN));
        }
        valBox.addView(tvGroupVal);

        List<Map.Entry<String, String>> groupListOpts = "list".equals(memberKind) ? findGroupListOptions(members) : List.of();
        final boolean[] groupSliding = new boolean[]{false};
        boolean listSliderEmbedded = false;
        if ("list".equals(memberKind) && isNumericRangeList(groupListOpts) && !members.isEmpty()) {
            listSliderEmbedded = true;
            String firstActive = readMemberActiveValue(members.get(0));
            int curIdx = 0;
            try {
                int p = Integer.parseInt(firstActive);
                if (p >= 0 && p < groupListOpts.size()) curIdx = p;
            } catch (NumberFormatException ignored) {}

            SeekBar seekBar = new SeekBar(this);
            seekBar.setMax(Math.max(0, groupListOpts.size() - 1));
            seekBar.setProgress(curIdx);
            LinearLayout.LayoutParams sbLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            sbLp.topMargin = dp(10);
            seekBar.setLayoutParams(sbLp);
            valBox.addView(seekBar);

            LinearLayout boundsRow = new LinearLayout(this);
            boundsRow.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams brLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            brLp.topMargin = dp(2);
            boundsRow.setLayoutParams(brLp);
            TextView tvMin = new TextView(this);
            tvMin.setText(groupListOpts.get(0).getValue());
            tvMin.setTextSize(11f);
            tvMin.setTextColor(Color.parseColor(DelegateTheme.TEXT_MUTED));
            tvMin.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            boundsRow.addView(tvMin);
            TextView tvMax = new TextView(this);
            tvMax.setText(groupListOpts.get(groupListOpts.size() - 1).getValue());
            tvMax.setTextSize(11f);
            tvMax.setTextColor(Color.parseColor(DelegateTheme.TEXT_MUTED));
            tvMax.setGravity(Gravity.END);
            tvMax.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            boundsRow.addView(tvMax);
            valBox.addView(boundsRow);

            seekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override
                public void onProgressChanged(SeekBar sb, int progress, boolean fromUser) {
                    if (fromUser && progress >= 0 && progress < groupListOpts.size()) {
                        Map.Entry<String, String> opt = groupListOpts.get(progress);
                        tvGroupVal.setText(opt.getValue() + " (#" + opt.getKey() + ")");
                        tvGroupVal.setTextColor(Color.parseColor(DelegateTheme.WARNING));
                    }
                }
                @Override public void onStartTrackingTouch(SeekBar sb) {
                    groupSliding[0] = true;
                }
                @Override
                public void onStopTrackingTouch(SeekBar sb) {
                    groupSliding[0] = false;
                    int p = Math.max(0, Math.min(groupListOpts.size() - 1, sb.getProgress()));
                    String idxStr = groupListOpts.get(p).getKey();
                    sendGroupForceWrite(members, idxStr, onAfterWrite);
                    tvGroupVal.setText(groupListOpts.get(p).getValue() + " (#" + idxStr + ")  (FORCED)");
                }
            });
        }

        LinearLayout groupMembersHost = new LinearLayout(this);
        groupMembersHost.setOrientation(LinearLayout.VERTICAL);
        valBox.addView(groupMembersHost);

        Runnable refreshGroupMembers = () -> {
            if (groupSliding[0]) return;
            groupMembersHost.removeAllViews();
            int curOnCount = 0;
            for (JSONObject m : members) {
                if (isMemberSwitchOn(m)) curOnCount++;
            }
            boolean curAllOn = !members.isEmpty() && curOnCount == members.size();
            boolean curAnyForced = anyMemberForced(members);
            if ("switch".equals(memberKind)) {
                String stLabel = curAllOn ? "ALL ON" : (curOnCount > 0 ? ("MIXED (" + curOnCount + "/" + members.size() + " ON)") : "ALL OFF");
                tvGroupVal.setText(stLabel + (curAnyForced ? "  (FORCED)" : ""));
                tvGroupVal.setTextColor(Color.parseColor(curAllOn ? DelegateTheme.SUCCESS : DelegateTheme.TEXT_MAIN));
            } else {
                String sum = formatGroupPinSummary(members, memberKind);
                tvGroupVal.setText(sum + (curAnyForced ? "  (FORCED)" : ""));
                tvGroupVal.setTextColor(Color.parseColor(curAnyForced ? DelegateTheme.WARNING : DelegateTheme.TEXT_MAIN));
            }
            for (JSONObject m : members) {
                TextView tvM = new TextView(this);
                String mLabel = m.optString("label", "").trim();
                if (mLabel.isEmpty()) mLabel = m.optString("forceVar", m.optString("readingVar", "Member"));
                String mActive = readMemberActiveValue(m);
                String mUnit = m.optString("unit", "").trim();
                String disp = mActive.isEmpty() ? "—" : (mActive + (mUnit.isEmpty() ? "" : " " + mUnit));
                if ("switch".equals(memberKind)) disp = isMemberSwitchOn(m) ? "ON" : "OFF";
                tvM.setText("• " + mLabel + " (#" + m.optInt("nodeIndex", 0) + "): " + disp + (isMemberForced(m) ? " ⚡" : ""));
                tvM.setTextSize(12.5f);
                tvM.setTextColor(Color.parseColor(DelegateTheme.TEXT_MUTED));
                LinearLayout.LayoutParams mLp = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                mLp.topMargin = dp(4);
                tvM.setLayoutParams(mLp);
                groupMembersHost.addView(tvM);
            }
        };
        refreshGroupMembers.run();
        body.addView(valBox);
        scroll.addView(body);

        AlertDialog.Builder builder = new AlertDialog.Builder(this).setView(scroll);
        boolean hasForce = false;
        for (JSONObject m : members) {
            if (!resolveEffectiveForceVar(m).isEmpty()) {
                hasForce = true;
                break;
            }
        }
        if ("switch".equals(memberKind) && hasForce) {
            String actionLabel = (allOn && anyForced) ? "Turn OFF (Release All)" : (allOn ? "Turn OFF All" : "Turn ON All");
            builder.setPositiveButton(actionLabel, (d, w) -> toggleGroupSwitches(members, onAfterWrite));
            if (anyForced && !allOn) {
                builder.setNeutralButton("↺ Release All", (d, w) -> sendGroupForceWrite(members, "null", onAfterWrite));
            }
            builder.setNegativeButton("Close", null);
        } else if ("list".equals(memberKind) && hasForce && !groupListOpts.isEmpty()) {
            if (!listSliderEmbedded) {
                String cur = members.isEmpty() ? "" : readMemberActiveValue(members.get(0));
                builder.setPositiveButton("Select Option for All", (d, w) -> {
                    List<String> labels = new ArrayList<>();
                    List<String> values = new ArrayList<>();
                    for (Map.Entry<String, String> opt : groupListOpts) {
                        labels.add(opt.getValue() + (opt.getKey().equals(cur) ? " ✓" : ""));
                        values.add(opt.getKey());
                    }
                    AlertDialog ld = new AlertDialog.Builder(this)
                            .setTitle(title + " (All Members)")
                            .setItems(labels.toArray(new String[0]), (dd, which) -> sendGroupForceWrite(members, values.get(which), onAfterWrite))
                            .setNegativeButton("Cancel", null)
                            .create();
                    ld.setOnShowListener(dd -> DelegateDialogs.applyDarkTheme(ld, this));
                    ld.show();
                });
                if (anyForced) {
                    builder.setNeutralButton("↺ Release All", (d, w) -> sendGroupForceWrite(members, "null", onAfterWrite));
                }
                builder.setNegativeButton("Close", null);
            } else {
                if (anyForced) {
                    builder.setNeutralButton("↺ Release All", (d, w) -> sendGroupForceWrite(members, "null", onAfterWrite));
                }
                builder.setPositiveButton("Close", null);
            }
        } else if (("trigger".equals(memberKind) || "variable".equals(memberKind) || "list".equals(memberKind)) && hasForce) {
            final String cur = members.isEmpty() ? "" : readMemberActiveValue(members.get(0));
            String btnLabel = "trigger".equals(memberKind) ? "Set Text for All"
                    : ("list".equals(memberKind) ? "Set Index for All" : "Set Value for All");
            builder.setPositiveButton(btnLabel, (d, w) -> {
                EditText input = new EditText(this);
                input.setInputType(InputType.TYPE_CLASS_TEXT);
                input.setText(cur);
                input.setTextColor(Color.parseColor(DelegateTheme.TEXT_MAIN));
                input.setPadding(dp(16), dp(12), dp(16), dp(12));
                AlertDialog.Builder ib = new AlertDialog.Builder(this)
                        .setTitle(title + " (All Members)")
                        .setView(input)
                        .setPositiveButton("Write All", (dd, ww) -> sendGroupForceWrite(members, input.getText().toString().trim(), onAfterWrite))
                        .setNegativeButton("Cancel", null);
                AlertDialog idlg = ib.create();
                idlg.setOnShowListener(dd -> DelegateDialogs.applyDarkTheme(idlg, this));
                idlg.show();
            });
            if (anyForced) {
                builder.setNeutralButton("↺ Release All", (d, w) -> sendGroupForceWrite(members, "null", onAfterWrite));
            }
            builder.setNegativeButton("Close", null);
        } else {
            builder.setPositiveButton("Close", null);
        }

        AlertDialog dlg = builder.create();
        dlg.setOnShowListener(d -> {
            DelegateDialogs.applyDarkTheme(dlg, this);
            if (!activeDialogRefreshes.contains(refreshGroupMembers)) {
                activeDialogRefreshes.add(refreshGroupMembers);
            }
            refreshGroupMembers.run();
        });
        dlg.setOnDismissListener(d -> activeDialogRefreshes.remove(refreshGroupMembers));
        dlg.show();
    }

    private void openArrayDetailDialog(JSONObject arrayItem) {
        String title = arrayItem.optString("label", "").trim();
        if (title.isEmpty()) title = "Element Array";
        String icon = arrayItem.optString("icon", "").trim();
        if (icon.isEmpty()) icon = defaultIconForKind("array");
        String colorHex = safeColorHex(arrayItem.optString("color", ""), defaultColorForKind("array"));
        JSONArray arrMembers = arrayItem.optJSONArray("members");
        int totalCount = arrMembers != null ? arrMembers.length() : 0;

        ScrollView scroll = new ScrollView(this);
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(18), dp(16), dp(18), dp(10));

        LinearLayout headRow = new LinearLayout(this);
        headRow.setOrientation(LinearLayout.HORIZONTAL);
        headRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView badgeIcon = new TextView(this);
        badgeIcon.setText(icon);
        badgeIcon.setTextSize(24f);
        badgeIcon.setGravity(Gravity.CENTER);
        GradientDrawable badgeBg = new GradientDrawable();
        badgeBg.setColor(Color.parseColor(DelegateTheme.BG_HOVER));
        badgeBg.setCornerRadius(dp(12));
        badgeBg.setStroke(dp(2), Color.parseColor(colorHex));
        badgeIcon.setBackground(badgeBg);
        LinearLayout.LayoutParams biLp = new LinearLayout.LayoutParams(dp(46), dp(46));
        biLp.rightMargin = dp(12);
        badgeIcon.setLayoutParams(biLp);
        headRow.addView(badgeIcon);

        LinearLayout titleCol = new LinearLayout(this);
        titleCol.setOrientation(LinearLayout.VERTICAL);
        titleCol.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        TextView tvTitle = new TextView(this);
        tvTitle.setText(title);
        tvTitle.setTextSize(19f);
        tvTitle.setTypeface(Typeface.DEFAULT_BOLD);
        tvTitle.setTextColor(Color.parseColor(DelegateTheme.TEXT_MAIN));
        titleCol.addView(tvTitle);
        TextView tvSub = new TextView(this);
        tvSub.setText("Element Array · " + totalCount + " item" + (totalCount == 1 ? "" : "s"));
        tvSub.setTextSize(12.5f);
        tvSub.setTextColor(Color.parseColor(DelegateTheme.TEXT_MUTED));
        titleCol.addView(tvSub);
        headRow.addView(titleCol);
        body.addView(headRow);

        LinearLayout rowsHost = new LinearLayout(this);
        rowsHost.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams rhLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        rhLp.topMargin = dp(12);
        rowsHost.setLayoutParams(rhLp);
        body.addView(rowsHost);
        scroll.addView(body);

        AlertDialog dlg = new AlertDialog.Builder(this)
                .setView(scroll)
                .setPositiveButton("Close", null)
                .create();

        final boolean[] isUserSliding = new boolean[]{false};
        Runnable[] refreshHolder = new Runnable[1];
        refreshHolder[0] = () -> {
            if (activityDestroyed || !dlg.isShowing() || isUserSliding[0]) return;
            rowsHost.removeAllViews();
            if (arrMembers == null || arrMembers.length() == 0) {
                TextView empty = new TextView(this);
                empty.setText("No elements configured in this array.");
                empty.setTextColor(Color.parseColor(DelegateTheme.TEXT_MUTED));
                rowsHost.addView(empty);
                return;
            }
            for (int i = 0; i < arrMembers.length(); i++) {
                JSONObject sub = arrMembers.optJSONObject(i);
                if (sub == null) continue;
                String sk = sub.optString("kind", "sensor").trim().toLowerCase(Locale.ROOT);
                String sLabel = sub.optString("label", "").trim();
                if (sLabel.isEmpty()) sLabel = capitalizeWord(sk);
                String sIcon = sub.optString("icon", "").trim();
                if (sIcon.isEmpty()) sIcon = defaultIconForKind(sk);

                LinearLayout row = new LinearLayout(this);
                row.setOrientation(LinearLayout.VERTICAL);
                row.setPadding(dp(12), dp(10), dp(12), dp(10));
                GradientDrawable rBg = new GradientDrawable();
                rBg.setColor(Color.parseColor(DelegateTheme.BG_APP));
                rBg.setCornerRadius(dp(10));
                rBg.setStroke(dp(1), Color.parseColor(DelegateTheme.BORDER));
                row.setBackground(rBg);
                LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                if (i > 0) rLp.topMargin = dp(8);
                row.setLayoutParams(rLp);

                LinearLayout topLine = new LinearLayout(this);
                topLine.setOrientation(LinearLayout.HORIZONTAL);
                topLine.setGravity(Gravity.CENTER_VERTICAL);
                row.addView(topLine);

                TextView tvName = new TextView(this);
                tvName.setText(sIcon + " " + sLabel);
                tvName.setTextSize(14f);
                tvName.setTypeface(Typeface.DEFAULT_BOLD);
                tvName.setTextColor(Color.parseColor(DelegateTheme.TEXT_MAIN));
                tvName.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
                topLine.addView(tvName);

                if ("group".equals(sk)) {
                    List<JSONObject> gMembers = collectLeafMembers(sub);
                    String gmKind = resolveGroupMemberKind(sub, gMembers);
                    boolean gHasForce = false;
                    for (JSONObject gm : gMembers) {
                        if (!resolveEffectiveForceVar(gm).isEmpty()) {
                            gHasForce = true;
                            break;
                        }
                    }
                    if (!gMembers.isEmpty()) {
                        tvName.setText(sIcon + " " + sLabel);
                    }
                    if ("switch".equals(gmKind) && !gMembers.isEmpty()) {
                        int onC = 0;
                        boolean anyF = false;
                        for (JSONObject m : gMembers) {
                            if (isMemberSwitchOn(m)) onC++;
                            if (isMemberForced(m)) anyF = true;
                        }
                        boolean allOn = onC == gMembers.size();
                        String bText = (allOn ? "ON" : (onC > 0 ? ("MIX " + onC + "/" + gMembers.size()) : "OFF")) + (anyF ? " ⚡" : "");
                        TextView btn = makeInlineMiniButton(bText,
                                allOn ? DelegateTheme.SUCCESS : (onC > 0 ? DelegateTheme.WARNING : DelegateTheme.BG_HOVER),
                                (allOn || onC > 0) ? "#FFFFFF" : DelegateTheme.TEXT_MAIN);
                        btn.setPadding(dp(12), dp(6), dp(12), dp(6));
                        btn.setOnClickListener(v -> toggleGroupSwitches(gMembers, refreshHolder[0]));
                        topLine.addView(btn);
                        if (anyF && gHasForce) {
                            TextView relBtn = makeInlineMiniButton("↺", DelegateTheme.BG_HOVER, DelegateTheme.WARNING);
                            relBtn.setPadding(dp(8), dp(6), dp(8), dp(6));
                            LinearLayout.LayoutParams rbLp = new LinearLayout.LayoutParams(
                                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                            rbLp.leftMargin = dp(6);
                            relBtn.setLayoutParams(rbLp);
                            relBtn.setOnClickListener(v -> sendGroupForceWrite(gMembers, "null", refreshHolder[0]));
                            topLine.addView(relBtn);
                        }
                    } else if ("list".equals(gmKind) && !gMembers.isEmpty()) {
                        List<Map.Entry<String, String>> gOpts = findGroupListOptions(gMembers);
                        boolean anyF = anyMemberForced(gMembers);
                        String sum = formatGroupPinSummary(gMembers, gmKind) + (anyF ? " ⚡" : "");
                        TextView pill = makeInlineMiniButton(sum, DelegateTheme.BG_HOVER,
                                anyF ? DelegateTheme.WARNING : DelegateTheme.PRIMARY);
                        pill.setPadding(dp(10), dp(6), dp(10), dp(6));
                        topLine.addView(pill);

                        if (gHasForce && !gOpts.isEmpty() && isNumericRangeList(gOpts)) {
                            if (anyF) {
                                TextView relBtn = makeInlineMiniButton("↺", DelegateTheme.BG_HOVER, DelegateTheme.WARNING);
                                relBtn.setPadding(dp(8), dp(6), dp(8), dp(6));
                                LinearLayout.LayoutParams rbLp = new LinearLayout.LayoutParams(
                                        LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                                rbLp.leftMargin = dp(6);
                                relBtn.setLayoutParams(rbLp);
                                relBtn.setOnClickListener(v -> sendGroupForceWrite(gMembers, "null", refreshHolder[0]));
                                topLine.addView(relBtn);
                            }

                            String curG = readMemberActiveValue(gMembers.get(0));
                            int curIdx = 0;
                            try {
                                int p = Integer.parseInt(curG);
                                if (p >= 0 && p < gOpts.size()) curIdx = p;
                            } catch (NumberFormatException ignored) {}
                            SeekBar sb = new SeekBar(this);
                            sb.setMax(Math.max(0, gOpts.size() - 1));
                            sb.setProgress(curIdx);
                            LinearLayout.LayoutParams sbLp = new LinearLayout.LayoutParams(
                                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                            sbLp.topMargin = dp(8);
                            sb.setLayoutParams(sbLp);
                            sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                                @Override
                                public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                                    if (fromUser && progress >= 0 && progress < gOpts.size()) {
                                        pill.setText(gOpts.get(progress).getValue() + " ⚡");
                                    }
                                }
                                @Override
                                public void onStartTrackingTouch(SeekBar bar) {
                                    isUserSliding[0] = true;
                                }
                                @Override
                                public void onStopTrackingTouch(SeekBar bar) {
                                    isUserSliding[0] = false;
                                    int p = Math.max(0, Math.min(gOpts.size() - 1, bar.getProgress()));
                                    sendGroupForceWrite(gMembers, gOpts.get(p).getKey(), refreshHolder[0]);
                                }
                            });
                            row.addView(sb);
                        } else if (gHasForce && !gOpts.isEmpty()) {
                            String curG = readMemberActiveValue(gMembers.get(0));
                            String grpTitle = sLabel;
                            View.OnClickListener openNamedGroupPicker = v -> {
                                List<String> labels = new ArrayList<>();
                                List<String> values = new ArrayList<>();
                                for (Map.Entry<String, String> opt : gOpts) {
                                    labels.add(opt.getValue() + (opt.getKey().equals(curG) ? " ✓" : ""));
                                    values.add(opt.getKey());
                                }
                                AlertDialog ld = new AlertDialog.Builder(this)
                                        .setTitle(grpTitle + " (Synced)")
                                        .setItems(labels.toArray(new String[0]), (dd, which) ->
                                                sendGroupForceWrite(gMembers, values.get(which), refreshHolder[0]))
                                        .setNegativeButton("Cancel", null)
                                        .create();
                                ld.setOnShowListener(dd -> DelegateDialogs.applyDarkTheme(ld, this));
                                ld.show();
                            };
                            pill.setOnClickListener(openNamedGroupPicker);
                            topLine.setOnClickListener(openNamedGroupPicker);
                        }
                    } else {
                        String sum = formatGroupPinSummary(gMembers, gmKind) + (anyMemberForced(gMembers) ? " ⚡" : "");
                        TextView btn = makeInlineMiniButton(sum, DelegateTheme.BG_HOVER, DelegateTheme.PRIMARY);
                        btn.setPadding(dp(10), dp(6), dp(10), dp(6));
                        btn.setOnClickListener(v -> openGroupDetailDialog(sub, refreshHolder[0]));
                        topLine.addView(btn);
                        topLine.setOnClickListener(v -> openGroupDetailDialog(sub, refreshHolder[0]));
                    }
                } else if ("switch".equals(sk)) {
                    boolean isOn = isMemberSwitchOn(sub);
                    boolean isF = isMemberForced(sub);
                    String fVar = resolveEffectiveForceVar(sub);
                    int nIdx = sub.optInt("nodeIndex", 0);
                    String onV = sub.optString("onValue", "1").trim();
                    if (onV.isEmpty()) onV = "1";
                    String offV = sub.optString("offValue", "0").trim();
                    if (offV.isEmpty()) offV = "0";
                    final String nextV = (isF && isOn) ? "null" : (isOn ? offV : onV);

                    TextView btn = makeInlineMiniButton((isOn ? "ON" : "OFF") + (isF ? " ⚡" : ""),
                            isOn ? DelegateTheme.SUCCESS : DelegateTheme.BG_HOVER,
                            isOn ? "#FFFFFF" : DelegateTheme.TEXT_MAIN);
                    btn.setPadding(dp(12), dp(6), dp(12), dp(6));
                    if (!fVar.isEmpty()) {
                        btn.setOnClickListener(v -> {
                            sendForceWrite(nIdx, fVar, nextV);
                            rowsHost.postDelayed(refreshHolder[0], 120);
                        });
                    }
                    topLine.addView(btn);
                    topLine.setOnClickListener(v -> openElementDetailDialog(sub));
                } else {
                    String active = readMemberActiveValue(sub);
                    boolean isF = isMemberForced(sub);
                    String u = sub.optString("unit", "").trim();
                    String fVar = resolveEffectiveForceVar(sub);
                    List<Map.Entry<String, String>> lOpts = List.of();
                    if ("list".equals(sk) || "element".equals(sk)) {
                        lOpts = findListOptions(
                                sub.optInt("nodeIndex", 0),
                                normalizeVarKey(sub.optString("readingVar", "")),
                                fVar);
                        for (Map.Entry<String, String> opt : lOpts) {
                            if (opt.getKey().equals(active)) {
                                active = opt.getValue();
                                break;
                            }
                        }
                    }
                    String disp = (active.isEmpty() ? "—" : (active + (u.isEmpty() ? "" : " " + u))) + (isF ? " ⚡" : "");
                    TextView tvVal = makeInlineMiniButton(disp, DelegateTheme.BG_HOVER,
                            isF ? DelegateTheme.WARNING : DelegateTheme.TEXT_MAIN);
                    tvVal.setPadding(dp(10), dp(5), dp(10), dp(5));
                    topLine.addView(tvVal);
                    if (!lOpts.isEmpty() && !fVar.isEmpty() && isNumericRangeList(lOpts)) {
                        final List<Map.Entry<String, String>> sOpts = lOpts;
                        int curIdx = 0;
                        try {
                            int p = Integer.parseInt(readMemberActiveValue(sub));
                            if (p >= 0 && p < sOpts.size()) curIdx = p;
                        } catch (NumberFormatException ignored) {}
                        SeekBar sb = new SeekBar(this);
                        sb.setMax(Math.max(0, sOpts.size() - 1));
                        sb.setProgress(curIdx);
                        LinearLayout.LayoutParams sbLp = new LinearLayout.LayoutParams(
                                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                        sbLp.topMargin = dp(8);
                        sb.setLayoutParams(sbLp);
                        final int nIdx = sub.optInt("nodeIndex", 0);
                        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                            @Override
                            public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                                if (fromUser && progress >= 0 && progress < sOpts.size()) {
                                    tvVal.setText(sOpts.get(progress).getValue() + " ⚡");
                                }
                            }
                            @Override
                            public void onStartTrackingTouch(SeekBar bar) {
                                isUserSliding[0] = true;
                            }
                            @Override
                            public void onStopTrackingTouch(SeekBar bar) {
                                isUserSliding[0] = false;
                                int p = Math.max(0, Math.min(sOpts.size() - 1, bar.getProgress()));
                                sendForceWrite(nIdx, fVar, sOpts.get(p).getKey());
                                rowsHost.postDelayed(refreshHolder[0], 180);
                            }
                        });
                        row.addView(sb);
                    }
                    topLine.setOnClickListener(v -> openElementDetailDialog(sub));
                }

                rowsHost.addView(row);
            }
        };

        dlg.setOnShowListener(d -> {
            DelegateDialogs.applyDarkTheme(dlg, this);
            if (!activeDialogRefreshes.contains(refreshHolder[0])) {
                activeDialogRefreshes.add(refreshHolder[0]);
            }
            refreshHolder[0].run();
        });
        dlg.setOnDismissListener(d -> activeDialogRefreshes.remove(refreshHolder[0]));
        dlg.show();
    }

    private void toggleGroupSwitches(List<JSONObject> members, Runnable afterUiCallback) {
        if (members == null || members.isEmpty()) return;
        int onCount = 0;
        boolean forcedFound = false;
        for (JSONObject m : members) {
            if (isMemberSwitchOn(m)) onCount++;
            if (isMemberForced(m)) forcedFound = true;
        }
        final boolean allOn = onCount == members.size();
        final boolean anyForced = forcedFound;
        new Thread(() -> {
            try {
                for (JSONObject m : members) {
                    String fVar = resolveEffectiveForceVar(m);
                    if (fVar.isEmpty()) continue;
                    int nIdx = m.optInt("nodeIndex", 0);
                    String onVal = m.optString("onValue", "1").trim();
                    if (onVal.isEmpty()) onVal = "1";
                    String offVal = m.optString("offValue", "0").trim();
                    if (offVal.isEmpty()) offVal = "0";
                    String val = (allOn && anyForced) ? "null" : (allOn ? offVal : onVal);
                    apiClient.writeVisualForceVar(profile.serverUrl, profile.token, nIdx, fVar, val);
                    liveValues.put(nIdx + ":" + fVar, "null".equalsIgnoreCase(val) ? "" : val);
                }
                runOnUiThread(() -> {
                    if (!activityDestroyed) {
                        renderPinsOverlay();
                        if (afterUiCallback != null) afterUiCallback.run();
                    }
                });
            } catch (DelegateApiClient.ApiHttpException httpEx) {
                if (httpEx.isUnauthorized()) {
                    trySilentReauth(true);
                } else {
                    runOnUiThread(() -> Toast.makeText(this, httpEx.getMessage(), Toast.LENGTH_SHORT).show());
                }
            } catch (Exception e) {
                runOnUiThread(() -> Toast.makeText(this,
                        e.getMessage() != null ? e.getMessage() : "Write failed", Toast.LENGTH_SHORT).show());
            }
        }).start();
    }

    private void sendGroupForceWrite(List<JSONObject> members, String value, Runnable afterUiCallback) {
        if (members == null || members.isEmpty()) return;
        new Thread(() -> {
            try {
                for (JSONObject m : members) {
                    String fVar = resolveEffectiveForceVar(m);
                    if (fVar.isEmpty()) continue;
                    int nIdx = m.optInt("nodeIndex", 0);
                    apiClient.writeVisualForceVar(profile.serverUrl, profile.token, nIdx, fVar, value);
                    liveValues.put(nIdx + ":" + fVar, "null".equalsIgnoreCase(value) ? "" : value);
                }
                runOnUiThread(() -> {
                    if (!activityDestroyed) {
                        renderPinsOverlay();
                        if (afterUiCallback != null) afterUiCallback.run();
                    }
                });
            } catch (DelegateApiClient.ApiHttpException httpEx) {
                if (httpEx.isUnauthorized()) {
                    trySilentReauth(true);
                } else {
                    runOnUiThread(() -> Toast.makeText(this, httpEx.getMessage(), Toast.LENGTH_SHORT).show());
                }
            } catch (Exception e) {
                runOnUiThread(() -> Toast.makeText(this,
                        e.getMessage() != null ? e.getMessage() : "Write failed", Toast.LENGTH_SHORT).show());
            }
        }).start();
    }

    private static String capitalizeWord(String raw) {
        if (raw == null || raw.isEmpty()) return "Element";
        return Character.toUpperCase(raw.charAt(0)) + raw.substring(1);
    }

    private TextView makeInlineMiniButton(String label, String bgHex, String textHex) {
        TextView tv = new TextView(this);
        tv.setText(label);
        tv.setTextSize(11f);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setTextColor(Color.parseColor(textHex));
        tv.setPadding(dp(5), dp(1), dp(5), dp(1));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.parseColor(bgHex));
        bg.setCornerRadius(dp(999));
        bg.setStroke(dp(1), Color.parseColor(DelegateTheme.BORDER));
        tv.setBackground(bg);
        return tv;
    }

    private List<Map.Entry<String, String>> findListOptions(int nodeIndex, String readingVar, String forceVar) {
        JSONObject nodeMeta = nodeMetaByIndex.get(nodeIndex);
        if (nodeMeta == null) return List.of();
        JSONArray lists = nodeMeta.optJSONArray("lists");
        if (lists == null) return List.of();
        for (int i = 0; i < lists.length(); i++) {
            JSONObject lObj = lists.optJSONObject(i);
            if (lObj == null) continue;
            String st = normalizeVarKey(lObj.optString("state", ""));
            String fc = normalizeVarKey(lObj.optString("force", ""));
            if ((!readingVar.isEmpty() && readingVar.equals(st))
                    || (!forceVar.isEmpty() && forceVar.equals(fc))) {
                JSONArray opts = lObj.optJSONArray("options");
                if (opts == null) return List.of();
                List<Map.Entry<String, String>> out = new ArrayList<>();
                boolean explicitRange = lObj.optBoolean("isRangeList", false);
                for (int j = 0; j < opts.length(); j++) {
                    JSONObject o = opts.optJSONObject(j);
                    if (o == null) continue;
                    out.add(new LinkedHashMap.SimpleEntry<>(
                            o.optString("value", ""),
                            o.optString("label", o.optString("value", ""))));
                }
                if (explicitRange && out.size() > 1 && out.size() <= 10) {
                    return new RangeListEntries(out);
                }
                return out;
            }
        }
        return List.of();
    }

    private static final class RangeListEntries extends ArrayList<Map.Entry<String, String>> {
        RangeListEntries(List<Map.Entry<String, String>> base) {
            super(base);
        }
    }

    private static boolean isNumericRangeList(List<Map.Entry<String, String>> options) {
        if (options == null || options.isEmpty()) {
            return false;
        }
        if (options instanceof RangeListEntries) {
            return true;
        }
        if (options.size() <= 10) {
            return false;
        }
        for (Map.Entry<String, String> opt : options) {
            String k = opt.getKey() == null ? "" : opt.getKey().trim();
            String v = opt.getValue() == null ? "" : opt.getValue().trim();
            if (!k.matches("^-?[0-9]+(\\.[0-9]+)?$") || !v.matches("^-?[0-9]+(\\.[0-9]+)?$")) {
                return false;
            }
        }
        return true;
    }

    private void openListPickerDialog(
            String title,
            int nodeIndex,
            String forceVar,
            String curVal,
            boolean isForced,
            List<Map.Entry<String, String>> options) {
        List<String> labels = new ArrayList<>();
        List<String> values = new ArrayList<>();
        for (Map.Entry<String, String> opt : options) {
            String marker = opt.getKey().equals(curVal) ? " ✓" : "";
            labels.add(opt.getValue() + marker);
            values.add(opt.getKey());
        }
        if (isForced) {
            labels.add("↺ Release Force (null)");
            values.add("null");
        }

        AlertDialog dlg = new AlertDialog.Builder(this)
                .setTitle(title + " (" + forceVar + ")")
                .setItems(labels.toArray(new String[0]), (d, which) -> sendForceWrite(nodeIndex, forceVar, values.get(which)))
                .setNegativeButton("Cancel", null)
                .create();
        dlg.setOnShowListener(d -> DelegateDialogs.applyDarkTheme(dlg, this));
        dlg.show();
    }

    private void openForceValueDialog(String title, int nodeIndex, String forceVar, String curVal, boolean isForced) {
        EditText input = new EditText(this);
        input.setInputType(InputType.TYPE_CLASS_TEXT);
        input.setText(curVal);
        input.setTextColor(Color.parseColor(DelegateTheme.TEXT_MAIN));
        input.setPadding(dp(16), dp(12), dp(16), dp(12));

        AlertDialog.Builder b = new AlertDialog.Builder(this)
                .setTitle("Force " + title + " (" + forceVar + ")")
                .setView(input)
                .setPositiveButton("Write", (d, w) -> sendForceWrite(nodeIndex, forceVar, input.getText().toString().trim()))
                .setNegativeButton("Cancel", null);
        if (isForced) {
            b.setNeutralButton("Release (null)", (d, w) -> sendForceWrite(nodeIndex, forceVar, "null"));
        }
        AlertDialog dlg = b.create();
        dlg.setOnShowListener(d -> DelegateDialogs.applyDarkTheme(dlg, this));
        dlg.show();
    }

    private void sendForceWrite(int nodeIndex, String forceVar, String value) {
        new Thread(() -> {
            try {
                apiClient.writeVisualForceVar(profile.serverUrl, profile.token, nodeIndex, forceVar, value);
                liveValues.put(nodeIndex + ":" + normalizeVarKey(forceVar),
                        "null".equalsIgnoreCase(value) ? "" : value);
                runOnUiThread(() -> {
                    if (!activityDestroyed) renderPinsOverlay();
                });
            } catch (DelegateApiClient.ApiHttpException httpEx) {
                if (httpEx.isUnauthorized()) {
                    trySilentReauth(true);
                } else {
                    runOnUiThread(() -> Toast.makeText(this, httpEx.getMessage(), Toast.LENGTH_SHORT).show());
                }
            } catch (Exception e) {
                runOnUiThread(() -> Toast.makeText(this,
                        e.getMessage() != null ? e.getMessage() : "Write failed", Toast.LENGTH_SHORT).show());
            }
        }).start();
    }

    private void updateMqttBadge() {
        if (mqttConnected) {
            statusSummaryText = "● Live MQTT";
            statusColorHex = DelegateTheme.SUCCESS;
        } else {
            statusSummaryText = "● MQTT Connecting...";
            statusColorHex = DelegateTheme.WARNING;
        }
        applyStatusDotColor();
    }

    private void updateStatusUi(String text, String hexColor) {
        runOnUiThread(() -> {
            if (activityDestroyed) return;
            statusSummaryText = text;
            statusColorHex = hexColor;
            applyStatusDotColor();
        });
    }

    private void applyStatusDotColor() {
        if (floatingStatusDot != null && floatingStatusDot.getBackground() instanceof GradientDrawable) {
            ((GradientDrawable) floatingStatusDot.getBackground()).setColor(Color.parseColor(statusColorHex));
        }
    }

    private static String normalizeVarKey(String raw) {
        if (raw == null) return "";
        String t = raw.trim();
        if (t.isEmpty() || "NULL".equalsIgnoreCase(t)) return "";
        return t.startsWith("$") ? t : "$" + t;
    }

    private static double clampPercent(double val) {
        if (Double.isNaN(val) || Double.isInfinite(val)) return 50.0;
        return Math.max(0.0, Math.min(100.0, val));
    }

    private static String defaultIconForKind(String kind) {
        switch (kind) {
            case "signal": return "📶";
            case "switch": return "💡";
            case "trigger": return "🎯";
            case "list": return "📋";
            case "variable": return "𝑥";
            case "element": return "⚡";
            case "node": return "📡";
            case "group": return "🔗";
            case "array": return "📦";
            default: return "🌡️";
        }
    }

    private static String defaultColorForKind(String kind) {
        switch (kind) {
            case "signal": return "#0891b2";
            case "switch": return "#2ea043";
            case "trigger": return "#c68611";
            case "list": return "#0d9488";
            case "variable": return "#8957e5";
            case "element": return "#c68611";
            case "node": return "#1b9aaa";
            case "group": return "#2563eb";
            case "array": return "#7c3aed";
            default: return "#2f81f7";
        }
    }

    private static String safeColorHex(String candidate, String fallback) {
        if (candidate != null && !candidate.trim().isEmpty()) {
            try {
                Color.parseColor(candidate.trim());
                return candidate.trim();
            } catch (Exception ignored) {
            }
        }
        return fallback;
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
