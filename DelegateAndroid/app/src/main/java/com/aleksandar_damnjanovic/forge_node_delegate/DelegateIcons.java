package com.aleksandar_damnjanovic.forge_node_delegate;

import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Built-in free Material-style vector icon set for delegate profiles.
 */
public final class DelegateIcons {

    public static final String DEFAULT_KEY = "home";

    public interface OnIconSelected {
        void onSelected(String iconKey);
    }

    public static final class IconOption {
        public final String key;
        public final String label;
        public final int drawableRes;
        public final String tintHex;
        public final String bgHex;

        public IconOption(String key, String label, int drawableRes, String tintHex, String bgHex) {
            this.key = key;
            this.label = label;
            this.drawableRes = drawableRes;
            this.tintHex = tintHex;
            this.bgHex = bgHex;
        }
    }

    public static final List<IconOption> ALL = Collections.unmodifiableList(Arrays.asList(
            new IconOption("home", "Home", R.drawable.ic_del_home, "#58A6FF", "#1B2E4B"),
            new IconOption("light", "Lighting", R.drawable.ic_del_light, "#F2CC60", "#332914"),
            new IconOption("thermostat", "Climate", R.drawable.ic_del_thermostat, "#F97316", "#362015"),
            new IconOption("bolt", "Power", R.drawable.ic_del_bolt, "#E3B341", "#302612"),
            new IconOption("water", "Water", R.drawable.ic_del_water, "#38BDF8", "#142E3D"),
            new IconOption("fan", "Air / Fan", R.drawable.ic_del_fan, "#56D4DD", "#132E33"),
            new IconOption("garage", "Garage", R.drawable.ic_del_garage, "#A371F7", "#2B1E40"),
            new IconOption("garden", "Garden", R.drawable.ic_del_garden, "#3FB950", "#173024"),
            new IconOption("security", "Security", R.drawable.ic_del_security, "#F85149", "#38181A"),
            new IconOption("lock", "Access", R.drawable.ic_del_lock, "#FF7B72", "#361C1B"),
            new IconOption("factory", "Workshop", R.drawable.ic_del_factory, "#C9D1D9", "#21262D"),
            new IconOption("server", "System", R.drawable.ic_del_server, "#79C0FF", "#172A40"),
            new IconOption("room", "Room", R.drawable.ic_del_room, "#D2A8FF", "#281E3B"),
            new IconOption("kitchen", "Kitchen", R.drawable.ic_del_kitchen, "#FFA657", "#362314"),
            new IconOption("solar", "Solar", R.drawable.ic_del_solar, "#FACC15", "#332B12"),
            new IconOption("tune", "Controls", R.drawable.ic_del_tune, "#A371F7", "#2B1E40"),
            new IconOption("camera", "Camera", R.drawable.ic_del_camera, "#39C5CF", "#122D33"),
            new IconOption("speaker", "Audio", R.drawable.ic_del_speaker, "#A371F7", "#281E3B"),
            new IconOption("wifi", "Network", R.drawable.ic_del_wifi, "#58A6FF", "#1B2E4B"),
            new IconOption("battery", "Battery", R.drawable.ic_del_battery, "#3FB950", "#173024"),
            new IconOption("bell", "Alarm", R.drawable.ic_del_bell, "#F85149", "#38181A"),
            new IconOption("fire", "Heating", R.drawable.ic_del_fire, "#F97316", "#362015"),
            new IconOption("snow", "Cooling", R.drawable.ic_del_snow, "#38BDF8", "#142E3D"),
            new IconOption("cloud", "Weather", R.drawable.ic_del_cloud, "#79C0FF", "#172A40"),
            new IconOption("car", "Vehicle", R.drawable.ic_del_car, "#58A6FF", "#1B2E4B"),
            new IconOption("tv", "Display", R.drawable.ic_del_tv, "#D2A8FF", "#281E3B"),
            new IconOption("clock", "Timer", R.drawable.ic_del_clock, "#E3B341", "#302612"),
            new IconOption("gauge", "Meter", R.drawable.ic_del_gauge, "#56D4DD", "#132E33"),
            new IconOption("cpu", "MCU / Chip", R.drawable.ic_del_cpu, "#79C0FF", "#172A40"),
            new IconOption("robot", "Automation", R.drawable.ic_del_robot, "#A371F7", "#2B1E40"),
            new IconOption("bed", "Bedroom", R.drawable.ic_del_bed, "#D2A8FF", "#281E3B"),
            new IconOption("office", "Office", R.drawable.ic_del_office, "#C9D1D9", "#21262D"),
            new IconOption("warehouse", "Storage", R.drawable.ic_del_warehouse, "#FFA657", "#362314"),
            new IconOption("window", "Blinds", R.drawable.ic_del_window, "#38BDF8", "#142E3D"),
            new IconOption("plug", "Outlet", R.drawable.ic_del_plug, "#FACC15", "#332B12"),
            new IconOption("palette", "RGB Color", R.drawable.ic_del_palette, "#FF7B72", "#361C1B"),
            new IconOption("moon", "Night Mode", R.drawable.ic_del_moon, "#A371F7", "#2B1E40"),
            new IconOption("key", "Key / Gate", R.drawable.ic_del_key, "#F2CC60", "#332914"),
            new IconOption("pump", "Valve / Pump", R.drawable.ic_del_pump, "#56D4DD", "#132E33"),
            new IconOption("antenna", "Telemetry", R.drawable.ic_del_antenna, "#3FB950", "#173024")
    ));

    private DelegateIcons() {
    }

    public static IconOption resolve(String key) {
        if (key != null && !key.trim().isEmpty()) {
            String needle = key.trim();
            for (IconOption opt : ALL) {
                if (opt.key.equals(needle)) {
                    return opt;
                }
            }
        }
        return ALL.get(0);
    }

    public static ImageView createBadgeView(Context ctx, String iconKey, int sizeDp) {
        ImageView iv = new ImageView(ctx);
        applyIcon(iv, iconKey, sizeDp);
        return iv;
    }

    public static void applyIcon(ImageView iv, String iconKey, int sizeDp) {
        IconOption opt = resolve(iconKey);
        int pad = dp(ctxDensity(iv.getContext()), Math.max(6, sizeDp / 4));
        iv.setImageResource(opt.drawableRes);
        iv.setColorFilter(Color.parseColor(opt.tintHex));
        iv.setPadding(pad, pad, pad, pad);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.parseColor(opt.bgHex));
        bg.setCornerRadius(dp(ctxDensity(iv.getContext()), Math.max(8, sizeDp / 4)));
        bg.setStroke(dp(ctxDensity(iv.getContext()), 1), Color.parseColor("#30363D"));
        iv.setBackground(bg);
    }

    private static final class NestedIconScrollView extends ScrollView {
        private float downY;
        private float lastY;
        private final int touchSlop;

        NestedIconScrollView(Context ctx) {
            super(ctx);
            this.touchSlop = android.view.ViewConfiguration.get(ctx).getScaledTouchSlop();
        }

        @Override
        public boolean dispatchTouchEvent(MotionEvent ev) {
            int action = ev.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                downY = ev.getY();
                lastY = downY;
                if (getParent() != null) {
                    getParent().requestDisallowInterceptTouchEvent(
                            canScrollVertically(1) || canScrollVertically(-1));
                }
            } else if (action == MotionEvent.ACTION_MOVE) {
                float curY = ev.getY();
                float stepDy = lastY - curY;
                float totalDy = downY - curY;
                lastY = curY;
                if (getParent() != null) {
                    if (Math.abs(totalDy) >= touchSlop && Math.abs(stepDy) > 0.5f) {
                        int dir = stepDy > 0 ? 1 : -1;
                        getParent().requestDisallowInterceptTouchEvent(canScrollVertically(dir));
                    } else {
                        getParent().requestDisallowInterceptTouchEvent(
                                canScrollVertically(1) || canScrollVertically(-1));
                    }
                }
            } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                if (getParent() != null) {
                    getParent().requestDisallowInterceptTouchEvent(false);
                }
            }
            return super.dispatchTouchEvent(ev);
        }
    }

    public static View buildInlinePickerGrid(Context ctx, String initialKey, OnIconSelected listener) {
        final float density = ctxDensity(ctx);
        View grid = buildGridView(ctx, initialKey, listener);

        LinearLayout frame = new LinearLayout(ctx);
        frame.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable boxBg = new GradientDrawable();
        boxBg.setColor(Color.parseColor("#161B22"));
        boxBg.setCornerRadius(dp(density, 10));
        boxBg.setStroke(dp(density, 1), Color.parseColor("#30363D"));
        frame.setBackground(boxBg);
        frame.setPadding(dp(density, 6), dp(density, 6), dp(density, 6), dp(density, 6));

        NestedIconScrollView boxScroll = new NestedIconScrollView(ctx);
        boxScroll.setVerticalScrollBarEnabled(true);
        boxScroll.setScrollbarFadingEnabled(false);
        boxScroll.setOverScrollMode(View.OVER_SCROLL_ALWAYS);
        boxScroll.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(density, 224)));
        boxScroll.addView(grid);
        frame.addView(boxScroll);
        return frame;
    }

    private static View buildGridView(Context ctx, String initialKey, OnIconSelected listener) {
        final float density = ctxDensity(ctx);
        final String[] selected = {resolve(initialKey).key};

        LinearLayout grid = new LinearLayout(ctx);
        grid.setOrientation(LinearLayout.VERTICAL);

        final int columns = 4;
        final LinearLayout[] cellHolders = new LinearLayout[ALL.size()];

        Runnable refreshSelection = () -> {
            for (int i = 0; i < ALL.size(); i++) {
                IconOption opt = ALL.get(i);
                LinearLayout cell = cellHolders[i];
                if (cell == null) continue;
                boolean isSel = opt.key.equals(selected[0]);
                GradientDrawable bg = new GradientDrawable();
                bg.setColor(Color.parseColor(isSel ? "#1C2D42" : "#0D1117"));
                bg.setCornerRadius(dp(density, 10));
                bg.setStroke(dp(density, isSel ? 2 : 1), Color.parseColor(isSel ? "#2F81F7" : "#30363D"));
                cell.setBackground(bg);
            }
        };

        for (int rowStart = 0; rowStart < ALL.size(); rowStart += columns) {
            LinearLayout row = new LinearLayout(ctx);
            row.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            rowLp.bottomMargin = dp(density, 6);
            row.setLayoutParams(rowLp);

            for (int c = 0; c < columns; c++) {
                int idx = rowStart + c;
                if (idx >= ALL.size()) {
                    View spacer = new View(ctx);
                    spacer.setLayoutParams(new LinearLayout.LayoutParams(0, 1, 1f));
                    row.addView(spacer);
                    continue;
                }
                IconOption opt = ALL.get(idx);
                LinearLayout cell = new LinearLayout(ctx);
                cell.setOrientation(LinearLayout.VERTICAL);
                cell.setGravity(Gravity.CENTER_HORIZONTAL);
                cell.setPadding(dp(density, 4), dp(density, 8), dp(density, 4), dp(density, 6));
                LinearLayout.LayoutParams cellLp = new LinearLayout.LayoutParams(
                        0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
                if (c > 0) {
                    cellLp.leftMargin = dp(density, 6);
                }
                cell.setLayoutParams(cellLp);
                cell.setClickable(true);
                cell.setFocusable(true);

                ImageView iv = createBadgeView(ctx, opt.key, 34);
                LinearLayout.LayoutParams ivLp = new LinearLayout.LayoutParams(
                        dp(density, 34), dp(density, 34));
                ivLp.bottomMargin = dp(density, 4);
                iv.setLayoutParams(ivLp);
                cell.addView(iv);

                TextView tv = new TextView(ctx);
                tv.setText(opt.label);
                tv.setTextColor(Color.parseColor("#C9D1D9"));
                tv.setTextSize(10.5f);
                tv.setTypeface(Typeface.DEFAULT_BOLD);
                tv.setGravity(Gravity.CENTER);
                tv.setSingleLine(true);
                tv.setEllipsize(TextUtils.TruncateAt.END);
                cell.addView(tv);

                cellHolders[idx] = cell;
                cell.setOnClickListener(v -> {
                    selected[0] = opt.key;
                    refreshSelection.run();
                    if (listener != null) {
                        listener.onSelected(opt.key);
                    }
                });

                row.addView(cell);
            }
            grid.addView(row);
        }

        refreshSelection.run();
        return grid;
    }

    public static void showIconPickerDialog(Context ctx, String currentKey, OnIconSelected listener) {
        final float density = ctxDensity(ctx);
        final String[] chosen = {resolve(currentKey).key};

        ScrollView scroll = new ScrollView(ctx);
        LinearLayout wrapper = new LinearLayout(ctx);
        wrapper.setOrientation(LinearLayout.VERTICAL);
        wrapper.setPadding(dp(density, 16), dp(density, 14), dp(density, 16), dp(density, 6));
        wrapper.addView(buildGridView(ctx, chosen[0], key -> chosen[0] = key));
        scroll.addView(wrapper);

        AlertDialog dlg = new AlertDialog.Builder(ctx)
                .setTitle("Choose Delegate Icon")
                .setView(scroll)
                .setPositiveButton("Save", (d, w) -> {
                    if (listener != null) {
                        listener.onSelected(chosen[0]);
                    }
                })
                .setNegativeButton("Cancel", null)
                .create();
        dlg.show();
        DelegateDialogs.applyDarkTheme(dlg, ctx);
    }

    private static float ctxDensity(Context ctx) {
        return ctx.getResources().getDisplayMetrics().density;
    }

    private static int dp(float density, int v) {
        return Math.round(v * density);
    }
}
