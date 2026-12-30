package com.aleksandar_damnjanovic.forge_node_delegate;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.ImageDecoder;
import android.graphics.Typeface;
import android.graphics.drawable.AnimatedImageDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputFilter;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.MediaController;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;
import android.widget.VideoView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.SwitchCompat;
import androidx.appcompat.widget.TooltipCompat;
import androidx.core.content.FileProvider;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.net.URI;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

public class DelegateDashboardActivity extends AppCompatActivity {

    public static final String EXTRA_PROFILE_ID = "profile_id";
    public static final String EXTRA_INLINE_PROFILE_JSON = "inline_profile_json";

    private DelegateSession session;
    private DelegateSession.DelegateProfile profile;
    private final DelegateApiClient apiClient = new DelegateApiClient();
    private final AtomicBoolean reauthInProgress = new AtomicBoolean(false);
    private volatile boolean activityDestroyed = false;

    private ImageView headerIcon;
    private TextView txtTitle;
    private TextView txtStatusPill;
    private LinearLayout cardsContainer;

    private int currentDelegateIndex = 0;
    private JSONObject currentDelegateObj;

    private byte[] pendingSaveBytes;
    private String pendingSaveFileName;
    private DelegateApiClient.StreamFeedHandle activeFeedHandle;
    private AlertDialog activeFeedDialog;

    private final ActivityResultLauncher<Intent> createDocumentLauncher =
            registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> {
                if (result.getResultCode() != Activity.RESULT_OK || result.getData() == null) {
                    return;
                }
                Uri targetUri = result.getData().getData();
                byte[] bytesToWrite = pendingSaveBytes;
                String savedName = pendingSaveFileName != null ? pendingSaveFileName : "stream_file";
                pendingSaveBytes = null;
                pendingSaveFileName = null;
                if (targetUri == null || bytesToWrite == null) {
                    return;
                }
                new Thread(() -> {
                    try (OutputStream os = getContentResolver().openOutputStream(targetUri)) {
                        if (os == null) {
                            throw new Exception("Could not open destination file");
                        }
                        os.write(bytesToWrite);
                        os.flush();
                        runOnUiThread(() -> {
                            if (!activityDestroyed) {
                                Toast.makeText(this, "Saved " + savedName, Toast.LENGTH_LONG).show();
                            }
                        });
                    } catch (Exception e) {
                        runOnUiThread(() -> {
                            if (!activityDestroyed) {
                                Toast.makeText(this, "Save failed: " + e.getMessage(), Toast.LENGTH_LONG).show();
                            }
                        });
                    }
                }).start();
            });

    private interface ValueUpdater {
        void onValue(String val);
    }

    private final Map<String, TextView> sensorValueViews = new HashMap<>();
    private final Map<String, SwitchCompat> switchViews = new HashMap<>();
    private final Map<String, TextView> controlCurrentViews = new HashMap<>();
    private final Map<String, ValueUpdater> roleUpdaters = new HashMap<>();
    private final Map<String, List<ValueUpdater>> companionUpdaters = new HashMap<>();
    private final Map<String, List<ValueUpdater>> syncMemberUpdaters = new HashMap<>();
    private final Map<String, Boolean> suppressSwitchEvents = new HashMap<>();
    private final Map<String, String> effectiveUnits = new HashMap<>();
    private final Map<String, String> lastTelemetryValues = new HashMap<>();
    private final Map<String, DelegateApiClient.StreamFetchResult> onceStreamCache = new java.util.concurrent.ConcurrentHashMap<>();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        DelegateTheme.applyLightSystemBars(this);
        session = new DelegateSession(this);
        String profileId = getIntent() != null ? getIntent().getStringExtra(EXTRA_PROFILE_ID) : null;
        profile = session.getProfileById(profileId);
        if (profile == null && getIntent() != null) {
            profile = DelegateSession.parseInlineProfile(getIntent().getStringExtra(EXTRA_INLINE_PROFILE_JSON));
        }
        if (profile == null) {
            goToDelegates();
            return;
        }

        buildUi();
        if (profile.isStreamProfile()) {
            renderStandaloneStreamProfile();
            if (profile.serverUrl != null && !profile.serverUrl.trim().isEmpty()
                    && profile.token != null && !profile.token.trim().isEmpty()) {
                startSseStream();
            } else {
                txtStatusPill.setText("● Direct Stream");
                txtStatusPill.setTextColor(Color.parseColor(DelegateTheme.CYAN));
            }
            return;
        }
        renderCachedDelegate();
        if (profile.token == null || profile.token.isEmpty()) {
            handleSessionExpired(null, null);
        } else {
            refreshConfigAndStartStream();
        }
    }

    @Override
    protected void onDestroy() {
        activityDestroyed = true;
        super.onDestroy();
        stopActiveContinuousFeed();
        apiClient.stopStream();
    }

    private void stopActiveContinuousFeed() {
        DelegateApiClient.StreamFeedHandle handle = activeFeedHandle;
        activeFeedHandle = null;
        if (handle != null) {
            try {
                handle.close();
            } catch (Exception ignored) {
            }
        }
        AlertDialog dlg = activeFeedDialog;
        activeFeedDialog = null;
        if (dlg != null && dlg.isShowing()) {
            try {
                dlg.dismiss();
            } catch (Exception ignored) {
            }
        }
    }

    private void buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.parseColor(DelegateTheme.BG_APP));

        // Header
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(12), dp(14), dp(14), dp(14));
        header.setBackgroundColor(Color.parseColor(DelegateTheme.BG_PANEL));

        ImageView btnBack = DelegateTheme.makePapirusIconButton(
                this, R.drawable.ic_papirus_back, "Back to Delegates",
                DelegateTheme.BG_CARD_ALT, DelegateTheme.BORDER, 38, 36, 7);
        LinearLayout.LayoutParams backLp = new LinearLayout.LayoutParams(dp(38), dp(36));
        backLp.rightMargin = dp(10);
        btnBack.setLayoutParams(backLp);
        btnBack.setOnClickListener(v -> goToDelegates());
        header.addView(btnBack);

        headerIcon = DelegateIcons.createBadgeView(
                this,
                profile != null ? profile.iconKey : DelegateIcons.DEFAULT_KEY,
                38
        );
        LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(dp(38), dp(38));
        iconLp.rightMargin = dp(10);
        headerIcon.setLayoutParams(iconLp);
        header.addView(headerIcon);

        LinearLayout titleCol = new LinearLayout(this);
        titleCol.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams titleColLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        titleCol.setLayoutParams(titleColLp);

        txtTitle = new TextView(this);
        txtTitle.setText(profile != null ? profile.getDisplayTitle() : "FN Delegate");
        txtTitle.setTextColor(Color.parseColor(DelegateTheme.TEXT_MAIN));
        txtTitle.setTextSize(17.5f);
        txtTitle.setTypeface(Typeface.DEFAULT_BOLD);
        titleCol.addView(txtTitle);

        txtStatusPill = new TextView(this);
        txtStatusPill.setText("● Connecting...");
        txtStatusPill.setTextColor(Color.parseColor(DelegateTheme.WARNING));
        txtStatusPill.setTextSize(12);
        titleCol.addView(txtStatusPill);

        header.addView(titleCol);

        ImageView btnPrefs = DelegateTheme.makePapirusIconButton(
                this, R.drawable.ic_papirus_config_none, "Delegate Preferences",
                DelegateTheme.BG_CARD_ALT, DelegateTheme.BORDER, 38, 36, 7);
        LinearLayout.LayoutParams prefsLp = new LinearLayout.LayoutParams(dp(38), dp(36));
        prefsLp.rightMargin = dp(6);
        btnPrefs.setLayoutParams(prefsLp);
        btnPrefs.setOnClickListener(v -> openPreferencesDialog());
        header.addView(btnPrefs);

        ImageView btnRefresh = DelegateTheme.makePapirusIconButton(
                this, R.drawable.ic_papirus_refresh, "Refresh",
                DelegateTheme.BG_CARD_ALT, DelegateTheme.BORDER, 38, 36, 7);
        LinearLayout.LayoutParams refLp = new LinearLayout.LayoutParams(dp(38), dp(36));
        btnRefresh.setLayoutParams(refLp);
        btnRefresh.setOnClickListener(v -> {
            if (profile != null && profile.isStreamProfile()) {
                renderStandaloneStreamProfile();
            } else {
                refreshConfigAndRead();
            }
        });
        header.addView(btnRefresh);

        root.addView(header);

        View divider = new View(this);
        divider.setBackgroundColor(Color.parseColor(DelegateTheme.BORDER));
        divider.setLayoutParams(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(1)));
        root.addView(divider);

        ScrollView scroll = new ScrollView(this);
        scroll.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        cardsContainer = new LinearLayout(this);
        cardsContainer.setOrientation(LinearLayout.VERTICAL);
        cardsContainer.setPadding(dp(16), dp(16), dp(16), dp(24));
        scroll.addView(cardsContainer);

        root.addView(scroll);
        setContentView(root);
    }

    private void renderCachedDelegate() {
        String cached = profile != null ? profile.delegateJson : "";
        if (cached != null && !cached.isEmpty()) {
            try {
                renderDelegate(new JSONObject(cached));
            } catch (Exception ignored) {
            }
        }
    }

    private boolean isUnauthorizedError(Exception e) {
        if (e instanceof DelegateApiClient.ApiHttpException) {
            return ((DelegateApiClient.ApiHttpException) e).isUnauthorized();
        }
        return e != null && e.getMessage() != null && e.getMessage().contains("401");
    }

    private void refreshConfigAndStartStream() {
        new Thread(() -> {
            try {
                String knownHash = (profile.delegateJson != null && !profile.delegateJson.isEmpty())
                        ? profile.delegateHash : "";
                JSONObject resp = apiClient.getConfig(profile.serverUrl, profile.token, knownHash, false);
                String hash = resp.optString("hash", "").trim();
                if (resp.optBoolean("unchanged", false) && profile.delegateJson != null && !profile.delegateJson.isEmpty()) {
                    if (!hash.isEmpty() && !hash.equals(profile.delegateHash)) {
                        profile.delegateHash = hash;
                        session.updateProfile(profile);
                    }
                } else {
                    JSONObject delegate = resp.getJSONObject("delegate");
                    profile.applyDelegateJson(delegate.toString(), hash);
                    session.updateProfile(profile);
                    runOnUiThread(() -> {
                        if (!activityDestroyed) renderDelegate(delegate);
                    });
                }
            } catch (Exception e) {
                if (isUnauthorizedError(e)) {
                    handleSessionExpired(null, null);
                    return;
                }
            }
            startSseStream();
        }).start();
    }

    private void refreshConfigAndRead() {
        new Thread(() -> {
            try {
                String knownHash = (profile.delegateJson != null && !profile.delegateJson.isEmpty())
                        ? profile.delegateHash : "";
                JSONObject resp = apiClient.getConfig(profile.serverUrl, profile.token, knownHash, false);
                String hash = resp.optString("hash", "").trim();
                if (!resp.optBoolean("unchanged", false) || profile.delegateJson == null || profile.delegateJson.isEmpty()) {
                    JSONObject delegate = resp.getJSONObject("delegate");
                    profile.applyDelegateJson(delegate.toString(), hash);
                    session.updateProfile(profile);
                    runOnUiThread(() -> {
                        if (!activityDestroyed) renderDelegate(delegate);
                    });
                }
                apiClient.requestRead(profile.serverUrl, profile.token);
            } catch (Exception e) {
                if (isUnauthorizedError(e)) {
                    handleSessionExpired(null, null);
                } else {
                    runOnUiThread(() -> Toast.makeText(this, "Refresh failed: " + e.getMessage(), Toast.LENGTH_SHORT).show());
                }
            }
        }).start();
    }

    private void startSseStream() {
        if (activityDestroyed || profile == null || profile.token == null || profile.token.isEmpty()) {
            return;
        }
        apiClient.startStream(profile.serverUrl, profile.token, new DelegateApiClient.StreamListener() {
            @Override
            public void onConnected() {
                runOnUiThread(() -> {
                    txtStatusPill.setText("● Live");
                    txtStatusPill.setTextColor(Color.parseColor(DelegateTheme.SUCCESS));
                });
            }

            @Override
            public void onTelemetry(JSONObject values) {
                runOnUiThread(() -> applyTelemetryValues(values));
            }

            @Override
            public void onStatus(String message) {
                runOnUiThread(() -> {
                    txtStatusPill.setText("● " + message);
                    txtStatusPill.setTextColor(Color.parseColor(DelegateTheme.WARNING));
                });
            }

            @Override
            public void onDisconnected(String reason, boolean authError) {
                if (authError) {
                    handleSessionExpired(null, null);
                } else {
                    runOnUiThread(() -> {
                        txtStatusPill.setText("● Disconnected");
                        txtStatusPill.setTextColor(Color.parseColor(DelegateTheme.DANGER));
                        Toast.makeText(DelegateDashboardActivity.this, reason, Toast.LENGTH_SHORT).show();
                    });
                }
            }
        });
    }

    private void renderDelegate(JSONObject delegate) {
        this.currentDelegateObj = delegate;
        this.currentDelegateIndex = delegate.optInt("index", 0);
        String name = delegate.optString("name", "").trim();
        if (name.isEmpty() && profile != null) {
            name = profile.getDisplayTitle();
        }
        if (name.isEmpty()) {
            name = "FN Delegate";
        }
        txtTitle.setText(name);

        cardsContainer.removeAllViews();
        sensorValueViews.clear();
        switchViews.clear();
        controlCurrentViews.clear();
        roleUpdaters.clear();
        companionUpdaters.clear();
        syncMemberUpdaters.clear();
        suppressSwitchEvents.clear();
        effectiveUnits.clear();

        JSONArray items = delegate.optJSONArray("items");
        if (items == null || items.length() == 0) {
            TextView empty = new TextView(this);
            empty.setText("No controls or sensors are assigned to this delegate.");
            empty.setTextColor(Color.parseColor(DelegateTheme.TEXT_MUTED));
            empty.setTextSize(14);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(dp(16), dp(40), dp(16), dp(40));
            cardsContainer.addView(empty);
            return;
        }

        boolean hasSwitchForce = false;
        boolean hasFun = false;
        for (int i = 0; i < items.length(); i++) {
            JSONObject it = items.optJSONObject(i);
            if (it == null) continue;
            String r = it.optString("role", "");
            if ("switch_force".equals(r)) {
                hasSwitchForce = true;
            } else if ("fun".equals(r)) {
                hasFun = true;
            } else if ("group".equals(r)) {
                JSONArray subs = it.optJSONArray("subItems");
                if (subs != null) {
                    for (int si = 0; si < subs.length(); si++) {
                        JSONObject sub = subs.optJSONObject(si);
                        if (sub == null) continue;
                        String sr = sub.optString("role", "");
                        if ("switch_force".equals(sr)) hasSwitchForce = true;
                        else if ("fun".equals(sr)) hasFun = true;
                    }
                }
            }
        }
        if (hasSwitchForce || hasFun) {
            cardsContainer.addView(buildSwitchForceLegendCard(hasSwitchForce));
        }

        for (int i = 0; i < items.length(); i++) {
            JSONObject item = items.optJSONObject(i);
            if (item == null) continue;
            View v = buildTopLevelItemView(item);
            if (v != null) {
                cardsContainer.addView(v);
            }
        }

        // Re-apply last known telemetry values after re-render
        if (!lastTelemetryValues.isEmpty()) {
            try {
                JSONObject cachedVals = new JSONObject();
                for (Map.Entry<String, String> entry : lastTelemetryValues.entrySet()) {
                    cachedVals.put(entry.getKey(), entry.getValue());
                }
                applyTelemetryValues(cachedVals);
            } catch (Exception ignored) {
            }
        }
    }

    private static final class SyncReadState {
        final boolean isForced;
        final boolean mixed;
        final String activeVal;
        final boolean hasCompanion;

        SyncReadState(boolean isForced, boolean mixed, String activeVal, boolean hasCompanion) {
            this.isForced = isForced;
            this.mixed = mixed;
            this.activeVal = activeVal;
            this.hasCompanion = hasCompanion;
        }
    }

    private List<String> extractMemberRefs(JSONObject item) {
        List<String> out = new ArrayList<>();
        if (item == null) return out;
        JSONArray arr = item.optJSONArray("memberRefs");
        if (arr != null && arr.length() > 0) {
            for (int i = 0; i < arr.length(); i++) {
                String r = arr.optString(i, "").trim();
                if (!r.isEmpty() && !out.contains(r)) out.add(r);
            }
        }
        if (out.isEmpty()) {
            String single = item.optString("ref", "").trim();
            if (!single.isEmpty()) out.add(single);
        }
        return out;
    }

    private List<String> extractCompanionRefs(JSONObject item) {
        List<String> out = new ArrayList<>();
        if (item == null) return out;
        JSONArray arr = item.optJSONArray("companionRefs");
        if (arr != null && arr.length() > 0) {
            for (int i = 0; i < arr.length(); i++) {
                String r = arr.optString(i, "").trim();
                if (!r.isEmpty() && !out.contains(r)) out.add(r);
            }
        } else {
            String comp = item.optString("companionRef", "").trim();
            if (!comp.isEmpty()) out.add(comp);
        }
        return out;
    }

    private void registerItemUpdaters(JSONObject item, ValueUpdater updater) {
        String ref = item.optString("ref", "").trim();
        if (!ref.isEmpty()) {
            roleUpdaters.put(ref, updater);
        }
        for (String mRef : extractMemberRefs(item)) {
            if (!mRef.equals(ref)) {
                syncMemberUpdaters.computeIfAbsent(mRef, k -> new ArrayList<>()).add(updater);
            }
        }
        for (String cRef : extractCompanionRefs(item)) {
            companionUpdaters.computeIfAbsent(cRef, k -> new ArrayList<>()).add(updater);
        }
    }

    private void applyLocalTelemetryValue(JSONObject item, String val) {
        String ref = item.optString("ref", "").trim();
        if (!ref.isEmpty()) {
            lastTelemetryValues.put(ref, val);
        }
        for (String mRef : extractMemberRefs(item)) {
            lastTelemetryValues.put(mRef, val);
        }
    }

    private SyncReadState resolveSyncReadState(JSONObject item) {
        List<String> mRefs = extractMemberRefs(item);
        List<String> cRefs = extractCompanionRefs(item);
        String firstNonEmptyForce = null;
        boolean anyForced = false;
        boolean forceMixed = false;

        for (String mRef : mRefs) {
            String fv = lastTelemetryValues.getOrDefault(mRef, "").trim();
            if (!fv.isEmpty()) {
                anyForced = true;
                if (firstNonEmptyForce == null) {
                    firstNonEmptyForce = fv;
                } else if (!firstNonEmptyForce.equals(fv)) {
                    forceMixed = true;
                }
            } else if (anyForced) {
                forceMixed = true;
            }
        }
        if (anyForced) {
            // Check whether some earlier member was empty before a non-empty one
            for (String mRef : mRefs) {
                if (lastTelemetryValues.getOrDefault(mRef, "").trim().isEmpty()) {
                    forceMixed = true;
                    break;
                }
            }
            return new SyncReadState(true, forceMixed, firstNonEmptyForce != null ? firstNonEmptyForce : "", !cRefs.isEmpty());
        }

        if (!cRefs.isEmpty()) {
            String firstProg = null;
            boolean progMixed = false;
            for (String cRef : cRefs) {
                String pv = lastTelemetryValues.getOrDefault(cRef, "").trim();
                if (!pv.isEmpty()) {
                    if (firstProg == null) {
                        firstProg = pv;
                    } else if (!firstProg.equals(pv)) {
                        progMixed = true;
                    }
                } else if (firstProg != null) {
                    progMixed = true;
                }
            }
            if (firstProg != null) {
                for (String cRef : cRefs) {
                    if (lastTelemetryValues.getOrDefault(cRef, "").trim().isEmpty()) {
                        progMixed = true;
                        break;
                    }
                }
                return new SyncReadState(false, progMixed, firstProg, true);
            }
        }

        // Direct fallback for local optimistic writes keyed by sync group ref
        String directVal = lastTelemetryValues.getOrDefault(item.optString("ref", ""), "").trim();
        return new SyncReadState(!directVal.isEmpty(), false, directVal, !cRefs.isEmpty());
    }

    private ImageView makeReleaseIconButton(Runnable onRelease) {
        return makeReleaseIconButton(R.drawable.ic_papirus_restore, "Release force state", "Release force", onRelease);
    }

    private ImageView makeReleaseIconButton(int drawableRes, String contentDesc, String tooltip, Runnable onRelease) {
        ImageView btn = new ImageView(this);
        btn.setImageResource(drawableRes);
        btn.setPadding(dp(7), dp(7), dp(7), dp(7));
        btn.setContentDescription(contentDesc);
        TooltipCompat.setTooltipText(btn, tooltip);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(36), dp(36));
        lp.leftMargin = dp(8);
        btn.setLayoutParams(lp);
        updateReleaseIconButtonState(btn, false);
        btn.setOnClickListener(v -> onRelease.run());
        return btn;
    }

    private void updateReleaseIconButtonState(ImageView btn, boolean isForced) {
        if (btn == null) return;
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(Math.round(DelegateTheme.BTN_RADIUS_DP)));
        btn.clearColorFilter();
        if (isForced) {
            bg.setColor(Color.parseColor(DelegateTheme.BADGE_AMBER_BG));
            bg.setStroke(dp(1), Color.parseColor(DelegateTheme.ORANGE));
            btn.setAlpha(1.0f);
            btn.setEnabled(true);
        } else {
            bg.setColor(Color.parseColor(DelegateTheme.BG_CARD_ALT));
            bg.setStroke(dp(1), Color.parseColor(DelegateTheme.BORDER));
            btn.setAlpha(0.45f);
            btn.setEnabled(false);
        }
        btn.setBackground(bg);
    }

    private TextView makeValueBadgeView(float textSizeSp) {
        TextView tv = new TextView(this);
        tv.setText("—");
        tv.setTextColor(Color.parseColor(DelegateTheme.PURPLE));
        tv.setTextSize(textSizeSp);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setPadding(dp(10), dp(3), dp(10), dp(3));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.parseColor(DelegateTheme.BG_INPUT));
        bg.setCornerRadius(dp(8));
        bg.setStroke(dp(1), Color.parseColor(DelegateTheme.BORDER));
        tv.setBackground(bg);
        return tv;
    }

    private String resolveEffectiveLabel(JSONObject item) {
        String ref = item.optString("ref");
        String serverLabel = item.optString("label", "Item");
        DelegateSession.ItemOverride ov = session.getItemOverride(profile.serverUrl, currentDelegateIndex, ref);
        if (!ov.useDefaults && !ov.customLabel.isEmpty()) {
            return ov.customLabel;
        }
        return serverLabel;
    }

    private String resolveEffectiveUnit(JSONObject item) {
        String ref = item.optString("ref");
        String serverUnit = item.optString("unit", "");
        DelegateSession.ItemOverride ov = session.getItemOverride(profile.serverUrl, currentDelegateIndex, ref);
        if (!ov.useDefaults) {
            return ov.customUnit;
        }
        return serverUnit;
    }

    private View buildSwitchCard(JSONObject item) {
        String ref = item.optString("ref");
        String label = resolveEffectiveLabel(item);
        String nodeName = item.optString("targetNodeName", "");
        boolean writable = item.optBoolean("writable", false);

        LinearLayout card = makeCardContainer();
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);

        row.addView(makeKindIcon(R.drawable.ic_papirus_switch, DelegateTheme.BADGE_BLUE_BG));

        LinearLayout textCol = new LinearLayout(this);
        textCol.setOrientation(LinearLayout.VERTICAL);
        textCol.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView tvLabel = new TextView(this);
        tvLabel.setText(label);
        tvLabel.setTextColor(Color.parseColor(DelegateTheme.TEXT_MAIN));
        tvLabel.setTextSize(16);
        tvLabel.setTypeface(Typeface.DEFAULT_BOLD);
        textCol.addView(tvLabel);

        row.addView(textCol);

        SwitchCompat sw = new SwitchCompat(this);
        sw.setEnabled(writable);
        registerItemUpdaters(item, val -> {
            SyncReadState rs = resolveSyncReadState(item);
            boolean isOn = "1".equals(rs.activeVal) || "true".equalsIgnoreCase(rs.activeVal) || "on".equalsIgnoreCase(rs.activeVal);
            suppressSwitchEvents.put(ref, true);
            sw.setChecked(isOn);
            suppressSwitchEvents.put(ref, false);
        });
        sw.setOnCheckedChangeListener((btn, isChecked) -> {
            if (Boolean.TRUE.equals(suppressSwitchEvents.get(ref))) {
                return;
            }
            String nextVal = isChecked ? "1" : "0";
            applyLocalTelemetryValue(item, nextVal);
            sendWrite(ref, nextVal);
        });
        row.addView(sw);
        switchViews.put(ref, sw);

        row.addView(makeEditItemButton(item));

        card.addView(row);
        return card;
    }

    private View buildSensorCard(JSONObject item, boolean embedded) {
        String ref = item.optString("ref");
        String label = resolveEffectiveLabel(item);

        LinearLayout container = embedded ? new LinearLayout(this) : makeCardContainer();
        if (embedded) {
            container.setOrientation(LinearLayout.VERTICAL);
        }
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        if (!embedded) {
            row.addView(makeKindIcon(R.drawable.ic_papirus_sensor, DelegateTheme.BADGE_GREEN_BG));
        }

        LinearLayout textCol = new LinearLayout(this);
        textCol.setOrientation(LinearLayout.VERTICAL);
        textCol.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView tvLabel = new TextView(this);
        tvLabel.setText(label);
        tvLabel.setTextColor(Color.parseColor(DelegateTheme.TEXT_MAIN));
        tvLabel.setTextSize(embedded ? 14.5f : 16f);
        tvLabel.setTypeface(Typeface.DEFAULT_BOLD);
        textCol.addView(tvLabel);

        row.addView(textCol);

        TextView tvVal = new TextView(this);
        tvVal.setText("—");
        tvVal.setTextColor(Color.parseColor(DelegateTheme.SUCCESS));
        tvVal.setTextSize(embedded ? 14.5f : 16f);
        tvVal.setTypeface(Typeface.DEFAULT_BOLD);
        tvVal.setPadding(dp(12), dp(6), dp(12), dp(6));
        GradientDrawable pillBg = new GradientDrawable();
        pillBg.setColor(Color.parseColor(DelegateTheme.BG_INPUT));
        pillBg.setCornerRadius(dp(8));
        pillBg.setStroke(dp(1), Color.parseColor(DelegateTheme.BORDER));
        tvVal.setBackground(pillBg);
        row.addView(tvVal);
        sensorValueViews.put(ref, tvVal);

        registerItemUpdaters(item, val -> {
            String u = effectiveUnits.getOrDefault(ref, "");
            String clean = val == null ? "" : val.trim();
            tvVal.setText(clean.isEmpty() ? "—" : (u.isEmpty() ? clean : (clean + " " + u)));
        });

        if (!embedded) {
            row.addView(makeEditItemButton(item));
        }

        container.addView(row);
        return container;
    }

    private void styleOptionButton(Button btn, boolean active, int activeColor) {
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(Math.round(DelegateTheme.BTN_RADIUS_DP)));
        if (active) {
            bg.setColor(activeColor);
            bg.setStroke(dp(1), activeColor);
            btn.setTextColor(Color.WHITE);
        } else {
            bg.setColor(Color.parseColor(DelegateTheme.BG_INPUT));
            bg.setStroke(dp(1), Color.parseColor(DelegateTheme.BORDER));
            btn.setTextColor(Color.parseColor(DelegateTheme.TEXT_MAIN));
        }
        btn.setBackground(bg);
    }

    private View buildSwitchForceLegendCard(boolean includeForced) {
        LinearLayout card = makeCardContainer();
        card.setPadding(dp(12), dp(10), dp(12), dp(10));

        LinearLayout row1 = new LinearLayout(this);
        row1.setOrientation(LinearLayout.HORIZONTAL);
        row1.setGravity(Gravity.CENTER_VERTICAL);
        row1.addView(makeLegendItem("#CBD5E1", "#334155", includeForced ? "Program OFF" : "OFF"));
        row1.addView(makeLegendItem(DelegateTheme.SUCCESS, "#FFFFFF", includeForced ? "Program ON" : "ON"));
        card.addView(row1);

        if (includeForced) {
            LinearLayout row2 = new LinearLayout(this);
            row2.setOrientation(LinearLayout.HORIZONTAL);
            row2.setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout.LayoutParams r2Lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            r2Lp.topMargin = dp(6);
            row2.setLayoutParams(r2Lp);
            row2.addView(makeLegendItem("#FFFFFF", DelegateTheme.ORANGE, "Forced ON"));
            row2.addView(makeLegendItem("#475569", DelegateTheme.ORANGE, "Forced OFF"));
            card.addView(row2);
        }

        return card;
    }

    private View makeLegendItem(String bgHex, String iconHex, String label) {
        LinearLayout item = new LinearLayout(this);
        item.setOrientation(LinearLayout.HORIZONTAL);
        item.setGravity(Gravity.CENTER_VERTICAL);
        item.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        ImageView iv = new ImageView(this);
        iv.setImageResource(R.drawable.ic_switch_node);
        iv.setColorFilter(Color.parseColor(iconHex));
        iv.setPadding(dp(4), dp(4), dp(4), dp(4));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.parseColor(bgHex));
        bg.setCornerRadius(dp(6));
        if ("#FFFFFF".equalsIgnoreCase(bgHex)) {
            bg.setStroke(dp(1), Color.parseColor(DelegateTheme.ORANGE));
        }
        iv.setBackground(bg);
        LinearLayout.LayoutParams ivLp = new LinearLayout.LayoutParams(dp(22), dp(22));
        ivLp.rightMargin = dp(8);
        iv.setLayoutParams(ivLp);
        item.addView(iv);

        TextView tv = new TextView(this);
        tv.setText(label);
        tv.setTextColor(Color.parseColor(DelegateTheme.TEXT_MUTED));
        tv.setTextSize(12);
        item.addView(tv);
        return item;
    }

    private void applySwitchButtonAppearance(ImageView btn, String bgHex, String iconHex) {
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.parseColor(bgHex));
        bg.setCornerRadius(dp(Math.round(DelegateTheme.BTN_RADIUS_DP)));
        if ("#FFFFFF".equalsIgnoreCase(bgHex)) {
            bg.setStroke(dp(1), Color.parseColor(DelegateTheme.ORANGE));
        }
        btn.setBackground(bg);
        btn.setColorFilter(Color.parseColor(iconHex));
    }

    private View buildFunCard(JSONObject item) {
        String ref = item.optString("ref");
        String label = resolveEffectiveLabel(item);

        LinearLayout card = makeCardContainer();

        LinearLayout topRow = new LinearLayout(this);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setGravity(Gravity.CENTER_VERTICAL);

        ImageView btnPower = new ImageView(this);
        btnPower.setImageResource(R.drawable.ic_switch_node);
        btnPower.setPadding(dp(10), dp(10), dp(10), dp(10));
        LinearLayout.LayoutParams powerLp = new LinearLayout.LayoutParams(dp(46), dp(46));
        powerLp.rightMargin = dp(14);
        btnPower.setLayoutParams(powerLp);
        applySwitchButtonAppearance(btnPower, "#CBD5E1", "#334155");
        topRow.addView(btnPower);

        LinearLayout textCol = new LinearLayout(this);
        textCol.setOrientation(LinearLayout.VERTICAL);
        textCol.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView tvLabel = new TextView(this);
        tvLabel.setText(label);
        tvLabel.setTextColor(Color.parseColor(DelegateTheme.TEXT_MAIN));
        tvLabel.setTextSize(16);
        tvLabel.setTypeface(Typeface.DEFAULT_BOLD);
        textCol.addView(tvLabel);
        topRow.addView(textCol);

        topRow.addView(makeEditItemButton(item));
        card.addView(topRow);

        final boolean[] isOnState = {false};
        ValueUpdater updater = val -> {
            SyncReadState rs = resolveSyncReadState(item);
            String clean = rs.activeVal;
            boolean on = "1".equals(clean) || "true".equalsIgnoreCase(clean) || "on".equalsIgnoreCase(clean);
            isOnState[0] = on;
            if (on) {
                applySwitchButtonAppearance(btnPower, DelegateTheme.SUCCESS, "#FFFFFF");
            } else {
                applySwitchButtonAppearance(btnPower, "#CBD5E1", "#334155");
            }
        };
        registerItemUpdaters(item, updater);
        updater.onValue(lastTelemetryValues.getOrDefault(ref, "0"));

        btnPower.setOnClickListener(v -> {
            String nextVal = isOnState[0] ? "0" : "1";
            applyLocalTelemetryValue(item, nextVal);
            updater.onValue(nextVal);
            sendWrite(ref, nextVal);
        });

        return card;
    }

    private View buildSwitchForceCard(JSONObject item) {
        String ref = item.optString("ref");
        String companionRef = item.optString("companionRef", "");
        String label = resolveEffectiveLabel(item);

        LinearLayout card = makeCardContainer();

        LinearLayout topRow = new LinearLayout(this);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setGravity(Gravity.CENTER_VERTICAL);

        ImageView btnPower = new ImageView(this);
        btnPower.setImageResource(R.drawable.ic_switch_node);
        btnPower.setPadding(dp(10), dp(10), dp(10), dp(10));
        LinearLayout.LayoutParams powerLp = new LinearLayout.LayoutParams(dp(46), dp(46));
        powerLp.rightMargin = dp(14);
        btnPower.setLayoutParams(powerLp);
        applySwitchButtonAppearance(btnPower, "#CBD5E1", "#334155");
        topRow.addView(btnPower);

        LinearLayout textCol = new LinearLayout(this);
        textCol.setOrientation(LinearLayout.VERTICAL);
        textCol.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView tvLabel = new TextView(this);
        tvLabel.setText(label);
        tvLabel.setTextColor(Color.parseColor(DelegateTheme.TEXT_MAIN));
        tvLabel.setTextSize(16);
        tvLabel.setTypeface(Typeface.DEFAULT_BOLD);
        textCol.addView(tvLabel);
        topRow.addView(textCol);

        topRow.addView(makeEditItemButton(item));
        card.addView(topRow);

        final boolean[] isForcedOn = {false};

        Runnable refreshVisual = () -> {
            SyncReadState rs = resolveSyncReadState(item);
            String forceVal = rs.isForced ? rs.activeVal : "";
            String progVal = (!rs.isForced && rs.hasCompanion) ? rs.activeVal : "";
            boolean progOn = "1".equals(progVal) || "true".equalsIgnoreCase(progVal) || "on".equalsIgnoreCase(progVal);

            if ("1".equals(forceVal)) {
                isForcedOn[0] = true;
                applySwitchButtonAppearance(btnPower, "#FFFFFF", DelegateTheme.ORANGE);
            } else if ("0".equals(forceVal)) {
                isForcedOn[0] = false;
                applySwitchButtonAppearance(btnPower, "#475569", DelegateTheme.ORANGE);
            } else {
                isForcedOn[0] = false;
                if (progOn) {
                    applySwitchButtonAppearance(btnPower, DelegateTheme.SUCCESS, "#FFFFFF");
                } else {
                    applySwitchButtonAppearance(btnPower, "#CBD5E1", "#334155");
                }
            }
        };

        ValueUpdater updater = val -> refreshVisual.run();
        registerItemUpdaters(item, updater);
        refreshVisual.run();

        btnPower.setOnClickListener(v -> {
            String nextVal = isForcedOn[0] ? "" : "1";
            applyLocalTelemetryValue(item, nextVal);
            refreshVisual.run();
            sendWrite(ref, nextVal);
        });

        return card;
    }

    private static final int LIST_SLIDER_THRESHOLD = 10;
    private static final int TRIGGER_MAX_CHARS = 40;

    private View buildTopLevelItemView(JSONObject item) {
        String ref = item.optString("ref");
        effectiveUnits.put(ref, resolveEffectiveUnit(item));

        String kind = item.optString("kind", "sensor");
        String role = item.optString("role", "");
        boolean writable = item.optBoolean("writable", false);

        if ("group".equals(role) && item.optJSONArray("subItems") != null) {
            return buildGroupCard(item);
        }
        if ("stream".equals(kind) || "stream".equals(role)) {
            return buildStreamCard(item, false);
        }
        if (!writable || "sensor".equals(kind) || "sensor".equals(role)) {
            return buildSensorCard(item, false);
        }
        if ("switch_force".equals(role)) {
            return buildSwitchForceCard(item);
        }
        if ("fun".equals(role)) {
            return buildFunCard(item);
        }
        if (("list".equals(role) || "list_force".equals(role))
                && item.optJSONArray("options") != null
                && item.optJSONArray("options").length() > 0) {
            return buildListCard(item, "list_force".equals(role), false, null);
        }
        if ("trigger".equals(role) || "trigger_force".equals(role)) {
            return buildTriggerCard(item, "trigger_force".equals(role), false);
        }
        if ("switch".equals(role) || ("switch".equals(kind) && role.isEmpty())) {
            return buildSwitchCard(item);
        }
        return buildControlCard(item, role, false);
    }

    private View buildEmbeddedSubItemView(JSONObject item, Runnable onGroupValueChange) {
        String ref = item.optString("ref");
        effectiveUnits.put(ref, resolveEffectiveUnit(item));

        String kind = item.optString("kind", "sensor");
        String role = item.optString("role", "");
        boolean writable = item.optBoolean("writable", false);

        if ("stream".equals(kind) || "stream".equals(role)) {
            return buildStreamCard(item, true);
        }
        if (!writable || "sensor".equals(kind) || "sensor".equals(role)) {
            return buildSensorCard(item, true);
        }
        if ("switch_force".equals(role)) {
            return buildSwitchForceCard(item);
        }
        if ("fun".equals(role)) {
            return buildFunCard(item);
        }
        if (("list".equals(role) || "list_force".equals(role))
                && item.optJSONArray("options") != null
                && item.optJSONArray("options").length() > 0) {
            return buildListCard(item, "list_force".equals(role), true, onGroupValueChange);
        }
        if ("trigger".equals(role) || "trigger_force".equals(role)) {
            return buildTriggerCard(item, "trigger_force".equals(role), true);
        }
        if ("switch".equals(role) || ("switch".equals(kind) && role.isEmpty())) {
            return buildSwitchCard(item);
        }
        return buildControlCard(item, role, true);
    }

    private View buildGroupCard(JSONObject item) {
        String label = resolveEffectiveLabel(item);
        JSONArray subItems = item.optJSONArray("subItems");
        boolean isWritableGroup = item.optBoolean("writable", true);

        LinearLayout card = makeCardContainer();

        LinearLayout topRow = new LinearLayout(this);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setGravity(Gravity.CENTER_VERTICAL);
        topRow.addView(isWritableGroup
                ? makeKindIcon(R.drawable.ic_papirus_condition, DelegateTheme.BADGE_PURPLE_BG)
                : makeKindIcon(R.drawable.ic_papirus_sensor, DelegateTheme.BADGE_GREEN_BG));

        LinearLayout textCol = new LinearLayout(this);
        textCol.setOrientation(LinearLayout.VERTICAL);
        textCol.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView tvLabel = new TextView(this);
        tvLabel.setText(label);
        tvLabel.setTextColor(Color.parseColor(DelegateTheme.TEXT_MAIN));
        tvLabel.setTextSize(16.5f);
        tvLabel.setTypeface(Typeface.DEFAULT_BOLD);
        textCol.addView(tvLabel);
        topRow.addView(textCol);

        final List<JSONObject> forceSubItems = new ArrayList<>();
        if (subItems != null) {
            for (int i = 0; i < subItems.length(); i++) {
                JSONObject sub = subItems.optJSONObject(i);
                if (sub == null) continue;
                String sr = sub.optString("role", "");
                if (sr.endsWith("_force")) {
                    forceSubItems.add(sub);
                }
            }
        }

        final ImageView btnRelAll;
        final Runnable updateRelAllState;
        if (!forceSubItems.isEmpty()) {
            btnRelAll = makeReleaseIconButton(
                    R.drawable.ic_papirus_restore,
                    "Release all force states",
                    "Release All",
                    () -> {
                        for (JSONObject fSub : forceSubItems) {
                            String fRef = fSub.optString("ref");
                            applyLocalTelemetryValue(fSub, "");
                            ValueUpdater up = roleUpdaters.get(fRef);
                            if (up != null) up.onValue("");
                            for (String mRef : extractMemberRefs(fSub)) {
                                List<ValueUpdater> su = syncMemberUpdaters.get(mRef);
                                if (su != null) {
                                    for (ValueUpdater vu : su) vu.onValue("");
                                }
                            }
                            sendWrite(fRef, "");
                        }
                    }
            );
            updateRelAllState = () -> {
                boolean anyForced = false;
                for (JSONObject fSub : forceSubItems) {
                    if (resolveSyncReadState(fSub).isForced) {
                        anyForced = true;
                        break;
                    }
                }
                updateReleaseIconButtonState(btnRelAll, anyForced);
            };
            for (JSONObject fSub : forceSubItems) {
                registerItemUpdaters(fSub, val -> updateRelAllState.run());
            }
            updateRelAllState.run();
            topRow.addView(btnRelAll);
        } else {
            btnRelAll = null;
            updateRelAllState = null;
        }

        topRow.addView(makeEditItemButton(item));
        card.addView(topRow);

        // Optional RGB live preview swatch when grouping 3x [0-255] channels
        boolean isRgbGroup = false;
        if (subItems != null && subItems.length() == 3) {
            isRgbGroup = true;
            for (int i = 0; i < 3; i++) {
                JSONObject sub = subItems.optJSONObject(i);
                JSONArray opts = sub != null ? sub.optJSONArray("options") : null;
                if (opts == null || opts.length() != 256) {
                    isRgbGroup = false;
                    break;
                }
            }
        }

        final View rgbSwatch;
        final Runnable updateRgbSwatch;
        if (isRgbGroup) {
            rgbSwatch = new View(this);
            LinearLayout.LayoutParams swLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, dp(24));
            swLp.topMargin = dp(12);
            rgbSwatch.setLayoutParams(swLp);
            card.addView(rgbSwatch);

            final JSONObject sub0 = subItems.optJSONObject(0);
            final JSONObject sub1 = subItems.optJSONObject(1);
            final JSONObject sub2 = subItems.optJSONObject(2);
            updateRgbSwatch = () -> {
                int r = parseChannelByte(sub0);
                int g = parseChannelByte(sub1);
                int b = parseChannelByte(sub2);
                GradientDrawable swBg = new GradientDrawable();
                swBg.setColor(Color.rgb(r, g, b));
                swBg.setCornerRadius(dp(8));
                swBg.setStroke(dp(1), Color.parseColor(DelegateTheme.BORDER));
                rgbSwatch.setBackground(swBg);
            };
            updateRgbSwatch.run();
        } else {
            updateRgbSwatch = null;
        }

        final Runnable onGroupSubChanged = (updateRgbSwatch != null || updateRelAllState != null)
                ? () -> {
                    if (updateRgbSwatch != null) updateRgbSwatch.run();
                    if (updateRelAllState != null) updateRelAllState.run();
                }
                : null;

        if (subItems != null) {
            for (int i = 0; i < subItems.length(); i++) {
                JSONObject sub = subItems.optJSONObject(i);
                if (sub == null) continue;

                View sep = new View(this);
                sep.setBackgroundColor(Color.parseColor(DelegateTheme.BORDER));
                LinearLayout.LayoutParams sepLp = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, dp(1));
                sepLp.topMargin = dp(12);
                sepLp.bottomMargin = dp(10);
                sep.setLayoutParams(sepLp);
                card.addView(sep);

                View subView = buildEmbeddedSubItemView(sub, onGroupSubChanged);
                if (subView != null) {
                    card.addView(subView);
                }
            }
        }

        return card;
    }

    private int parseChannelByte(JSONObject item) {
        if (item == null) return 0;
        SyncReadState rs = resolveSyncReadState(item);
        String raw = rs.activeVal;
        try {
            int val = (int) Math.round(Double.parseDouble(raw));
            return Math.max(0, Math.min(255, val));
        } catch (Exception e) {
            return 0;
        }
    }

    private View buildListCard(JSONObject item, boolean isForce, boolean embedded, Runnable onValueChanged) {
        String ref = item.optString("ref");
        String companionRef = item.optString("companionRef", "");
        String label = resolveEffectiveLabel(item);
        JSONArray options = item.optJSONArray("options");

        LinearLayout container = embedded ? new LinearLayout(this) : makeCardContainer();
        if (embedded) {
            container.setOrientation(LinearLayout.VERTICAL);
        }

        LinearLayout topRow = new LinearLayout(this);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setGravity(Gravity.CENTER_VERTICAL);
        if (!embedded) {
            topRow.addView(makeKindIcon(R.drawable.ic_papirus_condition, DelegateTheme.BADGE_PURPLE_BG));
        }

        LinearLayout textCol = new LinearLayout(this);
        textCol.setOrientation(LinearLayout.VERTICAL);
        textCol.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView tvLabel = new TextView(this);
        tvLabel.setText(label);
        tvLabel.setTextColor(Color.parseColor(DelegateTheme.TEXT_MAIN));
        tvLabel.setTextSize(embedded ? 14.5f : 16f);
        tvLabel.setTypeface(Typeface.DEFAULT_BOLD);
        textCol.addView(tvLabel);
        topRow.addView(textCol);

        TextView tvCur = makeValueBadgeView(13f);

        final List<String> optValues = new ArrayList<>();
        final List<String> optLabels = new ArrayList<>();
        final Map<String, String> valueToLabel = new HashMap<>();
        final Map<String, Integer> valueToIndex = new HashMap<>();

        if (options != null) {
            for (int i = 0; i < options.length(); i++) {
                JSONObject opt = options.optJSONObject(i);
                if (opt == null) continue;
                String optVal = opt.optString("value", String.valueOf(i));
                String optLbl = opt.optString("label", optVal);
                valueToLabel.put(optVal, optLbl);
                valueToIndex.put(optVal, optValues.size());
                optValues.add(optVal);
                optLabels.add(optLbl);
            }
        }

        boolean isSyncGroup = item.optBoolean("syncGroup", false);
        boolean useSlider = optValues.size() > LIST_SLIDER_THRESHOLD || (isSyncGroup && optValues.size() > 1);
        final Runnable[] releaseHandler = {null};
        final ImageView btnRelease = isForce ? makeReleaseIconButton(() -> {
            if (releaseHandler[0] != null) releaseHandler[0].run();
        }) : null;
        if (btnRelease != null) {
            topRow.addView(btnRelease);
        }

        if (!embedded) {
            topRow.addView(makeEditItemButton(item));
        }
        container.addView(topRow);

        if (useSlider) {
            SeekBar seekBar = new SeekBar(this);
            seekBar.setMax(Math.max(0, optValues.size() - 1));
            LinearLayout.LayoutParams sbLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            sbLp.topMargin = dp(10);
            seekBar.setLayoutParams(sbLp);
            container.addView(seekBar);

            LinearLayout boundsRow = new LinearLayout(this);
            boundsRow.setOrientation(LinearLayout.HORIZONTAL);
            boundsRow.setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout.LayoutParams brLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            brLp.topMargin = dp(4);
            boundsRow.setLayoutParams(brLp);

            TextView tvMin = new TextView(this);
            tvMin.setText(optLabels.isEmpty() ? "" : optLabels.get(0));
            tvMin.setTextColor(Color.parseColor(DelegateTheme.TEXT_MUTED));
            tvMin.setTextSize(11);
            tvMin.setGravity(Gravity.START);
            tvMin.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            boundsRow.addView(tvMin);

            LinearLayout.LayoutParams curLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            curLp.leftMargin = dp(8);
            curLp.rightMargin = dp(8);
            tvCur.setLayoutParams(curLp);
            boundsRow.addView(tvCur);

            TextView tvMax = new TextView(this);
            tvMax.setText(optLabels.isEmpty() ? "" : optLabels.get(optLabels.size() - 1));
            tvMax.setTextColor(Color.parseColor(DelegateTheme.TEXT_MUTED));
            tvMax.setTextSize(11);
            tvMax.setGravity(Gravity.END);
            tvMax.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            boundsRow.addView(tvMax);
            container.addView(boundsRow);

            final boolean[] suppressSeek = {false};
            Runnable refreshListVisual = () -> {
                SyncReadState rs = resolveSyncReadState(item);
                boolean isForcedVal = rs.isForced;
                String activeVal = rs.activeVal;

                updateReleaseIconButtonState(btnRelease, isForcedVal);

                Integer idx = valueToIndex.get(activeVal);
                if (idx != null) {
                    suppressSeek[0] = true;
                    seekBar.setProgress(idx);
                    suppressSeek[0] = false;
                }

                String displayLbl = valueToLabel.getOrDefault(activeVal, activeVal.isEmpty() ? "—" : activeVal);
                if (!isForcedVal && !activeVal.isEmpty() && rs.hasCompanion) {
                    tvCur.setText(rs.mixed ? ("Auto: Mixed (" + displayLbl + ")") : ("Auto: " + displayLbl));
                    tvCur.setTextColor(Color.parseColor(DelegateTheme.SUCCESS));
                } else if (isForcedVal) {
                    tvCur.setText(rs.mixed ? ("Mixed (" + displayLbl + ")") : displayLbl);
                    tvCur.setTextColor(Color.parseColor(DelegateTheme.ORANGE));
                } else {
                    tvCur.setText("—");
                    tvCur.setTextColor(Color.parseColor(DelegateTheme.PURPLE));
                }
                if (onValueChanged != null) {
                    onValueChanged.run();
                }
            };

            ValueUpdater updater = val -> refreshListVisual.run();
            registerItemUpdaters(item, updater);
            refreshListVisual.run();

            seekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override
                public void onProgressChanged(SeekBar sb, int progress, boolean fromUser) {
                    if (suppressSeek[0] || !fromUser || progress < 0 || progress >= optValues.size()) return;
                    String chosenVal = optValues.get(progress);
                    applyLocalTelemetryValue(item, chosenVal);
                    tvCur.setText(optLabels.get(progress));
                    tvCur.setTextColor(Color.parseColor(DelegateTheme.ORANGE));
                    updateReleaseIconButtonState(btnRelease, true);
                    if (onValueChanged != null) {
                        onValueChanged.run();
                    }
                }

                @Override
                public void onStartTrackingTouch(SeekBar sb) {
                }

                @Override
                public void onStopTrackingTouch(SeekBar sb) {
                    int progress = sb.getProgress();
                    if (progress >= 0 && progress < optValues.size()) {
                        String chosenVal = optValues.get(progress);
                        applyLocalTelemetryValue(item, chosenVal);
                        sendWrite(ref, chosenVal);
                    }
                }
            });

            releaseHandler[0] = () -> {
                applyLocalTelemetryValue(item, "");
                refreshListVisual.run();
                sendWrite(ref, "");
            };
        } else {
            LinearLayout valueRow = new LinearLayout(this);
            valueRow.setOrientation(LinearLayout.HORIZONTAL);
            valueRow.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            LinearLayout.LayoutParams vrLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            vrLp.topMargin = dp(8);
            valueRow.setLayoutParams(vrLp);
            valueRow.addView(tvCur);
            container.addView(valueRow);

            android.widget.HorizontalScrollView hsv = new android.widget.HorizontalScrollView(this);
            hsv.setHorizontalScrollBarEnabled(false);
            LinearLayout.LayoutParams hsvLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            hsvLp.topMargin = dp(10);
            hsv.setLayoutParams(hsvLp);

            LinearLayout btnRow = new LinearLayout(this);
            btnRow.setOrientation(LinearLayout.HORIZONTAL);
            hsv.addView(btnRow);

            List<Button> optButtons = new ArrayList<>();
            for (int i = 0; i < optValues.size(); i++) {
                Button b = new Button(this);
                b.setText(optLabels.get(i));
                b.setAllCaps(false);
                b.setTextSize(13);
                b.setTypeface(Typeface.DEFAULT_BOLD);
                b.setPadding(dp(14), 0, dp(14), 0);
                LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT, dp(38));
                bLp.rightMargin = dp(6);
                b.setLayoutParams(bLp);
                optButtons.add(b);
                btnRow.addView(b);
            }

            Runnable refreshButtonsVisual = () -> {
                SyncReadState rs = resolveSyncReadState(item);
                boolean isForcedVal = rs.isForced;
                String activeVal = rs.activeVal;

                int activeColor = isForcedVal ? Color.parseColor(DelegateTheme.ORANGE) : Color.parseColor(DelegateTheme.PURPLE);
                for (int i = 0; i < optButtons.size(); i++) {
                    boolean active = !activeVal.isEmpty() && activeVal.equals(optValues.get(i));
                    styleOptionButton(optButtons.get(i), active, activeColor);
                }
                updateReleaseIconButtonState(btnRelease, isForcedVal);
                String displayLbl = valueToLabel.getOrDefault(activeVal, activeVal.isEmpty() ? "—" : activeVal);
                if (!isForcedVal && !activeVal.isEmpty() && rs.hasCompanion) {
                    tvCur.setText(rs.mixed ? ("Auto: Mixed (" + displayLbl + ")") : ("Auto: " + displayLbl));
                    tvCur.setTextColor(Color.parseColor(DelegateTheme.SUCCESS));
                } else if (isForcedVal) {
                    tvCur.setText(rs.mixed ? ("Mixed (" + displayLbl + ")") : displayLbl);
                    tvCur.setTextColor(Color.parseColor(DelegateTheme.ORANGE));
                } else {
                    tvCur.setText("—");
                    tvCur.setTextColor(Color.parseColor(DelegateTheme.PURPLE));
                }
                if (onValueChanged != null) {
                    onValueChanged.run();
                }
            };

            ValueUpdater updater = val -> refreshButtonsVisual.run();
            registerItemUpdaters(item, updater);
            refreshButtonsVisual.run();

            for (int i = 0; i < optButtons.size(); i++) {
                final String chosenVal = optValues.get(i);
                optButtons.get(i).setOnClickListener(v -> {
                    applyLocalTelemetryValue(item, chosenVal);
                    refreshButtonsVisual.run();
                    sendWrite(ref, chosenVal);
                });
            }
            releaseHandler[0] = () -> {
                applyLocalTelemetryValue(item, "");
                refreshButtonsVisual.run();
                sendWrite(ref, "");
            };

            container.addView(hsv);
        }

        return container;
    }

    private View buildTriggerCard(JSONObject item, boolean isForceTrigger, boolean embedded) {
        String ref = item.optString("ref");
        String companionRef = item.optString("companionRef", "");
        String label = resolveEffectiveLabel(item);

        LinearLayout container = embedded ? new LinearLayout(this) : makeCardContainer();
        if (embedded) {
            container.setOrientation(LinearLayout.VERTICAL);
        }

        LinearLayout topRow = new LinearLayout(this);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setGravity(Gravity.CENTER_VERTICAL);
        if (!embedded) {
            topRow.addView(makeKindIcon(R.drawable.ic_papirus_condition, DelegateTheme.BADGE_PURPLE_BG));
        }

        LinearLayout textCol = new LinearLayout(this);
        textCol.setOrientation(LinearLayout.VERTICAL);
        textCol.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView tvLabel = new TextView(this);
        tvLabel.setText(label);
        tvLabel.setTextColor(Color.parseColor(DelegateTheme.TEXT_MAIN));
        tvLabel.setTextSize(embedded ? 14.5f : 16f);
        tvLabel.setTypeface(Typeface.DEFAULT_BOLD);
        textCol.addView(tvLabel);

        TextView tvHint = new TextView(this);
        tvHint.setText("Transmitter string (max " + TRIGGER_MAX_CHARS + " chars)");
        tvHint.setTextColor(Color.parseColor(DelegateTheme.TEXT_MUTED));
        tvHint.setTextSize(11.5f);
        textCol.addView(tvHint);
        topRow.addView(textCol);

        final Runnable[] releaseHandler = {null};
        final ImageView btnRelease = isForceTrigger ? makeReleaseIconButton(() -> {
            if (releaseHandler[0] != null) releaseHandler[0].run();
        }) : null;
        if (btnRelease != null) {
            topRow.addView(btnRelease);
        }

        if (!embedded) {
            topRow.addView(makeEditItemButton(item));
        }
        container.addView(topRow);

        TextView tvCur = makeValueBadgeView(13f);
        LinearLayout valueRow = new LinearLayout(this);
        valueRow.setOrientation(LinearLayout.HORIZONTAL);
        valueRow.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams vrLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        vrLp.topMargin = dp(8);
        valueRow.setLayoutParams(vrLp);
        valueRow.addView(tvCur);
        container.addView(valueRow);

        Runnable refreshTrigVisual = () -> {
            SyncReadState rs = resolveSyncReadState(item);
            boolean isForcedVal = rs.isForced;
            String forceVal = isForcedVal ? rs.activeVal : "";
            String progVal = (!isForcedVal && rs.hasCompanion) ? rs.activeVal : "";

            updateReleaseIconButtonState(btnRelease, isForcedVal);
            if (isForcedVal) {
                tvCur.setText(rs.mixed ? ("Mixed (" + forceVal + ")") : forceVal);
                tvCur.setTextColor(Color.parseColor(DelegateTheme.ORANGE));
            } else if (!progVal.isEmpty()) {
                tvCur.setText(rs.mixed ? ("Auto: Mixed (" + progVal + ")") : ("Auto: " + progVal));
                tvCur.setTextColor(Color.parseColor(DelegateTheme.SUCCESS));
            } else {
                tvCur.setText("—");
                tvCur.setTextColor(Color.parseColor(DelegateTheme.PURPLE));
            }
        };

        ValueUpdater updater = val -> refreshTrigVisual.run();
        registerItemUpdaters(item, updater);
        refreshTrigVisual.run();

        releaseHandler[0] = () -> {
            applyLocalTelemetryValue(item, "");
            refreshTrigVisual.run();
            sendWrite(ref, "");
        };

        LinearLayout inputRow = new LinearLayout(this);
        inputRow.setOrientation(LinearLayout.HORIZONTAL);
        inputRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams inRowLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        inRowLp.topMargin = dp(10);
        inputRow.setLayoutParams(inRowLp);

        EditText inp = new EditText(this);
        inp.setHint("Trigger value (max " + TRIGGER_MAX_CHARS + " chars)");
        inp.setHintTextColor(Color.parseColor(DelegateTheme.TEXT_DIM));
        inp.setTextColor(Color.parseColor(DelegateTheme.TEXT_MAIN));
        inp.setTextSize(14);
        inp.setSingleLine(true);
        inp.setInputType(InputType.TYPE_CLASS_TEXT);
        inp.setFilters(new InputFilter[]{new InputFilter.LengthFilter(TRIGGER_MAX_CHARS)});
        inp.setPadding(dp(12), dp(10), dp(12), dp(10));
        GradientDrawable inpBg = new GradientDrawable();
        inpBg.setColor(Color.parseColor(DelegateTheme.BG_INPUT));
        inpBg.setCornerRadius(dp(Math.round(DelegateTheme.BTN_RADIUS_DP)));
        inpBg.setStroke(dp(1), Color.parseColor(DelegateTheme.BORDER));
        inp.setBackground(inpBg);
        LinearLayout.LayoutParams inpLp = new LinearLayout.LayoutParams(0, dp(42), 1f);
        inpLp.rightMargin = dp(8);
        inp.setLayoutParams(inpLp);
        inputRow.addView(inp);

        FrameLayout btnSend = DelegateTheme.makePrimaryPapirusButton(
                this, R.drawable.ic_papirus_send, "Send Trigger", DelegateTheme.PURPLE, 48, 42);
        btnSend.setLayoutParams(new LinearLayout.LayoutParams(dp(48), dp(42)));
        btnSend.setOnClickListener(v -> {
            String raw = inp.getText().toString().trim();
            if (raw.contains(" ")) {
                Toast.makeText(this, "Trigger values cannot contain spaces.", Toast.LENGTH_SHORT).show();
                return;
            }
            if (!raw.isEmpty()) {
                applyLocalTelemetryValue(item, raw);
                refreshTrigVisual.run();
                sendWrite(ref, raw);
                inp.setText("");
            }
        });
        inputRow.addView(btnSend);

        container.addView(inputRow);
        return container;
    }

    private View buildControlCard(JSONObject item, String role, boolean embedded) {
        String ref = item.optString("ref");
        String label = resolveEffectiveLabel(item);
        String dataType = item.optString("dataType", "string");
        boolean isForceTrigger = "trigger_force".equals(role);

        LinearLayout card = embedded ? new LinearLayout(this) : makeCardContainer();
        if (embedded) {
            card.setOrientation(LinearLayout.VERTICAL);
        }

        LinearLayout topRow = new LinearLayout(this);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setGravity(Gravity.CENTER_VERTICAL);

        if (!embedded) {
            topRow.addView(makeKindIcon(R.drawable.ic_papirus_condition, DelegateTheme.BADGE_PURPLE_BG));
        }

        LinearLayout textCol = new LinearLayout(this);
        textCol.setOrientation(LinearLayout.VERTICAL);
        textCol.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView tvLabel = new TextView(this);
        tvLabel.setText(label);
        tvLabel.setTextColor(Color.parseColor(DelegateTheme.TEXT_MAIN));
        tvLabel.setTextSize(embedded ? 14.5f : 16f);
        tvLabel.setTypeface(Typeface.DEFAULT_BOLD);
        textCol.addView(tvLabel);
        topRow.addView(textCol);

        final Runnable[] releaseHandler = {null};
        final ImageView btnRelease = isForceTrigger ? makeReleaseIconButton(() -> {
            if (releaseHandler[0] != null) releaseHandler[0].run();
        }) : null;
        if (btnRelease != null) {
            topRow.addView(btnRelease);
        }

        if (!embedded) {
            topRow.addView(makeEditItemButton(item));
        }

        card.addView(topRow);

        TextView tvCur = makeValueBadgeView(13.5f);
        controlCurrentViews.put(ref, tvCur);
        LinearLayout valueRow = new LinearLayout(this);
        valueRow.setOrientation(LinearLayout.HORIZONTAL);
        valueRow.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams vrLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        vrLp.topMargin = dp(8);
        valueRow.setLayoutParams(vrLp);
        valueRow.addView(tvCur);
        card.addView(valueRow);

        Runnable refreshCtrlVisual = () -> {
            SyncReadState rs = resolveSyncReadState(item);
            String clean = rs.activeVal;
            updateReleaseIconButtonState(btnRelease, !clean.isEmpty());
            if (clean.isEmpty()) {
                tvCur.setText("—");
            } else if (rs.mixed) {
                tvCur.setText("Mixed (" + clean + ")");
            } else {
                String u = effectiveUnits.getOrDefault(ref, "");
                tvCur.setText(u.isEmpty() ? clean : (clean + " " + u));
            }
            tvCur.setTextColor(Color.parseColor(rs.mixed ? DelegateTheme.ORANGE : DelegateTheme.PURPLE));
        };
        registerItemUpdaters(item, val -> refreshCtrlVisual.run());
        refreshCtrlVisual.run();
        releaseHandler[0] = () -> {
            applyLocalTelemetryValue(item, "");
            refreshCtrlVisual.run();
            sendWrite(ref, "");
        };

        LinearLayout inputRow = new LinearLayout(this);
        inputRow.setOrientation(LinearLayout.HORIZONTAL);
        inputRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams inRowLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        inRowLp.topMargin = dp(12);
        inputRow.setLayoutParams(inRowLp);

        EditText inp = new EditText(this);
        String unit = effectiveUnits.getOrDefault(ref, "");
        inp.setHint(unit.isEmpty() ? "New value" : ("New value (" + unit + ")"));
        inp.setHintTextColor(Color.parseColor(DelegateTheme.TEXT_DIM));
        inp.setTextColor(Color.parseColor(DelegateTheme.TEXT_MAIN));
        inp.setTextSize(14);
        inp.setSingleLine(true);
        if ("int".equals(dataType)) {
            inp.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_SIGNED);
        } else if ("float".equals(dataType) || "double".equals(dataType)) {
            inp.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL | InputType.TYPE_NUMBER_FLAG_SIGNED);
        } else {
            inp.setInputType(InputType.TYPE_CLASS_TEXT);
        }
        inp.setPadding(dp(12), dp(10), dp(12), dp(10));
        GradientDrawable inpBg = new GradientDrawable();
        inpBg.setColor(Color.parseColor(DelegateTheme.BG_INPUT));
        inpBg.setCornerRadius(dp(Math.round(DelegateTheme.BTN_RADIUS_DP)));
        inpBg.setStroke(dp(1), Color.parseColor(DelegateTheme.BORDER));
        inp.setBackground(inpBg);
        LinearLayout.LayoutParams inpLp = new LinearLayout.LayoutParams(0, dp(42), 1f);
        inpLp.rightMargin = dp(8);
        inp.setLayoutParams(inpLp);
        inputRow.addView(inp);

        FrameLayout btnApply = DelegateTheme.makePrimaryPapirusButton(
                this, R.drawable.ic_papirus_ok, "Apply Value", DelegateTheme.PRIMARY, 48, 42);
        btnApply.setLayoutParams(new LinearLayout.LayoutParams(dp(48), dp(42)));
        btnApply.setOnClickListener(v -> {
            String val = inp.getText().toString().trim();
            if (!val.isEmpty()) {
                applyLocalTelemetryValue(item, val);
                refreshCtrlVisual.run();
                sendWrite(ref, val);
                inp.setText("");
            }
        });
        inputRow.addView(btnApply);

        card.addView(inputRow);
        return card;
    }

    private enum StreamPayloadKind {
        IMAGE,
        GIF,
        VIDEO,
        AUDIO,
        TEXT,
        PDF,
        BINARY
    }

    private static String normalizeExtension(String ext) {
        if (ext == null) return "";
        String clean = ext.trim().toLowerCase(Locale.ROOT);
        if (clean.isEmpty()) return "";
        return clean.startsWith(".") ? clean : ("." + clean);
    }

    private static StreamPayloadKind classifyPayload(String ext, String contentType) {
        String e = normalizeExtension(ext);
        String ct = contentType == null ? "" : contentType.trim().toLowerCase(Locale.ROOT);

        if (".gif".equals(e) || ct.startsWith("image/gif")) {
            return StreamPayloadKind.GIF;
        }
        if (".jpg".equals(e) || ".jpeg".equals(e) || ".png".equals(e)
                || ".webp".equals(e) || ".bmp".equals(e) || ct.startsWith("image/")) {
            return StreamPayloadKind.IMAGE;
        }
        if (".mp4".equals(e) || ".webm".equals(e) || ".3gp".equals(e)
                || ".mkv".equals(e) || ".mov".equals(e) || ct.startsWith("video/")) {
            return StreamPayloadKind.VIDEO;
        }
        if (".wav".equals(e) || ".mp3".equals(e) || ".ogg".equals(e)
                || ".m4a".equals(e) || ".aac".equals(e) || ".flac".equals(e)
                || ".opus".equals(e) || ct.startsWith("audio/")) {
            return StreamPayloadKind.AUDIO;
        }
        if (".txt".equals(e) || ".log".equals(e) || ".json".equals(e)
                || ".csv".equals(e) || ".xml".equals(e) || ".md".equals(e)
                || ".yaml".equals(e) || ".yml".equals(e) || ".conf".equals(e)
                || ".fn".equals(e) || ".ini".equals(e)
                || ct.startsWith("text/") || ct.contains("application/json") || ct.contains("application/xml")) {
            return StreamPayloadKind.TEXT;
        }
        if (".pdf".equals(e) || ct.contains("application/pdf")) {
            return StreamPayloadKind.PDF;
        }
        return StreamPayloadKind.BINARY;
    }

    private static String resolveMimeType(String ext, String contentType) {
        String e = normalizeExtension(ext);
        String mapped = switch (e) {
            case ".jpg", ".jpeg" -> "image/jpeg";
            case ".png" -> "image/png";
            case ".gif" -> "image/gif";
            case ".webp" -> "image/webp";
            case ".bmp" -> "image/bmp";
            case ".pdf" -> "application/pdf";
            case ".mp4" -> "video/mp4";
            case ".webm" -> "video/webm";
            case ".3gp" -> "video/3gpp";
            case ".mkv" -> "video/x-matroska";
            case ".mov" -> "video/quicktime";
            case ".wav" -> "audio/wav";
            case ".mp3" -> "audio/mpeg";
            case ".ogg", ".opus" -> "audio/ogg";
            case ".m4a" -> "audio/mp4";
            case ".aac" -> "audio/aac";
            case ".flac" -> "audio/flac";
            case ".txt", ".log", ".md", ".conf", ".fn", ".ini", ".yaml", ".yml" -> "text/plain";
            case ".csv" -> "text/csv";
            case ".xml" -> "application/xml";
            case ".json" -> "application/json";
            default -> "";
        };
        if (!mapped.isEmpty()) return mapped;
        if (contentType != null && !contentType.trim().isEmpty()) {
            int semi = contentType.indexOf(';');
            return (semi >= 0 ? contentType.substring(0, semi) : contentType).trim();
        }
        return "application/octet-stream";
    }

    private void renderStandaloneStreamProfile() {
        cardsContainer.removeAllViews();
        roleUpdaters.clear();
        if (profile == null) return;

        try {
            JSONObject item = new JSONObject();
            String varName = profile.streamVarName == null ? "" : profile.streamVarName.trim().replaceFirst("^\\$", "");
            int targetStreamNodeId = findStreamNodeIdInCachedDelegate(profile.streamTopic, varName);
            String ref = targetStreamNodeId > 0 ? ("$" + targetStreamNodeId + "$" + varName) : ("$0$" + varName);
            item.put("ref", ref);
            item.put("label", profile.getDisplayTitle());
            item.put("targetNodeName", profile.streamTopic);
            item.put("varName", varName);
            item.put("streamTopic", profile.streamTopic);
            item.put("streamMode", profile.streamMode == null ? "once" : profile.streamMode);
            item.put("streamExtension", profile.streamExtension == null ? ".jpg" : profile.streamExtension);
            item.put("streamerUrl", profile.streamerUrl == null ? "" : profile.streamerUrl);
            item.put("writable", targetStreamNodeId > 0 && profile.serverUrl != null && !profile.serverUrl.isEmpty());
            cardsContainer.addView(buildStreamCard(item, false));
        } catch (Exception ignored) {
        }
    }

    private int findStreamNodeIdInCachedDelegate(String streamTopic, String varName) {
        if (profile == null || profile.delegateJson == null || profile.delegateJson.isEmpty()) return 0;
        try {
            JSONObject del = new JSONObject(profile.delegateJson);
            JSONArray items = del.optJSONArray("items");
            if (items == null) return 0;
            for (int i = 0; i < items.length(); i++) {
                JSONObject it = items.optJSONObject(i);
                if (it == null) continue;
                if ("stream".equals(it.optString("kind"))
                        && streamTopic.equals(it.optString("streamTopic"))
                        && varName.equals(it.optString("varName"))) {
                    return it.optInt("targetNodeId", 0);
                }
            }
        } catch (Exception ignored) {
        }
        return 0;
    }

    private View buildStreamCard(JSONObject item, boolean embedded) {
        String ref = item.optString("ref");
        String label = resolveEffectiveLabel(item);
        String streamTopic = item.optString("streamTopic", item.optString("targetNodeName", ""));
        String varName = item.optString("varName", "").replaceFirst("^\\$", "");
        String mode = item.optString("streamMode", "once").toLowerCase(Locale.ROOT).startsWith("continu")
                ? "continuous"
                : "once";
        String ext = item.optString("streamExtension", ".bin");
        String itemStreamerUrl = item.optString("streamerUrl", "").trim();
        boolean isOnce = "once".equals(mode);
        StreamPayloadKind kindHint = classifyPayload(ext, "");
        boolean canTrigger = item.optBoolean("writable", true)
                && ref != null && !ref.startsWith("$0$")
                && profile != null && profile.serverUrl != null && !profile.serverUrl.trim().isEmpty();

        LinearLayout card = embedded ? new LinearLayout(this) : makeCardContainer();
        if (embedded) {
            card.setOrientation(LinearLayout.VERTICAL);
        }

        LinearLayout topRow = new LinearLayout(this);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setGravity(Gravity.CENTER_VERTICAL);

        if (!embedded) {
            topRow.addView(makeKindIcon(R.drawable.ic_papirus_mqtt_monitor, DelegateTheme.BADGE_CYAN_BG));
        }

        LinearLayout textCol = new LinearLayout(this);
        textCol.setOrientation(LinearLayout.VERTICAL);
        textCol.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView tvLabel = new TextView(this);
        tvLabel.setText(label);
        tvLabel.setTextColor(Color.parseColor(DelegateTheme.TEXT_MAIN));
        tvLabel.setTextSize(embedded ? 14.5f : 16f);
        tvLabel.setTypeface(Typeface.DEFAULT_BOLD);
        textCol.addView(tvLabel);

        TextView tvSub = new TextView(this);
        tvSub.setText(streamTopic + " / $" + varName + "  ·  " + mode.toUpperCase(Locale.ROOT) + " " + ext.toUpperCase(Locale.ROOT));
        tvSub.setTextColor(Color.parseColor(DelegateTheme.CYAN));
        tvSub.setTextSize(11.5f);
        textCol.addView(tvSub);
        topRow.addView(textCol);

        TextView tvBadge = new TextView(this);
        tvBadge.setText(isOnce ? "Ready" : "Idle");
        tvBadge.setTextColor(Color.parseColor(DelegateTheme.TEXT_MUTED));
        tvBadge.setTextSize(11.5f);
        tvBadge.setTypeface(Typeface.DEFAULT_BOLD);
        tvBadge.setPadding(dp(9), dp(4), dp(9), dp(4));
        GradientDrawable badgeBg = new GradientDrawable();
        badgeBg.setColor(Color.parseColor(DelegateTheme.BG_INPUT));
        badgeBg.setCornerRadius(dp(8));
        badgeBg.setStroke(dp(1), Color.parseColor(DelegateTheme.BORDER));
        tvBadge.setBackground(badgeBg);
        topRow.addView(tvBadge);

        if (!embedded && profile != null && !profile.isStreamProfile()) {
            topRow.addView(makeEditItemButton(item));
        }
        card.addView(topRow);

        LinearLayout actionRow = new LinearLayout(this);
        actionRow.setOrientation(LinearLayout.HORIZONTAL);
        actionRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams arLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        arLp.topMargin = dp(12);
        actionRow.setLayoutParams(arLp);

        if (isOnce) {
            String triggerLabel = switch (kindHint) {
                case IMAGE, GIF -> "Capture & View";
                case VIDEO, AUDIO -> "Capture & Play";
                case TEXT -> "Trigger & View";
                case PDF, BINARY -> "Trigger & Fetch";
            };
            String viewLabel = switch (kindHint) {
                case IMAGE -> "View Image";
                case GIF -> "View GIF";
                case VIDEO -> "Play Video";
                case AUDIO -> "Play Audio";
                case TEXT -> "View Text";
                case PDF -> "View PDF Info";
                case BINARY -> "Fetch Latest";
            };

            if (canTrigger) {
                Button btnTrigger = new Button(this);
                btnTrigger.setText(triggerLabel);
                btnTrigger.setAllCaps(false);
                btnTrigger.setTextColor(Color.WHITE);
                btnTrigger.setTypeface(Typeface.DEFAULT_BOLD);
                btnTrigger.setTextSize(13.5f);
                GradientDrawable trigBg = new GradientDrawable();
                trigBg.setColor(Color.parseColor(DelegateTheme.PRIMARY));
                trigBg.setCornerRadius(dp(Math.round(DelegateTheme.BTN_RADIUS_DP)));
                btnTrigger.setBackground(trigBg);
                LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(0, dp(42), 1f);
                tLp.rightMargin = dp(8);
                btnTrigger.setLayoutParams(tLp);
                btnTrigger.setOnClickListener(v -> ensureStreamerUrlAndRun(itemStreamerUrl, resolvedUrl ->
                        triggerAndFetchOnceStream(resolvedUrl, ref, streamTopic, varName, label, ext, btnTrigger, tvBadge)));
                actionRow.addView(btnTrigger);
            }

            Button btnViewLast = new Button(this);
            btnViewLast.setText(viewLabel);
            btnViewLast.setAllCaps(false);
            btnViewLast.setTextColor(Color.parseColor(canTrigger ? DelegateTheme.TEXT_MAIN : "#FFFFFF"));
            btnViewLast.setTypeface(Typeface.DEFAULT_BOLD);
            btnViewLast.setTextSize(13.5f);
            GradientDrawable lastBg = new GradientDrawable();
            lastBg.setColor(Color.parseColor(canTrigger ? DelegateTheme.BG_CARD_ALT : DelegateTheme.PRIMARY));
            lastBg.setCornerRadius(dp(Math.round(DelegateTheme.BTN_RADIUS_DP)));
            if (canTrigger) {
                lastBg.setStroke(dp(1), Color.parseColor(DelegateTheme.BORDER));
            }
            btnViewLast.setBackground(lastBg);
            LinearLayout.LayoutParams vLp = canTrigger
                    ? new LinearLayout.LayoutParams(dp(116), dp(42))
                    : new LinearLayout.LayoutParams(0, dp(42), 1f);
            btnViewLast.setLayoutParams(vLp);
            btnViewLast.setOnClickListener(v -> ensureStreamerUrlAndRun(itemStreamerUrl, resolvedUrl ->
                    fetchExistingOnceStream(resolvedUrl, ref, streamTopic, varName, label, ext, canTrigger, btnViewLast, tvBadge)));
            actionRow.addView(btnViewLast);
        } else {
            final boolean[] isStreaming = {false};
            Button btnToggle = new Button(this);
            btnToggle.setText("Start Stream");
            btnToggle.setAllCaps(false);
            btnToggle.setTextColor(Color.WHITE);
            btnToggle.setTypeface(Typeface.DEFAULT_BOLD);
            btnToggle.setTextSize(13.5f);
            GradientDrawable stBg = new GradientDrawable();
            stBg.setColor(Color.parseColor(DelegateTheme.SUCCESS));
            stBg.setCornerRadius(dp(Math.round(DelegateTheme.BTN_RADIUS_DP)));
            btnToggle.setBackground(stBg);
            LinearLayout.LayoutParams togLp = new LinearLayout.LayoutParams(0, dp(42), 1f);
            togLp.rightMargin = dp(8);
            btnToggle.setLayoutParams(togLp);
            btnToggle.setEnabled(canTrigger);

            Button btnWatch = new Button(this);
            btnWatch.setText("Watch Live");
            btnWatch.setAllCaps(false);
            btnWatch.setTextColor(Color.parseColor(canTrigger ? DelegateTheme.TEXT_MAIN : "#FFFFFF"));
            btnWatch.setTypeface(Typeface.DEFAULT_BOLD);
            btnWatch.setTextSize(13.5f);
            GradientDrawable wBg = new GradientDrawable();
            wBg.setColor(Color.parseColor(canTrigger ? DelegateTheme.BG_CARD_ALT : DelegateTheme.PRIMARY));
            wBg.setCornerRadius(dp(Math.round(DelegateTheme.BTN_RADIUS_DP)));
            if (canTrigger) {
                wBg.setStroke(dp(1), Color.parseColor(DelegateTheme.BORDER));
            }
            btnWatch.setBackground(wBg);
            LinearLayout.LayoutParams wLp = canTrigger
                    ? new LinearLayout.LayoutParams(dp(112), dp(42))
                    : new LinearLayout.LayoutParams(0, dp(42), 1f);
            btnWatch.setLayoutParams(wLp);

            ValueUpdater updater = val -> {
                String clean = val == null ? "" : val.trim();
                boolean on = "1".equals(clean) || "true".equalsIgnoreCase(clean) || "on".equalsIgnoreCase(clean);
                isStreaming[0] = on;
                btnToggle.setText(on ? "Stop Stream" : "Start Stream");
                GradientDrawable bg = new GradientDrawable();
                bg.setColor(Color.parseColor(on ? DelegateTheme.DANGER : DelegateTheme.SUCCESS));
                bg.setCornerRadius(dp(Math.round(DelegateTheme.BTN_RADIUS_DP)));
                btnToggle.setBackground(bg);
                tvBadge.setText(on ? "Active" : "Idle");
                tvBadge.setTextColor(Color.parseColor(on ? DelegateTheme.SUCCESS : DelegateTheme.TEXT_MUTED));
            };
            registerItemUpdaters(item, updater);
            updater.onValue(lastTelemetryValues.getOrDefault(ref, "0"));

            btnToggle.setOnClickListener(v -> {
                if (isStreaming[0]) {
                    stopActiveContinuousFeed();
                    lastTelemetryValues.put(ref, "0");
                    updater.onValue("0");
                    sendWrite(ref, "0");
                } else {
                    ensureStreamerUrlAndRun(itemStreamerUrl, resolvedUrl -> {
                        lastTelemetryValues.put(ref, "1");
                        updater.onValue("1");
                        sendWrite(ref, "1");
                        openContinuousStreamDialog(resolvedUrl, ref, streamTopic, varName, label, ext, canTrigger, updater);
                    });
                }
            });
            btnWatch.setOnClickListener(v -> ensureStreamerUrlAndRun(itemStreamerUrl, resolvedUrl ->
                    openContinuousStreamDialog(resolvedUrl, ref, streamTopic, varName, label, ext, canTrigger, updater)));

            if (canTrigger) {
                actionRow.addView(btnToggle);
            }
            actionRow.addView(btnWatch);
        }

        card.addView(actionRow);
        return card;
    }

    private interface StreamerUrlCallback {
        void onUrl(String streamerUrl);
    }

    private void ensureStreamerUrlAndRun(String itemStreamerUrl, StreamerUrlCallback cb) {
        String existing = (profile != null && profile.streamerUrl != null) ? profile.streamerUrl.trim() : "";
        if (!existing.isEmpty()) {
            cb.onUrl(DelegateApiClient.normalizeStreamerUrl(existing));
            return;
        }
        if (itemStreamerUrl != null && !itemStreamerUrl.trim().isEmpty()) {
            String normalized = DelegateApiClient.resolveReachableStreamerUrl(
                    itemStreamerUrl, profile != null ? profile.serverUrl : "");
            if (profile != null) {
                profile.streamerUrl = normalized;
                session.updateProfile(profile);
            }
            cb.onUrl(normalized);
            return;
        }
        String suggested = suggestDefaultStreamerUrl();
        promptStreamerUrlDialog(suggested, chosen -> {
            if (profile != null) {
                profile.streamerUrl = chosen;
                session.updateProfile(profile);
            }
            cb.onUrl(chosen);
        });
    }

    private String suggestDefaultStreamerUrl() {
        if (profile != null && profile.serverUrl != null && !profile.serverUrl.trim().isEmpty()) {
            try {
                URI uri = new URI(DelegateApiClient.normalizeBaseUrl(profile.serverUrl));
                if (uri.getHost() != null && !uri.getHost().isEmpty()) {
                    return "https://" + uri.getHost() + ":10443";
                }
            } catch (Exception ignored) {
            }
        }
        return "https://192.168.0.201:10443";
    }

    private void promptStreamerUrlDialog(String initialValue, StreamerUrlCallback onSaved) {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(dp(20), dp(12), dp(20), dp(8));

        TextView hint = new TextView(this);
        hint.setText("Enter the fn-streamer URL (e.g. https://192.168.0.24:10443) so this app can fetch images and streams:");
        hint.setTextColor(Color.parseColor(DelegateTheme.TEXT_MUTED));
        hint.setTextSize(12.5f);
        layout.addView(hint);

        EditText inp = makeDialogInput("https://192.168.0.24:10443", InputType.TYPE_TEXT_VARIATION_URI);
        if (initialValue != null) {
            inp.setText(initialValue);
        }
        LinearLayout.LayoutParams inpLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        inpLp.topMargin = dp(10);
        inp.setLayoutParams(inpLp);
        layout.addView(inp);

        AlertDialog dlg = new AlertDialog.Builder(this)
                .setTitle("fn-streamer Address")
                .setView(layout)
                .setPositiveButton("Save", (d, which) -> {
                    String raw = inp.getText().toString().trim();
                    if (raw.isEmpty()) {
                        Toast.makeText(this, "Streamer URL is required", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    String normalized = DelegateApiClient.normalizeStreamerUrl(raw);
                    if (onSaved != null) {
                        onSaved.onUrl(normalized);
                    }
                })
                .setNegativeButton("Cancel", null)
                .create();
        dlg.show();
        DelegateDialogs.applyLightTheme(dlg, this);
    }

    private void triggerAndFetchOnceStream(
            String streamerUrl,
            String ref,
            String streamTopic,
            String varName,
            String label,
            String ext,
            Button btnTrigger,
            TextView tvBadge
    ) {
        final String origBtnText = btnTrigger.getText().toString();
        btnTrigger.setEnabled(false);
        btnTrigger.setText("Capturing...");
        tvBadge.setText("Triggering...");
        tvBadge.setTextColor(Color.parseColor(DelegateTheme.WARNING));

        new Thread(() -> {
            try {
                long prevUpdatedAt = 0L;
                try {
                    JSONObject info = apiClient.getStreamChannelInfo(
                            streamerUrl, streamTopic, varName, profile.username, profile.password);
                    prevUpdatedAt = info.optLong("updatedAt", 0L);
                } catch (DelegateApiClient.ApiHttpException httpEx) {
                    if (httpEx.statusCode == 401) {
                        throw new Exception("Streamer rejected delegate credentials (401). Attach nodes in Forge Node UI first.");
                    }
                }

                apiClient.writeValue(profile.serverUrl, profile.token, ref, "1");

                runOnUiThread(() -> {
                    if (!activityDestroyed) {
                        tvBadge.setText("Waiting...");
                        tvBadge.setTextColor(Color.parseColor(DelegateTheme.CYAN));
                    }
                });

                DelegateApiClient.StreamFetchResult fetched = null;
                for (int attempt = 0; attempt < 30 && !activityDestroyed; attempt++) {
                    DelegateApiClient.StreamFetchResult res = apiClient.fetchStreamOnce(
                            streamerUrl, streamTopic, varName, profile.username, profile.password, prevUpdatedAt);
                    if (!res.pending && res.bytes != null && res.bytes.length > 0) {
                        fetched = res;
                        break;
                    }
                    Thread.sleep(400);
                }

                if (fetched == null || fetched.bytes == null || fetched.bytes.length == 0) {
                    throw new Exception("Timed out waiting for stream node '" + streamTopic + "' to upload " + ext);
                }

                final DelegateApiClient.StreamFetchResult finalRes = fetched;
                String cacheKey = (streamerUrl == null ? "" : streamerUrl) + "|" + streamTopic + "|" + varName;
                onceStreamCache.put(cacheKey, finalRes);
                runOnUiThread(() -> {
                    btnTrigger.setEnabled(true);
                    btnTrigger.setText(origBtnText);
                    tvBadge.setText("Ready");
                    tvBadge.setTextColor(Color.parseColor(DelegateTheme.SUCCESS));
                    openOncePayloadWindow(streamerUrl, ref, streamTopic, varName, label, ext, true, finalRes, btnTrigger, tvBadge);
                });
            } catch (Exception e) {
                if (isUnauthorizedError(e)) {
                    handleSessionExpired(ref, "1");
                }
                runOnUiThread(() -> {
                    btnTrigger.setEnabled(true);
                    btnTrigger.setText(origBtnText);
                    tvBadge.setText("Error");
                    tvBadge.setTextColor(Color.parseColor(DelegateTheme.DANGER));
                    Toast.makeText(this, e.getMessage() != null ? e.getMessage() : "Stream capture failed", Toast.LENGTH_LONG).show();
                });
            }
        }).start();
    }

    private void fetchExistingOnceStream(
            String streamerUrl,
            String ref,
            String streamTopic,
            String varName,
            String label,
            String ext,
            boolean canTrigger,
            Button btnView,
            TextView tvBadge
    ) {
        final String origBtnText = btnView.getText().toString();
        btnView.setEnabled(false);
        btnView.setText("Loading...");
        tvBadge.setText("Fetching...");
        tvBadge.setTextColor(Color.parseColor(DelegateTheme.CYAN));

        new Thread(() -> {
            try {
                String cacheKey = (streamerUrl == null ? "" : streamerUrl) + "|" + streamTopic + "|" + varName;
                DelegateApiClient.StreamFetchResult cached = onceStreamCache.get(cacheKey);
                String knownEtag = (cached != null && cached.etag != null && !cached.etag.isEmpty()) ? cached.etag : null;
                DelegateApiClient.StreamFetchResult res = apiClient.fetchStreamOnce(
                        streamerUrl, streamTopic, varName, profile.username, profile.password, null, knownEtag);
                if (res.statusCode == 304 && cached != null && cached.bytes != null) {
                    res = cached;
                } else if (!res.pending && res.bytes != null && res.bytes.length > 0) {
                    onceStreamCache.put(cacheKey, res);
                }
                final DelegateApiClient.StreamFetchResult finalRes = res;
                runOnUiThread(() -> {
                    btnView.setEnabled(true);
                    btnView.setText(origBtnText);
                    tvBadge.setText("Ready");
                    tvBadge.setTextColor(Color.parseColor(DelegateTheme.SUCCESS));
                    openOncePayloadWindow(streamerUrl, ref, streamTopic, varName, label, ext, canTrigger, finalRes, btnView, tvBadge);
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    btnView.setEnabled(true);
                    btnView.setText(origBtnText);
                    tvBadge.setText("Ready");
                    tvBadge.setTextColor(Color.parseColor(DelegateTheme.TEXT_MUTED));
                    Toast.makeText(this, e.getMessage() != null ? e.getMessage() : "No data available", Toast.LENGTH_LONG).show();
                });
            }
        }).start();
    }

    private static byte[] sha256Digest(byte[] data) {
        if (data == null) return new byte[0];
        try {
            return MessageDigest.getInstance("SHA-256").digest(data);
        } catch (Exception e) {
            return new byte[0];
        }
    }

    private void openContinuousStreamDialog(
            String streamerUrl,
            String ref,
            String streamTopic,
            String varName,
            String label,
            String ext,
            boolean canTrigger,
            ValueUpdater cardUpdater
    ) {
        if (activityDestroyed || profile == null) return;
        stopActiveContinuousFeed();

        String effectiveExt = normalizeExtension(ext);
        if (effectiveExt.isEmpty()) effectiveExt = ".bin";
        final String finalExt = effectiveExt;
        final String mimeType = resolveMimeType(finalExt, "");
        final StreamPayloadKind kind = classifyPayload(finalExt, mimeType);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.parseColor(DelegateTheme.BG_APP));
        root.setPadding(dp(14), dp(12), dp(14), dp(12));

        TextView statusTv = new TextView(this);
        statusTv.setText(streamTopic + " / $" + varName + "  ·  " + finalExt.toUpperCase(Locale.ROOT) + "  ·  Connecting...");
        statusTv.setTextColor(Color.parseColor(DelegateTheme.CYAN));
        statusTv.setTextSize(12f);
        statusTv.setTypeface(Typeface.DEFAULT_BOLD);
        LinearLayout.LayoutParams stLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        stLp.bottomMargin = dp(10);
        statusTv.setLayoutParams(stLp);
        root.addView(statusTv);

        final List<Runnable> cleanupCallbacks = new ArrayList<>();
        final AtomicBoolean dialogClosed = new AtomicBoolean(false);
        final AtomicInteger frameCount = new AtomicInteger(0);
        final byte[][] latestBytesHolder = new byte[1][];
        final long[] latestUpdatedAt = new long[]{0L};

        final ImageView liveImageView;
        final TextView liveTextView;
        final VideoView liveVideoView;
        final TextView liveFallbackTv;

        if (kind == StreamPayloadKind.IMAGE || kind == StreamPayloadKind.GIF) {
            liveImageView = new ImageView(this);
            liveImageView.setScaleType(ImageView.ScaleType.FIT_CENTER);
            liveImageView.setAdjustViewBounds(true);
            liveImageView.setBackgroundColor(Color.parseColor(DelegateTheme.BG_PANEL));
            liveImageView.setMaxHeight(Math.round(getResources().getDisplayMetrics().heightPixels * 0.56f));
            liveImageView.setMinimumHeight(dp(180));
            liveImageView.setLayoutParams(new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
            root.addView(liveImageView);
            liveTextView = null;
            liveVideoView = null;
            liveFallbackTv = null;
        } else if (kind == StreamPayloadKind.TEXT) {
            ScrollView scroll = new ScrollView(this);
            scroll.setBackgroundColor(Color.parseColor(DelegateTheme.BG_PANEL));
            scroll.setLayoutParams(new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    Math.round(getResources().getDisplayMetrics().heightPixels * 0.45f)));
            liveTextView = new TextView(this);
            liveTextView.setText("Waiting for live stream data...");
            liveTextView.setTextColor(Color.parseColor(DelegateTheme.TEXT_MAIN));
            liveTextView.setTextSize(12f);
            liveTextView.setTypeface(Typeface.MONOSPACE);
            liveTextView.setPadding(dp(10), dp(10), dp(10), dp(10));
            liveTextView.setTextIsSelectable(true);
            scroll.addView(liveTextView);
            root.addView(scroll);
            liveImageView = null;
            liveVideoView = null;
            liveFallbackTv = null;
        } else if (kind == StreamPayloadKind.VIDEO) {
            FrameLayout frame = new FrameLayout(this);
            frame.setBackgroundColor(Color.BLACK);
            int videoH = Math.round(getResources().getDisplayMetrics().heightPixels * 0.45f);
            frame.setLayoutParams(new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, videoH));

            liveVideoView = new VideoView(this);
            FrameLayout.LayoutParams vvLp = new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT);
            vvLp.gravity = Gravity.CENTER;
            liveVideoView.setLayoutParams(vvLp);
            MediaController mc = new MediaController(this);
            mc.setAnchorView(liveVideoView);
            liveVideoView.setMediaController(mc);

            liveFallbackTv = new TextView(this);
            liveFallbackTv.setText("Waiting for video stream...");
            liveFallbackTv.setTextColor(Color.parseColor(DelegateTheme.TEXT_MUTED));
            liveFallbackTv.setTextSize(12.5f);
            liveFallbackTv.setGravity(Gravity.CENTER);
            liveFallbackTv.setPadding(dp(12), dp(12), dp(12), dp(12));

            frame.addView(liveVideoView);
            frame.addView(liveFallbackTv);
            root.addView(frame);
            liveImageView = null;
            liveTextView = null;
        } else {
            liveFallbackTv = new TextView(this);
            liveFallbackTv.setText("Waiting for live stream packets...");
            liveFallbackTv.setTextColor(Color.parseColor(DelegateTheme.TEXT_MAIN));
            liveFallbackTv.setTextSize(13f);
            liveFallbackTv.setBackgroundColor(Color.parseColor(DelegateTheme.BG_PANEL));
            liveFallbackTv.setPadding(dp(12), dp(16), dp(12), dp(16));
            root.addView(liveFallbackTv);
            liveImageView = null;
            liveTextView = null;
            liveVideoView = null;
        }

        // State for continuous media playback & image coalescing
        final Object mediaStateLock = new Object();
        final byte[][] currentMediaHash = new byte[1][];
        final byte[][] pendingMediaBytes = new byte[1][];
        final byte[][] pendingMediaHash = new byte[1][];
        final File[] activeMediaFile = new File[1];
        final boolean[] mediaPlaying = new boolean[]{false};
        final boolean[] mediaPreparing = new boolean[]{false};
        final MediaPlayer[] liveAudioPlayer = new MediaPlayer[1];

        final Runnable[] playMediaRunnableHolder = new Runnable[1];
        playMediaRunnableHolder[0] = () -> {
            if (dialogClosed.get() || activityDestroyed) return;
            byte[] nextBytes;
            byte[] nextHash;
            synchronized (mediaStateLock) {
                nextBytes = pendingMediaBytes[0];
                nextHash = pendingMediaHash[0];
                pendingMediaBytes[0] = null;
                pendingMediaHash[0] = null;
                if (nextBytes == null || nextBytes.length == 0) {
                    return;
                }
                currentMediaHash[0] = nextHash;
                mediaPreparing[0] = true;
                mediaPlaying[0] = false;
            }
            new Thread(() -> {
                File tmp = null;
                try {
                    tmp = writeTempPreviewFile(kind == StreamPayloadKind.VIDEO ? "live_vid" : "live_aud", finalExt, nextBytes);
                    final File createdFile = tmp;
                    runOnUiThread(() -> {
                        if (dialogClosed.get() || activityDestroyed) {
                            try { createdFile.delete(); } catch (Exception ignored) {}
                            return;
                        }
                        File prevFile = activeMediaFile[0];
                        activeMediaFile[0] = createdFile;
                        if (kind == StreamPayloadKind.VIDEO && liveVideoView != null) {
                            if (liveFallbackTv != null) liveFallbackTv.setVisibility(View.GONE);
                            liveVideoView.setOnPreparedListener(mp -> {
                                synchronized (mediaStateLock) {
                                    mediaPreparing[0] = false;
                                    mediaPlaying[0] = true;
                                }
                                if (prevFile != null && !prevFile.equals(createdFile)) {
                                    try { prevFile.delete(); } catch (Exception ignored) {}
                                }
                                liveVideoView.start();
                            });
                            liveVideoView.setOnCompletionListener(mp -> {
                                synchronized (mediaStateLock) {
                                    mediaPlaying[0] = false;
                                    mediaPreparing[0] = false;
                                    if (pendingMediaBytes[0] != null) {
                                        runOnUiThread(playMediaRunnableHolder[0]);
                                        return;
                                    }
                                    if (!dialogClosed.get() && latestBytesHolder[0] != null) {
                                        mediaPlaying[0] = true;
                                        try {
                                            liveVideoView.seekTo(0);
                                            liveVideoView.start();
                                        } catch (Exception ignored) {
                                            mediaPlaying[0] = false;
                                        }
                                    }
                                }
                            });
                            liveVideoView.setOnErrorListener((mp, what, extra) -> {
                                synchronized (mediaStateLock) {
                                    mediaPlaying[0] = false;
                                    mediaPreparing[0] = false;
                                }
                                if (liveFallbackTv != null) {
                                    liveFallbackTv.setText("Video playback failed (" + what + "/" + extra + ") — use Save to open externally.");
                                    liveFallbackTv.setTextColor(Color.parseColor(DelegateTheme.WARNING));
                                    liveFallbackTv.setVisibility(View.VISIBLE);
                                }
                                return true;
                            });
                            liveVideoView.setVideoPath(createdFile.getAbsolutePath());
                        } else if (kind == StreamPayloadKind.AUDIO) {
                            try {
                                if (liveAudioPlayer[0] != null) {
                                    try { if (liveAudioPlayer[0].isPlaying()) liveAudioPlayer[0].stop(); } catch (Exception ignored) {}
                                    try { liveAudioPlayer[0].release(); } catch (Exception ignored) {}
                                }
                                MediaPlayer mp = new MediaPlayer();
                                liveAudioPlayer[0] = mp;
                                mp.setDataSource(createdFile.getAbsolutePath());
                                mp.setOnPreparedListener(player -> {
                                    synchronized (mediaStateLock) {
                                        mediaPreparing[0] = false;
                                        mediaPlaying[0] = true;
                                    }
                                    if (prevFile != null && !prevFile.equals(createdFile)) {
                                        try { prevFile.delete(); } catch (Exception ignored) {}
                                    }
                                    player.start();
                                    if (liveFallbackTv != null) {
                                        liveFallbackTv.setText("Playing live audio (" + formatByteSize(nextBytes.length) + ")");
                                    }
                                });
                                mp.setOnCompletionListener(player -> {
                                    synchronized (mediaStateLock) {
                                        mediaPlaying[0] = false;
                                        mediaPreparing[0] = false;
                                        if (pendingMediaBytes[0] != null) {
                                            runOnUiThread(playMediaRunnableHolder[0]);
                                            return;
                                        }
                                        if (!dialogClosed.get() && latestBytesHolder[0] != null) {
                                            mediaPlaying[0] = true;
                                            try {
                                                player.seekTo(0);
                                                player.start();
                                            } catch (Exception ignored) {
                                                mediaPlaying[0] = false;
                                            }
                                        }
                                    }
                                });
                                mp.setOnErrorListener((player, what, extra) -> {
                                    synchronized (mediaStateLock) {
                                        mediaPlaying[0] = false;
                                        mediaPreparing[0] = false;
                                    }
                                    if (liveFallbackTv != null) {
                                        liveFallbackTv.setText("Audio playback unsupported (" + what + ") — use Save to open externally.");
                                        liveFallbackTv.setTextColor(Color.parseColor(DelegateTheme.WARNING));
                                    }
                                    return true;
                                });
                                mp.prepareAsync();
                            } catch (Exception e) {
                                synchronized (mediaStateLock) {
                                    mediaPlaying[0] = false;
                                    mediaPreparing[0] = false;
                                }
                            }
                        }
                    });
                } catch (Exception e) {
                    if (tmp != null) {
                        try { tmp.delete(); } catch (Exception ignored) {}
                    }
                    synchronized (mediaStateLock) {
                        mediaPreparing[0] = false;
                        mediaPlaying[0] = false;
                    }
                }
            }).start();
        };

        final AtomicBoolean decodingImage = new AtomicBoolean(false);
        final byte[][] pendingImageFrame = new byte[1][];

        final Handler mainHandler = new Handler(Looper.getMainLooper());
        final AtomicInteger retryCount = new AtomicInteger(0);

        cleanupCallbacks.add(() -> {
            dialogClosed.set(true);
            mainHandler.removeCallbacksAndMessages(null);
            DelegateApiClient.StreamFeedHandle handle = activeFeedHandle;
            activeFeedHandle = null;
            if (handle != null) {
                try { handle.close(); } catch (Exception ignored) {}
            }
            if (liveVideoView != null) {
                try { liveVideoView.stopPlayback(); } catch (Exception ignored) {}
            }
            if (liveAudioPlayer[0] != null) {
                try { if (liveAudioPlayer[0].isPlaying()) liveAudioPlayer[0].stop(); } catch (Exception ignored) {}
                try { liveAudioPlayer[0].release(); } catch (Exception ignored) {}
                liveAudioPlayer[0] = null;
            }
            File f = activeMediaFile[0];
            activeMediaFile[0] = null;
            if (f != null) {
                try { f.delete(); } catch (Exception ignored) {}
            }
        });

        android.widget.HorizontalScrollView actionsScroll = new android.widget.HorizontalScrollView(this);
        actionsScroll.setHorizontalScrollBarEnabled(false);
        actionsScroll.setFillViewport(true);
        LinearLayout.LayoutParams actLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        actLp.topMargin = dp(14);
        actionsScroll.setLayoutParams(actLp);

        LinearLayout actionsRow = new LinearLayout(this);
        actionsRow.setOrientation(LinearLayout.HORIZONTAL);
        actionsRow.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        actionsScroll.addView(actionsRow);

        Button btnSave = makeDialogActionButton("Save", DelegateTheme.SUCCESS, "#FFFFFF");
        LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, dp(38));
        sLp.rightMargin = dp(8);
        btnSave.setLayoutParams(sLp);
        btnSave.setOnClickListener(v -> {
            byte[] snap = latestBytesHolder[0];
            if (snap == null || snap.length == 0) {
                Toast.makeText(this, "No stream data received yet", Toast.LENGTH_SHORT).show();
                return;
            }
            launchSavePayload(buildSuggestedFileName(streamTopic, varName, finalExt, latestUpdatedAt[0]), mimeType, snap);
        });
        actionsRow.addView(btnSave);

        if (kind == StreamPayloadKind.IMAGE || kind == StreamPayloadKind.GIF
                || kind == StreamPayloadKind.TEXT || kind == StreamPayloadKind.VIDEO || kind == StreamPayloadKind.AUDIO) {
            Button btnShare = makeDialogActionButton("Share", DelegateTheme.BG_CARD_ALT, DelegateTheme.TEXT_MAIN);
            LinearLayout.LayoutParams shLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, dp(38));
            shLp.rightMargin = dp(8);
            btnShare.setLayoutParams(shLp);
            btnShare.setOnClickListener(v -> {
                byte[] snap = latestBytesHolder[0];
                if (snap == null || snap.length == 0) {
                    Toast.makeText(this, "No stream data received yet", Toast.LENGTH_SHORT).show();
                    return;
                }
                launchSharePayload(label, buildSuggestedFileName(streamTopic, varName, finalExt, latestUpdatedAt[0]), mimeType, kind, snap);
            });
            actionsRow.addView(btnShare);
        }

        final AlertDialog[] dlgHolder = new AlertDialog[1];
        if (canTrigger) {
            Button btnStop = makeDialogActionButton("Stop Stream", DelegateTheme.DANGER, "#FFFFFF");
            LinearLayout.LayoutParams stpLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, dp(38));
            stpLp.rightMargin = dp(8);
            btnStop.setLayoutParams(stpLp);
            btnStop.setOnClickListener(v -> {
                if (dlgHolder[0] != null) dlgHolder[0].dismiss();
                lastTelemetryValues.put(ref, "0");
                if (cardUpdater != null) cardUpdater.onValue("0");
                sendWrite(ref, "0");
            });
            actionsRow.addView(btnStop);
        }

        Button btnClose = makeDialogActionButton("Close", DelegateTheme.BG_CARD_ALT, DelegateTheme.TEXT_MUTED);
        btnClose.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, dp(38)));
        btnClose.setOnClickListener(v -> {
            if (dlgHolder[0] != null) dlgHolder[0].dismiss();
        });
        actionsRow.addView(btnClose);
        root.addView(actionsScroll);

        AlertDialog dlg = new AlertDialog.Builder(this)
                .setTitle(label + " (Live)")
                .setView(root)
                .create();
        dlgHolder[0] = dlg;
        activeFeedDialog = dlg;
        dlg.setOnDismissListener(d -> {
            if (activeFeedDialog == dlg) {
                activeFeedDialog = null;
            }
            for (Runnable r : cleanupCallbacks) {
                try { r.run(); } catch (Exception ignored) {}
            }
        });
        dlg.show();
        DelegateDialogs.applyLightTheme(dlg, this);

        final Integer mobileMaxFps = (kind == StreamPayloadKind.IMAGE || kind == StreamPayloadKind.GIF) ? 10 : null;
        final Runnable[] connectFeedRunnable = new Runnable[1];
        connectFeedRunnable[0] = () -> {
            if (dialogClosed.get() || activityDestroyed) return;
            activeFeedHandle = apiClient.connectStreamFeed(
                    streamerUrl,
                    streamTopic,
                    varName,
                    profile.username,
                    profile.password,
                    mobileMaxFps,
                    new DelegateApiClient.StreamFeedListener() {
                        @Override
                        public void onConnected() {
                            runOnUiThread(() -> {
                                if (!dialogClosed.get() && !activityDestroyed) {
                                    statusTv.setText(streamTopic + " / $" + varName + "  ·  Connected · Waiting for frames...");
                                    statusTv.setTextColor(Color.parseColor(DelegateTheme.SUCCESS));
                                }
                            });
                        }

                        @Override
                        public void onBinaryMessage(byte[] data) {
                            if (dialogClosed.get() || activityDestroyed || data == null || data.length == 0) return;
                            retryCount.set(0);
                            int n = frameCount.incrementAndGet();
                            latestBytesHolder[0] = data;
                            latestUpdatedAt[0] = System.currentTimeMillis();

                            runOnUiThread(() -> {
                                if (!dialogClosed.get() && !activityDestroyed) {
                                    statusTv.setText(streamTopic + " / $" + varName + "  ·  Live  ·  Frame #" + n + "  ·  " + formatByteSize(data.length));
                                    statusTv.setTextColor(Color.parseColor(DelegateTheme.SUCCESS));
                                }
                            });

                            if (kind == StreamPayloadKind.IMAGE || kind == StreamPayloadKind.GIF) {
                                synchronized (mediaStateLock) {
                                    pendingImageFrame[0] = data;
                                }
                                if (decodingImage.compareAndSet(false, true)) {
                                    new Thread(() -> {
                                        try {
                                            while (!dialogClosed.get() && !activityDestroyed) {
                                                byte[] frameData;
                                                synchronized (mediaStateLock) {
                                                    frameData = pendingImageFrame[0];
                                                    pendingImageFrame[0] = null;
                                                }
                                                if (frameData == null) break;
                                                Drawable decodedDr = null;
                                                Bitmap decodedBmp = null;
                                                if (kind == StreamPayloadKind.GIF && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                                                    try {
                                                        decodedDr = ImageDecoder.decodeDrawable(ImageDecoder.createSource(ByteBuffer.wrap(frameData)));
                                                    } catch (Exception ignored) {}
                                                }
                                                if (decodedDr == null) {
                                                    decodedBmp = BitmapFactory.decodeByteArray(frameData, 0, frameData.length);
                                                }
                                                final Drawable fDr = decodedDr;
                                                final Bitmap fBmp = decodedBmp;
                                                runOnUiThread(() -> {
                                                    if (dialogClosed.get() || activityDestroyed || liveImageView == null) return;
                                                    if (fDr != null) {
                                                        liveImageView.setImageDrawable(fDr);
                                                        if (fDr instanceof AnimatedImageDrawable anim) anim.start();
                                                    } else if (fBmp != null) {
                                                        liveImageView.setImageBitmap(fBmp);
                                                    }
                                                });
                                            }
                                        } finally {
                                            decodingImage.set(false);
                                        }
                                    }).start();
                                }
                            } else if (kind == StreamPayloadKind.VIDEO || kind == StreamPayloadKind.AUDIO) {
                                byte[] hash = sha256Digest(data);
                                boolean triggerPlay = false;
                                synchronized (mediaStateLock) {
                                    boolean sameAsCurrent = currentMediaHash[0] != null && Arrays.equals(currentMediaHash[0], hash);
                                    if (currentMediaHash[0] == null) {
                                        pendingMediaBytes[0] = data;
                                        pendingMediaHash[0] = hash;
                                        triggerPlay = true;
                                    } else if (!sameAsCurrent) {
                                        pendingMediaBytes[0] = data;
                                        pendingMediaHash[0] = hash;
                                        if (!mediaPlaying[0] && !mediaPreparing[0]) {
                                            triggerPlay = true;
                                        }
                                    }
                                }
                                if (triggerPlay) {
                                    runOnUiThread(playMediaRunnableHolder[0]);
                                }
                            } else if (kind == StreamPayloadKind.TEXT) {
                                String preview = new String(data, 0, Math.min(data.length, 65536), StandardCharsets.UTF_8);
                                runOnUiThread(() -> {
                                    if (!dialogClosed.get() && !activityDestroyed && liveTextView != null) {
                                        liveTextView.setText(preview);
                                    }
                                });
                            } else if (liveFallbackTv != null) {
                                runOnUiThread(() -> {
                                    if (!dialogClosed.get() && !activityDestroyed) {
                                        liveFallbackTv.setText("Received live packet #" + n + " (" + formatByteSize(data.length) + ")");
                                    }
                                });
                            }
                        }

                        @Override
                        public void onTextMessage(String text) {
                            if (dialogClosed.get() || activityDestroyed || text == null) return;
                            int n = frameCount.incrementAndGet();
                            byte[] utf8 = text.getBytes(StandardCharsets.UTF_8);
                            latestBytesHolder[0] = utf8;
                            latestUpdatedAt[0] = System.currentTimeMillis();
                            runOnUiThread(() -> {
                                if (!dialogClosed.get() && !activityDestroyed) {
                                    statusTv.setText(streamTopic + " / $" + varName + "  ·  Live  ·  Frame #" + n + "  ·  " + formatByteSize(utf8.length));
                                    statusTv.setTextColor(Color.parseColor(DelegateTheme.SUCCESS));
                                    if (liveTextView != null) {
                                        liveTextView.setText(text);
                                    } else if (liveFallbackTv != null) {
                                        liveFallbackTv.setText(text);
                                    }
                                }
                            });
                        }

                        @Override
                        public void onClosed(int code, String reason) {
                            if (dialogClosed.get() || activityDestroyed) return;
                            if (code == 1013 && retryCount.getAndIncrement() < 20) {
                                runOnUiThread(() -> {
                                    if (!dialogClosed.get() && !activityDestroyed) {
                                        statusTv.setText(streamTopic + " / $" + varName + "  ·  Opening stream channel...");
                                        statusTv.setTextColor(Color.parseColor(DelegateTheme.WARNING));
                                    }
                                });
                                mainHandler.postDelayed(connectFeedRunnable[0], 350);
                                return;
                            }
                            runOnUiThread(() -> {
                                if (!dialogClosed.get() && !activityDestroyed) {
                                    String msg = (reason != null && !reason.isEmpty()) ? reason : ("Closed (" + code + ")");
                                    statusTv.setText(streamTopic + " / $" + varName + "  ·  " + msg);
                                    statusTv.setTextColor(Color.parseColor(DelegateTheme.WARNING));
                                }
                            });
                        }

                        @Override
                        public void onError(String message) {
                            if (dialogClosed.get() || activityDestroyed) return;
                            if (retryCount.getAndIncrement() < 10 && message != null && message.contains("1013")) {
                                mainHandler.postDelayed(connectFeedRunnable[0], 350);
                                return;
                            }
                            runOnUiThread(() -> {
                                if (!dialogClosed.get() && !activityDestroyed) {
                                    statusTv.setText(streamTopic + " / $" + varName + "  ·  " + (message != null ? message : "Stream error"));
                                    statusTv.setTextColor(Color.parseColor(DelegateTheme.DANGER));
                                }
                            });
                        }
                    }
            );
        };
        mainHandler.postDelayed(connectFeedRunnable[0], 250);
    }

    private void openOncePayloadWindow(
            String streamerUrl,
            String ref,
            String streamTopic,
            String varName,
            String label,
            String ext,
            boolean canTrigger,
            DelegateApiClient.StreamFetchResult res,
            Button actionBtn,
            TextView tvBadge
    ) {
        if (activityDestroyed || res == null || res.bytes == null) return;
        String effectiveExt = normalizeExtension((res.extension != null && !res.extension.isEmpty()) ? res.extension : ext);
        if (effectiveExt.isEmpty()) effectiveExt = ".bin";
        String mimeType = resolveMimeType(effectiveExt, res.contentType);
        StreamPayloadKind kind = classifyPayload(effectiveExt, mimeType);
        Runnable recapture = canTrigger
                ? () -> triggerAndFetchOnceStream(streamerUrl, ref, streamTopic, varName, label, ext, actionBtn, tvBadge)
                : null;
        showOncePayloadDialog(label, streamTopic, varName, effectiveExt, mimeType, kind, res.bytes, res.updatedAt, recapture);
    }

    private String buildSuggestedFileName(String streamTopic, String varName, String ext, long updatedAt) {
        String base = (varName != null && !varName.trim().isEmpty())
                ? varName.trim()
                : ((streamTopic != null && !streamTopic.trim().isEmpty()) ? streamTopic.trim() : "stream");
        base = base.replaceAll("[^A-Za-z0-9._-]", "_");
        String tsPart = updatedAt > 0
                ? new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date(updatedAt))
                : new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date());
        return base + "_" + tsPart + ext;
    }

    private static String formatByteSize(int bytes) {
        if (bytes < 1024) return bytes + " B";
        if (bytes < 1024 * 1024) return String.format(Locale.US, "%.1f KB (%d B)", bytes / 1024.0, bytes);
        return String.format(Locale.US, "%.2f MB (%d B)", bytes / (1024.0 * 1024.0), bytes);
    }

    private static String formatMillis(int ms) {
        int totalSec = Math.max(0, ms / 1000);
        int min = totalSec / 60;
        int sec = totalSec % 60;
        return String.format(Locale.US, "%02d:%02d", min, sec);
    }

    private Button makeDialogActionButton(String text, String bgHex, String textHex) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextColor(Color.parseColor(textHex));
        b.setTextSize(12.5f);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setPadding(dp(12), dp(6), dp(12), dp(6));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.parseColor(bgHex));
        bg.setCornerRadius(dp(Math.round(DelegateTheme.BTN_RADIUS_DP)));
        bg.setStroke(dp(1), Color.parseColor(DelegateTheme.BORDER));
        b.setBackground(bg);
        return b;
    }

    private void launchSavePayload(String fileName, String mimeType, byte[] data) {
        if (data == null) return;
        pendingSaveBytes = data;
        pendingSaveFileName = fileName;
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType(mimeType != null && !mimeType.isEmpty() ? mimeType : "application/octet-stream");
        intent.putExtra(Intent.EXTRA_TITLE, fileName);
        try {
            createDocumentLauncher.launch(intent);
        } catch (Exception e) {
            pendingSaveBytes = null;
            pendingSaveFileName = null;
            Toast.makeText(this, "No file picker available on this device", Toast.LENGTH_LONG).show();
        }
    }

    private void launchSharePayload(String title, String fileName, String mimeType, StreamPayloadKind kind, byte[] data) {
        if (data == null) return;
        try {
            if (kind == StreamPayloadKind.TEXT && data.length <= 65536) {
                Intent txtIntent = new Intent(Intent.ACTION_SEND);
                txtIntent.setType("text/plain");
                txtIntent.putExtra(Intent.EXTRA_SUBJECT, title);
                txtIntent.putExtra(Intent.EXTRA_TEXT, new String(data, StandardCharsets.UTF_8));
                startActivity(Intent.createChooser(txtIntent, "Share " + title));
                return;
            }
            File shareDir = new File(getCacheDir(), "stream_shared");
            if (!shareDir.exists() && !shareDir.mkdirs()) {
                throw new Exception("Unable to create cache share directory");
            }
            File outFile = new File(shareDir, fileName);
            try (FileOutputStream fos = new FileOutputStream(outFile)) {
                fos.write(data);
                fos.flush();
            }
            Uri contentUri = FileProvider.getUriForFile(
                    this,
                    getPackageName() + ".fileprovider",
                    outFile
            );
            Intent shareIntent = new Intent(Intent.ACTION_SEND);
            shareIntent.setType(mimeType != null && !mimeType.isEmpty() ? mimeType : "*/*");
            shareIntent.putExtra(Intent.EXTRA_STREAM, contentUri);
            shareIntent.putExtra(Intent.EXTRA_SUBJECT, title);
            shareIntent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(shareIntent, "Share " + title));
        } catch (Exception e) {
            Toast.makeText(this, "Share failed: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private void addMetaRow(LinearLayout parent, String key, String value) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        rLp.bottomMargin = dp(6);
        row.setLayoutParams(rLp);

        TextView tvK = new TextView(this);
        tvK.setText(key);
        tvK.setTextColor(Color.parseColor(DelegateTheme.TEXT_MUTED));
        tvK.setTextSize(12.5f);
        tvK.setTypeface(Typeface.DEFAULT_BOLD);
        LinearLayout.LayoutParams kLp = new LinearLayout.LayoutParams(dp(96), LinearLayout.LayoutParams.WRAP_CONTENT);
        tvK.setLayoutParams(kLp);
        row.addView(tvK);

        TextView tvV = new TextView(this);
        tvV.setText(value);
        tvV.setTextColor(Color.parseColor(DelegateTheme.TEXT_MAIN));
        tvV.setTextSize(12.5f);
        tvV.setTypeface(Typeface.MONOSPACE);
        tvV.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(tvV);

        parent.addView(row);
    }

    private File writeTempPreviewFile(String prefix, String ext, byte[] data) throws Exception {
        File dir = new File(getCacheDir(), "stream_preview");
        if (!dir.exists() && !dir.mkdirs()) {
            throw new Exception("Unable to create preview cache");
        }
        File f = new File(dir, prefix + "_" + System.currentTimeMillis() + ext);
        try (FileOutputStream fos = new FileOutputStream(f)) {
            fos.write(data);
            fos.flush();
        }
        return f;
    }

    private void showOncePayloadDialog(
            String title,
            String streamTopic,
            String varName,
            String ext,
            String mimeType,
            StreamPayloadKind kind,
            byte[] data,
            long updatedAt,
            Runnable onRecapture
    ) {
        String ts = updatedAt > 0
                ? new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(new Date(updatedAt))
                : "just now";
        String suggestedName = buildSuggestedFileName(streamTopic, varName, ext, updatedAt);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.parseColor(DelegateTheme.BG_APP));
        root.setPadding(dp(14), dp(12), dp(14), dp(12));

        TextView metaTv = new TextView(this);
        String metaSummary = streamTopic + " / $" + varName
                + "  ·  " + ext.toUpperCase(Locale.ROOT)
                + "  ·  " + formatByteSize(data.length)
                + "  ·  " + ts;
        metaTv.setText(metaSummary);
        metaTv.setTextColor(Color.parseColor(DelegateTheme.TEXT_MUTED));
        metaTv.setTextSize(11.5f);
        LinearLayout.LayoutParams metaLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        metaLp.bottomMargin = dp(10);
        metaTv.setLayoutParams(metaLp);
        root.addView(metaTv);

        final List<Runnable> cleanupCallbacks = new ArrayList<>();
        boolean allowShare = (kind == StreamPayloadKind.IMAGE
                || kind == StreamPayloadKind.GIF
                || kind == StreamPayloadKind.TEXT
                || kind == StreamPayloadKind.VIDEO
                || kind == StreamPayloadKind.AUDIO);

        if (kind == StreamPayloadKind.GIF) {
            ImageView imageView = new ImageView(this);
            imageView.setScaleType(ImageView.ScaleType.FIT_CENTER);
            imageView.setAdjustViewBounds(true);
            imageView.setBackgroundColor(Color.parseColor(DelegateTheme.BG_PANEL));
            imageView.setMaxHeight(Math.round(getResources().getDisplayMetrics().heightPixels * 0.56f));
            boolean rendered = false;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                try {
                    ImageDecoder.Source src = ImageDecoder.createSource(ByteBuffer.wrap(data));
                    Drawable dr = ImageDecoder.decodeDrawable(src);
                    imageView.setImageDrawable(dr);
                    if (dr instanceof AnimatedImageDrawable anim) {
                        anim.start();
                        cleanupCallbacks.add(anim::stop);
                    }
                    rendered = true;
                } catch (Exception ignored) {
                }
            }
            if (!rendered) {
                Bitmap bmp = BitmapFactory.decodeByteArray(data, 0, data.length);
                if (bmp != null) {
                    imageView.setImageBitmap(bmp);
                    metaTv.setText(metaSummary + "  ·  " + bmp.getWidth() + "×" + bmp.getHeight());
                    rendered = true;
                }
            }
            if (rendered) {
                root.addView(imageView);
            } else {
                TextView errTv = new TextView(this);
                errTv.setText("Could not render GIF in-app. Save the file to open it with another viewer.");
                errTv.setTextColor(Color.parseColor(DelegateTheme.WARNING));
                errTv.setTextSize(12.5f);
                root.addView(errTv);
            }
        } else if (kind == StreamPayloadKind.IMAGE) {
            Bitmap bmp = BitmapFactory.decodeByteArray(data, 0, data.length);
            if (bmp != null) {
                metaTv.setText(streamTopic + " / $" + varName
                        + "  ·  " + ext.toUpperCase(Locale.ROOT)
                        + "  ·  " + bmp.getWidth() + "×" + bmp.getHeight()
                        + "  ·  " + formatByteSize(data.length)
                        + "  ·  " + ts);
                ImageView imageView = new ImageView(this);
                imageView.setImageBitmap(bmp);
                imageView.setScaleType(ImageView.ScaleType.FIT_CENTER);
                imageView.setAdjustViewBounds(true);
                imageView.setBackgroundColor(Color.parseColor(DelegateTheme.BG_PANEL));
                imageView.setMaxHeight(Math.round(getResources().getDisplayMetrics().heightPixels * 0.56f));
                imageView.setLayoutParams(new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
                root.addView(imageView);
            } else {
                TextView errTv = new TextView(this);
                errTv.setText("Failed to decode image bytes in-app (" + data.length + " B). You can still save the file.");
                errTv.setTextColor(Color.parseColor(DelegateTheme.WARNING));
                errTv.setTextSize(12.5f);
                root.addView(errTv);
            }
        } else if (kind == StreamPayloadKind.TEXT) {
            int maxPreviewBytes = 65536;
            boolean truncated = data.length > maxPreviewBytes;
            String textContent = new String(data, 0, truncated ? maxPreviewBytes : data.length, StandardCharsets.UTF_8);
            if (truncated) {
                textContent += "\n\n... [Preview truncated at 64 KB — use Save to export the full file]";
            }
            ScrollView textScroll = new ScrollView(this);
            textScroll.setBackgroundColor(Color.parseColor(DelegateTheme.BG_PANEL));
            int maxH = Math.round(getResources().getDisplayMetrics().heightPixels * 0.48f);
            textScroll.setLayoutParams(new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, maxH));
            TextView tvText = new TextView(this);
            tvText.setText(textContent);
            tvText.setTextColor(Color.parseColor(DelegateTheme.TEXT_MAIN));
            tvText.setTextSize(12f);
            tvText.setTypeface(Typeface.MONOSPACE);
            tvText.setPadding(dp(10), dp(10), dp(10), dp(10));
            tvText.setTextIsSelectable(true);
            textScroll.addView(tvText);
            root.addView(textScroll);
        } else if (kind == StreamPayloadKind.VIDEO) {
            File tempVideo = null;
            try {
                tempVideo = writeTempPreviewFile("vid", ext, data);
                final File videoFileToDelete = tempVideo;
                FrameLayout frame = new FrameLayout(this);
                frame.setBackgroundColor(Color.BLACK);
                int videoH = Math.round(getResources().getDisplayMetrics().heightPixels * 0.45f);
                frame.setLayoutParams(new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, videoH));

                VideoView videoView = new VideoView(this);
                FrameLayout.LayoutParams vvLp = new FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT);
                vvLp.gravity = Gravity.CENTER;
                videoView.setLayoutParams(vvLp);
                MediaController mc = new MediaController(this);
                mc.setAnchorView(videoView);
                videoView.setMediaController(mc);

                TextView fallbackTv = new TextView(this);
                fallbackTv.setText("Video codec unsupported for in-app playback. Use Save to open externally.");
                fallbackTv.setTextColor(Color.parseColor(DelegateTheme.WARNING));
                fallbackTv.setTextSize(12.5f);
                fallbackTv.setGravity(Gravity.CENTER);
                fallbackTv.setPadding(dp(12), dp(12), dp(12), dp(12));
                fallbackTv.setVisibility(View.GONE);

                videoView.setVideoPath(tempVideo.getAbsolutePath());
                videoView.setOnPreparedListener(mp -> videoView.start());
                videoView.setOnErrorListener((mp, what, extra) -> {
                    videoView.setVisibility(View.GONE);
                    fallbackTv.setVisibility(View.VISIBLE);
                    return true;
                });

                frame.addView(videoView);
                frame.addView(fallbackTv);
                root.addView(frame);

                cleanupCallbacks.add(() -> {
                    try { videoView.stopPlayback(); } catch (Exception ignored) {}
                    try { videoFileToDelete.delete(); } catch (Exception ignored) {}
                });
            } catch (Exception e) {
                if (tempVideo != null) {
                    try { tempVideo.delete(); } catch (Exception ignored) {}
                }
                TextView errTv = new TextView(this);
                errTv.setText("Unable to preview video in-app. Use Save to store the file on your device.");
                errTv.setTextColor(Color.parseColor(DelegateTheme.WARNING));
                errTv.setTextSize(12.5f);
                root.addView(errTv);
            }
        } else if (kind == StreamPayloadKind.AUDIO) {
            File tempAudio = null;
            try {
                tempAudio = writeTempPreviewFile("aud", ext, data);
                final File audioFileToDelete = tempAudio;

                LinearLayout playerBox = new LinearLayout(this);
                playerBox.setOrientation(LinearLayout.VERTICAL);
                playerBox.setPadding(dp(12), dp(12), dp(12), dp(12));
                GradientDrawable pBg = new GradientDrawable();
                pBg.setColor(Color.parseColor(DelegateTheme.BG_PANEL));
                pBg.setCornerRadius(dp(10));
                pBg.setStroke(dp(1), Color.parseColor(DelegateTheme.BORDER));
                playerBox.setBackground(pBg);

                LinearLayout ctrlRow = new LinearLayout(this);
                ctrlRow.setOrientation(LinearLayout.HORIZONTAL);
                ctrlRow.setGravity(Gravity.CENTER_VERTICAL);

                Button btnPlayPause = makeDialogActionButton("Loading...", DelegateTheme.SUCCESS, "#FFFFFF");
                btnPlayPause.setEnabled(false);
                LinearLayout.LayoutParams ppLp = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT, dp(38));
                ppLp.rightMargin = dp(10);
                btnPlayPause.setLayoutParams(ppLp);
                ctrlRow.addView(btnPlayPause);

                SeekBar seekBar = new SeekBar(this);
                seekBar.setEnabled(false);
                seekBar.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
                ctrlRow.addView(seekBar);

                TextView tvTime = new TextView(this);
                tvTime.setText("00:00 / 00:00");
                tvTime.setTextColor(Color.parseColor(DelegateTheme.TEXT_MUTED));
                tvTime.setTextSize(11.5f);
                tvTime.setTypeface(Typeface.MONOSPACE);
                LinearLayout.LayoutParams tmLp = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                tmLp.leftMargin = dp(8);
                tvTime.setLayoutParams(tmLp);
                ctrlRow.addView(tvTime);

                playerBox.addView(ctrlRow);

                TextView audioStatusTv = new TextView(this);
                audioStatusTv.setText("Audio file: " + suggestedName);
                audioStatusTv.setTextColor(Color.parseColor(DelegateTheme.TEXT_MUTED));
                audioStatusTv.setTextSize(11.5f);
                LinearLayout.LayoutParams asLp = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                asLp.topMargin = dp(8);
                audioStatusTv.setLayoutParams(asLp);
                playerBox.addView(audioStatusTv);

                root.addView(playerBox);

                MediaPlayer mp = new MediaPlayer();
                Handler handler = new Handler(Looper.getMainLooper());
                final boolean[] prepared = {false};
                final boolean[] released = {false};

                Runnable tick = new Runnable() {
                    @Override
                    public void run() {
                        if (released[0] || !prepared[0]) return;
                        try {
                            int pos = mp.getCurrentPosition();
                            int dur = Math.max(1, mp.getDuration());
                            seekBar.setProgress(pos);
                            tvTime.setText(formatMillis(pos) + " / " + formatMillis(dur));
                            if (mp.isPlaying()) {
                                handler.postDelayed(this, 250);
                            }
                        } catch (Exception ignored) {
                        }
                    }
                };

                mp.setDataSource(tempAudio.getAbsolutePath());
                mp.setOnPreparedListener(player -> {
                    if (released[0]) return;
                    prepared[0] = true;
                    int dur = Math.max(0, player.getDuration());
                    seekBar.setMax(Math.max(1, dur));
                    seekBar.setEnabled(true);
                    btnPlayPause.setEnabled(true);
                    btnPlayPause.setText("▶ Play");
                    tvTime.setText("00:00 / " + formatMillis(dur));
                });
                mp.setOnCompletionListener(player -> {
                    if (released[0]) return;
                    btnPlayPause.setText("▶ Play");
                    seekBar.setProgress(0);
                    tvTime.setText("00:00 / " + formatMillis(Math.max(0, player.getDuration())));
                });
                mp.setOnErrorListener((player, what, extra) -> {
                    btnPlayPause.setEnabled(false);
                    btnPlayPause.setText("Unsupported");
                    audioStatusTv.setText("In-app audio playback failed for this format — use Save to open with another app.");
                    audioStatusTv.setTextColor(Color.parseColor(DelegateTheme.WARNING));
                    return true;
                });
                mp.prepareAsync();

                btnPlayPause.setOnClickListener(v -> {
                    if (!prepared[0] || released[0]) return;
                    if (mp.isPlaying()) {
                        mp.pause();
                        btnPlayPause.setText("▶ Play");
                        handler.removeCallbacks(tick);
                    } else {
                        mp.start();
                        btnPlayPause.setText("⏸ Pause");
                        handler.post(tick);
                    }
                });

                seekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                    @Override
                    public void onProgressChanged(SeekBar sb, int progress, boolean fromUser) {
                        if (fromUser && prepared[0] && !released[0]) {
                            mp.seekTo(progress);
                            tvTime.setText(formatMillis(progress) + " / " + formatMillis(Math.max(0, mp.getDuration())));
                        }
                    }
                    @Override public void onStartTrackingTouch(SeekBar sb) {}
                    @Override public void onStopTrackingTouch(SeekBar sb) {}
                });

                cleanupCallbacks.add(() -> {
                    released[0] = true;
                    handler.removeCallbacksAndMessages(null);
                    try {
                        if (mp.isPlaying()) mp.stop();
                    } catch (Exception ignored) {}
                    try { mp.release(); } catch (Exception ignored) {}
                    try { audioFileToDelete.delete(); } catch (Exception ignored) {}
                });
            } catch (Exception e) {
                if (tempAudio != null) {
                    try { tempAudio.delete(); } catch (Exception ignored) {}
                }
                TextView errTv = new TextView(this);
                errTv.setText("Unable to load audio in-app. Use Save to store the file on your phone.");
                errTv.setTextColor(Color.parseColor(DelegateTheme.WARNING));
                errTv.setTextSize(12.5f);
                root.addView(errTv);
            }
        } else {
            LinearLayout metaBox = new LinearLayout(this);
            metaBox.setOrientation(LinearLayout.VERTICAL);
            metaBox.setPadding(dp(12), dp(12), dp(12), dp(12));
            GradientDrawable mBg = new GradientDrawable();
            mBg.setColor(Color.parseColor(DelegateTheme.BG_PANEL));
            mBg.setCornerRadius(dp(10));
            mBg.setStroke(dp(1), Color.parseColor(DelegateTheme.BORDER));
            metaBox.setBackground(mBg);

            addMetaRow(metaBox, "File", suggestedName);
            addMetaRow(metaBox, "Type", (kind == StreamPayloadKind.PDF ? "PDF Document" : "File") + " (" + ext + ")");
            addMetaRow(metaBox, "MIME", mimeType);
            addMetaRow(metaBox, "Size", formatByteSize(data.length));
            addMetaRow(metaBox, "Updated", ts);

            TextView noteTv = new TextView(this);
            noteTv.setText("Save this file to your phone storage to open it with any compatible application on your device.");
            noteTv.setTextColor(Color.parseColor(DelegateTheme.TEXT_MUTED));
            noteTv.setTextSize(12f);
            LinearLayout.LayoutParams nLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            nLp.topMargin = dp(6);
            noteTv.setLayoutParams(nLp);
            metaBox.addView(noteTv);

            root.addView(metaBox);
        }

        android.widget.HorizontalScrollView actionsScroll = new android.widget.HorizontalScrollView(this);
        actionsScroll.setHorizontalScrollBarEnabled(false);
        actionsScroll.setFillViewport(true);
        LinearLayout.LayoutParams actLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        actLp.topMargin = dp(14);
        actionsScroll.setLayoutParams(actLp);

        LinearLayout actionsRow = new LinearLayout(this);
        actionsRow.setOrientation(LinearLayout.HORIZONTAL);
        actionsRow.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        actionsScroll.addView(actionsRow);

        Button btnSave = makeDialogActionButton("Save", DelegateTheme.SUCCESS, "#FFFFFF");
        LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, dp(38));
        sLp.rightMargin = dp(8);
        btnSave.setLayoutParams(sLp);
        btnSave.setOnClickListener(v -> launchSavePayload(suggestedName, mimeType, data));
        actionsRow.addView(btnSave);

        if (allowShare) {
            Button btnShare = makeDialogActionButton("Share", DelegateTheme.BG_CARD_ALT, DelegateTheme.TEXT_MAIN);
            LinearLayout.LayoutParams shLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, dp(38));
            shLp.rightMargin = dp(8);
            btnShare.setLayoutParams(shLp);
            btnShare.setOnClickListener(v -> launchSharePayload(title, suggestedName, mimeType, kind, data));
            actionsRow.addView(btnShare);
        }

        AlertDialog[] holder = new AlertDialog[1];
        if (onRecapture != null) {
            Button btnAgain = makeDialogActionButton("Capture Again", DelegateTheme.PRIMARY, "#FFFFFF");
            LinearLayout.LayoutParams aLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, dp(38));
            aLp.rightMargin = dp(8);
            btnAgain.setLayoutParams(aLp);
            btnAgain.setOnClickListener(v -> {
                if (holder[0] != null) holder[0].dismiss();
                onRecapture.run();
            });
            actionsRow.addView(btnAgain);
        }

        Button btnClose = makeDialogActionButton("Close", DelegateTheme.BG_CARD_ALT, DelegateTheme.TEXT_MUTED);
        btnClose.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, dp(38)));
        btnClose.setOnClickListener(v -> {
            if (holder[0] != null) holder[0].dismiss();
        });
        actionsRow.addView(btnClose);

        root.addView(actionsScroll);

        AlertDialog dlg = new AlertDialog.Builder(this)
                .setTitle(title)
                .setView(root)
                .create();
        holder[0] = dlg;
        dlg.setOnDismissListener(d -> {
            for (Runnable r : cleanupCallbacks) {
                try { r.run(); } catch (Exception ignored) {}
            }
        });
        dlg.show();
        DelegateDialogs.applyLightTheme(dlg, this);
    }

    private ImageView makeEditItemButton(JSONObject item) {
        ImageView b = DelegateTheme.makePapirusIconButton(
                this, R.drawable.ic_papirus_new_file, "Customize Display",
                DelegateTheme.BG_CARD_ALT, DelegateTheme.BORDER, 34, 34, 6);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(34), dp(34));
        lp.leftMargin = dp(6);
        b.setLayoutParams(lp);
        b.setOnClickListener(v -> openCustomizeDialog(item));
        return b;
    }

    private void openCustomizeDialog(JSONObject item) {
        String ref = item.optString("ref");
        String serverLabel = item.optString("label", "Item");
        String serverUnit = item.optString("unit", "");
        DelegateSession.ItemOverride ov = session.getItemOverride(profile.serverUrl, currentDelegateIndex, ref);

        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(dp(20), dp(14), dp(20), dp(8));

        TextView tvDefaults = new TextView(this);
        tvDefaults.setText("Script defaults: " + serverLabel + (serverUnit.isEmpty() ? "" : " (" + serverUnit + ")"));
        tvDefaults.setTextSize(12.5f);
        tvDefaults.setTextColor(Color.parseColor(DelegateTheme.TEXT_MUTED));
        layout.addView(tvDefaults);

        CheckBox chkDefaults = new CheckBox(this);
        chkDefaults.setText("Use script defaults");
        chkDefaults.setTextColor(Color.parseColor(DelegateTheme.TEXT_MAIN));
        chkDefaults.setChecked(ov.useDefaults);
        LinearLayout.LayoutParams chkLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        chkLp.topMargin = dp(10);
        chkLp.bottomMargin = dp(8);
        chkDefaults.setLayoutParams(chkLp);
        layout.addView(chkDefaults);

        EditText inpLabel = makeDialogInput("Custom name", InputType.TYPE_CLASS_TEXT);
        inpLabel.setText(ov.useDefaults ? serverLabel : (ov.customLabel.isEmpty() ? serverLabel : ov.customLabel));
        inpLabel.setEnabled(!ov.useDefaults);
        LinearLayout.LayoutParams lblLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lblLp.bottomMargin = dp(8);
        inpLabel.setLayoutParams(lblLp);
        layout.addView(inpLabel);

        EditText inpUnit = makeDialogInput("Custom unit (e.g. °C, %)", InputType.TYPE_CLASS_TEXT);
        inpUnit.setText(ov.useDefaults ? serverUnit : ov.customUnit);
        inpUnit.setEnabled(!ov.useDefaults);
        layout.addView(inpUnit);

        chkDefaults.setOnCheckedChangeListener((btn, checked) -> {
            inpLabel.setEnabled(!checked);
            inpUnit.setEnabled(!checked);
        });

        AlertDialog dlg = new AlertDialog.Builder(this)
                .setTitle("Customize Display")
                .setView(layout)
                .setPositiveButton("Save", (d, which) -> {
                    session.saveItemOverride(
                            profile.serverUrl,
                            currentDelegateIndex,
                            ref,
                            chkDefaults.isChecked(),
                            inpLabel.getText().toString(),
                            inpUnit.getText().toString()
                    );
                    if (currentDelegateObj != null) {
                        renderDelegate(currentDelegateObj);
                    }
                })
                .setNeutralButton("Reset to Default", (d, which) -> {
                    session.saveItemOverride(profile.serverUrl, currentDelegateIndex, ref, true, "", "");
                    if (currentDelegateObj != null) {
                        renderDelegate(currentDelegateObj);
                    }
                })
                .setNegativeButton("Cancel", null)
                .create();
        dlg.show();
        DelegateDialogs.applyLightTheme(dlg, this);
    }

    private void openPreferencesDialog() {
        List<DelegateDialogs.OptionItem> options = Arrays.asList(
                new DelegateDialogs.OptionItem(
                        R.drawable.ic_papirus_star,
                        DelegateTheme.PURPLE,
                        DelegateTheme.BADGE_PURPLE_BG,
                        "Change Icon",
                        "Choose badge icon for this delegate"
                ),
                new DelegateDialogs.OptionItem(
                        R.drawable.ic_papirus_wifi,
                        DelegateTheme.CYAN,
                        DelegateTheme.BADGE_CYAN_BG,
                        "Set Streamer Address",
                        "Configure fn-streamer URL for media & video"
                ),
                new DelegateDialogs.OptionItem(
                        R.drawable.ic_papirus_lock,
                        DelegateTheme.ORANGE,
                        DelegateTheme.BADGE_AMBER_BG,
                        "Change Credentials",
                        "Update server address, topic, or login"
                ),
                new DelegateDialogs.OptionItem(
                        R.drawable.ic_papirus_restore,
                        DelegateTheme.PRIMARY,
                        DelegateTheme.BADGE_BLUE_BG,
                        "Reset Labels & Units",
                        "Restore script defaults for all items"
                ),
                new DelegateDialogs.OptionItem(
                        R.drawable.ic_papirus_trash,
                        DelegateTheme.DANGER,
                        DelegateTheme.BADGE_RED_BG,
                        "Clean Up Removed Items",
                        "Remove saved customizations no longer in script"
                )
        );
        DelegateDialogs.showOptionListDialog(
                this,
                "Delegate Preferences",
                profile != null ? profile.getDisplayTitle() : null,
                options,
                "Close",
                which -> {
                    if (which == 0) {
                        DelegateIcons.showIconPickerDialog(this, profile.iconKey, chosenKey -> {
                            profile.iconKey = chosenKey;
                            session.updateProfile(profile);
                            if (headerIcon != null) {
                                DelegateIcons.applyIcon(headerIcon, chosenKey, 38);
                            }
                            Toast.makeText(this, "Icon updated", Toast.LENGTH_SHORT).show();
                        });
                    } else if (which == 1) {
                        String current = (profile.streamerUrl != null && !profile.streamerUrl.trim().isEmpty())
                                ? profile.streamerUrl
                                : suggestDefaultStreamerUrl();
                        promptStreamerUrlDialog(current, chosen -> {
                            profile.streamerUrl = chosen;
                            session.updateProfile(profile);
                            if (profile.isStreamProfile()) {
                                renderStandaloneStreamProfile();
                            } else if (currentDelegateObj != null) {
                                renderDelegate(currentDelegateObj);
                            }
                            Toast.makeText(this, "Streamer URL updated", Toast.LENGTH_SHORT).show();
                        });
                    } else if (which == 2) {
                        promptCredentialsDialog(false, "Update server, delegate name, or credentials:");
                    } else if (which == 3) {
                        session.clearAllOverrides(profile.serverUrl, currentDelegateIndex);
                        if (currentDelegateObj != null) {
                            renderDelegate(currentDelegateObj);
                        }
                        Toast.makeText(this, "Reset to script defaults", Toast.LENGTH_SHORT).show();
                    } else if (which == 4) {
                        Set<String> activeRefs = new HashSet<>();
                        if (currentDelegateObj != null) {
                            JSONArray items = currentDelegateObj.optJSONArray("items");
                            if (items != null) {
                                for (int i = 0; i < items.length(); i++) {
                                    JSONObject it = items.optJSONObject(i);
                                    if (it != null) activeRefs.add(it.optString("ref"));
                                }
                            }
                        }
                        session.pruneStaleOverrides(profile.serverUrl, currentDelegateIndex, activeRefs);
                        Toast.makeText(this, "Cleaned up removed items", Toast.LENGTH_SHORT).show();
                    }
                }
        );
    }

    private void applyTelemetryValues(JSONObject values) {
        Iterator<String> keys = values.keys();
        while (keys.hasNext()) {
            String ref = keys.next();
            String val = values.optString(ref, "");
            lastTelemetryValues.put(ref, val);

            String unit = effectiveUnits.getOrDefault(ref, "");
            String formatted = unit.isEmpty() ? val : (val + " " + unit);

            TextView sensorTv = sensorValueViews.get(ref);
            if (sensorTv != null) {
                sensorTv.setText(formatted);
            }

            TextView ctrlTv = controlCurrentViews.get(ref);
            if (ctrlTv != null && !roleUpdaters.containsKey(ref)) {
                ctrlTv.setText(formatted);
            }

            ValueUpdater updater = roleUpdaters.get(ref);
            if (updater != null) {
                updater.onValue(val);
            }

            List<ValueUpdater> compList = companionUpdaters.get(ref);
            if (compList != null) {
                for (ValueUpdater cu : compList) {
                    cu.onValue(val);
                }
            }

            List<ValueUpdater> syncList = syncMemberUpdaters.get(ref);
            if (syncList != null) {
                for (ValueUpdater su : syncList) {
                    su.onValue(val);
                }
            }

            SwitchCompat sw = switchViews.get(ref);
            if (sw != null) {
                boolean isOn = "1".equals(val) || "true".equalsIgnoreCase(val) || "on".equalsIgnoreCase(val);
                suppressSwitchEvents.put(ref, true);
                sw.setChecked(isOn);
                suppressSwitchEvents.put(ref, false);
            }
        }
    }

    private void sendWrite(String ref, String value) {
        new Thread(() -> {
            try {
                apiClient.writeValue(profile.serverUrl, profile.token, ref, value);
            } catch (Exception e) {
                if (isUnauthorizedError(e)) {
                    handleSessionExpired(ref, value);
                } else {
                    runOnUiThread(() -> Toast.makeText(
                            this,
                            e.getMessage() != null ? e.getMessage() : "Command failed",
                            Toast.LENGTH_SHORT
                    ).show());
                }
            }
        }).start();
    }

    private void handleSessionExpired(String pendingRef, String pendingVal) {
        if (activityDestroyed || profile == null) {
            return;
        }
        if (!reauthInProgress.compareAndSet(false, true)) {
            return;
        }
        apiClient.stopStream();
        runOnUiThread(() -> {
            if (txtStatusPill != null) {
                txtStatusPill.setText("● Re-authenticating...");
                txtStatusPill.setTextColor(Color.parseColor(DelegateTheme.WARNING));
            }
        });

        String savedPass = profile.password == null ? "" : profile.password;
        if (savedPass.isEmpty() || profile.username == null || profile.username.isEmpty()) {
            runOnUiThread(() -> {
                if (!activityDestroyed) {
                    promptCredentialsDialog(true, "Session expired. Please enter your credentials:");
                } else {
                    reauthInProgress.set(false);
                }
            });
            return;
        }

        new Thread(() -> {
            try {
                JSONObject resp = apiClient.login(
                        profile.serverUrl,
                        profile.username,
                        savedPass,
                        profile.getEffectiveFilterTopicOrName(),
                        profile.delegateIndex > 0 ? profile.delegateIndex : null
                );
                String newToken = resp.getString("token");
                JSONObject delegateObj = resp.getJSONObject("delegate");
                profile.token = newToken;
                profile.applyDelegateJson(delegateObj.toString(), resp.optString("hash", ""));
                session.updateProfile(profile);

                if (pendingRef != null) {
                    try {
                        apiClient.writeValue(profile.serverUrl, profile.token, pendingRef, pendingVal);
                    } catch (Exception ignored) {
                    }
                }

                runOnUiThread(() -> {
                    reauthInProgress.set(false);
                    if (!activityDestroyed) {
                        renderDelegate(delegateObj);
                        startSseStream();
                    }
                });
            } catch (Exception e) {
                if (isUnauthorizedError(e)) {
                    profile.token = "";
                    session.updateProfile(profile);
                    runOnUiThread(() -> {
                        if (!activityDestroyed) {
                            promptCredentialsDialog(
                                    true,
                                    "Saved credentials were rejected (" + e.getMessage() + "). Please enter new credentials:"
                            );
                        } else {
                            reauthInProgress.set(false);
                        }
                    });
                } else {
                    runOnUiThread(() -> {
                        reauthInProgress.set(false);
                        if (!activityDestroyed && txtStatusPill != null) {
                            txtStatusPill.setText("● Server unreachable");
                            txtStatusPill.setTextColor(Color.parseColor(DelegateTheme.DANGER));
                            Toast.makeText(
                                    this,
                                    e.getMessage() != null ? e.getMessage() : "Connection failed",
                                    Toast.LENGTH_SHORT
                            ).show();
                        }
                    });
                }
            }
        }).start();
    }

    private void promptCredentialsDialog(boolean closeOnCancel, String notice) {
        if (activityDestroyed || profile == null) {
            reauthInProgress.set(false);
            return;
        }

        ScrollView scroll = new ScrollView(this);
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(dp(20), dp(12), dp(20), dp(8));

        if (notice != null && !notice.isEmpty()) {
            TextView tvNotice = new TextView(this);
            tvNotice.setText(notice);
            tvNotice.setTextColor(Color.parseColor(closeOnCancel ? DelegateTheme.DANGER : DelegateTheme.TEXT_MUTED));
            tvNotice.setTextSize(13);
            layout.addView(tvNotice);
        }

        layout.addView(makeDialogLabel("Server Address (Path)"));
        EditText inpUrl = makeDialogInput("http://192.168.0.201:10011", InputType.TYPE_TEXT_VARIATION_URI);
        inpUrl.setText(profile.serverUrl);
        layout.addView(inpUrl);

        layout.addView(makeDialogLabel("Streamer Address (Optional, for STREAM nodes)"));
        EditText inpStreamerUrl = makeDialogInput("https://192.168.0.201:10443", InputType.TYPE_TEXT_VARIATION_URI);
        if (profile.streamerUrl != null) {
            inpStreamerUrl.setText(profile.streamerUrl);
        }
        layout.addView(inpStreamerUrl);

        layout.addView(makeDialogLabel("Delegate Name / MQTT Topic"));
        EditText inpDel = makeDialogInput("Full delegate name or topic", InputType.TYPE_CLASS_TEXT);
        String displayOrFilter = (profile.delegateName != null && !profile.delegateName.trim().isEmpty())
                ? profile.delegateName.trim()
                : profile.getEffectiveFilterTopicOrName();
        inpDel.setText(displayOrFilter);
        layout.addView(inpDel);

        layout.addView(makeDialogLabel("Username"));
        EditText inpUser = makeDialogInput("Delegate username", InputType.TYPE_CLASS_TEXT);
        inpUser.setText(profile.username);
        layout.addView(inpUser);

        layout.addView(makeDialogLabel("Password"));
        EditText inpPass = makeDialogInput("Password", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        if (!closeOnCancel && profile.password != null) {
            inpPass.setText(profile.password);
        }
        layout.addView(inpPass);

        CheckBox chkShowPass = new CheckBox(this);
        chkShowPass.setText("Show password");
        chkShowPass.setTextColor(Color.parseColor(DelegateTheme.TEXT_MAIN));
        chkShowPass.setTextSize(12.5f);
        chkShowPass.setOnCheckedChangeListener((btn, checked) -> {
            int sel = inpPass.getSelectionEnd();
            if (checked) {
                inpPass.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
            } else {
                inpPass.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
            }
            if (sel >= 0 && sel <= inpPass.getText().length()) {
                inpPass.setSelection(sel);
            }
        });
        LinearLayout.LayoutParams showLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        showLp.topMargin = dp(8);
        chkShowPass.setLayoutParams(showLp);
        layout.addView(chkShowPass);

        TextView txtErr = new TextView(this);
        txtErr.setTextColor(Color.parseColor(DelegateTheme.DANGER));
        txtErr.setTextSize(13);
        txtErr.setVisibility(View.GONE);
        LinearLayout.LayoutParams errLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        errLp.topMargin = dp(10);
        txtErr.setLayoutParams(errLp);
        layout.addView(txtErr);

        scroll.addView(layout);

        AlertDialog dlg = new AlertDialog.Builder(this)
                .setTitle("Delegate Credentials")
                .setView(scroll)
                .setCancelable(!closeOnCancel)
                .setPositiveButton("Sign In", null)
                .setNegativeButton(closeOnCancel ? "Back" : "Cancel", (d, w) -> {
                    reauthInProgress.set(false);
                    if (closeOnCancel) {
                        goToDelegates();
                    }
                })
                .create();

        dlg.setOnShowListener(d -> {
            DelegateDialogs.applyLightTheme(dlg, this);
            Button btnPos = dlg.getButton(AlertDialog.BUTTON_POSITIVE);
            Button btnNeg = dlg.getButton(AlertDialog.BUTTON_NEGATIVE);
            btnPos.setOnClickListener(v -> {
                String rawUrl = inpUrl.getText().toString().trim();
                String rawStreamerUrl = inpStreamerUrl.getText().toString().trim();
                String delFilter = inpDel.getText().toString().trim();
                String user = inpUser.getText().toString().trim();
                String pass = inpPass.getText().toString();

                if (rawUrl.isEmpty() || delFilter.isEmpty() || user.isEmpty() || pass.isEmpty()) {
                    txtErr.setText("All fields are required.");
                    txtErr.setVisibility(View.VISIBLE);
                    return;
                }

                String normalizedUrl = DelegateApiClient.normalizeBaseUrl(rawUrl);
                String normalizedStreamerUrl = rawStreamerUrl.isEmpty()
                        ? ""
                        : DelegateApiClient.normalizeStreamerUrl(rawStreamerUrl);
                final String finalStreamerUrl = normalizedStreamerUrl;
                DelegateSession.DelegateProfile preDup = session.findDuplicate(normalizedUrl, 0, delFilter, profile.id);
                if (preDup != null) {
                    txtErr.setText("This delegate is already saved under another card.");
                    txtErr.setVisibility(View.VISIBLE);
                    return;
                }

                txtErr.setVisibility(View.GONE);
                btnPos.setEnabled(false);
                btnNeg.setEnabled(false);
                btnPos.setText("Signing in...");

                new Thread(() -> {
                    try {
                        JSONObject resp = apiClient.login(normalizedUrl, user, pass, delFilter, null);
                        String newToken = resp.getString("token");
                        JSONObject delegateObj = resp.getJSONObject("delegate");
                        int resolvedIdx = delegateObj.optInt("index", 0);
                        String resolvedTopic = delegateObj.optString("topic", delFilter);

                        DelegateSession.DelegateProfile dupAfter = session.findDuplicate(
                                normalizedUrl, resolvedIdx, resolvedTopic, profile.id);
                        if (dupAfter != null) {
                            apiClient.logout(normalizedUrl, newToken);
                            runOnUiThread(() -> {
                                btnPos.setEnabled(true);
                                btnNeg.setEnabled(true);
                                btnPos.setText("Sign In");
                                txtErr.setText("Delegate \"" + dupAfter.getDisplayTitle() + "\" on " + normalizedUrl + " is already saved.");
                                txtErr.setVisibility(View.VISIBLE);
                            });
                            return;
                        }

                        String oldUrl = profile.serverUrl;
                        String oldToken = profile.token;
                        profile.serverUrl = normalizedUrl;
                        profile.streamerUrl = finalStreamerUrl;
                        profile.delegateTopicOrName = delFilter;
                        profile.username = user;
                        profile.password = pass;
                        profile.token = newToken;
                        profile.applyDelegateJson(delegateObj.toString(), resp.optString("hash", ""));
                        session.updateProfile(profile);

                        if (oldToken != null && !oldToken.isEmpty() && !oldToken.equals(newToken) && oldUrl != null && !oldUrl.isEmpty()) {
                            apiClient.logout(oldUrl, oldToken);
                        }

                        runOnUiThread(() -> {
                            reauthInProgress.set(false);
                            dlg.dismiss();
                            if (!activityDestroyed) {
                                if (profile.isStreamProfile()) {
                                    renderStandaloneStreamProfile();
                                } else {
                                    renderDelegate(delegateObj);
                                }
                                startSseStream();
                            }
                        });
                    } catch (Exception e) {
                        runOnUiThread(() -> {
                            btnPos.setEnabled(true);
                            btnNeg.setEnabled(true);
                            btnPos.setText("Sign In");
                            txtErr.setText(e.getMessage() != null ? e.getMessage() : "Login failed");
                            txtErr.setVisibility(View.VISIBLE);
                        });
                    }
                }).start();
            });
        });

        dlg.show();
    }

    private TextView makeDialogLabel(String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextColor(Color.parseColor(DelegateTheme.TEXT_MUTED));
        tv.setTextSize(12.5f);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(10);
        lp.bottomMargin = dp(4);
        tv.setLayoutParams(lp);
        return tv;
    }

    private EditText makeDialogInput(String hint, int inputType) {
        EditText et = new EditText(this);
        et.setHint(hint);
        et.setHintTextColor(Color.parseColor(DelegateTheme.TEXT_DIM));
        et.setTextColor(Color.parseColor(DelegateTheme.TEXT_MAIN));
        et.setTextSize(14);
        et.setInputType(inputType);
        et.setSingleLine(true);
        et.setPadding(dp(12), dp(10), dp(12), dp(10));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.parseColor(DelegateTheme.BG_INPUT));
        bg.setCornerRadius(dp(Math.round(DelegateTheme.BTN_RADIUS_DP)));
        bg.setStroke(dp(1), Color.parseColor(DelegateTheme.BORDER));
        et.setBackground(bg);
        return et;
    }

    private void goToDelegates() {
        apiClient.stopStream();
        finish();
    }

    private LinearLayout makeCardContainer() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(16), dp(14), dp(16), dp(14));
        DelegateTheme.styleSurface(
                card, DelegateTheme.BG_CARD, DelegateTheme.BORDER,
                DelegateTheme.CARD_RADIUS_DP, 1, 3f);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(12);
        card.setLayoutParams(lp);
        return card;
    }

    private ImageView makeKindIcon(int drawableRes, String bgColorHex) {
        ImageView iv = new ImageView(this);
        iv.setImageResource(drawableRes);
        iv.clearColorFilter();
        iv.setPadding(dp(8), dp(8), dp(8), dp(8));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.parseColor(bgColorHex));
        bg.setCornerRadius(dp(12));
        iv.setBackground(bg);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(42), dp(42));
        lp.rightMargin = dp(14);
        iv.setLayoutParams(lp);
        return iv;
    }

    private Button makeHeaderButton(String text, String bgHex, String textHex) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextColor(Color.parseColor(textHex));
        b.setTextSize(13);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.parseColor(bgHex));
        bg.setCornerRadius(dp(Math.round(DelegateTheme.BTN_RADIUS_DP)));
        bg.setStroke(dp(1), Color.parseColor(DelegateTheme.BORDER));
        b.setBackground(bg);
        return b;
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
