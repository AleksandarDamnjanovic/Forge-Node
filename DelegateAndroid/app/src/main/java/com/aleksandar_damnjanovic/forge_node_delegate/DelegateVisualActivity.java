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
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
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

    private DelegateSession session;
    private DelegateSession.DelegateProfile profile;
    private final DelegateApiClient apiClient = new DelegateApiClient();
    private final AtomicBoolean reauthInProgress = new AtomicBoolean(false);
    private volatile boolean activityDestroyed = false;

    private LinearLayout headerBar;
    private ImageView headerIcon;
    private TextView txtTitle;
    private TextView txtStatusPill;
    private FrameLayout stageContainer;
    private FrameLayout imageBox;
    private ImageView bgImageView;
    private FrameLayout pinsLayer;
    private LinearLayout placeholderOverlay;
    private TextView txtPlaceholder;
    private ProgressBar loadingSpinner;

    private LinearLayout pagesBar;
    private Button btnPrevPage;
    private HorizontalScrollView pagesScroll;
    private LinearLayout pagesPillRow;
    private Button btnNextPage;
    private TextView txtPageCounter;

    private JSONObject currentVisualObj;
    private final List<JSONObject> pagesList = new ArrayList<>();
    private final Map<Integer, JSONObject> nodeMetaByIndex = new HashMap<>();
    private final ConcurrentHashMap<String, String> liveValues = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, JSONObject> topicActivity = new ConcurrentHashMap<>();
    private final Map<String, Bitmap> bitmapCache = new ConcurrentHashMap<>();
    private final Map<String, Boolean> fetchingImages = new ConcurrentHashMap<>();

    private int activePageIndex = 0;
    private Bitmap activeBitmap = null;
    private volatile boolean mqttConnected = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        session = new DelegateSession(this);
        DelegateTheme.applyLightSystemBars(this);

        String profileId = getIntent().getStringExtra(EXTRA_PROFILE_ID);
        profile = session.getProfileById(profileId);
        if (profile == null || !profile.isVisualProfile()) {
            Toast.makeText(this, "2D Visual configuration not found", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        buildUi();
        parseAndApplyVisualJson(profile.visualJson, true);
        startConnectionAndLoad();
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        updateHeaderDensity();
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
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.parseColor(DelegateTheme.BG_APP));
        root.setLayoutParams(new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // Header
        headerBar = new LinearLayout(this);
        headerBar.setOrientation(LinearLayout.HORIZONTAL);
        headerBar.setGravity(Gravity.CENTER_VERTICAL);
        headerBar.setBackgroundColor(Color.parseColor(DelegateTheme.BG_PANEL));
        headerBar.setElevation(dp(3));

        ImageView btnBack = DelegateTheme.makePapirusIconButton(
                this, R.drawable.ic_papirus_back, "Back",
                DelegateTheme.BG_HOVER, DelegateTheme.BORDER, 38, 38, 7);
        LinearLayout.LayoutParams backLp = new LinearLayout.LayoutParams(dp(38), dp(38));
        backLp.rightMargin = dp(10);
        btnBack.setLayoutParams(backLp);
        btnBack.setOnClickListener(v -> finish());
        headerBar.addView(btnBack);

        headerIcon = DelegateIcons.createBadgeView(this, profile.iconKey, 36);
        LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(dp(36), dp(36));
        iconLp.rightMargin = dp(10);
        headerIcon.setLayoutParams(iconLp);
        headerBar.addView(headerIcon);

        LinearLayout titleCol = new LinearLayout(this);
        titleCol.setOrientation(LinearLayout.VERTICAL);
        titleCol.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        txtTitle = new TextView(this);
        txtTitle.setText(profile.getDisplayTitle());
        txtTitle.setTextColor(Color.parseColor(DelegateTheme.TEXT_MAIN));
        txtTitle.setTextSize(15.5f);
        txtTitle.setTypeface(Typeface.DEFAULT_BOLD);
        txtTitle.setSingleLine(true);
        titleCol.addView(txtTitle);

        txtStatusPill = new TextView(this);
        txtStatusPill.setText("● Connecting...");
        txtStatusPill.setTextColor(Color.parseColor(DelegateTheme.WARNING));
        txtStatusPill.setTextSize(11.5f);
        txtStatusPill.setTypeface(Typeface.DEFAULT_BOLD);
        titleCol.addView(txtStatusPill);

        headerBar.addView(titleCol);

        ImageView btnRefresh = DelegateTheme.makePapirusIconButton(
                this, R.drawable.ic_papirus_refresh, "Refresh",
                DelegateTheme.BG_HOVER, DelegateTheme.BORDER, 38, 38, 7);
        LinearLayout.LayoutParams refLp = new LinearLayout.LayoutParams(dp(38), dp(38));
        refLp.leftMargin = dp(8);
        btnRefresh.setLayoutParams(refLp);
        btnRefresh.setOnClickListener(v -> {
            refreshConfigAndPoll();
            Toast.makeText(this, "Refreshing live values...", Toast.LENGTH_SHORT).show();
        });
        headerBar.addView(btnRefresh);

        root.addView(headerBar);
        updateHeaderDensity();

        // Main stage container - fills remaining space across both portrait and widescreen
        stageContainer = new FrameLayout(this);
        stageContainer.setBackgroundColor(Color.parseColor("#E6ECF7"));
        stageContainer.setClipChildren(false);
        stageContainer.setClipToPadding(false);
        stageContainer.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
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
        root.addView(stageContainer);

        // Bottom set switcher bar (visible when pages.size() > 1)
        pagesBar = new LinearLayout(this);
        pagesBar.setOrientation(LinearLayout.HORIZONTAL);
        pagesBar.setGravity(Gravity.CENTER_VERTICAL);
        pagesBar.setBackgroundColor(Color.parseColor(DelegateTheme.BG_PANEL));
        pagesBar.setElevation(dp(4));
        pagesBar.setPadding(dp(10), dp(6), dp(10), dp(6));
        pagesBar.setVisibility(View.GONE);
        pagesBar.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        btnPrevPage = makePagerNavButton("‹");
        btnPrevPage.setOnClickListener(v -> switchToPage(activePageIndex - 1));
        pagesBar.addView(btnPrevPage);

        pagesScroll = new HorizontalScrollView(this);
        pagesScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout.LayoutParams scrollLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        scrollLp.leftMargin = dp(6);
        scrollLp.rightMargin = dp(6);
        pagesScroll.setLayoutParams(scrollLp);

        pagesPillRow = new LinearLayout(this);
        pagesPillRow.setOrientation(LinearLayout.HORIZONTAL);
        pagesPillRow.setGravity(Gravity.CENTER_VERTICAL);
        pagesScroll.addView(pagesPillRow);
        pagesBar.addView(pagesScroll);

        btnNextPage = makePagerNavButton("›");
        btnNextPage.setOnClickListener(v -> switchToPage(activePageIndex + 1));
        pagesBar.addView(btnNextPage);

        txtPageCounter = new TextView(this);
        txtPageCounter.setTextColor(Color.parseColor(DelegateTheme.TEXT_MUTED));
        txtPageCounter.setTextSize(12f);
        txtPageCounter.setTypeface(Typeface.DEFAULT_BOLD);
        txtPageCounter.setPadding(dp(8), 0, dp(2), 0);
        pagesBar.addView(txtPageCounter);

        root.addView(pagesBar);
        setContentView(root);
    }

    private void updateHeaderDensity() {
        boolean landscape = getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
        headerBar.setPadding(dp(12), dp(landscape ? 6 : 10), dp(12), dp(landscape ? 6 : 10));
    }

    private Button makePagerNavButton(String label) {
        Button b = new Button(this);
        b.setText(label);
        b.setTextSize(17f);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setTextColor(Color.parseColor(DelegateTheme.TEXT_MAIN));
        b.setAllCaps(false);
        b.setPadding(0, 0, 0, 0);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.parseColor(DelegateTheme.BG_HOVER));
        bg.setCornerRadius(dp(8));
        bg.setStroke(dp(1), Color.parseColor(DelegateTheme.BORDER));
        b.setBackground(bg);
        b.setLayoutParams(new LinearLayout.LayoutParams(dp(36), dp(32)));
        return b;
    }

    private void startConnectionAndLoad() {
        refreshConfigAndPoll();
        startStream();
    }

    private void refreshConfigAndPoll() {
        new Thread(() -> {
            try {
                JSONObject resp = apiClient.getVisualConfig(profile.serverUrl, profile.token);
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
            String resolvedName = visual.optString("name", "").trim();
            if (!resolvedName.isEmpty()) {
                profile.visualSetName = resolvedName;
                profile.delegateName = resolvedName;
            }
            session.updateProfile(profile);
        }

        runOnUiThread(() -> {
            if (activityDestroyed) return;
            if (visual != null) {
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
            updatePagesBarUi();
            return;
        }
        try {
            currentVisualObj = new JSONObject(jsonStr);
            String title = currentVisualObj.optString("name", "").trim();
            if (!title.isEmpty()) {
                txtTitle.setText(title);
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
            updatePagesBarUi();
            renderActivePage();
        } catch (Exception e) {
            txtPlaceholder.setText("Invalid visual data");
            loadingSpinner.setVisibility(View.GONE);
            placeholderOverlay.setVisibility(View.VISIBLE);
        }
    }

    private void switchToPage(int idx) {
        if (pagesList.isEmpty()) return;
        int clamped = Math.max(0, Math.min(pagesList.size() - 1, idx));
        if (clamped == activePageIndex) return;
        activePageIndex = clamped;
        updatePagesBarUi();
        renderActivePage();
    }

    private void updatePagesBarUi() {
        if (pagesList.size() <= 1) {
            pagesBar.setVisibility(View.GONE);
            return;
        }
        pagesBar.setVisibility(View.VISIBLE);
        pagesPillRow.removeAllViews();

        btnPrevPage.setEnabled(activePageIndex > 0);
        btnPrevPage.setAlpha(activePageIndex > 0 ? 1f : 0.4f);
        btnNextPage.setEnabled(activePageIndex < pagesList.size() - 1);
        btnNextPage.setAlpha(activePageIndex < pagesList.size() - 1 ? 1f : 0.4f);
        txtPageCounter.setText((activePageIndex + 1) + " / " + pagesList.size());

        for (int i = 0; i < pagesList.size(); i++) {
            final int pageIdx = i;
            JSONObject page = pagesList.get(i);
            String pageName = page.optString("name", "Set " + (i + 1)).trim();
            if (pageName.isEmpty()) pageName = "Set " + (i + 1);

            Button pill = new Button(this);
            pill.setText(pageName);
            pill.setAllCaps(false);
            pill.setTextSize(12.5f);
            boolean active = (i == activePageIndex);
            pill.setTypeface(active ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
            pill.setTextColor(Color.parseColor(active ? "#FFFFFF" : DelegateTheme.TEXT_MAIN));
            pill.setPadding(dp(12), dp(4), dp(12), dp(4));

            GradientDrawable bg = new GradientDrawable();
            bg.setColor(Color.parseColor(active ? DelegateTheme.PRIMARY : DelegateTheme.BG_HOVER));
            bg.setCornerRadius(dp(999));
            bg.setStroke(dp(1), Color.parseColor(active ? DelegateTheme.PRIMARY : DelegateTheme.BORDER));
            pill.setBackground(bg);

            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, dp(32));
            if (i > 0) lp.leftMargin = dp(6);
            pill.setLayoutParams(lp);
            pill.setOnClickListener(v -> switchToPage(pageIdx));
            pagesPillRow.addView(pill);

            if (active) {
                pill.post(() -> {
                    int targetX = Math.max(0, pill.getLeft() - dp(32));
                    pagesScroll.smoothScrollTo(targetX, 0);
                });
            }
        }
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
        if (imageUrl.isEmpty()) {
            activeBitmap = null;
            imageBox.setVisibility(View.GONE);
            placeholderOverlay.setVisibility(View.VISIBLE);
            loadingSpinner.setVisibility(View.GONE);
            txtPlaceholder.setText("No image configured for this set");
            return;
        }

        Bitmap cached = bitmapCache.get(imageUrl);
        if (cached != null) {
            activeBitmap = cached;
            bgImageView.setImageBitmap(cached);
            placeholderOverlay.setVisibility(View.GONE);
            imageBox.setVisibility(View.VISIBLE);
            layoutImageBoxToStage();
            renderPinsOverlay();
            return;
        }

        imageBox.setVisibility(View.GONE);
        placeholderOverlay.setVisibility(View.VISIBLE);
        loadingSpinner.setVisibility(View.VISIBLE);
        txtPlaceholder.setText("Loading image...");

        if (fetchingImages.putIfAbsent(imageUrl, Boolean.TRUE) != null) {
            return;
        }

        new Thread(() -> {
            try {
                byte[] bytes = apiClient.fetchVisualImageBytes(profile.serverUrl, profile.token, imageUrl);
                Bitmap bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
                if (bmp == null) {
                    throw new Exception("Unsupported or corrupted image");
                }
                bitmapCache.put(imageUrl, bmp);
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

    private void showImageLoadError(String msg) {
        runOnUiThread(() -> {
            if (activityDestroyed) return;
            loadingSpinner.setVisibility(View.GONE);
            txtPlaceholder.setText(msg);
            placeholderOverlay.setVisibility(View.VISIBLE);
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

        for (int i = 0; i < items.length(); i++) {
            JSONObject item = items.optJSONObject(i);
            if (item == null) continue;
            View pinView = buildPinView(item);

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

    private View buildPinView(JSONObject item) {
        String kind = item.optString("kind", "sensor").trim().toLowerCase(Locale.ROOT);
        int nodeIndex = item.optInt("nodeIndex", 0);
        String label = item.optString("label", "").trim();
        String description = item.optString("description", "").trim();
        String readingVar = normalizeVarKey(item.optString("readingVar", ""));
        String forceVar = normalizeVarKey(item.optString("forceVar", ""));
        String elementType = item.optString("elementType", "").trim().toLowerCase(Locale.ROOT);
        String onVal = item.optString("onValue", "1").trim();
        if (onVal.isEmpty()) onVal = "1";
        String offVal = item.optString("offValue", "0").trim();
        if (offVal.isEmpty()) offVal = "0";
        String unit = item.optString("unit", "").trim();
        String icon = item.optString("icon", "").trim();
        String colorHex = safeColorHex(item.optString("color", ""), defaultColorForKind(kind));
        String size = item.optString("size", "md").trim().toLowerCase(Locale.ROOT);
        boolean writable = item.optBoolean("writable", false);
        boolean showNodeMeta = !item.has("showNodeMeta") || item.optBoolean("showNodeMeta", true);

        if (icon.isEmpty()) {
            icon = defaultIconForKind(kind);
        }

        float textSize = "sm".equals(size) ? 10.5f : ("lg".equals(size) ? 13.5f : 11.5f);
        int padH = dp("sm".equals(size) ? 6 : ("lg".equals(size) ? 10 : 8));
        int padV = dp("sm".equals(size) ? 3 : ("lg".equals(size) ? 6 : 4));

        LinearLayout pin = new LinearLayout(this);
        pin.setOrientation(LinearLayout.VERTICAL);
        pin.setGravity(Gravity.CENTER_HORIZONTAL);
        pin.setPadding(padH, padV, padH, padV);
        pin.setElevation(dp(4));

        LinearLayout topRow = new LinearLayout(this);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setGravity(Gravity.CENTER_VERTICAL);

        if (!icon.isEmpty()) {
            TextView tvIcon = new TextView(this);
            tvIcon.setText(icon);
            tvIcon.setTextSize(textSize + 1f);
            tvIcon.setPadding(0, 0, dp(3), 0);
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
            tvState.setTextSize(textSize - 1f);
            tvState.setTypeface(Typeface.DEFAULT_BOLD);
            tvState.setPadding(dp(6), dp(1), dp(6), dp(1));
            GradientDrawable badgeBg = new GradientDrawable();
            badgeBg.setColor(Color.parseColor(isOn ? DelegateTheme.SUCCESS : "#64748B"));
            badgeBg.setCornerRadius(dp(999));
            tvState.setBackground(badgeBg);
            topRow.addView(tvState);

            final String nextVal = isOn ? offVal : onVal;
            pin.setOnClickListener(v -> openElementDetailDialog(item));
            if (!forceVar.isEmpty()) {
                pin.setOnLongClickListener(v -> {
                    v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                    sendForceWrite(nodeIndex, forceVar, nextVal);
                    return true;
                });
            }
        } else if ("node".equals(kind)) {
            JSONObject nodeMeta = nodeMetaByIndex.get(nodeIndex);
            String nodeTopic = nodeMeta != null ? nodeMeta.optString("topic", "") : "";
            JSONObject act = nodeTopic.isEmpty() ? null : topicActivity.get(nodeTopic);
            boolean activeTopic = act != null && act.optInt("count", 0) > 0;
            if (activeTopic) {
                strokeColor = DelegateTheme.SUCCESS;
            }
            if (showNodeMeta) {
                TextView tvMeta = new TextView(this);
                tvMeta.setText("#" + nodeIndex);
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
            LinearLayout.LayoutParams dLp = new LinearLayout.LayoutParams(dp(7), dp(7));
            dLp.leftMargin = dp(4);
            dot.setLayoutParams(dLp);
            topRow.addView(dot);

            pin.setOnClickListener(v -> openElementDetailDialog(item));
        } else if ("element".equals(kind)) {
            List<Map.Entry<String, String>> listOpts = findListOptions(nodeIndex, readingVar, forceVar);
            String rVal = readingVar.isEmpty() ? "" : liveValues.getOrDefault(nodeIndex + ":" + readingVar, "");
            String fVal = forceVar.isEmpty() ? "" : liveValues.getOrDefault(nodeIndex + ":" + forceVar, "");
            String fTrim = fVal.trim();
            boolean isForced = !forceVar.isEmpty() && !fTrim.isEmpty() && !"null".equalsIgnoreCase(fTrim);
            String activeVal = isForced ? fTrim : rVal.trim();

            if (!listOpts.isEmpty()) {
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
            } else if ("trigger".equals(elementType)) {
                TextView tvVal = new TextView(this);
                String unitSuffix = unit.isEmpty() ? "" : (" " + unit);
                tvVal.setText(activeVal.isEmpty() ? "⚡" : (activeVal + unitSuffix));
                tvVal.setTextColor(Color.parseColor(DelegateTheme.PRIMARY));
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
        cardBg.setCornerRadius(dp(12));
        cardBg.setStroke(dp(2), Color.parseColor(strokeColor));
        pin.setBackground(cardBg);

        return pin;
    }

    private void openElementDetailDialog(JSONObject item) {
        String kind = item.optString("kind", "sensor").trim().toLowerCase(Locale.ROOT);
        int nodeIndex = item.optInt("nodeIndex", 0);
        String rawLabel = item.optString("label", "").trim();
        String description = item.optString("description", "").trim();
        String readingVar = normalizeVarKey(item.optString("readingVar", ""));
        String forceVar = normalizeVarKey(item.optString("forceVar", ""));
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
            if ("element".equals(kind)) {
                List<Map.Entry<String, String>> listOpts = findListOptions(nodeIndex, readingVar, forceVar);
                for (Map.Entry<String, String> opt : listOpts) {
                    if (opt.getKey().equals(activeVal)) {
                        shown = opt.getValue() + " (" + activeVal + ")";
                        break;
                    }
                }
            }
            if (isForced) shown += "  (FORCED)";
            tvBigVal.setText(shown);
            tvBigVal.setTextColor(Color.parseColor(isForced ? DelegateTheme.WARNING : DelegateTheme.TEXT_MAIN));
        }
        valBox.addView(tvBigVal);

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
            final String nextVal = isOn ? offVal : onVal;
            builder.setPositiveButton(isOn ? "Turn OFF" : "Turn ON",
                    (d, w) -> sendForceWrite(nodeIndex, forceVar, nextVal));
            if (isForced) {
                builder.setNeutralButton("↺ Release Force",
                        (d, w) -> sendForceWrite(nodeIndex, forceVar, "null"));
            }
            builder.setNegativeButton("Close", null);
        } else if ("element".equals(kind)) {
            List<Map.Entry<String, String>> listOpts = findListOptions(nodeIndex, readingVar, forceVar);
            if (!listOpts.isEmpty() && !forceVar.isEmpty()) {
                builder.setPositiveButton("Select Option",
                        (d, w) -> openListPickerDialog(displayTitle, nodeIndex, forceVar, activeVal, isForced, listOpts));
                if (isForced) {
                    builder.setNeutralButton("↺ Release Force",
                            (d, w) -> sendForceWrite(nodeIndex, forceVar, "null"));
                }
                builder.setNegativeButton("Close", null);
            } else if ("trigger".equals(elementType) && !forceVar.isEmpty()) {
                builder.setPositiveButton("⚡ Trigger",
                        (d, w) -> sendForceWrite(nodeIndex, forceVar, "1"));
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
                for (int j = 0; j < opts.length(); j++) {
                    JSONObject o = opts.optJSONObject(j);
                    if (o == null) continue;
                    out.add(new LinkedHashMap.SimpleEntry<>(
                            o.optString("value", ""),
                            o.optString("label", o.optString("value", ""))));
                }
                return out;
            }
        }
        return List.of();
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
            txtStatusPill.setText("● Live MQTT");
            txtStatusPill.setTextColor(Color.parseColor(DelegateTheme.SUCCESS));
        } else {
            txtStatusPill.setText("● MQTT Connecting...");
            txtStatusPill.setTextColor(Color.parseColor(DelegateTheme.WARNING));
        }
    }

    private void updateStatusUi(String text, String hexColor) {
        runOnUiThread(() -> {
            if (activityDestroyed) return;
            txtStatusPill.setText(text);
            txtStatusPill.setTextColor(Color.parseColor(hexColor));
        });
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
            case "switch": return "💡";
            case "variable": return "𝑥";
            case "element": return "⚡";
            case "node": return "📡";
            default: return "🌡️";
        }
    }

    private static String defaultColorForKind(String kind) {
        switch (kind) {
            case "switch": return "#2ea043";
            case "variable": return "#8957e5";
            case "element": return "#c68611";
            case "node": return "#1b9aaa";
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
