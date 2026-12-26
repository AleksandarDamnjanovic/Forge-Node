package com.aleksandar_damnjanovic.forge_node_delegate;

import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import org.json.JSONObject;

/**
 * Tactile Forge Node Numerical Numpad screen for DelegateAndroid.
 * Unlocks PIN-protected Phase routines, Delegates, 2D Visuals, and User Dashboards.
 */
public class DelegateNumpadActivity extends AppCompatActivity {

    public static final String EXTRA_PROFILE_ID = "profile_id";
    public static final String EXTRA_INLINE_PROFILE_JSON = "inline_profile_json";

    private DelegateSession session;
    private DelegateSession.DelegateProfile profile;
    private final DelegateApiClient apiClient = new DelegateApiClient();
    private volatile boolean activityDestroyed = false;
    private volatile boolean unlocking = false;

    private final StringBuilder pinBuffer = new StringBuilder();
    private TextView txtPinDisplay;
    private TextView txtFeedback;
    private TextView txtHeaderSub;
    private Button btnUnlock;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        session = new DelegateSession(this);
        DelegateTheme.applyLightSystemBars(this);

        String profileId = getIntent() != null ? getIntent().getStringExtra(EXTRA_PROFILE_ID) : null;
        profile = session.getProfileById(profileId);
        if (profile == null && getIntent() != null) {
            profile = DelegateSession.parseInlineProfile(getIntent().getStringExtra(EXTRA_INLINE_PROFILE_JSON));
        }
        if (profile == null || !profile.isNumpadProfile()) {
            Toast.makeText(this, "Numpad configuration not found", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        buildUi();
        refreshMetadataAsync();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (txtPinDisplay != null && !unlocking) {
            pinBuffer.setLength(0);
            updatePinDisplay();
        }
    }

    @Override
    protected void onDestroy() {
        activityDestroyed = true;
        super.onDestroy();
    }

    private void buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.parseColor(DelegateTheme.BG_APP));

        // Top Bar
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(12), dp(12), dp(12), dp(12));
        header.setBackgroundColor(Color.parseColor(DelegateTheme.BG_PANEL));

        ImageView btnBack = DelegateTheme.makePapirusIconButton(
                this, R.drawable.ic_papirus_back, "Back",
                DelegateTheme.BG_HOVER, DelegateTheme.BORDER, 38, 38, 8);
        LinearLayout.LayoutParams backLp = new LinearLayout.LayoutParams(dp(38), dp(38));
        backLp.rightMargin = dp(10);
        btnBack.setLayoutParams(backLp);
        btnBack.setOnClickListener(v -> finish());
        header.addView(btnBack);

        ImageView badge = DelegateIcons.createBadgeView(this, profile.iconKey, 38);
        LinearLayout.LayoutParams badgeLp = new LinearLayout.LayoutParams(dp(38), dp(38));
        badgeLp.rightMargin = dp(10);
        badge.setLayoutParams(badgeLp);
        header.addView(badge);

        LinearLayout titleCol = new LinearLayout(this);
        titleCol.setOrientation(LinearLayout.VERTICAL);
        titleCol.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView txtTitle = new TextView(this);
        txtTitle.setText(profile.getDisplayTitle());
        txtTitle.setTextColor(Color.parseColor(DelegateTheme.TEXT_MAIN));
        txtTitle.setTextSize(17f);
        txtTitle.setTypeface(Typeface.DEFAULT_BOLD);
        txtTitle.setSingleLine(true);
        titleCol.addView(txtTitle);

        txtHeaderSub = new TextView(this);
        txtHeaderSub.setText(buildSubtitleText());
        txtHeaderSub.setTextColor(Color.parseColor(DelegateTheme.TEXT_MUTED));
        txtHeaderSub.setTextSize(12f);
        txtHeaderSub.setSingleLine(true);
        titleCol.addView(txtHeaderSub);

        header.addView(titleCol);
        root.addView(header);

        View divider = new View(this);
        divider.setBackgroundColor(Color.parseColor(DelegateTheme.BORDER));
        divider.setLayoutParams(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(1)));
        root.addView(divider);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout centerWrap = new LinearLayout(this);
        centerWrap.setOrientation(LinearLayout.VERTICAL);
        centerWrap.setGravity(Gravity.CENTER);
        centerWrap.setPadding(dp(18), dp(18), dp(18), dp(24));

        LinearLayout padCard = new LinearLayout(this);
        padCard.setOrientation(LinearLayout.VERTICAL);
        padCard.setPadding(dp(18), dp(18), dp(18), dp(18));
        DelegateTheme.styleSurface(padCard, DelegateTheme.BG_CARD, DelegateTheme.BORDER,
                DelegateTheme.CARD_RADIUS_DP, 1, 3f);
        LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(
                dp(360), LinearLayout.LayoutParams.WRAP_CONTENT);
        int maxCardW = getResources().getDisplayMetrics().widthPixels - dp(32);
        if (maxCardW > 0 && maxCardW < cardLp.width) {
            cardLp.width = LinearLayout.LayoutParams.MATCH_PARENT;
        }
        padCard.setLayoutParams(cardLp);

        TextView lblPrompt = new TextView(this);
        lblPrompt.setText("Enter Numerical Password");
        lblPrompt.setTextColor(Color.parseColor(DelegateTheme.TEXT_MUTED));
        lblPrompt.setTextSize(12.5f);
        lblPrompt.setTypeface(Typeface.DEFAULT_BOLD);
        lblPrompt.setGravity(Gravity.CENTER);
        padCard.addView(lblPrompt);

        txtPinDisplay = new TextView(this);
        txtPinDisplay.setGravity(Gravity.CENTER);
        txtPinDisplay.setTextSize(22f);
        txtPinDisplay.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        txtPinDisplay.setPadding(dp(12), dp(10), dp(12), dp(10));
        DelegateTheme.styleSurface(txtPinDisplay, DelegateTheme.BG_INPUT, DelegateTheme.BORDER, 10f, 1, 0f);
        LinearLayout.LayoutParams pinLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(54));
        pinLp.topMargin = dp(8);
        pinLp.bottomMargin = dp(10);
        txtPinDisplay.setLayoutParams(pinLp);
        padCard.addView(txtPinDisplay);

        txtFeedback = new TextView(this);
        txtFeedback.setVisibility(View.GONE);
        txtFeedback.setTextSize(13f);
        txtFeedback.setTypeface(Typeface.DEFAULT_BOLD);
        txtFeedback.setGravity(Gravity.CENTER);
        txtFeedback.setPadding(dp(10), dp(8), dp(10), dp(8));
        LinearLayout.LayoutParams fbLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        fbLp.bottomMargin = dp(10);
        txtFeedback.setLayoutParams(fbLp);
        padCard.addView(txtFeedback);

        // 3x4 keypad grid
        String[][] rows = {
                {"1", "2", "3"},
                {"4", "5", "6"},
                {"7", "8", "9"},
                {"C", "0", "⌫"}
        };
        for (String[] rowKeys : rows) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            rowLp.bottomMargin = dp(8);
            row.setLayoutParams(rowLp);

            for (int c = 0; c < rowKeys.length; c++) {
                final String key = rowKeys[c];
                Button keyBtn = new Button(this);
                keyBtn.setText(key);
                keyBtn.setAllCaps(false);
                boolean isAction = "C".equals(key) || "⌫".equals(key);
                keyBtn.setTextSize(isAction ? 15f : 19f);
                keyBtn.setTypeface(Typeface.DEFAULT_BOLD);
                keyBtn.setTextColor(Color.parseColor(isAction ? DelegateTheme.TEXT_MUTED : DelegateTheme.TEXT_MAIN));

                GradientDrawable bg = new GradientDrawable();
                bg.setColor(Color.parseColor(isAction ? DelegateTheme.BG_CARD_ALT : DelegateTheme.BG_INPUT));
                bg.setCornerRadius(dp(10));
                bg.setStroke(dp(1), Color.parseColor(DelegateTheme.BORDER));
                keyBtn.setBackground(bg);

                LinearLayout.LayoutParams klp = new LinearLayout.LayoutParams(0, dp(52), 1f);
                if (c < rowKeys.length - 1) klp.rightMargin = dp(8);
                keyBtn.setLayoutParams(klp);

                keyBtn.setOnClickListener(v -> {
                    v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                    txtFeedback.setVisibility(View.GONE);
                    if ("C".equals(key)) {
                        pinBuffer.setLength(0);
                    } else if ("⌫".equals(key)) {
                        if (pinBuffer.length() > 0) {
                            pinBuffer.deleteCharAt(pinBuffer.length() - 1);
                        }
                    } else if (pinBuffer.length() < 24) {
                        pinBuffer.append(key);
                    }
                    updatePinDisplay();
                });
                row.addView(keyBtn);
            }
            padCard.addView(row);
        }

        btnUnlock = new Button(this);
        btnUnlock.setText("🔓  Unlock");
        btnUnlock.setAllCaps(false);
        btnUnlock.setTextColor(Color.WHITE);
        btnUnlock.setTextSize(15f);
        btnUnlock.setTypeface(Typeface.DEFAULT_BOLD);
        GradientDrawable uBg = new GradientDrawable();
        uBg.setColor(Color.parseColor(DelegateTheme.PRIMARY));
        uBg.setCornerRadius(dp(10));
        btnUnlock.setBackground(uBg);
        LinearLayout.LayoutParams ulp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(48));
        ulp.topMargin = dp(4);
        btnUnlock.setLayoutParams(ulp);
        btnUnlock.setOnClickListener(v -> attemptUnlock());
        padCard.addView(btnUnlock);

        centerWrap.addView(padCard);
        scroll.addView(centerWrap);
        root.addView(scroll);

        updatePinDisplay();
        setContentView(root);
    }

    private String buildSubtitleText() {
        String type = profile.numpadTargetType == null ? "" : profile.numpadTargetType.trim().toUpperCase(java.util.Locale.ROOT);
        String target = profile.numpadTargetLabel == null ? "" : profile.numpadTargetLabel.trim();
        if (!type.isEmpty() && !target.isEmpty()) {
            return type + " · " + target;
        }
        if (!target.isEmpty()) return target;
        return profile.serverUrl == null ? "" : profile.serverUrl;
    }

    private void updatePinDisplay() {
        if (txtPinDisplay == null) return;
        if (pinBuffer.length() == 0) {
            txtPinDisplay.setText("Enter PIN");
            txtPinDisplay.setTextColor(Color.parseColor(DelegateTheme.TEXT_DIM));
            txtPinDisplay.setTextSize(15f);
        } else {
            StringBuilder dots = new StringBuilder();
            for (int i = 0; i < pinBuffer.length(); i++) {
                if (i > 0) dots.append(' ');
                dots.append('•');
            }
            txtPinDisplay.setText(dots.toString());
            txtPinDisplay.setTextColor(Color.parseColor(DelegateTheme.TEXT_MAIN));
            txtPinDisplay.setTextSize(22f);
        }
    }

    private void refreshMetadataAsync() {
        final String needle = (profile.numpadId != null && !profile.numpadId.trim().isEmpty())
                ? profile.numpadId.trim()
                : (profile.numpadName != null ? profile.numpadName.trim() : "");
        if (needle.isEmpty() || profile.serverUrl == null || profile.serverUrl.trim().isEmpty()) {
            return;
        }
        new Thread(() -> {
            try {
                JSONObject resp = apiClient.resolveNumpad(profile.serverUrl, needle);
                JSONObject np = resp.optJSONObject("numpad");
                if (np == null) return;
                profile.numpadId = np.optString("id", profile.numpadId);
                profile.numpadName = np.optString("name", profile.numpadName);
                profile.numpadTargetType = np.optString("targetType", profile.numpadTargetType);
                profile.numpadTargetLabel = np.optString("targetLabel", profile.numpadTargetLabel);
                session.updateProfile(profile);
                runOnUiThread(() -> {
                    if (!activityDestroyed && txtHeaderSub != null) {
                        txtHeaderSub.setText(buildSubtitleText());
                    }
                });
            } catch (Exception ignored) {
            }
        }).start();
    }

    private void showFeedback(String msg, boolean isSuccess) {
        if (txtFeedback == null) return;
        txtFeedback.setText(msg);
        txtFeedback.setTextColor(Color.parseColor(isSuccess ? DelegateTheme.SUCCESS : DelegateTheme.DANGER));
        DelegateTheme.styleSurface(
                txtFeedback,
                isSuccess ? DelegateTheme.BADGE_GREEN_BG : DelegateTheme.BADGE_RED_BG,
                isSuccess ? DelegateTheme.SUCCESS : DelegateTheme.DANGER,
                8f,
                1,
                0f
        );
        txtFeedback.setVisibility(View.VISIBLE);
    }

    private void attemptUnlock() {
        if (unlocking) return;
        String pin = pinBuffer.toString().trim();
        if (pin.isEmpty()) {
            showFeedback("Please enter numerical password", false);
            return;
        }
        final String needle = (profile.numpadId != null && !profile.numpadId.trim().isEmpty())
                ? profile.numpadId.trim()
                : profile.numpadName;

        unlocking = true;
        btnUnlock.setEnabled(false);
        btnUnlock.setText("Verifying...");

        new Thread(() -> {
            try {
                JSONObject resp = apiClient.unlockNumpad(profile.serverUrl, needle, pin);
                runOnUiThread(() -> {
                    if (activityDestroyed) return;
                    unlocking = false;
                    btnUnlock.setEnabled(true);
                    btnUnlock.setText("🔓  Unlock");
                    pinBuffer.setLength(0);
                    updatePinDisplay();
                    handleUnlockSuccess(resp);
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    if (activityDestroyed) return;
                    unlocking = false;
                    btnUnlock.setEnabled(true);
                    btnUnlock.setText("🔓  Unlock");
                    pinBuffer.setLength(0);
                    updatePinDisplay();
                    if (txtPinDisplay != null) {
                        txtPinDisplay.performHapticFeedback(HapticFeedbackConstants.REJECT);
                    }
                    String err = e.getMessage() != null && !e.getMessage().isEmpty()
                            ? e.getMessage()
                            : "Incorrect numerical password";
                    showFeedback(err, false);
                });
            }
        }).start();
    }

    private void handleUnlockSuccess(JSONObject resp) {
        String targetType = resp.optString("targetType", "").toLowerCase(java.util.Locale.ROOT);
        String msg = resp.optString("message", "Unlocked").trim();

        if ("phase".equals(targetType)) {
            showFeedback("✓  " + msg, true);
            return;
        }

        if ("delegate".equals(targetType)) {
            JSONObject delObj = resp.optJSONObject("delegate");
            String token = resp.optString("token", "");
            if (delObj == null || token.isEmpty()) {
                showFeedback("Delegate payload missing from unlock response", false);
                return;
            }
            DelegateSession.DelegateProfile target = new DelegateSession.DelegateProfile();
            target.ephemeral = true;
            target.profileType = DelegateSession.DelegateProfile.TYPE_DELEGATE;
            target.serverUrl = profile.serverUrl;
            target.username = resp.optString("username", "numpad");
            target.token = token;
            target.iconKey = profile.iconKey;
            target.applyDelegateJson(delObj.toString(), resp.optString("hash", ""));

            Intent intent = new Intent(this, DelegateDashboardActivity.class);
            intent.putExtra(DelegateDashboardActivity.EXTRA_INLINE_PROFILE_JSON, target.toJson().toString());
            startActivity(intent);
            return;
        }

        if ("viz2d".equals(targetType)) {
            JSONObject vizObj = resp.optJSONObject("visual");
            String token = resp.optString("token", "");
            if (vizObj == null || token.isEmpty()) {
                showFeedback("2D Visual payload missing from unlock response", false);
                return;
            }
            DelegateSession.DelegateProfile target = new DelegateSession.DelegateProfile();
            target.ephemeral = true;
            target.profileType = DelegateSession.DelegateProfile.TYPE_VISUAL;
            target.serverUrl = profile.serverUrl;
            target.username = resp.optString("username", "numpad");
            target.token = token;
            target.iconKey = profile.iconKey;
            target.visualSetName = vizObj.optString("name", "2D Visual");
            target.delegateName = target.visualSetName;
            target.visualJson = vizObj.toString();
            target.visualHash = resp.optString("hash", "");

            Intent intent = new Intent(this, DelegateVisualActivity.class);
            intent.putExtra(DelegateVisualActivity.EXTRA_INLINE_PROFILE_JSON, target.toJson().toString());
            startActivity(intent);
            return;
        }

        if ("dashboard".equals(targetType)) {
            String token = resp.optString("token", "");
            String slug = resp.optString("slug", "");
            JSONObject dashObj = resp.optJSONObject("dashboard");
            if (slug.isEmpty() && dashObj != null) {
                slug = dashObj.optString("slug", "");
            }
            if (slug.isEmpty() || token.isEmpty()) {
                showFeedback("User Dashboard payload missing from unlock response", false);
                return;
            }
            DelegateSession.DelegateProfile target = new DelegateSession.DelegateProfile();
            target.ephemeral = true;
            target.profileType = DelegateSession.DelegateProfile.TYPE_USER_DASHBOARD;
            target.serverUrl = profile.serverUrl;
            target.dashboardSlug = slug;
            target.dashboardTitle = dashObj != null ? dashObj.optString("title", "/u/" + slug) : ("/u/" + slug);
            target.delegateName = target.dashboardTitle;
            target.dashboardRequiresAuth = true;
            target.dashboardAuthMode = "numpad";
            target.numpadId = profile.numpadId != null ? profile.numpadId : "";
            target.numpadName = profile.numpadName != null ? profile.numpadName : "";
            target.username = resp.optString("username", "numpad");
            target.token = token;
            target.iconKey = profile.iconKey;
            if (dashObj != null) {
                target.dashboardConfigJson = dashObj.toString();
                target.dashboardConfigHash = dashObj.optString("hash", "");
            }

            Intent intent = new Intent(this, DelegateUserDashboardActivity.class);
            intent.putExtra(DelegateUserDashboardActivity.EXTRA_INLINE_PROFILE_JSON, target.toJson().toString());
            startActivity(intent);
            if (profile.ephemeral) {
                finish();
            }
            return;
        }

        showFeedback(msg, true);
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
