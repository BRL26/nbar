package de.robv.android.xposed;

import java.io.File;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/**
 * Minimal XSharedPreferences stand-in for the child loader. OneFluid only
 * uses this on its legacy settings-sync paths; returning an empty map makes
 * those paths fall back to the settings provider/Android APIs.
 */
public final class XSharedPreferences {
    private final File file;

    public XSharedPreferences(String packageName) {
        this(packageName, packageName + "_preferences");
    }

    public XSharedPreferences(String packageName, String prefsName) {
        this.file = new File("/data/data/" + packageName
                + "/shared_prefs/" + prefsName + ".xml");
    }

    public File getFile() {
        return file;
    }

    public void makeWorldReadable() {
    }

    public boolean hasFileChanged() {
        return false;
    }

    public void reload() {
    }

    public Map<String, ?> getAll() {
        return new HashMap<String, Object>();
    }

    public boolean contains(String key) {
        return false;
    }

    public boolean getBoolean(String key, boolean defValue) {
        return defValue;
    }

    public int getInt(String key, int defValue) {
        return defValue;
    }

    public long getLong(String key, long defValue) {
        return defValue;
    }

    public float getFloat(String key, float defValue) {
        return defValue;
    }

    public String getString(String key, String defValue) {
        return defValue;
    }

    public Set<String> getStringSet(String key, Set<String> defValues) {
        return defValues;
    }
}
