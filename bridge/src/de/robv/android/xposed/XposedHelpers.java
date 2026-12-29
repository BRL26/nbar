package de.robv.android.xposed;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.Arrays;

/**
 * Reflection-based legacy XposedHelpers implementation for the child loader.
 * Hook helpers route through XposedBridge so they go through the bridge's
 * Vector/libxposed hook backend.
 */
public final class XposedHelpers {
    private XposedHelpers() {
    }

    public static final class ClassNotFoundError extends Error {
        public ClassNotFoundError(String message, Throwable cause) {
            super(message + ": " + cause, cause);
        }
    }

    public static Class<?> findClass(String className, ClassLoader classLoader) {
        try {
            if (classLoader == null) {
                return Class.forName(className);
            }
            return Class.forName(className, false, classLoader);
        } catch (ClassNotFoundException e) {
            throw new ClassNotFoundError(className, e);
        }
    }

    public static Class<?> findClassIfExists(String className, ClassLoader classLoader) {
        try {
            return findClass(className, classLoader);
        } catch (Throwable t) {
            return null;
        }
    }

    public static Field findField(Class<?> clazz, String fieldName) {
        for (Class<?> c = clazz; c != null; c = c.getSuperclass()) {
            try {
                Field f = c.getDeclaredField(fieldName);
                f.setAccessible(true);
                return f;
            } catch (NoSuchFieldException ignored) {
            }
        }
        throw new NoSuchFieldError(fieldName + " in " + clazz.getName());
    }

    public static Field findFieldIfExists(Class<?> clazz, String fieldName) {
        try {
            return findField(clazz, fieldName);
        } catch (Throwable t) {
            return null;
        }
    }

    public static Object getObjectField(Object obj, String fieldName) {
        if (obj == null) throw new NullPointerException("getObjectField(" + fieldName + ") on null");
        try {
            return findField(obj.getClass(), fieldName).get(obj);
        } catch (Throwable t) {
            throw sneaky(t);
        }
    }

    public static void setObjectField(Object obj, String fieldName, Object value) {
        if (obj == null) throw new NullPointerException("setObjectField(" + fieldName + ") on null");
        try {
            findField(obj.getClass(), fieldName).set(obj, value);
        } catch (Throwable t) {
            throw sneaky(t);
        }
    }

    public static boolean getBooleanField(Object obj, String fieldName) {
        Object v = getObjectField(obj, fieldName);
        return v instanceof Boolean && (Boolean) v;
    }

    public static int getIntField(Object obj, String fieldName) {
        Object v = getObjectField(obj, fieldName);
        return v instanceof Number ? ((Number) v).intValue() : 0;
    }

    public static void setBooleanField(Object obj, String fieldName, boolean value) {
        setObjectField(obj, fieldName, Boolean.valueOf(value));
    }

    public static void setIntField(Object obj, String fieldName, int value) {
        setObjectField(obj, fieldName, Integer.valueOf(value));
    }

    public static Object getStaticObjectField(Class<?> clazz, String fieldName) {
        try {
            return findField(clazz, fieldName).get(null);
        } catch (Throwable t) {
            throw sneaky(t);
        }
    }

    public static void setStaticObjectField(Class<?> clazz, String fieldName, Object value) {
        try {
            findField(clazz, fieldName).set(null, value);
        } catch (Throwable t) {
            throw sneaky(t);
        }
    }

    public static Object callMethod(Object obj, String methodName, Object... args) {
        if (obj == null) throw new NullPointerException("callMethod " + methodName + " on null");
        Method m = findMethodBestMatch(obj.getClass(), methodName, args);
        return invoke(m, obj, args);
    }

    public static Object callMethod(Object obj, String methodName,
            Class<?>[] parameterTypes, Object... args) {
        if (obj == null) throw new NullPointerException("callMethod " + methodName + " on null");
        Method m = findMethodExact(obj.getClass(), methodName, parameterTypes);
        return invoke(m, obj, args);
    }

    public static Object callStaticMethod(Class<?> clazz, String methodName, Object... args) {
        Method m = findMethodBestMatch(clazz, methodName, args);
        return invoke(m, null, args);
    }

    public static Object newInstance(Class<?> clazz, Object... args) {
        Object[] actual = args == null ? new Object[0] : args;
        for (Constructor<?> ctor : clazz.getDeclaredConstructors()) {
            if (ctor.getParameterTypes().length != actual.length) continue;
            if (!paramsMatch(ctor.getParameterTypes(), actual)) continue;
            try {
                ctor.setAccessible(true);
                return ctor.newInstance(actual);
            } catch (InvocationTargetException e) {
                throw sneaky(e.getCause());
            } catch (Throwable t) {
                throw sneaky(t);
            }
        }
        throw new NoSuchMethodError("no matching constructor for " + clazz.getName());
    }

    public static XC_MethodHook.Unhook findAndHookMethod(
            Class<?> clazz, String methodName, Object... parameterTypesAndCallback) {
        if (parameterTypesAndCallback.length == 0) {
            throw new IllegalArgumentException("no callback passed to findAndHookMethod");
        }
        Object last = parameterTypesAndCallback[parameterTypesAndCallback.length - 1];
        if (!(last instanceof XC_MethodHook)) {
            throw new IllegalArgumentException("last argument must be a XC_MethodHook");
        }
        XC_MethodHook callback = (XC_MethodHook) last;
        Object[] typeNames = Arrays.copyOf(parameterTypesAndCallback,
                parameterTypesAndCallback.length - 1);
        Class<?>[] parameterTypes = getParameterClasses(clazz.getClassLoader(), typeNames);
        Method method = findMethodExact(clazz, methodName, parameterTypes);
        return XposedBridge.hookMethod(method, callback);
    }

    public static XC_MethodHook.Unhook findAndHookMethod(
            String className, ClassLoader classLoader, String methodName,
            Object... parameterTypesAndCallback) {
        return findAndHookMethod(findClass(className, classLoader), methodName,
                parameterTypesAndCallback);
    }

    public static XC_MethodHook.Unhook findAndHookConstructor(
            Class<?> clazz, Object... parameterTypesAndCallback) {
        if (parameterTypesAndCallback.length == 0) {
            throw new IllegalArgumentException("no callback passed to findAndHookConstructor");
        }
        Object last = parameterTypesAndCallback[parameterTypesAndCallback.length - 1];
        if (!(last instanceof XC_MethodHook)) {
            throw new IllegalArgumentException("last argument must be a XC_MethodHook");
        }
        XC_MethodHook callback = (XC_MethodHook) last;
        Object[] typeNames = Arrays.copyOf(parameterTypesAndCallback,
                parameterTypesAndCallback.length - 1);
        Class<?>[] parameterTypes = getParameterClasses(clazz.getClassLoader(), typeNames);
        Constructor<?> constructor;
        try {
            constructor = clazz.getDeclaredConstructor(parameterTypes);
        } catch (NoSuchMethodException e) {
            throw new NoSuchMethodError(clazz.getName() + ".<init>");
        }
        constructor.setAccessible(true);
        return XposedBridge.hookMethod(constructor, callback);
    }

    public static Method findMethodExact(Class<?> clazz, String methodName,
            Class<?>... parameterTypes) {
        for (Class<?> c = clazz; c != null; c = c.getSuperclass()) {
            try {
                Method m = c.getDeclaredMethod(methodName, parameterTypes);
                m.setAccessible(true);
                return m;
            } catch (NoSuchMethodException ignored) {
            }
        }
        throw new NoSuchMethodError(clazz.getName() + "." + methodName);
    }

    public static Method findMethodExact(Class<?> clazz, String methodName,
            Object... parameterTypes) {
        return findMethodExact(clazz, methodName,
                getParameterClasses(clazz.getClassLoader(), parameterTypes));
    }

    public static Method findMethodExact(String className, ClassLoader classLoader,
            String methodName, Object... parameterTypes) {
        return findMethodExact(findClass(className, classLoader), methodName, parameterTypes);
    }

    public static Method findMethodExactIfExists(String className, ClassLoader classLoader,
            String methodName, Object... parameterTypes) {
        try {
            return findMethodExact(className, classLoader, methodName, parameterTypes);
        } catch (Throwable t) {
            return null;
        }
    }

    private static Class<?>[] getParameterClasses(ClassLoader classLoader, Object[] typeNames) {
        if (typeNames == null) return new Class<?>[0];
        Class<?>[] classes = new Class<?>[typeNames.length];
        for (int i = 0; i < typeNames.length; i++) {
            Object type = typeNames[i];
            if (type instanceof Class<?>) {
                classes[i] = (Class<?>) type;
            } else if (type instanceof String) {
                String name = (String) type;
                if ("boolean".equals(name)) classes[i] = boolean.class;
                else if ("byte".equals(name)) classes[i] = byte.class;
                else if ("char".equals(name)) classes[i] = char.class;
                else if ("short".equals(name)) classes[i] = short.class;
                else if ("int".equals(name)) classes[i] = int.class;
                else if ("long".equals(name)) classes[i] = long.class;
                else if ("float".equals(name)) classes[i] = float.class;
                else if ("double".equals(name)) classes[i] = double.class;
                else if ("void".equals(name)) classes[i] = void.class;
                else classes[i] = findClass(name, classLoader);
            } else {
                throw new IllegalArgumentException("parameter type must be Class or String: " + type);
            }
        }
        return classes;
    }

    private static Method findMethodBestMatch(Class<?> clazz, String methodName, Object... args) {
        Object[] actual = args == null ? new Object[0] : args;
        for (Class<?> c = clazz; c != null; c = c.getSuperclass()) {
            for (Method m : c.getDeclaredMethods()) {
                if (!m.getName().equals(methodName)) continue;
                if (m.getParameterTypes().length != actual.length) continue;
                if (!paramsMatch(m.getParameterTypes(), actual)) continue;
                m.setAccessible(true);
                return m;
            }
        }
        throw new NoSuchMethodError(clazz.getName() + "." + methodName
                + "/" + actual.length + " args");
    }

    private static boolean paramsMatch(Class<?>[] parameterTypes, Object[] args) {
        for (int i = 0; i < parameterTypes.length; i++) {
            Class<?> p = parameterTypes[i];
            Object a = args[i];
            if (p.isPrimitive()) {
                if (a == null) return false;
                if (p == boolean.class && !(a instanceof Boolean)) return false;
                if (p == int.class && !(a instanceof Integer)) return false;
                if (p == long.class && !(a instanceof Long)) return false;
                if (p == float.class && !(a instanceof Float)) return false;
                if (p == double.class && !(a instanceof Double)) return false;
                if (p == short.class && !(a instanceof Short)) return false;
                if (p == byte.class && !(a instanceof Byte)) return false;
                if (p == char.class && !(a instanceof Character)) return false;
            } else if (a != null && !p.isInstance(a)) {
                return false;
            }
        }
        return true;
    }

    private static Object invoke(Method m, Object receiver, Object[] args) {
        try {
            m.setAccessible(true);
            return m.invoke(receiver, args == null ? new Object[0] : args);
        } catch (InvocationTargetException e) {
            throw sneaky(e.getCause());
        } catch (Throwable t) {
            throw sneaky(t);
        }
    }

    private static RuntimeException sneaky(Throwable t) {
        if (t instanceof RuntimeException) return (RuntimeException) t;
        if (t instanceof Error) throw (Error) t;
        return new RuntimeException(t);
    }
}
