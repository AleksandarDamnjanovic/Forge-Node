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

import org.json.JSONObject;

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
        btnAdd.setOnClickListener(v -> openDelegateFormDialog(null));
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
            txtSubtitle.setText("No delegates added yet");
            cardsContainer.addView(buildEmptyStateCard());
            return;
        }

        txtSubtitle.setText(profiles.size() == 1
                ? "1 delegate saved on this phone"
                : profiles.size() + " delegates saved on this phone");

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
        heading.setText("No Delegates Added");
        heading.setTextColor(Color.parseColor("#F0F6FC"));
        heading.setTextSize(17);
        heading.setTypeface(Typeface.DEFAULT_BOLD);
        heading.setGravity(Gravity.CENTER);
        card.addView(heading);

        TextView desc = new TextView(this);
        desc.setText("Add delegates from one or more Forge Node servers. Each delegate card keeps its own path, delegate name, and credentials on this phone.");
        desc.setTextColor(Color.parseColor("#8B949E"));
        desc.setTextSize(13.5f);
        desc.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams descLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        descLp.topMargin = dp(8);
        descLp.bottomMargin = dp(18);
        desc.setLayoutParams(descLp);
        card.addView(desc);

        Button btnAddFirst = new Button(this);
        btnAddFirst.setText("+ Add Delegate");
        btnAddFirst.setAllCaps(false);
        btnAddFirst.setTextColor(Color.WHITE);
        btnAddFirst.setTextSize(14.5f);
        btnAddFirst.setTypeface(Typeface.DEFAULT_BOLD);
        btnAddFirst.setPadding(dp(20), 0, dp(20), 0);
        GradientDrawable btnBg = new GradientDrawable();
        btnBg.setColor(Color.parseColor("#2F81F7"));
        btnBg.setCornerRadius(dp(10));
        btnAddFirst.setBackground(btnBg);
        btnAddFirst.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, dp(44)));
        btnAddFirst.setOnClickListener(v -> openDelegateFormDialog(null));
        card.addView(btnAddFirst);

        return card;
    }

    private View buildDelegateCard(DelegateSession.DelegateProfile profile) {
        LinearLayout card = makeCardContainer();
        card.setClickable(true);
        card.setFocusable(true);
        card.setOnClickListener(v -> openDelegateDashboard(profile));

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

        row.addView(infoCol);

        Button btnEdit = makeSmallActionButton("✎", "#21262D", "#C9D1D9");
        LinearLayout.LayoutParams editLp = new LinearLayout.LayoutParams(dp(36), dp(36));
        editLp.leftMargin = dp(8);
        btnEdit.setLayoutParams(editLp);
        btnEdit.setOnClickListener(v -> openDelegateFormDialog(profile));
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

    private void confirmDeleteDelegate(DelegateSession.DelegateProfile profile) {
        new AlertDialog.Builder(this)
                .setTitle("Delete Delegate")
                .setMessage("Remove \"" + profile.getDisplayTitle() + "\" from this phone?")
                .setPositiveButton("Delete", (dlg, which) -> {
                    String oldUrl = profile.serverUrl;
                    String oldToken = profile.token;
                    session.removeProfile(profile.id);
                    renderProfiles();
                    if (oldUrl != null && !oldUrl.isEmpty() && oldToken != null && !oldToken.isEmpty()) {
                        new Thread(() -> apiClient.logout(oldUrl, oldToken)).start();
                    }
                    Toast.makeText(this, "Delegate removed", Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton("Cancel", null)
                .show();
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
            Button btnPositive = dlg.getButton(AlertDialog.BUTTON_POSITIVE);
            Button btnNegative = dlg.getButton(AlertDialog.BUTTON_NEGATIVE);
            btnPositive.setOnClickListener(v -> {
                String rawUrl = inpUrl.getText().toString().trim();
                String delegateNameOrTopic = inpDelegateName.getText().toString().trim();
                String user = inpUser.getText().toString().trim();
                String pass = inpPass.getText().toString();

                if (rawUrl.isEmpty() || delegateNameOrTopic.isEmpty() || user.isEmpty() || pass.isEmpty()) {
                    txtErr.setText("Server address, delegate name/topic, username, and password are all required.");
                    txtErr.setVisibility(View.VISIBLE);
                    return;
                }

                String normalizedUrl = DelegateApiClient.normalizeBaseUrl(rawUrl);

                boolean credentialsUnchanged = isEdit
                        && normalizedUrl.equalsIgnoreCase(DelegateApiClient.normalizeBaseUrl(existing.serverUrl))
                        && delegateNameOrTopic.equals(initialDelegateField)
                        && user.equals(existing.username)
                        && pass.equals(existing.password != null ? existing.password : "")
                        && existing.token != null && !existing.token.isEmpty();
                if (credentialsUnchanged) {
                    existing.iconKey = selectedIcon[0];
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

                            target.serverUrl = normalizedUrl;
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
