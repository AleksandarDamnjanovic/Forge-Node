package com.aleksandar_damnjanovic.forge_node_delegate;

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

import androidx.appcompat.app.AppCompatActivity;

import org.json.JSONObject;

public class LoginActivity extends AppCompatActivity {

    private DelegateSession session;
    private final DelegateApiClient apiClient = new DelegateApiClient();

    private EditText inpServerUrl;
    private EditText inpUsername;
    private EditText inpPassword;
    private CheckBox chkRemember;
    private TextView txtError;
    private Button btnSignIn;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        session = new DelegateSession(this);

        if (session.isLoggedIn()) {
            openDashboard();
            return;
        }

        buildUi();
    }

    private void buildUi() {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(Color.parseColor("#0D1117"));

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER);
        root.setPadding(dp(24), dp(36), dp(24), dp(36));

        ImageView icon = new ImageView(this);
        icon.setImageResource(R.drawable.ic_delegate);
        LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(dp(92), dp(92));
        iconLp.bottomMargin = dp(14);
        icon.setLayoutParams(iconLp);
        root.addView(icon);

        TextView title = new TextView(this);
        title.setText("FN Delegate");
        title.setTextColor(Color.parseColor("#F0F6FC"));
        title.setTextSize(26);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setGravity(Gravity.CENTER);
        root.addView(title);

        TextView subtitle = new TextView(this);
        subtitle.setText("Sign in to access your controls and sensors");
        subtitle.setTextColor(Color.parseColor("#8B949E"));
        subtitle.setTextSize(13.5f);
        subtitle.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        subLp.topMargin = dp(4);
        subLp.bottomMargin = dp(24);
        subtitle.setLayoutParams(subLp);
        root.addView(subtitle);

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(20), dp(22), dp(20), dp(22));
        GradientDrawable cardBg = new GradientDrawable();
        cardBg.setColor(Color.parseColor("#161B22"));
        cardBg.setCornerRadius(dp(16));
        cardBg.setStroke(dp(1), Color.parseColor("#30363D"));
        card.setBackground(cardBg);
        LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        card.setLayoutParams(cardLp);

        card.addView(makeLabel("Server Address"));
        inpServerUrl = makeInput("https://your-server:10011", InputType.TYPE_TEXT_VARIATION_URI);
        inpServerUrl.setText(session.getServerUrl());
        card.addView(inpServerUrl);

        card.addView(makeLabel("Username"));
        inpUsername = makeInput("Delegate username", InputType.TYPE_CLASS_TEXT);
        inpUsername.setText(session.getUsername());
        card.addView(inpUsername);

        card.addView(makeLabel("Password"));
        inpPassword = makeInput("Password", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        card.addView(inpPassword);

        chkRemember = new CheckBox(this);
        chkRemember.setText("Remember server & username");
        chkRemember.setTextColor(Color.parseColor("#C9D1D9"));
        chkRemember.setChecked(session.isRemembered());
        LinearLayout.LayoutParams chkLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        chkLp.topMargin = dp(10);
        chkRemember.setLayoutParams(chkLp);
        card.addView(chkRemember);

        txtError = new TextView(this);
        txtError.setTextColor(Color.parseColor("#F85149"));
        txtError.setTextSize(13);
        txtError.setVisibility(View.GONE);
        LinearLayout.LayoutParams errLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        errLp.topMargin = dp(10);
        txtError.setLayoutParams(errLp);
        card.addView(txtError);

        btnSignIn = new Button(this);
        btnSignIn.setText("Sign In");
        btnSignIn.setAllCaps(false);
        btnSignIn.setTextColor(Color.WHITE);
        btnSignIn.setTextSize(15);
        btnSignIn.setTypeface(Typeface.DEFAULT_BOLD);
        GradientDrawable btnBg = new GradientDrawable();
        btnBg.setColor(Color.parseColor("#2F81F7"));
        btnBg.setCornerRadius(dp(10));
        btnSignIn.setBackground(btnBg);
        LinearLayout.LayoutParams btnLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(48));
        btnLp.topMargin = dp(18);
        btnSignIn.setLayoutParams(btnLp);
        btnSignIn.setOnClickListener(v -> attemptLogin());
        card.addView(btnSignIn);

        root.addView(card);
        scroll.addView(root);
        setContentView(scroll);
    }

    private void attemptLogin() {
        String url = inpServerUrl.getText().toString().trim();
        String user = inpUsername.getText().toString().trim();
        String pass = inpPassword.getText().toString();

        if (url.isEmpty() || user.isEmpty() || pass.isEmpty()) {
            showError("Please enter server address, username, and password.");
            return;
        }

        txtError.setVisibility(View.GONE);
        btnSignIn.setEnabled(false);
        btnSignIn.setText("Signing in...");

        new Thread(() -> {
            try {
                JSONObject resp = apiClient.login(url, user, pass);
                String token = resp.getString("token");
                JSONObject delegate = resp.getJSONObject("delegate");
                runOnUiThread(() -> {
                    session.saveLogin(
                            DelegateApiClient.normalizeBaseUrl(url),
                            user,
                            token,
                            delegate.toString(),
                            chkRemember.isChecked()
                    );
                    openDashboard();
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    btnSignIn.setEnabled(true);
                    btnSignIn.setText("Sign In");
                    showError(e.getMessage() != null ? e.getMessage() : "Login failed");
                });
            }
        }).start();
    }

    private void showError(String msg) {
        txtError.setText(msg);
        txtError.setVisibility(View.VISIBLE);
    }

    private void openDashboard() {
        startActivity(new Intent(this, DelegateDashboardActivity.class));
        finish();
    }

    private TextView makeLabel(String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextColor(Color.parseColor("#8B949E"));
        tv.setTextSize(12.5f);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(12);
        lp.bottomMargin = dp(5);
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
        et.setPadding(dp(14), dp(12), dp(14), dp(12));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.parseColor("#0D1117"));
        bg.setCornerRadius(dp(10));
        bg.setStroke(dp(1), Color.parseColor("#30363D"));
        et.setBackground(bg);
        return et;
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
