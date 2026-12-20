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
 * Built-in Papirus multi-color icon set for delegate & stream profiles.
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
            new IconOption("home", "Home", R.drawable.ic_papirus_home, DelegateTheme.PRIMARY, DelegateTheme.BADGE_BLUE_BG),
            new IconOption("light", "Lighting", R.drawable.ic_papirus_light, DelegateTheme.WARNING, DelegateTheme.BADGE_AMBER_BG),
            new IconOption("thermostat", "Climate", R.drawable.ic_papirus_sensor, DelegateTheme.ORANGE, DelegateTheme.BADGE_AMBER_BG),
            new IconOption("bolt", "Power", R.drawable.ic_papirus_bolt, DelegateTheme.WARNING, DelegateTheme.BADGE_AMBER_BG),
            new IconOption("water", "Water", R.drawable.ic_papirus_cloud, DelegateTheme.CYAN, DelegateTheme.BADGE_CYAN_BG),
            new IconOption("fan", "Air / Fan", R.drawable.ic_papirus_refresh, DelegateTheme.CYAN, DelegateTheme.BADGE_CYAN_BG),
            new IconOption("garage", "Garage", R.drawable.ic_papirus_open_studio, DelegateTheme.PURPLE, DelegateTheme.BADGE_PURPLE_BG),
            new IconOption("garden", "Garden", R.drawable.ic_papirus_ok, DelegateTheme.SUCCESS, DelegateTheme.BADGE_GREEN_BG),
            new IconOption("security", "Security", R.drawable.ic_papirus_shield, DelegateTheme.DANGER, DelegateTheme.BADGE_RED_BG),
            new IconOption("lock", "Access", R.drawable.ic_papirus_lock, DelegateTheme.DANGER, DelegateTheme.BADGE_RED_BG),
            new IconOption("factory", "Workshop", R.drawable.ic_papirus_aau_cpu, DelegateTheme.TEXT_MUTED, DelegateTheme.BADGE_SLATE_BG),
            new IconOption("server", "System", R.drawable.ic_papirus_server, DelegateTheme.PRIMARY, DelegateTheme.BADGE_BLUE_BG),
            new IconOption("room", "Room", R.drawable.ic_papirus_desktop, DelegateTheme.PURPLE, DelegateTheme.BADGE_PURPLE_BG),
            new IconOption("kitchen", "Kitchen", R.drawable.ic_papirus_timer, DelegateTheme.ORANGE, DelegateTheme.BADGE_AMBER_BG),
            new IconOption("solar", "Solar", R.drawable.ic_papirus_solar, DelegateTheme.WARNING, DelegateTheme.BADGE_AMBER_BG),
            new IconOption("tune", "Controls", R.drawable.ic_papirus_config_none, DelegateTheme.PURPLE, DelegateTheme.BADGE_PURPLE_BG),
            new IconOption("camera", "Camera", R.drawable.ic_papirus_camera, DelegateTheme.CYAN, DelegateTheme.BADGE_CYAN_BG),
            new IconOption("speaker", "Audio", R.drawable.ic_papirus_volume_on, DelegateTheme.PURPLE, DelegateTheme.BADGE_PURPLE_BG),
            new IconOption("wifi", "Network", R.drawable.ic_papirus_wifi, DelegateTheme.PRIMARY, DelegateTheme.BADGE_BLUE_BG),
            new IconOption("battery", "Battery", R.drawable.ic_papirus_battery, DelegateTheme.SUCCESS, DelegateTheme.BADGE_GREEN_BG),
            new IconOption("bell", "Alarm", R.drawable.ic_papirus_warning, DelegateTheme.DANGER, DelegateTheme.BADGE_RED_BG),
            new IconOption("fire", "Heating", R.drawable.ic_papirus_bolt, DelegateTheme.ORANGE, DelegateTheme.BADGE_AMBER_BG),
            new IconOption("snow", "Cooling", R.drawable.ic_papirus_snow, DelegateTheme.CYAN, DelegateTheme.BADGE_CYAN_BG),
            new IconOption("cloud", "Weather", R.drawable.ic_papirus_cloud, DelegateTheme.PRIMARY, DelegateTheme.BADGE_BLUE_BG),
            new IconOption("car", "Vehicle", R.drawable.ic_papirus_play, DelegateTheme.PRIMARY, DelegateTheme.BADGE_BLUE_BG),
            new IconOption("tv", "Display", R.drawable.ic_papirus_desktop, DelegateTheme.PURPLE, DelegateTheme.BADGE_PURPLE_BG),
            new IconOption("clock", "Timer", R.drawable.ic_papirus_clock, DelegateTheme.WARNING, DelegateTheme.BADGE_AMBER_BG),
            new IconOption("gauge", "Meter", R.drawable.ic_papirus_counter, DelegateTheme.CYAN, DelegateTheme.BADGE_CYAN_BG),
            new IconOption("cpu", "MCU / Chip", R.drawable.ic_papirus_cpu, DelegateTheme.PRIMARY, DelegateTheme.BADGE_BLUE_BG),
            new IconOption("robot", "Automation", R.drawable.ic_papirus_robot, DelegateTheme.PURPLE, DelegateTheme.BADGE_PURPLE_BG),
            new IconOption("bed", "Bedroom", R.drawable.ic_papirus_moon, DelegateTheme.PURPLE, DelegateTheme.BADGE_PURPLE_BG),
            new IconOption("office", "Office", R.drawable.ic_papirus_notes, DelegateTheme.TEXT_MUTED, DelegateTheme.BADGE_SLATE_BG),
            new IconOption("warehouse", "Storage", R.drawable.ic_papirus_harddisk, DelegateTheme.ORANGE, DelegateTheme.BADGE_AMBER_BG),
            new IconOption("window", "Blinds", R.drawable.ic_papirus_switch, DelegateTheme.CYAN, DelegateTheme.BADGE_CYAN_BG),
            new IconOption("plug", "Outlet", R.drawable.ic_papirus_mqtt_conn, DelegateTheme.WARNING, DelegateTheme.BADGE_AMBER_BG),
            new IconOption("palette", "RGB Color", R.drawable.ic_papirus_assistant, DelegateTheme.DANGER, DelegateTheme.BADGE_RED_BG),
            new IconOption("moon", "Night Mode", R.drawable.ic_papirus_moon, DelegateTheme.PURPLE, DelegateTheme.BADGE_PURPLE_BG),
            new IconOption("key", "Key / Gate", R.drawable.ic_papirus_certificates, DelegateTheme.WARNING, DelegateTheme.BADGE_AMBER_BG),
            new IconOption("pump", "Valve / Pump", R.drawable.ic_papirus_pump, DelegateTheme.CYAN, DelegateTheme.BADGE_CYAN_BG),
            new IconOption("antenna", "Telemetry", R.drawable.ic_papirus_signal, DelegateTheme.SUCCESS, DelegateTheme.BADGE_GREEN_BG),
            new IconOption("heater", "Heater", R.drawable.ic_papirus_heater, DelegateTheme.ORANGE, DelegateTheme.BADGE_AMBER_BG),
            new IconOption("radiator", "Radiator", R.drawable.ic_papirus_radiator, DelegateTheme.DANGER, DelegateTheme.BADGE_RED_BG),
            new IconOption("floor_heat", "Floor Heat", R.drawable.ic_papirus_radiator, DelegateTheme.WARNING, DelegateTheme.BADGE_AMBER_BG),
            new IconOption("boiler", "Boiler", R.drawable.ic_papirus_heater, DelegateTheme.DANGER, DelegateTheme.BADGE_RED_BG),
            new IconOption("fireplace", "Fireplace", R.drawable.ic_papirus_heater, DelegateTheme.ORANGE, DelegateTheme.BADGE_AMBER_BG),
            new IconOption("sauna", "Sauna / Spa", R.drawable.ic_papirus_heater, DelegateTheme.WARNING, DelegateTheme.BADGE_AMBER_BG),
            new IconOption("garden_leaf", "Garden Plant", R.drawable.ic_papirus_garden, DelegateTheme.SUCCESS, DelegateTheme.BADGE_GREEN_BG),
            new IconOption("irrigation", "Irrigation", R.drawable.ic_papirus_sprinkler, DelegateTheme.PRIMARY, DelegateTheme.BADGE_BLUE_BG),
            new IconOption("sprinkler", "Sprinkler", R.drawable.ic_papirus_sprinkler, DelegateTheme.CYAN, DelegateTheme.BADGE_CYAN_BG),
            new IconOption("greenhouse", "Greenhouse", R.drawable.ic_papirus_greenhouse, DelegateTheme.SUCCESS, DelegateTheme.BADGE_GREEN_BG),
            new IconOption("lawn", "Lawn / Yard", R.drawable.ic_papirus_garden, DelegateTheme.SUCCESS, DelegateTheme.BADGE_GREEN_BG),
            new IconOption("rain", "Rain Sensor", R.drawable.ic_papirus_sprinkler, DelegateTheme.PRIMARY, DelegateTheme.BADGE_BLUE_BG),
            new IconOption("water_pump", "Water Pump", R.drawable.ic_papirus_pump, DelegateTheme.CYAN, DelegateTheme.BADGE_CYAN_BG),
            new IconOption("water_tank", "Water Tank", R.drawable.ic_papirus_pool, DelegateTheme.PRIMARY, DelegateTheme.BADGE_BLUE_BG),
            new IconOption("pool", "Pool / Pond", R.drawable.ic_papirus_pool, DelegateTheme.CYAN, DelegateTheme.BADGE_CYAN_BG),
            new IconOption("aquarium", "Aquarium", R.drawable.ic_papirus_pool, DelegateTheme.CYAN, DelegateTheme.BADGE_CYAN_BG),
            new IconOption("ventilation", "Ventilation", R.drawable.ic_papirus_fan_vent, DelegateTheme.CYAN, DelegateTheme.BADGE_CYAN_BG),
            new IconOption("ac_unit", "Air Conditioning", R.drawable.ic_papirus_snow, DelegateTheme.PRIMARY, DelegateTheme.BADGE_BLUE_BG),
            new IconOption("gate", "Driveway Gate", R.drawable.ic_papirus_gate, DelegateTheme.PURPLE, DelegateTheme.BADGE_PURPLE_BG),
            new IconOption("door", "Front Door", R.drawable.ic_papirus_gate, DelegateTheme.PRIMARY, DelegateTheme.BADGE_BLUE_BG),
            new IconOption("shutter", "Roller Shutter", R.drawable.ic_papirus_gate, DelegateTheme.TEXT_MUTED, DelegateTheme.BADGE_SLATE_BG),
            new IconOption("ev_charger", "EV Charger", R.drawable.ic_papirus_ev, DelegateTheme.SUCCESS, DelegateTheme.BADGE_GREEN_BG),
            new IconOption("floodlight", "Floodlight", R.drawable.ic_papirus_light, DelegateTheme.WARNING, DelegateTheme.BADGE_AMBER_BG),
            new IconOption("generator", "Generator", R.drawable.ic_papirus_bolt, DelegateTheme.DANGER, DelegateTheme.BADGE_RED_BG),
            new IconOption("fridge", "Freezer", R.drawable.ic_papirus_snow, DelegateTheme.CYAN, DelegateTheme.BADGE_CYAN_BG),
            new IconOption("stove", "Stove / Oven", R.drawable.ic_papirus_heater, DelegateTheme.ORANGE, DelegateTheme.BADGE_AMBER_BG),
            new IconOption("laundry", "Laundry", R.drawable.ic_papirus_fan_vent, DelegateTheme.PRIMARY, DelegateTheme.BADGE_BLUE_BG),
            new IconOption("smoke", "Smoke / Siren", R.drawable.ic_papirus_warning, DelegateTheme.DANGER, DelegateTheme.BADGE_RED_BG)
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
        int pad = dp(ctxDensity(iv.getContext()), Math.max(5, sizeDp / 5));
        iv.setImageResource(opt.drawableRes);
        iv.clearColorFilter();
        iv.setPadding(pad, pad, pad, pad);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.parseColor(opt.bgHex));
        bg.setCornerRadius(dp(ctxDensity(iv.getContext()), Math.max(10, sizeDp / 4)));
        bg.setStroke(dp(ctxDensity(iv.getContext()), 1), Color.parseColor(DelegateTheme.BORDER));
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
        boxBg.setColor(Color.parseColor(DelegateTheme.BG_CARD_ALT));
        boxBg.setCornerRadius(dp(density, 14));
        boxBg.setStroke(dp(density, 1), Color.parseColor(DelegateTheme.BORDER));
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
                bg.setColor(Color.parseColor(isSel ? DelegateTheme.BG_SELECTED : DelegateTheme.BG_PANEL));
                bg.setCornerRadius(dp(density, 12));
                bg.setStroke(dp(density, isSel ? 2 : 1), Color.parseColor(isSel ? DelegateTheme.PRIMARY : DelegateTheme.BORDER));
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
                tv.setTextColor(Color.parseColor(DelegateTheme.TEXT_MAIN));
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
