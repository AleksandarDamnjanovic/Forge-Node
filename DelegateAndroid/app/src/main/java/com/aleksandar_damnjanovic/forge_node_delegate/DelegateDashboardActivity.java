package com.aleksandar_damnjanovic.forge_node_delegate;

import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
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

public class DelegateDashboardActivity extends AppCompatActivity {

    private DelegateSession session;
    private final DelegateApiClient apiClient = new DelegateApiClient();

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
        if (!session.isLoggedIn()) {
            goToLogin();
            return;
        }

        buildUi();
        renderCachedDelegate();
        refreshConfigAndStartStream();
    }

    @Override
    protected void onDestroy() {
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
        header.setPadding(dp(16), dp(14), dp(16), dp(14));
        header.setBackgroundColor(Color.parseColor("#161B22"));

        ImageView icon = new ImageView(this);
        icon.setImageResource(R.drawable.ic_delegate);
        LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(dp(40), dp(40));
        iconLp.rightMargin = dp(12);
        icon.setLayoutParams(iconLp);
        header.addView(icon);

        LinearLayout titleCol = new LinearLayout(this);
        titleCol.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams titleColLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        titleCol.setLayoutParams(titleColLp);

        txtTitle = new TextView(this);
        txtTitle.setText("FN Delegate");
        txtTitle.setTextColor(Color.parseColor("#F0F6FC"));
        txtTitle.setTextSize(18);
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
        refLp.rightMargin = dp(6);
        btnRefresh.setLayoutParams(refLp);
        btnRefresh.setOnClickListener(v -> refreshConfigAndRead());
        header.addView(btnRefresh);

        Button btnLogout = makeHeaderButton("Sign Out", "#21262D", "#F85149");
        btnLogout.setPadding(dp(12), 0, dp(12), 0);
        LinearLayout.LayoutParams outLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, dp(36));
        btnLogout.setLayoutParams(outLp);
        btnLogout.setOnClickListener(v -> signOut());
        header.addView(btnLogout);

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
        String cached = session.getDelegateJson();
        if (cached != null && !cached.isEmpty()) {
            try {
                renderDelegate(new JSONObject(cached));
            } catch (Exception ignored) {
            }
        }
    }

    private void refreshConfigAndStartStream() {
        new Thread(() -> {
            try {
                JSONObject resp = apiClient.getConfig(session.getServerUrl(), session.getToken());
                JSONObject delegate = resp.getJSONObject("delegate");
                session.updateDelegateJson(delegate.toString());
                runOnUiThread(() -> renderDelegate(delegate));
            } catch (Exception e) {
                if (e.getMessage() != null && e.getMessage().contains("401")) {
                    runOnUiThread(this::signOut);
                    return;
                }
            }
            startSseStream();
        }).start();
    }

    private void refreshConfigAndRead() {
        new Thread(() -> {
            try {
                JSONObject resp = apiClient.getConfig(session.getServerUrl(), session.getToken());
                JSONObject delegate = resp.getJSONObject("delegate");
                session.updateDelegateJson(delegate.toString());
                runOnUiThread(() -> renderDelegate(delegate));
                apiClient.requestRead(session.getServerUrl(), session.getToken());
            } catch (Exception e) {
                runOnUiThread(() -> Toast.makeText(this, "Refresh failed: " + e.getMessage(), Toast.LENGTH_SHORT).show());
            }
        }).start();
    }

    private void startSseStream() {
        apiClient.startStream(session.getServerUrl(), session.getToken(), new DelegateApiClient.StreamListener() {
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
            public void onDisconnected(String reason) {
                runOnUiThread(() -> {
                    Toast.makeText(DelegateDashboardActivity.this, reason, Toast.LENGTH_SHORT).show();
                    signOut();
                });
            }
        });
    }

    private void renderDelegate(JSONObject delegate) {
        this.currentDelegateObj = delegate;
        this.currentDelegateIndex = delegate.optInt("index", 0);
        String name = delegate.optString("name", "FN Delegate");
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
            }
        }
        if (hasSwitchForce || hasFun) {
            cardsContainer.addView(buildSwitchForceLegendCard(hasSwitchForce));
        }

        for (int i = 0; i < items.length(); i++) {
            JSONObject item = items.optJSONObject(i);
            if (item == null) continue;
            String ref = item.optString("ref");
            effectiveUnits.put(ref, resolveEffectiveUnit(item));

            String kind = item.optString("kind", "sensor");
            String role = item.optString("role", "");
            boolean writable = item.optBoolean("writable", false);

            if (!writable) {
                cardsContainer.addView(buildSensorCard(item));
            } else if ("switch_force".equals(role)) {
                cardsContainer.addView(buildSwitchForceCard(item));
            } else if ("fun".equals(role)) {
                cardsContainer.addView(buildFunCard(item));
            } else if (("list".equals(role) || "list_force".equals(role))
                    && item.optJSONArray("options") != null
                    && item.optJSONArray("options").length() > 0) {
                cardsContainer.addView(buildListCard(item, "list_force".equals(role)));
            } else if ("switch".equals(role) || ("switch".equals(kind) && role.isEmpty())) {
                cardsContainer.addView(buildSwitchCard(item));
            } else {
                cardsContainer.addView(buildControlCard(item, role));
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
        DelegateSession.ItemOverride ov = session.getItemOverride(currentDelegateIndex, ref);
        if (!ov.useDefaults && !ov.customLabel.isEmpty()) {
            return ov.customLabel;
        }
        return serverLabel;
    }

    private String resolveEffectiveUnit(JSONObject item) {
        String ref = item.optString("ref");
        String serverUnit = item.optString("unit", "");
        DelegateSession.ItemOverride ov = session.getItemOverride(currentDelegateIndex, ref);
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

    private View buildListCard(JSONObject item, boolean isForce) {
        String ref = item.optString("ref");
        String label = resolveEffectiveLabel(item);
        JSONArray options = item.optJSONArray("options");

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
        tvLabel.setTextSize(16);
        tvLabel.setTypeface(Typeface.DEFAULT_BOLD);
        textCol.addView(tvLabel);
        topRow.addView(textCol);

        TextView tvCur = new TextView(this);
        tvCur.setText("—");
        tvCur.setTextColor(Color.parseColor("#A371F7"));
        tvCur.setTextSize(14);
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

        topRow.addView(makeEditItemButton(item));
        card.addView(topRow);

        android.widget.HorizontalScrollView hsv = new android.widget.HorizontalScrollView(this);
        hsv.setHorizontalScrollBarEnabled(false);
        LinearLayout.LayoutParams hsvLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        hsvLp.topMargin = dp(12);
        hsv.setLayoutParams(hsvLp);

        LinearLayout btnRow = new LinearLayout(this);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        hsv.addView(btnRow);

        List<Button> optButtons = new ArrayList<>();
        List<String> optValues = new ArrayList<>();
        Map<String, String> valueToLabel = new HashMap<>();

        if (options != null) {
            for (int i = 0; i < options.length(); i++) {
                JSONObject opt = options.optJSONObject(i);
                if (opt == null) continue;
                String optVal = opt.optString("value", String.valueOf(i));
                String optLbl = opt.optString("label", optVal);
                valueToLabel.put(optVal, optLbl);

                Button b = new Button(this);
                b.setText(optLbl);
                b.setAllCaps(false);
                b.setTextSize(13);
                b.setTypeface(Typeface.DEFAULT_BOLD);
                b.setPadding(dp(14), 0, dp(14), 0);
                LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT, dp(38));
                bLp.rightMargin = dp(6);
                b.setLayoutParams(bLp);
                optButtons.add(b);
                optValues.add(optVal);
                btnRow.addView(b);
            }
        }

        final CheckBox finalChkRelease = chkRelease;
        final boolean[] suppressRelease = {false};
        ValueUpdater updater = val -> {
            String clean = val == null ? "" : val.trim();
            for (int i = 0; i < optButtons.size(); i++) {
                boolean active = clean.equals(optValues.get(i));
                styleOptionButton(optButtons.get(i), active, Color.parseColor("#8957E5"));
            }
            if (finalChkRelease != null) {
                suppressRelease[0] = true;
                finalChkRelease.setChecked(clean.isEmpty());
                suppressRelease[0] = false;
            }
            tvCur.setText(valueToLabel.getOrDefault(clean, clean.isEmpty() ? "—" : clean));
            tvCur.setTextColor(Color.parseColor("#A371F7"));
        };
        updater.onValue("");
        roleUpdaters.put(ref, updater);

        for (int i = 0; i < optButtons.size(); i++) {
            final String chosenVal = optValues.get(i);
            optButtons.get(i).setOnClickListener(v -> {
                updater.onValue(chosenVal);
                sendWrite(ref, chosenVal);
            });
        }
        if (chkRelease != null) {
            chkRelease.setOnCheckedChangeListener((btn, isChecked) -> {
                if (suppressRelease[0]) return;
                if (isChecked) {
                    updater.onValue("");
                    sendWrite(ref, "");
                }
            });
        }

        card.addView(hsv);
        return card;
    }

    private View buildControlCard(JSONObject item, String role) {
        String ref = item.optString("ref");
        String label = resolveEffectiveLabel(item);
        String dataType = item.optString("dataType", "string");
        boolean isForceTrigger = "trigger_force".equals(role);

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
        tvLabel.setTextSize(16);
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

        topRow.addView(makeEditItemButton(item));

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
        DelegateSession.ItemOverride ov = session.getItemOverride(currentDelegateIndex, ref);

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
                    session.saveItemOverride(currentDelegateIndex, ref, true, "", "");
                    if (currentDelegateObj != null) {
                        renderDelegate(currentDelegateObj);
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void openPreferencesDialog() {
        String[] options = new String[]{
                "Reset all custom labels & units to script defaults",
                "Clean up customizations for removed script items"
        };
        new AlertDialog.Builder(this)
                .setTitle("Delegate Display Preferences")
                .setItems(options, (dlg, which) -> {
                    if (which == 0) {
                        session.clearAllOverrides(currentDelegateIndex);
                        if (currentDelegateObj != null) {
                            renderDelegate(currentDelegateObj);
                        }
                        Toast.makeText(this, "Reset to script defaults", Toast.LENGTH_SHORT).show();
                    } else if (which == 1) {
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
                        session.pruneStaleOverrides(currentDelegateIndex, activeRefs);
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
                apiClient.writeValue(session.getServerUrl(), session.getToken(), ref, value);
            } catch (Exception e) {
                runOnUiThread(() -> Toast.makeText(
                        this,
                        e.getMessage() != null ? e.getMessage() : "Command failed",
                        Toast.LENGTH_SHORT
                ).show());
            }
        }).start();
    }

    private void signOut() {
        apiClient.stopStream();
        String url = session.getServerUrl();
        String token = session.getToken();
        session.clearAuth();
        new Thread(() -> apiClient.logout(url, token)).start();
        goToLogin();
    }

    private void goToLogin() {
        startActivity(new Intent(this, LoginActivity.class));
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
