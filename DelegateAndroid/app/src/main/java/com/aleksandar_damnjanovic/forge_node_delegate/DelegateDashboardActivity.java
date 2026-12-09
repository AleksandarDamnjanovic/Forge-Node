package com.aleksandar_damnjanovic.forge_node_delegate;

import android.app.AlertDialog;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.InputFilter;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.SwitchCompat;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

public class DelegateDashboardActivity extends AppCompatActivity {

    public static final String EXTRA_PROFILE_ID = "profile_id";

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

    private interface ValueUpdater {
        void onValue(String val);
    }

    private final Map<String, TextView> sensorValueViews = new HashMap<>();
    private final Map<String, SwitchCompat> switchViews = new HashMap<>();
    private final Map<String, TextView> switchStateLabels = new HashMap<>();
    private final Map<String, TextView> controlCurrentViews = new HashMap<>();
    private final Map<String, ValueUpdater> roleUpdaters = new HashMap<>();
    private final Map<String, List<ValueUpdater>> companionUpdaters = new HashMap<>();
    private final Map<String, Boolean> suppressSwitchEvents = new HashMap<>();
    private final Map<String, String> effectiveUnits = new HashMap<>();
    private final Map<String, String> lastTelemetryValues = new HashMap<>();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        session = new DelegateSession(this);
        String profileId = getIntent() != null ? getIntent().getStringExtra(EXTRA_PROFILE_ID) : null;
        profile = session.getProfileById(profileId);
        if (profile == null) {
            goToDelegates();
            return;
        }

        buildUi();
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
        apiClient.stopStream();
    }

    private void buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.parseColor("#0D1117"));

        // Header
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(12), dp(14), dp(14), dp(14));
        header.setBackgroundColor(Color.parseColor("#161B22"));

        Button btnBack = makeHeaderButton("←", "#21262D", "#F0F6FC");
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
        txtTitle.setTextColor(Color.parseColor("#F0F6FC"));
        txtTitle.setTextSize(17.5f);
        txtTitle.setTypeface(Typeface.DEFAULT_BOLD);
        titleCol.addView(txtTitle);

        txtStatusPill = new TextView(this);
        txtStatusPill.setText("● Connecting...");
        txtStatusPill.setTextColor(Color.parseColor("#D29922"));
        txtStatusPill.setTextSize(12);
        titleCol.addView(txtStatusPill);

        header.addView(titleCol);

        Button btnPrefs = makeHeaderButton("⚙", "#21262D", "#C9D1D9");
        LinearLayout.LayoutParams prefsLp = new LinearLayout.LayoutParams(dp(38), dp(36));
        prefsLp.rightMargin = dp(6);
        btnPrefs.setLayoutParams(prefsLp);
        btnPrefs.setOnClickListener(v -> openPreferencesDialog());
        header.addView(btnPrefs);

        Button btnRefresh = makeHeaderButton("↻", "#21262D", "#C9D1D9");
        LinearLayout.LayoutParams refLp = new LinearLayout.LayoutParams(dp(38), dp(36));
        btnRefresh.setLayoutParams(refLp);
        btnRefresh.setOnClickListener(v -> refreshConfigAndRead());
        header.addView(btnRefresh);

        root.addView(header);

        View divider = new View(this);
        divider.setBackgroundColor(Color.parseColor("#30363D"));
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
                JSONObject resp = apiClient.getConfig(profile.serverUrl, profile.token);
                JSONObject delegate = resp.getJSONObject("delegate");
                profile.applyDelegateJson(delegate.toString());
                session.updateProfile(profile);
                runOnUiThread(() -> renderDelegate(delegate));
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
                JSONObject resp = apiClient.getConfig(profile.serverUrl, profile.token);
                JSONObject delegate = resp.getJSONObject("delegate");
                profile.applyDelegateJson(delegate.toString());
                session.updateProfile(profile);
                runOnUiThread(() -> renderDelegate(delegate));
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
                    txtStatusPill.setTextColor(Color.parseColor("#3FB950"));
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
                    txtStatusPill.setTextColor(Color.parseColor("#D29922"));
                });
            }

            @Override
            public void onDisconnected(String reason, boolean authError) {
                if (authError) {
                    handleSessionExpired(null, null);
                } else {
                    runOnUiThread(() -> {
                        txtStatusPill.setText("● Disconnected");
                        txtStatusPill.setTextColor(Color.parseColor("#F85149"));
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
        switchStateLabels.clear();
        controlCurrentViews.clear();
        roleUpdaters.clear();
        companionUpdaters.clear();
        suppressSwitchEvents.clear();
        effectiveUnits.clear();

        JSONArray items = delegate.optJSONArray("items");
        if (items == null || items.length() == 0) {
            TextView empty = new TextView(this);
            empty.setText("No controls or sensors are assigned to this delegate.");
            empty.setTextColor(Color.parseColor("#8B949E"));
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

        row.addView(makeKindIcon(R.drawable.ic_switch_node, "#1B2E4B"));

        LinearLayout textCol = new LinearLayout(this);
        textCol.setOrientation(LinearLayout.VERTICAL);
        textCol.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView tvLabel = new TextView(this);
        tvLabel.setText(label);
        tvLabel.setTextColor(Color.parseColor("#F0F6FC"));
        tvLabel.setTextSize(16);
        tvLabel.setTypeface(Typeface.DEFAULT_BOLD);
        textCol.addView(tvLabel);

        row.addView(textCol);

        TextView tvState = new TextView(this);
        tvState.setText("OFF");
        tvState.setTextColor(Color.parseColor("#8B949E"));
        tvState.setTextSize(12.5f);
        tvState.setTypeface(Typeface.DEFAULT_BOLD);
        LinearLayout.LayoutParams stateLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        stateLp.rightMargin = dp(8);
        tvState.setLayoutParams(stateLp);
        row.addView(tvState);
        switchStateLabels.put(ref, tvState);

        SwitchCompat sw = new SwitchCompat(this);
        sw.setEnabled(writable);
        sw.setOnCheckedChangeListener((btn, isChecked) -> {
            if (Boolean.TRUE.equals(suppressSwitchEvents.get(ref))) {
                return;
            }
            updateSwitchLabel(ref, isChecked);
            sendWrite(ref, isChecked ? "1" : "0");
        });
        row.addView(sw);
        switchViews.put(ref, sw);

        row.addView(makeEditItemButton(item));

        card.addView(row);
        return card;
    }

    private View buildSensorCard(JSONObject item) {
        String ref = item.optString("ref");
        String label = resolveEffectiveLabel(item);
        String nodeName = item.optString("targetNodeName", "");

        LinearLayout card = makeCardContainer();
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);

        row.addView(makeKindIcon(R.drawable.ic_sensor_node, "#173024"));

        LinearLayout textCol = new LinearLayout(this);
        textCol.setOrientation(LinearLayout.VERTICAL);
        textCol.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView tvLabel = new TextView(this);
        tvLabel.setText(label);
        tvLabel.setTextColor(Color.parseColor("#F0F6FC"));
        tvLabel.setTextSize(16);
        tvLabel.setTypeface(Typeface.DEFAULT_BOLD);
        textCol.addView(tvLabel);

        row.addView(textCol);

        TextView tvVal = new TextView(this);
        tvVal.setText("—");
        tvVal.setTextColor(Color.parseColor("#3FB950"));
        tvVal.setTextSize(16);
        tvVal.setTypeface(Typeface.DEFAULT_BOLD);
        tvVal.setPadding(dp(12), dp(6), dp(12), dp(6));
        GradientDrawable pillBg = new GradientDrawable();
        pillBg.setColor(Color.parseColor("#0D1117"));
        pillBg.setCornerRadius(dp(8));
        pillBg.setStroke(dp(1), Color.parseColor("#30363D"));
        tvVal.setBackground(pillBg);
        row.addView(tvVal);
        sensorValueViews.put(ref, tvVal);

        row.addView(makeEditItemButton(item));

        card.addView(row);
        return card;
    }

    private void styleOptionButton(Button btn, boolean active, int activeColor) {
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(8));
        if (active) {
            bg.setColor(activeColor);
            bg.setStroke(dp(1), activeColor);
            btn.setTextColor(Color.WHITE);
        } else {
            bg.setColor(Color.parseColor("#0D1117"));
            bg.setStroke(dp(1), Color.parseColor("#30363D"));
            btn.setTextColor(Color.parseColor("#C9D1D9"));
        }
        btn.setBackground(bg);
    }

    private View buildSwitchForceLegendCard(boolean includeForced) {
        LinearLayout card = makeCardContainer();
        card.setPadding(dp(12), dp(10), dp(12), dp(10));

        LinearLayout row1 = new LinearLayout(this);
        row1.setOrientation(LinearLayout.HORIZONTAL);
        row1.setGravity(Gravity.CENTER_VERTICAL);
        row1.addView(makeLegendItem("#8B949E", "#000000", includeForced ? "Program OFF" : "OFF"));
        row1.addView(makeLegendItem("#4ADE80", "#FFFFFF", includeForced ? "Program ON" : "ON"));
        card.addView(row1);

        if (includeForced) {
            LinearLayout row2 = new LinearLayout(this);
            row2.setOrientation(LinearLayout.HORIZONTAL);
            row2.setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout.LayoutParams r2Lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            r2Lp.topMargin = dp(6);
            row2.setLayoutParams(r2Lp);
            row2.addView(makeLegendItem("#FFFFFF", "#F97316", "Forced ON"));
            row2.addView(makeLegendItem("#30363D", "#F97316", "Forced OFF"));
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
        iv.setBackground(bg);
        LinearLayout.LayoutParams ivLp = new LinearLayout.LayoutParams(dp(22), dp(22));
        ivLp.rightMargin = dp(8);
        iv.setLayoutParams(ivLp);
        item.addView(iv);

        TextView tv = new TextView(this);
        tv.setText(label);
        tv.setTextColor(Color.parseColor("#8B949E"));
        tv.setTextSize(12);
        item.addView(tv);
        return item;
    }

    private void applySwitchButtonAppearance(ImageView btn, String bgHex, String iconHex) {
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.parseColor(bgHex));
        bg.setCornerRadius(dp(10));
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
        applySwitchButtonAppearance(btnPower, "#8B949E", "#000000");
        topRow.addView(btnPower);

        LinearLayout textCol = new LinearLayout(this);
        textCol.setOrientation(LinearLayout.VERTICAL);
        textCol.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView tvLabel = new TextView(this);
        tvLabel.setText(label);
        tvLabel.setTextColor(Color.parseColor("#F0F6FC"));
        tvLabel.setTextSize(16);
        tvLabel.setTypeface(Typeface.DEFAULT_BOLD);
        textCol.addView(tvLabel);
        topRow.addView(textCol);

        topRow.addView(makeEditItemButton(item));
        card.addView(topRow);

        final boolean[] isOnState = {false};
        ValueUpdater updater = val -> {
            String clean = val == null ? "" : val.trim();
            boolean on = "1".equals(clean) || "true".equalsIgnoreCase(clean) || "on".equalsIgnoreCase(clean);
            isOnState[0] = on;
            if (on) {
                applySwitchButtonAppearance(btnPower, "#4ADE80", "#FFFFFF");
            } else {
                applySwitchButtonAppearance(btnPower, "#8B949E", "#000000");
            }
        };
        roleUpdaters.put(ref, updater);
        updater.onValue(lastTelemetryValues.getOrDefault(ref, "0"));

        btnPower.setOnClickListener(v -> {
            String nextVal = isOnState[0] ? "0" : "1";
            lastTelemetryValues.put(ref, nextVal);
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
        applySwitchButtonAppearance(btnPower, "#8B949E", "#000000");
        topRow.addView(btnPower);

        LinearLayout textCol = new LinearLayout(this);
        textCol.setOrientation(LinearLayout.VERTICAL);
        textCol.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView tvLabel = new TextView(this);
        tvLabel.setText(label);
        tvLabel.setTextColor(Color.parseColor("#F0F6FC"));
        tvLabel.setTextSize(16);
        tvLabel.setTypeface(Typeface.DEFAULT_BOLD);
        textCol.addView(tvLabel);
        topRow.addView(textCol);

        topRow.addView(makeEditItemButton(item));
        card.addView(topRow);

        final boolean[] isForcedOn = {false};

        Runnable refreshVisual = () -> {
            String forceVal = lastTelemetryValues.getOrDefault(ref, "").trim();
            String progVal = companionRef.isEmpty() ? "" : lastTelemetryValues.getOrDefault(companionRef, "").trim();
            boolean progOn = "1".equals(progVal) || "true".equalsIgnoreCase(progVal) || "on".equalsIgnoreCase(progVal);

            if ("1".equals(forceVal)) {
                isForcedOn[0] = true;
                applySwitchButtonAppearance(btnPower, "#FFFFFF", "#F97316");
            } else if ("0".equals(forceVal)) {
                isForcedOn[0] = false;
                applySwitchButtonAppearance(btnPower, "#30363D", "#F97316");
            } else {
                isForcedOn[0] = false;
                if (progOn) {
                    applySwitchButtonAppearance(btnPower, "#4ADE80", "#FFFFFF");
                } else {
                    applySwitchButtonAppearance(btnPower, "#8B949E", "#000000");
                }
            }
        };

        ValueUpdater updater = val -> refreshVisual.run();
        roleUpdaters.put(ref, updater);
        if (!companionRef.isEmpty()) {
            companionUpdaters.computeIfAbsent(companionRef, k -> new ArrayList<>()).add(updater);
        }
        refreshVisual.run();

        btnPower.setOnClickListener(v -> {
            String nextVal = isForcedOn[0] ? "" : "1";
            lastTelemetryValues.put(ref, nextVal);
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
        if (!writable) {
            return buildSensorCard(item);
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

        if (!writable) {
            return buildSensorCard(item);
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

        LinearLayout card = makeCardContainer();

        LinearLayout topRow = new LinearLayout(this);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setGravity(Gravity.CENTER_VERTICAL);
        topRow.addView(makeKindIcon(R.drawable.ic_control_node, "#2B1E40"));

        LinearLayout textCol = new LinearLayout(this);
        textCol.setOrientation(LinearLayout.VERTICAL);
        textCol.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView tvLabel = new TextView(this);
        tvLabel.setText(label);
        tvLabel.setTextColor(Color.parseColor("#F0F6FC"));
        tvLabel.setTextSize(16.5f);
        tvLabel.setTypeface(Typeface.DEFAULT_BOLD);
        textCol.addView(tvLabel);

        String nodeName = item.optString("targetNodeName", "");
        if (!nodeName.isEmpty()) {
            TextView tvSub = new TextView(this);
            tvSub.setText(nodeName + "  ·  " + (subItems != null ? subItems.length() : 0) + " controls");
            tvSub.setTextColor(Color.parseColor("#8B949E"));
            tvSub.setTextSize(12);
            textCol.addView(tvSub);
        }
        topRow.addView(textCol);

        final List<String> forceRefs = new ArrayList<>();
        if (subItems != null) {
            for (int i = 0; i < subItems.length(); i++) {
                JSONObject sub = subItems.optJSONObject(i);
                if (sub == null) continue;
                String sr = sub.optString("role", "");
                if (sr.endsWith("_force")) {
                    forceRefs.add(sub.optString("ref"));
                }
            }
        }

        if (!forceRefs.isEmpty()) {
            Button btnRelAll = makeHeaderButton("Release All", "#21262D", "#C9D1D9");
            btnRelAll.setTextSize(11.5f);
            btnRelAll.setPadding(dp(10), 0, dp(10), 0);
            btnRelAll.setLayoutParams(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, dp(32)));
            btnRelAll.setOnClickListener(v -> {
                for (String fRef : forceRefs) {
                    lastTelemetryValues.put(fRef, "");
                    ValueUpdater up = roleUpdaters.get(fRef);
                    if (up != null) up.onValue("");
                    sendWrite(fRef, "");
                }
            });
            topRow.addView(btnRelAll);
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
                swBg.setStroke(dp(1), Color.parseColor("#30363D"));
                rgbSwatch.setBackground(swBg);
            };
            updateRgbSwatch.run();
        } else {
            updateRgbSwatch = null;
        }

        if (subItems != null) {
            for (int i = 0; i < subItems.length(); i++) {
                JSONObject sub = subItems.optJSONObject(i);
                if (sub == null) continue;

                View sep = new View(this);
                sep.setBackgroundColor(Color.parseColor("#30363D"));
                LinearLayout.LayoutParams sepLp = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, dp(1));
                sepLp.topMargin = dp(12);
                sepLp.bottomMargin = dp(10);
                sep.setLayoutParams(sepLp);
                card.addView(sep);

                View subView = buildEmbeddedSubItemView(sub, updateRgbSwatch);
                if (subView != null) {
                    card.addView(subView);
                }
            }
        }

        return card;
    }

    private int parseChannelByte(JSONObject item) {
        if (item == null) return 0;
        String ref = item.optString("ref");
        String compRef = item.optString("companionRef", "");
        String raw = lastTelemetryValues.getOrDefault(ref, "").trim();
        if (raw.isEmpty() && !compRef.isEmpty()) {
            raw = lastTelemetryValues.getOrDefault(compRef, "").trim();
        }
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
            topRow.addView(makeKindIcon(R.drawable.ic_control_node, "#2B1E40"));
        }

        LinearLayout textCol = new LinearLayout(this);
        textCol.setOrientation(LinearLayout.VERTICAL);
        textCol.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView tvLabel = new TextView(this);
        tvLabel.setText(label);
        tvLabel.setTextColor(Color.parseColor("#F0F6FC"));
        tvLabel.setTextSize(embedded ? 14.5f : 16f);
        tvLabel.setTypeface(Typeface.DEFAULT_BOLD);
        textCol.addView(tvLabel);
        topRow.addView(textCol);

        TextView tvCur = new TextView(this);
        tvCur.setText("—");
        tvCur.setTextColor(Color.parseColor("#A371F7"));
        tvCur.setTextSize(13.5f);
        tvCur.setTypeface(Typeface.DEFAULT_BOLD);
        topRow.addView(tvCur);

        CheckBox chkRelease = null;
        if (isForce) {
            chkRelease = new CheckBox(this);
            chkRelease.setText("Release");
            chkRelease.setTextColor(Color.parseColor("#C9D1D9"));
            chkRelease.setTextSize(12);
            chkRelease.setChecked(true);
            LinearLayout.LayoutParams chkLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            chkLp.leftMargin = dp(8);
            chkRelease.setLayoutParams(chkLp);
            topRow.addView(chkRelease);
        }

        if (!embedded) {
            topRow.addView(makeEditItemButton(item));
        }
        container.addView(topRow);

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

        boolean useSlider = optValues.size() > LIST_SLIDER_THRESHOLD;
        final CheckBox finalChkRelease = chkRelease;
        final boolean[] suppressRelease = {false};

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
            TextView tvMin = new TextView(this);
            tvMin.setText(optLabels.isEmpty() ? "" : optLabels.get(0));
            tvMin.setTextColor(Color.parseColor("#8B949E"));
            tvMin.setTextSize(11);
            tvMin.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            boundsRow.addView(tvMin);

            TextView tvMax = new TextView(this);
            tvMax.setText(optLabels.isEmpty() ? "" : optLabels.get(optLabels.size() - 1));
            tvMax.setTextColor(Color.parseColor("#8B949E"));
            tvMax.setTextSize(11);
            boundsRow.addView(tvMax);
            container.addView(boundsRow);

            final boolean[] suppressSeek = {false};
            Runnable refreshListVisual = () -> {
                String forceVal = lastTelemetryValues.getOrDefault(ref, "").trim();
                String progVal = companionRef.isEmpty() ? "" : lastTelemetryValues.getOrDefault(companionRef, "").trim();
                boolean isForcedVal = !forceVal.isEmpty();
                String activeVal = isForcedVal ? forceVal : progVal;

                if (finalChkRelease != null) {
                    suppressRelease[0] = true;
                    finalChkRelease.setChecked(!isForcedVal);
                    suppressRelease[0] = false;
                }

                Integer idx = valueToIndex.get(activeVal);
                if (idx != null) {
                    suppressSeek[0] = true;
                    seekBar.setProgress(idx);
                    suppressSeek[0] = false;
                }

                String displayLbl = valueToLabel.getOrDefault(activeVal, activeVal.isEmpty() ? "—" : activeVal);
                if (!isForcedVal && !activeVal.isEmpty() && !companionRef.isEmpty()) {
                    tvCur.setText("Auto: " + displayLbl);
                    tvCur.setTextColor(Color.parseColor("#4ADE80"));
                } else if (isForcedVal) {
                    tvCur.setText(displayLbl);
                    tvCur.setTextColor(Color.parseColor("#F97316"));
                } else {
                    tvCur.setText("—");
                    tvCur.setTextColor(Color.parseColor("#A371F7"));
                }
                if (onValueChanged != null) {
                    onValueChanged.run();
                }
            };

            ValueUpdater updater = val -> refreshListVisual.run();
            roleUpdaters.put(ref, updater);
            if (!companionRef.isEmpty()) {
                companionUpdaters.computeIfAbsent(companionRef, k -> new ArrayList<>()).add(updater);
            }
            refreshListVisual.run();

            seekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override
                public void onProgressChanged(SeekBar sb, int progress, boolean fromUser) {
                    if (suppressSeek[0] || !fromUser || progress < 0 || progress >= optValues.size()) return;
                    String chosenVal = optValues.get(progress);
                    lastTelemetryValues.put(ref, chosenVal);
                    tvCur.setText(optLabels.get(progress));
                    tvCur.setTextColor(Color.parseColor("#F97316"));
                    if (finalChkRelease != null) {
                        suppressRelease[0] = true;
                        finalChkRelease.setChecked(false);
                        suppressRelease[0] = false;
                    }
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
                        lastTelemetryValues.put(ref, chosenVal);
                        sendWrite(ref, chosenVal);
                    }
                }
            });

            if (chkRelease != null) {
                chkRelease.setOnCheckedChangeListener((btn, isChecked) -> {
                    if (suppressRelease[0]) return;
                    if (isChecked) {
                        lastTelemetryValues.put(ref, "");
                        refreshListVisual.run();
                        sendWrite(ref, "");
                    }
                });
            }
        } else {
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
                String forceVal = lastTelemetryValues.getOrDefault(ref, "").trim();
                String progVal = companionRef.isEmpty() ? "" : lastTelemetryValues.getOrDefault(companionRef, "").trim();
                boolean isForcedVal = !forceVal.isEmpty();
                String activeVal = isForcedVal ? forceVal : progVal;

                int activeColor = isForcedVal ? Color.parseColor("#F97316") : Color.parseColor("#8957E5");
                for (int i = 0; i < optButtons.size(); i++) {
                    boolean active = !activeVal.isEmpty() && activeVal.equals(optValues.get(i));
                    styleOptionButton(optButtons.get(i), active, activeColor);
                }
                if (finalChkRelease != null) {
                    suppressRelease[0] = true;
                    finalChkRelease.setChecked(!isForcedVal);
                    suppressRelease[0] = false;
                }
                String displayLbl = valueToLabel.getOrDefault(activeVal, activeVal.isEmpty() ? "—" : activeVal);
                if (!isForcedVal && !activeVal.isEmpty() && !companionRef.isEmpty()) {
                    tvCur.setText("Auto: " + displayLbl);
                    tvCur.setTextColor(Color.parseColor("#4ADE80"));
                } else if (isForcedVal) {
                    tvCur.setText(displayLbl);
                    tvCur.setTextColor(Color.parseColor("#F97316"));
                } else {
                    tvCur.setText("—");
                    tvCur.setTextColor(Color.parseColor("#A371F7"));
                }
                if (onValueChanged != null) {
                    onValueChanged.run();
                }
            };

            ValueUpdater updater = val -> refreshButtonsVisual.run();
            roleUpdaters.put(ref, updater);
            if (!companionRef.isEmpty()) {
                companionUpdaters.computeIfAbsent(companionRef, k -> new ArrayList<>()).add(updater);
            }
            refreshButtonsVisual.run();

            for (int i = 0; i < optButtons.size(); i++) {
                final String chosenVal = optValues.get(i);
                optButtons.get(i).setOnClickListener(v -> {
                    lastTelemetryValues.put(ref, chosenVal);
                    refreshButtonsVisual.run();
                    sendWrite(ref, chosenVal);
                });
            }
            if (chkRelease != null) {
                chkRelease.setOnCheckedChangeListener((btn, isChecked) -> {
                    if (suppressRelease[0]) return;
                    if (isChecked) {
                        lastTelemetryValues.put(ref, "");
                        refreshButtonsVisual.run();
                        sendWrite(ref, "");
                    }
                });
            }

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
            topRow.addView(makeKindIcon(R.drawable.ic_control_node, "#2B1E40"));
        }

        LinearLayout textCol = new LinearLayout(this);
        textCol.setOrientation(LinearLayout.VERTICAL);
        textCol.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView tvLabel = new TextView(this);
        tvLabel.setText(label);
        tvLabel.setTextColor(Color.parseColor("#F0F6FC"));
        tvLabel.setTextSize(embedded ? 14.5f : 16f);
        tvLabel.setTypeface(Typeface.DEFAULT_BOLD);
        textCol.addView(tvLabel);

        TextView tvHint = new TextView(this);
        tvHint.setText("Transmitter string (max " + TRIGGER_MAX_CHARS + " chars)");
        tvHint.setTextColor(Color.parseColor("#8B949E"));
        tvHint.setTextSize(11.5f);
        textCol.addView(tvHint);
        topRow.addView(textCol);

        TextView tvCur = new TextView(this);
        tvCur.setText("—");
        tvCur.setTextColor(Color.parseColor("#A371F7"));
        tvCur.setTextSize(13.5f);
        tvCur.setTypeface(Typeface.DEFAULT_BOLD);
        topRow.addView(tvCur);

        CheckBox chkRelease = null;
        final boolean[] suppressRelease = {false};
        if (isForceTrigger) {
            chkRelease = new CheckBox(this);
            chkRelease.setText("Release");
            chkRelease.setTextColor(Color.parseColor("#C9D1D9"));
            chkRelease.setTextSize(12);
            chkRelease.setChecked(true);
            LinearLayout.LayoutParams chkLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            chkLp.leftMargin = dp(8);
            chkRelease.setLayoutParams(chkLp);
            topRow.addView(chkRelease);
        }

        if (!embedded) {
            topRow.addView(makeEditItemButton(item));
        }
        container.addView(topRow);

        final CheckBox finalChk = chkRelease;
        Runnable refreshTrigVisual = () -> {
            String forceVal = lastTelemetryValues.getOrDefault(ref, "").trim();
            String progVal = companionRef.isEmpty() ? "" : lastTelemetryValues.getOrDefault(companionRef, "").trim();
            boolean isForcedVal = !forceVal.isEmpty();

            if (finalChk != null) {
                suppressRelease[0] = true;
                finalChk.setChecked(!isForcedVal);
                suppressRelease[0] = false;
            }
            if (isForcedVal) {
                tvCur.setText(forceVal);
                tvCur.setTextColor(Color.parseColor("#F97316"));
            } else if (!progVal.isEmpty()) {
                tvCur.setText("Auto: " + progVal);
                tvCur.setTextColor(Color.parseColor("#4ADE80"));
            } else {
                tvCur.setText("—");
                tvCur.setTextColor(Color.parseColor("#A371F7"));
            }
        };

        ValueUpdater updater = val -> refreshTrigVisual.run();
        roleUpdaters.put(ref, updater);
        if (!companionRef.isEmpty()) {
            companionUpdaters.computeIfAbsent(companionRef, k -> new ArrayList<>()).add(updater);
        }
        refreshTrigVisual.run();

        if (chkRelease != null) {
            chkRelease.setOnCheckedChangeListener((btn, isChecked) -> {
                if (suppressRelease[0]) return;
                if (isChecked) {
                    lastTelemetryValues.put(ref, "");
                    refreshTrigVisual.run();
                    sendWrite(ref, "");
                }
            });
        }

        LinearLayout inputRow = new LinearLayout(this);
        inputRow.setOrientation(LinearLayout.HORIZONTAL);
        inputRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams inRowLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        inRowLp.topMargin = dp(10);
        inputRow.setLayoutParams(inRowLp);

        EditText inp = new EditText(this);
        inp.setHint("Trigger value (max " + TRIGGER_MAX_CHARS + " chars)");
        inp.setHintTextColor(Color.parseColor("#6E7681"));
        inp.setTextColor(Color.parseColor("#F0F6FC"));
        inp.setTextSize(14);
        inp.setSingleLine(true);
        inp.setInputType(InputType.TYPE_CLASS_TEXT);
        inp.setFilters(new InputFilter[]{new InputFilter.LengthFilter(TRIGGER_MAX_CHARS)});
        inp.setPadding(dp(12), dp(10), dp(12), dp(10));
        GradientDrawable inpBg = new GradientDrawable();
        inpBg.setColor(Color.parseColor("#0D1117"));
        inpBg.setCornerRadius(dp(8));
        inpBg.setStroke(dp(1), Color.parseColor("#30363D"));
        inp.setBackground(inpBg);
        LinearLayout.LayoutParams inpLp = new LinearLayout.LayoutParams(0, dp(42), 1f);
        inpLp.rightMargin = dp(8);
        inp.setLayoutParams(inpLp);
        inputRow.addView(inp);

        Button btnSend = new Button(this);
        btnSend.setText("Send");
        btnSend.setAllCaps(false);
        btnSend.setTextColor(Color.WHITE);
        btnSend.setTypeface(Typeface.DEFAULT_BOLD);
        GradientDrawable btnBg = new GradientDrawable();
        btnBg.setColor(Color.parseColor("#8957E5"));
        btnBg.setCornerRadius(dp(8));
        btnSend.setBackground(btnBg);
        btnSend.setLayoutParams(new LinearLayout.LayoutParams(dp(76), dp(42)));
        btnSend.setOnClickListener(v -> {
            String raw = inp.getText().toString().trim();
            if (raw.contains(" ")) {
                Toast.makeText(this, "Trigger values cannot contain spaces.", Toast.LENGTH_SHORT).show();
                return;
            }
            if (!raw.isEmpty()) {
                lastTelemetryValues.put(ref, raw);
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
            topRow.addView(makeKindIcon(R.drawable.ic_control_node, "#2B1E40"));
        }

        LinearLayout textCol = new LinearLayout(this);
        textCol.setOrientation(LinearLayout.VERTICAL);
        textCol.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView tvLabel = new TextView(this);
        tvLabel.setText(label);
        tvLabel.setTextColor(Color.parseColor("#F0F6FC"));
        tvLabel.setTextSize(embedded ? 14.5f : 16f);
        tvLabel.setTypeface(Typeface.DEFAULT_BOLD);
        textCol.addView(tvLabel);
        topRow.addView(textCol);

        TextView tvCur = new TextView(this);
        tvCur.setText("—");
        tvCur.setTextColor(Color.parseColor("#A371F7"));
        tvCur.setTextSize(15);
        tvCur.setTypeface(Typeface.DEFAULT_BOLD);
        topRow.addView(tvCur);
        controlCurrentViews.put(ref, tvCur);

        CheckBox chkRelease = null;
        final boolean[] suppressRelease = {false};
        if (isForceTrigger) {
            chkRelease = new CheckBox(this);
            chkRelease.setText("Release");
            chkRelease.setTextColor(Color.parseColor("#C9D1D9"));
            chkRelease.setTextSize(12);
            chkRelease.setChecked(true);
            LinearLayout.LayoutParams chkLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            chkLp.leftMargin = dp(8);
            chkRelease.setLayoutParams(chkLp);
            topRow.addView(chkRelease);

            final CheckBox finalChk = chkRelease;
            roleUpdaters.put(ref, val -> {
                String clean = val == null ? "" : val.trim();
                suppressRelease[0] = true;
                finalChk.setChecked(clean.isEmpty());
                suppressRelease[0] = false;
                if (clean.isEmpty()) {
                    tvCur.setText("—");
                } else {
                    String u = effectiveUnits.getOrDefault(ref, "");
                    tvCur.setText(u.isEmpty() ? clean : (clean + " " + u));
                }
                tvCur.setTextColor(Color.parseColor("#A371F7"));
            });
            chkRelease.setOnCheckedChangeListener((btn, isChecked) -> {
                if (suppressRelease[0]) return;
                if (isChecked) {
                    sendWrite(ref, "");
                }
            });
        }

        if (!embedded) {
            topRow.addView(makeEditItemButton(item));
        }

        card.addView(topRow);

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
        inp.setHintTextColor(Color.parseColor("#6E7681"));
        inp.setTextColor(Color.parseColor("#F0F6FC"));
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
        inpBg.setColor(Color.parseColor("#0D1117"));
        inpBg.setCornerRadius(dp(8));
        inpBg.setStroke(dp(1), Color.parseColor("#30363D"));
        inp.setBackground(inpBg);
        LinearLayout.LayoutParams inpLp = new LinearLayout.LayoutParams(0, dp(42), 1f);
        inpLp.rightMargin = dp(8);
        inp.setLayoutParams(inpLp);
        inputRow.addView(inp);

        Button btnApply = new Button(this);
        btnApply.setText("Set");
        btnApply.setAllCaps(false);
        btnApply.setTextColor(Color.WHITE);
        btnApply.setTypeface(Typeface.DEFAULT_BOLD);
        GradientDrawable btnBg = new GradientDrawable();
        btnBg.setColor(Color.parseColor("#2F81F7"));
        btnBg.setCornerRadius(dp(8));
        btnApply.setBackground(btnBg);
        btnApply.setLayoutParams(new LinearLayout.LayoutParams(dp(76), dp(42)));
        btnApply.setOnClickListener(v -> {
            String val = inp.getText().toString().trim();
            if (!val.isEmpty()) {
                sendWrite(ref, val);
                inp.setText("");
            }
        });
        inputRow.addView(btnApply);

        card.addView(inputRow);
        return card;
    }

    private Button makeEditItemButton(JSONObject item) {
        Button b = new Button(this);
        b.setText("✎");
        b.setTextColor(Color.parseColor("#8B949E"));
        b.setTextSize(14);
        b.setBackgroundColor(Color.TRANSPARENT);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(34), dp(34));
        lp.leftMargin = dp(6);
        b.setLayoutParams(lp);
        b.setPadding(0, 0, 0, 0);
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
        tvDefaults.setTextColor(Color.parseColor("#8B949E"));
        layout.addView(tvDefaults);

        CheckBox chkDefaults = new CheckBox(this);
        chkDefaults.setText("Use script defaults");
        chkDefaults.setChecked(ov.useDefaults);
        LinearLayout.LayoutParams chkLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        chkLp.topMargin = dp(10);
        chkLp.bottomMargin = dp(8);
        chkDefaults.setLayoutParams(chkLp);
        layout.addView(chkDefaults);

        EditText inpLabel = new EditText(this);
        inpLabel.setHint("Custom name");
        inpLabel.setText(ov.useDefaults ? serverLabel : (ov.customLabel.isEmpty() ? serverLabel : ov.customLabel));
        inpLabel.setEnabled(!ov.useDefaults);
        layout.addView(inpLabel);

        EditText inpUnit = new EditText(this);
        inpUnit.setHint("Custom unit (e.g. °C, %)");
        inpUnit.setText(ov.useDefaults ? serverUnit : ov.customUnit);
        inpUnit.setEnabled(!ov.useDefaults);
        layout.addView(inpUnit);

        chkDefaults.setOnCheckedChangeListener((btn, checked) -> {
            inpLabel.setEnabled(!checked);
            inpUnit.setEnabled(!checked);
        });

        new AlertDialog.Builder(this)
                .setTitle("Customize Display")
                .setView(layout)
                .setPositiveButton("Save", (dlg, which) -> {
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
                .setNeutralButton("Reset to Default", (dlg, which) -> {
                    session.saveItemOverride(profile.serverUrl, currentDelegateIndex, ref, true, "", "");
                    if (currentDelegateObj != null) {
                        renderDelegate(currentDelegateObj);
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void openPreferencesDialog() {
        String[] options = new String[]{
                "Change delegate icon",
                "Change delegate credentials",
                "Reset all custom labels & units to script defaults",
                "Clean up customizations for removed script items"
        };
        new AlertDialog.Builder(this)
                .setTitle("Delegate Preferences")
                .setItems(options, (dlg, which) -> {
                    if (which == 0) {
                        DelegateIcons.showIconPickerDialog(this, profile.iconKey, chosenKey -> {
                            profile.iconKey = chosenKey;
                            session.updateProfile(profile);
                            if (headerIcon != null) {
                                DelegateIcons.applyIcon(headerIcon, chosenKey, 38);
                            }
                            Toast.makeText(this, "Delegate icon updated", Toast.LENGTH_SHORT).show();
                        });
                    } else if (which == 1) {
                        promptCredentialsDialog(false, "Update server, delegate name, or credentials:");
                    } else if (which == 2) {
                        session.clearAllOverrides(profile.serverUrl, currentDelegateIndex);
                        if (currentDelegateObj != null) {
                            renderDelegate(currentDelegateObj);
                        }
                        Toast.makeText(this, "Reset to script defaults", Toast.LENGTH_SHORT).show();
                    } else if (which == 3) {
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
                })
                .setNegativeButton("Close", null)
                .show();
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

            SwitchCompat sw = switchViews.get(ref);
            if (sw != null) {
                boolean isOn = "1".equals(val) || "true".equalsIgnoreCase(val) || "on".equalsIgnoreCase(val);
                suppressSwitchEvents.put(ref, true);
                sw.setChecked(isOn);
                suppressSwitchEvents.put(ref, false);
                updateSwitchLabel(ref, isOn);
            }
        }
    }

    private void updateSwitchLabel(String ref, boolean isOn) {
        TextView tv = switchStateLabels.get(ref);
        if (tv != null) {
            tv.setText(isOn ? "ON" : "OFF");
            tv.setTextColor(Color.parseColor(isOn ? "#3FB950" : "#8B949E"));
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
                txtStatusPill.setTextColor(Color.parseColor("#D29922"));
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
                profile.applyDelegateJson(delegateObj.toString());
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
                            txtStatusPill.setTextColor(Color.parseColor("#F85149"));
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
            tvNotice.setTextColor(closeOnCancel ? Color.parseColor("#F85149") : Color.parseColor("#8B949E"));
            tvNotice.setTextSize(13);
            layout.addView(tvNotice);
        }

        layout.addView(makeDialogLabel("Server Address (Path)"));
        EditText inpUrl = makeDialogInput("http://192.168.0.201:10011", InputType.TYPE_TEXT_VARIATION_URI);
        inpUrl.setText(profile.serverUrl);
        layout.addView(inpUrl);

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
        chkShowPass.setTextColor(Color.parseColor("#C9D1D9"));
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
        txtErr.setTextColor(Color.parseColor("#F85149"));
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
            Button btnPos = dlg.getButton(AlertDialog.BUTTON_POSITIVE);
            Button btnNeg = dlg.getButton(AlertDialog.BUTTON_NEGATIVE);
            btnPos.setOnClickListener(v -> {
                String rawUrl = inpUrl.getText().toString().trim();
                String delFilter = inpDel.getText().toString().trim();
                String user = inpUser.getText().toString().trim();
                String pass = inpPass.getText().toString();

                if (rawUrl.isEmpty() || delFilter.isEmpty() || user.isEmpty() || pass.isEmpty()) {
                    txtErr.setText("All fields are required.");
                    txtErr.setVisibility(View.VISIBLE);
                    return;
                }

                String normalizedUrl = DelegateApiClient.normalizeBaseUrl(rawUrl);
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
                        profile.delegateTopicOrName = delFilter;
                        profile.username = user;
                        profile.password = pass;
                        profile.token = newToken;
                        profile.applyDelegateJson(delegateObj.toString());
                        session.updateProfile(profile);

                        if (oldToken != null && !oldToken.isEmpty() && !oldToken.equals(newToken) && oldUrl != null && !oldUrl.isEmpty()) {
                            apiClient.logout(oldUrl, oldToken);
                        }

                        runOnUiThread(() -> {
                            reauthInProgress.set(false);
                            dlg.dismiss();
                            if (!activityDestroyed) {
                                renderDelegate(delegateObj);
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
        tv.setTextColor(Color.parseColor("#8B949E"));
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
        et.setHintTextColor(Color.parseColor("#6E7681"));
        et.setTextColor(Color.parseColor("#F0F6FC"));
        et.setTextSize(14);
        et.setInputType(inputType);
        et.setSingleLine(true);
        et.setPadding(dp(12), dp(10), dp(12), dp(10));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.parseColor("#0D1117"));
        bg.setCornerRadius(dp(8));
        bg.setStroke(dp(1), Color.parseColor("#30363D"));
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
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.parseColor("#161B22"));
        bg.setCornerRadius(dp(14));
        bg.setStroke(dp(1), Color.parseColor("#30363D"));
        card.setBackground(bg);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(12);
        card.setLayoutParams(lp);
        return card;
    }

    private ImageView makeKindIcon(int drawableRes, String bgColorHex) {
        ImageView iv = new ImageView(this);
        iv.setImageResource(drawableRes);
        iv.setPadding(dp(9), dp(9), dp(9), dp(9));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.parseColor(bgColorHex));
        bg.setCornerRadius(dp(10));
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
        bg.setCornerRadius(dp(8));
        bg.setStroke(dp(1), Color.parseColor("#30363D"));
        b.setBackground(bg);
        return b;
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
