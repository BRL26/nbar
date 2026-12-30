package dev.brl.nbar;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

/** Launcher activity for customizing the Nbar module. */
public final class SettingsActivity extends Activity {
    private static final int FMT_PERCENT = 0;
    private static final int FMT_PERCENT_OFF = 1;
    private static final int FMT_DP_OFF = 2;
    private static final int FMT_AUTO_DP = 3;
    private static final int FMT_SIGNED_DP = 4;

    private interface ValueListener {
        void onValue(int value);
    }

    private boolean binding;
    private int currentLook;
    private View galaxyStyleRow;
    private View labelMaterial;
    private View cardMaterial;
    private View labelColors;
    private View cardColors;
    private View labelIridescent;
    private View cardIridescent;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_settings);

        bindSwitch(R.id.sw_nowbar, NbarSettings.KEY_NOWBAR_ENABLED, NbarSettings.DEF_NOWBAR_ENABLED != 0);
        bindSwitch(R.id.sw_media, NbarSettings.KEY_SHOW_MEDIA, NbarSettings.DEF_SHOW_MEDIA != 0);
        bindSwitch(R.id.sw_lyrics, NbarSettings.KEY_NOWBAR_LYRICS, NbarSettings.DEF_NOWBAR_LYRICS != 0);
        bindSwitch(R.id.sw_live, NbarSettings.KEY_SHOW_LIVE, NbarSettings.DEF_SHOW_LIVE != 0);
        bindSwitch(R.id.sw_live_actions, NbarSettings.KEY_LIVE_ACTIONS, NbarSettings.DEF_LIVE_ACTIONS != 0);
        bindSwitch(R.id.sw_hide_native, NbarSettings.KEY_HIDE_NATIVE_LIVE, NbarSettings.DEF_HIDE_NATIVE_LIVE != 0);
        bindSwitch(R.id.sw_hide_native_lock, NbarSettings.KEY_HIDE_NATIVE_LOCK_LIVE,
                NbarSettings.DEF_HIDE_NATIVE_LOCK_LIVE != 0);
        bindSwitch(R.id.sw_lockbar, NbarSettings.KEY_LOCKBAR_ENABLED, NbarSettings.DEF_LOCKBAR_ENABLED != 0);
        bindSwitch(R.id.sw_lockbar_clock, NbarSettings.KEY_LOCKBAR_CLOCK, NbarSettings.DEF_LOCKBAR_CLOCK != 0);
        bindSwitch(R.id.sw_lockbar_wave, NbarSettings.KEY_LOCKBAR_WAVE, NbarSettings.DEF_LOCKBAR_WAVE != 0);
        bindSwitch(R.id.sw_idle_enabled, NbarSettings.KEY_IDLE_ENABLED, NbarSettings.DEF_IDLE_ENABLED != 0);
        bindIdleTextRow();
        bindExcludedAppsRow();

        bindSeek(R.id.sb_gap, R.id.tv_gap, NbarSettings.KEY_GAP_DP,
                NbarSettings.DEF_GAP_DP, -24, 24, "Clock gap: %s dp");
        bindSeek(R.id.sb_margin, R.id.tv_margin, NbarSettings.KEY_CUTOUT_MARGIN_DP,
                NbarSettings.DEF_CUTOUT_MARGIN_DP, -24, 24, "Cutout margin: %s dp");

        buildAppearanceRows();
        buildLockbarRows();

        View apply = findViewById(R.id.btn_restart);
        apply.setOnClickListener(v -> {
            Toast.makeText(this, "Restarting System UI…", Toast.LENGTH_SHORT).show();
            try {
                Runtime.getRuntime().exec(new String[]{"su", "-c", "killall com.android.systemui"});
            } catch (Throwable t) {
                Toast.makeText(this, "Restart failed: " + t, Toast.LENGTH_LONG).show();
            }
        });

        View reset = findViewById(R.id.btn_reset);
        reset.setOnClickListener(v -> {
            boolean ok = NbarSettings.resetDefaults(this);
            Toast.makeText(this, ok ? "Defaults restored" : "Could not restore all defaults", Toast.LENGTH_SHORT).show();
            recreate();
        });
    }

    private void buildAppearanceRows() {
        LinearLayout appearance = findViewById(R.id.card_appearance);
        LinearLayout material = findViewById(R.id.card_material);
        LinearLayout colors = findViewById(R.id.card_colors);
        LinearLayout iridescent = findViewById(R.id.card_iridescent);
        LinearLayout size = findViewById(R.id.card_size);
        LinearLayout motion = findViewById(R.id.card_motion);
        labelMaterial = findViewById(R.id.label_material);
        cardMaterial = material;
        labelColors = findViewById(R.id.label_colors);
        cardColors = colors;
        labelIridescent = findViewById(R.id.label_iridescent);
        cardIridescent = iridescent;

        currentLook = NbarSettings.getWaStyle(this, "nblook", NbarSettings.waStyleDefault("nblook"));

        // Appearance / Look
        addChoiceRow(appearance, "Look", "Glass, Milk or Galaxy style for the Now Bar",
                "nblook", new String[]{"Glass", "Milk", "Galaxy"}, new int[]{0, 1, 2},
                currentLook, value -> {
                    currentLook = value;
                    updateLookVisibility();
                });
        galaxyStyleRow = addChoiceRow(appearance, "Galaxy style", "Extra style used when Look is Galaxy",
                "nbgal", new String[]{"Default", "Space"}, new int[]{0, 1},
                NbarSettings.waStyleDefault("nbgal"), null);
        addWaSwitchRow(appearance, "App colors",
                "The app's color glows from its icon (Glass and Milk)",
                "nbtint", NbarSettings.waStyleDefault("nbtint"));
        addSliderRow(appearance, "Glow", "Strength of the soft glow around the pill",
                "nbglow", NbarSettings.waStyleDefault("nbglow"), 0, 200, 1, FMT_PERCENT);

        // Material & blur
        addChoiceRow(material, "Tone", "Auto follows the theme; Light or Dark forces the card tone",
                "nbtone", new String[]{"Auto", "Light", "Dark"}, new int[]{0, 1, 2},
                NbarSettings.waStyleDefault("nbtone"), null);
        addSliderRow(material, "Blur opacity", "Opacity of the live backdrop blur (lower = more see-through)",
                "nbopac", NbarSettings.waStyleDefault("nbopac"), 0, 100, 1, FMT_PERCENT);
        addSliderRow(material, "Frost", "Cloudiness of the glass tint (0 = clear live blur, 100 = heavily frosted)",
                "nbmilk", NbarSettings.waStyleDefault("nbmilk"), 0, 100, 1, FMT_PERCENT);
        addSliderRow(material, "Blur intensity", "Blur radius applied behind the pill (0 = off)",
                "nbblur", NbarSettings.waStyleDefault("nbblur"), 0, 40, 1, FMT_DP_OFF);
        addSliderRow(material, "Roundness", "Corner roundness of the pill and cards",
                "nbround", NbarSettings.waStyleDefault("nbround"), 15, 100, 1, FMT_PERCENT);
        addSliderRow(material, "Iridescent edge", "Strength of the colored edge rim",
                "nbrim", NbarSettings.waStyleDefault("nbrim"), 0, 100, 1, FMT_PERCENT);
        addSliderRow(material, "Highlights & inner shade", "Strength of glass highlights and inner shading",
                "nbhl", NbarSettings.waStyleDefault("nbhl"), 0, 100, 1, FMT_PERCENT);

        // Colors
        addColorRow(colors, "Glow", "Color of the soft glow (Auto follows the app icon)",
                "nbglowc", NbarSettings.waStyleDefault("nbglowc"), getColor(R.color.nbar_accent), true);
        addColorRow(colors, "Milk / glass color", "Tint of the frosted surface (Auto matches the theme)",
                "nbsurfc", NbarSettings.waStyleDefault("nbsurfc"), getColor(R.color.nbar_card), true);
        addChoiceRow(colors, "Text color", "Auto adapts to the card tone; Dark text or White text forces that color",
                "nbtcolor", new String[]{"Auto", "Dark text", "White text"}, new int[]{0, 1, 2},
                NbarSettings.waStyleDefault("nbtcolor"), null);

        // Iridescent edge
        addChoiceRow(iridescent, "Colors", "Number of colors flowing around the iridescent edge",
                "nbirin", new String[]{"Pastel", "1", "2", "3"}, new int[]{0, 1, 2, 3},
                NbarSettings.waStyleDefault("nbirin"), null);
        addColorRow(iridescent, "Color 1", null,
                "nbiri1", NbarSettings.waStyleDefault("nbiri1"),
                NbarSettings.waStyleDefault("nbiri1"), false);
        addColorRow(iridescent, "Color 2", null,
                "nbiri2", NbarSettings.waStyleDefault("nbiri2"),
                NbarSettings.waStyleDefault("nbiri2"), false);
        addColorRow(iridescent, "Color 3", null,
                "nbiri3", NbarSettings.waStyleDefault("nbiri3"),
                NbarSettings.waStyleDefault("nbiri3"), false);
        addActionRow(iridescent, "Reset all colors", "Back to automatic colors and the pastel edge",
                () -> {
                    NbarSettings.putWaStyle(this, "nbglowc", NbarSettings.waStyleDefault("nbglowc"));
                    NbarSettings.putWaStyle(this, "nbsurfc", NbarSettings.waStyleDefault("nbsurfc"));
                    NbarSettings.putWaStyle(this, "nbtcolor", NbarSettings.waStyleDefault("nbtcolor"));
                    NbarSettings.putWaStyle(this, "nbirin", NbarSettings.waStyleDefault("nbirin"));
                    NbarSettings.putWaStyle(this, "nbiri1", NbarSettings.waStyleDefault("nbiri1"));
                    NbarSettings.putWaStyle(this, "nbiri2", NbarSettings.waStyleDefault("nbiri2"));
                    NbarSettings.putWaStyle(this, "nbiri3", NbarSettings.waStyleDefault("nbiri3"));
                    recreate();
                });

        // Size & position
        addSliderRow(size, "Maximum length", "Maximum pill width in dp (Auto stops before the camera)",
                "nbmax", NbarSettings.waStyleDefault("nbmax"), 0, 400, 5, FMT_AUTO_DP);
        addSliderRow(size, "Length", "Normal pill length",
                "nblen", NbarSettings.waStyleDefault("nblen"), 40, 300, 5, FMT_PERCENT);
        addSliderRow(size, "Shortest length", "Minimum width when the pill shrinks (Auto lets it get small)",
                "nbmin", NbarSettings.waStyleDefault("nbmin"), 0, 300, 5, FMT_AUTO_DP);
        addSliderRow(size, "Height", "Pill height",
                "nbhei", NbarSettings.waStyleDefault("nbhei"), 50, 220, 5, FMT_PERCENT);
        addSliderRow(size, "Text and icons", "Scale of text and icons",
                "nbtxt", NbarSettings.waStyleDefault("nbtxt"), 60, 200, 5, FMT_PERCENT);
        addSliderRow(size, "Move sideways", "Move the pill left or right",
                "nbdx", NbarSettings.waStyleDefault("nbdx"), -80, 200, 1, FMT_SIGNED_DP);
        addSliderRow(size, "Move up or down", "Move the pill up or down",
                "nbdy", NbarSettings.waStyleDefault("nbdy"), -20, 60, 1, FMT_SIGNED_DP);
        addActionRow(size, "Reset size & position", "The pill goes back to its normal size and place",
                () -> {
                    NbarSettings.putWaStyle(this, "nbmax", NbarSettings.waStyleDefault("nbmax"));
                    NbarSettings.putWaStyle(this, "nblen", NbarSettings.waStyleDefault("nblen"));
                    NbarSettings.putWaStyle(this, "nbmin", NbarSettings.waStyleDefault("nbmin"));
                    NbarSettings.putWaStyle(this, "nbhei", NbarSettings.waStyleDefault("nbhei"));
                    NbarSettings.putWaStyle(this, "nbtxt", NbarSettings.waStyleDefault("nbtxt"));
                    NbarSettings.putWaStyle(this, "nbdx", NbarSettings.waStyleDefault("nbdx"));
                    NbarSettings.putWaStyle(this, "nbdy", NbarSettings.waStyleDefault("nbdy"));
                    recreate();
                });

        // Motion & performance
        addSliderRow(motion, "Speed", "Animation speed of the pill and cards",
                "nbspd", NbarSettings.waStyleDefault("nbspd"), 50, 200, 5, FMT_PERCENT);
        addSliderRow(motion, "Bounce", "Springy overshoot when the pill changes or opens",
                "nbbnc", NbarSettings.waStyleDefault("nbbnc"), 0, 100, 1, FMT_PERCENT_OFF);
        addWaSwitchRow(motion, "Rolling numbers", "Timers and stopwatches roll each digit as it changes",
                "nbroll", NbarSettings.waStyleDefault("nbroll"));
        addWaSwitchRow(motion, "Motion blur", "Things soften with a blur while they move, swap or slide",
                "nbmblur", NbarSettings.waStyleDefault("nbmblur"));
        addChoiceRow(motion, "Quality", "Smoothest skips the blur behind and softest glow layers; Auto switches by itself",
                "nbq", new String[]{"Auto", "Best looks", "Smoothest"}, new int[]{0, 1, 2},
                NbarSettings.waStyleDefault("nbq"), null);
        addWaSwitchRow(motion, "Blur behind the pill", "Blurs what's behind the pill while it rests next to the clock; uses more battery",
                "nbpblur", NbarSettings.waStyleDefault("nbpblur"));
        addWaSwitchRow(motion, "Keep battery level on", "While charging, keep battery level and number visible in the pill",
                "nbchg", NbarSettings.waStyleDefault("nbchg"));

        updateLookVisibility();
    }

    private void buildLockbarRows() {
        LinearLayout lockbar = findViewById(R.id.card_lockbar);
        addSettingSwitchRow(lockbar, "Show on AOD",
                "Show the Lockbar on the always-on display (glass or line, whichever style is selected)",
                NbarSettings.KEY_LOCKBAR_AOD, NbarSettings.DEF_LOCKBAR_AOD != 0);
        addSettingSwitchRow(lockbar, "Fit to NothingOS AOD",
                "Use the NothingOS AOD line style for Lines on the always-on display (thin subtle outline)",
                NbarSettings.KEY_LOCKBAR_LINES_NOTHINGOS,
                NbarSettings.DEF_LOCKBAR_LINES_NOTHINGOS != 0);
        LinearLayout row = verticalRow(lockbar);
        row.addView(titleView("Appearance"));
        row.addView(summaryView("Synced with the Now Bar look, material and colors above — the Lockbar follows automatically."));
        lockbar.addView(row);
    }

    private LinearLayout addSettingSwitchRow(LinearLayout card, String title, String summary,
                                             final String key, final boolean def) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rowLp.topMargin = card.getChildCount() == 0 ? 0 : dp(18);
        row.setLayoutParams(rowLp);

        LinearLayout textCol = new LinearLayout(this);
        textCol.setOrientation(LinearLayout.VERTICAL);
        textCol.addView(titleView(title));
        if (summary != null && !summary.isEmpty()) textCol.addView(summaryView(summary));
        LinearLayout.LayoutParams textLp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        row.addView(textCol, textLp);

        Switch sw = new Switch(this);
        sw.setChecked(NbarSettings.getBool(this, key, def));
        sw.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (!NbarSettings.putInt(SettingsActivity.this, key, isChecked ? 1 : 0)) {
                Toast.makeText(this, "Could not write setting (grant WRITE_SECURE_SETTINGS)",
                        Toast.LENGTH_LONG).show();
            }
        });
        LinearLayout.LayoutParams swLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        swLp.leftMargin = dp(12);
        row.addView(sw, swLp);
        row.setOnClickListener(v -> sw.toggle());
        card.addView(row);
        return row;
    }

    private void updateLookVisibility() {
        boolean galaxy = currentLook == 2;
        setVisible(galaxyStyleRow, galaxy);
        int vis = galaxy ? View.GONE : View.VISIBLE;
        setVisible(labelMaterial, !galaxy);
        setVisible(cardMaterial, !galaxy);
        setVisible(labelColors, !galaxy);
        setVisible(cardColors, !galaxy);
        setVisible(labelIridescent, !galaxy);
        setVisible(cardIridescent, !galaxy);
        if (vis == View.VISIBLE) {
            // no-op; visibility already set per view
        }
    }

    private void setVisible(View v, boolean visible) {
        if (v != null) v.setVisibility(visible ? View.VISIBLE : View.GONE);
    }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private TextView titleView(String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        tv.setTextColor(getColor(R.color.nbar_text));
        tv.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        return tv;
    }

    private TextView summaryView(String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        tv.setTextColor(getColor(R.color.nbar_text_secondary));
        tv.setLineSpacing(dp(2), 1f);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(2);
        tv.setLayoutParams(lp);
        return tv;
    }

    private LinearLayout verticalRow(LinearLayout card) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = card.getChildCount() == 0 ? 0 : dp(18);
        row.setLayoutParams(lp);
        return row;
    }

    private LinearLayout addWaSwitchRow(LinearLayout card, String title, String summary,
                                        final String waKey, final int def) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rowLp.topMargin = card.getChildCount() == 0 ? 0 : dp(18);
        row.setLayoutParams(rowLp);

        LinearLayout textCol = new LinearLayout(this);
        textCol.setOrientation(LinearLayout.VERTICAL);
        textCol.addView(titleView(title));
        if (summary != null && !summary.isEmpty()) textCol.addView(summaryView(summary));
        LinearLayout.LayoutParams textLp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        row.addView(textCol, textLp);

        Switch sw = new Switch(this);
        sw.setChecked(NbarSettings.getWaStyle(this, waKey, def) != 0);
        sw.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (!NbarSettings.putWaStyle(SettingsActivity.this, waKey, isChecked ? 1 : 0)) {
                Toast.makeText(this, "Could not write setting (grant WRITE_SECURE_SETTINGS)",
                        Toast.LENGTH_LONG).show();
            }
        });
        LinearLayout.LayoutParams swLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        swLp.leftMargin = dp(12);
        row.addView(sw, swLp);
        row.setOnClickListener(v -> sw.toggle());
        card.addView(row);
        return row;
    }

    private View addChoiceRow(LinearLayout card, String title, String summary, final String waKey,
                              final String[] labels, final int[] values, int def,
                              final ValueListener listener) {
        LinearLayout row = verticalRow(card);
        row.addView(titleView(title));
        if (summary != null && !summary.isEmpty()) row.addView(summaryView(summary));

        LinearLayout track = new LinearLayout(this);
        track.setOrientation(LinearLayout.HORIZONTAL);
        GradientDrawable trackBg = new GradientDrawable();
        trackBg.setShape(GradientDrawable.RECTANGLE);
        trackBg.setColor(getColor(R.color.nbar_secondary_btn_bg));
        trackBg.setCornerRadius(dp(14));
        track.setBackground(trackBg);
        int trackPad = dp(3);
        track.setPadding(trackPad, trackPad, trackPad, trackPad);
        LinearLayout.LayoutParams trackLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        trackLp.topMargin = dp(10);

        int initial = NbarSettings.getWaStyle(this, waKey, def);
        final int[] selected = {0};
        for (int i = 0; i < values.length; i++) {
            if (values[i] == initial) selected[0] = i;
        }
        final TextView[] chips = new TextView[labels.length];
        final Runnable refresh = () -> {
            for (int i = 0; i < chips.length; i++) {
                boolean on = i == selected[0];
                GradientDrawable bg = new GradientDrawable();
                bg.setShape(GradientDrawable.RECTANGLE);
                bg.setCornerRadius(dp(11));
                bg.setColor(on ? getColor(R.color.nbar_accent) : Color.TRANSPARENT);
                chips[i].setBackground(bg);
                chips[i].setTextColor(on ? getColor(R.color.nbar_on_accent) : getColor(R.color.nbar_text));
                chips[i].setTypeface(Typeface.create("sans-serif-medium",
                        on ? Typeface.BOLD : Typeface.NORMAL));
            }
        };
        for (int i = 0; i < labels.length; i++) {
            final int idx = i;
            TextView chip = new TextView(this);
            chip.setText(labels[i]);
            chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            chip.setGravity(Gravity.CENTER);
            chip.setSingleLine(true);
            chip.setEllipsize(android.text.TextUtils.TruncateAt.END);
            chip.setPadding(dp(4), 0, dp(4), 0);
            chip.setClickable(true);
            chip.setFocusable(true);
            chip.setLayoutParams(new LinearLayout.LayoutParams(0, dp(40), 1f));
            chip.setOnClickListener(v -> {
                selected[0] = idx;
                int value = values[idx];
                if (!NbarSettings.putWaStyle(SettingsActivity.this, waKey, value)) {
                    Toast.makeText(this, "Could not write setting (grant WRITE_SECURE_SETTINGS)",
                            Toast.LENGTH_LONG).show();
                }
                refresh.run();
                if (listener != null) listener.onValue(value);
            });
            chips[i] = chip;
            LinearLayout.LayoutParams chipLp = new LinearLayout.LayoutParams(0, dp(40), 1f);
            chipLp.leftMargin = dp(2);
            chipLp.rightMargin = dp(2);
            track.addView(chip, chipLp);
        }
        refresh.run();
        row.addView(track, trackLp);
        card.addView(row);
        return row;
    }

    private View addSliderRow(LinearLayout card, String title, String summary, final String waKey,
                              int def, final int min, final int max, final int step, final int fmt) {
        final LinearLayout row = verticalRow(card);
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);

        TextView titleTv = titleView(title);
        header.addView(titleTv, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        final TextView valueTv = new TextView(this);
        valueTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        valueTv.setTextColor(getColor(R.color.nbar_accent));
        valueTv.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        header.addView(valueTv);
        row.addView(header);
        if (summary != null && !summary.isEmpty()) row.addView(summaryView(summary));

        int raw = NbarSettings.clamp(NbarSettings.getWaStyle(this, waKey, def), min, max);
        SeekBar sb = new SeekBar(this);
        sb.setMax((max - min) / step);
        int progress = Math.round((raw - min) / (float) step);
        sb.setProgress(progress);
        valueTv.setText(formatSlider(fmt, min + progress * step));
        sb.setProgressTintList(ColorStateList.valueOf(getColor(R.color.nbar_accent)));
        sb.setThumbTintList(ColorStateList.valueOf(getColor(R.color.nbar_accent)));
        sb.setProgressBackgroundTintList(ColorStateList.valueOf(getColor(R.color.nbar_divider)));
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int p, boolean fromUser) {
                int actual = min + p * step;
                valueTv.setText(formatSlider(fmt, actual));
                if (fromUser) {
                    if (!NbarSettings.putWaStyle(SettingsActivity.this, waKey, actual)) {
                        Toast.makeText(SettingsActivity.this,
                                "Could not write setting (grant WRITE_SECURE_SETTINGS)",
                                Toast.LENGTH_LONG).show();
                    }
                }
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
            }
        });
        LinearLayout.LayoutParams sbLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sbLp.topMargin = dp(4);
        row.addView(sb, sbLp);
        card.addView(row);
        return row;
    }

    private String formatSlider(int fmt, int value) {
        switch (fmt) {
            case FMT_PERCENT:
                return value + "%";
            case FMT_PERCENT_OFF:
                return value == 0 ? "Off" : value + "%";
            case FMT_DP_OFF:
                return value == 0 ? "Off" : value + " dp";
            case FMT_AUTO_DP:
                return value == 0 ? "Auto" : value + " dp";
            case FMT_SIGNED_DP:
            default:
                return (value > 0 ? "+" : "") + value + " dp";
        }
    }

    private View addColorRow(LinearLayout card, final String title, String summary,
                             final String waKey, final int def, final int fallbackColor,
                             final boolean autoZero) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rowLp.topMargin = card.getChildCount() == 0 ? 0 : dp(18);
        row.setLayoutParams(rowLp);

        LinearLayout textCol = new LinearLayout(this);
        textCol.setOrientation(LinearLayout.VERTICAL);
        textCol.addView(titleView(title));
        if (summary != null && !summary.isEmpty()) textCol.addView(summaryView(summary));
        row.addView(textCol, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        final TextView valueTv = new TextView(this);
        valueTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        valueTv.setTextColor(getColor(R.color.nbar_accent));
        valueTv.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        LinearLayout.LayoutParams valueLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        valueLp.leftMargin = dp(8);
        valueLp.rightMargin = dp(10);
        row.addView(valueTv, valueLp);

        final View swatch = new View(this);
        row.addView(swatch, new LinearLayout.LayoutParams(dp(30), dp(30)));

        final Runnable refresh = () -> {
            int value = NbarSettings.getWaStyle(SettingsActivity.this, waKey, def);
            boolean auto = autoZero && value == 0;
            valueTv.setText(auto ? "Auto" : hexColor(value));
            GradientDrawable bg = new GradientDrawable();
            bg.setShape(GradientDrawable.RECTANGLE);
            bg.setCornerRadius(dp(9));
            if (auto) {
                bg.setColor(getColor(R.color.nbar_secondary_btn_bg));
                bg.setStroke(dp(1), getColor(R.color.nbar_card_stroke));
            } else {
                bg.setColor(value);
                bg.setStroke(dp(1), getColor(R.color.nbar_card_stroke));
            }
            swatch.setBackground(bg);
        };
        refresh.run();
        row.setClickable(true);
        row.setFocusable(true);
        row.setOnClickListener(v -> showColorDialog(title, waKey, def, fallbackColor, autoZero, refresh));
        card.addView(row);
        return row;
    }

    private void showColorDialog(final String title, final String waKey, final int def,
                                 int fallbackColor, final boolean autoZero, final Runnable refresh) {
        int stored = NbarSettings.getWaStyle(this, waKey, def);
        int initial = stored == 0 ? fallbackColor : stored;
        final int[] rgb = {(initial >> 16) & 0xFF, (initial >> 8) & 0xFF, initial & 0xFF};

        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(20);
        content.setPadding(pad, pad, pad, dp(4));

        final View preview = new View(this);
        LinearLayout.LayoutParams previewLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(46));
        previewLp.bottomMargin = dp(8);
        content.addView(preview, previewLp);

        final TextView hex = new TextView(this);
        hex.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        hex.setTextColor(getColor(R.color.nbar_text));
        hex.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams hexLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hexLp.bottomMargin = dp(10);
        content.addView(hex, hexLp);

        final Runnable updatePreview = () -> {
            int color = 0xFF000000 | (rgb[0] << 16) | (rgb[1] << 8) | rgb[2];
            GradientDrawable bg = new GradientDrawable();
            bg.setShape(GradientDrawable.RECTANGLE);
            bg.setCornerRadius(dp(14));
            bg.setColor(color);
            bg.setStroke(dp(1), getColor(R.color.nbar_card_stroke));
            preview.setBackground(bg);
            hex.setText(hexColor(color));
        };

        final String[] channelLabels = {"Red", "Green", "Blue"};
        for (int i = 0; i < 3; i++) {
            final int channel = i;
            TextView label = new TextView(this);
            label.setText(channelLabels[i]);
            label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
            label.setTextColor(getColor(R.color.nbar_text_secondary));
            content.addView(label);
            SeekBar sb = new SeekBar(this);
            sb.setMax(255);
            sb.setProgress(rgb[i]);
            sb.setProgressTintList(ColorStateList.valueOf(getColor(R.color.nbar_accent)));
            sb.setThumbTintList(ColorStateList.valueOf(getColor(R.color.nbar_accent)));
            sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override
                public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                    rgb[channel] = progress;
                    updatePreview.run();
                }

                @Override
                public void onStartTrackingTouch(SeekBar seekBar) {
                }

                @Override
                public void onStopTrackingTouch(SeekBar seekBar) {
                }
            });
            content.addView(sb);
        }
        updatePreview.run();

        new AlertDialog.Builder(this)
                .setTitle(title)
                .setView(content)
                .setPositiveButton("Save", (dialog, which) -> {
                    int color = 0xFF000000 | (rgb[0] << 16) | (rgb[1] << 8) | rgb[2];
                    if (!NbarSettings.putWaStyle(this, waKey, color)) {
                        Toast.makeText(this, "Could not write setting", Toast.LENGTH_LONG).show();
                    }
                    refresh.run();
                })
                .setNegativeButton("Cancel", null)
                .setNeutralButton(autoZero ? "Auto" : "Default", (dialog, which) -> {
                    int value = autoZero ? 0 : def;
                    if (!NbarSettings.putWaStyle(this, waKey, value)) {
                        Toast.makeText(this, "Could not write setting", Toast.LENGTH_LONG).show();
                    }
                    refresh.run();
                })
                .show();
    }

    private void addActionRow(LinearLayout card, String title, String summary, final Runnable action) {
        LinearLayout row = verticalRow(card);
        TextView titleTv = titleView(title);
        titleTv.setTextColor(getColor(R.color.nbar_accent));
        row.addView(titleTv);
        if (summary != null && !summary.isEmpty()) row.addView(summaryView(summary));
        row.setClickable(true);
        row.setFocusable(true);
        row.setOnClickListener(v -> action.run());
        card.addView(row);
    }

    private static String hexColor(int color) {
        return String.format("#%06X", color & 0xFFFFFF);
    }

    private void bindIdleTextRow() {
        final TextView summary = findViewById(R.id.tv_idle_text);
        View row = findViewById(R.id.row_idle_text);
        if (row == null || summary == null) return;
        final Runnable refresh = () -> {
            String t = NbarSettings.idleText(this);
            summary.setText(t == null || t.trim().isEmpty()
                    ? "Tap to choose the text or emoji shown on the idle bar"
                    : "Shown on the idle bar: " + t);
        };
        refresh.run();
        row.setOnClickListener(v -> {
            final EditText input = new EditText(this);
            input.setSingleLine(true);
            input.setText(NbarSettings.idleText(this));
            input.setHint("Text or emoji");
            int pad = dp(20);
            input.setPadding(pad, input.getPaddingTop(), pad, input.getPaddingBottom());
            new AlertDialog.Builder(this)
                    .setTitle("Idle text or emoji")
                    .setView(input)
                    .setPositiveButton("Save", (dialog, which) -> {
                        String value = input.getText() == null ? "" : input.getText().toString().trim();
                        if (!NbarSettings.putString(this, NbarSettings.KEY_IDLE_TEXT, value)) {
                            Toast.makeText(this, "Could not write setting (grant WRITE_SECURE_SETTINGS)",
                                    Toast.LENGTH_LONG).show();
                        }
                        refresh.run();
                    })
                    .setNegativeButton("Cancel", null)
                    .show();
        });
    }

    private void bindExcludedAppsRow() {
        final TextView summary = findViewById(R.id.tv_excluded_apps);
        View row = findViewById(R.id.row_excluded_apps);
        if (row == null || summary == null) return;
        final Runnable refresh = () -> {
            String raw = NbarSettings.excludedPackagesRaw(this);
            summary.setText(raw == null || raw.trim().isEmpty()
                    ? "Tap to list apps that should never appear in the Now Bar or Lockbar"
                    : "Excluded: " + raw);
        };
        refresh.run();
        row.setOnClickListener(v -> {
            final EditText input = new EditText(this);
            input.setSingleLine(false);
            input.setMinLines(3);
            input.setGravity(Gravity.TOP | Gravity.START);
            input.setText(NbarSettings.excludedPackagesRaw(this));
            input.setHint("Package names, e.g. com.example.app, com.other.app");
            int pad = dp(20);
            input.setPadding(pad, input.getPaddingTop(), pad, input.getPaddingBottom());
            new AlertDialog.Builder(this)
                    .setTitle("Excluded apps")
                    .setMessage("Enter package names separated by commas, spaces or new lines. Excluded apps are hidden from the Now Bar and Lockbar.")
                    .setView(input)
                    .setPositiveButton("Save", (dialog, which) -> {
                        String value = input.getText() == null ? "" : input.getText().toString();
                        value = NbarSettings.normalizePackageList(value);
                        if (!NbarSettings.putString(this, NbarSettings.KEY_EXCLUDED_PACKAGES, value)) {
                            Toast.makeText(this, "Could not write setting (grant WRITE_SECURE_SETTINGS)",
                                    Toast.LENGTH_LONG).show();
                        }
                        refresh.run();
                    })
                    .setNegativeButton("Cancel", null)
                    .show();
        });
    }

    private void bindSwitch(int id, String key, boolean def) {
        Switch sw = findViewById(id);
        boolean value = NbarSettings.getBool(this, key, def);
        binding = true;
        sw.setChecked(value);
        binding = false;
        sw.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (binding) return;
            if (!NbarSettings.putInt(this, key, isChecked ? 1 : 0)) {
                Toast.makeText(this, "Could not write setting (grant WRITE_SECURE_SETTINGS)", Toast.LENGTH_LONG).show();
            }
        });
    }

    private void bindSeek(int seekId, int labelId, String key, int def, int min, int max, String fmt) {
        SeekBar sb = findViewById(seekId);
        TextView tv = findViewById(labelId);
        int value = NbarSettings.clamp(NbarSettings.getInt(this, key, def), min, max);
        sb.setMax(max - min);
        sb.setProgress(value - min);
        tv.setText(String.format(fmt, formatSigned(value)));
        sb.setProgressTintList(ColorStateList.valueOf(getColor(R.color.nbar_accent)));
        sb.setThumbTintList(ColorStateList.valueOf(getColor(R.color.nbar_accent)));
        sb.setProgressBackgroundTintList(ColorStateList.valueOf(getColor(R.color.nbar_divider)));
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                int actual = min + progress;
                tv.setText(String.format(fmt, formatSigned(actual)));
                if (fromUser) NbarSettings.putInt(SettingsActivity.this, key, actual);
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
            }
        });
    }

    private static String formatSigned(int value) {
        return value > 0 ? "+" + value : String.valueOf(value);
    }
}
