package de.robv.android.xposed;

import java.lang.reflect.Member;
import java.util.HashMap;
import java.util.Map;

/**
 * Minimal legacy XC_MethodHook shape so OneFluid classes that extend it or
 * reference MethodHookParam link successfully inside the child loader.
 */
public class XC_MethodHook {
    public static final int PRIORITY_DEFAULT = 50;

    public final int priority;

    public XC_MethodHook() {
        this(PRIORITY_DEFAULT);
    }

    public XC_MethodHook(int priority) {
        this.priority = priority;
    }

    protected void beforeHookedMethod(MethodHookParam param) throws Throwable {
    }

    protected void afterHookedMethod(MethodHookParam param) throws Throwable {
    }

    public void callBeforeHookedMethod(MethodHookParam param) {
        try {
            beforeHookedMethod(param);
        } catch (Throwable t) {
            XposedBridge.log(t);
        }
    }

    public void callAfterHookedMethod(MethodHookParam param) {
        try {
            afterHookedMethod(param);
        } catch (Throwable t) {
            XposedBridge.log(t);
        }
    }

    public static final class MethodHookParam {
        public Member method;
        public Object thisObject;
        public Object[] args;
        public Object result;
        public Throwable throwable;
        public boolean returnEarly;

        private final Map<String, Object> extras = new HashMap<>();

        public Object getResult() {
            return result;
        }

        public Object getResultOrThrowable() throws Throwable {
            if (throwable != null) {
                throw throwable;
            }
            return result;
        }

        public void setResult(Object result) {
            this.result = result;
            this.throwable = null;
            this.returnEarly = true;
        }

        public Throwable getThrowable() {
            return throwable;
        }

        public boolean hasThrowable() {
            return throwable != null;
        }

        public void setThrowable(Throwable throwable) {
            this.throwable = throwable;
            this.result = null;
            this.returnEarly = true;
        }

        public Object getObjectExtra(String key) {
            return extras.get(key);
        }

        public void setObjectExtra(String key, Object value) {
            extras.put(key, value);
        }
    }

    public static class Unhook {
        private final Member hookMethod;
        private volatile Runnable hookAction;

        public Unhook() {
            this.hookMethod = null;
        }

        public Unhook(Member hookMethod) {
            this.hookMethod = hookMethod;
        }

        public void setHookAction(Runnable action) {
            this.hookAction = action;
        }

        public Member getHookedMethod() {
            return hookMethod;
        }

        public XC_MethodHook getCallback() {
            return null;
        }

        public void unhook() {
            Runnable action = hookAction;
            if (action != null) {
                action.run();
            }
        }
    }
}
