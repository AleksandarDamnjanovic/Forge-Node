package com.aleksandar_damnjanovic.forge_node_delegate;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;

import androidx.appcompat.widget.TooltipCompat;

/**
 * Frosted Bento Light (Default) palette, Frosted Bento UI style geometry,
 * and Papirus icon helpers matching the Forge Node Web App defaults.
 */
public final class DelegateTheme {

    public static final String BG_APP = "#EEF3FB";
    public static final String BG_PANEL = "#FFFFFF";
    public static final String BG_CARD = "#FFFFFF";
    public static final String BG_CARD_ALT = "#F5F8FD";
    public static final String BG_INPUT = "#F6F8FC";
    public static final String BG_HOVER = "#E7EFFD";
    public static final String BG_SELECTED = "#DBEAFE";
    public static final String BORDER = "#CFD9E6";
    public static final String BORDER_STRONG = "#BAC6D6";
    public static final String BORDER_FOCUS = "#2F81F7";
    public static final String TEXT_MAIN = "#151B26";
    public static final String TEXT_MUTED = "#566376";
    public static final String TEXT_DIM = "#818FA3";
    public static final String PRIMARY = "#2F81F7";
    public static final String PRIMARY_HOVER = "#1F6FEB";
    public static final String SUCCESS = "#2EA043";
    public static final String WARNING = "#C68611";
    public static final String DANGER = "#E5484D";
    public static final String PURPLE = "#8957E5";
    public static final String CYAN = "#1B9AAA";
    public static final String ORANGE = "#D96B27";

    public static final String BADGE_BLUE_BG = "#E8F1FE";
    public static final String BADGE_GREEN_BG = "#E7F6EC";
    public static final String BADGE_PURPLE_BG = "#F1ECFC";
    public static final String BADGE_CYAN_BG = "#E6F6F8";
    public static final String BADGE_AMBER_BG = "#FDF3E2";
    public static final String BADGE_RED_BG = "#FDECEC";
    public static final String BADGE_SLATE_BG = "#EEF2F7";

    public static final float CARD_RADIUS_DP = 18f;
    public static final float SUBCARD_RADIUS_DP = 14f;
    public static final float BTN_RADIUS_DP = 10f;

    private DelegateTheme() {
    }

    public static void applyLightSystemBars(Activity activity) {
        if (activity == null) return;
        Window window = activity.getWindow();
        if (window == null) return;
        window.setStatusBarColor(Color.parseColor(BG_PANEL));
        window.setNavigationBarColor(Color.parseColor(BG_PANEL));
        View decor = window.getDecorView();
        if (decor != null) {
            int flags = decor.getSystemUiVisibility();
            flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
            decor.setSystemUiVisibility(flags);
        }
    }

    public static void styleSurface(View view, String bgHex, String borderHex, float radiusDp, int borderDp, float elevationDp) {
        float d = view.getResources().getDisplayMetrics().density;
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(Color.parseColor(bgHex));
        gd.setCornerRadius(radiusDp * d);
        if (borderHex != null && borderDp > 0) {
            gd.setStroke(Math.round(borderDp * d), Color.parseColor(borderHex));
        }
        view.setBackground(gd);
        if (elevationDp > 0f) {
            view.setElevation(elevationDp * d);
        }
    }

    public static ImageView makePapirusIconButton(
            Context ctx,
            int drawableRes,
            String tooltip,
            String bgHex,
            String borderHex,
            int widthDp,
            int heightDp,
            int padDp
    ) {
        float d = ctx.getResources().getDisplayMetrics().density;
        ImageView iv = new ImageView(ctx);
        iv.setImageResource(drawableRes);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        int p = Math.round(padDp * d);
        iv.setPadding(p, p, p, p);
        iv.setContentDescription(tooltip);
        TooltipCompat.setTooltipText(iv, tooltip);
        iv.setClickable(true);
        iv.setFocusable(true);
        styleSurface(iv, bgHex, borderHex, BTN_RADIUS_DP, borderHex != null ? 1 : 0, 1f);
        if (widthDp > 0) {
            iv.setLayoutParams(new LinearLayout.LayoutParams(Math.round(widthDp * d), Math.round(heightDp * d)));
        }
        return iv;
    }

    public static FrameLayout makePrimaryPapirusButton(
            Context ctx,
            int drawableRes,
            String tooltip,
            String bgHex,
            int widthDp,
            int heightDp
    ) {
        float d = ctx.getResources().getDisplayMetrics().density;
        FrameLayout wrap = new FrameLayout(ctx);
        wrap.setClickable(true);
        wrap.setFocusable(true);
        wrap.setContentDescription(tooltip);
        TooltipCompat.setTooltipText(wrap, tooltip);
        styleSurface(wrap, bgHex, null, BTN_RADIUS_DP, 0, 2f);
        if (widthDp > 0) {
            wrap.setLayoutParams(new LinearLayout.LayoutParams(Math.round(widthDp * d), Math.round(heightDp * d)));
        }

        ImageView iv = new ImageView(ctx);
        iv.setImageResource(drawableRes);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        int pad = Math.round(3 * d);
        iv.setPadding(pad, pad, pad, pad);
        iv.setTag("papirus_inner_icon");
        GradientDrawable innerBg = new GradientDrawable();
        innerBg.setColor(0xECFFFFFF);
        innerBg.setCornerRadius(6f * d);
        iv.setBackground(innerBg);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(Math.round(24 * d), Math.round(24 * d), Gravity.CENTER);
        wrap.addView(iv, lp);
        return wrap;
    }
}
