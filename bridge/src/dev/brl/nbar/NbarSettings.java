package dev.brl.nbar;

import android.content.ContentResolver;
import android.content.Context;
import android.provider.Settings;

import java.util.LinkedHashSet;
import java.util.Set;

/** Bridge-owned settings stored in Settings.Global under nbar_* keys. */
public final class NbarSettings {
    public static final String KEY_NOWBAR_ENABLED = "nbar_nowbar_enabled";
    public static final String KEY_LOCKBAR_ENABLED = "nbar_lockbar_enabled";
    public static final String KEY_SHOW_MEDIA = "nbar_show_media";
    public static final String KEY_NOWBAR_LYRICS = "nbar_nowbar_lyrics";
    public static final String KEY_SHOW_LIVE = "nbar_show_live";
    public static final String KEY_HIDE_NATIVE_LIVE = "nbar_hide_native_live";
    public static final String KEY_HIDE_NATIVE_LOCK_LIVE = "nbar_hide_native_lock_live";
    public static final String KEY_LIVE_ACTIONS = "nbar_live_actions";
    public static final String KEY_LOCKBAR_CLOCK = "nbar_lockbar_clock";
    public static final String KEY_LOCKBAR_WAVE = "nbar_lockbar_wave";
    public static final String KEY_LOCKBAR_LINES = "nbar_lockbar_lines";
    public static final String KEY_LOCKBAR_AOD = "nbar_lockbar_aod";
    public static final String KEY_LOCKBAR_LINES_NOTHINGOS = "nbar_lockbar_lines_nothingos";
    public static final String KEY_GAP_DP = "nbar_gap_dp";
    public static final String KEY_CUTOUT_MARGIN_DP = "nbar_cutout_margin_dp";
    public static final String KEY_IDLE_ENABLED = "nbar_idle_enabled";
    public static final String KEY_IDLE_TEXT = "nbar_idle_text";
    public static final String KEY_EXCLUDED_PACKAGES = "nbar_excluded_packages";

    public static final int DEF_NOWBAR_ENABLED = 1;
    public static final int DEF_LOCKBAR_ENABLED = 1;
    public static final int DEF_SHOW_MEDIA = 1;
    public static final int DEF_NOWBAR_LYRICS = 1;
    public static final int DEF_SHOW_LIVE = 1;
    public static final int DEF_HIDE_NATIVE_LIVE = 1;
    public static final int DEF_HIDE_NATIVE_LOCK_LIVE = 1;
    public static final int DEF_LIVE_ACTIONS = 1;
    public static final int DEF_LOCKBAR_CLOCK = 0;
    public static final int DEF_LOCKBAR_WAVE = 0;
    public static final int DEF_LOCKBAR_LINES = 0;
    public static final int DEF_LOCKBAR_AOD = 1;
    public static final int DEF_LOCKBAR_LINES_NOTHINGOS = 0;
    public static final int DEF_GAP_DP = -4;
    public static final int DEF_CUTOUT_MARGIN_DP = -12;
    public static final int DEF_IDLE_ENABLED = 0;
    public static final String DEF_IDLE_TEXT = "";
    public static final String DEF_EXCLUDED_PACKAGES = "";

    // Ported OneFluid Now Bar style keys (stored as nbar_wa_<wa-key>).
    public static final String WA_PREFIX = "nbar_wa_";
    public static final String[] WA_STYLE_KEYS = {
            "nblook", "nbgal", "nbtint", "nbglow",
            "nbtone", "nbopac", "nbmilk", "nbblur", "nbround", "nbrim", "nbhl",
            "nbglowc", "nbsurfc", "nbtcolor", "nbirin", "nbiri1", "nbiri2", "nbiri3",
            "nbmax", "nblen", "nbmin", "nbhei", "nbtxt", "nbdx", "nbdy",
            "nbspd", "nbbnc", "nbroll", "nbmblur", "nbq", "nbpblur", "nbchg"
    };
    public static final int[] WA_STYLE_DEFS = {
            2, 0, 1, 100,
            0, 100, 85, 18, 100, 100, 100,
            0, 0, 0, 0, -24625, -6309633, -5705512,
            0, 100, 0, 100, 100, 0, 0,
            100, 35, 1, 1, 0, 0, 0
    };

    private NbarSettings() {
    }

    public static int getInt(Context ctx, String key, int def) {
        if (ctx == null) return def;
        try {
            return Settings.Global.getInt(ctx.getContentResolver(), key, def);
        } catch (Throwable t) {
            return def;
        }
    }

    public static boolean getBool(Context ctx, String key, boolean def) {
        return getInt(ctx, key, def ? 1 : 0) != 0;
    }

    public static boolean nowBarEnabled(Context ctx) {
        return getBool(ctx, KEY_NOWBAR_ENABLED, DEF_NOWBAR_ENABLED != 0);
    }

    public static boolean lockbarEnabled(Context ctx) {
        return getBool(ctx, KEY_LOCKBAR_ENABLED, DEF_LOCKBAR_ENABLED != 0);
    }

    public static boolean showMedia(Context ctx) {
        return getBool(ctx, KEY_SHOW_MEDIA, DEF_SHOW_MEDIA != 0);
    }

    public static boolean nowBarLyrics(Context ctx) {
        return getBool(ctx, KEY_NOWBAR_LYRICS, DEF_NOWBAR_LYRICS != 0);
    }

    public static boolean showLive(Context ctx) {
        return getBool(ctx, KEY_SHOW_LIVE, DEF_SHOW_LIVE != 0);
    }

    public static boolean hideNativeLive(Context ctx) {
        return getBool(ctx, KEY_HIDE_NATIVE_LIVE, DEF_HIDE_NATIVE_LIVE != 0);
    }

    public static boolean hideNativeLockLive(Context ctx) {
        return getBool(ctx, KEY_HIDE_NATIVE_LOCK_LIVE, DEF_HIDE_NATIVE_LOCK_LIVE != 0);
    }

    public static boolean liveActions(Context ctx) {
        return getBool(ctx, KEY_LIVE_ACTIONS, DEF_LIVE_ACTIONS != 0);
    }

    public static boolean lockbarClock(Context ctx) {
        return getBool(ctx, KEY_LOCKBAR_CLOCK, DEF_LOCKBAR_CLOCK != 0);
    }

    public static boolean lockbarWave(Context ctx) {
        return getBool(ctx, KEY_LOCKBAR_WAVE, DEF_LOCKBAR_WAVE != 0);
    }

    public static boolean lockbarLines(Context ctx) {
        return getBool(ctx, KEY_LOCKBAR_LINES, DEF_LOCKBAR_LINES != 0);
    }

    public static boolean lockbarShowOnAod(Context ctx) {
        return getBool(ctx, KEY_LOCKBAR_AOD, DEF_LOCKBAR_AOD != 0);
    }

    public static boolean lockbarLinesNothingos(Context ctx) {
        return getBool(ctx, KEY_LOCKBAR_LINES_NOTHINGOS, DEF_LOCKBAR_LINES_NOTHINGOS != 0);
    }

    public static int gapDp(Context ctx) {
        return clamp(getInt(ctx, KEY_GAP_DP, DEF_GAP_DP), -24, 24);
    }

    public static int cutoutMarginDp(Context ctx) {
        return clamp(getInt(ctx, KEY_CUTOUT_MARGIN_DP, DEF_CUTOUT_MARGIN_DP), -24, 24);
    }

    public static boolean idleEnabled(Context ctx) {
        return getBool(ctx, KEY_IDLE_ENABLED, DEF_IDLE_ENABLED != 0);
    }

    public static String idleText(Context ctx) {
        if (ctx == null) return DEF_IDLE_TEXT;
        try {
            String v = Settings.Global.getString(ctx.getContentResolver(), KEY_IDLE_TEXT);
            return v == null ? DEF_IDLE_TEXT : v;
        } catch (Throwable t) {
            return DEF_IDLE_TEXT;
        }
    }

    public static String excludedPackagesRaw(Context ctx) {
        if (ctx == null) return DEF_EXCLUDED_PACKAGES;
        try {
            String v = Settings.Global.getString(ctx.getContentResolver(), KEY_EXCLUDED_PACKAGES);
            return v == null ? DEF_EXCLUDED_PACKAGES : v;
        } catch (Throwable t) {
            return DEF_EXCLUDED_PACKAGES;
        }
    }

    public static Set<String> excludedPackages(Context ctx) {
        LinkedHashSet<String> out = new LinkedHashSet<>();
        String raw = excludedPackagesRaw(ctx);
        if (raw.isEmpty()) return out;
        for (String part : raw.split("[\\s,;]+")) {
            String pkg = part.trim();
            if (!pkg.isEmpty()) out.add(pkg);
        }
        return out;
    }

    public static String normalizePackageList(String raw) {
        if (raw == null) return "";
        LinkedHashSet<String> out = new LinkedHashSet<>();
        for (String part : raw.split("[\\s,;]+")) {
            String pkg = part.trim();
            if (!pkg.isEmpty()) out.add(pkg);
        }
        StringBuilder sb = new StringBuilder();
        for (String pkg : out) {
            if (sb.length() > 0) sb.append(", ");
            sb.append(pkg);
        }
        return sb.toString();
    }

    public static boolean putString(Context ctx, String key, String value) {
        if (ctx == null) return false;
        if (value == null) value = "";
        try {
            if (Settings.Global.putString(ctx.getContentResolver(), key, value)) return true;
        } catch (Throwable ignored) {
        }
        return putGlobalStringViaRoot(key, value);
    }

    private static boolean putGlobalStringViaRoot(String key, String value) {
        try {
            String escaped = "'" + value.replace("'", "'\\''") + "'";
            Process p = Runtime.getRuntime().exec(new String[]{
                    "su", "-c", "settings put global " + key + " " + escaped});
            return p.waitFor() == 0;
        } catch (Throwable t) {
            return false;
        }
    }

    public static boolean putInt(Context ctx, String key, int value) {
        if (ctx == null) return false;
        try {
            if (Settings.Global.putInt(ctx.getContentResolver(), key, value)) return true;
        } catch (Throwable ignored) {
        }
        return putGlobalViaRoot(key, value);
    }

    public static String waKey(String waKey) {
        return WA_PREFIX + waKey;
    }

    public static int getWaStyle(Context ctx, String waKey, int def) {
        return getInt(ctx, waKey(waKey), def);
    }

    public static boolean putWaStyle(Context ctx, String waKey, int value) {
        return putInt(ctx, waKey(waKey), value);
    }

    public static int waStyleDefault(String waKey) {
        for (int i = 0; i < WA_STYLE_KEYS.length; i++) {
            if (WA_STYLE_KEYS[i].equals(waKey)) return WA_STYLE_DEFS[i];
        }
        return 0;
    }

    private static boolean putGlobalViaRoot(String key, int value) {
        try {
            Process p = Runtime.getRuntime().exec(new String[]{
                    "su", "-c", "settings put global " + key + " " + value});
            return p.waitFor() == 0;
        } catch (Throwable t) {
            return false;
        }
    }

    public static boolean resetDefaults(Context ctx) {
        boolean ok = true;
        ok &= putInt(ctx, KEY_NOWBAR_ENABLED, DEF_NOWBAR_ENABLED);
        ok &= putInt(ctx, KEY_LOCKBAR_ENABLED, DEF_LOCKBAR_ENABLED);
        ok &= putInt(ctx, KEY_SHOW_MEDIA, DEF_SHOW_MEDIA);
        ok &= putInt(ctx, KEY_NOWBAR_LYRICS, DEF_NOWBAR_LYRICS);
        ok &= putInt(ctx, KEY_SHOW_LIVE, DEF_SHOW_LIVE);
        ok &= putInt(ctx, KEY_HIDE_NATIVE_LIVE, DEF_HIDE_NATIVE_LIVE);
        ok &= putInt(ctx, KEY_HIDE_NATIVE_LOCK_LIVE, DEF_HIDE_NATIVE_LOCK_LIVE);
        ok &= putInt(ctx, KEY_LIVE_ACTIONS, DEF_LIVE_ACTIONS);
        ok &= putInt(ctx, KEY_LOCKBAR_CLOCK, DEF_LOCKBAR_CLOCK);
        ok &= putInt(ctx, KEY_LOCKBAR_WAVE, DEF_LOCKBAR_WAVE);
        ok &= putInt(ctx, KEY_LOCKBAR_LINES, DEF_LOCKBAR_LINES);
        ok &= putInt(ctx, KEY_LOCKBAR_AOD, DEF_LOCKBAR_AOD);
        ok &= putInt(ctx, KEY_LOCKBAR_LINES_NOTHINGOS, DEF_LOCKBAR_LINES_NOTHINGOS);
        ok &= putInt(ctx, KEY_GAP_DP, DEF_GAP_DP);
        ok &= putInt(ctx, KEY_CUTOUT_MARGIN_DP, DEF_CUTOUT_MARGIN_DP);
        ok &= putInt(ctx, KEY_IDLE_ENABLED, DEF_IDLE_ENABLED);
        ok &= putString(ctx, KEY_IDLE_TEXT, DEF_IDLE_TEXT);
        ok &= putString(ctx, KEY_EXCLUDED_PACKAGES, DEF_EXCLUDED_PACKAGES);
        for (int i = 0; i < WA_STYLE_KEYS.length; i++) {
            ok &= putWaStyle(ctx, WA_STYLE_KEYS[i], WA_STYLE_DEFS[i]);
        }
        return ok;
    }

    public static int clamp(int v, int min, int max) {
        return Math.max(min, Math.min(max, v));
    }
}
