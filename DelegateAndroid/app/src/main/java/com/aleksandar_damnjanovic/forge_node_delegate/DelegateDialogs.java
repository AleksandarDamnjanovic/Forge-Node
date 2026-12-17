package com.aleksandar_damnjanovic.forge_node_delegate;

import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.content.res.ColorStateList;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.List;

public final class DelegateDialogs {

    public static final class OptionItem {
        public final int iconRes;
        public final String tintHex;
        public final String iconBgHex;
        public final String title;
        public final String subtitle;

        public OptionItem(int iconRes, String tintHex, String iconBgHex, String title, String subtitle) {
            this.iconRes = iconRes;
            this.tintHex = tintHex;
            this.iconBgHex = iconBgHex;
            this.title = title;
            this.subtitle = subtitle == null ? "" : subtitle;
        }
    }

    public interface OnOptionSelected {
        void onSelected(int index);
    }

    private DelegateDialogs() {
    }

    public static void showOptionListDialog(
            Context ctx,
            String title,
            String subtitle,
            List<OptionItem> items,
            String cancelLabel,
            OnOptionSelected listener
    ) {
        final float d = ctx.getResources().getDisplayMetrics().density;

        LinearLayout outerCard = new LinearLayout(ctx);
        outerCard.setOrientation(LinearLayout.VERTICAL);
        outerCard.setPadding(dp(d, 18), dp(d, 18), dp(d, 18), dp(d, 16));
        GradientDrawable cardBg = new GradientDrawable();
        cardBg.setColor(Color.parseColor(DelegateTheme.BG_PANEL));
        cardBg.setCornerRadius(dp(d, 18));
        cardBg.setStroke(dp(d, 1), Color.parseColor(DelegateTheme.BORDER));
        outerCard.setBackground(cardBg);

        TextView tvTitle = new TextView(ctx);
        tvTitle.setText(title);
        tvTitle.setTextColor(Color.parseColor(DelegateTheme.TEXT_MAIN));
        tvTitle.setTextSize(17.5f);
        tvTitle.setTypeface(Typeface.DEFAULT_BOLD);
        outerCard.addView(tvTitle);

        if (subtitle != null && !subtitle.trim().isEmpty()) {
            TextView tvSub = new TextView(ctx);
            tvSub.setText(subtitle);
            tvSub.setTextColor(Color.parseColor(DelegateTheme.TEXT_MUTED));
            tvSub.setTextSize(12.5f);
            LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            subLp.topMargin = dp(d, 4);
            tvSub.setLayoutParams(subLp);
            outerCard.addView(tvSub);
        }

        View divider = new View(ctx);
        divider.setBackgroundColor(Color.parseColor(DelegateTheme.BORDER));
        LinearLayout.LayoutParams divLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(d, 1));
        divLp.topMargin = dp(d, 12);
        divLp.bottomMargin = dp(d, 12);
        divider.setLayoutParams(divLp);
        outerCard.addView(divider);

        ScrollView listScroll = new ScrollView(ctx);
        LinearLayout listCol = new LinearLayout(ctx);
        listCol.setOrientation(LinearLayout.VERTICAL);

        final AlertDialog[] holder = new AlertDialog[1];

        for (int i = 0; i < items.size(); i++) {
            final int idx = i;
            OptionItem item = items.get(i);

            LinearLayout rowCard = new LinearLayout(ctx);
            rowCard.setOrientation(LinearLayout.HORIZONTAL);
            rowCard.setGravity(Gravity.CENTER_VERTICAL);
            rowCard.setPadding(dp(d, 12), dp(d, 11), dp(d, 12), dp(d, 11));
            rowCard.setClickable(true);
            rowCard.setFocusable(true);

            GradientDrawable rowBg = new GradientDrawable();
            rowBg.setColor(Color.parseColor(DelegateTheme.BG_CARD_ALT));
            rowBg.setCornerRadius(dp(d, 14));
            rowBg.setStroke(dp(d, 1), Color.parseColor(DelegateTheme.BORDER));
            RippleDrawable ripple = new RippleDrawable(
                    ColorStateList.valueOf(Color.parseColor(DelegateTheme.BG_HOVER)),
                    rowBg,
                    null
            );
            rowCard.setBackground(ripple);

            LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            if (i < items.size() - 1) {
                rowLp.bottomMargin = dp(d, 8);
            }
            rowCard.setLayoutParams(rowLp);

            ImageView iv = new ImageView(ctx);
            iv.setImageResource(item.iconRes);
            int pad = dp(d, 7);
            iv.setPadding(pad, pad, pad, pad);
            GradientDrawable iconBg = new GradientDrawable();
            iconBg.setColor(Color.parseColor(item.iconBgHex));
            iconBg.setCornerRadius(dp(d, 10));
            iconBg.setStroke(dp(d, 1), Color.parseColor(DelegateTheme.BORDER));
            iv.setBackground(iconBg);
            LinearLayout.LayoutParams ivLp = new LinearLayout.LayoutParams(dp(d, 40), dp(d, 40));
            ivLp.rightMargin = dp(d, 12);
            iv.setLayoutParams(ivLp);
            rowCard.addView(iv);

            LinearLayout textCol = new LinearLayout(ctx);
            textCol.setOrientation(LinearLayout.VERTICAL);
            textCol.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

            TextView tvRowTitle = new TextView(ctx);
            tvRowTitle.setText(item.title);
            tvRowTitle.setTextColor(Color.parseColor(DelegateTheme.TEXT_MAIN));
            tvRowTitle.setTextSize(14.5f);
            tvRowTitle.setTypeface(Typeface.DEFAULT_BOLD);
            textCol.addView(tvRowTitle);

            if (!item.subtitle.isEmpty()) {
                TextView tvRowSub = new TextView(ctx);
                tvRowSub.setText(item.subtitle);
                tvRowSub.setTextColor(Color.parseColor(DelegateTheme.TEXT_MUTED));
                tvRowSub.setTextSize(12f);
                LinearLayout.LayoutParams rsLp = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                rsLp.topMargin = dp(d, 2);
                tvRowSub.setLayoutParams(rsLp);
                textCol.addView(tvRowSub);
            }
            rowCard.addView(textCol);

            TextView chevron = new TextView(ctx);
            chevron.setText("›");
            chevron.setTextColor(Color.parseColor(DelegateTheme.TEXT_DIM));
            chevron.setTextSize(20f);
            chevron.setPadding(dp(d, 8), 0, dp(d, 2), 0);
            rowCard.addView(chevron);

            rowCard.setOnClickListener(v -> {
                if (holder[0] != null) {
                    holder[0].dismiss();
                }
                if (listener != null) {
                    listener.onSelected(idx);
                }
            });

            listCol.addView(rowCard);
        }

        listScroll.addView(listCol);
        LinearLayout.LayoutParams scrollLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f);
        listScroll.setLayoutParams(scrollLp);
        outerCard.addView(listScroll);

        Button btnClose = new Button(ctx);
        btnClose.setText(cancelLabel != null && !cancelLabel.isEmpty() ? cancelLabel : "Cancel");
        btnClose.setAllCaps(false);
        btnClose.setTextColor(Color.parseColor(DelegateTheme.TEXT_MAIN));
        btnClose.setTextSize(13.5f);
        btnClose.setTypeface(Typeface.DEFAULT_BOLD);
        GradientDrawable btnBg = new GradientDrawable();
        btnBg.setColor(Color.parseColor(DelegateTheme.BG_HOVER));
        btnBg.setCornerRadius(dp(d, 10));
        btnBg.setStroke(dp(d, 1), Color.parseColor(DelegateTheme.BORDER));
        btnClose.setBackground(btnBg);
        LinearLayout.LayoutParams closeLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(d, 42));
        closeLp.topMargin = dp(d, 14);
        btnClose.setLayoutParams(closeLp);
        btnClose.setOnClickListener(v -> {
            if (holder[0] != null) {
                holder[0].dismiss();
            }
        });
        outerCard.addView(btnClose);

        AlertDialog dlg = new AlertDialog.Builder(ctx)
                .setView(outerCard)
                .create();
        holder[0] = dlg;
        dlg.show();
        Window w = dlg.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        }
    }

    public static void showConfirmDialog(
            Context ctx,
            int iconRes,
            String tintHex,
            String iconBgHex,
            String title,
            String message,
            String confirmLabel,
            String confirmBgHex,
            Runnable onConfirm
    ) {
        final float d = ctx.getResources().getDisplayMetrics().density;

        LinearLayout outerCard = new LinearLayout(ctx);
        outerCard.setOrientation(LinearLayout.VERTICAL);
        outerCard.setPadding(dp(d, 18), dp(d, 18), dp(d, 18), dp(d, 16));
        GradientDrawable cardBg = new GradientDrawable();
        cardBg.setColor(Color.parseColor(DelegateTheme.BG_PANEL));
        cardBg.setCornerRadius(dp(d, 18));
        cardBg.setStroke(dp(d, 1), Color.parseColor(DelegateTheme.BORDER));
        outerCard.setBackground(cardBg);

        LinearLayout headerRow = new LinearLayout(ctx);
        headerRow.setOrientation(LinearLayout.HORIZONTAL);
        headerRow.setGravity(Gravity.CENTER_VERTICAL);

        ImageView iv = new ImageView(ctx);
        iv.setImageResource(iconRes);
        int pad = dp(d, 7);
        iv.setPadding(pad, pad, pad, pad);
        GradientDrawable iconBg = new GradientDrawable();
        iconBg.setColor(Color.parseColor(iconBgHex));
        iconBg.setCornerRadius(dp(d, 10));
        iconBg.setStroke(dp(d, 1), Color.parseColor(DelegateTheme.BORDER));
        iv.setBackground(iconBg);
        LinearLayout.LayoutParams ivLp = new LinearLayout.LayoutParams(dp(d, 38), dp(d, 38));
        ivLp.rightMargin = dp(d, 12);
        iv.setLayoutParams(ivLp);
        headerRow.addView(iv);

        TextView tvTitle = new TextView(ctx);
        tvTitle.setText(title);
        tvTitle.setTextColor(Color.parseColor(DelegateTheme.TEXT_MAIN));
        tvTitle.setTextSize(17f);
        tvTitle.setTypeface(Typeface.DEFAULT_BOLD);
        tvTitle.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        headerRow.addView(tvTitle);
        outerCard.addView(headerRow);

        TextView tvMsg = new TextView(ctx);
        tvMsg.setText(message);
        tvMsg.setTextColor(Color.parseColor(DelegateTheme.TEXT_MUTED));
        tvMsg.setTextSize(13.5f);
        LinearLayout.LayoutParams msgLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        msgLp.topMargin = dp(d, 12);
        msgLp.bottomMargin = dp(d, 16);
        tvMsg.setLayoutParams(msgLp);
        outerCard.addView(tvMsg);

        LinearLayout btnRow = new LinearLayout(ctx);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);

        final AlertDialog[] holder = new AlertDialog[1];

        Button btnCancel = new Button(ctx);
        btnCancel.setText("Cancel");
        btnCancel.setAllCaps(false);
        btnCancel.setTextColor(Color.parseColor(DelegateTheme.TEXT_MAIN));
        btnCancel.setTextSize(13.5f);
        btnCancel.setTypeface(Typeface.DEFAULT_BOLD);
        GradientDrawable cancelBg = new GradientDrawable();
        cancelBg.setColor(Color.parseColor(DelegateTheme.BG_HOVER));
        cancelBg.setCornerRadius(dp(d, 10));
        cancelBg.setStroke(dp(d, 1), Color.parseColor(DelegateTheme.BORDER));
        btnCancel.setBackground(cancelBg);
        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(0, dp(d, 42), 1f);
        cLp.rightMargin = dp(d, 8);
        btnCancel.setLayoutParams(cLp);
        btnCancel.setOnClickListener(v -> {
            if (holder[0] != null) holder[0].dismiss();
        });
        btnRow.addView(btnCancel);

        Button btnOk = new Button(ctx);
        btnOk.setText(confirmLabel);
        btnOk.setAllCaps(false);
        btnOk.setTextColor(Color.WHITE);
        btnOk.setTextSize(13.5f);
        btnOk.setTypeface(Typeface.DEFAULT_BOLD);
        GradientDrawable okBg = new GradientDrawable();
        okBg.setColor(Color.parseColor(confirmBgHex));
        okBg.setCornerRadius(dp(d, 10));
        btnOk.setBackground(okBg);
        btnOk.setLayoutParams(new LinearLayout.LayoutParams(0, dp(d, 42), 1f));
        btnOk.setOnClickListener(v -> {
            if (holder[0] != null) holder[0].dismiss();
            if (onConfirm != null) onConfirm.run();
        });
        btnRow.addView(btnOk);

        outerCard.addView(btnRow);

        AlertDialog dlg = new AlertDialog.Builder(ctx)
                .setView(outerCard)
                .create();
        holder[0] = dlg;
        dlg.show();
        Window w = dlg.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        }
    }

    public static void applyDarkTheme(AlertDialog dlg, Context ctx) {
        applyLightTheme(dlg, ctx);
    }

    public static void applyLightTheme(AlertDialog dlg, Context ctx) {
        if (dlg == null || ctx == null) return;
        float d = ctx.getResources().getDisplayMetrics().density;
        Window w = dlg.getWindow();
        if (w != null) {
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(Color.parseColor(DelegateTheme.BG_PANEL));
            bg.setCornerRadius(dp(d, 18));
            bg.setStroke(dp(d, 1), Color.parseColor(DelegateTheme.BORDER));
            w.setBackgroundDrawable(bg);
        }
        int titleId = ctx.getResources().getIdentifier("alertTitle", "id", "android");
        if (titleId != 0) {
            View titleView = dlg.findViewById(titleId);
            if (titleView instanceof TextView tv) {
                tv.setTextColor(Color.parseColor(DelegateTheme.TEXT_MAIN));
            }
        }
        View msgView = dlg.findViewById(android.R.id.message);
        if (msgView instanceof TextView tv) {
            tv.setTextColor(Color.parseColor(DelegateTheme.TEXT_MUTED));
        }
        Button pos = dlg.getButton(AlertDialog.BUTTON_POSITIVE);
        if (pos != null) {
            pos.setTextColor(Color.parseColor(DelegateTheme.PRIMARY));
            pos.setTypeface(Typeface.DEFAULT_BOLD);
            pos.setAllCaps(false);
        }
        Button neg = dlg.getButton(AlertDialog.BUTTON_NEGATIVE);
        if (neg != null) {
            neg.setTextColor(Color.parseColor(DelegateTheme.TEXT_MUTED));
            neg.setAllCaps(false);
        }
        Button neu = dlg.getButton(AlertDialog.BUTTON_NEUTRAL);
        if (neu != null) {
            neu.setTextColor(Color.parseColor(DelegateTheme.TEXT_MAIN));
            neu.setAllCaps(false);
        }
    }

    private static int dp(float d, int v) {
        return Math.round(v * d);
    }
}
