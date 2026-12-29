package android.app;

import java.lang.reflect.Method;

/**
 * Small AndroidAppHelper stand-in for the child loader hosting OneFluid.
 * OneFluid only calls currentApplication(), which we resolve through
 * ActivityThread exactly like the framework helper does.
 */
public final class AndroidAppHelper {
    private AndroidAppHelper() {
    }

    public static Application currentApplication() {
        try {
            Class<?> activityThread = Class.forName("android.app.ActivityThread");
            try {
                Method current = activityThread.getDeclaredMethod("currentApplication");
                current.setAccessible(true);
                Object value = current.invoke(null);
                if (value instanceof Application) {
                    return (Application) value;
                }
            } catch (Throwable ignored) {
            }
            Method currentThread = activityThread.getDeclaredMethod("currentActivityThread");
            currentThread.setAccessible(true);
            Object thread = currentThread.invoke(null);
            if (thread != null) {
                for (String name : new String[]{"getApplication", "getSystemUiContext"}) {
                    try {
                        Method m = activityThread.getDeclaredMethod(name);
                        m.setAccessible(true);
                        Object value = m.invoke(thread);
                        if (value instanceof Application) {
                            return (Application) value;
                        }
                    } catch (Throwable ignored) {
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    public static String currentPackageName() {
        Application app = currentApplication();
        return app != null ? app.getPackageName() : "android";
    }

    public static String currentProcessName() {
        return currentPackageName();
    }
}
