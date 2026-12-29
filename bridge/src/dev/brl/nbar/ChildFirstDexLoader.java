package dev.brl.nbar;

import dalvik.system.DexClassLoader;

/**
 * One shared child classloader for OneFluid classes.
 *
 * OneFluid's classes live in the obfuscated defpackage.* namespace. The host
 * SystemUI loader has no defpackage classes (verified), but we still prefer
 * the child dex for OneFluid's packages so a future host collision cannot
 * silently substitute the wrong class. Everything else delegates to the host
 * loader (framework and SystemUI classes).
 */
final class ChildFirstDexLoader extends DexClassLoader {
    private static final String[] CHILD_FIRST_PREFIXES = {
            "defpackage.",
            "com.fluidmilk.",
            "de.robv.android.xposed.",
            "com.google.firebase.components.BuildConfig",
            "com.google.mlkit."
    };

    ChildFirstDexLoader(String dexPath, String optimizedDirectory, ClassLoader parent) {
        super(dexPath, optimizedDirectory, null, parent);
    }

    private static boolean childFirst(String name) {
        // OneFluid's obfuscated classes are in the default package (no dot).
        // JADX shows them under its synthetic "defpackage" folder, but the
        // real dex descriptors are Lgx;, Lwa;, Lkk;, ...
        if (name.indexOf('.') < 0) return true;
        for (String prefix : CHILD_FIRST_PREFIXES) {
            if (name.startsWith(prefix)) return true;
        }
        return false;
    }

    @Override
    protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
        // Android's ClassLoader has no getClassLoadingLock(String); lock on this.
        synchronized (this) {
            Class<?> c = findLoadedClass(name);
            if (c == null) {
                if (childFirst(name)) {
                    try {
                        c = findClass(name);
                    } catch (ClassNotFoundException ignored) {
                    }
                }
                if (c == null) {
                    c = super.loadClass(name, resolve);
                }
            } else if (resolve) {
                resolveClass(c);
            }
            return c;
        }
    }
}
