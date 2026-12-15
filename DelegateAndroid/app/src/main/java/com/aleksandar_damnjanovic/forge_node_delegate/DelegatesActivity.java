package com.aleksandar_damnjanovic.forge_node_delegate;

import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import org.json.JSONObject;

import java.util.Arrays;
import java.util.List;

public class DelegatesActivity extends AppCompatActivity {

    private DelegateSession session;
    private final DelegateApiClient apiClient = new DelegateApiClient();

    private TextView txtSubtitle;
    private LinearLayout cardsContainer;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        session = new DelegateSession(this);
        buildUi();
        renderProfiles();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (session != null && cardsContainer != null) {
            renderProfiles();
        }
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
        LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(dp(42), dp(42));
        iconLp.rightMargin = dp(12);
        icon.setLayoutParams(iconLp);
        header.addView(icon);

        LinearLayout titleCol = new LinearLayout(this);
        titleCol.setOrientation(LinearLayout.VERTICAL);
        titleCol.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView txtTitle = new TextView(this);
        txtTitle.setText("FN Delegates");
        txtTitle.setTextColor(Color.parseColor("#F0F6FC"));
        txtTitle.setTextSize(19);
        txtTitle.setTypeface(Typeface.DEFAULT_BOLD);
        titleCol.addView(txtTitle);

        txtSubtitle = new TextView(this);
        txtSubtitle.setText("Saved delegates on this phone");
        txtSubtitle.setTextColor(Color.parseColor("#8B949E"));
        txtSubtitle.setTextSize(12);
        titleCol.addView(txtSubtitle);

        header.addView(titleCol);

        Button btnAdd = new Button(this);
        btnAdd.setText("+ Add");
        btnAdd.setAllCaps(false);
        btnAdd.setTextColor(Color.WHITE);
        btnAdd.setTextSize(13.5f);
        btnAdd.setTypeface(Typeface.DEFAULT_BOLD);
        btnAdd.setPadding(dp(14), 0, dp(14), 0);
        GradientDrawable addBg = new GradientDrawable();
        addBg.setColor(Color.parseColor("#2F81F7"));
        addBg.setCornerRadius(dp(9));
        btnAdd.setBackground(addBg);
        btnAdd.setLayoutParams(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, dp(38)));
        btnAdd.setOnClickListener(v -> openAddChoiceDialog());
        header.addView(btnAdd);

        root.addView(header);

        View divider = new View(this);
        divider.setBackgroundColor(Color.parseColor("#30363D"));
        divider.setLayoutParams(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(1)));
        root.addView(divider);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        cardsContainer = new LinearLayout(this);
        cardsContainer.setOrientation(LinearLayout.VERTICAL);
        cardsContainer.setPadding(dp(16), dp(16), dp(16), dp(24));
        scroll.addView(cardsContainer);

        root.addView(scroll);
        setContentView(root);
    }

    private void renderProfiles() {
        List<DelegateSession.DelegateProfile> profiles = session.getProfiles();
        cardsContainer.removeAllViews();

        if (profiles.isEmpty()) {
            txtSubtitle.setText("No delegates or streams added yet");
            cardsContainer.addView(buildEmptyStateCard());
            return;
        }

        txtSubtitle.setText(profiles.size() == 1
                ? "1 item saved on this phone"
                : profiles.size() + " items · Long-press a card to reorder");

        for (DelegateSession.DelegateProfile profile : profiles) {
            cardsContainer.addView(buildDelegateCard(profile));
        }
    }

    private View buildEmptyStateCard() {
        LinearLayout card = makeCardContainer();
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        card.setPadding(dp(20), dp(28), dp(20), dp(28));

        ImageView icon = new ImageView(this);
        icon.setImageResource(R.drawable.ic_delegate);
        LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(dp(64), dp(64));
        iconLp.bottomMargin = dp(14);
        icon.setLayoutParams(iconLp);
        card.addView(icon);

        TextView heading = new TextView(this);
        heading.setText("No Delegates or Streams Added");
        heading.setTextColor(Color.parseColor("#F0F6FC"));
        heading.setTextSize(17);
        heading.setTypeface(Typeface.DEFAULT_BOLD);
        heading.setGravity(Gravity.CENTER);
        card.addView(heading);

        TextView desc = new TextView(this);
        desc.setText("Add delegates and stream viewers from one or more Forge Node servers. Each card keeps its own path, credentials, and stream settings on this phone.");
        desc.setTextColor(Color.parseColor("#8B949E"));
        desc.setTextSize(13.5f);
        desc.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams descLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        descLp.topMargin = dp(8);
        descLp.bottomMargin = dp(18);
        desc.setLayoutParams(descLp);
        card.addView(desc);

        LinearLayout btnRow = new LinearLayout(this);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        btnRow.setGravity(Gravity.CENTER);

        Button btnAddFirst = new Button(this);
        btnAddFirst.setText("+ Add Delegate");
        btnAddFirst.setAllCaps(false);
        btnAddFirst.setTextColor(Color.WHITE);
        btnAddFirst.setTextSize(14f);
        btnAddFirst.setTypeface(Typeface.DEFAULT_BOLD);
        btnAddFirst.setPadding(dp(16), 0, dp(16), 0);
        GradientDrawable btnBg = new GradientDrawable();
        btnBg.setColor(Color.parseColor("#2F81F7"));
        btnBg.setCornerRadius(dp(10));
        btnAddFirst.setBackground(btnBg);
        LinearLayout.LayoutParams b1Lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, dp(44));
        b1Lp.rightMargin = dp(10);
        btnAddFirst.setLayoutParams(b1Lp);
        btnAddFirst.setOnClickListener(v -> openDelegateFormDialog(null));
        btnRow.addView(btnAddFirst);

        Button btnAddStream = new Button(this);
        btnAddStream.setText("+ Add Stream");
        btnAddStream.setAllCaps(false);
        btnAddStream.setTextColor(Color.WHITE);
        btnAddStream.setTextSize(14f);
        btnAddStream.setTypeface(Typeface.DEFAULT_BOLD);
        btnAddStream.setPadding(dp(16), 0, dp(16), 0);
        GradientDrawable stBg = new GradientDrawable();
        stBg.setColor(Color.parseColor("#1F6FEB"));
        stBg.setCornerRadius(dp(10));
        btnAddStream.setBackground(stBg);
        btnAddStream.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, dp(44)));
        btnAddStream.setOnClickListener(v -> openStreamFormDialog(null));
        btnRow.addView(btnAddStream);

        card.addView(btnRow);

        return card;
    }

    private View buildDelegateCard(DelegateSession.DelegateProfile profile) {
        LinearLayout card = makeCardContainer();
        card.setClickable(true);
        card.setLongClickable(true);
        card.setFocusable(true);
        card.setOnClickListener(v -> openDelegateDashboard(profile));
        card.setOnLongClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            openReorderDialog(profile);
            return true;
        });

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);

        ImageView icon = DelegateIcons.createBadgeView(this, profile.iconKey, 44);
        LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(dp(44), dp(44));
        iconLp.rightMargin = dp(12);
        icon.setLayoutParams(iconLp);
        row.addView(icon);

        LinearLayout infoCol = new LinearLayout(this);
        infoCol.setOrientation(LinearLayout.VERTICAL);
        infoCol.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView tvName = new TextView(this);
        tvName.setText(profile.getDisplayTitle());
        tvName.setTextColor(Color.parseColor("#F0F6FC"));
        tvName.setTextSize(16.5f);
        tvName.setTypeface(Typeface.DEFAULT_BOLD);
        infoCol.addView(tvName);

        TextView tvMeta = new TextView(this);
        if (profile.isStreamProfile()) {
            String mode = (profile.streamMode == null || profile.streamMode.isEmpty()) ? "once" : profile.streamMode;
            String ext = (profile.streamExtension == null || profile.streamExtension.isEmpty()) ? ".jpg" : profile.streamExtension;
            String sHost = (profile.streamerUrl != null && !profile.streamerUrl.trim().isEmpty())
                    ? (" · " + profile.streamerUrl.trim())
                    : "";
            tvMeta.setText("STREAM · " + mode.toUpperCase() + " " + ext + " · " + profile.streamTopic + sHost);
            tvMeta.setTextColor(Color.parseColor("#39C5CF"));
        } else {
            String extra = (profile.streamerUrl != null && !profile.streamerUrl.trim().isEmpty())
                    ? (" · Streamer: " + profile.streamerUrl.trim())
                    : "";
            tvMeta.setText("DELEGATE · " + profile.serverUrl + extra);
            tvMeta.setTextColor(Color.parseColor("#8B949E"));
        }
        tvMeta.setTextSize(11.5f);
        infoCol.addView(tvMeta);

        row.addView(infoCol);

        Button btnEdit = makeSmallActionButton("✎", "#21262D", "#C9D1D9");
        LinearLayout.LayoutParams editLp = new LinearLayout.LayoutParams(dp(36), dp(36));
        editLp.leftMargin = dp(8);
        btnEdit.setLayoutParams(editLp);
        btnEdit.setOnClickListener(v -> {
            if (profile.isStreamProfile()) {
                openStreamFormDialog(profile);
            } else {
                openDelegateFormDialog(profile);
            }
        });
        row.addView(btnEdit);

        Button btnDelete = makeSmallActionButton("✕", "#21262D", "#F85149");
        LinearLayout.LayoutParams delLp = new LinearLayout.LayoutParams(dp(36), dp(36));
        delLp.leftMargin = dp(6);
        btnDelete.setLayoutParams(delLp);
        btnDelete.setOnClickListener(v -> confirmDeleteDelegate(profile));
        row.addView(btnDelete);

        card.addView(row);
        return card;
    }

    private void openDelegateDashboard(DelegateSession.DelegateProfile profile) {
        Intent intent = new Intent(this, DelegateDashboardActivity.class);
        intent.putExtra(DelegateDashboardActivity.EXTRA_PROFILE_ID, profile.id);
        startActivity(intent);
    }

    private void openReorderDialog(DelegateSession.DelegateProfile profile) {
        List<DelegateSession.DelegateProfile> all = session.getProfiles();
        if (all.size() <= 1) {
            Toast.makeText(this, "Add at least two items to reorder", Toast.LENGTH_SHORT).show();
            return;
        }

        LinearLayout container = new LinearLayout(this);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setBackgroundColor(Color.parseColor("#0D1117"));
        container.setPadding(dp(18), dp(14), dp(18), dp(10));

        TextView tvPos = new TextView(this);
        tvPos.setTextColor(Color.parseColor("#8B949E"));
        tvPos.setTextSize(13f);
        tvPos.setTypeface(Typeface.DEFAULT_BOLD);
        LinearLayout.LayoutParams posLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        posLp.bottomMargin = dp(12);
        tvPos.setLayoutParams(posLp);
        container.addView(tvPos);

        Button btnTop = makeReorderButton("⤒  Move to Top", "#21262D", "#F0F6FC");
        Button btnUp = makeReorderButton("▲  Move Up", "#1F6FEB", "#FFFFFF");
        Button btnDown = makeReorderButton("▼  Move Down", "#1F6FEB", "#FFFFFF");
        Button btnBottom = makeReorderButton("⤓  Move to Bottom", "#21262D", "#F0F6FC");

        container.addView(btnUp);
        container.addView(btnDown);
        container.addView(btnTop);
        container.addView(btnBottom);

        final Runnable refreshControls = () -> {
            List<DelegateSession.DelegateProfile> cur = session.getProfiles();
            int idx = -1;
            for (int i = 0; i < cur.size(); i++) {
                if (profile.id.equals(cur.get(i).id)) {
                    idx = i;
                    break;
                }
            }
            if (idx < 0) return;
            tvPos.setText("Position " + (idx + 1) + " of " + cur.size());
            boolean canUp = idx > 0;
            boolean canDown = idx < cur.size() - 1;
            btnUp.setEnabled(canUp);
            btnUp.setAlpha(canUp ? 1f : 0.4f);
            btnTop.setEnabled(canUp);
            btnTop.setAlpha(canUp ? 1f : 0.4f);
            btnDown.setEnabled(canDown);
            btnDown.setAlpha(canDown ? 1f : 0.4f);
            btnBottom.setEnabled(canDown);
            btnBottom.setAlpha(canDown ? 1f : 0.4f);
        };
        refreshControls.run();

        btnUp.setOnClickListener(v -> {
            session.moveProfileBy(profile.id, -1);
            renderProfiles();
            refreshControls.run();
        });
        btnDown.setOnClickListener(v -> {
            session.moveProfileBy(profile.id, 1);
            renderProfiles();
            refreshControls.run();
        });
        btnTop.setOnClickListener(v -> {
            session.moveProfileToEdge(profile.id, true);
            renderProfiles();
            refreshControls.run();
        });
        btnBottom.setOnClickListener(v -> {
            session.moveProfileToEdge(profile.id, false);
            renderProfiles();
            refreshControls.run();
        });

        AlertDialog reorderDlg = new AlertDialog.Builder(this)
                .setTitle("Arrange \"" + profile.getDisplayTitle() + "\"")
                .setView(container)
                .setPositiveButton("Done", null)
                .create();
        reorderDlg.show();
        DelegateDialogs.applyDarkTheme(reorderDlg, this);
    }

    private Button makeReorderButton(String text, String bgHex, String textHex) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextColor(Color.parseColor(textHex));
        b.setTextSize(14f);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.parseColor(bgHex));
        bg.setCornerRadius(dp(9));
        bg.setStroke(dp(1), Color.parseColor("#30363D"));
        b.setBackground(bg);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(44));
        lp.bottomMargin = dp(8);
        b.setLayoutParams(lp);
        return b;
    }

    private void openAddChoiceDialog() {
        List<DelegateDialogs.OptionItem> options = Arrays.asList(
                new DelegateDialogs.OptionItem(
                        R.drawable.ic_del_home,
                        "#58A6FF",
                        "#182A3F",
                        "Add Delegate",
                        "Controls, sensors & linked streams"
                ),
                new DelegateDialogs.OptionItem(
                        R.drawable.ic_del_camera,
                        "#39C5CF",
                        "#132E35",
                        "Add Stream",
                        "Direct fn-streamer viewer (once or live)"
                )
        );
        DelegateDialogs.showOptionListDialog(
                this,
                "Add to FN Delegate",
                "Choose the type of card to add to your dashboard",
                options,
                "Cancel",
                which -> {
                    if (which == 0) {
                        openDelegateFormDialog(null);
                    } else {
                        openStreamFormDialog(null);
                    }
                }
        );
    }

    private void confirmDeleteDelegate(DelegateSession.DelegateProfile profile) {
        String label = profile.getDisplayTitle();
        DelegateDialogs.showConfirmDialog(
                this,
                R.drawable.ic_link_off,
                "#F85149",
                "#331B1B",
                profile.isStreamProfile() ? "Delete Stream" : "Delete Delegate",
                "Remove \"" + label + "\" from this phone?",
                "Delete",
                "#DA3633",
                () -> {
                    String oldUrl = profile.serverUrl;
                    String oldToken = profile.token;
                    session.removeProfile(profile.id);
                    renderProfiles();
                    if (oldUrl != null && !oldUrl.isEmpty() && oldToken != null && !oldToken.isEmpty()) {
                        new Thread(() -> apiClient.logout(oldUrl, oldToken)).start();
                    }
                    Toast.makeText(this, profile.isStreamProfile() ? "Stream removed" : "Delegate removed", Toast.LENGTH_SHORT).show();
                }
        );
    }

    private void openDelegateFormDialog(DelegateSession.DelegateProfile existing) {
        boolean isEdit = (existing != null);
        final String[] selectedIcon = {isEdit
                ? DelegateIcons.resolve(existing.iconKey).key
                : DelegateIcons.DEFAULT_KEY};
        final String initialDelegateField = isEdit
                ? ((existing.delegateName != null && !existing.delegateName.trim().isEmpty())
                        ? existing.delegateName.trim()
                        : existing.getEffectiveFilterTopicOrName())
                : "";

        ScrollView scroll = new ScrollView(this);
        LinearLayout container = new LinearLayout(this);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setPadding(dp(20), dp(12), dp(20), dp(8));

        container.addView(makeLabel("Icon"));
        View iconPicker = DelegateIcons.buildInlinePickerGrid(this, selectedIcon[0], key -> selectedIcon[0] = key);
        LinearLayout.LayoutParams pickerLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        pickerLp.bottomMargin = dp(4);
        iconPicker.setLayoutParams(pickerLp);
        container.addView(iconPicker);

        container.addView(makeLabel("Server Address (Path)"));
        EditText inpUrl = makeInput("http://192.168.0.201:10011", InputType.TYPE_TEXT_VARIATION_URI);
        if (isEdit) {
            inpUrl.setText(existing.serverUrl);
        }
        container.addView(inpUrl);

        container.addView(makeLabel("Streamer Address (Optional, for STREAM nodes)"));
        EditText inpStreamerUrl = makeInput("https://192.168.0.201:10443", InputType.TYPE_TEXT_VARIATION_URI);
        if (isEdit && existing.streamerUrl != null) {
            inpStreamerUrl.setText(existing.streamerUrl);
        }
        container.addView(inpStreamerUrl);

        container.addView(makeLabel("Delegate Name / MQTT Topic"));
        EditText inpDelegateName = makeInput("Full delegate name or topic (e.g. delegat)", InputType.TYPE_CLASS_TEXT);
        if (isEdit) {
            inpDelegateName.setText(initialDelegateField);
        }
        container.addView(inpDelegateName);

        container.addView(makeLabel("Username"));
        EditText inpUser = makeInput("Delegate username", InputType.TYPE_CLASS_TEXT);
        if (isEdit) {
            inpUser.setText(existing.username);
        }
        container.addView(inpUser);

        container.addView(makeLabel("Password"));
        EditText inpPass = makeInput("Password", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        if (isEdit && existing.password != null) {
            inpPass.setText(existing.password);
        }
        container.addView(inpPass);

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
        container.addView(chkShowPass);

        TextView txtErr = new TextView(this);
        txtErr.setTextColor(Color.parseColor("#F85149"));
        txtErr.setTextSize(13);
        txtErr.setVisibility(View.GONE);
        LinearLayout.LayoutParams errLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        errLp.topMargin = dp(10);
        txtErr.setLayoutParams(errLp);
        container.addView(txtErr);

        scroll.addView(container);

        AlertDialog dlg = new AlertDialog.Builder(this)
                .setTitle(isEdit ? "Edit Delegate" : "Add Delegate")
                .setView(scroll)
                .setPositiveButton(isEdit ? "Save" : "Sign In & Add", null)
                .setNegativeButton("Cancel", null)
                .create();

        dlg.setOnShowListener(d -> {
            DelegateDialogs.applyDarkTheme(dlg, this);
            Button btnPositive = dlg.getButton(AlertDialog.BUTTON_POSITIVE);
            Button btnNegative = dlg.getButton(AlertDialog.BUTTON_NEGATIVE);
            btnPositive.setOnClickListener(v -> {
                String rawUrl = inpUrl.getText().toString().trim();
                String rawStreamerUrl = inpStreamerUrl.getText().toString().trim();
                String normalizedStreamerUrl = rawStreamerUrl.isEmpty()
                        ? ""
                        : DelegateApiClient.normalizeStreamerUrl(rawStreamerUrl);
                String delegateNameOrTopic = inpDelegateName.getText().toString().trim();
                String user = inpUser.getText().toString().trim();
                String pass = inpPass.getText().toString();

                if (rawUrl.isEmpty() || delegateNameOrTopic.isEmpty() || user.isEmpty() || pass.isEmpty()) {
                    txtErr.setText("Server address, delegate name/topic, username, and password are all required.");
                    txtErr.setVisibility(View.VISIBLE);
                    return;
                }

                String normalizedUrl = DelegateApiClient.normalizeBaseUrl(rawUrl);
                final String finalStreamerUrl = normalizedStreamerUrl;

                boolean credentialsUnchanged = isEdit
                        && normalizedUrl.equalsIgnoreCase(DelegateApiClient.normalizeBaseUrl(existing.serverUrl))
                        && delegateNameOrTopic.equals(initialDelegateField)
                        && user.equals(existing.username)
                        && pass.equals(existing.password != null ? existing.password : "")
                        && existing.token != null && !existing.token.isEmpty();
                if (credentialsUnchanged) {
                    existing.iconKey = selectedIcon[0];
                    existing.streamerUrl = finalStreamerUrl;
                    session.updateProfile(existing);
                    dlg.dismiss();
                    renderProfiles();
                    Toast.makeText(this, "Delegate updated", Toast.LENGTH_SHORT).show();
                    return;
                }

                String excludeId = isEdit ? existing.id : null;
                DelegateSession.DelegateProfile preDup = session.findDuplicate(
                        normalizedUrl, 0, delegateNameOrTopic, excludeId);
                if (preDup != null) {
                    txtErr.setText("This delegate is already added on " + normalizedUrl + ".");
                    txtErr.setVisibility(View.VISIBLE);
                    return;
                }

                txtErr.setVisibility(View.GONE);
                btnPositive.setEnabled(false);
                btnNegative.setEnabled(false);
                btnPositive.setText("Connecting...");

                new Thread(() -> {
                    try {
                        JSONObject resp = apiClient.login(normalizedUrl, user, pass, delegateNameOrTopic, null);
                        String newToken = resp.getString("token");
                        JSONObject delegateObj = resp.getJSONObject("delegate");
                        int resolvedIdx = delegateObj.optInt("index", 0);
                        String resolvedTopic = delegateObj.optString("topic", delegateNameOrTopic);

                        DelegateSession.DelegateProfile dupAfter = session.findDuplicate(
                                normalizedUrl, resolvedIdx, resolvedTopic, excludeId);
                        if (dupAfter != null) {
                            apiClient.logout(normalizedUrl, newToken);
                            runOnUiThread(() -> {
                                btnPositive.setEnabled(true);
                                btnNegative.setEnabled(true);
                                btnPositive.setText(isEdit ? "Save" : "Sign In & Add");
                                txtErr.setText("Delegate \"" + dupAfter.getDisplayTitle() + "\" on " + normalizedUrl + " is already saved.");
                                txtErr.setVisibility(View.VISIBLE);
                            });
                            return;
                        }

                        runOnUiThread(() -> {
                            DelegateSession.DelegateProfile target = isEdit ? existing : new DelegateSession.DelegateProfile();
                            String oldUrl = isEdit ? existing.serverUrl : "";
                            String oldToken = isEdit ? existing.token : "";

                            target.profileType = DelegateSession.DelegateProfile.TYPE_DELEGATE;
                            target.serverUrl = normalizedUrl;
                            target.streamerUrl = finalStreamerUrl;
                            target.delegateTopicOrName = delegateNameOrTopic;
                            target.username = user;
                            target.password = pass;
                            target.token = newToken;
                            target.iconKey = selectedIcon[0];
                            target.applyDelegateJson(delegateObj.toString());

                            if (isEdit) {
                                session.updateProfile(target);
                                if (!oldToken.isEmpty() && !oldToken.equals(newToken) && !oldUrl.isEmpty()) {
                                    new Thread(() -> apiClient.logout(oldUrl, oldToken)).start();
                                }
                                dlg.dismiss();
                                renderProfiles();
                                Toast.makeText(this, "Credentials updated", Toast.LENGTH_SHORT).show();
                            } else {
                                session.addProfile(target);
                                dlg.dismiss();
                                renderProfiles();
                                openDelegateDashboard(target);
                            }
                        });
                    } catch (Exception e) {
                        runOnUiThread(() -> {
                            btnPositive.setEnabled(true);
                            btnNegative.setEnabled(true);
                            btnPositive.setText(isEdit ? "Save" : "Sign In & Add");
                            txtErr.setText(e.getMessage() != null ? e.getMessage() : "Login failed");
                            txtErr.setVisibility(View.VISIBLE);
                        });
                    }
                }).start();
            });
        });

        dlg.show();
    }

    private void openStreamFormDialog(DelegateSession.DelegateProfile existing) {
        boolean isEdit = (existing != null);
        final String[] selectedIcon = {isEdit
                ? DelegateIcons.resolve(existing.iconKey).key
                : "security"};

        ScrollView scroll = new ScrollView(this);
        LinearLayout container = new LinearLayout(this);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setPadding(dp(20), dp(12), dp(20), dp(8));

        container.addView(makeLabel("Icon"));
        View iconPicker = DelegateIcons.buildInlinePickerGrid(this, selectedIcon[0], key -> selectedIcon[0] = key);
        LinearLayout.LayoutParams pickerLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        pickerLp.bottomMargin = dp(4);
        iconPicker.setLayoutParams(pickerLp);
        container.addView(iconPicker);

        container.addView(makeLabel("Stream Title"));
        EditText inpTitle = makeInput("Front Door Camera", InputType.TYPE_CLASS_TEXT);
        if (isEdit) inpTitle.setText(existing.delegateName);
        container.addView(inpTitle);

        container.addView(makeLabel("Streamer Address (fn-streamer)"));
        EditText inpStreamerUrl = makeInput("https://192.168.0.201:10443", InputType.TYPE_TEXT_VARIATION_URI);
        if (isEdit) inpStreamerUrl.setText(existing.streamerUrl);
        container.addView(inpStreamerUrl);

        container.addView(makeLabel("Stream Node Topic"));
        EditText inpStreamTopic = makeInput("first_stream", InputType.TYPE_CLASS_TEXT);
        if (isEdit) inpStreamTopic.setText(existing.streamTopic);
        container.addView(inpStreamTopic);

        container.addView(makeLabel("Control Variable Name"));
        EditText inpVarName = makeInput("snapOnce", InputType.TYPE_CLASS_TEXT);
        if (isEdit) inpVarName.setText(existing.streamVarName);
        container.addView(inpVarName);

        container.addView(makeLabel("Mode"));
        final String[] modeOptions = new String[]{"once", "continuous"};
        Spinner spnMode = new Spinner(this);
        ArrayAdapter<String> modeAdapter = new ArrayAdapter<String>(this, android.R.layout.simple_spinner_item, modeOptions) {
            @Override
            public View getView(int position, View convertView, ViewGroup parent) {
                TextView tv = (TextView) super.getView(position, convertView, parent);
                tv.setTextColor(Color.parseColor("#F0F6FC"));
                tv.setTextSize(14);
                tv.setPadding(dp(12), dp(10), dp(12), dp(10));
                return tv;
            }

            @Override
            public View getDropDownView(int position, View convertView, ViewGroup parent) {
                TextView tv = (TextView) super.getDropDownView(position, convertView, parent);
                tv.setTextColor(Color.parseColor("#F0F6FC"));
                tv.setBackgroundColor(Color.parseColor("#161B22"));
                tv.setTextSize(14);
                tv.setPadding(dp(14), dp(12), dp(14), dp(12));
                return tv;
            }
        };
        spnMode.setAdapter(modeAdapter);
        GradientDrawable spnBg = new GradientDrawable();
        spnBg.setColor(Color.parseColor("#0D1117"));
        spnBg.setCornerRadius(dp(8));
        spnBg.setStroke(dp(1), Color.parseColor("#30363D"));
        spnMode.setBackground(spnBg);
        spnMode.setPopupBackgroundDrawable(new GradientDrawable() {{
            setColor(Color.parseColor("#161B22"));
            setStroke(dp(1), Color.parseColor("#30363D"));
        }});
        boolean initialContinuous = isEdit && existing.streamMode != null
                && existing.streamMode.trim().toLowerCase().startsWith("continu");
        spnMode.setSelection(initialContinuous ? 1 : 0);

        FrameLayout modeBox = new FrameLayout(this);
        modeBox.addView(spnMode, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT));
        TextView arrowTv = new TextView(this);
        arrowTv.setText("▼");
        arrowTv.setTextColor(Color.parseColor("#8B949E"));
        arrowTv.setTextSize(11);
        arrowTv.setPadding(0, 0, dp(12), 0);
        FrameLayout.LayoutParams arrowLp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT);
        arrowLp.gravity = Gravity.CENTER_VERTICAL | Gravity.END;
        modeBox.addView(arrowTv, arrowLp);
        container.addView(modeBox);

        container.addView(makeLabel("Extension"));
        EditText inpExt = makeInput(".jpg", InputType.TYPE_CLASS_TEXT);
        inpExt.setText(isEdit && existing.streamExtension != null && !existing.streamExtension.isEmpty() ? existing.streamExtension : ".jpg");
        container.addView(inpExt);

        container.addView(makeLabel("Authorized Delegate Username"));
        EditText inpUser = makeInput("phone_user", InputType.TYPE_CLASS_TEXT);
        if (isEdit) inpUser.setText(existing.username);
        container.addView(inpUser);

        container.addView(makeLabel("Delegate Password"));
        EditText inpPass = makeInput("Password", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        if (isEdit && existing.password != null) inpPass.setText(existing.password);
        container.addView(inpPass);

        container.addView(makeLabel("Forge Node Server Address (Optional, to trigger via Delegate)"));
        EditText inpServerUrl = makeInput("http://192.168.0.201:10011", InputType.TYPE_TEXT_VARIATION_URI);
        if (isEdit) inpServerUrl.setText(existing.serverUrl);
        container.addView(inpServerUrl);

        container.addView(makeLabel("Delegate Name / Topic (Optional, to trigger via Delegate)"));
        EditText inpDelTopic = makeInput("phone_delegate", InputType.TYPE_CLASS_TEXT);
        if (isEdit) inpDelTopic.setText(existing.delegateTopicOrName);
        container.addView(inpDelTopic);

        TextView txtErr = new TextView(this);
        txtErr.setTextColor(Color.parseColor("#F85149"));
        txtErr.setTextSize(13);
        txtErr.setVisibility(View.GONE);
        LinearLayout.LayoutParams errLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        errLp.topMargin = dp(10);
        txtErr.setLayoutParams(errLp);
        container.addView(txtErr);

        scroll.addView(container);

        AlertDialog dlg = new AlertDialog.Builder(this)
                .setTitle(isEdit ? "Edit Stream" : "Add Stream")
                .setView(scroll)
                .setPositiveButton(isEdit ? "Save" : "Add Stream", null)
                .setNegativeButton("Cancel", null)
                .create();

        dlg.setOnShowListener(d -> {
            DelegateDialogs.applyDarkTheme(dlg, this);
            Button btnPos = dlg.getButton(AlertDialog.BUTTON_POSITIVE);
            Button btnNeg = dlg.getButton(AlertDialog.BUTTON_NEGATIVE);
            btnPos.setOnClickListener(v -> {
                String title = inpTitle.getText().toString().trim();
                String sUrl = DelegateApiClient.normalizeStreamerUrl(inpStreamerUrl.getText().toString().trim());
                String sTopic = inpStreamTopic.getText().toString().trim();
                String sVar = inpVarName.getText().toString().trim().replaceFirst("^\\$", "");
                Object selMode = spnMode.getSelectedItem();
                String mode = (selMode != null && selMode.toString().toLowerCase().startsWith("continu")) ? "continuous" : "once";
                String ext = inpExt.getText().toString().trim();
                if (ext.isEmpty()) ext = ".jpg";
                if (!ext.startsWith(".")) ext = "." + ext;
                String user = inpUser.getText().toString().trim();
                String pass = inpPass.getText().toString();
                String fnUrl = inpServerUrl.getText().toString().trim();
                String delTopic = inpDelTopic.getText().toString().trim();

                if (sUrl.isEmpty() || sTopic.isEmpty() || sVar.isEmpty() || user.isEmpty() || pass.isEmpty()) {
                    txtErr.setText("Streamer address, stream topic, control variable, username, and password are required.");
                    txtErr.setVisibility(View.VISIBLE);
                    return;
                }

                String excludeId = isEdit ? existing.id : null;
                if (session.findDuplicateStream(sUrl, sTopic, sVar, excludeId) != null) {
                    txtErr.setText("This stream channel is already added.");
                    txtErr.setVisibility(View.VISIBLE);
                    return;
                }

                String normalizedFnUrl = fnUrl.isEmpty() ? "" : DelegateApiClient.normalizeBaseUrl(fnUrl);
                if (!normalizedFnUrl.isEmpty() && !delTopic.isEmpty()) {
                    txtErr.setVisibility(View.GONE);
                    btnPos.setEnabled(false);
                    btnNeg.setEnabled(false);
                    btnPos.setText("Connecting...");
                    final String finalExt = ext;
                    final String finalFnUrl = normalizedFnUrl;
                    new Thread(() -> {
                        try {
                            JSONObject resp = apiClient.login(finalFnUrl, user, pass, delTopic, null);
                            String token = resp.getString("token");
                            JSONObject delObj = resp.getJSONObject("delegate");
                            runOnUiThread(() -> {
                                DelegateSession.DelegateProfile target = isEdit ? existing : new DelegateSession.DelegateProfile();
                                target.profileType = DelegateSession.DelegateProfile.TYPE_STREAM;
                                target.iconKey = selectedIcon[0];
                                target.delegateName = title.isEmpty() ? (sTopic + " / " + sVar) : title;
                                target.streamerUrl = sUrl;
                                target.streamTopic = sTopic;
                                target.streamVarName = sVar;
                                target.streamMode = mode;
                                target.streamExtension = finalExt;
                                target.username = user;
                                target.password = pass;
                                target.serverUrl = finalFnUrl;
                                target.delegateTopicOrName = delTopic;
                                target.token = token;
                                target.delegateIndex = delObj.optInt("index", 0);
                                target.delegateTopic = delObj.optString("topic", delTopic);
                                target.delegateJson = delObj.toString();
                                if (isEdit) {
                                    session.updateProfile(target);
                                    Toast.makeText(this, "Stream updated", Toast.LENGTH_SHORT).show();
                                } else {
                                    session.addProfile(target);
                                }
                                dlg.dismiss();
                                renderProfiles();
                                if (!isEdit) openDelegateDashboard(target);
                            });
                        } catch (Exception e) {
                            runOnUiThread(() -> {
                                btnPos.setEnabled(true);
                                btnNeg.setEnabled(true);
                                btnPos.setText(isEdit ? "Save" : "Add Stream");
                                txtErr.setText(e.getMessage() != null ? e.getMessage() : "Login failed");
                                txtErr.setVisibility(View.VISIBLE);
                            });
                        }
                    }).start();
                } else {
                    DelegateSession.DelegateProfile target = isEdit ? existing : new DelegateSession.DelegateProfile();
                    target.profileType = DelegateSession.DelegateProfile.TYPE_STREAM;
                    target.iconKey = selectedIcon[0];
                    target.delegateName = title.isEmpty() ? (sTopic + " / " + sVar) : title;
                    target.streamerUrl = sUrl;
                    target.streamTopic = sTopic;
                    target.streamVarName = sVar;
                    target.streamMode = mode;
                    target.streamExtension = ext;
                    target.username = user;
                    target.password = pass;
                    target.serverUrl = "";
                    target.delegateTopicOrName = "";
                    target.token = "";
                    target.delegateIndex = 0;
                    target.delegateTopic = "";
                    target.delegateJson = "";
                    if (isEdit) {
                        session.updateProfile(target);
                        dlg.dismiss();
                        renderProfiles();
                        Toast.makeText(this, "Stream updated", Toast.LENGTH_SHORT).show();
                    } else {
                        session.addProfile(target);
                        dlg.dismiss();
                        renderProfiles();
                        openDelegateDashboard(target);
                    }
                }
            });
        });

        dlg.show();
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

    private Button makeSmallActionButton(String text, String bgHex, String textHex) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextColor(Color.parseColor(textHex));
        b.setTextSize(14);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.parseColor(bgHex));
        bg.setCornerRadius(dp(8));
        bg.setStroke(dp(1), Color.parseColor("#30363D"));
        b.setBackground(bg);
        b.setPadding(0, 0, 0, 0);
        return b;
    }

    private TextView makeLabel(String text) {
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

    private EditText makeInput(String hint, int inputType) {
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

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
