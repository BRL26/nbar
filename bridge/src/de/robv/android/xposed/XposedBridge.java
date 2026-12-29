package de.robv.android.xposed;

import android.util.Log;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Member;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Legacy Xposed bridge for the child loader that hosts OneFluid's classes.
 *
 * Every hook registration made by OneFluid is forwarded to the live
 * BridgeModule instance (installed with setHookRouter) so Vector/libxposed
 * runs the hook and the callbacks pass through the bridge. Logging is also
 * forwarded so OneFluid's own diagnostics appear in the OneFluidBridge log.
 */
public final class XposedBridge {
    public static final String TAG = "VectorLegacyBridge";

    private static volatile Object hookRouter;

    private XposedBridge() {
    }

    public static void setHookRouter(Object router) {
        hookRouter = router;
    }

    public static Object getHookRouter() {
        return hookRouter;
    }

    private static Object callRouter(String name, Object... args) throws Throwable {
        Object router = hookRouter;
        if (router == null) {
            throw new IllegalStateException("no bridge hook router");
        }
        Method target = null;
        for (Method candidate : router.getClass().getMethods()) {
            if (!candidate.getName().equals(name)) continue;
            if (candidate.getParameterTypes().length != args.length) continue;
            target = candidate;
            break;
        }
        if (target == null) {
            throw new NoSuchMethodError(name + "/" + args.length);
        }
        target.setAccessible(true);
        try {
            return target.invoke(router, args);
        } catch (InvocationTargetException e) {
            throw e.getCause() != null ? e.getCause() : e;
        }
    }

    public static void log(String text) {
        if (hookRouter != null) {
            try {
                callRouter("legacyLog", String.valueOf(text));
                return;
            } catch (Throwable ignored) {
            }
        }
        Log.i(TAG, String.valueOf(text));
    }

    public static void log(Throwable throwable) {
        String message = throwable == null ? "null throwable" : Log.getStackTraceString(throwable);
        if (hookRouter != null) {
            try {
                callRouter("legacyLog", message);
                return;
            } catch (Throwable ignored) {
            }
        }
        Log.e(TAG, message);
    }

    public static Set<XC_MethodHook.Unhook> hookAllMethods(
            Class<?> hookClass, String methodName, XC_MethodHook callback) {
        Set<XC_MethodHook.Unhook> installed = new LinkedHashSet<>();
        if (hookClass == null || methodName == null || callback == null) {
            return installed;
        }
        for (Method method : hookClass.getDeclaredMethods()) {
            if (!method.getName().equals(methodName)) continue;
            try {
                XC_MethodHook.Unhook unhook = hookMethod(method, callback);
                if (unhook != null) installed.add(unhook);
            } catch (Throwable t) {
                log("hookAllMethods " + hookClass.getName() + "." + methodName + " failed: " + t);
            }
        }
        return installed;
    }

    public static Set<XC_MethodHook.Unhook> hookAllConstructors(
            Class<?> hookClass, XC_MethodHook callback) {
        Set<XC_MethodHook.Unhook> installed = new LinkedHashSet<>();
        if (hookClass == null || callback == null) {
            return installed;
        }
        for (java.lang.reflect.Constructor<?> constructor : hookClass.getDeclaredConstructors()) {
            try {
                XC_MethodHook.Unhook unhook = hookMethod(constructor, callback);
                if (unhook != null) installed.add(unhook);
            } catch (Throwable t) {
                log("hookAllConstructors " + hookClass.getName() + " failed: " + t);
            }
        }
        return installed;
    }

    public static XC_MethodHook.Unhook hookMethod(Member hookMethod, XC_MethodHook callback) {
        if (hookMethod == null || callback == null) {
            return null;
        }
        if (!(hookMethod instanceof java.lang.reflect.Executable)) {
            log("hookMethod: not an Executable: " + hookMethod);
            return null;
        }
        if (Modifier.isAbstract(hookMethod.getModifiers())) {
            return null;
        }
        if (hookRouter == null) {
            log("stub: hookMethod " + hookMethod + " (no bridge router)");
            return null;
        }
        try {
            Object token = callRouter("legacyHookMethod", hookMethod, callback);
            if (token == null) {
                return null;
            }
            XC_MethodHook.Unhook unhook = new XC_MethodHook.Unhook(hookMethod);
            if (token instanceof Runnable) {
                unhook.setHookAction((Runnable) token);
            }
            return unhook;
        } catch (Throwable t) {
            log("hookMethod " + hookMethod + " failed: " + t);
            return null;
        }
    }

    public static void unhookMethod(Member method, XC_MethodHook callback) {
        if (method == null || callback == null || hookRouter == null) {
            return;
        }
        try {
            callRouter("legacyUnhookMethod", method, callback);
        } catch (Throwable t) {
            log("unhookMethod failed: " + t);
        }
    }

    public static Object invokeOriginalMethod(Member method, Object thisObject, Object[] args)
            throws Throwable {
        if (hookRouter == null) {
            throw new UnsupportedOperationException("legacy Xposed hook stub");
        }
        return callRouter("legacyInvokeOriginal", method, thisObject, args);
    }

    public static int getXposedVersion() {
        return 102;
    }
}
