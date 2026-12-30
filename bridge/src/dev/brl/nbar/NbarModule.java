package dev.brl.nbar;

import android.app.Application;
import android.app.KeyguardManager;
import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ApplicationInfo;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Shader;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.Typeface;
import android.graphics.Rect;
import android.graphics.Region;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.Icon;
import android.hardware.display.DisplayManager;
import android.media.MediaMetadata;
import android.media.session.PlaybackState;
import android.media.session.MediaController;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.provider.Settings;
import android.service.notification.NotificationListenerService;
import android.text.TextPaint;
import android.text.TextUtils;
import android.text.format.DateUtils;
import android.service.notification.StatusBarNotification;
import android.util.Log;
import android.view.Display;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.ViewConfiguration;
import android.view.ViewTreeObserver;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.RemoteViews;
import android.widget.TextView;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.reflect.Constructor;
import java.lang.reflect.Executable;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Member;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.XposedModule;
import io.github.libxposed.api.XposedModuleInterface;

/**
 * Nbar (dev.brl.nbar): standalone Now Bar + Lockbar module for Nothing OS.
 * The renderer core is bundled in the module APK (assets/fluidcore.dex) and
 * loaded in a child dex loader; no OneFluid APK is needed or referenced.
 * Settings live in Settings.Global under nbar_* and are edited in SettingsActivity.
 */
public final class NbarModule extends XposedModule {
    private static final String TAG = "Nbar";
    private static final String BRIDGE_PKG = "dev.brl.nbar";

    private static final String STATE_FLUIDBAR = "nbar_nowbar_state";
    private static final String STATE_LOCKBAR = "nbar_lockbar_state";
    private static final String STATE_CORE = "nbar_core_state";

    private static final AtomicBoolean STARTED = new AtomicBoolean(false);
    private static final AtomicBoolean CORE_READY = new AtomicBoolean(false);
    private static final AtomicBoolean NOTIFICATION_HOOKS_INSTALLED = new AtomicBoolean(false);
    private static final AtomicBoolean SUPPRESSION_HOOK_INSTALLED = new AtomicBoolean(false);
    private static volatile String lastSuppressedLog = "";
    private static volatile boolean fluidbarExperimentActive;
    private static volatile boolean lockbarExperimentActive;
    private static volatile boolean lockbarStateWatcherRunning;

    private static volatile boolean lockbarLinesFlag;
    private static volatile boolean lockbarShowOnAodFlag = true;
    private static volatile boolean lockbarLinesNothingosFlag;
    private static volatile boolean lockbarLinesFlagReady;
    private static volatile boolean lockbarLinesErrorLogged;
    private static volatile boolean lineGlassSuppressed;
    private static volatile boolean lineAnimActive;
    private static volatile float lineAnimFrom;
    private static volatile long lineAnimStartMs;
    private static volatile boolean lineVisualTarget;
    private static volatile boolean lineVisualTargetReady;
    private static final class LineTextCapture {
        Canvas canvas;
        TextPaint paint;
        String text;
        float x;
        float yCenter;
        float maxWidth;
        float density;
        int color;
        float alpha;
        int shadow;
    }
    private static final ArrayList<LineTextCapture> lineTextCaptures = new ArrayList<>();
    private static volatile boolean lineTextCaptureActive;
    private static final long LINE_ANIM_DURATION_MS = 340L;
    private static volatile RectF linePillRect;
    private static volatile float linePillAlpha = 1f;
    private static volatile boolean linePillCaptured;
    private static volatile Context bridgeContext;
    private static volatile String legacyEntryClass;
    private static volatile Class<?> legacyHookClass;
    private static volatile ClassLoader legacyChildLoader;
    private static volatile int legacyHooksInstalled;
    private static volatile long legacyCallbackInvocations;
    private static final Map<Executable, LegacyHookGroup> legacyHookGroups = new ConcurrentHashMap<>();
    private static volatile Class<?> legacyWaClass;
    private static volatile Method legacyWaNMethod;
    private static volatile int bridgeNotifHookCount;
    private static volatile String bridgeNotifHookState = "not installed";
    private static final Map<String, StatusBarNotification> bridgeNotifications = new LinkedHashMap<>();
    private static final Map<String, Integer> bridgeNotificationImportance = new ConcurrentHashMap<>();
    private static volatile String bridgeNowBarSignature = "";
    private static volatile List<Object> liveChipSnapshot = Collections.emptyList();
    private static final Object liveChipLock = new Object();
    private static volatile String lastLiveChipCaptureLog = "";
    private static final Map<Object, Object> liveChipIconCache =
            Collections.synchronizedMap(new IdentityHashMap<>());
    private static volatile Method hostFlowOfMethod;
    private static volatile Object hiddenPromotedVisibilityFlow;
    private static final String LIVE_CLICK_ACTION = "dev.brl.nbar.LIVE_CLICK";
    private static final Object liveClickLock = new Object();
    private static final Map<String, Object> liveClickBehaviors = new LinkedHashMap<>();
    private static volatile boolean liveClickReceiverRegistered;
    private static volatile View fluidbarClockView;
    private static volatile Field fluidbarWidthAnimField;
    private static volatile Field fluidbarAnimCurField;
    private static volatile Field fluidbarAnimTargetField;
    private static volatile Field fluidbarCardRightField;
    private static volatile Field fluidbarGxC1Field;
    private static volatile Field fluidbarGxD1Field;
    private static volatile ViewTreeObserver fluidbarOwnWindowVto;
    private static volatile ViewTreeObserver.OnPreDrawListener fluidbarOwnWindowClampListener;
    private static volatile int fluidbarAppliedStyleHash = Integer.MIN_VALUE;
    private static volatile long fluidbarLastClampLog;
    private static volatile float fluidbarLastClampWidth = Float.NaN;
    private static volatile float fluidbarClockRight = Float.NaN;
    private static volatile float fluidbarClockGap = Float.NaN;
    private static volatile Handler bridgeRefreshHandler;
    private static final AtomicBoolean LOCKBAR_EXPERIMENT_STARTED = new AtomicBoolean(false);
    private static final AtomicBoolean LOCKBAR_HOOK_INSTALLED = new AtomicBoolean(false);
    private static volatile ClassLoader hostLoader;
    private static volatile ClassLoader childLoader;

    // Compose root-element integration state (see installLockbarComposeHook).
    private static volatile boolean lockbarComposeArmed;
    private static volatile LockbarClasses lockbarRuntimeClasses;
    private static volatile Context lockbarRuntimeContext;
    private static volatile Object lockbarRootKey;
    private static volatile Object lockbarFunction1Factory;
    private static volatile Object lockbarFunction1Update;
    private static volatile Class<?> lockbarFunction2Class;
    private static volatile Object lockbarComposedModifier;
    private static volatile Object lockbarUnitInstance;
    private static volatile Method lockbarAndroidViewMethod;
    private static volatile Method lockbarStartRestartGroup;
    private static volatile Method lockbarEndRestartGroup;
    private static volatile Method lockbarElementMethod;
    private static volatile Method lockbarScopeUpdateScopeUpdate;
    private static volatile View lockbarCurrentHost;
    private static volatile View lockbarOjView;
    private static volatile boolean lockbarOverlayHidden;
    private static volatile Object lockbarContentScope;
    private static volatile Method lockbarScopeGetContentScope;
    private static volatile Method lockbarIsIdleWithOverlay;

    private void note(String msg) {
        Log.i(TAG, msg);
        try {
            log(Log.INFO, TAG, msg);
        } catch (Throwable ignored) {
        }
    }

    @Override
    public void onModuleLoaded(XposedModuleInterface.ModuleLoadedParam param) {
        note("module loaded: api=" + getApiVersion()
                + " framework=" + getFrameworkName() + " " + getFrameworkVersion()
                + " ourCL=" + NbarModule.class.getClassLoader());
    }

    @Override
    public void onPackageReady(XposedModuleInterface.PackageReadyParam param) {
        if (!"com.android.systemui".equals(param.getPackageName())) return;

        ClassLoader cl = param.getClassLoader();
        // onPackageReady fires multiple times with different loaders; only the
        // one that can see SystemUI classes is the real host loader.
        try {
            Class.forName("com.android.systemui.keyguard.ui.view.KeyguardRootView", false, cl);
        } catch (Throwable t) {
            note("package ready (skip loader without SystemUI classes): " + cl);
            return;
        }
        if (!STARTED.compareAndSet(false, true)) return;
        hostLoader = cl;
        note("package ready (systemui host): first=" + param.isFirstPackage()
                + " cl=" + cl + " defaultCL=" + param.getDefaultClassLoader());
        // Install the stable NotificationListener hooks immediately so the
        // real Now Bar items come from live media/live/progress notifications.
        installNotificationHooks();
        // Load the bundled renderer core and hook native live-activity chips early.
        scheduleEarlyCore(0);
        // Lockbar needs its Compose hook installed before the lockscreen root
        // is first composed, so arm it immediately when the setting is enabled.
        scheduleEarlyLockbar(0);
        scheduleDispatch(0);
    }

    private void scheduleEarlyCore(int attempt) {
        long delay = attempt == 0 ? 0L : 25L;
        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            try {
                if (CORE_READY.get()) return;
                Context ctx = resolveSystemUiContext();
                if (ctx == null) {
                    if (attempt < 80) scheduleEarlyCore(attempt + 1);
                    else note("core early load: no SystemUI context after retries");
                    return;
                }
                Context appCtx = ctx.getApplicationContext() != null ? ctx.getApplicationContext() : ctx;
                ensureNbarCore(appCtx);
                startLockbarStateWatcher();
            } catch (Throwable t) {
                note("core early start failed: " + Log.getStackTraceString(t));
            }
        }, delay);
    }

    private void scheduleEarlyLockbar(int attempt) {
        long delay = attempt == 0 ? 0L : 25L;
        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            try {
                if (lockbarExperimentActive) return;
                Context ctx = resolveSystemUiContext();
                if (ctx == null) {
                    if (attempt < 80) {
                        scheduleEarlyLockbar(attempt + 1);
                    } else {
                        note("lockbar early check: no SystemUI context after retries");
                    }
                    return;
                }
                Context appCtx = ctx.getApplicationContext() != null ? ctx.getApplicationContext() : ctx;
                if (!NbarSettings.lockbarEnabled(appCtx)) {
                    if (attempt == 0) note("lockbar disabled in settings");
                    return;
                }
                if (attempt == 0) note("lockbar early check: enabled in settings");
                runLockbarExperiment(appCtx);
            } catch (Throwable t) {
                note("lockbar early check failed: " + Log.getStackTraceString(t));
            }
        }, delay);
    }

    // ------------------------------------------------------------ settings / context

    private void scheduleDispatch(int attempt) {
        long delay = attempt == 0 ? 1500L : 1000L;
        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            try {
                Context ctx = resolveSystemUiContext();
                if (ctx == null) {
                    if (attempt < 15) {
                        scheduleDispatch(attempt + 1);
                    } else {
                        note("no SystemUI context after retries; settings unread");
                    }
                    return;
                }
                Context appCtx = ctx.getApplicationContext() != null ? ctx.getApplicationContext() : ctx;
                ensureNbarCore(appCtx);
                startLockbarStateWatcher();

                boolean nowbar = NbarSettings.nowBarEnabled(appCtx);
                boolean lockbar = NbarSettings.lockbarEnabled(appCtx);
                note("settings: nowbar=" + nowbar + " lockbar=" + lockbar
                        + " media=" + NbarSettings.showMedia(appCtx)
                        + " live=" + NbarSettings.showLive(appCtx)
                        + " hideNativeLive=" + NbarSettings.hideNativeLive(appCtx)
                        + " hideNativeLockLive=" + NbarSettings.hideNativeLockLive(appCtx)
                        + " liveActions=" + NbarSettings.liveActions(appCtx)
                        + " lockClock=" + NbarSettings.lockbarClock(appCtx)
                        + " wave=" + NbarSettings.lockbarWave(appCtx)
                        + " gapDp=" + NbarSettings.gapDp(appCtx)
                        + " marginDp=" + NbarSettings.cutoutMarginDp(appCtx));
                if (nowbar) {
                    runFluidBarExperiment(appCtx);
                } else {
                    putGlobalString(appCtx, STATE_FLUIDBAR, "disabled in settings");
                }
                if (lockbar && !lockbarExperimentActive) {
                    runLockbarExperiment(appCtx);
                } else if (!lockbar) {
                    putGlobalString(appCtx, STATE_LOCKBAR, "disabled in settings");
                }
            } catch (Throwable t) {
                note("dispatch failed: " + Log.getStackTraceString(t));
            }
        }, delay);
    }

    private Context resolveSystemUiContext() {
        Context fallback = null;
        try {
            Class<?> at = Class.forName("android.app.ActivityThread");
            Method current = at.getDeclaredMethod("currentActivityThread");
            current.setAccessible(true);
            Object thread = current.invoke(null);
            if (thread != null) {
                for (String name : new String[]{"getApplication", "getSystemUiContext", "getSystemContext"}) {
                    try {
                        Method m = at.getDeclaredMethod(name);
                        m.setAccessible(true);
                        Object v = m.invoke(thread);
                        if (v instanceof Context) {
                            Context c = (Context) v;
                            if ("getApplication".equals(name)) {
                                note("context from ActivityThread.getApplication: " + c);
                                return c;
                            }
                            if (fallback == null) fallback = c;
                        }
                    } catch (Throwable ignored) {
                    }
                }
            }
        } catch (Throwable t) {
            note("context resolve ActivityThread failed: " + t);
        }
        if (fallback != null) {
            note("context fallback from ActivityThread: " + fallback);
            return fallback;
        }
        try {
            Class<?> at = Class.forName("android.app.ActivityThread");
            Method cur = at.getDeclaredMethod("currentApplication");
            cur.setAccessible(true);
            Object v = cur.invoke(null);
            if (v instanceof Context) {
                note("context from ActivityThread.currentApplication: " + v);
                return (Context) v;
            }
        } catch (Throwable t) {
            note("context resolve currentApplication failed: " + t);
        }
        return null;
    }

    private int readGlobalInt(Context ctx, String key) {
        try {
            return Settings.Global.getInt(ctx.getContentResolver(), key, 0);
        } catch (Throwable t) {
            note("read flag failed " + key + ": " + t);
            return 0;
        }
    }

    private void putGlobalInt(Context ctx, String key, int value) {
        try {
            Settings.Global.putInt(ctx.getContentResolver(), key, value);
        } catch (Throwable t) {
            note("write flag failed " + key + "=" + value + ": " + t);
        }
    }

    private void putGlobalString(Context ctx, String key, String value) {
        try {
            Settings.Global.putString(ctx.getContentResolver(), key, value);
            note("state " + key + " = " + value);
        } catch (Throwable t) {
            note("write state failed " + key + ": " + t);
        }
    }

    // ------------------------------------------------------------ child classloader

    private String apkPath(Context ctx, String pkg) {
        try {
            ApplicationInfo ai = ctx.getPackageManager().getApplicationInfo(pkg, 0);
            if (ai != null && ai.sourceDir != null) return ai.sourceDir;
        } catch (Throwable t) {
            note("getApplicationInfo(" + pkg + ") failed: " + t);
        }
        return null;
    }

    private String extractBundledCoreDex(Context ctx) throws Exception {
        String apk = apkPath(ctx, BRIDGE_PKG);
        if (apk == null) throw new IllegalStateException("missing Nbar APK path");
        File apkFile = new File(apk);
        String tag = apkFile.lastModified() + "-" + apkFile.length();
        File base = ctx.getCodeCacheDir();
        if (base == null) base = ctx.getCacheDir();
        File dir = new File(base, "nbar-core");
        if (!dir.exists() && !dir.mkdirs()) throw new IllegalStateException("cannot create " + dir);
        File dexFile = new File(dir, "fluidcore-" + tag + ".dex");
        if (dexFile.exists() && dexFile.length() > 0) {
            // Android rejects loading a writable dex file into the process.
            dexFile.setReadOnly();
            return dexFile.getAbsolutePath();
        }
        File tmp = new File(dir, "fluidcore-" + tag + ".tmp");
        try (ZipFile zip = new ZipFile(apk)) {
            ZipEntry entry = zip.getEntry("assets/fluidcore.dex");
            if (entry == null) throw new IllegalStateException("assets/fluidcore.dex missing from APK");
            try (InputStream in = zip.getInputStream(entry); OutputStream out = new FileOutputStream(tmp)) {
                byte[] buf = new byte[64 * 1024];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            }
        }
        if (!tmp.renameTo(dexFile)) {
            //noinspection ResultOfMethodCallIgnored
            dexFile.delete();
            if (!tmp.renameTo(dexFile)) throw new IllegalStateException("cannot move core dex into place");
        }
        dexFile.setReadOnly();
        note("extracted bundled fluidcore dex: " + dexFile + " bytes=" + dexFile.length());
        return dexFile.getAbsolutePath();
    }

    private ClassLoader getOrCreateChildLoader(Context ctx) throws Exception {
        if (childLoader != null) return childLoader;
        String dexPath = extractBundledCoreDex(ctx) + File.pathSeparator + apkPath(ctx, BRIDGE_PKG);
        File apkFile = new File(apkPath(ctx, BRIDGE_PKG));
        String tag = apkFile.lastModified() + "-" + apkFile.length();
        File base = ctx.getCodeCacheDir();
        if (base == null) base = ctx.getCacheDir();
        String optDir = null;
        try {
            File dir = new File(base, "nbar-opt-" + tag);
            if (dir.exists() || dir.mkdirs()) optDir = dir.getAbsolutePath();
        } catch (Throwable t) {
            note("optimized dir failed: " + t);
        }
        note("creating bundled child loader: dexPath=" + dexPath
                + " optDir=" + optDir + " parent=" + hostLoader);
        ChildFirstDexLoader loader = new ChildFirstDexLoader(dexPath, optDir, hostLoader);
        childLoader = loader;
        return loader;
    }

    private Class<?> checkClass(ClassLoader child, String name, List<String> missing) {
        try {
            Class<?> c = Class.forName(name, false, child);
            note("child resolves " + name + " -> " + c.getName()
                    + " ownLoader=" + (c.getClassLoader() == child));
            return c;
        } catch (Throwable t) {
            note("child MISSING " + name + " -> " + t);
            missing.add(name);
            return null;
        }
    }

    // ------------------------------------------------------------ fluid bar experiment

    // ------------------------------------------------------------ fluid bar experiment (embedded)

    private static volatile FluidNowBarSlot fluidbarSlot;
    private static volatile ViewGroup fluidbarHostView;
    private static volatile View fluidbarGxView;
    private static volatile Class<?> fluidbarGxClass;
    private static volatile Class<?> fluidbarKkClass;
    private static volatile ViewGroup fluidbarHostListenerHost;
    private static volatile View fluidbarHostListenerRoot;
    private static volatile View fluidbarStatusBarRoot;
    private static volatile ViewTreeObserver.OnPreDrawListener fluidbarIconPreDrawListener;
    private static volatile ViewGroup fluidbarSuppressedHost;
    private static volatile View fluidbarNativeIconsView;
    private static volatile Class<?> fluidbarWaClass;
    private static volatile Field fluidbarWaJField;
    private static volatile Method fluidbarWaGMethod;
    private static volatile Method fluidbarWaNMethod;
    private static volatile int fluidbarOriginalNblx = Integer.MIN_VALUE;
    private static volatile Field fluidbarW0Field;
    private static volatile ViewTreeObserver.OnPreDrawListener fluidbarMeasureListener;
    private static volatile float fluidbarLastW0Left = Float.NaN;
    private static volatile int fluidbarBakedNblxSteps = 0;
    private static volatile Rect fluidbarLastCutoutInBar;
    private static volatile float fluidbarLastAnchorLeft = Float.NaN;
    private static volatile float fluidbarLastNaturalLeft = Float.NaN;
    private static volatile float fluidbarLastTargetLeft = Float.NaN;
    private static volatile int fluidbarLastAppliedSteps = 0;
    private static volatile ViewTreeObserver.OnPreDrawListener fluidbarIconMirrorListener;
    private static volatile View fluidbarIconMirrorRoot;
    private static volatile FluidNowBarWindowProxy fluidbarProxy;
    private static volatile boolean fluidbarWatcherRunning;
    private static volatile Method fluidbarUwNMethod;
    private static volatile Field fluidbarGxR0Field;
    private static volatile Field fluidbarGxZ0Field;
    private static volatile Field fluidbarGxL3Field;
    private static volatile Field fluidbarGxB1Field;
    private static volatile Field fluidbarGxHField;
    private static volatile Field fluidbarGxY2Field;
    private static volatile Field fluidbarGxV2Field;
    private static volatile Field fluidbarGxW2Field;
    private static volatile Field fluidbarGxX2Field;
    private static volatile Field fluidbarGxP1Field;
    private static volatile Field fluidbarGxQ0Field;
    private static volatile Field fluidbarGxQ1Field;
    private static volatile Field fluidbarGxP0Field;
    private static volatile Field fluidbarGxO1Field;
    private static volatile Field fluidbarGxX1Field;
    private static volatile Field fluidbarGxW1Field;
    private static volatile Field fluidbarCxOField;
    private static volatile Field fluidbarCxCField;
    private static volatile Field fluidbarCxFField;
    private static volatile Field fluidbarCxIField;
    private static final Object FLUIDBAR_PROGRESS_LOCK = new Object();
    private static volatile Class<?> fluidbarExClass;
    private static volatile Field fluidbarExFField;
    private static volatile Field fluidbarExGField;
    private static volatile Field fluidbarExIField;
    private static volatile Field fluidbarGxH1Field;
    private static volatile Field fluidbarGxO0Field;
    private static volatile Field fluidbarGxN3Field;
    private static volatile Field fluidbarGxZAnimField;
    private static volatile Field fluidbarGxO3Field;
    private static volatile Field fluidbarJkAField;
    private static volatile Method fluidbarGxM1Method;
    private static volatile Method fluidbarGxV0Method;
    private static volatile Method fluidbarGxVMethod;
    private static volatile Method fluidbarGxU0Method;
    private static volatile Method fluidbarGxHMethod;
    private static volatile Method fluidbarGxT0Method;
    private static volatile Method fluidbarGxK1Method;
    private static volatile Method fluidbarGxI0Method;
    private static volatile Method fluidbarGxCMethod;
    private static volatile Method fluidbarGxAStaticMethod;
    private static volatile Method fluidbarKkMMethod;
    private static volatile boolean fluidbarReflectionReady;
    private static volatile boolean fluidbarMarqueeLoopStarted;
    private static volatile int fluidbarMarqueePhase = -1;
    private static volatile long fluidbarMarqueePhaseStart;
    private static volatile long fluidbarMarqueeDuration;
    private static volatile long fluidbarMarqueeEndZ0;
    private static volatile Object fluidbarMarqueeEx;
    private static volatile String fluidbarMarqueeText;
    private static volatile float fluidbarMarqueeAvail = -1f;
    private static volatile float fluidbarMarqueeFadeApplied = -1f;
    private static final Object fluidbarItemsLock = new Object();
    private static final Set<String> fluidbarDismissedFingerprints = new HashSet<>();
    private static volatile String fluidbarPrimaryId = "";
    private static volatile List<String> fluidbarOrderIds = new ArrayList<>();
    private static volatile Object fluidbarLastWaObject;
    private static final int FLUIDBAR_MAX_CANDIDATES = 8;
    private static final int FLUIDBAR_MAX_ITEMS = 4;

    // ---- idle bar + shared text marquee ----
    private static final String NBAR_IDLE_ID = "nbar-idle";
    private static final Object NBAR_MARQUEE_LOCK = new Object();
    private static final Map<String, MarqueeState> nbarMarqueeStates = new LinkedHashMap<>();
    private static volatile boolean nbarMarqueeLoopRunning;
    private static final long NBAR_MARQUEE_PRE_MS = 2800L;
    private static final long NBAR_MARQUEE_HOLD_MS = 1800L;
    private static final long NBAR_MARQUEE_RETURN_MS = 750L;
    private static final float NBAR_IDLE_PAD_DP = 8f;
    private static final float NBAR_IDLE_MIN_WIDTH_RATIO = 0.82f;
    private static final AtomicBoolean LOCKBAR_RENDER_HOOKS_INSTALLED = new AtomicBoolean(false);
    private static final AtomicBoolean GX_RENDER_HOOKS_INSTALLED = new AtomicBoolean(false);
    private static final AtomicBoolean BLUR_HOOKS_INSTALLED = new AtomicBoolean(false);
    private static volatile Field fluidUwXField;
    private static volatile int uwFallbackResets;
    private static volatile float liveGlassFrost = 0.85f;
    private static final Path liveGlassScratchPath = new Path();
    private static final ThreadLocal<Integer> COLLAPSED_PILL_DEPTH = new ThreadLocal<Integer>() {
        @Override
        protected Integer initialValue() {
            return 0;
        }
    };
    private static volatile Method lockbarI1Method;
    private static volatile Method lockbarJ1Method;
    private static volatile Method lockbarV0Method;
    private static volatile long lockbarAodTickLast;
    private static volatile long lockbarAodLogLast;
    private static volatile boolean lockbarAodCollapseActive;
    private static volatile long lockbarAodCollapseStartMs;
    private static volatile Method lockbarCloseMediaCardMethod;
    private static volatile Method lockbarCloseListMethod;
    private static volatile Method fluidbarUwKMethod;
    private static volatile Field fluidbarGxSField;
    private static volatile Method fluidbarJkCMethod;
    private static volatile Class<?> fluidbarExClass2;
    private static volatile Field fluidbarExAField;
    private static volatile Field fluidbarExG2Field;
    private static volatile Field fluidbarExHField;
    private static volatile Field fluidbarExBField;
    private static volatile float lastIdleBarWidth = -1f;
    private static volatile Paint idleMeasurePaint;

    private static final class MarqueeState {
        String text;
        float fontSize;
        float maxWidth;
        float textWidth;
        float overflow;
        int owner;
        int phase;
        long phaseStart;
        long duration;
        long lastSeen;
    }

    private void runFluidBarExperiment(Context ctx) {
        putGlobalString(ctx, STATE_FLUIDBAR, "starting");
        fluidbarExperimentActive = true;
        bridgeContext = ctx;
        try {
            ensureNbarCore(ctx);
            ClassLoader child = getOrCreateChildLoader(ctx);

            List<String> missing = new ArrayList<>();
            Class<?> legacyBridge = checkClass(child, "de.robv.android.xposed.XposedBridge", missing);
            Class<?> gxClass = checkClass(child, "gx", missing);
            Class<?> waClass = checkClass(child, "wa", missing);
            Class<?> kkClass = checkClass(child, "kk", missing);
            if (!missing.isEmpty()) {
                fail(ctx, STATE_FLUIDBAR, "class resolution missing " + missing);
                return;
            }

            try {
                Method logM = legacyBridge.getMethod("log", String.class);
                logM.invoke(null, "Nbar: bundled XposedBridge.log via child loader OK");
                note("bundled XposedBridge.log invoked via child loader OK");
            } catch (Throwable t) {
                note("bundled XposedBridge.log invoke failed: " + Log.getStackTraceString(t));
                fail(ctx, STATE_FLUIDBAR, "bundled XposedBridge unusable: " + t);
                return;
            }

            Field kkA = kkClass.getDeclaredField("a");
            kkA.setAccessible(true);
            kkA.set(null, hostLoader);
            note("kk.a = " + kkA.get(null));

            // wa.j: enable the Now Bar; nbcard=1 allows kk.a()/L0() expansion.
            Field waJ = waClass.getDeclaredField("j");
            waJ.setAccessible(true);
            Object waObj = waJ.get(null);
            if (waObj == null) {
                Class<?> v6 = Class.forName("v6", false, child);
                Method dM = waClass.getDeclaredMethod("d", v6);
                dM.setAccessible(true);
                waObj = dM.invoke(null, new Object[]{null});
            }
            Method waN = waClass.getDeclaredMethod("n", int.class, String.class);
            waN.setAccessible(true);
            waJ.set(null, waObj);
            Method waG = waClass.getDeclaredMethod("g", String.class);
            waG.setAccessible(true);
            fluidbarWaClass = waClass;
            fluidbarWaJField = waJ;
            fluidbarWaGMethod = waG;
            fluidbarWaNMethod = waN;
            try {
                Class<?> uwCls = Class.forName("uw", false, child);
                Method uwN = uwCls.getDeclaredMethod("n", waClass, boolean.class);
                uwN.setAccessible(true);
                fluidbarUwNMethod = uwN;
                note("fluidbar style refresh resolved: uw.n(wa,boolean)");
            } catch (Throwable t) {
                note("fluidbar style refresh resolve failed: " + unwrap(t));
            }
            applyNbarStyleSettings(ctx, waObj, waN);
            fluidbarLastW0Left = Float.NaN;
            fluidbarBakedNblxSteps = 0;
            try {
                Object nblxVal = waG.invoke(waObj, "nblx");
                if (nblxVal instanceof Number) {
                    fluidbarOriginalNblx = ((Number) nblxVal).intValue();
                }
                note("fluidbar auto-measure base nblx=" + fluidbarOriginalNblx);
            } catch (Throwable t) {
                note("fluidbar read base nblx failed: " + unwrap(t));
            }
            note("wa settings: nb=" + waG.invoke(waObj, "nb")
                    + " nbcard=" + waG.invoke(waObj, "nbcard")
                    + " nblook=" + waG.invoke(waObj, "nblook")
                    + " nblx=" + waG.invoke(waObj, "nblx"));

            Method kkK = kkClass.getDeclaredMethod("k");
            kkK.setAccessible(true);
            boolean kkEnabled = Boolean.TRUE.equals(kkK.invoke(null));
            note("kk.k() = " + kkEnabled);
            if (!kkEnabled) {
                fail(ctx, STATE_FLUIDBAR, "kk.k() false after wa nb=1");
                return;
            }
            note("kk.a() = " + kkClass.getDeclaredMethod("a").invoke(null));

            installGxRenderHooks(gxClass);
            installRealItems(gxClass);
            startEmbeddedFluidBar(ctx, gxClass, kkClass, 0);
        } catch (Throwable t) {
            note("fluidbar experiment EXCEPTION: " + Log.getStackTraceString(t));
            fail(ctx, STATE_FLUIDBAR, "exception: " + unwrap(t));
        }
    }

    private void startEmbeddedFluidBar(Context ctx, Class<?> gxClass, Class<?> kkClass, int attempt) {
        try {
            View statusBarRoot = findStatusBarWindowRoot(ctx);
            ViewGroup host = findNotificationIconAreaHost(ctx, statusBarRoot);
            ViewGroup nativeIcons = findNativeNotificationIcons(ctx, statusBarRoot);
            if (host == null || nativeIcons == null || statusBarRoot == null
                    || !host.isAttachedToWindow() || host.getHeight() <= 0
                    || statusBarRoot.getWidth() <= 0 || statusBarRoot.getHeight() <= 0) {
                if (attempt < 20) {
                    if (attempt == 0) note("fluidbar waiting for notification icon area host...");
                    new Handler(Looper.getMainLooper()).postDelayed(
                            () -> startEmbeddedFluidBar(ctx, gxClass, kkClass, attempt + 1), 500L);
                } else {
                    fail(ctx, STATE_FLUIDBAR, "notification icon area host not found after retries");
                }
                return;
            }
            fluidbarStatusBarRoot = statusBarRoot;
            fluidbarNativeIconsView = nativeIcons;
            note("fluidbar notification icon area host: " + describeView(host) + " loc=" + hostLocation(host)
                    + " size=" + host.getWidth() + "x" + host.getHeight()
                    + " nativeIcons=" + describeView(nativeIcons) + " loc=" + hostLocation(nativeIcons)
                    + " size=" + nativeIcons.getWidth() + "x" + nativeIcons.getHeight()
                    + " statusBarRoot=" + describeView(statusBarRoot)
                    + " rootSize=" + statusBarRoot.getWidth() + "x" + statusBarRoot.getHeight()
                    + " parent=" + (host.getParent() instanceof View
                    ? describeView((View) host.getParent()) : String.valueOf(host.getParent())));

            final FluidNowBarSlot slot = new FluidNowBarSlot(host.getContext());
            slot.setSwipeListener(new FluidBarSwipeListener() {
                @Override
                public void onSwipeHorizontal(boolean expanded, int direction) {
                    if (expanded) dismissFluidbarCurrent(true);
                    else handleFluidbarCollapsedSwipe(direction);
                }

                @Override
                public void onSwipeVertical(int dyDirection) {
                    handleFluidbarVerticalSwipe(dyDirection);
                }
            });
            ViewGroup.LayoutParams hostLp = new ViewGroup.LayoutParams(
                    statusBarRoot.getWidth(), statusBarRoot.getHeight());
            host.addView(slot, hostLp);
            host.bringChildToFront(slot);
            fluidbarSlot = slot;
            fluidbarHostView = host;
            syncSlotLayout(slot, host);
            installNotificationIconSuppression(nativeIcons, slot);
            installNotificationIconMirror(slot, nativeIcons);
            attachHostLayoutListener(slot, host);
            slot.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
                syncSlotTranslation(slot, host);
                if (r - l != or - ol || b - t != ob - ot) {
                    logFluidbarGeometry("slot-layout " + (r - l) + "x" + (b - t));
                }
            });
            note("fluidbar slot added: " + describeView(slot) + " loc=" + hostLocation(slot)
                    + " hostChildren=" + host.getChildCount());

            // Anchor gx to the slot so gx.c (anchor parent) is the status bar host view.
            Constructor<?> ctor = gxClass.getConstructor(ViewGroup.class);
            Object gxObj = ctor.newInstance(slot);
            final View gxView = (View) gxObj;
            fluidbarGxView = gxView;
            fluidbarGxClass = gxClass;
            fluidbarKkClass = kkClass;
            fluidbarReflectionReady = false;
            gxView.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
            note("fluidbar gx constructed (slot anchor): " + gxObj
                    + " a-before=" + fieldString(gxClass, gxObj, "a"));

            Field aField = gxClass.getDeclaredField("a");
            aField.setAccessible(true);
            aField.setBoolean(gxObj, true);
            note("fluidbar gx.a after=" + aField.getBoolean(gxObj));

            Object insetsListener = removeGxFloatingInsetsListener(gxView, gxClass);

            WindowManager realWm = (WindowManager) ctx.getSystemService(Context.WINDOW_SERVICE);
            FluidNowBarWindowProxy handler = new FluidNowBarWindowProxy(
                    realWm, slot, gxView, gxClass, ctx, insetsListener);
            fluidbarProxy = handler;
            WindowManager proxyWm = (WindowManager) Proxy.newProxyInstance(
                    NbarModule.class.getClassLoader(),
                    new Class<?>[]{WindowManager.class}, handler);
            Field eField = gxClass.getDeclaredField("e");
            eField.setAccessible(true);
            Object eBefore = eField.get(gxObj);
            eField.set(gxObj, proxyWm);
            note("fluidbar gx.e replaced: before=" + eBefore + " after=" + eField.get(gxObj));

            slot.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
                if (r - l != or - ol || b - t != ob - ot) {
                    logFluidbarGeometry("slot-layout " + (r - l) + "x" + (b - t));
                }
            });
            slot.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
                @Override
                public void onViewAttachedToWindow(View v) {
                    note("fluidbar slot attached to window: parent=" + v.getParent());
                }

                @Override
                public void onViewDetachedFromWindow(View v) {
                    note("fluidbar slot detached from window: parent=" + v.getParent());
                }
            });

            Method bMethod = gxClass.getDeclaredMethod("b");
            bMethod.setAccessible(true);
            Object bResult = null;
            Throwable bError = null;
            try {
                bResult = bMethod.invoke(gxObj);
            } catch (Throwable t) {
                bError = t;
            }
            String kkError = staticString(kkClass, "e");
            note("fluidbar gx.b() -> " + bResult + (bError != null
                    ? " error=" + Log.getStackTraceString(bError) : "")
                    + " kk.e=" + kkError);
            if (Boolean.TRUE.equals(bResult)) {
                try {
                    Field c4 = gxClass.getDeclaredField("C4");
                    c4.setAccessible(true);
                    c4.set(null, gxObj);
                } catch (Throwable t) {
                    note("set gx.C4 failed: " + t);
                }
                installFluidbarMeasureListener(gxView, gxClass);
            }
            startFluidbarMarqueeLoop();
            dumpGxState("immediate", gxObj, gxClass, kkClass);
            logFluidbarGeometry("immediate");
            if (bError != null) {
                fail(ctx, STATE_FLUIDBAR, "gx.b() threw: " + unwrap(bError));
            } else if (!Boolean.TRUE.equals(bResult)) {
                fail(ctx, STATE_FLUIDBAR, "gx.b()=false kk.e=" + kkError);
            } else {
                putGlobalString(ctx, STATE_FLUIDBAR,
                        "ok: embedded in status bar, O4=" + staticString(gxClass, "O4"));
                scheduleFluidbarWatch();
                final Object gxRef = gxObj;
                Handler main = new Handler(Looper.getMainLooper());
                logStatusBarLayout("initial");
                main.postDelayed(() -> {
                    try {
                        dumpGxState("+1.5s", gxRef, gxClass, kkClass);
                        logFluidbarGeometry("+1.5s");
                    } catch (Throwable t) {
                        note("state dump +1.5s failed: " + t);
                    }
                }, 1500L);
                main.postDelayed(() -> {
                    try {
                        dumpGxState("+5s", gxRef, gxClass, kkClass);
                        logFluidbarGeometry("+5s");
                        logStatusBarLayout("+5s");
                        putGlobalString(ctx, STATE_FLUIDBAR, "result: embedded parent="
                                + describeParent((View) gxRef)
                                + " gx=" + ((View) gxRef).getWidth() + "x" + ((View) gxRef).getHeight()
                                + " slot=" + slot.getWidth() + "x" + slot.getHeight()
                                + " O4=" + staticString(gxClass, "O4")
                                + " kk.e=" + staticString(kkClass, "e")
                                + " gx.g=" + fieldString(gxClass, gxRef, "g")
                                + " gx.v0=" + fieldString(gxClass, gxRef, "v0")
                                + " gx.w0=" + fieldString(gxClass, gxRef, "w0"));
                    } catch (Throwable t) {
                        note("state dump +5s failed: " + t);
                    }
                }, 5000L);
            }
        } catch (Throwable t) {
            note("fluidbar embedded setup EXCEPTION: " + Log.getStackTraceString(t));
            fail(ctx, STATE_FLUIDBAR, "embedded setup exception: " + unwrap(t));
        }
    }

    private Object removeGxFloatingInsetsListener(View gxView, Class<?> gxClass) {
        Object listener = null;
        try {
            listener = getField(gxClass, gxView, "m");
        } catch (Throwable t) {
            note("fluidbar read gx.m failed: " + unwrap(t));
        }
        if (listener == null) return null;
        try {
            Class<?> iface = Class.forName("android.view.ViewTreeObserver$OnComputeInternalInsetsListener");
            Method rm = ViewTreeObserver.class.getDeclaredMethod(
                    "removeOnComputeInternalInsetsListener", iface);
            rm.setAccessible(true);
            rm.invoke(gxView.getViewTreeObserver(), listener);
            note("fluidbar gx insets listener removed from floating VTO");
        } catch (Throwable t) {
            note("fluidbar remove floating insets failed: " + unwrap(t));
        }
        try {
            Field ff = View.class.getDeclaredField("mFloatingTreeObserver");
            ff.setAccessible(true);
            if (ff.get(gxView) != null) {
                ff.set(gxView, null);
                note("fluidbar gx floating VTO cleared");
            }
        } catch (Throwable t) {
            note("fluidbar clear floating VTO failed: " + unwrap(t));
        }
        return listener;
    }

    private View findStatusBarWindowRoot(Context ctx) {
        try {
            int containerId = ctx.getResources().getIdentifier(
                    "status_bar_container", "id", "com.android.systemui");
            Class<?> wmg = Class.forName("android.view.WindowManagerGlobal");
            Object inst = wmg.getMethod("getInstance").invoke(null);
            Field mViews = wmg.getDeclaredField("mViews");
            mViews.setAccessible(true);
            Object raw = mViews.get(inst);
            if (!(raw instanceof List)) return null;
            List<?> snapshot;
            synchronized (raw) {
                snapshot = new ArrayList<>((List<?>) raw);
            }
            View fallback = null;
            for (Object o : snapshot) {
                if (!(o instanceof View)) continue;
                View root = (View) o;
                boolean statusBarRoot = root.getClass().getName().endsWith(".StatusBarWindowView")
                        || (containerId != 0 && root.findViewById(containerId) != null);
                if (!statusBarRoot || !root.isAttachedToWindow()) continue;
                if (root.getWidth() > 0 && root.getHeight() > 0) return root;
                if (fallback == null) fallback = root;
            }
            return fallback;
        } catch (Throwable t) {
            note("findStatusBarWindowRoot failed: " + Log.getStackTraceString(t));
        }
        return null;
    }

    private ViewGroup findNotificationIconAreaHost(Context ctx, View statusBarRoot) {
        try {
            View root = statusBarRoot != null ? statusBarRoot : findStatusBarWindowRoot(ctx);
            if (root == null) return null;
            int id = ctx.getResources().getIdentifier(
                    "notification_icon_area", "id", "com.android.systemui");
            View v = id != 0 ? root.findViewById(id) : null;
            if (v instanceof ViewGroup) return (ViewGroup) v;
            return findNativeNotificationIcons(ctx, root);
        } catch (Throwable t) {
            note("findNotificationIconAreaHost failed: " + Log.getStackTraceString(t));
        }
        return null;
    }

    private ViewGroup findNativeNotificationIcons(Context ctx, View statusBarRoot) {
        try {
            View root = statusBarRoot != null ? statusBarRoot : findStatusBarWindowRoot(ctx);
            if (root == null) return null;
            int id = ctx.getResources().getIdentifier(
                    "notificationIcons", "id", "com.android.systemui");
            View v = id != 0 ? root.findViewById(id) : null;
            if (v == null) v = findViewByClassSuffix(root, "NotificationIconContainer");
            if (v instanceof ViewGroup) return (ViewGroup) v;
            note("fluidbar findNativeNotificationIcons: no notificationIcons (id=" + id + ")");
        } catch (Throwable t) {
            note("findNativeNotificationIcons failed: " + Log.getStackTraceString(t));
        }
        return null;
    }

    private void installNotificationIconMirror(final FluidNowBarSlot slot, final View nativeIcons) {
        ViewTreeObserver.OnPreDrawListener old = fluidbarIconMirrorListener;
        View oldRoot = fluidbarIconMirrorRoot;
        if (old != null && oldRoot != null) {
            try {
                oldRoot.getViewTreeObserver().removeOnPreDrawListener(old);
            } catch (Throwable ignored) {
            }
        }
        syncMirroredNotificationState(slot, nativeIcons);
        ViewTreeObserver.OnPreDrawListener listener = new ViewTreeObserver.OnPreDrawListener() {
            @Override
            public boolean onPreDraw() {
                if (fluidbarSlot != slot || fluidbarNativeIconsView == null) return true;
                syncMirroredNotificationState(slot, fluidbarNativeIconsView);
                return true;
            }
        };
        fluidbarIconMirrorListener = listener;
        fluidbarIconMirrorRoot = fluidbarStatusBarRoot != null ? fluidbarStatusBarRoot : nativeIcons;
        try {
            fluidbarIconMirrorRoot.getViewTreeObserver().addOnPreDrawListener(listener);
        } catch (Throwable t) {
            note("fluidbar icon mirror install failed: " + unwrap(t));
        }
        note("fluidbar notification icon mirror installed: nativeIcons=" + describeView(nativeIcons));
    }

    private void syncMirroredNotificationState(FluidNowBarSlot slot, View nativeIcons) {
        try {
            int vis = nativeIcons.getVisibility();
            if (slot.getVisibility() != vis) slot.setVisibility(vis);
            float alpha = nativeIcons.getAlpha();
            if (slot.getAlpha() != alpha) slot.setAlpha(alpha);
            float tx = slot.baseTx + nativeIcons.getTranslationX();
            float ty = slot.baseTy + nativeIcons.getTranslationY();
            if (slot.getTranslationX() != tx) slot.setTranslationX(tx);
            if (slot.getTranslationY() != ty) slot.setTranslationY(ty);
        } catch (Throwable t) {
            note("syncMirroredNotificationState failed: " + unwrap(t));
        }
    }

    private void hideNativeNotificationIcon(View child, View slot) {
        if (child == null || child == slot) return;
        try {
            ViewGroup.LayoutParams lp = child.getLayoutParams();
            if (lp != null && (lp.width != 0 || lp.height != 0)) {
                lp.width = 0;
                lp.height = 0;
                child.setLayoutParams(lp);
            }
            if (child.getVisibility() != View.GONE) child.setVisibility(View.GONE);
            if (child.getAlpha() != 0f) child.setAlpha(0f);
            child.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        } catch (Throwable ignored) {
        }
    }

    private void installNotificationIconSuppression(final ViewGroup container, final View slot) {
        ViewTreeObserver.OnPreDrawListener old = fluidbarIconPreDrawListener;
        ViewGroup oldHost = fluidbarSuppressedHost;
        if (old != null && oldHost != null && oldHost != container) {
            try {
                oldHost.getViewTreeObserver().removeOnPreDrawListener(old);
            } catch (Throwable ignored) {
            }
        }
        for (int i = 0; i < container.getChildCount(); i++) {
            hideNativeNotificationIcon(container.getChildAt(i), slot);
        }
        ViewTreeObserver.OnPreDrawListener listener = new ViewTreeObserver.OnPreDrawListener() {
            @Override
            public boolean onPreDraw() {
                if (fluidbarSlot != slot || container.getParent() == null) return true;
                for (int i = 0; i < container.getChildCount(); i++) {
                    View child = container.getChildAt(i);
                    if (child == slot) continue;
                    if (child.getVisibility() != View.GONE || child.getAlpha() != 0f
                            || child.getLayoutParams() == null
                            || child.getLayoutParams().width != 0
                            || child.getLayoutParams().height != 0) {
                        hideNativeNotificationIcon(child, slot);
                    }
                }
                return true;
            }
        };
        fluidbarIconPreDrawListener = listener;
        fluidbarSuppressedHost = container;
        try {
            container.getViewTreeObserver().addOnPreDrawListener(listener);
        } catch (Throwable t) {
            note("fluidbar icon preDraw install failed: " + unwrap(t));
        }
        // Let the Now Bar overflow the notification-icon parent's bounds to screen 0,0.
        ViewParent p = container.getParent();
        while (p instanceof View && p != fluidbarStatusBarRoot) {
            if (p instanceof ViewGroup) {
                ((ViewGroup) p).setClipChildren(false);
                ((ViewGroup) p).setClipToPadding(false);
            }
            p = p.getParent();
        }
        note("fluidbar native notification icons suppressed: containerChildren="
                + container.getChildCount());
    }

    private View findViewByClassSuffix(View v, String suffix) {
        if (v == null) return null;
        if (v.getClass().getName().endsWith(suffix)) return v;
        if (v instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) v;
            for (int i = 0; i < vg.getChildCount(); i++) {
                View found = findViewByClassSuffix(vg.getChildAt(i), suffix);
                if (found != null) return found;
            }
        }
        return null;
    }

    private void scheduleFluidbarWatch() {
        if (fluidbarWatcherRunning) return;
        fluidbarWatcherRunning = true;
        Handler main = new Handler(Looper.getMainLooper());
        main.postDelayed(new Runnable() {
            @Override
            public void run() {
                try {
                    fluidbarWatchTick();
                } catch (Throwable t) {
                    note("fluidbar watch failed: " + Log.getStackTraceString(t));
                }
                main.postDelayed(this, 500L);
            }
        }, 500L);
    }

    private void fluidbarWatchTick() {
        FluidNowBarSlot slot = fluidbarSlot;
        View gx = fluidbarGxView;
        FluidNowBarWindowProxy proxy = fluidbarProxy;
        Class<?> gxClass = fluidbarGxClass;
        if (slot == null || gx == null || gxClass == null) return;
        if (slot.getContext() != null) applyNbarStyleSettingsIfChanged(slot.getContext());
        boolean slotAttached = slot.isAttachedToWindow();
        if (!slotAttached) {
            ensureSlotAttached();
        }
        boolean inReal = proxy != null && proxy.inRealWindow;
        boolean pending = proxy != null && proxy.pendingEmbedded;
        boolean gxG = "true".equals(fieldString(gxClass, gx, "g"));
        boolean b1 = "true".equals(fieldString(gxClass, gx, "b1"));
        boolean c1 = "true".equals(fieldString(gxClass, gx, "c1"));
        ViewParent gp = gx.getParent();
        if (!inReal && !pending && gxG && !b1 && !c1 && gp != slot
                && !isViewDyingInWindowManager(gx)) {
            note("fluidbar watch: reattaching detached gx (parent=" + gp
                    + " att=" + gx.isAttachedToWindow() + " g=" + gxG
                    + " b1=" + b1 + " c1=" + c1 + " slotAtt=" + slotAttached
                    + " slotParent=" + slot.getParent() + " slotChildren=" + slot.getChildCount() + ")");
            if (gp instanceof ViewGroup) {
                try {
                    ((ViewGroup) gp).removeView(gx);
                } catch (Throwable ignored) {
                }
            }
            if (slot.getParent() == null) ensureSlotAttached();
            if (slot.getChildCount() > 0) {
                note("fluidbar watch: clearing " + slot.getChildCount() + " stale slot children");
                slot.removeAllViews();
            }
            if (gx.getParent() instanceof ViewGroup) {
                try {
                    ((ViewGroup) gx.getParent()).removeView(gx);
                } catch (Throwable ignored) {
                }
            }
            slot.attachNowBar(gx);
            slot.addView(gx, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            slot.bringChildToFront(gx);
            slot.requestLayout();
            logFluidbarGeometry("watch-reattach");
        }
    }

    private boolean isViewDyingInWindowManager(View v) {
        try {
            Class<?> wmg = Class.forName("android.view.WindowManagerGlobal");
            Object inst = wmg.getMethod("getInstance").invoke(null);
            Field f = wmg.getDeclaredField("mDyingViews");
            f.setAccessible(true);
            Object raw = f.get(inst);
            if (raw instanceof List) {
                synchronized (raw) {
                    return ((List<?>) raw).contains(v);
                }
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    private void ensureSlotAttached() {
        FluidNowBarSlot slot = fluidbarSlot;
        if (slot == null) return;
        View statusBarRoot = null;
        ViewGroup host = null;
        ViewGroup nativeIcons = null;
        try {
            statusBarRoot = findStatusBarWindowRoot(slot.getContext());
            host = findNotificationIconAreaHost(slot.getContext(), statusBarRoot);
            nativeIcons = findNativeNotificationIcons(slot.getContext(), statusBarRoot);
        } catch (Throwable t) {
            note("fluidbar ensureSlotAttached scan failed: " + unwrap(t));
        }
        if (host == null) host = fluidbarHostView;
        if (host == null) {
            note("fluidbar ensureSlotAttached: no host");
            return;
        }
        if (statusBarRoot != null) fluidbarStatusBarRoot = statusBarRoot;
        if (nativeIcons != null && nativeIcons != fluidbarNativeIconsView) {
            fluidbarNativeIconsView = nativeIcons;
        }
        if (slot.getParent() == host) {
            if (nativeIcons != null) {
                installNotificationIconSuppression(nativeIcons, slot);
                installNotificationIconMirror(slot, nativeIcons);
            }
            syncSlotLayout(slot, host);
            return;
        }
        if (slot.getParent() instanceof ViewGroup) {
            ((ViewGroup) slot.getParent()).removeView(slot);
        }
        View root = fluidbarStatusBarRoot;
        int w = root != null && root.getWidth() > 0 ? root.getWidth() : host.getWidth();
        int h = root != null && root.getHeight() > 0 ? root.getHeight() : host.getHeight();
        if (w <= 0) w = ViewGroup.LayoutParams.MATCH_PARENT;
        if (h <= 0) h = ViewGroup.LayoutParams.MATCH_PARENT;
        ViewGroup.LayoutParams lp = new ViewGroup.LayoutParams(w, h);
        host.addView(slot, lp);
        host.bringChildToFront(slot);
        fluidbarHostView = host;
        syncSlotLayout(slot, host);
        if (nativeIcons != null) {
            fluidbarNativeIconsView = nativeIcons;
            installNotificationIconSuppression(nativeIcons, slot);
            installNotificationIconMirror(slot, nativeIcons);
        }
        attachHostLayoutListener(slot, host);
        note("fluidbar slot reattached to notification icon area host: " + describeView(host)
                + " loc=" + hostLocation(slot));
    }

    private void syncSlotLayout(FluidNowBarSlot slot, ViewGroup host) {
        View root = fluidbarStatusBarRoot;
        if (root == null || root.getWidth() <= 0 || root.getHeight() <= 0) root = slot.getRootView();
        int w = root != null ? root.getWidth() : 0;
        int h = root != null ? root.getHeight() : 0;
        if (w <= 0 || h <= 0) {
            w = host.getWidth();
            h = host.getHeight();
        }
        if (w <= 0 || h <= 0) return;
        ViewGroup.LayoutParams lp = slot.getLayoutParams();
        boolean changed = false;
        if (lp == null) {
            lp = new ViewGroup.LayoutParams(w, h);
            slot.setLayoutParams(lp);
            changed = true;
        } else if (lp.width != w || lp.height != h) {
            lp.width = w;
            lp.height = h;
            slot.setLayoutParams(lp);
            changed = true;
        }
        if (lp instanceof ViewGroup.MarginLayoutParams) {
            ViewGroup.MarginLayoutParams mlp = (ViewGroup.MarginLayoutParams) lp;
            if (mlp.leftMargin != 0 || mlp.topMargin != 0
                    || mlp.rightMargin != 0 || mlp.bottomMargin != 0) {
                mlp.leftMargin = 0;
                mlp.topMargin = 0;
                mlp.rightMargin = 0;
                mlp.bottomMargin = 0;
                slot.setLayoutParams(mlp);
                changed = true;
            }
        }
        if (changed) {
            note("fluidbar slot lp synced: " + w + "x" + h + " in " + describeView(host));
        }
        syncSlotTranslation(slot, host);
    }

    private void syncSlotTranslation(FluidNowBarSlot slot, ViewGroup host) {
        try {
            View root = fluidbarStatusBarRoot;
            if (root == null) root = slot.getRootView();
            int offX = 0;
            int offY = 0;
            View cur = host;
            while (cur != null && cur != root) {
                offX += cur.getLeft();
                offY += cur.getTop();
                ViewParent p = cur.getParent();
                if (p instanceof View) {
                    offX -= ((View) p).getScrollX();
                    offY -= ((View) p).getScrollY();
                    cur = (View) p;
                } else {
                    cur = null;
                }
            }
            slot.baseTx = -(offX + slot.getLeft() - host.getScrollX());
            slot.baseTy = -(offY + slot.getTop() - host.getScrollY());
            View mirror = fluidbarNativeIconsView;
            float tx = slot.baseTx + (mirror != null ? mirror.getTranslationX() : 0f);
            float ty = slot.baseTy + (mirror != null ? mirror.getTranslationY() : 0f);
            if (slot.getTranslationX() != tx || slot.getTranslationY() != ty) {
                slot.setTranslationX(tx);
                slot.setTranslationY(ty);
            }
        } catch (Throwable t) {
            note("syncSlotTranslation failed: " + unwrap(t));
        }
    }

    private void attachHostLayoutListener(final FluidNowBarSlot slot, final ViewGroup host) {
        if (fluidbarHostListenerHost != host) {
            fluidbarHostListenerHost = host;
            host.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
                syncSlotLayout(slot, host);
                if (r - l != or - ol || b - t != ob - ot) {
                    logFluidbarGeometry("host-layout " + (r - l) + "x" + (b - t));
                }
            });
        }
        final View root = fluidbarStatusBarRoot;
        if (root != null && fluidbarHostListenerRoot != root) {
            fluidbarHostListenerRoot = root;
            root.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
                syncSlotLayout(slot, host);
                final View gxNow = fluidbarGxView;
                if (gxNow != null) {
                    try {
                        gxNow.invalidate();
                    } catch (Throwable ignored) {
                    }
                }
                if (r - l != or - ol || b - t != ob - ot) {
                    logFluidbarGeometry("root-layout " + (r - l) + "x" + (b - t));
                    logStatusBarLayout("root-layout " + (r - l) + "x" + (b - t));
                    new Handler(Looper.getMainLooper()).postDelayed(() -> {
                        logStatusBarLayout("post-root-layout");
                        logFluidbarGeometry("post-root-layout");
                    }, 450L);
                }
            });
        }
    }

    private String describeParent(View v) {
        if (v == null) return "null";
        ViewParent p = v.getParent();
        if (p == null) return "null";
        if (p instanceof View) {
            View pv = (View) p;
            return pv.getClass().getSimpleName() + "/0x" + Integer.toHexString(pv.getId());
        }
        return p.getClass().getSimpleName();
    }

    private String describeLp(WindowManager.LayoutParams lp) {
        if (lp == null) return "null";
        return "type=" + lp.type + " fmt=" + lp.format + " w=" + lp.width + " h=" + lp.height
                + " flags=0x" + Integer.toHexString(lp.flags) + " alpha=" + lp.alpha
                + " gr=" + lp.gravity + " title=" + lp.getTitle();
    }

    private void installFluidbarMeasureListener(final View gxView, final Class<?> gxClass) {
        if (fluidbarMeasureListener != null) return;
        try {
            Field f = gxClass.getDeclaredField("w0");
            f.setAccessible(true);
            fluidbarW0Field = f;
            try {
                Field sf = gxClass.getDeclaredField("s");
                sf.setAccessible(true);
                Class<?> jkCls = sf.getType();
                Field af = jkCls.getDeclaredField("a");
                af.setAccessible(true);
                Field cf = jkCls.getDeclaredField("c");
                cf.setAccessible(true);
                fluidbarWidthAnimField = sf;
                fluidbarAnimCurField = af;
                fluidbarAnimTargetField = cf;
            } catch (Throwable t) {
                note("fluidbar width animation fields unavailable: " + unwrap(t));
            }
            try {
                Field gf = gxClass.getDeclaredField("G");
                gf.setAccessible(true);
                fluidbarCardRightField = gf;
                Field c1f = gxClass.getDeclaredField("c1");
                c1f.setAccessible(true);
                fluidbarGxC1Field = c1f;
                Field d1f = gxClass.getDeclaredField("d1");
                d1f.setAccessible(true);
                fluidbarGxD1Field = d1f;
            } catch (Throwable t) {
                note("fluidbar card animation fields unavailable: " + unwrap(t));
            }
            if (fluidbarOriginalNblx == Integer.MIN_VALUE) {
                note("fluidbar auto-measure listener skipped: no base nblx");
                return;
            }
            ViewTreeObserver vto = gxView.getViewTreeObserver();
            ViewTreeObserver.OnPreDrawListener listener = new ViewTreeObserver.OnPreDrawListener() {
                @Override
                public boolean onPreDraw() {
                    syncFluidbarMeasurement();
                    return true;
                }
            };
            vto.addOnPreDrawListener(listener);
            fluidbarMeasureListener = listener;
            note("fluidbar auto-measure preDraw listener installed on " + vto);
        } catch (Throwable t) {
            note("installFluidbarMeasureListener failed: " + unwrap(t));
        }
    }

    /**
     * When more than one Now Bar item is present, gx draws a connected
     * secondary icon bubble past the main capsule's right edge. Reserve that
     * extra width so the whole collapsed bar stays left of the cutout.
     */
    private static float fluidbarLobeReservePx(RectF w0, float density) {
        List<Object> items = FakeItems.items;
        if (items == null || items.size() < 2) return 0f;
        Object second = items.get(1);
        boolean hasIcon = true;
        if (second instanceof RealItem) {
            RealItem ri = (RealItem) second;
            hasIcon = ri.mChipIcon != null || ri.mNowbarIcon != null || ri.mAppIcon != null;
        }
        if (!hasIcon) return 0f;
        float height = w0 != null && w0.height() > 0.5f ? w0.height() : 56f * density;
        return height + 4f * density;
    }

    private void syncFluidbarMeasurement() {
        try {
            if (fluidbarOriginalNblx == Integer.MIN_VALUE) return;
            View gxView = fluidbarGxView;
            View root = fluidbarStatusBarRoot;
            View host = fluidbarHostView;
            Class<?> waClass = fluidbarWaClass;
            Field waJField = fluidbarWaJField;
            Field w0Field = fluidbarW0Field;
            Method waG = fluidbarWaGMethod;
            Method waN = fluidbarWaNMethod;
            if (gxView == null || root == null || host == null || waClass == null
                    || waJField == null || w0Field == null || waG == null || waN == null) {
                return;
            }
            Object w0Obj = w0Field.get(gxView);
            if (!(w0Obj instanceof RectF)) return;
            RectF w0 = (RectF) w0Obj;
            if (w0.width() <= 0f || w0.height() <= 0f) return;
            Object waObj = waJField.get(null);
            if (waObj == null) return;
            try {
                Object nbNow = waG.invoke(waObj, "nb");
                if (!(nbNow instanceof Number) || ((Number) nbNow).intValue() == 0
                        || waObj != fluidbarLastWaObject) {
                    applyNbarStyleSettings(root.getContext(), waObj, waN);
                    note("fluidbar auto-measure: re-applied Nbar style settings after reload");
                }
            } catch (Throwable ignoredReapply) {
            }
            Object nblxVal = waG.invoke(waObj, "nblx");
            int currentNblx = nblxVal instanceof Number
                    ? ((Number) nblxVal).intValue() : fluidbarOriginalNblx;
            int appliedSteps = currentNblx - fluidbarOriginalNblx;
            float lastW0Left = fluidbarLastW0Left;
            if (Float.isNaN(lastW0Left)) {
                fluidbarBakedNblxSteps = appliedSteps;
                fluidbarLastW0Left = w0.left;
            } else if (Math.abs(w0.left - lastW0Left) > 0.01f) {
                fluidbarLastW0Left = w0.left;
                fluidbarBakedNblxSteps = appliedSteps;
            } else if (fluidbarBakedNblxSteps != appliedSteps) {
                // Wait until gx redraws w0 with the new nblx offset before measuring again.
                return;
            }
            int rootW = root.getWidth();
            int rootH = root.getHeight();
            if (rootW <= 0 || rootH <= 0) return;
            int[] rootLoc = new int[2];
            int[] hostLoc = new int[2];
            root.getLocationOnScreen(rootLoc);
            host.getLocationOnScreen(hostLoc);
            float anchorLeft = hostLoc[0] - rootLoc[0];
            Rect cutoutInBar = null;
            StringBuilder cutoutLog = new StringBuilder();
            try {
                android.view.WindowInsets wi = root.getRootWindowInsets();
                android.view.DisplayCutout dc = wi != null ? wi.getDisplayCutout() : null;
                if (dc != null) {
                    for (Rect r : dc.getBoundingRects()) {
                        if (r == null || r.width() <= 0 || r.height() <= 0) continue;
                        if (cutoutLog.length() > 0) cutoutLog.append(",");
                        cutoutLog.append(r.left).append(",").append(r.top).append(",")
                                .append(r.right).append(",").append(r.bottom);
                        boolean intersectsBar = r.bottom > rootLoc[1]
                                && r.top < rootLoc[1] + rootH
                                && r.right > rootLoc[0]
                                && r.left < rootLoc[0] + rootW;
                        if (intersectsBar && cutoutInBar == null) {
                            cutoutInBar = new Rect(r);
                        }
                    }
                }
            } catch (Throwable ignored) {
            }
            float density = root.getResources().getDisplayMetrics().density;
            int rotation = 0;
            try {
                Display d = root.getDisplay();
                if (d != null) rotation = d.getRotation();
            } catch (Throwable ignored) {
            }
            Context settingsCtx = root.getContext();
            float gapPx = NbarSettings.gapDp(settingsCtx) * density;
            float marginPx = NbarSettings.cutoutMarginDp(settingsCtx) * density;
            float bakedCorrectionPx = fluidbarBakedNblxSteps * density;
            float naturalLeft = w0.left - bakedCorrectionPx;
            // Anchor the capsule at the measured notification icon area (the
            // clock's right edge) plus two extra copies of the visual clock
            // gap, making the clock-to-capsule distance 3x the original, plus
            // the user's optional extra gap setting.
            float targetLeft = anchorLeft;
            float clockRight = Float.NaN;
            float clockGap = 0f;
            try {
                View clock = fluidbarClockView;
                if (clock == null || clock.getParent() == null || clock.getWidth() <= 0) {
                    clock = findSystemUiViewByName(root, "clock");
                    if (clock == null) clock = findSystemUiViewByName(root, "left_clock_container");
                    fluidbarClockView = clock;
                }
                if (clock != null && clock.getWidth() > 0) {
                    int[] clockLoc = new int[2];
                    clock.getLocationOnScreen(clockLoc);
                    float visualRight = clockLoc[0] - rootLoc[0]
                            + clock.getWidth() - clock.getPaddingRight();
                    clockRight = visualRight;
                    if (visualRight > 0f && anchorLeft >= visualRight) {
                        clockGap = anchorLeft - visualRight;
                        targetLeft = anchorLeft + 2f * clockGap + gapPx;
                    }
                }
            } catch (Throwable ignoredClock) {
            }
            if (Float.isNaN(clockGap)) targetLeft = anchorLeft + gapPx;
            fluidbarClockRight = clockRight;
            fluidbarClockGap = clockGap;
            if (cutoutInBar != null && cutoutInBar.left < targetLeft) {
                // Only dodge cutouts that sit behind/left of our anchor (e.g. a
                // left-edge cutout). A centred camera hole on the right must
                // not shove the pill across the screen when media widens it.
                RectF candidate = new RectF(targetLeft, w0.top, targetLeft + w0.width(), w0.bottom);
                RectF cut = new RectF(cutoutInBar);
                if (RectF.intersects(candidate, cut)) {
                    targetLeft = cut.right + marginPx;
                }
            }
            // Clamp the collapsed capsule width so it never reaches the camera
            // cutout. OneFluid's own text renderer auto-scrolls (marquees) any
            // title wider than the available width, so capping w0 keeps the
            // full title readable by scrolling inside the shortened pill.
            float clampMaxRight = Float.NaN;
            if (cutoutInBar != null && cutoutInBar.left > targetLeft) {
                clampMaxRight = cutoutInBar.left - marginPx;
                float lobeReserve = fluidbarLobeReservePx(w0, density);
                float maxMainRight = clampMaxRight - lobeReserve;
                if (w0.right > maxMainRight + 0.5f) {
                    float maxWidth = Math.max(1f, maxMainRight - w0.left);
                    w0.right = maxMainRight;
                    clampFluidbarWidthAnimation(gxView, maxWidth);
                    if (Float.isNaN(fluidbarLastClampWidth)
                            || Math.abs(fluidbarLastClampWidth - w0.width()) > 0.5f
                            || SystemClock.uptimeMillis() - fluidbarLastClampLog > 5000L) {
                        fluidbarLastClampWidth = w0.width();
                        fluidbarLastClampLog = SystemClock.uptimeMillis();
                        note("fluidbar width clamp: w0=" + w0.left + ".." + w0.right
                                + " width=" + w0.width() + " maxRight=" + clampMaxRight
                                + " lobeReserve=" + lobeReserve + " mainRight=" + maxMainRight
                                + " cutout=" + cutoutInBar.toShortString());
                    }
                }
            }
            float desiredCorrectionPx = targetLeft - naturalLeft;
            int desiredSteps = Math.round(desiredCorrectionPx / density);
            fluidbarLastCutoutInBar = cutoutInBar;
            fluidbarLastAnchorLeft = anchorLeft;
            fluidbarLastNaturalLeft = naturalLeft;
            fluidbarLastTargetLeft = targetLeft;
            fluidbarLastAppliedSteps = appliedSteps;
            if (desiredSteps != appliedSteps) {
                int newNblx = fluidbarOriginalNblx + desiredSteps;
                waN.invoke(waObj, newNblx, "nblx");
                note("fluidbar auto-measure: target=" + targetLeft + " natural=" + naturalLeft
                        + " anchor=" + anchorLeft + " clockRight=" + clockRight
                        + " clockGap=" + clockGap + " steps=" + desiredSteps
                        + " nblx=" + currentNblx + "->" + newNblx + " rot=" + rotation
                        + " cutoutInBar=" + (cutoutInBar == null ? "none" : cutoutInBar.toShortString())
                        + " cutouts=[" + cutoutLog + "]");
                try {
                    gxView.postInvalidateOnAnimation();
                    gxView.invalidate();
                    root.invalidate();
                } catch (Throwable ignored2) {
                }
            }
        } catch (Throwable t) {
            note("syncFluidbarMeasurement failed: " + unwrap(t));
        }
    }

    private void clampFluidbarWidthAnimation(View gxView, float maxWidth) {
        try {
            Field sf = fluidbarWidthAnimField;
            Field af = fluidbarAnimCurField;
            Field cf = fluidbarAnimTargetField;
            if (sf == null || af == null || cf == null) return;
            Object anim = sf.get(gxView);
            if (anim == null) return;
            float cur = af.getFloat(anim);
            float target = cf.getFloat(anim);
            if (cur > maxWidth) af.setFloat(anim, maxWidth);
            if (target > maxWidth) cf.setFloat(anim, maxWidth);
        } catch (Throwable t) {
            note("clampFluidbarWidthAnimation failed: " + unwrap(t));
        }
    }

    private void installOwnWindowClampListener() {
        removeOwnWindowClampListener();
        final View gxView = fluidbarGxView;
        if (gxView == null) return;
        try {
            final ViewTreeObserver vto = gxView.getViewTreeObserver();
            ViewTreeObserver.OnPreDrawListener listener = new ViewTreeObserver.OnPreDrawListener() {
                @Override
                public boolean onPreDraw() {
                    clampFluidbarInOwnWindow();
                    return true;
                }
            };
            vto.addOnPreDrawListener(listener);
            fluidbarOwnWindowVto = vto;
            fluidbarOwnWindowClampListener = listener;
            note("fluidbar own-window width clamp listener installed");
        } catch (Throwable t) {
            note("installOwnWindowClampListener failed: " + unwrap(t));
        }
    }

    private void removeOwnWindowClampListener() {
        ViewTreeObserver vto = fluidbarOwnWindowVto;
        ViewTreeObserver.OnPreDrawListener listener = fluidbarOwnWindowClampListener;
        fluidbarOwnWindowVto = null;
        fluidbarOwnWindowClampListener = null;
        if (vto == null || listener == null) return;
        try {
            if (vto.isAlive()) vto.removeOnPreDrawListener(listener);
        } catch (Throwable ignored) {
        }
    }

    /**
     * gx expands into its own overlay window, where the status-bar pre-draw
     * measurement listener no longer runs. Clamp its pill/animation targets
     * here as well so the collapse animation also stops before the cutout.
     */
    private void clampFluidbarInOwnWindow() {
        try {
            View gxView = fluidbarGxView;
            if (gxView == null || !gxView.isAttachedToWindow()) return;
            Rect cut = fluidbarLastCutoutInBar;
            Field w0Field = fluidbarW0Field;
            if (cut == null || w0Field == null) return;
            Object w0Obj = w0Field.get(gxView);
            if (!(w0Obj instanceof RectF)) return;
            RectF w0 = (RectF) w0Obj;
            if (w0.width() <= 0f) return;
            Context ctx = gxView.getContext();
            float density = gxView.getResources().getDisplayMetrics().density;
            float marginPx = NbarSettings.cutoutMarginDp(ctx) * density;
            int[] loc = new int[2];
            gxView.getLocationOnScreen(loc);
            float maxRightLocal = (cut.left - marginPx) - loc[0];
            float maxMainRightLocal = maxRightLocal - fluidbarLobeReservePx(w0, density);
            if (w0.left >= maxMainRightLocal - 1f) return;
            if (w0.right > maxMainRightLocal) w0.right = maxMainRightLocal;
            float maxWidth = Math.max(1f, maxMainRightLocal - w0.left);
            Field sf = fluidbarWidthAnimField;
            Field af = fluidbarAnimCurField;
            Field cf = fluidbarAnimTargetField;
            if (sf != null && af != null && cf != null) {
                Object widthAnim = sf.get(gxView);
                if (widthAnim != null) {
                    if (af.getFloat(widthAnim) > maxWidth) af.setFloat(widthAnim, maxWidth);
                    if (cf.getFloat(widthAnim) > maxWidth) cf.setFloat(widthAnim, maxWidth);
                }
            }
            Field gf = fluidbarCardRightField;
            Field c1f = fluidbarGxC1Field;
            Field d1f = fluidbarGxD1Field;
            if (gf != null && c1f != null && cf != null) {
                boolean expanded = c1f.getBoolean(gxView);
                boolean closing = d1f != null && d1f.getBoolean(gxView);
                if (!expanded && closing) {
                    Object rightAnim = gf.get(gxView);
                    if (rightAnim != null) {
                        float target = cf.getFloat(rightAnim);
                        if (target > maxMainRightLocal) cf.setFloat(rightAnim, maxMainRightLocal);
                    }
                }
            }
        } catch (Throwable t) {
            note("clampFluidbarInOwnWindow failed: " + unwrap(t));
        }
    }

    private View findSystemUiViewByName(View root, String idName) {
        if (root == null) return null;
        try {
            Context c = root.getContext();
            int id = c.getResources().getIdentifier(idName, "id", "com.android.systemui");
            return id != 0 ? root.findViewById(id) : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private String describeBounds(View v) {
        if (v == null) return "null";
        int[] loc = new int[2];
        v.getLocationOnScreen(loc);
        return v.getClass().getSimpleName() + "/0x" + Integer.toHexString(v.getId())
                + " " + loc[0] + "," + loc[1] + " " + v.getWidth() + "x" + v.getHeight()
                + " pad=" + v.getPaddingLeft() + "," + v.getPaddingTop() + ","
                + v.getPaddingRight() + "," + v.getPaddingBottom()
                + " tr=" + v.getTranslationX() + "," + v.getTranslationY();
    }

    private void logStatusBarLayout(String phase) {
        try {
            View root = fluidbarStatusBarRoot;
            if (root == null) return;
            View psb = findViewByClassSuffix(root, "PhoneStatusBarView");
            View clock = findSystemUiViewByName(root, "clock");
            View clockContainer = findSystemUiViewByName(root, "left_clock_container");
            View startExcept = findSystemUiViewByName(root, "status_bar_start_side_except_heads_up");
            View notifArea = findSystemUiViewByName(root, "notification_icon_area");
            View nativeIcons = fluidbarNativeIconsView;
            View sysIcons = findSystemUiViewByName(root, "status_bar_end_side_content");
            String cutout = "none";
            try {
                android.view.WindowInsets wi = root.getRootWindowInsets();
                if (wi != null) {
                    android.view.DisplayCutout dc = wi.getDisplayCutout();
                    if (dc != null) {
                        Rect safe = dc.getSafeInsetLeft() + 0 > 0 || dc.getSafeInsetTop() + 0 > 0
                                ? null : null;
                        StringBuilder sb = new StringBuilder();
                        sb.append("safeL=").append(dc.getSafeInsetLeft())
                                .append(" safeT=").append(dc.getSafeInsetTop())
                                .append(" safeR=").append(dc.getSafeInsetRight())
                                .append(" safeB=").append(dc.getSafeInsetBottom());
                        cutout = sb.toString();
                    }
                }
            } catch (Throwable ignored) {
            }
            note("fluidbar status layout[" + phase + "]: root=" + root.getWidth() + "x" + root.getHeight()
                    + " cutout=" + cutout
                    + " psb=" + describeBounds(psb)
                    + " clockContainer=" + describeBounds(clockContainer)
                    + " clock=" + describeBounds(clock)
                    + " startExcept=" + describeBounds(startExcept)
                    + " notifArea=" + describeBounds(notifArea)
                    + " nativeIcons=" + describeBounds(nativeIcons)
                    + " sysIcons=" + describeBounds(sysIcons)
                    + " slot=" + describeBounds(fluidbarSlot)
                    + " baseTr=" + (fluidbarSlot == null ? "?" : fluidbarSlot.baseTx + "," + fluidbarSlot.baseTy)
                    + " w0=" + (fluidbarGxView != null && fluidbarGxClass != null
                    ? fieldString(fluidbarGxClass, fluidbarGxView, "w0") : "?")
                    + " measure=[anchor=" + fluidbarLastAnchorLeft
                    + " natural=" + fluidbarLastNaturalLeft
                    + " target=" + fluidbarLastTargetLeft
                    + " steps=" + fluidbarLastAppliedSteps
                    + " cutoutInBar=" + (fluidbarLastCutoutInBar == null ? "none" : fluidbarLastCutoutInBar.toShortString())
                    + "]");
        } catch (Throwable t) {
            note("logStatusBarLayout failed: " + t);
        }
    }

    private void logFluidbarGeometry(String phase) {
        try {
            FluidNowBarSlot slot = fluidbarSlot;
            View gx = fluidbarGxView;
            ViewGroup host = fluidbarHostView;
            if (slot == null) {
                note("fluidbar geometry[" + phase + "]: no slot");
                return;
            }
            int[] sloc = new int[2];
            slot.getLocationOnScreen(sloc);
            int[] hloc = new int[2];
            if (host != null) host.getLocationOnScreen(hloc);
            int[] gloc = new int[2];
            if (gx != null) gx.getLocationOnScreen(gloc);
            String rootSize = "?";
            View root = slot.getRootView();
            if (root != null) rootSize = root.getWidth() + "x" + root.getHeight();
            note("fluidbar geometry[" + phase + "]: host=" + (host == null ? "null"
                    : describeView(host) + " loc=" + hloc[0] + "," + hloc[1]
                    + " pad=" + host.getPaddingLeft() + "," + host.getPaddingTop() + ","
                    + host.getPaddingRight() + "," + host.getPaddingBottom())
                    + " slot=" + describeView(slot) + " loc=" + sloc[0] + "," + sloc[1]
                    + " root=" + rootSize
                    + " gx=" + (gx == null ? "null"
                    : describeView(gx) + " loc=" + gloc[0] + "," + gloc[1]
                    + " parent=" + describeParent(gx)
                    + " w0=" + (fluidbarGxClass == null ? "?" : fieldString(fluidbarGxClass, gx, "w0"))
                    + " b1=" + fieldString(fluidbarGxClass, gx, "b1")
                    + " c1=" + fieldString(fluidbarGxClass, gx, "c1")
                    + " g=" + fieldString(fluidbarGxClass, gx, "g")));
        } catch (Throwable t) {
            note("logFluidbarGeometry failed: " + t);
        }
    }

    private static boolean ensureFluidbarProgressFields() {
        synchronized (FLUIDBAR_PROGRESS_LOCK) {
            if (fluidbarGxX1Field != null && fluidbarGxW1Field != null
                    && fluidbarGxHField != null && fluidbarGxO1Field != null
                    && fluidbarCxOField != null && fluidbarCxCField != null
                    && fluidbarCxFField != null) {
                return true;
            }
            try {
                Class<?> gxClass = fluidbarGxClass;
                if (gxClass == null) gxClass = Class.forName("gx");
                Field f = gxClass.getDeclaredField("x1");
                f.setAccessible(true);
                fluidbarGxX1Field = f;
                f = gxClass.getDeclaredField("w1");
                f.setAccessible(true);
                fluidbarGxW1Field = f;
                f = gxClass.getDeclaredField("h");
                f.setAccessible(true);
                fluidbarGxHField = f;
                f = gxClass.getDeclaredField("o1");
                f.setAccessible(true);
                fluidbarGxO1Field = f;
                Class<?> cxClass = Class.forName("cx", false, gxClass.getClassLoader());
                f = cxClass.getDeclaredField("o");
                f.setAccessible(true);
                fluidbarCxOField = f;
                f = cxClass.getDeclaredField("c");
                f.setAccessible(true);
                fluidbarCxCField = f;
                f = cxClass.getDeclaredField("f");
                f.setAccessible(true);
                fluidbarCxFField = f;
                return true;
            } catch (Throwable t) {
                return false;
            }
        }
    }

    /** Returns the active media controller if the touch is on gx's progress bar. */
    private static MediaController fluidbarProgressControllerAt(View gx, float x, float y) {
        if (gx == null || !ensureFluidbarProgressFields()) return null;
        try {
            Object cx = fluidbarGxO1Field.get(gx);
            if (cx == null) return null;
            Object media = fluidbarCxCField.get(cx);
            if (!(media instanceof Boolean) || !((Boolean) media)) return null;
            if (fluidbarCxFField.get(cx) != null) return null;
            Object controller = fluidbarCxOField.get(cx);
            if (!(controller instanceof MediaController)) return null;
            RectF card = (RectF) fluidbarGxX1Field.get(gx);
            RectF base = (RectF) fluidbarGxW1Field.get(gx);
            if (card == null || base == null || card.width() <= 0f) return null;
            float density = fluidbarGxHField.getFloat(gx);
            float lx = x - gx.getLeft() - card.left;
            float ly = y - gx.getTop() - card.top;
            float start = 87f * density;
            float end = base.width() - 170f * density;
            if (end <= start + 1f) return null;
            float barY = 68f * density;
            if (Math.abs(ly - barY) > 14f * density) return null;
            if (lx < start - 8f * density || lx > end + 8f * density) return null;
            return (MediaController) controller;
        } catch (Throwable t) {
            return null;
        }
    }

    private static boolean fluidbarSeekProgress(View gx, MediaController controller, float x) {
        if (gx == null || controller == null || !ensureFluidbarProgressFields()) return false;
        try {
            MediaMetadata metadata = controller.getMetadata();
            long duration = metadata == null
                    ? 0L : metadata.getLong(MediaMetadata.METADATA_KEY_DURATION);
            PlaybackState state = controller.getPlaybackState();
            if (duration <= 0L || state == null
                    || (state.getActions() & PlaybackState.ACTION_SEEK_TO) == 0) {
                return false;
            }
            RectF card = (RectF) fluidbarGxX1Field.get(gx);
            RectF base = (RectF) fluidbarGxW1Field.get(gx);
            if (card == null || base == null) return false;
            float density = fluidbarGxHField.getFloat(gx);
            float start = 87f * density;
            float end = base.width() - 170f * density;
            if (end <= start + 1f) return false;
            float lx = x - gx.getLeft() - card.left;
            float fraction = Math.max(0f, Math.min(1f, (lx - start) / (end - start)));
            controller.getTransportControls().seekTo((long) (duration * fraction));
            gx.postInvalidateOnAnimation();
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    /**
     * Status bar slot that only forwards touches inside the collapsed Now Bar
     * capsule (gx.w0) so the rest of the status bar keeps its own gestures.
     */
    public interface FluidBarSwipeListener {
        void onSwipeHorizontal(boolean expanded, int direction);

        void onSwipeVertical(int dyDirection);
    }

    /** Full-window host used for expanded Now Bar swipe gestures. */
    public static final class FluidNowBarGestureHost extends FrameLayout {
        private final FluidBarSwipeListener listener;
        private final float touchSlop;
        private float downRawX;
        private float downRawY;
        private boolean tracking;
        private boolean consuming;
        private int mode;
        private boolean progressTracking;
        private boolean progressMoved;
        private float progressDownX;
        private float progressDownY;
        private MediaController progressController;
        private long lastProgressSeek;

        public FluidNowBarGestureHost(Context context, FluidBarSwipeListener listener) {
            super(context);
            this.listener = listener;
            touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
            setClipChildren(false);
            setClipToPadding(false);
        }

        @Override
        public boolean dispatchTouchEvent(MotionEvent ev) {
            int action = ev.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                progressTracking = false;
                progressMoved = false;
                progressController = null;
                lastProgressSeek = 0L;
                View gx = fluidbarGxView;
                if (gx != null) {
                    MediaController mc = fluidbarProgressControllerAt(
                            gx, ev.getX(), ev.getY());
                    if (mc != null) {
                        progressTracking = true;
                        progressController = mc;
                        progressDownX = ev.getX();
                        progressDownY = ev.getY();
                        tracking = false;
                        consuming = false;
                        mode = 0;
                        return true;
                    }
                }
                tracking = true;
                consuming = false;
                mode = 0;
                downRawX = ev.getRawX();
                downRawY = ev.getRawY();
            }
            if (progressTracking) {
                View gx = fluidbarGxView;
                if (action == MotionEvent.ACTION_MOVE) {
                    float dx = ev.getX() - progressDownX;
                    float dy = ev.getY() - progressDownY;
                    if (!progressMoved && Math.hypot(dx, dy) > touchSlop * 0.25f) {
                        progressMoved = true;
                    }
                    if (progressMoved && gx != null && progressController != null) {
                        long now = SystemClock.uptimeMillis();
                        if (now - lastProgressSeek >= 60L) {
                            if (fluidbarSeekProgress(gx, progressController, ev.getX())) {
                                lastProgressSeek = now;
                            }
                        }
                    }
                    return true;
                }
                if (action == MotionEvent.ACTION_UP) {
                    if (gx != null && progressController != null) {
                        fluidbarSeekProgress(gx, progressController, ev.getX());
                    }
                    performHapticFeedback(4);
                    progressTracking = false;
                    progressMoved = false;
                    progressController = null;
                    return true;
                }
                if (action == MotionEvent.ACTION_CANCEL) {
                    progressTracking = false;
                    progressMoved = false;
                    progressController = null;
                    return true;
                }
                return true;
            }
            if (!tracking) {
                return super.dispatchTouchEvent(ev);
            }
            if (tracking) {
                if (action == MotionEvent.ACTION_MOVE) {
                    if (!consuming) {
                        float dx = ev.getRawX() - downRawX;
                        float dy = ev.getRawY() - downRawY;
                        float ax = Math.abs(dx);
                        float ay = Math.abs(dy);
                        if (ay > touchSlop * 0.7f && ay > ax * 1.05f) {
                            mode = 2;
                            consuming = true;
                            cancelChildTouch(ev);
                            return true;
                        }
                        if (ax > touchSlop * 0.85f && ax > ay * 1.05f) {
                            mode = 1;
                            consuming = true;
                            cancelChildTouch(ev);
                            return true;
                        }
                    } else {
                        return true;
                    }
                } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                    boolean wasConsuming = consuming;
                    int gestureMode = mode;
                    float dx = ev.getRawX() - downRawX;
                    float dy = ev.getRawY() - downRawY;
                    tracking = false;
                    consuming = false;
                    mode = 0;
                    if (wasConsuming) {
                        if (action == MotionEvent.ACTION_UP) {
                            if (gestureMode == 1 && Math.abs(dx) > touchSlop * 3.0f
                                    && Math.abs(dx) > Math.abs(dy) * 0.7f) {
                                performHapticFeedback(4);
                                if (listener != null) {
                                    listener.onSwipeHorizontal(true, dx < 0f ? 1 : -1);
                                }
                            } else if (gestureMode == 2 && Math.abs(dy) > touchSlop * 3.0f
                                    && Math.abs(dy) > Math.abs(dx) * 0.7f) {
                                performHapticFeedback(4);
                                if (listener != null) listener.onSwipeVertical(dy < 0f ? -1 : 1);
                            }
                        }
                        return true;
                    }
                }
            }
            return super.dispatchTouchEvent(ev);
        }

        private void cancelChildTouch(MotionEvent ev) {
            MotionEvent cancel = MotionEvent.obtain(ev);
            cancel.setAction(MotionEvent.ACTION_CANCEL);
            try {
                super.dispatchTouchEvent(cancel);
            } catch (Throwable ignored) {
            }
            cancel.recycle();
        }
    }

    public static final class FluidNowBarSlot extends FrameLayout {
        private View nowBar;
        private Field w0Field;
        private float touchPad;
        float baseTx;
        float baseTy;
        private FluidBarSwipeListener swipeListener;
        private float swipeTouchSlop;
        private float downRawX;
        private float downRawY;
        private boolean swipeTracking;
        private boolean swipeConsuming;
        private int swipeMode;

        public FluidNowBarSlot(Context context) {
            super(context);
            setWillNotDraw(true);
            setClickable(false);
            setFocusable(false);
            setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
            setClipChildren(false);
            setClipToPadding(false);
            touchPad = 8f * context.getResources().getDisplayMetrics().density;
            swipeTouchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
        }

        void setSwipeListener(FluidBarSwipeListener listener) {
            swipeListener = listener;
        }

        void attachNowBar(View view) {
            nowBar = view;
            w0Field = null;
            try {
                w0Field = view.getClass().getDeclaredField("w0");
                w0Field.setAccessible(true);
            } catch (Throwable ignored) {
            }
        }

        void detachNowBar() {
            nowBar = null;
        }

        private boolean inCapsule(float x, float y) {
            View v = nowBar;
            if (v == null || v.getParent() != this) return false;
            try {
                if (w0Field != null) {
                    Object r = w0Field.get(v);
                    if (r instanceof RectF) {
                        RectF f = (RectF) r;
                        if (f.width() > 0f && f.height() > 0f) {
                            return x >= f.left - touchPad && x <= f.right + touchPad
                                    && y >= f.top - touchPad && y <= f.bottom + touchPad;
                        }
                    }
                }
            } catch (Throwable ignored) {
            }
            return false;
        }

        @Override
        public void onViewAdded(View child) {
            super.onViewAdded(child);
            Log.i("OneFluidBridge", "fluidbar slot child added: " + child.getClass().getSimpleName()
                    + " children=" + getChildCount());
        }

        @Override
        public void onViewRemoved(View child) {
            super.onViewRemoved(child);
            Log.i("OneFluidBridge", "fluidbar slot child removed: " + child.getClass().getSimpleName()
                    + " children=" + getChildCount() + " parent=" + getParent(), new Throwable("remove-stack"));
        }

        @Override
        public boolean dispatchTouchEvent(MotionEvent ev) {
            if (nowBar == null || nowBar.getParent() != this) return false;
            int action = ev.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                swipeTracking = inCapsule(ev.getX(), ev.getY());
                swipeConsuming = false;
                swipeMode = 0;
                if (!swipeTracking) return false;
                downRawX = ev.getRawX();
                downRawY = ev.getRawY();
            }
            if (swipeTracking) {
                if (action == MotionEvent.ACTION_MOVE) {
                    if (!swipeConsuming) {
                        float dx = ev.getRawX() - downRawX;
                        float dy = ev.getRawY() - downRawY;
                        if (Math.abs(dx) > swipeTouchSlop * 0.85f
                                && Math.abs(dx) > Math.abs(dy) * 1.15f) {
                            swipeMode = 1;
                            swipeConsuming = true;
                            cancelChildTouch(ev);
                            return true;
                        }
                    } else {
                        return true;
                    }
                } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                    boolean wasConsuming = swipeConsuming;
                    int gestureMode = swipeMode;
                    float dx = ev.getRawX() - downRawX;
                    float dy = ev.getRawY() - downRawY;
                    swipeTracking = false;
                    swipeConsuming = false;
                    swipeMode = 0;
                    if (wasConsuming) {
                        if (action == MotionEvent.ACTION_UP && gestureMode == 1
                                && Math.abs(dx) > swipeTouchSlop * 3.0f
                                && Math.abs(dx) > Math.abs(dy)) {
                            performHapticFeedback(4);
                            if (swipeListener != null) {
                                swipeListener.onSwipeHorizontal(false, dx < 0f ? 1 : -1);
                            }
                        }
                        return true;
                    }
                }
            }
            boolean handled = super.dispatchTouchEvent(ev);
            if (action == MotionEvent.ACTION_DOWN && swipeTracking) return true;
            return handled;
        }

        private void cancelChildTouch(MotionEvent ev) {
            MotionEvent cancel = MotionEvent.obtain(ev);
            cancel.setAction(MotionEvent.ACTION_CANCEL);
            try {
                super.dispatchTouchEvent(cancel);
            } catch (Throwable ignored) {
            }
            cancel.recycle();
        }
    }

    /**
     * WindowManager proxy for gx: addView lands inside the status bar slot;
     * updateViewLayout moves gx into its own transparent overlay window while
     * expanded (height L1()) and back into the status bar slot when collapsed
     * (height q1()), keeping the expanded card independent as in OneFluid.
     */
    private final class FluidNowBarWindowProxy implements InvocationHandler {
        private final WindowManager real;
        private final FluidNowBarSlot slot;
        private final View gx;
        private final Class<?> gxClass;
        private final Context ctx;
        private final Object insetsListener;
        private boolean inRealWindow;
        private boolean pendingEmbedded;
        private int embedRequest;
        private FluidNowBarGestureHost ownWindowHost;
        private WindowManager.LayoutParams ownWindowLp;
        private Object fullWindowInsetsListener;

        FluidNowBarWindowProxy(WindowManager real, FluidNowBarSlot slot, View gx,
                Class<?> gxClass, Context ctx, Object insetsListener) {
            this.real = real;
            this.slot = slot;
            this.gx = gx;
            this.gxClass = gxClass;
            this.ctx = ctx;
            this.insetsListener = insetsListener;
        }

        @Override
        public Object invoke(Object proxy, Method method, Object[] args) throws Throwable {
            String name = method.getName();
            if (method.getDeclaringClass() == Object.class) {
                if ("toString".equals(name)) return "FluidNowBarWindowProxy(" + gx + ")";
                if ("hashCode".equals(name)) return System.identityHashCode(proxy);
                if ("equals".equals(name)) return args != null && args.length == 1 && proxy == args[0];
            }
            if ("addView".equals(name) && args != null && args.length >= 1 && args[0] == gx) {
                WindowManager.LayoutParams lp = args.length >= 2
                        && args[1] instanceof WindowManager.LayoutParams
                        ? (WindowManager.LayoutParams) args[1] : null;
                addEmbedded(lp);
                return null;
            }
            if ("updateViewLayout".equals(name) && args != null && args.length >= 2
                    && args[0] == gx && args[1] instanceof WindowManager.LayoutParams) {
                WindowManager.LayoutParams lp = (WindowManager.LayoutParams) args[1];
                if (isExpandedHeight(lp.height)) {
                    moveToOwnWindow(lp);
                } else {
                    moveBackToStatusBar(lp);
                }
                return null;
            }
            if (("removeView".equals(name) || "removeViewImmediate".equals(name))
                    && args != null && args.length >= 1 && args[0] == gx) {
                removeNowBar();
                return null;
            }
            try {
                return method.invoke(real, args);
            } catch (InvocationTargetException e) {
                throw e.getCause();
            }
        }

        private void addEmbedded(WindowManager.LayoutParams lp) throws Exception {
            if (slot.getParent() == null) ensureSlotAttached();
            if (slot.getParent() == null) {
                throw new IllegalStateException("status bar slot has no parent");
            }
            addEmbeddedNow(lp, "embedded-add");
        }

        private void addEmbeddedNow(WindowManager.LayoutParams lp, String phase) throws Exception {
            if (slot.getParent() == null) ensureSlotAttached();
            if (slot.getParent() == null) {
                throw new IllegalStateException("status bar slot has no parent");
            }
            if (gx.getParent() == slot) {
                slot.bringChildToFront(gx);
                pendingEmbedded = false;
                note("fluidbar embedded: gx already in slot");
                return;
            }
            if (slot.getChildCount() > 0) {
                note("fluidbar slot clearing " + slot.getChildCount() + " stale child(ren) before embed");
                slot.removeAllViews();
            }
            if (gx.getParent() instanceof ViewGroup) {
                ((ViewGroup) gx.getParent()).removeView(gx);
            }
            slot.attachNowBar(gx);
            slot.addView(gx, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            slot.bringChildToFront(gx);
            slot.requestLayout();
            inRealWindow = false;
            pendingEmbedded = false;
            note("fluidbar embedded: gx added inside status bar slot=" + describeView(slot)
                    + " lp=" + describeLp(lp) + " gxParent=" + describeParent(gx));
            logFluidbarGeometry(phase);
            new Handler(Looper.getMainLooper()).postDelayed(
                    () -> logFluidbarGeometry(phase + "+300ms"), 300L);
        }

        private boolean isExpandedHeight(int height) {
            int sbh = slot.getHeight();
            if (sbh <= 0) {
                View root = slot.getRootView();
                if (root != null) sbh = root.getHeight();
            }
            float density = ctx.getResources().getDisplayMetrics().density;
            return height > sbh + Math.round(100f * density);
        }

        private WindowManager.LayoutParams makeFullWindowLp(WindowManager.LayoutParams src) {
            WindowManager.LayoutParams out = new WindowManager.LayoutParams();
            out.copyFrom(src);
            out.width = WindowManager.LayoutParams.MATCH_PARENT;
            out.height = WindowManager.LayoutParams.MATCH_PARENT;
            out.x = 0;
            out.y = 0;
            out.gravity = android.view.Gravity.TOP | android.view.Gravity.START;
            out.alpha = 1.0f;
            out.flags |= WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                    | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS;
            return out;
        }

        private void moveToOwnWindow(WindowManager.LayoutParams lp) {
            try {
                ownWindowLp = makeFullWindowLp(lp);
                if (inRealWindow) {
                    View windowRoot = ownWindowHost != null ? ownWindowHost : gx;
                    real.updateViewLayout(windowRoot, ownWindowLp);
                    logFluidbarGeometry("expanded-update h=" + ownWindowLp.height);
                    return;
                }
                embedRequest++;
                pendingEmbedded = false;
                if (gx.getParent() == slot) slot.removeView(gx);
                slot.detachNowBar();
                if (gx.getParent() instanceof ViewGroup) {
                    ((ViewGroup) gx.getParent()).removeView(gx);
                }
                if (ownWindowHost == null) {
                    ownWindowHost = new FluidNowBarGestureHost(ctx, new FluidBarSwipeListener() {
                        @Override
                        public void onSwipeHorizontal(boolean expanded, int direction) {
                            dismissFluidbarCurrent(true);
                        }

                        @Override
                        public void onSwipeVertical(int dyDirection) {
                            handleFluidbarVerticalSwipe(dyDirection);
                        }
                    });
                }
                ownWindowHost.addView(gx, new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
                real.addView(ownWindowHost, ownWindowLp);
                inRealWindow = true;
                installFullWindowInsetsListener();
                installOwnWindowClampListener();
                note("fluidbar expanded: moved gx to independent window lp=" + describeLp(ownWindowLp)
                        + " host=" + ownWindowHost + " gxParent=" + describeParent(gx));
                logFluidbarGeometry("expanded-add");
                new Handler(Looper.getMainLooper()).postDelayed(
                        () -> logFluidbarGeometry("expanded-add+300ms"), 300L);
            } catch (Throwable t) {
                note("fluidbar move to own window failed: " + Log.getStackTraceString(t));
                try {
                    inRealWindow = false;
                    removeOwnWindowClampListener();
                    View windowRoot = ownWindowHost != null ? ownWindowHost : gx;
                    try {
                        real.removeViewImmediate(windowRoot);
                    } catch (Throwable ignored) {
                    }
                    if (gx.getParent() instanceof ViewGroup) {
                        ((ViewGroup) gx.getParent()).removeView(gx);
                    }
                    addEmbedded(lp);
                } catch (Throwable t2) {
                    note("fluidbar fallback embed failed: " + Log.getStackTraceString(t2));
                }
            }
        }

        private void moveBackToStatusBar(WindowManager.LayoutParams lp) {
            try {
                if (gx.getParent() == slot && !pendingEmbedded) {
                    logFluidbarGeometry("embedded-update h=" + lp.height);
                    return;
                }
                View windowRoot = ownWindowHost != null ? ownWindowHost : gx;
                if (inRealWindow) {
                    removeFullWindowInsetsListener();
                    removeOwnWindowClampListener();
                    try {
                        real.removeViewImmediate(windowRoot);
                    } catch (Throwable t) {
                        try {
                            real.removeView(windowRoot);
                        } catch (Throwable t2) {
                            note("fluidbar real remove failed: " + unwrap(t2));
                        }
                    }
                    inRealWindow = false;
                }
                embedRequest++;
                final int req = embedRequest;
                // Hand off directly into the status bar slot so there is no blank
                // frame between removing the overlay window and drawing the pill.
                if (!isViewDyingInWindowManager(windowRoot)) {
                    try {
                        addEmbeddedNow(lp, "embedded-return");
                        return;
                    } catch (Throwable t) {
                        note("fluidbar immediate embed return failed: " + unwrap(t));
                    }
                }
                pendingEmbedded = true;
                note("fluidbar collapsed: scheduling gx return into status bar slot lp=" + describeLp(lp)
                        + " dying=" + isViewDyingInWindowManager(windowRoot));
                scheduleEmbeddedReturn(req, lp, 0);
            } catch (Throwable t) {
                note("fluidbar move back to status bar failed: " + Log.getStackTraceString(t));
            }
        }

        private void scheduleEmbeddedReturn(final int req, final WindowManager.LayoutParams lp,
                final int attempt) {
            Handler main = new Handler(Looper.getMainLooper());
            main.postDelayed(() -> {
                try {
                    if (req != embedRequest || inRealWindow) {
                        if (req == embedRequest) pendingEmbedded = false;
                        return;
                    }
                    if (isViewDyingInWindowManager(gx) && attempt < 50) {
                        main.postDelayed(() -> scheduleEmbeddedReturn(req, lp, attempt + 1), 20L);
                        return;
                    }
                    addEmbeddedNow(lp, "embedded-return");
                } catch (Throwable t) {
                    note("fluidbar delayed embed return failed: " + Log.getStackTraceString(t));
                    if (req == embedRequest) pendingEmbedded = false;
                }
            }, attempt == 0 ? 20L : 20L);
        }

        private void removeNowBar() {
            embedRequest++;
            pendingEmbedded = false;
            try {
                removeFullWindowInsetsListener();
            } catch (Throwable ignored) {
            }
            removeOwnWindowClampListener();
            try {
                if (slot.getChildCount() > 0) {
                    slot.removeAllViews();
                }
                View windowRoot = ownWindowHost != null ? ownWindowHost : gx;
                if (inRealWindow || windowRoot.isAttachedToWindow()) {
                    try {
                        real.removeViewImmediate(windowRoot);
                    } catch (Throwable t) {
                        note("fluidbar remove real view: " + unwrap(t));
                    }
                }
                if (gx.getParent() instanceof ViewGroup) {
                    ((ViewGroup) gx.getParent()).removeView(gx);
                }
            } catch (Throwable t) {
                note("fluidbar removeNowBar failed: " + Log.getStackTraceString(t));
            }
            slot.detachNowBar();
            inRealWindow = false;
            note("fluidbar removed: gxParent=" + describeParent(gx));
        }

        private void installFullWindowInsetsListener() {
            try {
                final View host = ownWindowHost;
                if (host == null) return;
                Class<?> iface = Class.forName(
                        "android.view.ViewTreeObserver$OnComputeInternalInsetsListener");
                Class<?> infoCls = Class.forName(
                        "android.view.ViewTreeObserver$InternalInsetsInfo");
                final Method setTouchableInsets = infoCls.getMethod("setTouchableInsets", int.class);
                final Field touchableRegion = infoCls.getField("touchableRegion");
                Object listener = Proxy.newProxyInstance(iface.getClassLoader(),
                        new Class<?>[]{iface}, new InvocationHandler() {
                            @Override
                            public Object invoke(Object proxy, Method method, Object[] args) {
                                String name = method.getName();
                                if ("onComputeInternalInsets".equals(name)
                                        && args != null && args.length == 1) {
                                    try {
                                        setTouchableInsets.invoke(args[0], 3);
                                        Region region = (Region) touchableRegion.get(args[0]);
                                        View h = ownWindowHost;
                                        int w = h != null ? h.getWidth() : 0;
                                        int ht = h != null ? h.getHeight() : 0;
                                        region.set(0, 0, Math.max(1, w), Math.max(1, ht));
                                    } catch (Throwable ignored) {
                                    }
                                    return null;
                                }
                                if ("toString".equals(name)) return "NbarFullWindowInsets";
                                if ("hashCode".equals(name)) return System.identityHashCode(proxy);
                                if ("equals".equals(name)) {
                                    return args != null && args.length == 1 && proxy == args[0];
                                }
                                return null;
                            }
                        });
                Method add = ViewTreeObserver.class.getDeclaredMethod(
                        "addOnComputeInternalInsetsListener", iface);
                add.setAccessible(true);
                add.invoke(host.getViewTreeObserver(), listener);
                fullWindowInsetsListener = listener;
                note("fluidbar expanded: full-window touchable region attached");
            } catch (Throwable t) {
                note("fluidbar full-window insets failed: " + unwrap(t));
            }
        }

        private void removeFullWindowInsetsListener() {
            Object listener = fullWindowInsetsListener;
            fullWindowInsetsListener = null;
            if (listener == null) return;
            View host = ownWindowHost;
            if (host == null) return;
            try {
                Class<?> iface = Class.forName(
                        "android.view.ViewTreeObserver$OnComputeInternalInsetsListener");
                Method rm = ViewTreeObserver.class.getDeclaredMethod(
                        "removeOnComputeInternalInsetsListener", iface);
                rm.setAccessible(true);
                rm.invoke(host.getViewTreeObserver(), listener);
                note("fluidbar full-window touchable region removed");
            } catch (Throwable t) {
                note("fluidbar remove full-window insets failed: " + unwrap(t));
            }
        }
    }

    // ------------------------------------------------------------ lockbar experiment

    /**
     * Context handed to OneFluid's oj so its WindowManager.addView lands inside
     * the real lockscreen view hierarchy instead of creating a FluidLockbar
     * window. OneFluid keeps its own WindowManager.LayoutParams (used only for
     * the keep-screen-on flag update), which the proxy ignores.
     */
    public static final class LockbarHostContext extends ContextWrapper {
        private final WindowManager proxyWm;

        public LockbarHostContext(Context base, WindowManager proxyWm) {
            super(base);
            this.proxyWm = proxyWm;
        }

        @Override
        public Object getSystemService(String name) {
            if (Context.WINDOW_SERVICE.equals(name)) return proxyWm;
            return super.getSystemService(name);
        }
    }

    /**
     * Intercepts the lockbar's WindowManager calls and turns addView into a
     * normal child of the lockscreen container. Other WindowManager methods
     * delegate to the real SystemUI window manager.
     */
    public static final class LockbarWindowProxy implements InvocationHandler {
        private final WindowManager real;
        private final ViewGroup host;

        public LockbarWindowProxy(WindowManager real, ViewGroup host) {
            this.real = real;
            this.host = host;
        }

        @Override
        public Object invoke(Object proxy, Method method, Object[] args) throws Throwable {
            String name = method.getName();
            if ("addView".equals(name) && args != null && args.length > 0 && args[0] instanceof View) {
                final View v = (View) args[0];
                ViewGroup.LayoutParams lp;
                if (host instanceof FrameLayout) {
                    lp = new FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
                } else {
                    lp = new ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
                }
                host.addView(v, lp);
                host.bringChildToFront(v);
                Log.i(TAG, "lockbar embedded: added " + v.getClass().getSimpleName()
                        + " to " + host.getClass().getSimpleName()
                        + " id=0x" + Integer.toHexString(host.getId())
                        + " children=" + host.getChildCount());
                return null;
            }
            if ("updateViewLayout".equals(name)) {
                // OneFluid only uses this to toggle FLAG_KEEP_SCREEN_ON on its
                // old overlay window. Inside the lockscreen the view LP stays
                // match_parent and the lockscreen owns screen timeout behavior.
                return null;
            }
            if (("removeView".equals(name) || "removeViewImmediate".equals(name))
                    && args != null && args.length > 0 && args[0] instanceof View) {
                final View v = (View) args[0];
                if (v.getParent() == host) {
                    host.removeView(v);
                }
                return null;
            }
            try {
                return method.invoke(real, args);
            } catch (InvocationTargetException e) {
                throw e.getCause();
            }
        }
    }

    /**
     * Transparent host for the lockbar bar slot. On Nothing OS the lock screen
     * is Compose and NotificationShadeWindowView reports isShown()=false while
     * locked, which makes OneFluid's oj.j1() refuse to set T. OneFluid only
     * checks the immediate parent of W, so this container reports shown while
     * keeping the real layout bounds that M0() measures.
     */
    public static final class LockbarBarHost extends FrameLayout {
        public LockbarBarHost(Context context) {
            super(context);
            setWillNotDraw(true);
            setClickable(false);
            setFocusable(false);
            setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        @Override
        public boolean isShown() {
            return true;
        }
    }

    /**
     * Full-screen host drawn by the Compose AndroidView composed as a child of
     * the lockscreen Root element's Box. It reports shown so OneFluid's oj.j1()
     * accepts W's parent while the real lockscreen window is on screen.
     */
    public static final class LockbarComposeHost extends FrameLayout {
        boolean setupQueued;
        boolean lockbarTouchOwned;
        float lockbarDownX;
        float lockbarDownY;
        boolean aodLineTouch;
        float aodLineDownX;
        float aodLineDownY;

        public LockbarComposeHost(Context context) {
            super(context);
            setWillNotDraw(true);
            setClickable(false);
            setFocusable(false);
            setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        @Override
        public boolean isShown() {
            return true;
        }

        @Override
        public boolean dispatchTouchEvent(MotionEvent ev) {
            if (handleAodLineTouch(this, ev)) return true;
            int action = ev.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                lockbarDownX = ev.getX();
                lockbarDownY = ev.getY();
                // Let the child view decide ownership first; if OneFluid's oj
                // consumes the bar touch, keep ancestors (lockscreen shade /
                // unlock gesture handling) from intercepting the swipe.
                boolean handled = super.dispatchTouchEvent(ev);
                lockbarTouchOwned = handled;
                if (handled) {
                    ViewParent p = getParent();
                    if (p != null) p.requestDisallowInterceptTouchEvent(true);
                }
                Log.i("OneFluidBridge", "lockbar host touch action=" + action + " x=" + ev.getX()
                        + " y=" + ev.getY() + " handled=" + handled);
                return handled;
            }
            if (lockbarTouchOwned && action == MotionEvent.ACTION_MOVE) {
                ViewParent p = getParent();
                if (p != null) p.requestDisallowInterceptTouchEvent(true);
            }
            View ojView = lockbarOjView;
            boolean guardFullscreen = false;
            if (action == MotionEvent.ACTION_UP && ojView != null && ojView.getParent() == this) {
                guardFullscreen = NbarModule.isLockbarFullscreenGuardTap(
                        ojView, ev, lockbarDownX, lockbarDownY);
                if (guardFullscreen) NbarModule.lockbarSetBool(ojView, "T", false);
            }
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                lockbarTouchOwned = false;
                ViewParent p = getParent();
                if (p != null) p.requestDisallowInterceptTouchEvent(false);
            }
            boolean handled;
            try {
                handled = super.dispatchTouchEvent(ev);
            } finally {
                if (guardFullscreen) NbarModule.lockbarSetBool(ojView, "T", true);
            }
            if (guardFullscreen) {
                NbarModule.openLockbarMediaCard(ojView);
                handled = true;
            }
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                Log.i("OneFluidBridge", "lockbar host touch action=" + action + " x=" + ev.getX()
                        + " y=" + ev.getY() + " handled=" + handled
                        + " guardFullscreen=" + guardFullscreen);
            }
            return handled;
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            int w = MeasureSpec.getSize(widthMeasureSpec);
            int h = MeasureSpec.getSize(heightMeasureSpec);
            if (MeasureSpec.getMode(widthMeasureSpec) == MeasureSpec.UNSPECIFIED || w <= 0) {
                w = getResources().getDisplayMetrics().widthPixels;
            }
            if (MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.UNSPECIFIED || h <= 0) {
                h = getResources().getDisplayMetrics().heightPixels;
            }
            super.onMeasure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY));
        }
    }

    /** Delegates the Root LockscreenElement's contract and wraps its content. */
    private static final class LockbarRootElementHandler implements InvocationHandler {
        private final NbarModule owner;
        private final Object original;

        LockbarRootElementHandler(NbarModule owner, Object original) {
            this.owner = owner;
            this.original = original;
        }

        @Override
        public Object invoke(Object proxy, Method method, Object[] args) throws Throwable {
            String name = method.getName();
            if (method.getDeclaringClass() == Object.class) {
                if ("toString".equals(name)) return "LockbarRootElementProxy(" + original + ")";
                if ("hashCode".equals(name)) return System.identityHashCode(proxy);
                if ("equals".equals(name)) return args != null && args.length == 1 && proxy == args[0];
            }
            if ("LockscreenElement".equals(name) && args != null && args.length == 3) {
                owner.composeWrappedRoot(original, args[0], args[1], ((Integer) args[2]).intValue());
                return null;
            }
            try {
                Method dm = original.getClass().getMethod(name, method.getParameterTypes());
                dm.setAccessible(true);
                try {
                    return dm.invoke(original, args);
                } catch (InvocationTargetException e) {
                    throw e.getCause();
                }
            } catch (NoSuchMethodException e) {
                try {
                    return method.invoke(original, args);
                } catch (InvocationTargetException e2) {
                    throw e2.getCause();
                }
            }
        }
    }

    /** ScopeUpdateScope block for the wrapped Root element's restart group. */
    private static final class LockbarRecomposeHandler implements InvocationHandler {
        private final NbarModule owner;
        private final Object original;
        private final Object scope;
        private final int flags;

        LockbarRecomposeHandler(NbarModule owner, Object original, Object scope, int flags) {
            this.owner = owner;
            this.original = original;
            this.scope = scope;
            this.flags = flags;
        }

        @Override
        public Object invoke(Object proxy, Method method, Object[] args) throws Throwable {
            if ("invoke".equals(method.getName()) && args != null && args.length >= 1 && args[0] != null) {
                owner.composeWrappedRoot(original, scope, args[0], flags | 1);
                return owner.lockbarUnitOrNull();
            }
            if (method.getDeclaringClass() == Object.class) {
                if ("toString".equals(method.getName())) return "LockbarRecomposeHandler";
                if ("hashCode".equals(method.getName())) return System.identityHashCode(proxy);
                if ("equals".equals(method.getName())) return args != null && args.length == 1 && proxy == args[0];
            }
            return owner.defaultProxyReturn(method);
        }
    }

    /** Function1<Context, View> factory passed to AndroidView. */
    private static final class LockbarAndroidViewFactoryHandler implements InvocationHandler {
        private final NbarModule owner;

        LockbarAndroidViewFactoryHandler(NbarModule owner) {
            this.owner = owner;
        }

        @Override
        public Object invoke(Object proxy, Method method, Object[] args) throws Throwable {
            if ("invoke".equals(method.getName()) && args != null && args.length == 1 && args[0] instanceof Context) {
                return owner.createLockbarComposeHost((Context) args[0]);
            }
            if (method.getDeclaringClass() == Object.class) {
                if ("toString".equals(method.getName())) return "LockbarAndroidViewFactory";
                if ("hashCode".equals(method.getName())) return System.identityHashCode(proxy);
                if ("equals".equals(method.getName())) return args != null && args.length == 1 && proxy == args[0];
            }
            return owner.defaultProxyReturn(method);
        }
    }

    /** No-op Function1<View, Unit> update block passed to AndroidView. */
    private static final class LockbarAndroidViewUpdateHandler implements InvocationHandler {
        private final NbarModule owner;

        LockbarAndroidViewUpdateHandler(NbarModule owner) {
            this.owner = owner;
        }

        @Override
        public Object invoke(Object proxy, Method method, Object[] args) throws Throwable {
            if ("invoke".equals(method.getName())) return owner.lockbarUnitOrNull();
            if (method.getDeclaringClass() == Object.class) {
                if ("toString".equals(method.getName())) return "LockbarAndroidViewUpdate";
                if ("hashCode".equals(method.getName())) return System.identityHashCode(proxy);
                if ("equals".equals(method.getName())) return args != null && args.length == 1 && proxy == args[0];
            }
            return owner.defaultProxyReturn(method);
        }
    }

    private static final class LockbarClasses {
        Class<?> legacyBridge;
        Class<?> legacyHelpers;
        Class<?> legacyHook;
        Class<?> gx;
        Class<?> wa;
        Class<?> kk;
        Class<?> pj;
        Class<?> oj;
        Class<?> vg;
        Class<?> p9;
        Class<?> n8;
    }

    private void runLockbarExperiment(Context ctx) {
        if (!LOCKBAR_EXPERIMENT_STARTED.compareAndSet(false, true)) {
            note("lockbar experiment already started; ignoring duplicate run");
            return;
        }
        lockbarExperimentActive = true;
        putGlobalString(ctx, STATE_LOCKBAR, "starting");
        try {
            ensureNbarCore(ctx);
            ClassLoader child = getOrCreateChildLoader(ctx);

            List<String> missing = new ArrayList<>();
            LockbarClasses c = new LockbarClasses();
            c.legacyBridge = checkClass(child, "de.robv.android.xposed.XposedBridge", missing);
            c.legacyHelpers = checkClass(child, "de.robv.android.xposed.XposedHelpers", missing);
            c.legacyHook = checkClass(child, "de.robv.android.xposed.XC_MethodHook", missing);
            c.gx = checkClass(child, "gx", missing);
            c.wa = checkClass(child, "wa", missing);
            c.kk = checkClass(child, "kk", missing);
            c.pj = checkClass(child, "pj", missing);
            c.oj = checkClass(child, "oj", missing);
            c.vg = checkClass(child, "vg", missing);
            c.p9 = checkClass(child, "p9", missing);
            c.n8 = checkClass(child, "n8", missing);
            if (!missing.isEmpty()) {
                fail(ctx, STATE_LOCKBAR, "class resolution missing " + missing);
                return;
            }

            try {
                Method logM = c.legacyBridge.getMethod("log", String.class);
                logM.invoke(null, "Nbar: lockbar bundled XposedBridge.log via child loader OK");
                note("lockbar bundled XposedBridge.log invoked via child loader OK");
            } catch (Throwable t) {
                note("lockbar bundled XposedBridge.log invoke failed: " + Log.getStackTraceString(t));
                fail(ctx, STATE_LOCKBAR, "bundled XposedBridge unusable: " + t);
                return;
            }

            Field kkA = c.kk.getDeclaredField("a");
            kkA.setAccessible(true);
            kkA.set(null, hostLoader);
            note("lockbar kk.a = " + kkA.get(null));

            Field waJ = c.wa.getDeclaredField("j");
            waJ.setAccessible(true);
            Object waObj = waJ.get(null);
            if (waObj == null) {
                Class<?> v6 = Class.forName("v6", false, child);
                Method dM = c.wa.getDeclaredMethod("d", v6);
                dM.setAccessible(true);
                waObj = dM.invoke(null, new Object[]{null});
                waJ.set(null, waObj);
            }
            Method waN = c.wa.getDeclaredMethod("n", int.class, String.class);
            waN.setAccessible(true);
            applyNbarLockbarSettings(ctx, waObj, waN);
            Method waG = c.wa.getDeclaredMethod("g", String.class);
            waG.setAccessible(true);
            note("lockbar wa settings: lb=" + waG.invoke(waObj, "lb")
                    + " lbclock=" + waG.invoke(waObj, "lbclock")
                    + " fclk=" + waG.invoke(waObj, "fclk")
                    + " aodc=" + waG.invoke(waObj, "aodc")
                    + " clkmode=" + waG.invoke(waObj, "clkmode")
                    + " lbhide=" + waG.invoke(waObj, "lbhide")
                    + " lbbend=" + waG.invoke(waObj, "lbbend")
                    + " lkwave=" + waG.invoke(waObj, "lkwave"));

            // pj statics exactly as OneFluid's vg case 21 expects.
            Field pjA = c.pj.getDeclaredField("a");
            pjA.setAccessible(true);
            pjA.set(null, hostLoader);
            Field pjB = c.pj.getDeclaredField("b");
            pjB.setAccessible(true);
            pjB.set(null, ctx);
            Field pjD = c.pj.getDeclaredField("d");
            pjD.setAccessible(true);
            pjD.set(null, null);
            Field pjF = c.pj.getDeclaredField("f");
            pjF.setAccessible(true);
            pjF.set(null, "-");
            note("lockbar pj a/b/d/f set");

            installOjRenderHooks(c.oj);
            installGxRenderHooks(c.gx);
            installFakeItems(c.gx);

            Handler main = new Handler(Looper.getMainLooper());
            lockbarRuntimeClasses = c;
            lockbarRuntimeContext = ctx;
            installLockbarComposeHook();
            lockbarComposeArmed = true;
            note("lockbar compose integration armed; waiting for Root element composition");
            putGlobalString(ctx, STATE_LOCKBAR, "armed; waiting for Compose root element");
            scheduleLockbarHostCheck(ctx, main, 0);
        } catch (Throwable t) {
            note("lockbar experiment EXCEPTION: " + Log.getStackTraceString(t));
            fail(ctx, STATE_LOCKBAR, "exception: " + unwrap(t));
        }
    }

    // -------------------------------------------------- OneFluid legacy hook routing

    /** Called from the child-loader XposedBridge shim. */
    public void legacyLog(String message) {
        note("OneFluid: " + message);
    }

    /** Called from the child-loader XposedBridge shim. */
    public Object legacyHookMethod(Member member, Object callback) {
        if (!(member instanceof Executable) || callback == null) return null;
        final Executable executable = (Executable) member;
        if (Modifier.isAbstract(executable.getModifiers())) {
            note("legacy hook skipped abstract " + executable);
            return null;
        }
        try {
            final LegacyCallback cb = new LegacyCallback(callback);
            LegacyHookGroup group;
            synchronized (legacyHookGroups) {
                group = legacyHookGroups.get(executable);
                if (group == null) {
                    final LegacyHookGroup created = new LegacyHookGroup(executable);
                    hook(executable).setPriority(cb.priority).intercept(chain -> created.intercept(chain));
                    legacyHookGroups.put(executable, created);
                    group = created;
                    legacyHooksInstalled++;
                    if (legacyHooksInstalled <= 80) {
                        note("legacy hook #" + legacyHooksInstalled + " "
                                + executable.getDeclaringClass().getName() + "." + executable.getName()
                                + " priority=" + cb.priority);
                    } else if (legacyHooksInstalled == 81) {
                        note("legacy hook log threshold reached; continuing silently");
                    }
                }
            }
            group.add(cb);
            return new LegacyUnhookAction(group, cb);
        } catch (Throwable t) {
            note("legacyHookMethod failed " + member + ": " + Log.getStackTraceString(t));
            return null;
        }
    }

    /** Called from the child-loader XposedBridge shim. */
    public boolean legacyUnhookMethod(Member member, Object callback) {
        if (!(member instanceof Executable) || callback == null) return false;
        LegacyHookGroup group = legacyHookGroups.get(member);
        if (group == null) return false;
        return group.removeByCallback(callback);
    }

    /** Called from the child-loader XposedBridge shim. */
    public Object legacyInvokeOriginal(Member member, Object thisObject, Object[] args) throws Throwable {
        Object[] actual = args == null ? new Object[0] : args;
        if (member instanceof Method) {
            Method m = (Method) member;
            try {
                XposedInterface.Invoker invoker = getInvoker(m);
                invoker.setType(XposedInterface.Invoker.Type.ORIGIN);
                return invoker.invoke(thisObject, actual);
            } catch (InvocationTargetException e) {
                throw e.getCause() != null ? e.getCause() : e;
            }
        }
        if (member instanceof Constructor) {
            Constructor<?> c = (Constructor<?>) member;
            try {
                XposedInterface.CtorInvoker invoker = getInvoker(c);
                invoker.setType(XposedInterface.Invoker.Type.ORIGIN);
                return invoker.newInstance(actual);
            } catch (InvocationTargetException e) {
                throw e.getCause() != null ? e.getCause() : e;
            }
        }
        throw new IllegalArgumentException("unsupported member " + member);
    }

    private static final class LegacyCallback {
        final Object callback;
        final int priority;
        final Method before;
        final Method after;
        final Constructor<?> paramCtor;
        final Field fMethod;
        final Field fThis;
        final Field fArgs;
        final Field fResult;
        final Field fThrowable;
        final Field fReturnEarly;

        LegacyCallback(Object callback) throws Exception {
            this.callback = callback;
            Class<?> cls = callback.getClass();
            ClassLoader loader = cls.getClassLoader();
            Class<?> pc = Class.forName("de.robv.android.xposed.XC_MethodHook$MethodHookParam", false, loader);
            this.before = findHookCallbackMethod(cls, "beforeHookedMethod", pc);
            this.after = findHookCallbackMethod(cls, "afterHookedMethod", pc);
            Constructor<?> ctor = pc.getDeclaredConstructor();
            ctor.setAccessible(true);
            this.paramCtor = ctor;
            this.fMethod = paramField(pc, "method");
            this.fThis = paramField(pc, "thisObject");
            this.fArgs = paramField(pc, "args");
            this.fResult = paramField(pc, "result");
            this.fThrowable = paramField(pc, "throwable");
            this.fReturnEarly = paramField(pc, "returnEarly");
            int p = 50;
            try {
                Field pf = cls.getField("priority");
                pf.setAccessible(true);
                Object pv = pf.get(callback);
                if (pv instanceof Number) p = ((Number) pv).intValue();
            } catch (Throwable ignored) {
            }
            this.priority = p;
        }

        private static Field paramField(Class<?> pc, String name) throws Exception {
            Field f = pc.getField(name);
            f.setAccessible(true);
            return f;
        }

        private static Method findHookCallbackMethod(Class<?> cls, String name, Class<?> paramType) {
            for (Class<?> c = cls; c != null; c = c.getSuperclass()) {
                try {
                    Method m = c.getDeclaredMethod(name, paramType);
                    m.setAccessible(true);
                    return m;
                } catch (NoSuchMethodException ignored) {
                }
                for (Method m : c.getDeclaredMethods()) {
                    if (!m.getName().equals(name)) continue;
                    Class<?>[] pt = m.getParameterTypes();
                    if (pt.length != 1 || !pt[0].isAssignableFrom(paramType)) continue;
                    m.setAccessible(true);
                    return m;
                }
            }
            return null;
        }
    }

    private final class LegacyHookGroup {
        final Executable executable;
        final List<LegacyCallback> callbacks = new ArrayList<>();

        LegacyHookGroup(Executable executable) {
            this.executable = executable;
        }

        synchronized void add(LegacyCallback cb) {
            callbacks.add(cb);
            Collections.sort(callbacks, (a, b) -> Integer.compare(b.priority, a.priority));
        }

        synchronized boolean remove(LegacyCallback cb) {
            return callbacks.remove(cb);
        }

        synchronized boolean removeByCallback(Object callback) {
            for (int i = 0; i < callbacks.size(); i++) {
                if (callbacks.get(i).callback == callback) {
                    callbacks.remove(i);
                    return true;
                }
            }
            return false;
        }

        Object intercept(XposedInterface.Chain chain) throws Throwable {
            List<LegacyCallback> snapshot;
            synchronized (this) {
                snapshot = new ArrayList<>(callbacks);
            }
            if (snapshot.isEmpty()) return chain.proceed();
            legacyCallbackInvocations++;
            Collections.sort(snapshot, (a, b) -> Integer.compare(b.priority, a.priority));
            LegacyCallback first = snapshot.get(0);
            Object param = first.paramCtor.newInstance();
            Object[] args = chain.getArgs().toArray();
            first.fMethod.set(param, executable);
            first.fThis.set(param, chain.getThisObject());
            first.fArgs.set(param, args);
            int executed = 0;
            for (LegacyCallback cb : snapshot) {
                if (cb.before != null) {
                    try {
                        cb.before.invoke(cb.callback, param);
                    } catch (Throwable t) {
                        note("legacy before hook error in " + executable + ": " + unwrapInvocation(t));
                        try {
                            cb.fResult.set(param, null);
                            cb.fThrowable.set(param, null);
                            cb.fReturnEarly.setBoolean(param, true);
                        } catch (Throwable ignored) {
                        }
                    }
                }
                executed++;
                if (first.fReturnEarly.getBoolean(param)) break;
            }
            if (!first.fReturnEarly.getBoolean(param)) {
                Object[] callArgs = (Object[]) first.fArgs.get(param);
                try {
                    Object result = chain.proceed(callArgs);
                    first.fResult.set(param, result);
                    first.fThrowable.set(param, null);
                } catch (Throwable t) {
                    first.fResult.set(param, null);
                    first.fThrowable.set(param, t);
                }
            }
            for (int i = executed - 1; i >= 0; i--) {
                LegacyCallback cb = snapshot.get(i);
                Object savedResult = cb.fResult.get(param);
                Throwable savedThrowable = (Throwable) cb.fThrowable.get(param);
                if (cb.after == null) continue;
                try {
                    cb.after.invoke(cb.callback, param);
                } catch (Throwable t) {
                    note("legacy after hook error in " + executable + ": " + unwrapInvocation(t));
                    try {
                        if (savedThrowable == null) {
                            cb.fThrowable.set(param, null);
                            cb.fResult.set(param, savedResult);
                        } else {
                            cb.fThrowable.set(param, savedThrowable);
                            cb.fResult.set(param, null);
                        }
                    } catch (Throwable ignored) {
                    }
                }
            }
            Throwable outThrowable = (Throwable) first.fThrowable.get(param);
            if (outThrowable != null) throw outThrowable;
            return first.fResult.get(param);
        }
    }

    private final class LegacyUnhookAction implements Runnable {
        private final LegacyHookGroup group;
        private final LegacyCallback callback;
        private final AtomicBoolean done = new AtomicBoolean(false);

        LegacyUnhookAction(LegacyHookGroup group, LegacyCallback callback) {
            this.group = group;
            this.callback = callback;
        }

        @Override
        public void run() {
            if (done.compareAndSet(false, true)) {
                group.remove(callback);
            }
        }
    }

    private Throwable unwrapInvocation(Throwable t) {
        if (t instanceof InvocationTargetException && t.getCause() != null) {
            return t.getCause();
        }
        return t;
    }

    // -------------------------------------------------- Bundled core startup

    private void ensureNbarCore(Context ctx) throws Throwable {
        if (CORE_READY.get()) return;
        synchronized (CORE_READY) {
            if (CORE_READY.get()) return;
            bridgeContext = ctx;
            installNotificationHooks();
            ClassLoader child = getOrCreateChildLoader(ctx);
            installLegacyRouter(ctx, child);
            installLiveActivitySuppressionHook();
            installPromotedNotificationSuppressionHooks();
            scheduleBridgeRefresh();
            CORE_READY.set(true);
            note("nbar core ready (bundled fluidcore dex)");
            putGlobalString(ctx, STATE_CORE, "loaded: bundled fluidcore; notifHooks=" + bridgeNotifHookCount
                    + " suppressNativeLive=" + NbarSettings.hideNativeLive(ctx));
        }
    }

    private void installLegacyRouter(Context ctx, ClassLoader child) throws Throwable {
        Class<?> xposedBridge = Class.forName("de.robv.android.xposed.XposedBridge", false, child);
        Method setRouter = xposedBridge.getDeclaredMethod("setHookRouter", Object.class);
        setRouter.setAccessible(true);
        setRouter.invoke(null, this);
        note("bundled XposedBridge router connected");
        try {
            Class<?> waClass = Class.forName("wa", false, child);
            Method waN = waClass.getDeclaredMethod("n", int.class, String.class);
            waN.setAccessible(true);
            legacyWaNMethod = waN;
        } catch (Throwable t) {
            note("wa config method not resolved: " + unwrap(t));
        }
    }

    private void applyNbarLockbarSettings(Context ctx, Object waObj, Method waN) throws Throwable {
        // wa.j gates the Lockbar renderer. Keep lbclock/fclk/aodc=1 as tested;
        // the lockbar clock visibility itself is controlled in oj's ts fields.
        waN.invoke(waObj, 1, "lb");
        waN.invoke(waObj, 1, "lbclock");
        waN.invoke(waObj, 1, "fclk");
        waN.invoke(waObj, 1, "aodc");
        waN.invoke(waObj, 0, "clkmode");
        waN.invoke(waObj, 0, "lbhide");
        int wave = NbarSettings.lockbarWave(ctx) ? 1 : 0;
        waN.invoke(waObj, wave, "lbbend");
        waN.invoke(waObj, wave, "lkwave");
        applyNbarStyleSettings(ctx, waObj, waN);
    }

    private void applyNbarStyleSettings(Context ctx, Object waObj, Method waN) throws Throwable {
        if (ctx == null || waObj == null || waN == null) return;
        waN.invoke(waObj, 1, "nb");
        // nbcard stays on: the embedded Now Bar uses gx's own expandable card.
        waN.invoke(waObj, 1, "nbcard");
        int tone = NbarSettings.getWaStyle(ctx, "nbtone", NbarSettings.waStyleDefault("nbtone"));
        int nblook = NbarSettings.getWaStyle(ctx, "nblook", NbarSettings.waStyleDefault("nblook"));
        for (int i = 0; i < NbarSettings.WA_STYLE_KEYS.length; i++) {
            String key = NbarSettings.WA_STYLE_KEYS[i];
            int value = NbarSettings.getWaStyle(ctx, key, NbarSettings.WA_STYLE_DEFS[i]);
            if ("nbsurfc".equals(key) && value != 0 && tone == 2) {
                // OneFluid only blends a chosen surface color 12-30% toward
                // black in Dark tone (it looks dimmed, not dark). Pull it much
                // closer to a near-black surface so Dark actually gets dark.
                value = darkenToneSurface(value, 0.78f);
            }
            waN.invoke(waObj, value, key);
        }
        // Now Bar expanded media lyrics toggle (OneFluid's nblyr key).
        waN.invoke(waObj, NbarSettings.nowBarLyrics(ctx) ? 1 : 0, "nblyr");
        // Lockbar look follows the Now Bar look setting (Now Bar is the source).
        waN.invoke(waObj, nblook, "lblook");
        liveGlassFrost = Math.max(0f, Math.min(1f,
                NbarSettings.getWaStyle(ctx, "nbmilk", NbarSettings.waStyleDefault("nbmilk")) / 100f));
        refreshUwStyle(waObj, ctx);
        fluidbarLastWaObject = waObj;
        fluidbarAppliedStyleHash = nbarStyleHash(ctx);
        note("nbar style applied: nblook=" + nblook + " nbtone=" + tone
                + " nbtcolor=" + NbarSettings.getWaStyle(ctx, "nbtcolor", 0)
                + " nbmilk=" + NbarSettings.getWaStyle(ctx, "nbmilk", 100)
                + " nbround=" + NbarSettings.getWaStyle(ctx, "nbround", 100));
    }

    private static int darkenToneSurface(int color, float amount) {
        final int target = 0x101318;
        int r = (color >> 16) & 255;
        int g = (color >> 8) & 255;
        int b = color & 255;
        int tr = (target >> 16) & 255;
        int tg = (target >> 8) & 255;
        int tb = target & 255;
        r = Math.round(r + (tr - r) * amount);
        g = Math.round(g + (tg - g) * amount);
        b = Math.round(b + (tb - b) * amount);
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }

    /** Recompute OneFluid's cached uw style statics after wa keys change. */
    private void refreshUwStyle(Object waObj, Context ctx) {
        if (waObj == null) return;
        try {
            Method uwN = fluidbarUwNMethod;
            if (uwN == null) {
                ClassLoader loader = waObj.getClass().getClassLoader();
                Class<?> uwCls = Class.forName("uw", false, loader);
                uwN = uwCls.getDeclaredMethod("n", waObj.getClass(), boolean.class);
                uwN.setAccessible(true);
                fluidbarUwNMethod = uwN;
            }
            boolean dark = ctx != null
                    && (ctx.getResources().getConfiguration().uiMode & 48) == 32;
            uwN.invoke(null, waObj, dark);
        } catch (Throwable t) {
            note("uw style refresh failed: " + unwrap(t));
        }
    }

    private static int nbarStyleHash(Context ctx) {
        if (ctx == null) return 0;
        int h = 17;
        for (int i = 0; i < NbarSettings.WA_STYLE_KEYS.length; i++) {
            h = h * 31 + NbarSettings.getWaStyle(ctx, NbarSettings.WA_STYLE_KEYS[i],
                    NbarSettings.WA_STYLE_DEFS[i]);
        }
        h = h * 31 + (NbarSettings.nowBarLyrics(ctx) ? 1 : 0);
        return h;
    }

    private void applyNbarStyleSettingsIfChanged(Context ctx) {
        if (ctx == null || fluidbarWaJField == null || fluidbarWaNMethod == null) return;
        try {
            Object waObj = fluidbarWaJField.get(null);
            if (waObj == null) return;
            int hash = nbarStyleHash(ctx);
            if (hash == fluidbarAppliedStyleHash && waObj == fluidbarLastWaObject) return;
            applyNbarStyleSettings(ctx, waObj, fluidbarWaNMethod);
            note("nbar style settings applied (hash=" + hash + ")");
            View gx = fluidbarGxView;
            if (gx != null) {
                gx.requestLayout();
                gx.invalidate();
            }
            View root = fluidbarStatusBarRoot;
            if (root != null) root.invalidate();
            invalidateViewTree(lockbarCurrentHost);
        } catch (Throwable t) {
            note("applyNbarStyleSettingsIfChanged failed: " + unwrap(t));
        }
    }

    private static void invalidateViewTree(View v) {
        if (v == null) return;
        v.invalidate();
        if (v instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) v;
            for (int i = 0; i < vg.getChildCount(); i++) {
                invalidateViewTree(vg.getChildAt(i));
            }
        }
    }

    private void installLiveActivitySuppressionHook() {
        if (hostLoader == null || !SUPPRESSION_HOOK_INSTALLED.compareAndSet(false, true)) return;
        try {
            int count = 0;
            boolean rankHooked = false;
            Class<?> vmCls = Class.forName(
                    "com.android.systemui.statusbar.chips.ui.viewmodel.OngoingActivityChipsViewModel",
                    false, hostLoader);
            Method rank = null;
            for (Method m : vmCls.getDeclaredMethods()) {
                if ("rankChips".equals(m.getName()) && m.getParameterCount() == 1) {
                    rank = m;
                    break;
                }
            }
            if (rank != null) {
                rank.setAccessible(true);
                hook(rank).intercept(chain -> {
                    Object result = chain.proceed();
                    try {
                        if (result != null) {
                            captureLiveChips(result);
                            Context ctx = bridgeContext != null ? bridgeContext : resolveSystemUiContext();
                            if (ctx != null && NbarSettings.hideNativeLive(ctx)) {
                                Object empty = buildEmptyChipsModel(result.getClass());
                                if (empty != null) return empty;
                            }
                        }
                    } catch (Throwable t) {
                        note("live activity rank hook error: " + unwrap(t));
                    }
                    return result;
                });
                count++;
                rankHooked = true;
            }
            if (!rankHooked) {
                Class<?> modelCls = Class.forName(
                        "com.android.systemui.statusbar.chips.ui.model.MultipleOngoingActivityChipsModel",
                        false, hostLoader);
                for (String methodName : new String[]{"getActive", "getOverflow", "getInactive"}) {
                    Method m = modelCls.getDeclaredMethod(methodName);
                    m.setAccessible(true);
                    final String op = methodName;
                    hook(m).intercept(chain -> {
                        Object result = chain.proceed();
                        try {
                            if (result instanceof List) {
                                if (!"getInactive".equals(op)) {
                                    captureLiveChipsFromGetter((List<?>) result, op);
                                }
                                Context ctx = bridgeContext != null ? bridgeContext : resolveSystemUiContext();
                                if (ctx != null && NbarSettings.hideNativeLive(ctx)) {
                                    return Collections.emptyList();
                                }
                            }
                        } catch (Throwable t) {
                            note("live activity getter hook error: " + unwrap(t));
                        }
                        return result;
                    });
                    count++;
                }
            }
            note("native live activity chip suppression hook installed (" + count
                    + " methods, rankChips=" + rankHooked + ")");
        } catch (Throwable t) {
            SUPPRESSION_HOOK_INSTALLED.set(false);
            note("native live activity suppression hook failed: " + Log.getStackTraceString(t));
        }
    }

    private void captureLiveChips(Object model) {
        if (model == null) return;
        try {
            Method ga = model.getClass().getMethod("getActive");
            Method go = model.getClass().getMethod("getOverflow");
            Object active = ga.invoke(model);
            Object overflow = go.invoke(model);
            publishLiveChips(active instanceof List ? (List<?>) active : null,
                    overflow instanceof List ? (List<?>) overflow : null, "rankChips");
        } catch (Throwable t) {
            note("live chip capture failed: " + unwrap(t));
        }
    }

    private void captureLiveChipsFromGetter(List<?> chips, String op) {
        if ("getActive".equals(op)) {
            publishLiveChips(chips, null, op);
        } else if ("getOverflow".equals(op)) {
            ArrayList<Object> old = new ArrayList<>();
            synchronized (liveChipLock) {
                old.addAll(liveChipSnapshot);
            }
            publishLiveChips(old, chips, op);
        }
    }

    private void publishLiveChips(List<?> active, List<?> overflow, String source) {
        ArrayList<Object> snap = new ArrayList<>();
        HashSet<String> seen = new HashSet<>();
        addVisibleLiveChips(active, snap, seen);
        addVisibleLiveChips(overflow, snap, seen);
        synchronized (liveChipLock) {
            liveChipSnapshot = snap;
        }
        StringBuilder log = new StringBuilder();
        for (Object chip : snap) {
            if (log.length() > 0) log.append("; ");
            log.append(strNoThrow(chip, "getKey")).append('=').append(chipDesc(chip));
        }
        String s = log.toString();
        if (!s.equals(lastLiveChipCaptureLog)) {
            lastLiveChipCaptureLog = s;
            note("live chips (" + snap.size() + ") [" + source + "]: "
                    + (s.isEmpty() ? "none" : s));
        }
    }

    private void addVisibleLiveChips(List<?> chips, List<Object> out, Set<String> seen) {
        if (chips == null) return;
        for (Object chip : chips) {
            if (chip == null) continue;
            String key = strNoThrow(chip, "getKey");
            if (key == null || key.isEmpty()) key = "?";
            if (!seen.add(key)) continue;
            if (boolNoThrow(chip, "isHidden", "getIsHidden")) continue;
            out.add(chip);
        }
    }

    private String chipDesc(Object chip) {
        try {
            Object content = objNoThrow(chip, "getContent");
            if (content == null) return "null";
            String logName = null;
            try {
                Object l = objNoThrow(content, "getLogName");
                if (l != null) logName = String.valueOf(l);
            } catch (Throwable ignored) {
            }
            String s = logName != null ? logName : String.valueOf(content);
            if (s.length() > 180) s = s.substring(0, 180) + "...";
            return content.getClass().getSimpleName() + "{" + s + "}";
        } catch (Throwable t) {
            return "?";
        }
    }

    private Object buildEmptyChipsModel(Class<?> modelCls) {
        try {
            Constructor<?> ctor = modelCls.getDeclaredConstructor(List.class, List.class, List.class);
            ctor.setAccessible(true);
            return ctor.newInstance(Collections.emptyList(), Collections.emptyList(), Collections.emptyList());
        } catch (Throwable t) {
            note("empty chips model build failed: " + unwrap(t));
            return null;
        }
    }

    private void installPromotedNotificationSuppressionHooks() {
        if (hostLoader == null) return;
        int count = 0;
        if (installFlowSuppressionHook(
                "com.android.systemui.statusbar.notification.promoted.domain.interactor.PromotedNotificationsInteractor",
                "getAodPromotedNotification", null, "getAodPromotedNotification")) count++;
        if (installFlowSuppressionHook(
                "com.android.systemui.statusbar.notification.promoted.domain.interactor.AODPromotedNotificationInteractor",
                "getContent", null, "AODPromotedNotificationInteractor.getContent")) count++;
        if (installFlowSuppressionHook(
                "com.android.systemui.statusbar.notification.promoted.domain.interactor.AODPromotedNotificationInteractor",
                "isPresent", Boolean.FALSE, "AODPromotedNotificationInteractor.isPresent")) count++;
        if (installFlowSuppressionHook(
                "com.android.systemui.keyguard.domain.interactor.KeyguardClockInteractor",
                "isAodPromotedNotificationPresent", Boolean.FALSE, "KeyguardClockInteractor.isAodPromotedNotificationPresent")) count++;
        if (installNullSuppressionHook(
                "com.android.systemui.statusbar.notification.promoted.ui.viewmodel.AODPromotedNotificationViewModel",
                "getContent", "AODPromotedNotificationViewModel.getContent")) count++;
        if (installPromotedVisibilityHook()) count++;
        note("lockscreen/AOD promoted notification suppression hooks: " + count);
    }

    private boolean installFlowSuppressionHook(String className, String methodName,
                                               Object hiddenValue, String label) {
        try {
            Class<?> cls = Class.forName(className, false, hostLoader);
            Method m = cls.getDeclaredMethod(methodName);
            m.setAccessible(true);
            hook(m).intercept(chain -> {
                Object out = chain.proceed();
                try {
                    Context ctx = bridgeContext != null ? bridgeContext : resolveSystemUiContext();
                    if (ctx != null && NbarSettings.hideNativeLockLive(ctx)) {
                        Object flow = makeHostFlow(hiddenValue);
                        if (flow != null) return flow;
                    }
                } catch (Throwable t) {
                    note(label + " hook error: " + unwrap(t));
                }
                return out;
            });
            return true;
        } catch (Throwable t) {
            note(label + " hook failed: " + unwrap(t));
            return false;
        }
    }

    private boolean installNullSuppressionHook(String className, String methodName, String label) {
        try {
            Class<?> cls = Class.forName(className, false, hostLoader);
            Method m = cls.getDeclaredMethod(methodName);
            m.setAccessible(true);
            hook(m).intercept(chain -> {
                try {
                    Context ctx = bridgeContext != null ? bridgeContext : resolveSystemUiContext();
                    if (ctx != null && NbarSettings.hideNativeLockLive(ctx)) return null;
                } catch (Throwable t) {
                    note(label + " hook error: " + unwrap(t));
                }
                return chain.proceed();
            });
            return true;
        } catch (Throwable t) {
            note(label + " hook failed: " + unwrap(t));
            return false;
        }
    }

    private boolean installPromotedVisibilityHook() {
        try {
            Class<?> cls = Class.forName(
                    "com.android.systemui.keyguard.ui.viewmodel.KeyguardRootViewModel",
                    false, hostLoader);
            Method m = cls.getDeclaredMethod("isAodPromotedNotifVisible");
            m.setAccessible(true);
            hook(m).intercept(chain -> {
                try {
                    Context ctx = bridgeContext != null ? bridgeContext : resolveSystemUiContext();
                    if (ctx != null && NbarSettings.hideNativeLockLive(ctx)) {
                        Object flow = getHiddenPromotedVisibilityFlow();
                        if (flow != null) return flow;
                    }
                } catch (Throwable t) {
                    note("isAodPromotedNotifVisible hook error: " + unwrap(t));
                }
                return chain.proceed();
            });
            return true;
        } catch (Throwable t) {
            note("isAodPromotedNotifVisible hook failed: " + unwrap(t));
            return false;
        }
    }

    private Object makeHostFlow(Object value) {
        try {
            Method m = hostFlowOfMethod;
            if (m == null) {
                Class<?> flowKt = Class.forName("kotlinx.coroutines.flow.FlowKt", false, hostLoader);
                for (Method candidate : flowKt.getDeclaredMethods()) {
                    if ("flowOf".equals(candidate.getName())
                            && candidate.getParameterCount() == 1
                            && !candidate.getParameterTypes()[0].isArray()) {
                        m = candidate;
                        break;
                    }
                }
                if (m == null) {
                    note("FlowKt.flowOf(Object) not found");
                    return null;
                }
                m.setAccessible(true);
                hostFlowOfMethod = m;
            }
            return m.invoke(null, new Object[]{value});
        } catch (Throwable t) {
            note("makeHostFlow failed: " + unwrap(t));
            return null;
        }
    }

    private Object getHiddenPromotedVisibilityFlow() {
        Object cached = hiddenPromotedVisibilityFlow;
        if (cached != null) return cached;
        synchronized (NbarModule.class) {
            cached = hiddenPromotedVisibilityFlow;
            if (cached != null) return cached;
            try {
                Class<?> notAnimating = Class.forName(
                        "com.android.systemui.util.ui.AnimatedValue$NotAnimating",
                        false, hostLoader);
                Constructor<?> ctor = notAnimating.getDeclaredConstructor(Object.class);
                ctor.setAccessible(true);
                Object value = ctor.newInstance(Boolean.FALSE);
                Class<?> stateFlowKt = Class.forName(
                        "kotlinx.coroutines.flow.StateFlowKt", false, hostLoader);
                Method mutableStateFlow = stateFlowKt.getDeclaredMethod("MutableStateFlow", Object.class);
                mutableStateFlow.setAccessible(true);
                cached = mutableStateFlow.invoke(null, value);
                hiddenPromotedVisibilityFlow = cached;
                return cached;
            } catch (Throwable t) {
                note("hidden promoted visibility flow failed: " + unwrap(t));
                return null;
            }
        }
    }

    private static String strNoThrow(Object o, String method) {
        if (o == null) return null;
        try {
            Object r = o.getClass().getMethod(method).invoke(o);
            return r != null ? String.valueOf(r) : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static Object objNoThrow(Object o, String method) {
        if (o == null) return null;
        try {
            return o.getClass().getMethod(method).invoke(o);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static boolean boolNoThrow(Object o, String... methods) {
        if (o == null) return false;
        for (String method : methods) {
            try {
                Object r = o.getClass().getMethod(method).invoke(o);
                if (r instanceof Boolean) return ((Boolean) r).booleanValue();
            } catch (Throwable ignored) {
            }
        }
        return false;
    }

    // -------------------------------------------------- NotificationListener -> real Now Bar items

    private void installNotificationHooks() {
        if (hostLoader == null || !NOTIFICATION_HOOKS_INSTALLED.compareAndSet(false, true)) return;
        try {
            Class<?> nl = Class.forName("com.android.systemui.statusbar.NotificationListener", false, hostLoader);
            int count = 0;
            for (Method m : nl.getDeclaredMethods()) {
                String name = m.getName();
                if (name.equals("onNotificationPosted") || name.equals("onNotificationRemoved")) {
                    m.setAccessible(true);
                    final String op = name;
                    hook(m).intercept(chain -> {
                        Object out = chain.proceed();
                        try {
                            bridgeNotificationEvent(op, chain.getArgs());
                        } catch (Throwable t) {
                            note("notification event hook error: " + unwrap(t));
                        }
                        return out;
                    });
                    count++;
                } else if (name.equals("onNotificationRankingUpdate")) {
                    m.setAccessible(true);
                    hook(m).intercept(chain -> {
                        Object out = chain.proceed();
                        try {
                            List<Object> a = chain.getArgs();
                            if (a != null && !a.isEmpty()) captureRankingUpdate(a.get(0));
                        } catch (Throwable t) {
                            note("ranking update hook error: " + unwrap(t));
                        }
                        return out;
                    });
                    count++;
                } else if (name.equals("onListenerConnected")) {
                    m.setAccessible(true);
                    hook(m).intercept(chain -> {
                        Object out = chain.proceed();
                        try {
                            seedBridgeNotifications(chain.getThisObject());
                        } catch (Throwable t) {
                            note("onListenerConnected seed error: " + unwrap(t));
                        }
                        return out;
                    });
                    count++;
                }
            }
            bridgeNotifHookCount = count;
            bridgeNotifHookState = "installed:" + count + " on " + nl.getName();
            note("notification hooks: " + bridgeNotifHookState);
        } catch (Throwable t) {
            bridgeNotifHookState = "failed: " + unwrap(t);
            note("installNotificationHooks failed: " + Log.getStackTraceString(t));
        }
    }

    private void bridgeNotificationEvent(String op, List<Object> args) {
        if (args == null || args.isEmpty()) return;
        Object first = args.get(0);
        if (!(first instanceof StatusBarNotification)) return;
        StatusBarNotification sbn = (StatusBarNotification) first;
        synchronized (bridgeNotifications) {
            if ("onNotificationPosted".equals(op)) {
                bridgeNotifications.put(sbn.getKey(), sbn);
                captureNotificationImportance(sbn, args);
            } else {
                bridgeNotifications.remove(sbn.getKey());
                if (sbn.getKey() != null) bridgeNotificationImportance.remove(sbn.getKey());
            }
        }
        updateNowBarItems();
    }

    private void captureNotificationImportance(StatusBarNotification sbn, List<Object> args) {
        if (sbn == null || sbn.getKey() == null) return;
        Object rankingObj = args != null && args.size() > 1 ? args.get(1) : null;
        int importance = rankingImportance(rankingObj, sbn.getKey());
        if (importance >= 0) bridgeNotificationImportance.put(sbn.getKey(), importance);
    }

    private static int rankingImportance(Object rankingObj, String key) {
        if (key == null || !(rankingObj instanceof NotificationListenerService.RankingMap)) return -1;
        try {
            NotificationListenerService.RankingMap map =
                    (NotificationListenerService.RankingMap) rankingObj;
            NotificationListenerService.Ranking ranking =
                    new NotificationListenerService.Ranking();
            if (map.getRanking(key, ranking)) return ranking.getImportance();
        } catch (Throwable ignored) {
        }
        return -1;
    }

    private void captureRankingUpdate(Object rankingObj) {
        if (!(rankingObj instanceof NotificationListenerService.RankingMap)) return;
        try {
            NotificationListenerService.RankingMap map =
                    (NotificationListenerService.RankingMap) rankingObj;
            NotificationListenerService.Ranking ranking =
                    new NotificationListenerService.Ranking();
            String[] keys = map.getOrderedKeys();
            if (keys == null) return;
            for (String key : keys) {
                if (key == null) continue;
                try {
                    if (map.getRanking(key, ranking)) {
                        bridgeNotificationImportance.put(key, ranking.getImportance());
                    }
                } catch (Throwable ignored) {
                }
            }
        } catch (Throwable t) {
            note("ranking update capture failed: " + unwrap(t));
        }
    }

    private boolean isSilentNotification(StatusBarNotification sbn) {
        if (sbn == null || sbn.getKey() == null) return false;
        Integer importance = bridgeNotificationImportance.get(sbn.getKey());
        return importance != null
                && importance.intValue() <= NotificationManager.IMPORTANCE_LOW;
    }

    private void seedBridgeNotifications(Object listener) {
        if (listener == null) return;
        try {
            Method getActive = listener.getClass().getMethod("getActiveNotifications");
            Object arr = getActive.invoke(listener);
            if (!(arr instanceof StatusBarNotification[])) return;
            StatusBarNotification[] list = (StatusBarNotification[]) arr;
            synchronized (bridgeNotifications) {
                bridgeNotifications.clear();
                for (StatusBarNotification sbn : list) {
                    if (sbn != null) bridgeNotifications.put(sbn.getKey(), sbn);
                }
            }
            try {
                Method cur = listener.getClass().getMethod("getCurrentRanking");
                cur.setAccessible(true);
                captureRankingUpdate(cur.invoke(listener));
            } catch (Throwable ignored) {
            }
            note("seeded notifications from NotificationListener: " + list.length);
            updateNowBarItems();
        } catch (Throwable t) {
            note("seedBridgeNotifications failed: " + unwrap(t));
        }
    }

    private void scheduleBridgeRefresh() {
        if (bridgeRefreshHandler != null) return;
        bridgeRefreshHandler = new Handler(Looper.getMainLooper());
        Runnable r = new Runnable() {
            @Override
            public void run() {
                try {
                    if (fluidbarExperimentActive) updateNowBarItems();
                } catch (Throwable ignored) {
                }
                Handler h = bridgeRefreshHandler;
                if (h != null) h.postDelayed(this, 1000L);
            }
        };
        bridgeRefreshHandler.postDelayed(r, 1000L);
    }

    private static String realItemFingerprint(RealItem item) {
        if (item == null) return "";
        String id = item.mNotiID == null ? "" : item.mNotiID;
        CharSequence primary = item.mPrimaryInfo;
        return id + "|" + (primary == null ? "" : primary.toString());
    }

    private void updateNowBarItems() {
        if (!fluidbarExperimentActive || fluidbarGxView == null) return;
        Context ctx = bridgeContext;
        if (ctx == null) ctx = resolveSystemUiContext();
        if (ctx == null) return;
        ArrayList<StatusBarNotification> snapshot;
        synchronized (bridgeNotifications) {
            snapshot = new ArrayList<>(bridgeNotifications.values());
        }
        Collections.sort(snapshot, (a, b) -> {
            int pa = bridgeItemPriority(a);
            int pb = bridgeItemPriority(b);
            if (pa != pb) return Integer.compare(pb, pa);
            return Long.compare(b.getPostTime(), a.getPostTime());
        });
        ArrayList<Object> candidates = new ArrayList<>();
        HashSet<String> consumed = new HashSet<>();
        Set<String> excludedPackages = NbarSettings.excludedPackages(ctx);
        if (NbarSettings.showLive(ctx)) {
            List<Object> chips;
            synchronized (liveChipLock) {
                chips = new ArrayList<>(liveChipSnapshot);
            }
            for (Object chip : chips) {
                if (candidates.size() >= FLUIDBAR_MAX_CANDIDATES) break;
                RealItem chipItem = buildRealItemFromChip(ctx, chip, excludedPackages);
                if (chipItem == null) continue;
                candidates.add(chipItem);
                String nk = strNoThrow(chip, "getNotificationKey");
                if (nk != null && !nk.isEmpty()) consumed.add(nk);
            }
        }
        for (StatusBarNotification sbn : snapshot) {
            if (candidates.size() >= FLUIDBAR_MAX_CANDIDATES) break;
            if (!isBridgeItemCandidate(sbn, excludedPackages)) continue;
            String key = sbn.getKey();
            if (key != null && consumed.contains(key)) continue;
            Object item = buildRealItem(ctx, sbn);
            if (item != null) {
                candidates.add(item);
                if (key != null) consumed.add(key);
            }
        }
        HashSet<String> activeFps = new HashSet<>();
        for (Object o : candidates) {
            if (o instanceof RealItem) activeFps.add(realItemFingerprint((RealItem) o));
        }
        synchronized (fluidbarItemsLock) {
            fluidbarDismissedFingerprints.retainAll(activeFps);
        }
        ArrayList<Object> visible = new ArrayList<>();
        synchronized (fluidbarItemsLock) {
            for (Object o : candidates) {
                if (!(o instanceof RealItem)) continue;
                if (fluidbarDismissedFingerprints.contains(realItemFingerprint((RealItem) o))) continue;
                visible.add(o);
            }
        }
        // Preserve the user's cyclic card order (the selected card stays first).
        List<String> orderIds;
        synchronized (fluidbarItemsLock) {
            orderIds = new ArrayList<>(fluidbarOrderIds);
        }
        if (!orderIds.isEmpty() && visible.size() > 1) {
            ArrayList<Object> ordered = new ArrayList<>();
            for (String id : orderIds) {
                for (int i = 0; i < visible.size(); i++) {
                    Object o = visible.get(i);
                    if (o instanceof RealItem && id.equals(((RealItem) o).mNotiID)) {
                        ordered.add(visible.remove(i));
                        break;
                    }
                }
            }
            ordered.addAll(visible);
            visible = ordered;
        }
        // Keep the selected card as the primary/expanded target while it exists.
        String primary = fluidbarPrimaryId == null ? "" : fluidbarPrimaryId;
        if (!primary.isEmpty()) {
            int found = -1;
            for (int i = 0; i < visible.size(); i++) {
                if (primary.equals(realItemId(visible.get(i)))) {
                    found = i;
                    break;
                }
            }
            if (found > 0) {
                Object p = visible.remove(found);
                visible.add(0, p);
            } else if (found < 0) {
                primary = "";
                fluidbarPrimaryId = "";
            }
        }
        if (visible.size() > FLUIDBAR_MAX_ITEMS) {
            visible = new ArrayList<>(visible.subList(0, FLUIDBAR_MAX_ITEMS));
        }
        if (visible.isEmpty()) {
            fluidbarPrimaryId = "";
            // Idle bar: only when there are no active Now Bar cards at all.
            if (NbarSettings.idleEnabled(ctx)) {
                String idle = NbarSettings.idleText(ctx);
                if (idle != null && idle.trim().length() > 0) {
                    visible.add(buildIdleItem(ctx, idle.trim()));
                }
            }
        } else if (primary.isEmpty()) {
            fluidbarPrimaryId = realItemId(visible.get(0));
        }
        ArrayList<Object> items = visible;
        ArrayList<String> finalOrder = new ArrayList<>();
        for (Object o : items) {
            String id = realItemId(o);
            if (!id.isEmpty()) finalOrder.add(id);
        }
        synchronized (fluidbarItemsLock) {
            fluidbarOrderIds = finalOrder;
        }
        String newSig = buildNowBarSignature(items);
        if (newSig.equals(bridgeNowBarSignature)) return;
        bridgeNowBarSignature = newSig;
        FakeItems.items = items;
        note("nowbar real items (" + items.size() + "): " + newSig
                + " primary=" + fluidbarPrimaryId);
        refreshFluidbarFakeItems();
    }

    private static String realItemId(Object o) {
        if (!(o instanceof RealItem)) return "";
        String id = ((RealItem) o).mNotiID;
        return id == null ? "" : id;
    }

    private static String buildNowBarSignature(List<Object> items) {
        StringBuilder sig = new StringBuilder();
        for (Object o : items) {
            if (!(o instanceof RealItem)) continue;
            RealItem ri = (RealItem) o;
            sig.append(ri.mNotiID).append('|').append(ri.mIsMediaOngoingData)
                    .append('|').append(ri.mPrimaryInfo).append('|')
                    .append(ri.mSecondaryInfo).append(';');
        }
        return sig.toString();
    }

    private void refreshFluidbarFakeItems() {
        try {
            Class<?> gx = fluidbarGxClass;
            if (gx != null) {
                Method s0 = gx.getDeclaredMethod("S0");
                s0.setAccessible(true);
                s0.invoke(null);
            }
        } catch (Throwable t) {
            note("nowbar refresh S0 failed: " + unwrap(t));
        }
    }

    private void promoteFluidbarItem(int index) {
        List<Object> items = FakeItems.items;
        if (items == null || items.isEmpty()) return;
        int size = items.size();
        index = ((index % size) + size) % size;
        ArrayList<Object> rotated = new ArrayList<>(size);
        for (int i = 0; i < size; i++) rotated.add(items.get((index + i) % size));
        FakeItems.items = rotated;
        String id = realItemId(rotated.get(0));
        if (!id.isEmpty()) fluidbarPrimaryId = id;
        ArrayList<String> order = new ArrayList<>();
        for (Object o : rotated) {
            String oid = realItemId(o);
            if (!oid.isEmpty()) order.add(oid);
        }
        synchronized (fluidbarItemsLock) {
            fluidbarOrderIds = order;
        }
        bridgeNowBarSignature = buildNowBarSignature(rotated);
        note("nowbar promoted: index=" + index + " primary=" + fluidbarPrimaryId
                + " order=" + order);
    }

    private void handleFluidbarCollapsedSwipe(int direction) {
        View gx = fluidbarGxView;
        List<Object> items = FakeItems.items;
        if (gx == null || items == null || items.size() < 2) return;
        int step = direction < 0 ? -1 : 1;
        int size = items.size();
        int next = ((step % size) + size) % size;
        if (next == 0) return;
        promoteFluidbarItem(next);
        ensureFluidbarGxReflection();
        try {
            if (fluidbarGxP1Field != null) fluidbarGxP1Field.setInt(gx, 0);
            if (fluidbarGxQ0Field != null) fluidbarGxQ0Field.setInt(gx, 0);
            if (fluidbarGxQ1Field != null) fluidbarGxQ1Field.setInt(gx, 0);
        } catch (Throwable ignored) {
        }
        refreshFluidbarFakeItems();
        try {
            gx.invalidate();
        } catch (Throwable ignored) {
        }
        note("fluidbar pill swipe: direction=" + step + " primary=" + fluidbarPrimaryId);
    }

    private void ensureFluidbarGxReflection() {
        if (fluidbarReflectionReady) return;
        Class<?> gxClass = fluidbarGxClass;
        if (gxClass == null) return;
        try {
            Field f = gxClass.getDeclaredField("R0");
            f.setAccessible(true);
            fluidbarGxR0Field = f;
            f = gxClass.getDeclaredField("Z0");
            f.setAccessible(true);
            fluidbarGxZ0Field = f;
            f = gxClass.getDeclaredField("l3");
            f.setAccessible(true);
            fluidbarGxL3Field = f;
            f = gxClass.getDeclaredField("b1");
            f.setAccessible(true);
            fluidbarGxB1Field = f;
            f = gxClass.getDeclaredField("h");
            f.setAccessible(true);
            fluidbarGxHField = f;
            f = gxClass.getDeclaredField("Y2");
            f.setAccessible(true);
            fluidbarGxY2Field = f;
            f = gxClass.getDeclaredField("V2");
            f.setAccessible(true);
            fluidbarGxV2Field = f;
            f = gxClass.getDeclaredField("W2");
            f.setAccessible(true);
            fluidbarGxW2Field = f;
            f = gxClass.getDeclaredField("X2");
            f.setAccessible(true);
            fluidbarGxX2Field = f;
            f = gxClass.getDeclaredField("p1");
            f.setAccessible(true);
            fluidbarGxP1Field = f;
            f = gxClass.getDeclaredField("q0");
            f.setAccessible(true);
            fluidbarGxQ0Field = f;
            f = gxClass.getDeclaredField("q1");
            f.setAccessible(true);
            fluidbarGxQ1Field = f;
            f = gxClass.getDeclaredField("p0");
            f.setAccessible(true);
            fluidbarGxP0Field = f;
            f = gxClass.getDeclaredField("o1");
            f.setAccessible(true);
            fluidbarGxO1Field = f;
            ClassLoader cl = gxClass.getClassLoader();
            Class<?> exClass = Class.forName("ex", false, cl);
            fluidbarExClass = exClass;
            f = exClass.getDeclaredField("f");
            f.setAccessible(true);
            fluidbarExFField = f;
            f = exClass.getDeclaredField("g");
            f.setAccessible(true);
            fluidbarExGField = f;
            Method m = gxClass.getDeclaredMethod("u0");
            m.setAccessible(true);
            fluidbarGxU0Method = m;
            m = gxClass.getDeclaredMethod("h");
            m.setAccessible(true);
            fluidbarGxHMethod = m;
            m = gxClass.getDeclaredMethod("t0", Object.class, int.class);
            m.setAccessible(true);
            fluidbarGxT0Method = m;
            Class<?> cxClass = Class.forName("cx", false, cl);
            m = gxClass.getDeclaredMethod("k1", cxClass, boolean.class);
            m.setAccessible(true);
            fluidbarGxK1Method = m;
            m = gxClass.getDeclaredMethod("I0");
            m.setAccessible(true);
            fluidbarGxI0Method = m;
            m = gxClass.getDeclaredMethod("C");
            m.setAccessible(true);
            fluidbarGxCMethod = m;
            m = gxClass.getDeclaredMethod("a");
            m.setAccessible(true);
            fluidbarGxAStaticMethod = m;
            Class<?> kkClass = fluidbarKkClass;
            if (kkClass != null) {
                m = kkClass.getDeclaredMethod("m");
                m.setAccessible(true);
                fluidbarKkMMethod = m;
            }
            fluidbarReflectionReady = true;
        } catch (Throwable t) {
            note("fluidbar gx reflection setup failed: " + unwrap(t));
        }
    }

    private static final long FLUIDBAR_MARQUEE_PRE_DELAY_MS = 2800L;
    private static final long FLUIDBAR_MARQUEE_HOLD_MS = 1800L;
    private static final long FLUIDBAR_MARQUEE_FADE_OUT_MS = 650L;
    private static final long FLUIDBAR_MARQUEE_RETURN_MS = 750L;

    private void startFluidbarMarqueeLoop() {
        if (fluidbarMarqueeLoopStarted) return;
        fluidbarMarqueeLoopStarted = true;
        Handler main = new Handler(Looper.getMainLooper());
        main.postDelayed(new Runnable() {
            @Override
            public void run() {
                long next = 100L;
                try {
                    next = fluidbarMarqueeTick();
                } catch (Throwable ignored) {
                }
                main.postDelayed(this, Math.max(8L, next));
            }
        }, 150L);
        note("fluidbar marquee loop started");
    }

    private static float marqueeInverseEase(float eased) {
        if (eased <= 0f) return 0f;
        if (eased >= 1f) return 1f;
        float lo = 0f;
        float hi = 1f;
        for (int i = 0; i < 24; i++) {
            float mid = (lo + hi) * 0.5f;
            float v = (3f - 2f * mid) * mid * mid;
            if (v < eased) lo = mid;
            else hi = mid;
        }
        return (lo + hi) * 0.5f;
    }

    /**
     * OneFluid fades the text edges with a DST_IN mask (Paint l3) built in P().
     * Lifting that mask's alpha via a ColorMatrixColorFilter removes the edge
     * fade smoothly; 0 = normal edge fade, 1 = fully clear text at the edges.
     */
    private void applyFluidbarMarqueeFade(View gx, float removed) {
        try {
            if (gx == null || fluidbarGxL3Field == null) return;
            float amount = Math.max(0f, Math.min(1f, removed));
            if (Math.abs(amount - fluidbarMarqueeFadeApplied) < 0.008f) return;
            Object paintObj = fluidbarGxL3Field.get(gx);
            if (!(paintObj instanceof Paint)) return;
            Paint paint = (Paint) paintObj;
            fluidbarMarqueeFadeApplied = amount;
            if (amount <= 0.002f) {
                paint.setColorFilter(null);
                return;
            }
            ColorMatrix cm = new ColorMatrix(new float[]{
                    1f, 0f, 0f, 0f, 0f,
                    0f, 1f, 0f, 0f, 0f,
                    0f, 0f, 1f, 0f, 0f,
                    0f, 0f, 0f, 1f - amount, amount * 255f
            });
            paint.setColorFilter(new ColorMatrixColorFilter(cm));
        } catch (Throwable t) {
            note("fluidbar marquee fade failed: " + unwrap(t));
        }
    }

    private long fluidbarMarqueeTick() {
        try {
            View gx = fluidbarGxView;
            if (gx == null || !gx.isAttachedToWindow() || fluidbarGxClass == null) return 120L;
            ensureFluidbarGxReflection();
            if (!fluidbarReflectionReady || fluidbarGxR0Field == null || fluidbarGxZ0Field == null
                    || fluidbarGxHField == null || fluidbarGxHMethod == null) return 120L;
            Object r0 = fluidbarGxR0Field.get(gx);
            if (r0 == null || fluidbarExFField == null || fluidbarExGField == null) {
                fluidbarMarqueePhase = -1;
                applyFluidbarMarqueeFade(gx, 0f);
                return 120L;
            }
            Object titleObj = fluidbarExFField.get(r0);
            String title = titleObj instanceof String ? (String) titleObj : null;
            if (title == null || title.length() == 0) {
                fluidbarMarqueePhase = -1;
                applyFluidbarMarqueeFade(gx, 0f);
                return 120L;
            }
            float density = fluidbarGxHField.getFloat(gx);
            if (density <= 0f) return 120L;
            float exSize = fluidbarExGField.getFloat(r0);
            Object v2 = fluidbarGxV2Field != null ? fluidbarGxV2Field.get(gx) : null;
            Object w2 = fluidbarGxW2Field != null ? fluidbarGxW2Field.get(gx) : null;
            float x2 = fluidbarGxX2Field != null ? fluidbarGxX2Field.getFloat(gx) : 0f;
            if (v2 != r0 || !title.equals(w2) || x2 != exSize) {
                if (fluidbarGxU0Method != null) fluidbarGxU0Method.invoke(gx);
            }
            if (fluidbarGxY2Field == null) return 120L;
            float textWidth = fluidbarGxY2Field.getFloat(gx);
            float avail = ((Number) fluidbarGxHMethod.invoke(gx)).floatValue();
            if (!(textWidth > avail + 1.0f)) {
                fluidbarMarqueePhase = -1;
                fluidbarMarqueeEx = null;
                applyFluidbarMarqueeFade(gx, 0f);
                return 150L;
            }
            float scale = 1.0f;
            if (fluidbarKkMMethod != null) {
                Object s = fluidbarKkMMethod.invoke(null);
                if (s instanceof Number && ((Number) s).floatValue() > 0.05f) {
                    scale = ((Number) s).floatValue();
                }
            }
            long duration = (long) ((((textWidth - avail) / (30.0f * density)) * 1000.0f) / scale);
            if (duration < 200L) duration = 200L;
            long now = SystemClock.uptimeMillis();
            boolean sameText = fluidbarMarqueeEx == r0
                    && title.equals(fluidbarMarqueeText)
                    && Math.abs(avail - fluidbarMarqueeAvail) < 1.0f
                    && Math.abs(duration - fluidbarMarqueeDuration) <= 1L
                    && fluidbarMarqueePhase >= 0;
            if (!sameText) {
                // New overflow title: wait longer before starting to scroll.
                fluidbarMarqueeEx = r0;
                fluidbarMarqueeText = title;
                fluidbarMarqueeAvail = avail;
                fluidbarMarqueeDuration = duration;
                fluidbarMarqueePhase = 0;
                fluidbarMarqueePhaseStart = now;
                fluidbarMarqueeEndZ0 = now + FLUIDBAR_MARQUEE_PRE_DELAY_MS;
                fluidbarGxZ0Field.setLong(gx, fluidbarMarqueeEndZ0);
                fluidbarMarqueeFadeApplied = -1f;
                applyFluidbarMarqueeFade(gx, 0f);
                gx.invalidate();
                return 50L;
            }
            if (fluidbarMarqueePhase == 0) {
                if (now < fluidbarMarqueeEndZ0) {
                    return Math.min(60L, Math.max(8L, fluidbarMarqueeEndZ0 - now));
                }
                fluidbarMarqueePhase = 1;
                fluidbarMarqueePhaseStart = now;
                fluidbarGxZ0Field.setLong(gx, fluidbarMarqueeEndZ0);
                gx.postInvalidateOnAnimation();
                return 16L;
            }
            if (fluidbarMarqueePhase == 1) {
                if (now < fluidbarMarqueeEndZ0 + fluidbarMarqueeDuration) {
                    gx.postInvalidateOnAnimation();
                    return 16L;
                }
                // Reached the end: hold (left fade stays, right fade is gone).
                fluidbarMarqueePhase = 2;
                fluidbarMarqueePhaseStart = now;
                gx.invalidate();
                return 16L;
            }
            if (fluidbarMarqueePhase == 2) {
                long elapsed = now - fluidbarMarqueePhaseStart;
                if (elapsed >= FLUIDBAR_MARQUEE_HOLD_MS) {
                    fluidbarMarqueePhase = 3;
                    fluidbarMarqueePhaseStart = now;
                    return 16L;
                }
                return Math.min(60L, Math.max(8L, FLUIDBAR_MARQUEE_HOLD_MS - elapsed));
            }
            // Phase 3: ease the offset back to the start instead of snapping.
            long elapsed = now - fluidbarMarqueePhaseStart;
            float t = Math.min(1f, Math.max(0f,
                    elapsed / (float) FLUIDBAR_MARQUEE_RETURN_MS));
            float smooth = t * t * (3f - 2f * t);
            float desiredProgress = 1f - smooth;
            float raw = marqueeInverseEase(desiredProgress);
            fluidbarGxZ0Field.setLong(gx,
                    now - Math.round(raw * fluidbarMarqueeDuration));
            if (elapsed >= FLUIDBAR_MARQUEE_RETURN_MS) {
                fluidbarMarqueePhase = 0;
                fluidbarMarqueePhaseStart = now;
                fluidbarMarqueeEndZ0 = now + FLUIDBAR_MARQUEE_PRE_DELAY_MS;
                fluidbarGxZ0Field.setLong(gx, fluidbarMarqueeEndZ0);
                applyFluidbarMarqueeFade(gx, 0f);
                gx.invalidate();
                return 60L;
            }
            gx.postInvalidateOnAnimation();
            return 16L;
        } catch (Throwable t) {
            note("fluidbar marquee tick failed: " + unwrap(t));
        }
        return 100L;
    }

    private void showFluidbarExpandedIndex(int index) {
        View gx = fluidbarGxView;
        if (gx == null || fluidbarGxClass == null) return;
        ensureFluidbarGxReflection();
        if (!fluidbarReflectionReady || fluidbarGxT0Method == null
                || fluidbarGxK1Method == null) return;
        List<Object> items = FakeItems.items;
        if (items == null || items.isEmpty()) return;
        if (index < 0) index = 0;
        if (index >= items.size()) index = items.size() - 1;
        try {
            int old = fluidbarGxP1Field != null ? fluidbarGxP1Field.getInt(gx) : 0;
            if (fluidbarGxQ0Field != null) fluidbarGxQ0Field.setInt(gx, old);
            if (fluidbarGxP0Field != null) {
                fluidbarGxP0Field.setLong(gx, SystemClock.uptimeMillis());
            }
            if (fluidbarGxQ1Field != null) fluidbarGxQ1Field.setInt(gx, 0);
            if (fluidbarGxP1Field != null) fluidbarGxP1Field.setInt(gx, index);
            Object cx = fluidbarGxT0Method.invoke(gx, items.get(index), items.size());
            fluidbarGxK1Method.invoke(gx, cx, Boolean.FALSE);
            if (fluidbarGxI0Method != null) fluidbarGxI0Method.invoke(gx);
            gx.postInvalidateOnAnimation();
        } catch (Throwable t) {
            note("fluidbar show index failed: " + unwrap(t));
        }
    }

    private void handleFluidbarVerticalSwipe(int dyDirection) {
        View gx = fluidbarGxView;
        if (gx == null) return;
        ensureFluidbarGxReflection();
        List<Object> items = FakeItems.items;
        if (items == null || items.isEmpty()) return;
        int size = items.size();
        int cur = 0;
        if (fluidbarGxP1Field != null) {
            try {
                cur = fluidbarGxP1Field.getInt(gx);
            } catch (Throwable ignored) {
            }
        }
        if (cur < 0 || cur >= size) cur = 0;
        if (size < 2) return;
        int step = dyDirection < 0 ? 1 : -1;
        int next = ((cur + step) % size + size) % size;
        note("fluidbar swipe stack: dir=" + (step > 0 ? "up/next" : "down/prev")
                + " index=" + cur + "->" + next + " size=" + size + " (promote)");
        // Rotate the list so the selected card becomes index 0 / primary; this
        // is what the collapsed pill and the next expansion will show.
        promoteFluidbarItem(next);
        showFluidbarExpandedIndex(0);
    }

    private void dismissFluidbarCurrent(boolean expanded) {
        View gx = fluidbarGxView;
        if (gx == null) return;
        ensureFluidbarGxReflection();
        List<Object> items = FakeItems.items;
        if (items == null || items.isEmpty()) return;
        int index = 0;
        if (expanded && fluidbarGxP1Field != null) {
            try {
                index = fluidbarGxP1Field.getInt(gx);
            } catch (Throwable ignored) {
            }
        }
        if (index < 0 || index >= items.size()) index = 0;
        Object obj = items.get(index);
        if (!(obj instanceof RealItem)) return;
        RealItem target = (RealItem) obj;
        String fp = realItemFingerprint(target);
        synchronized (fluidbarItemsLock) {
            fluidbarDismissedFingerprints.add(fp);
        }
        boolean wasPrimary = target.mNotiID != null && target.mNotiID.equals(fluidbarPrimaryId);
        if (wasPrimary) fluidbarPrimaryId = "";
        note("fluidbar swipe dismiss: index=" + index + " expanded=" + expanded
                + " wasPrimary=" + wasPrimary + " fingerprint=" + fp);
        updateNowBarItems();
        items = FakeItems.items;
        if (expanded) {
            if (items == null || items.isEmpty()) {
                if (fluidbarGxCMethod != null) {
                    try {
                        fluidbarGxCMethod.invoke(gx);
                    } catch (Throwable t) {
                        note("fluidbar collapse after dismiss failed: " + unwrap(t));
                    }
                }
            } else {
                int nextIndex = Math.min(index, items.size() - 1);
                showFluidbarExpandedIndex(nextIndex);
            }
        } else if (items == null || items.isEmpty()) {
            try {
                gx.invalidate();
            } catch (Throwable ignored) {
            }
        }
    }

    private boolean isPromotedOngoingNotification(Notification n) {
        if (n == null) return false;
        try {
            Object r = n.getClass().getMethod("isRequestPromotedOngoing").invoke(n);
            if (Boolean.TRUE.equals(r)) return true;
        } catch (Throwable ignored) {
        }
        try {
            if (n.extras != null && n.extras.getBoolean("android.requestPromotedOngoing", false)) {
                return true;
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    /** Higher value wins when choosing which live items fill the Now Bar. */
    private int bridgeItemPriority(StatusBarNotification sbn) {
        if (sbn == null) return -1;
        Notification n = sbn.getNotification();
        if (n == null) return -1;
        if (isPromotedOngoingNotification(n)) return 40;
        if (extractMetricInfo(n) != null) return 38;
        boolean media = n.extras != null && n.extras.getParcelable("android.mediaSession") != null;
        if (media) return 30;
        boolean progress = false;
        boolean chronometer = false;
        try {
            if (n.extras != null) {
                int max = n.extras.getInt(Notification.EXTRA_PROGRESS_MAX, 0);
                int cur = n.extras.getInt(Notification.EXTRA_PROGRESS, 0);
                progress = max > 0 && cur >= 0;
                chronometer = n.extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER, false)
                        || n.extras.getBoolean("android.usesChronometer", false)
                        || n.extras.containsKey("android.chronometer");
            }
        } catch (Throwable ignored) {
        }
        if (progress || chronometer) return 25;
        String cat = n.category;
        boolean liveCat = "call".equals(cat) || "alarm".equals(cat)
                || "transport".equals(cat) || "navigation".equals(cat)
                || "progress".equals(cat);
        if (liveCat) return 20;
        return 10;
    }

    private boolean isBridgeItemCandidate(StatusBarNotification sbn, Set<String> excludedPackages) {
        if (sbn == null) return false;
        Notification n = sbn.getNotification();
        if (n == null) return false;
        String pkg = sbn.getPackageName();
        if (pkg == null) return false;
        if ("android".equals(pkg) || "com.android.systemui".equals(pkg)
                || BRIDGE_PKG.equals(pkg) || "org.matrix.vector".equals(pkg)) {
            return false;
        }
        if (isExcludedPackage(excludedPackages, pkg)) return false;
        boolean isCall = "call".equals(n.category) || n.fullScreenIntent != null;
        if ((n.flags & Notification.FLAG_GROUP_SUMMARY) != 0 && !isCall) return false;
        CharSequence title = n.extras != null ? n.extras.getCharSequence(Notification.EXTRA_TITLE) : null;
        CharSequence text = n.extras != null ? n.extras.getCharSequence(Notification.EXTRA_TEXT) : null;
        if (title == null) title = n.tickerText;
        // Now Bar shows media, promoted live activities, progress/timer and
        // ongoing/foreground items — never ordinary notifications. The two
        // settings toggles gate media vs live/progress/ongoing independently.
        boolean media = n.extras != null && n.extras.getParcelable("android.mediaSession") != null;
        boolean promoted = isPromotedOngoingNotification(n);
        MetricInfo metric = extractMetricInfo(n);
        boolean ongoing = (n.flags & Notification.FLAG_ONGOING_EVENT) != 0
                || (n.flags & Notification.FLAG_FOREGROUND_SERVICE) != 0;
        boolean progress = false;
        boolean chronometer = false;
        try {
            if (n.extras != null) {
                int max = n.extras.getInt(Notification.EXTRA_PROGRESS_MAX, 0);
                int cur = n.extras.getInt(Notification.EXTRA_PROGRESS, 0);
                progress = max > 0 && cur >= 0;
                chronometer = n.extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER, false)
                        || n.extras.getBoolean("android.usesChronometer", false)
                        || n.extras.containsKey("android.chronometer");
            }
        } catch (Throwable ignored) {
        }
        if (title == null && text == null && !promoted && metric == null && !chronometer
                && !isCall) {
            return false;
        }
        String cat = n.category;
        boolean liveCat = isCall || "alarm".equals(cat)
                || "transport".equals(cat) || "navigation".equals(cat)
                || "progress".equals(cat);
        Context ctx = bridgeContext;
        if (ctx == null) ctx = resolveSystemUiContext();
        if (media) return ctx == null || NbarSettings.showMedia(ctx);
        // Silent (LOW/MIN importance) notifications are hidden unless they are
        // progress-bar notifications or calls. Activity chips are built separately
        // above and are never subject to this filter.
        if (!isCall && isSilentNotification(sbn) && !progress && !"progress".equals(cat)) return false;
        boolean liveItem = promoted || metric != null || progress || chronometer || liveCat || ongoing;
        if (!liveItem) return false;
        return ctx == null || NbarSettings.showLive(ctx);
    }

    private static boolean isExcludedPackage(Set<String> excluded, String pkg) {
        if (excluded == null || excluded.isEmpty() || pkg == null || pkg.isEmpty()) return false;
        if (excluded.contains(pkg)) return true;
        for (String e : excluded) {
            if (e.equalsIgnoreCase(pkg)) return true;
        }
        return false;
    }

    private Object buildRealItem(Context ctx, StatusBarNotification sbn) {
        try {
            Notification n = sbn.getNotification();
            CharSequence title = null;
            CharSequence text = null;
            if (n.extras != null) {
                title = n.extras.getCharSequence(Notification.EXTRA_TITLE);
                text = n.extras.getCharSequence(Notification.EXTRA_TEXT);
                if (text == null) text = n.extras.getCharSequence(Notification.EXTRA_BIG_TEXT);
            }
            MetricInfo metric = extractMetricInfo(n);
            if (metric != null && metric.label != null && metric.label.trim().length() > 0) {
                title = metric.label;
            }
            if (text == null && metric != null) text = formatMetricText(metric);
            if (text == null) text = notificationChronometerText(n);
            if (title == null) title = n.tickerText;
            if (title == null) title = appLabelOrNull(ctx, sbn.getPackageName());
            boolean media = n.extras != null && n.extras.getParcelable("android.mediaSession") != null;
            if (text == null && n.extras != null) {
                int max = n.extras.getInt(Notification.EXTRA_PROGRESS_MAX, 0);
                int cur = n.extras.getInt(Notification.EXTRA_PROGRESS, 0);
                if (max > 0 && cur >= 0) {
                    text = Math.round(100f * cur / max) + "%";
                }
            }
            if (title == null || title.length() == 0) title = "Live activity";
            RealItem item = new RealItem();
            item.mNotiID = sbn.getKey();
            item.mIsMediaOngoingData = media;
            item.mPrimaryInfo = title;
            item.mSecondaryInfo = text;
            item.mUserId = sbn.getUserId();
            item.mPendingIntent = n.contentIntent;
            item.mNotificationEntry = new RealItem.Entry(sbn);
            Icon icon = resolveNotificationIcon(ctx, sbn);
            item.mChipIcon = icon;
            item.mNowbarIcon = icon;
            item.mCardIcon = icon;
            item.mAppIcon = icon;
            if (!media) {
                ArrayList<NowBarAction> actions = new ArrayList<>();
                if (NbarSettings.liveActions(ctx)) appendNotificationActions(actions, n);
                item.mOngoingOAExpandView = buildNowBarExpanded(title, text, actions);
            }
            return item;
        } catch (Throwable t) {
            note("buildRealItem failed: " + unwrap(t));
            return null;
        }
    }

    private RealItem buildIdleItem(Context ctx, String text) {
        RealItem item = new RealItem();
        item.mNotiID = NBAR_IDLE_ID;
        item.mIsMediaOngoingData = false;
        item.mPrimaryInfo = text;
        item.mSecondaryInfo = "";
        item.mUserId = 0;
        item.mPendingIntent = null;
        try {
            item.mOngoingOAExpandView = buildNowBarExpanded(text, null, null);
        } catch (Throwable ignored) {
        }
        return item;
    }

    private RealItem buildRealItemFromChip(Context ctx, Object chip, Set<String> excludedPackages) {
        try {
            if (chip == null) return null;
            String key = strNoThrow(chip, "getKey");
            String notifKey = strNoThrow(chip, "getNotificationKey");
            String managingPkg = strNoThrow(chip, "getManagingPackageName");
            boolean screenShare = boolNoThrow(chip, "isScreenShareNotification", "getIsScreenShareNotification");
            StatusBarNotification sbn = null;
            if (notifKey != null && !notifKey.isEmpty()) {
                synchronized (bridgeNotifications) {
                    sbn = bridgeNotifications.get(notifKey);
                }
            }
            if (isExcludedPackage(excludedPackages, managingPkg)
                    || (sbn != null && isExcludedPackage(excludedPackages, sbn.getPackageName()))
                    || isExcludedPackage(excludedPackages, packageFromNotificationKey(notifKey))) {
                return null;
            }
            Object content = objNoThrow(chip, "getContent");
            Object chipIcon = objNoThrow(chip, "getIcon");
            boolean isCall = key != null && key.startsWith("callChip-");
            CharSequence title = sbn != null ? notificationPrimaryTitle(sbn.getNotification()) : null;
            if ((title == null || title.length() == 0) && isCall) title = "Ongoing call";
            if (title == null || title.length() == 0) {
                if ("ScreenRecord".equals(key)) title = "Screen recording";
                else if ("ShareToApp".equals(key)) title = "Sharing screen";
                else if ("CastToOtherDevice".equals(key)) title = "Casting";
                else if (screenShare) title = "Sharing screen";
                else if (managingPkg != null) title = appLabelOrNull(ctx, managingPkg);
            }
            if ((title == null || title.length() == 0) && sbn != null) {
                title = appLabelOrNull(ctx, sbn.getPackageName());
            }
            if ((title == null || title.length() == 0)) title = chipContentDescription(ctx, chipIcon);
            if (title == null || title.length() == 0) {
                if (notifKey != null) title = appLabelOrNull(ctx, packageFromNotificationKey(notifKey));
            }
            if (title == null || title.length() == 0) title = "Live activity";
            CharSequence secondary = chipContentText(content);
            Icon icon = resolveChipIcon(ctx, chip, chipIcon, sbn, notifKey, managingPkg);
            String id = key != null && !key.isEmpty() ? key
                    : (notifKey != null && !notifKey.isEmpty() ? notifKey : "live");
            Object clickBehavior = objNoThrow(chip, "getClickBehavior");
            if (clickBehavior != null) {
                synchronized (liveClickLock) {
                    liveClickBehaviors.put(id, clickBehavior);
                }
            }
            ArrayList<NowBarAction> actions = new ArrayList<>();
            if (NbarSettings.liveActions(ctx)) {
                if (sbn != null) appendNotificationActions(actions, sbn.getNotification());
                String clickClassName = clickBehavior != null ? clickBehavior.getClass().getName() : "";
                if (actions.isEmpty() && clickClassName.endsWith("$ExpandAction")) {
                    PendingIntent stopIntent = createLiveChipPendingIntent(ctx, id);
                    if (stopIntent != null) {
                        String stopLabel = "ScreenRecord".equals(key) ? "Stop recording"
                                : "ShareToApp".equals(key) ? "Stop sharing"
                                : "CastToOtherDevice".equals(key) ? "Stop casting"
                                : "Stop";
                        actions.add(new NowBarAction(stopLabel, stopIntent));
                    }
                }
            }
            RealItem item = new RealItem();
            if (clickBehavior != null) {
                item.mPendingIntent = createLiveChipPendingIntent(ctx, id);
            }
            if (item.mPendingIntent == null && sbn != null) {
                try {
                    item.mPendingIntent = sbn.getNotification().contentIntent;
                } catch (Throwable ignored) {
                }
            }
            item.mNotiID = id;
            item.mIsMediaOngoingData = false;
            item.mPrimaryInfo = title;
            item.mSecondaryInfo = secondary;
            item.mUserId = sbn != null ? sbn.getUserId() : 0;
            if (sbn != null) {
                item.mNotificationEntry = new RealItem.Entry(sbn);
            }
            item.mChipIcon = icon;
            item.mNowbarIcon = icon;
            item.mCardIcon = icon;
            item.mAppIcon = icon;
            item.mOngoingOAExpandView = buildNowBarExpanded(title, secondary, actions);
            return item;
        } catch (Throwable t) {
            note("buildRealItemFromChip failed: " + unwrap(t));
            return null;
        }
    }

    private static final class MetricInfo {
        String label;
        boolean hasZeroElapsed;
        long zeroElapsedRealtime;
        boolean hasZeroTime;
        long zeroTimeMillis;
        boolean countdown;
        int format = 2;
    }

    private MetricInfo extractMetricInfo(Notification n) {
        if (n == null || n.extras == null) return null;
        try {
            Object raw = n.extras.get("android.metrics");
            if (raw == null) return null;
            Bundle entry = firstMetricBundle(raw);
            if (entry == null) return null;
            MetricInfo info = new MetricInfo();
            try {
                info.label = entry.getString("label");
            } catch (Throwable ignored) {
            }
            Object valueObj = null;
            try {
                valueObj = entry.get("value");
            } catch (Throwable ignored) {
            }
            if (!(valueObj instanceof Bundle)) {
                return info.label != null && !info.label.isEmpty() ? info : null;
            }
            Bundle value = (Bundle) valueObj;
            Number zeroElapsed = bundleNumber(value, "zeroElapsedRealtime");
            if (zeroElapsed != null) {
                info.hasZeroElapsed = true;
                info.zeroElapsedRealtime = zeroElapsed.longValue();
            } else {
                Number zeroTime = bundleNumber(value, "zeroTime");
                if (zeroTime != null) {
                    info.hasZeroTime = true;
                    info.zeroTimeMillis = zeroTime.longValue();
                }
            }
            Boolean countDown = bundleBoolean(value, "countDown");
            if (countDown == null) countDown = bundleBoolean(value, "timer");
            if (countDown != null) info.countdown = countDown.booleanValue();
            Number format = bundleNumber(value, "format");
            if (format != null) info.format = format.intValue();
            return info;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private Bundle firstMetricBundle(Object raw) {
        if (raw instanceof Bundle) return (Bundle) raw;
        if (raw instanceof List) {
            for (Object o : (List<?>) raw) {
                Bundle b = firstMetricBundle(o);
                if (b != null) return b;
            }
            return null;
        }
        if (raw instanceof Object[]) {
            for (Object o : (Object[]) raw) {
                Bundle b = firstMetricBundle(o);
                if (b != null) return b;
            }
        }
        return null;
    }

    private Number bundleNumber(Bundle b, String key) {
        if (b == null) return null;
        try {
            Object o = b.get(key);
            if (o instanceof Number) return (Number) o;
            if (o instanceof CharSequence) {
                String s = o.toString();
                try {
                    return Long.valueOf(Long.parseLong(s));
                } catch (Throwable ignored) {
                    return Double.valueOf(Double.parseDouble(s));
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private Boolean bundleBoolean(Bundle b, String key) {
        if (b == null) return null;
        try {
            Object o = b.get(key);
            if (o instanceof Boolean) return (Boolean) o;
            if (o instanceof Number) return Boolean.valueOf(((Number) o).intValue() != 0);
            if (o instanceof CharSequence) return Boolean.valueOf(Boolean.parseBoolean(o.toString()));
        } catch (Throwable ignored) {
        }
        return null;
    }

    private String formatMetricText(MetricInfo m) {
        if (m == null) return null;
        long diff;
        if (m.hasZeroElapsed) {
            long now = SystemClock.elapsedRealtime();
            diff = m.countdown ? m.zeroElapsedRealtime - now : now - m.zeroElapsedRealtime;
        } else if (m.hasZeroTime) {
            long now = System.currentTimeMillis();
            diff = m.countdown ? m.zeroTimeMillis - now : now - m.zeroTimeMillis;
        } else {
            return null;
        }
        return formatChronometer(diff, m.countdown, m.format == 1 ? "ADAPTIVE" : "CHRONOMETER");
    }

    private String notificationChronometerText(Notification n) {
        if (n == null || n.extras == null) return null;
        try {
            boolean show = n.extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER, false)
                    || n.extras.getBoolean("android.usesChronometer", false)
                    || n.extras.containsKey("android.chronometer");
            if (!show) return null;
            boolean countdown = n.extras.getBoolean("android.chronometerCountDown", false);
            long now = System.currentTimeMillis();
            long base = n.when;
            long diff = countdown ? base - now : now - base;
            return formatChronometer(diff, countdown, "CHRONOMETER");
        } catch (Throwable ignored) {
            return null;
        }
    }

    private String formatChronometer(long diffMillis, boolean countdown, String formatName) {
        if (diffMillis < 0) return null;
        long seconds;
        if (countdown) {
            float adjusted = (diffMillis - 499L) / 1000.0f;
            seconds = Math.round(adjusted);
        } else {
            seconds = Math.round(diffMillis / 1000.0f);
        }
        if (seconds < 0) seconds = 0;
        if ("ADAPTIVE".equals(formatName)) {
            String adapted = formatAdaptiveSeconds(seconds);
            if (adapted != null) return adapted;
        }
        return DateUtils.formatElapsedTime(seconds);
    }

    private String formatAdaptiveSeconds(long seconds) {
        try {
            Class<?> durationCls = Class.forName("java.time.Duration");
            Method ofSeconds = durationCls.getMethod("ofSeconds", long.class);
            Object duration = ofSeconds.invoke(null, seconds);
            Class<?> adaptiveCls = Class.forName("android.widget.ChronometerAdaptiveFormat");
            Method format = adaptiveCls.getMethod("format", durationCls);
            Object formatted = format.invoke(null, duration);
            if (formatted != null) return String.valueOf(formatted);
        } catch (Throwable ignored) {
        }
        if (seconds < 60) return seconds + "s";
        long minutes = seconds / 60;
        if (minutes < 60) return minutes + "m";
        long hours = minutes / 60;
        if (hours < 24) return hours + "h " + (minutes % 60) + "m";
        return (hours / 24) + "d";
    }

    private String chipContentText(Object content) {
        if (content == null) return null;
        try {
            String cn = content.getClass().getName();
            if (cn.endsWith("$Timer")) {
                Object chronometer = objNoThrow(content, "getValue");
                Object fmt = objNoThrow(content, "getFormat");
                String fmtName = fmt instanceof Enum ? ((Enum<?>) fmt).name() : String.valueOf(fmt);
                if (chronometer != null) {
                    String ccn = chronometer.getClass().getName();
                    if (ccn.endsWith("$Running")) {
                        Object eventTime = objNoThrow(chronometer, "getEventTime");
                        boolean countdown = boolNoThrow(chronometer, "isCountdown", "getIsCountdown");
                        long targetElapsed = eventTimeToElapsed(eventTime);
                        if (targetElapsed != Long.MIN_VALUE) {
                            long now = SystemClock.elapsedRealtime();
                            long diff = countdown ? targetElapsed - now : now - targetElapsed;
                            return formatChronometer(diff, countdown, fmtName);
                        }
                    } else if (ccn.endsWith("$Paused")) {
                        Object duration = objNoThrow(chronometer, "getAtDuration");
                        long secs = durationSeconds(duration);
                        if (secs >= 0) return DateUtils.formatElapsedTime(secs);
                    }
                }
            } else if (cn.endsWith("$Countdown")) {
                Object secs = objNoThrow(content, "getSecondsUntilStarted");
                if (secs instanceof Number) return "Starting in " + ((Number) secs).longValue() + "s";
            } else if (cn.endsWith("$ShortTimeDelta")) {
                Object time = objNoThrow(content, "getTime");
                if (time instanceof Number) return formatShortTimeDelta(((Number) time).longValue());
            } else if (cn.endsWith("$Text")) {
                Object text = objNoThrow(content, "getText");
                return text != null ? String.valueOf(text) : null;
            } else if (cn.endsWith("$TextVariants")) {
                Object variants = objNoThrow(content, "getTextVariants");
                if (variants instanceof List) {
                    for (Object v : (List<?>) variants) {
                        if (v != null && String.valueOf(v).length() > 0) return String.valueOf(v);
                    }
                }
            }
        } catch (Throwable t) {
            note("chipContentText failed: " + unwrap(t));
        }
        return null;
    }

    private long eventTimeToElapsed(Object eventTime) {
        if (eventTime == null) return Long.MIN_VALUE;
        try {
            String cn = eventTime.getClass().getName();
            if (cn.endsWith("$ElapsedRealtime")) {
                Object v = objNoThrow(eventTime, "getElapsedRealtime");
                if (v instanceof Number) return ((Number) v).longValue();
            }
            if (cn.endsWith("$ClockTime")) {
                Object instant = objNoThrow(eventTime, "getInstant");
                if (instant != null) {
                    Object ms = objNoThrow(instant, "toEpochMilli");
                    if (ms instanceof Number) {
                        return SystemClock.elapsedRealtime()
                                + (((Number) ms).longValue() - System.currentTimeMillis());
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return Long.MIN_VALUE;
    }

    private long durationSeconds(Object duration) {
        if (duration == null) return -1;
        try {
            Object secs = objNoThrow(duration, "getSeconds");
            if (secs instanceof Number) return ((Number) secs).longValue();
            Object ms = objNoThrow(duration, "toMillis");
            if (ms instanceof Number) return ((Number) ms).longValue() / 1000L;
        } catch (Throwable ignored) {
        }
        return -1;
    }

    private String formatShortTimeDelta(long timeMillis) {
        long delta = timeMillis - System.currentTimeMillis();
        if (delta < -60000L) return null;
        if (delta <= 60000L) return "now";
        long minutes = delta / 60000L;
        if (minutes < 60L) return "in " + minutes + " min";
        long hours = minutes / 60L;
        if (hours < 24L) return "in " + hours + " hr";
        return null;
    }

    private String notificationPrimaryTitle(Notification n) {
        if (n == null) return null;
        MetricInfo metric = extractMetricInfo(n);
        if (metric != null && metric.label != null && metric.label.trim().length() > 0) {
            return metric.label;
        }
        CharSequence title = null;
        try {
            if (n.extras != null) title = n.extras.getCharSequence(Notification.EXTRA_TITLE);
        } catch (Throwable ignored) {
        }
        if ((title == null || title.length() == 0)) title = n.tickerText;
        return title != null && title.length() > 0 ? String.valueOf(title) : null;
    }

    private String appLabelOrNull(Context ctx, String pkg) {
        if (ctx == null || pkg == null || pkg.isEmpty()) return null;
        try {
            return String.valueOf(ctx.getPackageManager().getApplicationLabel(
                    ctx.getPackageManager().getApplicationInfo(pkg, 0)));
        } catch (Throwable ignored) {
            return null;
        }
    }

    private String packageFromNotificationKey(String key) {
        if (key == null) return null;
        String[] parts = key.split("\\|");
        return parts.length > 1 ? parts[1] : null;
    }

    private String chipContentDescription(Context ctx, Object chipIcon) {
        if (chipIcon == null) return null;
        try {
            Object impl = chipIcon;
            if (chipIcon.getClass().getName().endsWith("$SingleColorIcon")) {
                impl = objNoThrow(chipIcon, "getImpl");
            }
            if (impl == null) return null;
            Object cd = objNoThrow(impl, "getContentDescription");
            if (cd == null) return null;
            String ccn = cd.getClass().getName();
            if (ccn.endsWith("ContentDescription$Loaded")) {
                Object desc = objNoThrow(cd, "getDescription");
                return desc != null ? String.valueOf(desc) : null;
            }
            if (ccn.endsWith("ContentDescription$Resource") && ctx != null) {
                Object res = objNoThrow(cd, "getRes");
                if (res instanceof Number) {
                    try {
                        return ctx.getString(((Number) res).intValue());
                    } catch (Throwable ignored) {
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private Icon resolveNotificationIcon(Context ctx, StatusBarNotification sbn) {
        if (sbn == null) return null;
        Icon icon = null;
        try {
            icon = sbn.getNotification().getSmallIcon();
        } catch (Throwable ignored) {
        }
        if (icon == null) icon = appIconForPackage(ctx, sbn.getPackageName());
        return icon;
    }

    private Icon appIconForPackage(Context ctx, String pkg) {
        if (ctx == null || pkg == null || pkg.isEmpty()) return null;
        try {
            int iconRes = ctx.getPackageManager().getApplicationInfo(pkg, 0).icon;
            if (iconRes != 0) return Icon.createWithResource(pkg, iconRes);
        } catch (Throwable ignored) {
        }
        return null;
    }

    private Icon resolveChipIcon(Context ctx, Object chip, Object chipIcon,
                                 StatusBarNotification sbn, String notifKey, String managingPkg) {
        Icon cached = null;
        if (chip != null) {
            Object c = liveChipIconCache.get(chip);
            if (c instanceof Icon) cached = (Icon) c;
        }
        if (cached != null) return cached;
        Icon result = null;
        try {
            String icn = chipIcon != null ? chipIcon.getClass().getName() : "";
            if (chipIcon != null && icn.endsWith("$SingleColorIcon")) {
                Object impl = objNoThrow(chipIcon, "getImpl");
                result = convertSystemUiIcon(ctx, impl);
            } else if (chipIcon != null && icn.endsWith("$StatusBarNotificationIcon")) {
                Object nk = objNoThrow(chipIcon, "getNotificationKey");
                StatusBarNotification iconSbn = sbn;
                if (iconSbn == null && nk != null) {
                    if (ctx != null) iconSbn = resolveSbnByKey(String.valueOf(nk));
                }
                if (iconSbn != null) result = resolveNotificationIcon(ctx, iconSbn);
                if (result == null && managingPkg != null) result = appIconForPackage(ctx, managingPkg);
            }
            if (result == null && sbn != null) result = resolveNotificationIcon(ctx, sbn);
            if (result == null && managingPkg != null) result = appIconForPackage(ctx, managingPkg);
            if (result == null && notifKey != null) {
                result = appIconForPackage(ctx, packageFromNotificationKey(notifKey));
            }
        } catch (Throwable t) {
            note("resolveChipIcon failed: " + unwrap(t));
        }
        if (result != null && chip != null) {
            synchronized (liveChipIconCache) {
                if (liveChipIconCache.size() > 64) liveChipIconCache.clear();
                liveChipIconCache.put(chip, result);
            }
        }
        return result;
    }

    private StatusBarNotification resolveSbnByKey(String key) {
        if (key == null) return null;
        synchronized (bridgeNotifications) {
            return bridgeNotifications.get(key);
        }
    }

    private PendingIntent createLiveChipPendingIntent(Context ctx, String id) {
        if (ctx == null || id == null) return null;
        ensureLiveClickReceiver(ctx);
        try {
            Intent intent = new Intent(LIVE_CLICK_ACTION);
            intent.setPackage(ctx.getPackageName());
            intent.putExtra("item", id);
            int flags = PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE;
            return PendingIntent.getBroadcast(ctx, id.hashCode(), intent, flags);
        } catch (Throwable t) {
            note("live chip pending intent failed: " + unwrap(t));
            return null;
        }
    }

    private void ensureLiveClickReceiver(Context ctx) {
        if (ctx == null || liveClickReceiverRegistered) return;
        synchronized (NbarModule.class) {
            if (liveClickReceiverRegistered) return;
            try {
                BroadcastReceiver receiver = new BroadcastReceiver() {
                    @Override
                    public void onReceive(Context context, Intent intent) {
                        if (intent == null) return;
                        if (!LIVE_CLICK_ACTION.equals(intent.getAction())) return;
                        handleLiveChipClick(context != null ? context : bridgeContext,
                                intent.getStringExtra("item"));
                    }
                };
                IntentFilter filter = new IntentFilter(LIVE_CLICK_ACTION);
                ctx.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED);
                liveClickReceiverRegistered = true;
                note("live chip click receiver registered");
            } catch (Throwable t) {
                note("live chip click receiver failed: " + unwrap(t));
            }
        }
    }

    private void handleLiveChipClick(Context ctx, String id) {
        if (id == null) return;
        Object clickBehavior;
        synchronized (liveClickLock) {
            clickBehavior = liveClickBehaviors.get(id);
        }
        if (clickBehavior == null) {
            note("live chip click: no behavior for " + id);
            return;
        }
        String cn = clickBehavior.getClass().getName();
        try {
            if (cn.endsWith("$ShowHeadsUpNotification") || cn.endsWith("$HideHeadsUpNotification")) {
                Object onClick = objNoThrow(clickBehavior, "getOnClick");
                if (onClick == null) {
                    note("live chip click: null onClick for " + id);
                    return;
                }
                Method invoke = findInvoke(onClick, false);
                invoke.invoke(onClick);
                note("live chip click: " + id + " -> heads-up "
                        + (cn.endsWith("$HideHeadsUpNotification") ? "hide" : "show"));
            } else if (cn.endsWith("$ExpandAction")) {
                Object onClick = objNoThrow(clickBehavior, "getOnClick");
                if (onClick == null) {
                    note("live chip click: null onClick for " + id);
                    return;
                }
                Object expandable = makeLiveClickExpandable();
                if (expandable == null) {
                    note("live chip click: expandable unavailable for " + id);
                    return;
                }
                Method invoke = findInvoke(onClick, true);
                invoke.invoke(onClick, expandable);
                note("live chip click: " + id + " -> native dialog");
            } else {
                note("live chip click: no action (" + cn + ") for " + id);
            }
        } catch (Throwable t) {
            note("live chip click failed for " + id + ": " + unwrap(t));
        }
    }

    private static Method findInvoke(Object fn, boolean oneArg) throws NoSuchMethodException {
        Class<?> c = fn.getClass();
        while (c != null) {
            try {
                Method m = oneArg ? c.getDeclaredMethod("invoke", Object.class)
                        : c.getDeclaredMethod("invoke");
                m.setAccessible(true);
                return m;
            } catch (NoSuchMethodException ignored) {
            }
            for (Method m : c.getDeclaredMethods()) {
                if ("invoke".equals(m.getName())
                        && m.getParameterCount() == (oneArg ? 1 : 0)) {
                    m.setAccessible(true);
                    return m;
                }
            }
            c = c.getSuperclass();
        }
        throw new NoSuchMethodException("invoke");
    }

    private Object makeLiveClickExpandable() {
        View[] candidates = {fluidbarGxView, fluidbarStatusBarRoot, fluidbarHostView};
        for (View candidate : candidates) {
            if (candidate == null || !candidate.isAttachedToWindow()) continue;
            try {
                Class<?> expandableCls = Class.forName(
                        "com.android.systemui.animation.Expandable", false, hostLoader);
                Method fromView = expandableCls.getMethod("fromView", View.class);
                fromView.setAccessible(true);
                Object result = fromView.invoke(null, candidate);
                if (result != null) return result;
            } catch (Throwable t) {
                note("live chip expandable from view failed: " + unwrap(t));
            }
        }
        return null;
    }

    private Icon convertSystemUiIcon(Context ctx, Object suIcon) {
        if (ctx == null || suIcon == null) return null;
        try {
            String cn = suIcon.getClass().getName();
            if (cn.endsWith("Icon$Loaded")) {
                Object drawable = objNoThrow(suIcon, "getDrawable");
                if (drawable instanceof Drawable) return drawableToAndroidIcon((Drawable) drawable);
            }
            if (cn.endsWith("Icon$Resource")) {
                Object resId = objNoThrow(suIcon, "getResId");
                if (resId instanceof Number) {
                    int id = ((Number) resId).intValue();
                    if (id != 0) {
                        try {
                            Drawable d = ctx.getResources().getDrawable(id, ctx.getTheme());
                            if (d != null) return drawableToAndroidIcon(d);
                        } catch (Throwable ignored) {
                        }
                        try {
                            Drawable d = ctx.getResources().getDrawable(id);
                            if (d != null) return drawableToAndroidIcon(d);
                        } catch (Throwable ignored) {
                        }
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private Icon drawableToAndroidIcon(Drawable drawable) {
        if (drawable == null) return null;
        try {
            try {
                drawable = drawable.mutate();
                drawable.setTint(0xFFFFFFFF);
            } catch (Throwable ignored) {
            }
            int size = 96;
            Bitmap bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(bmp);
            drawable.setBounds(0, 0, size, size);
            drawable.draw(canvas);
            return Icon.createWithBitmap(bmp);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static final class NowBarAction {
        final CharSequence label;
        final PendingIntent intent;

        NowBarAction(CharSequence label, PendingIntent intent) {
            this.label = label;
            this.intent = intent;
        }
    }

    private void appendNotificationActions(List<NowBarAction> out, Notification n) {
        if (out == null || n == null) return;
        Notification.Action[] actions;
        try {
            actions = n.actions;
        } catch (Throwable ignored) {
            return;
        }
        if (actions == null) return;
        for (Notification.Action action : actions) {
            if (action == null) continue;
            CharSequence label = action.title;
            PendingIntent intent = action.actionIntent;
            if (label == null || label.toString().trim().length() == 0 || intent == null) continue;
            out.add(new NowBarAction(label.toString().trim(), intent));
            if (out.size() >= 3) break;
        }
    }

    private RemoteViews buildNowBarExpanded(CharSequence title, CharSequence text,
                                            List<NowBarAction> actions) {
        try {
            RemoteViews rv = new RemoteViews(BRIDGE_PKG, R.layout.nowbar_expanded);
            if (title != null && title.length() > 0) {
                rv.setTextViewText(R.id.nowbar_expanded_title, title);
            } else {
                rv.setViewVisibility(R.id.nowbar_expanded_title, View.GONE);
            }
            if (text != null && text.length() > 0) {
                rv.setTextViewText(R.id.nowbar_expanded_text, text);
            } else {
                rv.setViewVisibility(R.id.nowbar_expanded_text, View.GONE);
            }
            int added = 0;
            if (actions != null) {
                for (NowBarAction action : actions) {
                    if (action == null || action.label == null || action.intent == null) continue;
                    if (action.label.length() == 0) continue;
                    if (added >= 3) break;
                    try {
                        RemoteViews button = new RemoteViews(BRIDGE_PKG, R.layout.nowbar_action_button);
                        button.setTextViewText(R.id.nowbar_action_button, action.label);
                        button.setOnClickPendingIntent(R.id.nowbar_action_button, action.intent);
                        rv.addView(R.id.nowbar_expanded_actions, button);
                        added++;
                    } catch (Throwable t) {
                        note("nowbar action button failed: " + unwrap(t));
                    }
                }
            }
            if (added == 0) {
                rv.setViewVisibility(R.id.nowbar_expanded_actions, View.GONE);
            }
            return rv;
        } catch (Throwable t) {
            note("bridge expanded layout failed (falling back): " + unwrap(t));
        }
        try {
            CharSequence combined = title == null ? (text == null ? "" : text)
                    : (text == null ? title : title + " - " + text);
            RemoteViews rv = new RemoteViews("android", android.R.layout.simple_list_item_1);
            rv.setTextViewText(android.R.id.text1, combined);
            return rv;
        } catch (Throwable t) {
            return null;
        }
    }

    private void installRealItems(Class<?> gxClass) throws Throwable {
        fluidbarGxClass = gxClass;
        bridgeNowBarSignature = "";
        FakeItems.items = new ArrayList<>();
        Field fakeListField = FakeItems.class.getDeclaredField("items");
        Field gxV4 = gxClass.getDeclaredField("V4");
        gxV4.setAccessible(true);
        gxV4.set(null, fakeListField);
        note("gx.V4 = " + gxV4.get(null) + " (real items source)");
        try {
            Object listener = null;
            try {
                listener = getField(gxClass, null, "O4");
            } catch (Throwable ignored) {
            }
            updateNowBarItems();
            if (FakeItems.items.isEmpty()) {
                // Listener seed is retried on the next connected callback as well.
                note("real items empty at install; waiting for NotificationListener events");
            }
        } catch (Throwable t) {
            note("initial real item refresh failed: " + unwrap(t));
        }
    }

    private void installFakeItems(Class<?> gxClass) throws Throwable {
        FakeItem item = new FakeItem();
        try {
            Bitmap bmp = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(bmp);
            Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
            paint.setColor(0xFF4FC3F7);
            canvas.drawCircle(48f, 48f, 42f, paint);
            Icon icon = Icon.createWithBitmap(bmp);
            item.mChipIcon = icon;
            item.mAppIcon = icon;
            item.mCardIcon = icon;
            item.mNowbarIcon = icon;
        } catch (Throwable t) {
            note("lockbar icon build failed (continuing without icon): " + t);
        }
        try {
            RemoteViews rv = new RemoteViews("android", android.R.layout.simple_list_item_1);
            rv.setTextViewText(android.R.id.text1, "Now Bar expanded");
            item.mOngoingOAExpandView = rv;
            note("fake now bar expanded view set (RemoteViews android/simple_list_item_1)");
        } catch (Throwable t) {
            note("fake now bar expanded view failed (continuing without): " + t);
        }
        List<Object> items = new ArrayList<>();
        items.add(item);
        FakeItems.items = items;
        Field fakeListField = FakeItems.class.getDeclaredField("items");
        Field gxV4 = gxClass.getDeclaredField("V4");
        gxV4.setAccessible(true);
        gxV4.set(null, fakeListField);
        note("gx.V4 = " + gxV4.get(null) + " (fake items=" + FakeItems.items.size() + ")");
    }

    private void waitForLockbarRoot(Context ctx, Handler main, LockbarClasses c, int attempt) {
        try {
            View kvr = findKeyguardRootView(ctx);
            if (kvr == null || !kvr.isAttachedToWindow() || kvr.getWidth() <= 0 || kvr.getHeight() <= 0) {
                if (attempt < 15) {
                    if (attempt == 0) {
                        note("lockbar waiting for keyguard_root_view...");
                    }
                    main.postDelayed(() -> waitForLockbarRoot(ctx, main, c, attempt + 1), 1000L);
                } else {
                    fail(ctx, STATE_LOCKBAR, "keyguard_root_view not found after retries");
                }
                return;
            }
            note("lockbar found keyguard_root_view: class=" + kvr.getClass().getName()
                    + " id=" + kvr.getId() + " size=" + kvr.getWidth() + "x" + kvr.getHeight()
                    + " vis=" + kvr.getVisibility() + " shown=" + kvr.isShown() + " attached=true");
            ViewGroup composeHost = findLockbarComposeContainer(ctx);
            if (composeHost == null) {
                if (attempt < 120) {
                    if (attempt == 0) {
                        note("lockbar waiting for scene_container_root_composable...");
                    }
                    main.postDelayed(() -> waitForLockbarRoot(ctx, main, c, attempt + 1), 150L);
                } else {
                    fail(ctx, STATE_LOCKBAR, "scene_container_root_composable not found after retries");
                }
                return;
            }
            setupLockbar(ctx, main, c, kvr, composeHost);
        } catch (Throwable t) {
            note("lockbar wait failed: " + Log.getStackTraceString(t));
            fail(ctx, STATE_LOCKBAR, "wait failed: " + unwrap(t));
        }
    }

    private View findKeyguardRootView(Context ctx) {
        try {
            int id = ctx.getResources().getIdentifier("keyguard_root_view", "id", "com.android.systemui");
            if (id == 0) {
                try {
                    Class<?> rId = Class.forName("com.android.systemui.R$id", false, hostLoader);
                    Field f = rId.getField("keyguard_root_view");
                    id = f.getInt(null);
                } catch (Throwable t) {
                    note("resolve keyguard_root_view id via R$id failed: " + t);
                }
            }
            if (id == 0) return null;
            Class<?> wmg = Class.forName("android.view.WindowManagerGlobal");
            Object inst = wmg.getMethod("getInstance").invoke(null);
            Field mViews = wmg.getDeclaredField("mViews");
            mViews.setAccessible(true);
            Object viewsObj = mViews.get(inst);
            if (viewsObj instanceof List) {
                List<?> snapshot = new ArrayList<>((List<?>) viewsObj);
                for (Object o : snapshot) {
                    if (!(o instanceof View)) continue;
                    View root = (View) o;
                    View found = null;
                    if (root.getId() == id) {
                        found = root;
                    } else {
                        try {
                            found = root.findViewById(id);
                        } catch (Throwable ignored) {
                        }
                    }
                    if (found != null) return found;
                }
            }
        } catch (Throwable t) {
            note("findKeyguardRootView failed: " + t);
        }
        return null;
    }

    private void setupLockbar(Context ctx, Handler main, LockbarClasses c, View kvr, ViewGroup composeHost) {
        try {
            if (!(kvr instanceof ViewGroup)) {
                fail(ctx, STATE_LOCKBAR, "keyguard_root_view not a ViewGroup: " + kvr.getClass().getName());
                return;
            }

            // Compose clock bounds measured from the locked Nothing OS 5.0
            // lockscreen semantics tree (portrait 1080x2392): [42,375][1038,867].
            int screenW = ctx.getResources().getDisplayMetrics().widthPixels;
            int screenH = ctx.getResources().getDisplayMetrics().heightPixels;
            int clkL = Math.round(screenW * (42f / 1080f));
            int clkT = Math.round(screenH * (375f / 2392f));
            int clkR = Math.round(screenW * (1038f / 1080f));
            int clkB = Math.round(screenH * (867f / 2392f));
            int clkW = clkR - clkL;
            int clkH = clkB - clkT;
            Rect clockTarget = new Rect(clkL, clkT, clkR, clkB);

            View anchor = new ClockAnchorView(kvr.getContext());
            ViewGroup.LayoutParams lp = makeConstraintParams(c, kvr, clkW, clkH);
            ((ViewGroup) kvr).addView(anchor, lp);
            int[] kloc = new int[2];
            kvr.getLocationOnScreen(kloc);
            anchor.setTranslationX(clkL - kloc[0]);
            anchor.setTranslationY(clkT - kloc[1]);
            note("lockbar anchor added: ClockAnchorView " + clkW + "x" + clkH
                    + " target=" + clockTarget.toShortString()
                    + " kvrLoc=" + kloc[0] + "," + kloc[1]);

            Runnable fixAnchor = new Runnable() {
                @Override
                public void run() {
                    try {
                        if (!anchor.isAttachedToWindow()) return;
                        int[] aLoc = new int[2];
                        anchor.getLocationOnScreen(aLoc);
                        float dx = clkL - aLoc[0];
                        float dy = clkT - aLoc[1];
                        if (Math.abs(dx) > 0.5f || Math.abs(dy) > 0.5f) {
                            anchor.setTranslationX(anchor.getTranslationX() + dx);
                            anchor.setTranslationY(anchor.getTranslationY() + dy);
                            anchor.getLocationOnScreen(aLoc);
                        }
                        note("lockbar anchor positioned: loc=" + aLoc[0] + "," + aLoc[1]
                                + " size=" + anchor.getWidth() + "x" + anchor.getHeight()
                                + " att=" + anchor.isAttachedToWindow());
                    } catch (Throwable t) {
                        note("lockbar anchor position fix failed: " + t);
                    }
                }
            };
            main.post(fixAnchor);
            main.postDelayed(fixAnchor, 150L);

            // OneFluid's lockbar bar is laid out relative to W (Samsung's lock
            // screen bar / Now Bar slot). W must be attached to a *shown* parent:
            // keyguard_root_view is hidden on Nothing OS (Compose draws the lock
            // screen), so put a separate invisible bar-slot anchor in the nearest
            // shown ancestor at a bottom Now Bar position.
            ViewGroup barHost = findShownLockbarHost(kvr);
            if (barHost == null) {
                fail(ctx, STATE_LOCKBAR, "no shown ancestor for lockbar bar anchor");
                return;
            }
            float density = ctx.getResources().getDisplayMetrics().density;
            int barW = Math.round(240f * density);
            int barH = Math.round(56f * density);
            int barL = (screenW - barW) / 2;
            // Nothing 3a UDFPS center measured from NTUdfpsView /
            // UdfpsControllerOverlay frame [340,1976][740,2376] on 1080x2392
            // (center 540,2176). Put the Lockbar as far above the sensor as the
            // sensor is from the bottom edge: gap = screenH - udfpsCenterY, so
            // barBottom = udfpsCenterY - gap = 2*udfpsCenterY - screenH.
            int udfpsCenterY = Math.round(screenH * (2176f / 2392f));
            int barBottom = (2 * udfpsCenterY) - screenH;
            int barT = barBottom - barH;
            int barCy = barT + (barH / 2);
            Rect barTarget = new Rect(barL, barT, barL + barW, barT + barH);
            note("lockbar bar geometry: udfpsCenterY=" + udfpsCenterY
                    + " bottomMargin=" + (screenH - udfpsCenterY)
                    + " barBottom=" + barBottom + " barCenterY=" + barCy);

            LockbarBarHost barSlot = new LockbarBarHost(barHost.getContext());
            View barAnchor = new View(barHost.getContext());
            barAnchor.setAlpha(0f);
            barAnchor.setClickable(false);
            barAnchor.setFocusable(false);
            barAnchor.setWillNotDraw(true);
            barAnchor.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            ViewGroup.LayoutParams slotLp = makeBarLayoutParams(c, barHost, barW, barH);
            int[] hLoc = new int[2];
            barHost.getLocationOnScreen(hLoc);
            // OneFluid measures views with layout left/top (M0 ignores translation),
            // so position the slot with real layout margins.
            setAnchorMargins(slotLp, barL - hLoc[0], barT - hLoc[1]);
            barHost.addView(barSlot, slotLp);
            barSlot.addView(barAnchor, new FrameLayout.LayoutParams(barW, barH));
            note("lockbar bar anchor added: host=" + barHost.getClass().getName()
                    + " id=0x" + Integer.toHexString(barHost.getId())
                    + " shown=" + barHost.isShown() + " hostLoc=" + hLoc[0] + "," + hLoc[1]
                    + " target=" + barTarget.toShortString() + " size=" + barW + "x" + barH);

            Runnable fixBar = new Runnable() {
                @Override
                public void run() {
                    try {
                        if (!barAnchor.isAttachedToWindow()) return;
                        int[] bLoc = new int[2];
                        barAnchor.getLocationOnScreen(bLoc);
                        int dx = barL - bLoc[0];
                        int dy = barT - bLoc[1];
                        if (dx != 0 || dy != 0) {
                            setAnchorMargins(barSlot.getLayoutParams(), dx, dy);
                            barSlot.requestLayout();
                            barAnchor.getLocationOnScreen(bLoc);
                        }
                        note("lockbar bar anchor positioned: loc=" + bLoc[0] + "," + bLoc[1]
                                + " size=" + barAnchor.getWidth() + "x" + barAnchor.getHeight()
                                + " att=" + barAnchor.isAttachedToWindow()
                                + " parentClass=" + barAnchor.getParent().getClass().getSimpleName()
                                + " parentShown=" + ((View) barAnchor.getParent()).isShown());
                    } catch (Throwable t) {
                        note("lockbar bar anchor position fix failed: " + t);
                    }
                }
            };
            main.post(fixBar);
            main.postDelayed(fixBar, 150L);

            ViewGroup lockHost = composeHost;
            note("lockbar embedding host: " + lockHost.getClass().getName()
                    + " id=0x" + Integer.toHexString(lockHost.getId())
                    + " shown=" + lockHost.isShown() + " att=" + lockHost.isAttachedToWindow()
                    + " size=" + lockHost.getWidth() + "x" + lockHost.getHeight()
                    + " children=" + lockHost.getChildCount());

            WindowManager realWm = (WindowManager) ctx.getSystemService(Context.WINDOW_SERVICE);
            WindowManager proxyWm = (WindowManager) Proxy.newProxyInstance(
                    NbarModule.class.getClassLoader(),
                    new Class<?>[] { WindowManager.class },
                    new LockbarWindowProxy(realWm, lockHost));
            Context ojCtx = new LockbarHostContext(lockHost.getContext(), proxyWm);

            Constructor<?> ctor = c.oj.getConstructor(Context.class);
            Object ojObj = ctor.newInstance(ojCtx);
            note("lockbar oj constructed (in-lockscreen): " + ojObj + " ctx=" + ojCtx);
            if (ojObj instanceof View) {
                ((View) ojObj).setAlpha(1.0f);
                lockbarOjView = (View) ojObj;
            }

            removeLockbarInsetsListener(c, ojObj);
            setField(ojObj, c.oj, "V", kvr);
            setField(ojObj, c.oj, "N3", anchor);
            setField(ojObj, c.oj, "W", barAnchor);
            setField(ojObj, c.oj, "a0", barAnchor);
            setLongField(ojObj, c.oj, "P3", SystemClock.uptimeMillis());
            note("lockbar oj fields: V=" + kvr.getClass().getSimpleName()
                    + " N3=ClockAnchorView W/a0=barAnchor host=" + barHost.getClass().getSimpleName()
                    + " P3=now");

            applyLockbarClockSetting(ctx, c, ojObj);
            applyLockbarWaveSetting(ctx, c, ojObj, "before-add");
            Method aM = c.oj.getDeclaredMethod("a");
            aM.setAccessible(true);
            Object added = aM.invoke(ojObj);
            note("lockbar oj.a() -> " + added);
            if (!Boolean.TRUE.equals(added)) {
                String pjErr = staticString(c.pj, "f");
                fail(ctx, STATE_LOCKBAR, "oj.a()=false pj.f=" + pjErr);
                return;
            }
            Runnable reRemoveInsets = () -> removeLockbarInsetsListener(c, ojObj);
            main.postDelayed(reRemoveInsets, 80L);
            main.postDelayed(reRemoveInsets, 400L);
            Runnable keepWaveOff = () -> applyLockbarWaveSetting(ctx, c, ojObj, "recheck");
            main.postDelayed(keepWaveOff, 120L);
            main.postDelayed(keepWaveOff, 600L);
            main.postDelayed(keepWaveOff, 2000L);
            if (ojObj instanceof View) {
                View ojView = (View) ojObj;
                note("lockbar embedded view: parent=" + (ojView.getParent() == null ? "null" : ojView.getParent().getClass().getName())
                        + " att=" + ojView.isAttachedToWindow()
                        + " size=" + ojView.getWidth() + "x" + ojView.getHeight()
                        + " shown=" + ojView.isShown());
            }

            Field pjC = c.pj.getDeclaredField("c");
            pjC.setAccessible(true);
            pjC.set(null, ojObj);
            note("lockbar pj.c = oj; R3=" + fieldString(c.oj, ojObj, "R3")
                    + " Q3=" + fieldString(c.oj, ojObj, "Q3"));
            putGlobalString(ctx, STATE_LOCKBAR, "embedded in lockscreen; waiting for tick");

            final Object ojRef = ojObj;
            main.postDelayed(() -> logLockbarState("+1s", ctx, c, ojRef), 1000L);
            main.postDelayed(() -> logLockbarState("+3s", ctx, c, ojRef), 3000L);
            main.postDelayed(() -> {
                logLockbarState("+6s", ctx, c, ojRef);
                String summary = lockbarSummary(c, ojRef);
                boolean r3 = "true".equals(fieldString(c.oj, ojRef, "R3"));
                putGlobalString(ctx, STATE_LOCKBAR, (r3 ? "result: " : "failed(R3=false): ") + summary);
            }, 6000L);
        } catch (Throwable t) {
            note("lockbar setup EXCEPTION: " + Log.getStackTraceString(t));
            fail(ctx, STATE_LOCKBAR, "setup exception: " + unwrap(t));
        }
    }

    // ------------------------------------------------------------ Compose root integration

    private void installLockbarComposeHook() {
        if (!LOCKBAR_HOOK_INSTALLED.compareAndSet(false, true)) {
            return;
        }
        try {
            prepareLockbarComposeProxies();
            Class<?> factoryCls = Class.forName(
                    "com.android.systemui.keyguard.ui.composable.elements.LockscreenElementFactoryImpl",
                    false, hostLoader);
            Method target = null;
            for (Method m : factoryCls.getDeclaredMethods()) {
                if ("LockscreenElement".equals(m.getName()) && m.getParameterCount() == 5) {
                    target = m;
                    break;
                }
            }
            if (target == null) {
                throw new NoSuchMethodException("LockscreenElementFactoryImpl.LockscreenElement(5 args)");
            }
            target.setAccessible(true);
            final NbarModule self = this;
            hook(target).intercept(chain -> {
                try {
                    self.interceptLockbarFactoryCall(chain.getThisObject(), chain.getArg(1));
                } catch (Throwable t) {
                    self.note("lockbar compose hook error: " + Log.getStackTraceString(t));
                }
                return chain.proceed();
            });
            note("lockbar compose hook installed on " + target);
            // LockscreenSceneLayout hides its own inner content (widgets/clock)
            // with graphicsLayer(alpha=0) while an overlay like the shade is open.
            // Our AndroidView is a sibling outside that node, so mirror the exact
            // isIdleWithOverlay decision onto the host visibility.
            try {
                Class<?> rootKt = Class.forName(
                        "com.android.systemui.keyguard.ui.composable.elements.LockscreenRootElementProviderKt",
                        false, hostLoader);
                Method idle = null;
                for (Method m : rootKt.getDeclaredMethods()) {
                    if ("isIdleWithOverlay".equals(m.getName()) && m.getParameterCount() == 1
                            && m.getReturnType() == boolean.class) {
                        idle = m;
                        break;
                    }
                }
                if (idle == null) {
                    self.note("lockbar overlay hook: isIdleWithOverlay not found");
                } else {
                    idle.setAccessible(true);
                    hook(idle).intercept(chain -> {
                        Object result = chain.proceed();
                        try {
                            boolean hidden = Boolean.TRUE.equals(result);
                            // On AOD/doze keep the host visible only when "Show on AOD"
                            // is enabled and the Lockbar actually has active content.
                            boolean interactive = isInteractiveScreen();
                            if (!interactive) {
                                hidden = !isLockbarShowOnAod() || !hasLockbarActiveContent(lockbarOjView);
                            }
                            self.updateLockbarOverlayHidden(hidden);
                        } catch (Throwable t) {
                            self.note("lockbar overlay sync failed: " + self.unwrap(t));
                        }
                        return result;
                    });
                    self.note("lockbar overlay hook installed on " + idle);
                }
            } catch (Throwable t) {
                self.note("lockbar overlay hook install failed: " + Log.getStackTraceString(t));
            }
        } catch (Throwable t) {
            note("lockbar compose hook install failed: " + Log.getStackTraceString(t));
            if (lockbarRuntimeContext != null) {
                fail(lockbarRuntimeContext, STATE_LOCKBAR, "compose hook install failed: " + unwrap(t));
            }
            throw new RuntimeException(t);
        }
    }

    private void prepareLockbarComposeProxies() throws Exception {
        ClassLoader loader = hostLoader;
        Class<?> function1Cls = Class.forName("kotlin.jvm.functions.Function1", false, loader);
        Class<?> function2Cls = Class.forName("kotlin.jvm.functions.Function2", false, loader);
        lockbarFunction2Class = function2Cls;
        try {
            Class<?> unitCls = Class.forName("kotlin.Unit", false, loader);
            lockbarUnitInstance = unitCls.getField("INSTANCE").get(null);
        } catch (Throwable t) {
            lockbarUnitInstance = null;
            note("lockbar kotlin.Unit unavailable: " + unwrap(t));
        }
        lockbarFunction1Factory = Proxy.newProxyInstance(loader, new Class<?>[]{function1Cls},
                new LockbarAndroidViewFactoryHandler(this));
        lockbarFunction1Update = Proxy.newProxyInstance(loader, new Class<?>[]{function1Cls},
                new LockbarAndroidViewUpdateHandler(this));

        Class<?> composerCls = Class.forName("androidx.compose.runtime.Composer", false, loader);
        Class<?> modifierCls = Class.forName("androidx.compose.ui.Modifier", false, loader);
        Object modifierCompanion = null;
        // Kotlin writes the companion field on the interface as "Companion" in dex
        // (older/jadx views may show it as INSTANCE); try the common spellings.
        for (String fieldName : new String[]{"Companion", "INSTANCE"}) {
            try {
                Field mf = modifierCls.getField(fieldName);
                Object v = mf.get(null);
                if (v != null) {
                    modifierCompanion = v;
                    break;
                }
            } catch (Throwable ignored) {
            }
        }
        if (modifierCompanion == null) {
            try {
                Class<?> companionCls = Class.forName("androidx.compose.ui.Modifier$Companion", false, loader);
                for (String fieldName : new String[]{"INSTANCE", "$$INSTANCE", "Companion"}) {
                    try {
                        Field mf = companionCls.getDeclaredField(fieldName);
                        mf.setAccessible(true);
                        Object v = mf.get(null);
                        if (v != null) {
                            modifierCompanion = v;
                            break;
                        }
                    } catch (Throwable ignored) {
                    }
                }
            } catch (Throwable ignored) {
            }
        }
        if (modifierCompanion == null) {
            throw new NoSuchFieldException("androidx.compose.ui.Modifier companion");
        }
        Object modifier = modifierCompanion;
        try {
            Class<?> sizeKt = Class.forName("androidx.compose.foundation.layout.SizeKt", false, loader);
            Method fill = sizeKt.getMethod("fillMaxSize$default", modifierCls, float.class, int.class, Object.class);
            modifier = fill.invoke(null, modifierCompanion, Float.valueOf(0.0f), Integer.valueOf(1), null);
        } catch (Throwable t) {
            note("lockbar fillMaxSize$default unavailable: " + unwrap(t));
            try {
                Class<?> sizeKt = Class.forName("androidx.compose.foundation.layout.SizeKt", false, loader);
                Method fill = sizeKt.getMethod("fillMaxSize", modifierCls, float.class);
                modifier = fill.invoke(null, modifierCompanion, Float.valueOf(1.0f));
            } catch (Throwable t2) {
                note("lockbar fillMaxSize unavailable: " + unwrap(t2));
            }
        }
        lockbarComposedModifier = modifier;

        Class<?> androidViewKt = Class.forName("androidx.compose.ui.viewinterop.AndroidView_androidKt", false, loader);
        lockbarAndroidViewMethod = androidViewKt.getMethod("AndroidView",
                function1Cls, modifierCls, function1Cls, composerCls, int.class, int.class);
        lockbarStartRestartGroup = composerCls.getMethod("startRestartGroup", int.class);
        lockbarEndRestartGroup = composerCls.getMethod("endRestartGroup");

        Class<?> scopeCls = Class.forName(
                "com.android.systemui.plugins.keyguard.ui.composable.elements.LockscreenScope", false, loader);
        lockbarScopeGetContentScope = scopeCls.getMethod("getContentScope");
        Class<?> elementCls = Class.forName(
                "com.android.systemui.plugins.keyguard.ui.composable.elements.LockscreenElement", false, loader);
        lockbarElementMethod = elementCls.getMethod("LockscreenElement", scopeCls, composerCls, int.class);
        Class<?> scopeUpdateCls = Class.forName("androidx.compose.runtime.ScopeUpdateScope", false, loader);
        lockbarScopeUpdateScopeUpdate = scopeUpdateCls.getMethod("updateScope", function2Cls);
        try {
            Class<?> rootKt = Class.forName(
                    "com.android.systemui.keyguard.ui.composable.elements.LockscreenRootElementProviderKt",
                    false, loader);
            for (Method m : rootKt.getDeclaredMethods()) {
                if ("isIdleWithOverlay".equals(m.getName()) && m.getParameterCount() == 1
                        && m.getReturnType() == boolean.class) {
                    m.setAccessible(true);
                    lockbarIsIdleWithOverlay = m;
                    break;
                }
            }
            if (lockbarIsIdleWithOverlay != null) {
                note("lockbar overlay state method ready: " + lockbarIsIdleWithOverlay);
            } else {
                note("lockbar overlay state method not found");
            }
        } catch (Throwable t) {
            note("lockbar overlay state method failed: " + unwrap(t));
        }

        Class<?> keysCls = Class.forName(
                "com.android.systemui.plugins.keyguard.ui.composable.elements.LockscreenElementKeys", false, loader);
        Object keysInst = keysCls.getField("INSTANCE").get(null);
        lockbarRootKey = keysCls.getMethod("getRoot").invoke(keysInst);
        note("lockbar compose proxies ready: modifier=" + lockbarComposedModifier
                + " rootKey=" + lockbarRootKey);
    }

    private void interceptLockbarFactoryCall(Object factory, Object key) {
        if (!lockbarComposeArmed || factory == null || key == null || lockbarRootKey == null) return;
        if (!lockbarRootKey.equals(key)) return;
        try {
            Field field = factory.getClass().getDeclaredField("elements");
            field.setAccessible(true);
            Object raw = field.get(factory);
            if (!(raw instanceof Map)) {
                note("lockbar compose factory elements not a Map: " + raw);
                return;
            }
            Map<?, ?> map = (Map<?, ?>) raw;
            Object current = map.get(lockbarRootKey);
            if (current == null) {
                note("lockbar compose factory has no Root element");
                return;
            }
            if (isLockbarRootProxy(current)) return;
            Class<?> elementIface = Class.forName(
                    "com.android.systemui.plugins.keyguard.ui.composable.elements.LockscreenElement", false, hostLoader);
            Object proxy = Proxy.newProxyInstance(hostLoader, new Class<?>[]{elementIface},
                    new LockbarRootElementHandler(this, current));
            Map<Object, Object> replacement = new LinkedHashMap<>();
            for (Map.Entry<?, ?> e : map.entrySet()) replacement.put(e.getKey(), e.getValue());
            replacement.put(lockbarRootKey, proxy);
            boolean fieldSet = false;
            try {
                field.set(factory, replacement);
                fieldSet = true;
            } catch (Throwable t) {
                note("lockbar compose field replace failed: " + unwrap(t));
            }
            if (!fieldSet) {
                try {
                    ((Map) raw).put(lockbarRootKey, proxy);
                } catch (Throwable t) {
                    note("lockbar compose map mutate failed: " + unwrap(t));
                    return;
                }
            }
            note("lockbar compose root wrapped: factory=" + factory.getClass().getSimpleName()
                    + " original=" + current.getClass().getSimpleName() + " elements=" + map.size());
        } catch (Throwable t) {
            note("lockbar compose intercept failed: " + Log.getStackTraceString(t));
        }
    }

    private boolean isLockbarRootProxy(Object obj) {
        if (obj == null || !Proxy.isProxyClass(obj.getClass())) return false;
        try {
            return Proxy.getInvocationHandler(obj) instanceof LockbarRootElementHandler;
        } catch (Throwable t) {
            return false;
        }
    }

    private void composeWrappedRoot(Object original, Object scope, Object composerObj, int flags) {
        if (lockbarStartRestartGroup == null || lockbarElementMethod == null
                || lockbarAndroidViewMethod == null) {
            return;
        }
        try {
            if (scope != null && lockbarScopeGetContentScope != null) {
                try {
                    lockbarContentScope = lockbarScopeGetContentScope.invoke(scope);
                    refreshLockbarOverlayVisibility();
                } catch (Throwable t) {
                    note("lockbar content scope read failed: " + unwrap(t));
                }
            }
            Object c = lockbarStartRestartGroup.invoke(composerObj, Integer.valueOf(-1919528847));
            try {
                // Keep the original 5-child LockscreenSceneLayout untouched; the
                // AndroidView is emitted as a sibling in the element Box.
                lockbarElementMethod.invoke(original, scope, c, Integer.valueOf(flags & 14));
                lockbarAndroidViewMethod.invoke(null, lockbarFunction1Factory, lockbarComposedModifier,
                        lockbarFunction1Update, c, Integer.valueOf(0x7F), Integer.valueOf(0));
            } finally {
                Object end = lockbarEndRestartGroup.invoke(c);
                if (end != null) {
                    try {
                        Object fn2 = Proxy.newProxyInstance(hostLoader, new Class<?>[]{lockbarFunction2Class},
                                new LockbarRecomposeHandler(this, original, scope, flags));
                        lockbarScopeUpdateScopeUpdate.invoke(end, fn2);
                    } catch (Throwable t) {
                        note("lockbar compose updateScope failed: " + unwrap(t));
                    }
                }
            }
        } catch (Throwable t) {
            note("lockbar compose emit failed: " + Log.getStackTraceString(t));
        }
    }

    private void refreshLockbarOverlayVisibility() {
        Object contentScope = lockbarContentScope;
        Method idle = lockbarIsIdleWithOverlay;
        if (contentScope == null || idle == null) return;
        try {
            boolean hidden = Boolean.TRUE.equals(idle.invoke(null, contentScope));
            boolean interactive = isInteractiveScreen();
            boolean aodAllowed = isLockbarShowOnAod();
            Object oj = lockbarOjView;
            boolean activeContent = hasLockbarActiveContent(oj);
            if (!interactive) {
                // On AOD show the host only with "Show on AOD" enabled and active content.
                hidden = !aodAllowed || !activeContent;
            }
            updateLockbarOverlayHidden(hidden);
            if (!interactive) {
                if (!hidden) {
                    triggerLockbarAodCollapse(oj, false);
                    if (lockbarAodCollapseActive && !isLockbarExpandedAnimating(oj)) {
                        lockbarAodCollapseActive = false;
                        note("lockbar AOD collapse done (refresh)");
                    }
                    driveLockbarAod();
                } else if (lockbarAodCollapseActive) {
                    lockbarAodCollapseActive = false;
                }
            } else if (lockbarAodCollapseActive) {
                lockbarAodCollapseActive = false;
            }
        } catch (Throwable t) {
            note("lockbar overlay refresh failed: " + unwrap(t));
        }
    }

    /**
     * OneFluid parks the Lockbar while dozing (f4=true -> R3=false) and its tick
     * stops once the screen is non-interactive. During AOD, keep the embedded
     * Lockbar active and drive oj.j1(true) so the collapsed pill renders on top
     * of the AOD scene.
     */
    private void driveLockbarAod() {
        View oj = lockbarOjView;
        Method j1 = lockbarJ1Method;
        if (oj == null || j1 == null) return;
        try {
            long now = SystemClock.uptimeMillis();
            boolean changed = false;
            if (lockbarGetBool(oj, "f4")) { lockbarSetBool(oj, "f4", false); changed = true; }
            if (lockbarGetBool(oj, "h4")) { lockbarSetBool(oj, "h4", false); changed = true; }
            if (lockbarGetBool(oj, "i4")) { lockbarSetBool(oj, "i4", false); changed = true; }
            if (lockbarGetBool(oj, "o4")) { lockbarSetBool(oj, "o4", false); changed = true; }
            if (changed) lockbarSetFloat(oj, "S3", 1f);
            try {
                lockbarField(oj.getClass(), "s2").setDouble(oj, -1.0d);
            } catch (Throwable ignored) {
            }
            triggerLockbarAodCollapse(oj, false);
            if (now - lockbarAodTickLast >= 500L) {
                lockbarAodTickLast = now;
                j1.invoke(oj, Boolean.TRUE);
                oj.invalidate();
            }
            if (now - lockbarAodLogLast >= 4000L) {
                lockbarAodLogLast = now;
                View host = lockbarCurrentHost;
                Object q = null;
                try { q = lockbarGet(oj, "Q"); } catch (Throwable ignored) {}
                note("lockbar AOD drive: R3=" + fieldString(lockbarRuntimeClasses.oj, oj, "R3")
                        + " f4=" + fieldString(lockbarRuntimeClasses.oj, oj, "f4")
                        + " h4=" + fieldString(lockbarRuntimeClasses.oj, oj, "h4")
                        + " Q=" + (q != null)
                        + " T=" + fieldString(lockbarRuntimeClasses.oj, oj, "T")
                        + " size=" + oj.getWidth() + "x" + oj.getHeight()
                        + " hostVis=" + (host == null ? "null" : host.getVisibility())
                        + " hostShown=" + (host != null && host.isShown())
                        + " hostAtt=" + (host != null && host.isAttachedToWindow()));
            }
        } catch (Throwable t) {
            note("lockbar AOD drive failed: " + unwrap(t));
        }
    }

    private void startLockbarStateWatcher() {
        if (lockbarStateWatcherRunning) return;
        lockbarStateWatcherRunning = true;
        Handler h = new Handler(Looper.getMainLooper());
        h.postDelayed(new Runnable() {
            @Override
            public void run() {
                try {
                    refreshLockbarLinesFlag();
                    refreshLockbarOverlayVisibility();
                } catch (Throwable ignored) {
                }
                h.postDelayed(this, 250L);
            }
        }, 200L);
    }

    private static boolean isInteractiveScreen() {
        try {
            Context ctx = lockbarCurrentHost != null ? lockbarCurrentHost.getContext()
                    : (lockbarOjView != null ? lockbarOjView.getContext() : bridgeContext);
            if (ctx == null) return true;
            PowerManager pm = (PowerManager) ctx.getSystemService(Context.POWER_SERVICE);
            if (pm == null) return true;
            return pm.isInteractive();
        } catch (Throwable t) {
            return true;
        }
    }

    private void updateLockbarOverlayHidden(boolean hidden) {
        lockbarOverlayHidden = hidden;
        final View host = lockbarCurrentHost;
        Runnable apply = () -> {
            if (host == null || lockbarCurrentHost != host) return;
            int want = hidden ? View.INVISIBLE : View.VISIBLE;
            if (host.getVisibility() != want) {
                host.setVisibility(want);
                note("lockbar host visibility -> " + (hidden ? "INVISIBLE" : "VISIBLE"));
            }
        };
        if (Looper.myLooper() == Looper.getMainLooper()) {
            apply.run();
        } else {
            new Handler(Looper.getMainLooper()).post(apply);
        }
    }

    private View createLockbarComposeHost(Context context) {
        final LockbarComposeHost host = new LockbarComposeHost(context);
        lockbarCurrentHost = host;
        if (lockbarOverlayHidden) host.setVisibility(View.INVISIBLE);
        note("lockbar compose AndroidView host created: ctx=" + context
                + " hidden=" + lockbarOverlayHidden);
        host.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (host.getWidth() > 0 && host.getHeight() > 0) queueLockbarHostSetup(host);
        });
        // Fallback if a layout callback is missed while the host is still attached.
        host.postDelayed(() -> queueLockbarHostSetup(host), 300L);
        return host;
    }

    private void queueLockbarHostSetup(final LockbarComposeHost host) {
        if (host.setupQueued || lockbarCurrentHost != host) return;
        host.setupQueued = true;
        host.post(() -> {
            if (lockbarCurrentHost != host) return;
            try {
                setupLockbarOnHost(host);
            } catch (Throwable t) {
                note("lockbar compose host setup failed: " + Log.getStackTraceString(t));
                if (lockbarRuntimeContext != null) {
                    fail(lockbarRuntimeContext, STATE_LOCKBAR, "compose host setup exception: " + unwrap(t));
                }
            }
        });
    }

    private void scheduleLockbarHostCheck(Context ctx, Handler main, int attempt) {
        main.postDelayed(() -> {
            if (lockbarCurrentHost != null) {
                if (attempt == 0 || attempt == 1) {
                    note("lockbar compose host confirmed: " + describeView(lockbarCurrentHost));
                }
                return;
            }
            if (attempt < 40) {
                scheduleLockbarHostCheck(ctx, main, attempt + 1);
            } else {
                fail(ctx, STATE_LOCKBAR, "Compose Root element hook did not compose a host");
            }
        }, 500L);
    }

    private void setupLockbarOnHost(LockbarComposeHost host) throws Exception {
        final LockbarClasses c = lockbarRuntimeClasses;
        final Context ctx = lockbarRuntimeContext != null ? lockbarRuntimeContext : host.getContext();
        if (c == null) throw new IllegalStateException("lockbar classes not ready");

        int screenW = ctx.getResources().getDisplayMetrics().widthPixels;
        int screenH = ctx.getResources().getDisplayMetrics().heightPixels;
        int clkL = Math.round(screenW * (42f / 1080f));
        int clkT = Math.round(screenH * (375f / 2392f));
        int clkR = Math.round(screenW * (1038f / 1080f));
        int clkB = Math.round(screenH * (867f / 2392f));
        final int clkW = clkR - clkL;
        final int clkH = clkB - clkT;
        Rect clockTarget = new Rect(clkL, clkT, clkR, clkB);
        final int clockL = clkL;
        final int clockT = clkT;

        final ClockAnchorView anchor = new ClockAnchorView(host.getContext());
        FrameLayout.LayoutParams alp = new FrameLayout.LayoutParams(clkW, clkH);
        alp.leftMargin = clkL;
        alp.topMargin = clkT;
        host.addView(anchor, alp);
        note("lockbar compose anchor added: ClockAnchorView " + clkW + "x" + clkH
                + " target=" + clockTarget.toShortString() + " hostLoc=" + hostLocation(host));

        final Handler main = new Handler(Looper.getMainLooper());
        Runnable fixAnchor = new Runnable() {
            @Override
            public void run() {
                try {
                    if (!anchor.isAttachedToWindow() || host.getWidth() <= 0) return;
                    int[] hLoc = new int[2];
                    host.getLocationOnScreen(hLoc);
                    FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) anchor.getLayoutParams();
                    int wantLeft = clockL - hLoc[0];
                    int wantTop = clockT - hLoc[1];
                    if (lp.leftMargin != wantLeft || lp.topMargin != wantTop) {
                        lp.leftMargin = wantLeft;
                        lp.topMargin = wantTop;
                        anchor.setLayoutParams(lp);
                    }
                    int[] aLoc = new int[2];
                    anchor.getLocationOnScreen(aLoc);
                    note("lockbar compose anchor positioned: loc=" + aLoc[0] + "," + aLoc[1]
                            + " size=" + anchor.getWidth() + "x" + anchor.getHeight()
                            + " att=" + anchor.isAttachedToWindow());
                } catch (Throwable t) {
                    note("lockbar compose anchor fix failed: " + t);
                }
            }
        };
        main.postDelayed(fixAnchor, 80L);
        main.postDelayed(fixAnchor, 350L);

        float density = ctx.getResources().getDisplayMetrics().density;
        final int barW = Math.round(240f * density);
        final int barH = Math.round(56f * density);
        final int barL = (screenW - barW) / 2;
        int udfpsCenterY = Math.round(screenH * (2176f / 2392f));
        int barBottom = (2 * udfpsCenterY) - screenH;
        final int barT = barBottom - barH;
        int barCy = barT + (barH / 2);
        Rect barTarget = new Rect(barL, barT, barL + barW, barT + barH);
        note("lockbar bar geometry: udfpsCenterY=" + udfpsCenterY
                + " bottomMargin=" + (screenH - udfpsCenterY)
                + " barBottom=" + barBottom + " barCenterY=" + barCy);

        final LockbarBarHost barSlot = new LockbarBarHost(host.getContext());
        FrameLayout.LayoutParams slp = new FrameLayout.LayoutParams(barW, barH);
        slp.leftMargin = barL;
        slp.topMargin = barT;
        host.addView(barSlot, slp);
        final View barAnchor = new View(host.getContext());
        barAnchor.setAlpha(0f);
        barAnchor.setClickable(false);
        barAnchor.setFocusable(false);
        barAnchor.setWillNotDraw(true);
        barAnchor.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        barSlot.addView(barAnchor, new FrameLayout.LayoutParams(barW, barH));
        note("lockbar compose bar anchor added: host=LockbarComposeHost"
                + " target=" + barTarget.toShortString() + " size=" + barW + "x" + barH);

        Runnable fixBar = new Runnable() {
            @Override
            public void run() {
                try {
                    if (!barAnchor.isAttachedToWindow() || host.getWidth() <= 0) return;
                    int[] hLoc = new int[2];
                    host.getLocationOnScreen(hLoc);
                    FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) barSlot.getLayoutParams();
                    int wantLeft = barL - hLoc[0];
                    int wantTop = barT - hLoc[1];
                    if (lp.leftMargin != wantLeft || lp.topMargin != wantTop) {
                        lp.leftMargin = wantLeft;
                        lp.topMargin = wantTop;
                        barSlot.setLayoutParams(lp);
                    }
                    int[] bLoc = new int[2];
                    barAnchor.getLocationOnScreen(bLoc);
                    note("lockbar compose bar anchor positioned: loc=" + bLoc[0] + "," + bLoc[1]
                            + " size=" + barAnchor.getWidth() + "x" + barAnchor.getHeight()
                            + " att=" + barAnchor.isAttachedToWindow()
                            + " parentShown=" + barSlot.isShown());
                } catch (Throwable t) {
                    note("lockbar compose bar fix failed: " + t);
                }
            }
        };
        main.postDelayed(fixBar, 80L);
        main.postDelayed(fixBar, 350L);

        WindowManager realWm = (WindowManager) ctx.getSystemService(Context.WINDOW_SERVICE);
        WindowManager proxyWm = (WindowManager) Proxy.newProxyInstance(
                NbarModule.class.getClassLoader(),
                new Class<?>[]{WindowManager.class},
                new LockbarWindowProxy(realWm, host));
        Context ojCtx = new LockbarHostContext(host.getContext(), proxyWm);

        Constructor<?> ctor = c.oj.getConstructor(Context.class);
        Object ojObj = ctor.newInstance(ojCtx);
        note("lockbar oj constructed (compose host): " + ojObj + " ctx=" + ojCtx);
        if (ojObj instanceof View) {
            ((View) ojObj).setAlpha(1.0f);
            lockbarOjView = (View) ojObj;
        }

        removeLockbarInsetsListener(c, ojObj);
        setField(ojObj, c.oj, "V", host);
        setField(ojObj, c.oj, "N3", anchor);
        setField(ojObj, c.oj, "W", barAnchor);
        setField(ojObj, c.oj, "a0", barAnchor);
        setLongField(ojObj, c.oj, "P3", SystemClock.uptimeMillis());
        note("lockbar oj fields: V=LockbarComposeHost N3=ClockAnchorView W/a0=barAnchor P3=now");
        applyLockbarClockSetting(ctx, c, ojObj);

        applyLockbarWaveSetting(ctx, c, ojObj, "before-add");
        Method aM = c.oj.getDeclaredMethod("a");
        aM.setAccessible(true);
        Object added = aM.invoke(ojObj);
        note("lockbar oj.a() -> " + added);
        if (!Boolean.TRUE.equals(added)) {
            String pjErr = staticString(c.pj, "f");
            fail(ctx, STATE_LOCKBAR, "oj.a()=false pj.f=" + pjErr);
            return;
        }
        Runnable reRemoveInsets = () -> removeLockbarInsetsListener(c, ojObj);
        main.postDelayed(reRemoveInsets, 80L);
        main.postDelayed(reRemoveInsets, 400L);
        Runnable keepWaveOff = () -> applyLockbarWaveSetting(ctx, c, ojObj, "recheck");
        main.postDelayed(keepWaveOff, 120L);
        main.postDelayed(keepWaveOff, 600L);
        main.postDelayed(keepWaveOff, 2000L);
        // M() drops N3 and rescans V after 4s unless it finds a resource id named
        // facewidget_clock_container. Keep the deadline fresh so our ClockAnchorView
        // continues to be measured for as long as the Compose host is current.
        Runnable keepAnchorFresh = new Runnable() {
            @Override
            public void run() {
                if (lockbarCurrentHost != host) return;
                try {
                    setLongField(ojObj, c.oj, "P3", SystemClock.uptimeMillis());
                } catch (Throwable ignored) {
                }
                main.postDelayed(this, 1500L);
            }
        };
        main.postDelayed(keepAnchorFresh, 1500L);
        // Also renew the anchor deadline before every draw; after a long AOD or
        // screen-off pause the periodic handler may run after the traversal.
        host.getViewTreeObserver().addOnPreDrawListener(
                new android.view.ViewTreeObserver.OnPreDrawListener() {
                    @Override
                    public boolean onPreDraw() {
                        if (lockbarCurrentHost != host) {
                            try {
                                host.getViewTreeObserver().removeOnPreDrawListener(this);
                            } catch (Throwable ignored) {
                            }
                            return true;
                        }
                        try {
                            setLongField(ojObj, c.oj, "P3", SystemClock.uptimeMillis());
                        } catch (Throwable ignored) {
                        }
                        try {
                            // Never replay OneFluid's appear fade/scale bounce.
                            Field s2f = c.oj.getDeclaredField("s2");
                            s2f.setAccessible(true);
                            s2f.setDouble(ojObj, -1.0d);
                        } catch (Throwable ignored) {
                        }
                        try {
                            refreshLockbarOverlayVisibility();
                        } catch (Throwable ignored) {
                        }
                        return true;
                    }
                });
        // Also poll the overlay state because a hidden host stops drawing and
        // therefore may stop receiving pre-draw callbacks until it is shown again.
        Runnable overlayWatch = new Runnable() {
            @Override
            public void run() {
                if (lockbarCurrentHost != host) return;
                try {
                    refreshLockbarOverlayVisibility();
                } catch (Throwable ignored) {
                }
                main.postDelayed(this, 100L);
            }
        };
        main.postDelayed(overlayWatch, 100L);

        if (ojObj instanceof View) {
            View ojView = (View) ojObj;
            note("lockbar embedded view: parent=" + (ojView.getParent() == null ? "null" : ojView.getParent().getClass().getName())
                    + " att=" + ojView.isAttachedToWindow()
                    + " size=" + ojView.getWidth() + "x" + ojView.getHeight()
                    + " shown=" + ojView.isShown());
        }

        Field pjC = c.pj.getDeclaredField("c");
        pjC.setAccessible(true);
        pjC.set(null, ojObj);
        note("lockbar pj.c = oj; R3=" + fieldString(c.oj, ojObj, "R3")
                + " Q3=" + fieldString(c.oj, ojObj, "Q3"));
        putGlobalString(ctx, STATE_LOCKBAR, "embedded in Compose root; waiting for tick");

        final Object ojRef = ojObj;
        main.postDelayed(() -> logLockbarState("+1s", ctx, c, ojRef), 1000L);
        main.postDelayed(() -> logLockbarState("+3s", ctx, c, ojRef), 3000L);
        main.postDelayed(() -> {
            logLockbarState("+6s", ctx, c, ojRef);
            String summary = lockbarSummary(c, ojRef);
            boolean r3 = "true".equals(fieldString(c.oj, ojRef, "R3"));
            putGlobalString(ctx, STATE_LOCKBAR, (r3 ? "result: " : "failed(R3=false): ") + summary);
        }, 6000L);
        // Refresh the state summary after touch tests so r2/S0/E/F2 are observable.
        for (long delay : new long[]{12000L, 20000L, 30000L}) {
            main.postDelayed(() -> {
                String summary = lockbarSummary(c, ojRef);
                putGlobalString(ctx, STATE_LOCKBAR, "result: " + summary);
            }, delay);
        }
    }

    private void applyLockbarClockSetting(Context ctx, LockbarClasses c, Object ojObj) {
        boolean show = NbarSettings.lockbarClock(ctx);
        for (String fieldName : new String[]{"w4", "e4"}) {
            try {
                Object tsObj = getField(c.oj, ojObj, fieldName);
                if (tsObj == null) continue;
                Field t0f = tsObj.getClass().getDeclaredField("t0");
                t0f.setAccessible(true);
                t0f.setByte(tsObj, (byte) (show ? 0 : 1));
                note("lockbar clock " + (show ? "shown" : "hidden") + ": " + fieldName + ".t0=" + (show ? 0 : 1));
            } catch (Throwable t) {
                note("lockbar clock setting " + fieldName + " failed: " + unwrap(t));
            }
        }
    }

    private void applyLockbarWaveSetting(Context ctx, LockbarClasses c, Object ojObj, String phase) {
        if (NbarSettings.lockbarWave(ctx)) return;
        disableLockbarWave(c, ojObj, phase);
    }

    private String hostLocation(View host) {
        try {
            int[] loc = new int[2];
            host.getLocationOnScreen(loc);
            return loc[0] + "," + loc[1];
        } catch (Throwable t) {
            return "?";
        }
    }

    private Object lockbarUnitOrNull() {
        return lockbarUnitInstance;
    }

    private Object defaultProxyReturn(Method method) {
        Class<?> rt = method.getReturnType();
        if (rt == Void.TYPE) return null;
        if (rt == Boolean.TYPE) return Boolean.FALSE;
        if (rt == Integer.TYPE) return Integer.valueOf(0);
        if (rt == Long.TYPE) return Long.valueOf(0L);
        if (rt == Float.TYPE) return Float.valueOf(0f);
        if (rt == Double.TYPE) return Double.valueOf(0d);
        if (rt == Short.TYPE) return Short.valueOf((short) 0);
        if (rt == Byte.TYPE) return Byte.valueOf((byte) 0);
        if (rt == Character.TYPE) return Character.valueOf('\0');
        return null;
    }

    private ViewGroup findLockbarComposeContainer(Context ctx) {
        int screenW = ctx.getResources().getDisplayMetrics().widthPixels;
        int screenH = ctx.getResources().getDisplayMetrics().heightPixels;
        int composeId = ctx.getResources().getIdentifier("scene_container_root_composable", "id", "com.android.systemui");
        if (composeId == 0) {
            note("lockbar scene_container_root_composable id not found");
            return null;
        }
        try {
            Class<?> wmg = Class.forName("android.view.WindowManagerGlobal");
            Object inst = wmg.getMethod("getInstance").invoke(null);
            Field f = wmg.getDeclaredField("mViews");
            f.setAccessible(true);
            Object raw = f.get(inst);
            if (!(raw instanceof List)) return null;
            Object[] roots;
            synchronized (raw) {
                roots = ((List<?>) raw).toArray();
            }
            for (Object o : roots) {
                if (!(o instanceof View)) continue;
                View root = (View) o;
                View found = null;
                try {
                    found = root.findViewById(composeId);
                } catch (Throwable ignored) {
                }
                if (!(found instanceof ViewGroup)) continue;
                ViewGroup vg = (ViewGroup) found;
                if (vg.isAttachedToWindow() && vg.isShown()
                        && vg.getWidth() >= screenW * 0.9f
                        && vg.getHeight() >= screenH * 0.9f && vg.getChildCount() > 0) {
                    note("lockbar compose container: " + describeView(vg)
                            + " parent=" + (vg.getParent() instanceof View
                            ? ((View) vg.getParent()).getClass().getName() : String.valueOf(vg.getParent()))
                            + " children=" + vg.getChildCount());
                    return vg;
                }
            }
        } catch (Throwable t) {
            note("findLockbarComposeContainer failed: " + unwrap(t));
        }
        return null;
    }

    private ViewGroup findLockbarLockscreenHost(Context ctx, View kvr) {
        int screenW = ctx.getResources().getDisplayMetrics().widthPixels;
        int screenH = ctx.getResources().getDisplayMetrics().heightPixels;
        int sceneId = ctx.getResources().getIdentifier("scene_window_root", "id", "com.android.systemui");
        int composeId = ctx.getResources().getIdentifier("scene_container_root_composable", "id", "com.android.systemui");
        int wallId = ctx.getResources().getIdentifier("lockscreen_wallpaper", "id", "com.android.systemui");
        int wallContainerId = ctx.getResources().getIdentifier("lockscreen_wallpaper_container", "id", "com.android.systemui");
        note("lockbar lockscreen ids: scene=0x" + Integer.toHexString(sceneId)
                + " compose=0x" + Integer.toHexString(composeId)
                + " wall=0x" + Integer.toHexString(wallId)
                + " wallContainer=0x" + Integer.toHexString(wallContainerId));

        List<View> roots = new ArrayList<>();
        try {
            Class<?> wmg = Class.forName("android.view.WindowManagerGlobal");
            Object inst = wmg.getMethod("getInstance").invoke(null);
            Field f = wmg.getDeclaredField("mViews");
            f.setAccessible(true);
            Object raw = f.get(inst);
            if (raw instanceof List) {
                Object[] arr;
                synchronized (raw) {
                    arr = ((List<?>) raw).toArray();
                }
                for (Object o : arr) {
                    if (o instanceof View) roots.add((View) o);
                }
            }
        } catch (Throwable t) {
            note("lockbar WindowManagerGlobal roots unavailable: " + unwrap(t));
        }
        View kvrRoot = kvr.getRootView();
        boolean hasKvrRoot = false;
        for (View r : roots) if (r == kvrRoot) { hasKvrRoot = true; break; }
        if (kvrRoot != null && !hasKvrRoot) roots.add(kvrRoot);

        ViewGroup best = null;
        int bestScore = -1;
        String bestWhy = "none";
        for (int i = 0; i < roots.size(); i++) {
            View r = roots.get(i);
            note("lockbar root[" + i + "]: " + describeView(r)
                    + " scene=" + (sceneId != 0 && r.findViewById(sceneId) != null));
            View scene = sceneId != 0 ? r.findViewById(sceneId) : null;
            if (scene == null && composeId != 0) scene = r.findViewById(composeId);
            if (scene == null) {
                View wc = wallContainerId != 0 ? r.findViewById(wallContainerId) : null;
                if (wc == null && wallId != 0) wc = r.findViewById(wallId);
                if (wc != null) {
                    ViewParent p = wc.getParent();
                    while (p instanceof ViewGroup) {
                        ViewGroup vg = (ViewGroup) p;
                        if (vg.getWidth() >= screenW * 0.9f && vg.getHeight() >= screenH * 0.9f) {
                            scene = vg;
                            break;
                        }
                        p = vg.getParent();
                    }
                    if (scene == null) scene = wc.getRootView();
                }
            }
            if (scene != null) {
                note("lockbar scene candidate root=" + i + ": " + describeView(scene)
                        + " parent=" + (scene.getParent() instanceof View
                        ? ((View) scene.getParent()).getClass().getName() : String.valueOf(scene.getParent())));
                if (scene instanceof ViewGroup) {
                    ViewGroup vg = (ViewGroup) scene;
                    int score = 0;
                    if (vg.isAttachedToWindow()) score += 10;
                    if (vg.isShown()) score += 20;
                    if (vg.getWidth() >= screenW * 0.9f && vg.getHeight() >= screenH * 0.9f) score += 15;
                    if (sceneId != 0 && vg.getId() == sceneId) score += 5;
                    if (vg.getChildCount() > 0) score += 1;
                    if (score > bestScore) {
                        bestScore = score;
                        best = vg;
                        bestWhy = "scene";
                    }
                }
            }
            if (best == null && r instanceof ViewGroup && r.isShown() && r.isAttachedToWindow()
                    && r.getWidth() >= screenW * 0.9f && r.getHeight() >= screenH * 0.9f
                    && (wallId == 0 || r.findViewById(wallId) != null)) {
                best = (ViewGroup) r;
                bestScore = 1;
                bestWhy = "visible-root-with-wallpaper";
            }
        }
        if (best != null) {
            note("lockbar chosen lockscreen host (" + bestWhy + ", score=" + bestScore + "): " + describeView(best));
        }
        return best;
    }

    private String describeView(View v) {
        if (v == null) return "null";
        String id;
        try {
            int vid = v.getId();
            if (vid == View.NO_ID) {
                id = "no-id";
            } else {
                id = "0x" + Integer.toHexString(vid) + "/" + v.getResources().getResourceEntryName(vid);
            }
        } catch (Throwable t) {
            id = "0x" + Integer.toHexString(v.getId());
        }
        return v.getClass().getName() + " id=" + id
                + " vis=" + v.getVisibility()
                + " shown=" + v.isShown()
                + " att=" + v.isAttachedToWindow()
                + " size=" + v.getWidth() + "x" + v.getHeight();
    }

    private void removeLockbarInsetsListener(LockbarClasses c, Object ojObj) {
        if (!(ojObj instanceof View)) return;
        View ojView = (View) ojObj;
        Object listener;
        try {
            listener = getField(c.oj, ojObj, "O0");
        } catch (Throwable t) {
            note("lockbar read O0 failed: " + unwrap(t));
            return;
        }
        if (listener == null) return;
        try {
            Class<?> iface = Class.forName("android.view.ViewTreeObserver$OnComputeInternalInsetsListener");
            Method rm = android.view.ViewTreeObserver.class.getDeclaredMethod(
                    "removeOnComputeInternalInsetsListener", iface);
            rm.setAccessible(true);
            rm.invoke(ojView.getViewTreeObserver(), listener);
        } catch (Throwable t) {
            note("lockbar remove insets listener failed: " + unwrap(t));
        }
        try {
            // The listener was registered on oj's floating observer before it
            // was attached. Drop that observer so it never merges into the
            // lockscreen window's ViewTreeObserver and cannot restrict the
            // whole lockscreen's touchable region. O0 stays non-null so
            // OneFluid's m1() never registers it again.
            Field ff = View.class.getDeclaredField("mFloatingTreeObserver");
            ff.setAccessible(true);
            if (ff.get(ojView) != null) {
                ff.set(ojView, null);
            }
        } catch (Throwable t) {
            note("lockbar clear floating VTO failed: " + unwrap(t));
        }
    }

    private void clearLockbarBitmap(LockbarClasses c, Object ojObj, String name, String phase) {
        try {
            Field f = c.oj.getDeclaredField(name);
            f.setAccessible(true);
            if (f.get(ojObj) != null) {
                f.set(ojObj, null);
                note("lockbar wave cleared oj." + name + "(" + phase + ")");
            }
        } catch (Throwable t) {
            note("lockbar clear oj." + name + " failed: " + unwrap(t));
        }
    }

    private void disableLockbarWave(LockbarClasses c, Object ojObj, String phase) {
        try {
            Field jf = c.n8.getDeclaredField("j");
            jf.setAccessible(true);
            Field df = c.n8.getDeclaredField("d");
            df.setAccessible(true);
            Field ef = c.n8.getDeclaredField("e");
            ef.setAccessible(true);
            boolean wasJ = jf.getBoolean(null);
            Object oldD = df.get(null);
            Object oldE = ef.get(null);
            if (!wasJ) jf.setBoolean(null, true);
            if (oldD != null) df.set(null, null);
            if (oldE != null) ef.set(null, null);
            if (!wasJ || oldD != null || oldE != null) {
                note("lockbar wave disabled(" + phase + "): j=" + jf.getBoolean(null)
                        + " d=" + df.get(null) + " e=" + ef.get(null));
            }
            // lbbend=0 makes oj.X0() return before capturing the screen, but
            // clear any already-captured bend bitmaps just in case the setting
            // was changed after the first capture.
            clearLockbarBitmap(c, ojObj, "D0", phase);
            clearLockbarBitmap(c, ojObj, "E0", phase);
            clearLockbarBitmap(c, ojObj, "V1", phase);
            clearLockbarBitmap(c, ojObj, "W1", phase);
        } catch (Throwable t) {
            note("lockbar wave disable failed: " + unwrap(t));
        }
    }

    private ViewGroup findShownLockbarHost(View kvr) {
        ViewParent parent = kvr.getParent();
        int depth = 0;
        while (parent instanceof ViewGroup && depth < 12) {
            ViewGroup vg = (ViewGroup) parent;
            note("lockbar ancestor[" + depth + "]: " + vg.getClass().getName()
                    + " id=0x" + Integer.toHexString(vg.getId())
                    + " vis=" + vg.getVisibility() + " shown=" + vg.isShown()
                    + " att=" + vg.isAttachedToWindow()
                    + " size=" + vg.getWidth() + "x" + vg.getHeight());
            if (vg.isShown() && vg.isAttachedToWindow() && vg.getWidth() > 0 && vg.getHeight() > 0) {
                return vg;
            }
            parent = vg.getParent();
            depth++;
        }
        return null;
    }

    private void setAnchorMargins(ViewGroup.LayoutParams lp, int dx, int dy) {
        if (lp instanceof ViewGroup.MarginLayoutParams) {
            ViewGroup.MarginLayoutParams mlp = (ViewGroup.MarginLayoutParams) lp;
            mlp.leftMargin += dx;
            mlp.topMargin += dy;
        }
    }

    private ViewGroup.LayoutParams makeBarLayoutParams(LockbarClasses c, ViewGroup host, int w, int h) {
        if (host.getClass().getName().contains("ConstraintLayout")) {
            try {
                return makeConstraintParams(c, host, w, h);
            } catch (Throwable t) {
                note("lockbar bar ConstraintLayout LP failed: " + t);
            }
        }
        if (host instanceof FrameLayout) {
            return new FrameLayout.LayoutParams(w, h);
        }
        return new ViewGroup.LayoutParams(w, h);
    }

    private ViewGroup.LayoutParams makeConstraintParams(LockbarClasses c, View kvr, int w, int h) {
        try {
            ClassLoader loader = kvr.getClass().getClassLoader();
            Class<?> lpc = Class.forName("androidx.constraintlayout.widget.ConstraintLayout$LayoutParams", false, loader);
            Constructor<?> ctor = lpc.getConstructor(int.class, int.class);
            ViewGroup.LayoutParams lp = (ViewGroup.LayoutParams) ctor.newInstance(w, h);
            setIntFieldIfExists(lp, "leftToLeft", 0);
            setIntFieldIfExists(lp, "topToTop", 0);
            note("lockbar anchor LP=" + lp.getClass().getName() + " w=" + lp.width + " h=" + lp.height);
            return lp;
        } catch (Throwable t) {
            note("lockbar ConstraintLayout LP failed: " + t + "; using generated default");
        }
        try {
            Method gen = ViewGroup.class.getDeclaredMethod("generateDefaultLayoutParams");
            gen.setAccessible(true);
            ViewGroup.LayoutParams lp = (ViewGroup.LayoutParams) gen.invoke(kvr);
            lp.width = w;
            lp.height = h;
            setIntFieldIfExists(lp, "leftToLeft", 0);
            setIntFieldIfExists(lp, "topToTop", 0);
            return lp;
        } catch (Throwable t) {
            note("lockbar generated LP failed: " + t + "; using MarginLayoutParams");
            ViewGroup.MarginLayoutParams lp = new ViewGroup.MarginLayoutParams(w, h);
            return lp;
        }
    }

    private static Field lockbarField(Class<?> cls, String name) throws Exception {
        Field f = cls.getDeclaredField(name);
        f.setAccessible(true);
        return f;
    }

    private static Object lockbarGet(Object target, String name) throws Exception {
        return lockbarField(target.getClass(), name).get(target);
    }

    private static boolean lockbarGetBool(Object target, String name) throws Exception {
        return lockbarField(target.getClass(), name).getBoolean(target);
    }

    private static void lockbarSetBool(Object target, String name, boolean value) {
        try {
            lockbarField(target.getClass(), name).setBoolean(target, value);
        } catch (Throwable ignored) {
        }
    }

    private static float lockbarGetFloat(Object target, String name) throws Exception {
        return lockbarField(target.getClass(), name).getFloat(target);
    }

    private static void lockbarSetFloat(Object target, String name, float value) throws Exception {
        lockbarField(target.getClass(), name).setFloat(target, value);
    }

    private static void lockbarSet(Object target, String name, Object value) throws Exception {
        lockbarField(target.getClass(), name).set(target, value);
    }

    /**
     * True for a simple tap on the media pill (not a transport-button tap).
     * OneFluid's oj would otherwise enter its fullscreen f3/fk player page
     * (wave background + clock); we swap that for the compact notification card.
     */
    private static boolean isLockbarFullscreenGuardTap(View ojView, MotionEvent ev,
            float downX, float downY) {
        try {
            float dx = ev.getX() - downX;
            float dy = ev.getY() - downY;
            float slop = ViewConfiguration.get(ojView.getContext()).getScaledTouchSlop();
            if (Math.hypot(dx, dy) > slop * 1.5f) return false;
            if (!lockbarGetBool(ojView, "T")) return false;
            if (lockbarGetBool(ojView, "E") || lockbarGetBool(ojView, "F2")
                    || lockbarGetBool(ojView, "f3")) return false;
            Object q = lockbarGet(ojView, "Q");
            if (q == null) return false;
            if (!lockbarGetBool(q, "l")) return false;
            if (lockbarGet(q, "n") == null) return false;
            Method a0 = ojView.getClass().getDeclaredMethod("a0", float.class, float.class);
            a0.setAccessible(true);
            if (!Boolean.TRUE.equals(a0.invoke(ojView, ev.getX(), ev.getY()))) return false;
            return true;
        } catch (Throwable t) {
            Log.i(TAG, "lockbar fullscreen guard check failed: " + Log.getStackTraceString(t));
            return false;
        }
    }

    private static void openLockbarMediaCard(View v) {
        try {
            Class<?> cls = v.getClass();
            Object q = lockbarGet(v, "Q");
            if (q == null) return;
            Object controller = lockbarGet(q, "n");
            if (!lockbarGetBool(q, "l") || controller == null) return;
            float density = lockbarGetFloat(v, "c");
            if (density <= 0f) return;
            lockbarSet(v, "I2", q);
            lockbarField(cls, "F2").setBoolean(v, true);
            lockbarSetFloat(v, "B2", 1.0f);
            lockbarField(cls, "G2").setBoolean(v, false);
            Object z2Obj = lockbarGet(v, "Z2");
            Object y2Obj = lockbarGet(v, "Y2");
            if (z2Obj instanceof TextPaint && y2Obj instanceof TextPaint) {
                TextPaint z2 = (TextPaint) z2Obj;
                TextPaint y2 = (TextPaint) y2Obj;
                Typeface base = Typeface.create("sec", 0);
                // OneFluid draws the title with Y2 (16dp semibold) and the
                // subtitle/time with Z2 (11dp regular).
                y2.setTypeface(Typeface.create(base, 600, false));
                y2.setTextSize(density * 16.0f);
                z2.setTypeface(Typeface.create(base, 400, false));
                z2.setTextSize(density * 11.0f);
            }
            int width = v.getWidth();
            lockbarSetFloat(v, "C2", Math.min(width - 24f * density, density * 420f));
            float hField = lockbarGetFloat(v, "h");
            float jField = lockbarGetFloat(v, "j");
            lockbarSetFloat(v, "E2", (jField / 2f) + hField);
            try {
                Method e0 = cls.getDeclaredMethod("E0");
                e0.setAccessible(true);
                e0.invoke(v);
            } catch (Throwable ignored) {
            }
            try {
                Method o1 = cls.getDeclaredMethod("o1");
                o1.setAccessible(true);
                o1.invoke(v);
            } catch (Throwable ignored) {
            }
            float d2 = Math.min(density * 184f, hField - v.getHeight() * 0.18f);
            lockbarSetFloat(v, "D2", d2);
            Class<?> jjCls = Class.forName("jj", false, cls.getClassLoader());
            Constructor<?> ctor = jjCls.getDeclaredConstructor(Object.class, byte.class);
            ctor.setAccessible(true);
            Object jjObj = ctor.newInstance(v, (byte) 0);
            lockbarSet(v, "Q2", jjObj);
            lockbarSet(v, "P2", controller);
            Object handler = lockbarGet(v, "e");
            try {
                ((MediaController) controller).registerCallback(
                        (MediaController.Callback) jjObj, (Handler) handler);
            } catch (Throwable ignored) {
            }
            v.performHapticFeedback(4);
            try {
                Method x0 = cls.getDeclaredMethod("X0", long.class);
                x0.setAccessible(true);
                x0.invoke(v, 34L);
            } catch (Throwable ignored) {
            }
            try {
                Method m1 = cls.getDeclaredMethod("m1");
                m1.setAccessible(true);
                m1.invoke(v);
            } catch (Throwable ignored) {
            }
            v.invalidate();
            Log.i(TAG, "lockbar: compact media card opened instead of fullscreen player");
        } catch (Throwable t) {
            Log.i(TAG, "lockbar compact media card failed: " + Log.getStackTraceString(t));
        }
    }

    private void setField(Object obj, Class<?> clazz, String name, Object value) throws Exception {
        Field f = clazz.getDeclaredField(name);
        f.setAccessible(true);
        f.set(obj, value);
    }

    private void setLongField(Object obj, Class<?> clazz, String name, long value) throws Exception {
        Field f = clazz.getDeclaredField(name);
        f.setAccessible(true);
        f.setLong(obj, value);
    }

    private void setDoubleField(Object obj, Class<?> clazz, String name, double value) throws Exception {
        Field f = clazz.getDeclaredField(name);
        f.setAccessible(true);
        f.setDouble(obj, value);
    }

    private void setIntFieldIfExists(Object obj, String name, int value) {
        try {
            Field f = obj.getClass().getField(name);
            f.setInt(obj, value);
        } catch (Throwable ignored) {
        }
    }

    private String lockbarSummary(LockbarClasses c, Object ojObj) {
        StringBuilder sb = new StringBuilder();
        sb.append("R3=").append(fieldString(c.oj, ojObj, "R3"))
                .append(" T=").append(fieldString(c.oj, ojObj, "T"))
                .append(" P=").append(fieldString(c.oj, ojObj, "P"))
                .append(" r2=").append(fieldString(c.oj, ojObj, "r2"))
                .append(" S0=").append(fieldString(c.oj, ojObj, "S0"))
                .append(" E=").append(fieldString(c.oj, ojObj, "E"))
                .append(" F2=").append(fieldString(c.oj, ojObj, "F2"))
                .append(" f3=").append(fieldString(c.oj, ojObj, "f3"))
                .append(" U2=").append(fieldString(c.oj, ojObj, "U2"))
                .append(" f4=").append(fieldString(c.oj, ojObj, "f4"))
                .append(" f=").append(fieldString(c.oj, ojObj, "f"))
                .append(" Q3=").append(fieldString(c.oj, ojObj, "Q3"))
                .append(" g/h/i/j=").append(fieldString(c.oj, ojObj, "g")).append('/')
                .append(fieldString(c.oj, ojObj, "h")).append('/')
                .append(fieldString(c.oj, ojObj, "i")).append('/')
                .append(fieldString(c.oj, ojObj, "j"))
                .append(" h0=").append(fieldString(c.oj, ojObj, "h0"))
                .append(" O3=").append(fieldString(c.oj, ojObj, "O3"))
                .append(" Q=").append(fieldString(c.oj, ojObj, "Q"))
                .append(" pj.f=").append(staticString(c.pj, "f"));
        return sb.toString();
    }

    private void logLockbarState(String phase, Context ctx, LockbarClasses c, Object ojObj) {
        try {
            StringBuilder sb = new StringBuilder("lockbar state[").append(phase).append("]: ");
            if (ojObj instanceof View) {
                View v = (View) ojObj;
                sb.append("attached=").append(v.isAttachedToWindow())
                        .append(" vis=").append(v.getVisibility())
                        .append(" size=").append(v.getWidth()).append('x').append(v.getHeight())
                        .append(" alpha=").append(v.getAlpha());
                if (v.getParent() instanceof ViewGroup) {
                    ViewGroup p = (ViewGroup) v.getParent();
                    sb.append(" parent=").append(p.getClass().getSimpleName())
                            .append(" idx=").append(p.indexOfChild(v)).append('/').append(p.getChildCount())
                            .append(" z=").append(v.getZ());
                }
            } else {
                sb.append("not-a-view");
            }
            sb.append(" R3=").append(fieldString(c.oj, ojObj, "R3"))
                    .append(" T=").append(fieldString(c.oj, ojObj, "T"))
                    .append(" P=").append(fieldString(c.oj, ojObj, "P"))
                    .append(" g/h/i/j=").append(fieldString(c.oj, ojObj, "g")).append('/')
                    .append(fieldString(c.oj, ojObj, "h")).append('/')
                    .append(fieldString(c.oj, ojObj, "i")).append('/')
                    .append(fieldString(c.oj, ojObj, "j"))
                    .append(" gates[").append(lockbarGates(c, ojObj)).append(']')
                    .append(" f4=").append(fieldString(c.oj, ojObj, "f4"))
                    .append(" h4=").append(fieldString(c.oj, ojObj, "h4"))
                    .append(" f=").append(fieldString(c.oj, ojObj, "f"))
                    .append(" S3=").append(fieldString(c.oj, ojObj, "S3"))
                    .append(" U=").append(fieldString(c.oj, ojObj, "U"))
                    .append(" H4=").append(fieldString(c.oj, ojObj, "H4"))
                    .append(" Q3=").append(fieldString(c.oj, ojObj, "Q3"))
                    .append(" h0=").append(fieldString(c.oj, ojObj, "h0"))
                    .append(" O3=").append(fieldString(c.oj, ojObj, "O3"))
                    .append(" L2=").append(fieldString(c.oj, ojObj, "L2"))
                    .append(" Q=").append(fieldString(c.oj, ojObj, "Q"))
                    .append(" pj.cSame=").append(staticString(c.pj, "c").equals(String.valueOf(ojObj)))
                    .append(" pj.f=").append(staticString(c.pj, "f"))
                    .append(" wave[d=").append(staticString(c.n8, "d"))
                    .append(" e=").append(staticString(c.n8, "e"))
                    .append(" j=").append(staticString(c.n8, "j"))
                    .append(" bendD0=").append(fieldString(c.oj, ojObj, "D0"))
                    .append(" bendE0=").append(fieldString(c.oj, ojObj, "E0")).append(']');
            try {
                Field n3f = c.oj.getDeclaredField("N3");
                n3f.setAccessible(true);
                Object n3 = n3f.get(ojObj);
                if (n3 instanceof View) {
                    View av = (View) n3;
                    int[] loc = new int[2];
                    av.getLocationOnScreen(loc);
                    sb.append(" N3=").append(av.getClass().getSimpleName())
                            .append(" ").append(av.getWidth()).append('x').append(av.getHeight())
                            .append("@").append(loc[0]).append(',').append(loc[1])
                            .append(" vis=").append(av.getVisibility())
                            .append(" att=").append(av.isAttachedToWindow());
                }
            } catch (Throwable ignored) {
            }
            note(sb.toString());
        } catch (Throwable t) {
            note("logLockbarState failed: " + t);
        }
    }

    private String lockbarGates(LockbarClasses c, Object ojObj) {
        StringBuilder sb = new StringBuilder();
        sb.append("c=").append(invokeStatic(c.pj, "c"))
                .append(" d=").append(invokeStatic(c.pj, "d"))
                .append(" n=").append(invokeStatic(c.pj, "n"))
                .append(" f=").append(invokeStatic(c.pj, "f"))
                .append(" j=").append(invokeStatic(c.pj, "j"))
                .append(" o=").append(invokeStatic(c.pj, "o"))
                .append(" l=").append(invokeStatic(c.pj, "l"))
                .append(" pj.d=").append(staticString(c.pj, "d"));
        try {
            Object q = getField(c.oj, ojObj, "Q");
            if (q != null) {
                sb.append(" Q.d=").append(getField(q, "d"))
                        .append(" Q.e=").append(getField(q, "e"))
                        .append(" Q.r=").append(getField(q, "r"));
            }
            Object w = getField(c.oj, ojObj, "W");
            if (w instanceof View) {
                View wv = (View) w;
                ViewParent wp = wv.getParent();
                sb.append(" W.parentShown=")
                        .append(wp instanceof View ? ((View) wp).isShown() : "nonview")
                        .append(" W.loc=");
                int[] loc = new int[2];
                wv.getLocationOnScreen(loc);
                sb.append(loc[0]).append(',').append(loc[1]);
            }
        } catch (Throwable t) {
            sb.append(" gate-extra-err=").append(unwrap(t));
        }
        return sb.toString();
    }

    private String invokeStatic(Class<?> clazz, String name) {
        try {
            Method m = clazz.getMethod(name);
            m.setAccessible(true);
            return String.valueOf(m.invoke(null));
        } catch (Throwable t) {
            return "<" + unwrap(t) + ">";
        }
    }

    private Object getField(Object obj, String name) throws Exception {
        Field f = obj.getClass().getDeclaredField(name);
        f.setAccessible(true);
        return f.get(obj);
    }

    private Object getField(Class<?> clazz, Object obj, String name) throws Exception {
        Field f = clazz.getDeclaredField(name);
        f.setAccessible(true);
        return f.get(obj);
    }

    private void fail(Context ctx, String stateKey, String reason) {
        note("FAIL " + stateKey + ": " + reason);
        putGlobalString(ctx, stateKey, "failed: " + reason);
    }

    private String unwrap(Throwable t) {
        Throwable cur = t;
        while (cur.getCause() != null && (cur instanceof java.lang.reflect.InvocationTargetException
                || cur instanceof ExceptionInInitializerError)) {
            cur = cur.getCause();
        }
        return cur.getClass().getSimpleName() + ": " + cur.getMessage();
    }

    private String staticString(Class<?> clazz, String name) {
        try {
            Field f = clazz.getDeclaredField(name);
            f.setAccessible(true);
            return String.valueOf(f.get(null));
        } catch (Throwable t) {
            return "<" + t + ">";
        }
    }

    private String fieldString(Class<?> clazz, Object obj, String name) {
        try {
            Field f = clazz.getDeclaredField(name);
            f.setAccessible(true);
            return String.valueOf(f.get(obj));
        } catch (Throwable t) {
            return "<" + t + ">";
        }
    }


    // -------------------------------------------------------- render hooks: marquee / lockbar pill / idle bar / AOD

    private static Field findFieldOrNull(Class<?> cls, String name) {
        try {
            Field f = cls.getDeclaredField(name);
            f.setAccessible(true);
            return f;
        } catch (Throwable t) {
            return null;
        }
    }

    private static Method findMethodOrNull(Class<?> cls, String name, Class<?>... params) {
        try {
            Method m = cls.getDeclaredMethod(name, params);
            m.setAccessible(true);
            return m;
        } catch (Throwable t) {
            return null;
        }
    }

    private void installBlurHooks(ClassLoader cl) {
        if (!BLUR_HOOKS_INSTALLED.compareAndSet(false, true)) return;
        note("blur hooks: installing");
        try {
            Class<?> gzCls = Class.forName("gz", false, cl);
            Method gzA = findMethodOrNull(gzCls, "a");
            if (gzA != null) {
                hook(gzA).intercept(chain -> Boolean.FALSE);
                note("blur hooks: gz.a forced false in " + gzCls.getName());
            } else {
                note("blur hooks: gz.a not found");
            }
        } catch (Throwable t) {
            note("blur hooks gz failed: " + t);
        }
        try {
            Class<?> gxCls = Class.forName("gx", false, cl);
            Method r1 = findMethodOrNull(gxCls, "r1");
            if (r1 != null) {
                hook(r1).intercept(chain -> Boolean.FALSE);
                note("blur hooks: gx.r1 forced false");
            }
            Method p1 = findMethodOrNull(gxCls, "p1");
            if (p1 != null) {
                hook(p1).intercept(chain -> Boolean.FALSE);
                note("blur hooks: gx.p1 forced false");
            }
        } catch (Throwable t) {
            note("blur hooks gx failed: " + t);
        }
        try {
            Class<?> uwCls = Class.forName("uw", false, cl);
            Field xf = findFieldOrNull(uwCls, "X");
            if (xf != null) {
                fluidUwXField = xf;
                note("blur hooks: uw.X captured");
            } else {
                note("blur hooks: uw.X not found");
            }
            Method uwh = findMethodOrNull(uwCls, "h", Canvas.class, Path.class, RectF.class,
                    float.class, int.class, int.class, float.class, float.class, float.class,
                    float.class, long.class);
            if (uwh != null) {
                hook(uwh).intercept(chain -> handleUwH(chain));
            }
            // Now Bar's normal (non-attached) pill draws its material through
            // uw.e -> f -> g (cached RenderNode). Without hooking this too,
            // OneFluid keeps painting its milky gradient over the live blur.
            Method uwe = findMethodOrNull(uwCls, "e", Canvas.class, RectF.class,
                    float.class, int.class, int.class, float.class, float.class,
                    float.class, float.class);
            if (uwe != null) {
                hook(uwe).intercept(chain -> handleUwE(chain));
            }
            note("blur hooks: uw.h=" + (uwh != null) + " uw.e=" + (uwe != null));
        } catch (Throwable t) {
            note("blur hooks uw failed: " + t);
        }
    }

    private void installOjRenderHooks(Class<?> ojClass) {
        if (!LOCKBAR_RENDER_HOOKS_INSTALLED.compareAndSet(false, true)) return;
        try {
            ClassLoader cl = ojClass.getClassLoader();
            installBlurHooks(cl);
            Method onDraw = findMethodOrNull(ojClass, "onDraw", Canvas.class);
            if (onDraw != null) {
                hook(onDraw).intercept(chain -> handleOjOnDraw(chain));
            }
            Class<?> siClass = Class.forName("si", false, cl);
            Method k0 = findMethodOrNull(ojClass, "k0", Canvas.class, siClass, float.class,
                    float.class, float.class, float.class);
            if (k0 != null) {
                hook(k0).intercept(chain -> {
                    if (lineGlassSuppressed) return null;
                    return chain.proceed();
                });
            }
            Class<?> fkClass = null;
            try {
                fkClass = Class.forName("fk", false, cl);
            } catch (Throwable ignored) {
            }
            final Method i1 = findMethodOrNull(ojClass, "i1", Canvas.class, TextPaint.class,
                    String.class, float.class, float.class, float.class, int.class, float.class, int.class);
            lockbarI1Method = i1;
            lockbarJ1Method = findMethodOrNull(ojClass, "j1", boolean.class);
            lockbarV0Method = findMethodOrNull(ojClass, "V0", siClass);
            lockbarCloseMediaCardMethod = findMethodOrNull(ojClass, "u");
            lockbarCloseListMethod = findMethodOrNull(ojClass, "v");
            if (i1 != null) {
                hook(i1).intercept(chain -> handleOjI1(chain));
            }
            Method m0 = findMethodOrNull(ojClass, "m0", float.class, float.class, float.class,
                    float.class, int.class, int.class, siClass, Canvas.class);
            if (m0 != null) {
                hook(m0).intercept(chain -> handleOjM0(chain));
            }
            Method iZero = findMethodOrNull(ojClass, "I0", Canvas.class, Bitmap.class,
                    float.class, float.class, float.class, float.class);
            if (iZero != null) {
                hook(iZero).intercept(chain -> {
                    if (lineGlassSuppressed) return null;
                    return chain.proceed();
                });
            }
            Method eDraw = findMethodOrNull(ojClass, "E", Canvas.class, Drawable.class,
                    boolean.class, float.class, float.class, float.class, float.class, int.class);
            if (eDraw != null) {
                hook(eDraw).intercept(chain -> {
                    if (lineGlassSuppressed) return null;
                    return chain.proceed();
                });
            }
            if (fkClass != null) {
                Method fkq = findMethodOrNull(fkClass, "q", Canvas.class, Paint.class, RectF.class,
                        int.class, float.class, float.class, float.class, int.class, float.class);
                if (fkq != null) {
                    hook(fkq).intercept(chain -> {
                        if (COLLAPSED_PILL_DEPTH.get() > 0 || lineGlassSuppressed) return null;
                        return chain.proceed();
                    });
                }
                Method fkp = findMethodOrNull(fkClass, "p", Canvas.class, float.class, int.class,
                        int.class, RectF.class, float.class, float.class);
                if (fkp != null) {
                    hook(fkp).intercept(chain -> {
                        if (lineGlassSuppressed) return null;
                        return chain.proceed();
                    });
                }
                Method fko = findMethodOrNull(fkClass, "o", Canvas.class, float.class, int.class,
                        int.class, RectF.class, float.class);
                if (fko != null) {
                    hook(fko).intercept(chain -> {
                        if (lineGlassSuppressed) return null;
                        return chain.proceed();
                    });
                }
            }
            Method p1 = findMethodOrNull(ojClass, "p1");
            if (p1 != null) {
                hook(p1).intercept(chain -> {
                    handleOjAodWake(chain.getThisObject());
                    return null;
                });
            }
            Method yMethod = findMethodOrNull(ojClass, "Y");
            if (yMethod != null) {
                // OneFluid's screen-off AOD path parks the Lockbar (f4/h4, R3=false)
                // and may start its own AOD clock window. Keep the pill active and
                // steady across AOD instead, and close any expanded form with
                // OneFluid's own spring animation before the base pill morphs.
                hook(yMethod).intercept(chain -> {
                    triggerLockbarAodCollapse(chain.getThisObject(), true);
                    return null;
                });
            }
            Method f0Method = findMethodOrNull(ojClass, "F0");
            if (f0Method != null) {
                hook(f0Method).intercept(chain -> {
                    Object self = chain.getThisObject();
                    if (self == lockbarOjView && lockbarAodCollapseActive) {
                        return null;
                    }
                    return chain.proceed();
                });
            }
            if (lockbarJ1Method != null) {
                hook(lockbarJ1Method).intercept(chain -> {
                    Object self = chain.getThisObject();
                    Object[] a = chain.getArgs().toArray();
                    if (self == lockbarOjView && !isInteractiveScreen() && isLockbarShowOnAod()) {
                        triggerLockbarAodCollapse(self, false);
                    }
                    boolean interactiveArg = a.length > 0 && Boolean.TRUE.equals(a[0]);
                    if (!interactiveArg && self == lockbarOjView && !isInteractiveScreen()
                            && isLockbarShowOnAod()) {
                        // OneFluid stops its tick and calls j1(false) once the screen is
                        // non-interactive, which deactivates the Lockbar and later replays
                        // the bounce. Treat doze/AOD as active while AOD display is enabled.
                        a[0] = Boolean.TRUE;
                        return chain.proceed(a);
                    }
                    return chain.proceed();
                });
            }
            Method gDraw = findMethodOrNull(ojClass, "G", Canvas.class, double.class, int.class, float.class);
            if (gDraw != null) {
                hook(gDraw).intercept(chain -> {
                    Object self = chain.getThisObject();
                    boolean shifted = false;
                    float savedE2 = 0f;
                    try {
                        if (lockbarGetBool(self, "F2")) {
                            float density = lockbarGetFloat(self, "c");
                            savedE2 = lockbarGetFloat(self, "E2");
                            if (density > 0f) {
                                lockbarSetFloat(self, "E2", savedE2 - 12f * density);
                                shifted = true;
                            }
                        }
                    } catch (Throwable ignored) {
                    }
                    try {
                        return chain.proceed();
                    } finally {
                        if (shifted) {
                            try {
                                lockbarSetFloat(self, "E2", savedE2);
                            } catch (Throwable ignored) {
                            }
                        }
                    }
                });
            }
            note("lockbar render hooks installed: m0=" + (m0 != null)
                    + " i1=" + (i1 != null) + " fk.q=" + (fkClass != null) + " p1=" + (p1 != null)
                    + " G=" + (gDraw != null) + " j1=" + (lockbarJ1Method != null)
                    + " Y=" + (yMethod != null) + " onDraw=" + (onDraw != null)
                    + " k0=" + (k0 != null));
        } catch (Throwable t) {
            note("lockbar render hooks failed: " + Log.getStackTraceString(t));
        }
    }

    private static boolean isLockbarLinesSetting() {
        if (!lockbarLinesFlagReady) refreshLockbarLinesFlag();
        return lockbarLinesFlag;
    }

    private static boolean isLockbarShowOnAod() {
        if (!lockbarLinesFlagReady) refreshLockbarLinesFlag();
        return lockbarShowOnAodFlag;
    }

    private static boolean isLockbarLinesNothingos() {
        if (!lockbarLinesFlagReady) refreshLockbarLinesFlag();
        return lockbarLinesNothingosFlag;
    }

    private static boolean isLockbarLinesEffective() {
        if (!lockbarLinesFlagReady) refreshLockbarLinesFlag();
        return lockbarLinesFlag && lockbarShowOnAodFlag && !isInteractiveScreen();
    }

    private static float springEase(float t) {
        if (t <= 0f) return 0f;
        if (t >= 1f) return 1f;
        // Smooth quintic ease-in-out: no overshoot, clean glass morph.
        return t * t * t * (t * (t * 6f - 15f) + 10f);
    }

    private static float currentLineProgress() {
        boolean target = lineVisualTargetReady ? lineVisualTarget : isLockbarLinesEffective();
        if (!lineAnimActive) return target ? 1f : 0f;
        long elapsed = SystemClock.uptimeMillis() - lineAnimStartMs;
        float t = Math.max(0f, Math.min(1f, elapsed / (float) LINE_ANIM_DURATION_MS));
        float eased = springEase(t);
        float to = target ? 1f : 0f;
        float p = lineAnimFrom + (to - lineAnimFrom) * eased;
        if (t >= 1f) {
            lineAnimActive = false;
            return to;
        }
        return p;
    }

    private static void updateLineVisualTarget(boolean target, boolean animate) {
        if (lineVisualTargetReady && target == lineVisualTarget) return;
        boolean changed = lineVisualTargetReady;
        if (animate && changed) {
            lineAnimFrom = currentLineProgress();
            lineAnimStartMs = SystemClock.uptimeMillis();
            lineAnimActive = true;
        } else {
            lineAnimActive = false;
        }
        lineVisualTarget = target;
        lineVisualTargetReady = true;
        if (changed) Log.i(TAG, "lockbar line visual target -> " + target);
    }

    private static void applyLockbarLinesFlag(boolean v, boolean animate) {
        if (lockbarLinesFlagReady && v == lockbarLinesFlag) return;
        boolean changed = lockbarLinesFlagReady;
        lockbarLinesFlag = v;
        lockbarLinesFlagReady = true;
        if (lockbarOjView != null) lockbarOjView.invalidate();
        if (lockbarCurrentHost != null) lockbarCurrentHost.invalidate();
        if (changed) Log.i(TAG, "lockbar lines setting -> " + v);
    }

    private static synchronized void refreshLockbarLinesFlag() {
        Context ctx = bridgeContext;
        if (ctx == null) return;
        try {
            boolean v = NbarSettings.lockbarLines(ctx);
            boolean aod = NbarSettings.lockbarShowOnAod(ctx);
            boolean nothing = NbarSettings.lockbarLinesNothingos(ctx);
            boolean first = !lockbarLinesFlagReady;
            if (!first && v == lockbarLinesFlag && aod == lockbarShowOnAodFlag
                    && nothing == lockbarLinesNothingosFlag) return;
            lockbarLinesFlag = v;
            lockbarShowOnAodFlag = aod;
            lockbarLinesNothingosFlag = nothing;
            lockbarLinesFlagReady = true;
            if (!first) {
                if (lockbarOjView != null) lockbarOjView.invalidate();
                if (lockbarCurrentHost != null) lockbarCurrentHost.invalidate();
                Log.i(TAG, "lockbar settings lines=" + v + " showOnAod=" + aod
                        + " nothingos=" + nothing);
            }
        } catch (Throwable t) {
            if (!lockbarLinesErrorLogged) {
                lockbarLinesErrorLogged = true;
                Log.i(TAG, "lockbar lines refresh failed: " + t);
            }
        }
    }

    private static boolean isLockbarExpanded(Object oj) {
        if (oj == null) return false;
        try {
            if (lockbarGetBool(oj, "E")) return true;
        } catch (Throwable ignored) {
        }
        try {
            if (lockbarGetBool(oj, "F2")) return true;
        } catch (Throwable ignored) {
        }
        try {
            if (lockbarGetBool(oj, "f3")) return true;
        } catch (Throwable ignored) {
        }
        return false;
    }

    private static boolean hasLockbarActiveContent(Object oj) {
        if (oj == null) return false;
        try {
            if (lockbarGet(oj, "Q") != null) return true;
        } catch (Throwable ignored) {
        }
        return isLockbarExpanded(oj);
    }

    /**
     * True while any Lockbar expanded form is open or still running its
     * OneFluid close spring (F2 card A2, fullscreen f3/d3, E list s[]).
     */
    private static boolean isLockbarExpandedAnimating(Object oj) {
        if (isLockbarExpanded(oj)) return true;
        if (oj == null) return false;
        try {
            Object a2 = lockbarGet(oj, "A2");
            if (a2 != null) {
                float b = lockbarGetFloat(a2, "b");
                float c = lockbarGetFloat(a2, "c");
                if (b >= 0.002f || Math.abs(c) >= 0.02f) return true;
            }
        } catch (Throwable ignored) {
        }
        try {
            Object d3 = lockbarGet(oj, "d3");
            if (d3 != null && lockbarGetFloat(d3, "b") > 0.0005f) return true;
        } catch (Throwable ignored) {
        }
        try {
            Object sObj = lockbarGet(oj, "s");
            Object pObj = lockbarGet(oj, "p");
            int p = pObj instanceof Number ? ((Number) pObj).intValue() : 0;
            if (sObj instanceof Object[] && p > 0) {
                Object[] arr = (Object[]) sObj;
                int n = Math.min(p, arr.length);
                for (int i = 0; i < n; i++) {
                    Object s = arr[i];
                    if (s == null) continue;
                    float b = lockbarGetFloat(s, "b");
                    float c = lockbarGetFloat(s, "c");
                    if (b > 0.02f || Math.abs(c) > 0.05f) return true;
                }
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    /**
     * When the screen turns off with an expanded Lockbar form open, run
     * OneFluid's own close animation (u() for the F2 card, v() for the E list,
     * d3 decay for f3) instead of F0()'s instant spring reset.
     */
    private static void triggerLockbarAodCollapse(Object oj, boolean force) {
        if (oj == null) return;
        if (lockbarOjView != null && oj != lockbarOjView) return;
        if (!isLockbarShowOnAod()) return;
        if (!force && isInteractiveScreen()) return;
        if (lockbarAodCollapseActive) return;
        try {
            boolean e = lockbarGetBool(oj, "E");
            boolean f2 = lockbarGetBool(oj, "F2");
            boolean f3 = lockbarGetBool(oj, "f3");
            if (!e && !f2 && !f3) {
                if (isLockbarExpandedAnimating(oj)) {
                    lockbarAodCollapseActive = true;
                    lockbarAodCollapseStartMs = SystemClock.uptimeMillis();
                    Log.i(TAG, "lockbar AOD collapse watch (native anim active)");
                }
                return;
            }
            lockbarAodCollapseActive = true;
            lockbarAodCollapseStartMs = SystemClock.uptimeMillis();
            if (e) {
                if (lockbarCloseListMethod != null) lockbarCloseListMethod.invoke(oj);
                else Log.i(TAG, "lockbar AOD collapse: missing v() method");
            }
            if (f2) {
                if (lockbarCloseMediaCardMethod != null) lockbarCloseMediaCardMethod.invoke(oj);
                else Log.i(TAG, "lockbar AOD collapse: missing u() method");
            }
            if (f3) lockbarSetBool(oj, "f3", false);
            if (oj instanceof View) ((View) oj).invalidate();
            Log.i(TAG, "lockbar AOD collapse trigger: E=" + e + " F2=" + f2 + " f3=" + f3
                    + " force=" + force + " ms=" + lockbarAodCollapseStartMs);
        } catch (Throwable t) {
            lockbarAodCollapseActive = false;
            Log.i(TAG, "lockbar AOD collapse trigger failed: " + t);
        }
    }

    private static Object handleOjOnDraw(XposedInterface.Chain chain) throws Throwable {
        linePillCaptured = false;
        Object[] args = chain.getArgs().toArray();
        Canvas canvas = args.length > 0 && args[0] instanceof Canvas ? (Canvas) args[0] : null;
        Object self = chain.getThisObject();
        boolean interactive = isInteractiveScreen();
        boolean expanded = isLockbarExpandedAnimating(self);
        if (lockbarAodCollapseActive && (interactive || !expanded)) {
            lockbarAodCollapseActive = false;
            Log.i(TAG, "lockbar AOD collapse done: ms="
                    + (SystemClock.uptimeMillis() - lockbarAodCollapseStartMs));
        }
        // Lines style applies ONLY to the collapsed lockbar pill and ONLY on AOD.
        // Expanded cards / player pages and the interactive lockscreen use glass.
        if (expanded) {
            lineGlassSuppressed = false;
            lineAnimActive = false;
            lineVisualTarget = false;
            lineVisualTargetReady = true;
            lineTextCaptureActive = false;
            lineTextCaptures.clear();
            return chain.proceed();
        }
        if (!interactive && !hasLockbarActiveContent(self)) {
            // Nothing active on AOD: keep the line overlay hidden and reset state.
            lineGlassSuppressed = false;
            lineAnimActive = false;
            lineVisualTarget = false;
            lineVisualTargetReady = true;
            lineTextCaptureActive = false;
            lineTextCaptures.clear();
            return chain.proceed();
        }
        updateLineVisualTarget(isLockbarLinesEffective(), true);
        boolean linesTarget = lineVisualTarget;
        float q = currentLineProgress();
        boolean animating = lineAnimActive;
        float qClamped = Math.max(0f, Math.min(1f, q));
        lineGlassSuppressed = linesTarget && !animating && qClamped >= 0.999f;
        float glassAmount = 1f - qClamped;
        float glassAlpha = glassAmount;
        float glassScale = 0.93f + 0.07f * glassAmount;
        int outerSave = -1;
        int layer = -1;
        if (canvas != null && (linesTarget || animating || qClamped > 0.001f)
                && (glassAlpha < 0.999f || Math.abs(glassScale - 1f) > 0.0005f)) {
            outerSave = canvas.save();
            if (Math.abs(glassScale - 1f) > 0.0005f) {
                float cx = 0f, cy = 0f;
                RectF pr = linePillRect;
                if (pr != null && pr.width() > 4f) {
                    cx = pr.centerX();
                    cy = pr.centerY();
                } else if (self instanceof View) {
                    cx = ((View) self).getWidth() / 2f;
                    cy = ((View) self).getHeight() / 2f;
                }
                canvas.scale(glassScale, glassScale, cx, cy);
            }
            if (glassAlpha < 0.999f) {
                int w = 0, h = 0;
                if (self instanceof View) {
                    w = ((View) self).getWidth();
                    h = ((View) self).getHeight();
                }
                if (w > 0 && h > 0) {
                    layer = canvas.saveLayerAlpha(0f, 0f, w, h,
                            Math.max(0, Math.min(255, Math.round(glassAlpha * 255f))));
                }
            }
        }
        Object result;
        lineTextCaptures.clear();
        lineTextCaptureActive = canvas != null
                && (linesTarget || animating || qClamped > 0.001f);
        try {
            result = chain.proceed();
        } finally {
            if (layer >= 0 && canvas != null) canvas.restoreToCount(layer);
            if (outerSave >= 0 && canvas != null) canvas.restoreToCount(outerSave);
        }
        try {
            float drawQ = currentLineProgress();
            float drawQClamped = Math.max(0f, Math.min(1f, drawQ));
            boolean drawOverlay = linesTarget || lineAnimActive || drawQClamped > 0.001f;
            if (canvas != null && drawOverlay) {
                RectF rect = linePillRect;
                float alpha = linePillAlpha;
                if (!linePillCaptured || rect == null) {
                    try {
                        Object h3 = lockbarGet(self, "h3");
                        if (h3 instanceof RectF && ((RectF) h3).width() > 4f) {
                            rect = new RectF((RectF) h3);
                            alpha = 1f;
                        }
                    } catch (Throwable ignored) {
                    }
                }
                if (rect != null && rect.width() > 4f && rect.height() > 4f) {
                    drawLockbarLines(self, canvas, rect, alpha, drawQClamped);
                }
            }
            if (lineTextCaptureActive) flushLineTextCaptures();
            if (lineAnimActive && self instanceof View) {
                ((View) self).postInvalidateOnAnimation();
            }
            lineGlassSuppressed = linesTarget && !lineAnimActive && drawQClamped >= 0.999f;
        } catch (Throwable t) {
            if (!lockbarLinesErrorLogged) {
                lockbarLinesErrorLogged = true;
                Log.i(TAG, "lockbar lines draw failed: " + t);
            }
        } finally {
            lineTextCaptureActive = false;
            lineTextCaptures.clear();
        }
        return result;
    }

    private static void resetUwFallback() {
        Field xf = fluidUwXField;
        if (xf != null && uwFallbackResets < 8) {
            try {
                if (xf.getBoolean(null)) {
                    xf.setBoolean(null, false);
                    uwFallbackResets++;
                    Log.i(TAG, "blur: reset uw.X fake-material fallback (" + uwFallbackResets + ")");
                }
            } catch (Throwable ignored) {
            }
        }
    }

    private static Object handleUwH(XposedInterface.Chain chain) throws Throwable {
        resetUwFallback();
        if (lineVisualTarget || lineAnimActive || lineGlassSuppressed) {
            try {
                Object[] a = chain.getArgs().toArray();
                if (a.length > 8 && a[2] instanceof RectF) {
                    RectF r = (RectF) a[2];
                    if (r.width() > 4f && r.height() > 4f) {
                        linePillRect = new RectF(r);
                        linePillAlpha = a[8] instanceof Number ? ((Number) a[8]).floatValue() : 1f;
                        linePillCaptured = true;
                    }
                }
            } catch (Throwable ignored) {
            }
        }
        if (lineGlassSuppressed) return null;
        // Live glass: OneFluid already drew the real BackgroundBlurDrawable
        // before uw.h; replace its milky gradient material with our own
        // lightweight tint + rim so the live backdrop blur stays visible.
        try {
            Object[] a = chain.getArgs().toArray();
            if (a.length > 9 && a[0] instanceof Canvas && a[1] instanceof Path
                    && a[2] instanceof RectF) {
                float alpha = a[8] instanceof Number ? ((Number) a[8]).floatValue() : 1f;
                float intensity = a[9] instanceof Number ? ((Number) a[9]).floatValue() : 1f;
                drawNbarLiveGlass((Canvas) a[0], (Path) a[1], (RectF) a[2], alpha, intensity);
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static Object handleUwE(XposedInterface.Chain chain) throws Throwable {
        resetUwFallback();
        try {
            Object[] a = chain.getArgs().toArray();
            if (a.length > 8 && a[0] instanceof Canvas && a[1] instanceof RectF) {
                RectF r = (RectF) a[1];
                if (r.width() > 1f && r.height() > 1f) {
                    float radius = a[2] instanceof Number ? ((Number) a[2]).floatValue() : 0f;
                    float alpha = a[7] instanceof Number ? ((Number) a[7]).floatValue() : 1f;
                    float intensity = a[8] instanceof Number ? ((Number) a[8]).floatValue() : 1f;
                    Path p = liveGlassScratchPath;
                    p.reset();
                    float rr = Math.min(Math.max(0f, radius),
                            Math.min(r.width(), r.height()) / 2f);
                    p.addRoundRect(r, rr, rr, Path.Direction.CW);
                    drawNbarLiveGlass((Canvas) a[0], p, r, alpha, intensity);
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static void drawNbarLiveGlass(Canvas canvas, Path path, RectF rect,
                                         float alpha, float intensity) {
        if (canvas == null || path == null || rect == null) return;
        if (rect.width() < 1f || rect.height() < 1f) return;
        float a = Math.max(0f, Math.min(1f, alpha));
        if (a <= 0.004f) return;
        float k = Math.max(0f, Math.min(1f, intensity));
        float density = canvas.getDensity() > 0 ? canvas.getDensity() / 160f : 3f;
        int save = canvas.save();
        try {
            canvas.clipPath(path);
            Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
            fill.setStyle(Paint.Style.FILL);
            // Subtle scrim + frost so content stays readable on any wallpaper
            // while the live blurred backdrop remains clearly visible.
            float frost = liveGlassFrost;
            fill.setColor(Color.BLACK);
            fill.setAlpha(Math.round(40f * frost * a * k));
            canvas.drawRect(rect, fill);
            fill.setColor(Color.WHITE);
            fill.setAlpha(Math.round(30f * frost * a * k));
            canvas.drawRect(rect, fill);
        } finally {
            canvas.restoreToCount(save);
        }
        Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG);
        glow.setStyle(Paint.Style.STROKE);
        glow.setStrokeJoin(Paint.Join.ROUND);
        glow.setStrokeCap(Paint.Cap.ROUND);
        glow.setStrokeWidth(Math.max(1f, 4.5f * density));
        glow.setColor(Color.WHITE);
        glow.setAlpha(Math.round(16f * a * k));
        canvas.drawPath(path, glow);
        Paint rim = new Paint(Paint.ANTI_ALIAS_FLAG);
        rim.setStyle(Paint.Style.STROKE);
        rim.setStrokeJoin(Paint.Join.ROUND);
        rim.setStrokeCap(Paint.Cap.ROUND);
        rim.setStrokeWidth(Math.max(1f, 1.1f * density));
        rim.setColor(Color.WHITE);
        rim.setAlpha(Math.round(92f * a * k));
        canvas.drawPath(path, rim);
    }

    private static void drawLockbarLines(Object oj, Canvas canvas, RectF rect, float visibility, float qRaw) {
        try {
            if (oj == null || canvas == null || rect == null) return;
            if (rect.width() < 4f || rect.height() < 4f) return;
            float fS = Math.max(0f, Math.min(1f, visibility));
            float q = Math.max(0f, Math.min(1f, qRaw));
            if (fS <= 0.01f) return;
            float density = 3f;
            try {
                density = lockbarGetFloat(oj, "c");
            } catch (Throwable ignored) {
            }
            if (density <= 0f) density = 3f;
            boolean nothingStyle = isLockbarLinesNothingos();
            float radius = rect.height() / 2f;
            if (nothingStyle) {
                // NothingOS AOD promoted notification look: 16dp corners,
                // 0.5dp border at ~32% white.
                radius = Math.min(16f * density,
                        Math.min(rect.width(), rect.height()) / 2f);
            } else {
                Object j3Obj = lockbarGet(oj, "j3");
                if (j3Obj instanceof float[]) {
                    float[] arr = (float[]) j3Obj;
                    if (arr.length > 1 && arr[1] > 0f) {
                        radius = Math.min(arr[1], Math.min(rect.width(), rect.height()) / 2f);
                    }
                }
            }
            float stroke = nothingStyle ? Math.max(1f, 0.5f * density)
                    : Math.max(1.5f, 1.4f * density);
            RectF orect = new RectF(rect);
            float inset = stroke / 2f;
            orect.inset(inset, inset);
            float orad = Math.max(0f, radius - inset);
            int outlineAlpha = Math.round(255f * fS * q * (nothingStyle ? 0.32f : 1f));
            if (outlineAlpha > 1) {
                Paint outline = new Paint(Paint.ANTI_ALIAS_FLAG);
                outline.setStyle(Paint.Style.STROKE);
                outline.setColor(Color.WHITE);
                outline.setStrokeWidth(stroke);
                outline.setAlpha(outlineAlpha);
                canvas.drawRoundRect(orect, orad, orad, outline);
            }
        } catch (Throwable t) {
            if (!lockbarLinesErrorLogged) {
                lockbarLinesErrorLogged = true;
                Log.i(TAG, "lockbar lines draw failed: " + t);
            }
        }
    }

    private static Object handleOjI1(XposedInterface.Chain chain) throws Throwable {
        try {
            Object[] a = chain.getArgs().toArray();
            Canvas canvas = (Canvas) a[0];
            TextPaint paint = (TextPaint) a[1];
            String str = (String) a[2];
            if (canvas == null || paint == null || str == null || str.isEmpty()) return null;
            float x = ((Number) a[3]).floatValue();
            float yCenter = ((Number) a[4]).floatValue();
            float maxWidth = ((Number) a[5]).floatValue();
            int color = ((Number) a[6]).intValue();
            float alpha = ((Number) a[7]).floatValue();
            int shadow = ((Number) a[8]).intValue();
            Object self = chain.getThisObject();
            float density = 3f;
            try {
                density = lockbarGetFloat(self, "c");
            } catch (Throwable ignored) {
            }
            if (density <= 0f) density = 3f;
            if (alpha <= 0.01f || maxWidth < 4f * density) return null;
            // In line mode the glass text renderer's title/artist is shifted left
            // to the line content inset while preserving the right edge. Capture it
            // so it is drawn after the glass fade/scale layer is restored at full
            // opacity (otherwise the steady line's alpha=0 glass layer erases it).
            float qShift = 0f;
            boolean lineTextInPill = false;
            if (lineVisualTarget || lineAnimActive) {
                qShift = Math.max(0f, Math.min(1f, currentLineProgress()));
            }
            if (qShift > 0.001f) {
                RectF pr = linePillRect;
                if (pr == null || pr.width() <= 4f) {
                    try {
                        Object h3 = lockbarGet(self, "h3");
                        if (h3 instanceof RectF && ((RectF) h3).width() > 4f) {
                            pr = new RectF((RectF) h3);
                        }
                    } catch (Throwable ignored) {
                    }
                }
                if (pr != null && pr.width() > 4f) {
                    float pad = 8f * density;
                    if (x >= pr.left - pad && x <= pr.right
                            && yCenter >= pr.top - pad && yCenter <= pr.bottom + pad) {
                        lineTextInPill = true;
                        // Line-mode text sits directly on AOD black, so it must
                        // be white regardless of the glass look's text color.
                        int ca = Color.alpha(color);
                        int cr = Color.red(color);
                        int cg = Color.green(color);
                        int cb = Color.blue(color);
                        cr = Math.round(cr + (255 - cr) * qShift);
                        cg = Math.round(cg + (255 - cg) * qShift);
                        cb = Math.round(cb + (255 - cb) * qShift);
                        color = Color.argb(ca, cr, cg, cb);
                        float lineLeft = pr.left + 18f * density;
                        float newX = x + (lineLeft - x) * qShift;
                        maxWidth += (x - newX);
                        x = newX;
                    }
                }
            }
            if (lineTextInPill && lineTextCaptureActive) {
                LineTextCapture c = new LineTextCapture();
                c.canvas = canvas;
                c.paint = new TextPaint(paint);
                c.text = str;
                c.x = x;
                c.yCenter = yCenter;
                c.maxWidth = maxWidth;
                c.density = density;
                c.color = color;
                c.alpha = alpha;
                c.shadow = shadow;
                lineTextCaptures.add(c);
                return null;
            }
            paint.setColor(color);
            paint.setAlpha(Math.round(Color.alpha(color) * alpha));
            if (shadow == 2) {
                paint.setShadowLayer(density * 2f, 0f, density * 0.5f, 0x38000000);
            } else {
                paint.clearShadowLayer();
            }
            Paint.FontMetrics fm = paint.getFontMetrics();
            float baseline = yCenter - ((fm.ascent + fm.descent) / 2f);
            float tw = paint.measureText(str);
            if (tw <= maxWidth + 0.5f) {
                canvas.drawText(str, x, baseline, paint);
            } else {
                nbarDrawMarqueeText(canvas, paint, str, x, baseline, maxWidth, density, 1, tw);
            }
        } catch (Throwable t) {
            Log.i(TAG, "oj.i1 marquee hook failed: " + t);
        }
        return null;
    }

    private static void flushLineTextCaptures() {
        lineTextCaptureActive = false;
        if (lineTextCaptures.isEmpty()) return;
        for (LineTextCapture c : lineTextCaptures) {
            try {
                c.paint.setColor(c.color);
                c.paint.setAlpha(Math.round(Color.alpha(c.color) * c.alpha));
                if (c.shadow == 2) {
                    c.paint.setShadowLayer(c.density * 2f, 0f, c.density * 0.5f, 0x38000000);
                } else {
                    c.paint.clearShadowLayer();
                }
                Paint.FontMetrics fm = c.paint.getFontMetrics();
                float baseline = c.yCenter - ((fm.ascent + fm.descent) / 2f);
                float tw = c.paint.measureText(c.text);
                if (tw <= c.maxWidth + 0.5f) {
                    c.canvas.drawText(c.text, c.x, baseline, c.paint);
                } else {
                    nbarDrawMarqueeText(c.canvas, c.paint, c.text, c.x, baseline,
                            c.maxWidth, c.density, 1, tw);
                }
            } catch (Throwable ignored) {
            }
        }
        lineTextCaptures.clear();
    }

    private static Object handleOjM0(XposedInterface.Chain chain) throws Throwable {
        Object thisObj = chain.getThisObject();
        Object[] a = chain.getArgs().toArray();
        Object siVar = a[6];
        Canvas canvas = (Canvas) a[7];
        float f = ((Number) a[0]).floatValue();
        float f2 = ((Number) a[1]).floatValue();
        float f3 = ((Number) a[2]).floatValue();
        float f4 = ((Number) a[3]).floatValue();
        int color = ((Number) a[4]).intValue();
        int shadow = ((Number) a[5]).intValue();
        Field dF = findFieldOrNull(siVar.getClass(), "d");
        Field eF = findFieldOrNull(siVar.getClass(), "e");
        Object oldTitle = null;
        Object oldArtist = null;
        boolean saved = false;
        String title = null;
        String artist = null;
        boolean showArtistLine = false;
        if (dF != null && eF != null) {
            try {
                oldTitle = dF.get(siVar);
                oldArtist = eF.get(siVar);
                saved = true;
                title = oldTitle instanceof String ? (String) oldTitle : null;
                artist = oldArtist instanceof String ? (String) oldArtist : null;
                if (artist != null && !artist.isEmpty()) {
                    if (title == null || title.isEmpty()) {
                        // Original shows the artist as the title when title is empty.
                        dF.set(siVar, artist);
                        eF.set(siVar, null);
                    } else if (!artist.equals(title)) {
                        // Suppress the "Title • Artist" concatenation in the title line;
                        // the artist is drawn on the second line instead of controls.
                        eF.set(siVar, null);
                        showArtistLine = true;
                    } else {
                        eF.set(siVar, null);
                    }
                }
            } catch (Throwable ignored) {
            }
        }
        Object njObj = null;
        Field njGF = null;
        Field njIF = null;
        Object oldNjG = null;
        Object oldNjI = null;
        boolean njSaved = false;
        if (lineGlassSuppressed) {
            // The line pill shows no album art; null the two bitmaps m0 reads
            // directly so the (hooked) art draw plus its rings stay hidden while
            // the glass title/artist text renderer still runs.
            try {
                if (lockbarV0Method != null) njObj = lockbarV0Method.invoke(thisObj, siVar);
                if (njObj != null) {
                    njGF = findFieldOrNull(njObj.getClass(), "g");
                    njIF = findFieldOrNull(njObj.getClass(), "i");
                    if (njGF != null) {
                        oldNjG = njGF.get(njObj);
                        njGF.set(njObj, null);
                    }
                    if (njIF != null) {
                        oldNjI = njIF.get(njObj);
                        njIF.set(njObj, null);
                    }
                    njSaved = true;
                }
            } catch (Throwable ignored) {
            }
        }
        int depth = COLLAPSED_PILL_DEPTH.get();
        COLLAPSED_PILL_DEPTH.set(depth + 1);
        try {
            Field l3 = findFieldOrNull(thisObj.getClass(), "L3");
            if (l3 != null) {
                Object l3v = l3.get(thisObj);
                if (l3v instanceof long[]) {
                    long[] arr = (long[]) l3v;
                    for (int i = 0; i < arr.length; i++) arr[i] = 0L;
                }
            }
        } catch (Throwable ignored) {
        }
        Object result;
        try {
            result = chain.proceed();
        } finally {
            COLLAPSED_PILL_DEPTH.set(depth);
            if (saved) {
                try {
                    dF.set(siVar, oldTitle);
                    eF.set(siVar, oldArtist);
                } catch (Throwable ignored) {
                }
            }
            if (njSaved && njObj != null) {
                try {
                    if (njGF != null) njGF.set(njObj, oldNjG);
                    if (njIF != null) njIF.set(njObj, oldNjI);
                } catch (Throwable ignored) {
                }
            }
        }
        // Controls are replaced by the artist line, so their touch hit-test
        // anchor (K3) must be moved outside the pill too.
        try {
            lockbarSetFloat(thisObj, "K3", -100000f);
        } catch (Throwable ignored) {
        }
        if (showArtistLine && artist != null && canvas != null) {
            try {
                float density = lockbarGetFloat(thisObj, "c");
                float jField = lockbarGetFloat(thisObj, "j");
                if (density > 0f) {
                    float fMin = Math.min(19f * density, (jField / 2f) - 8f * density);
                    float artCenter = density * 14f + f + fMin;
                    float artRight = artCenter + fMin;
                    float pad = density * 12f;
                    float textLeft = pad + artRight;
                    float textWidth = (f2 - 16f * density) - textLeft;
                    if (textWidth > 4f * density && lockbarI1Method != null) {
                        Object y0 = lockbarGet(thisObj, "y0");
                        if (y0 instanceof TextPaint) {
                            lockbarI1Method.invoke(thisObj, canvas, y0, artist, textLeft,
                                    f3 + (8f * density), textWidth, color, f4 * 0.9f, shadow);
                        }
                    }
                }
            } catch (Throwable t) {
                Log.i(TAG, "lockbar collapsed artist draw failed: " + t);
            }
        }
        return result;
    }

    // -------------------------------------------------------- AOD line touch -> wake to glass + glass tap action

    private static boolean handleAodLineTouch(LockbarComposeHost host, MotionEvent ev) {
        if (host == null || ev == null) return false;
        int action = ev.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            if (!isLockbarLinesAodTouchTarget(ev.getRawX(), ev.getRawY())) {
                host.aodLineTouch = false;
                return false;
            }
            host.aodLineTouch = true;
            host.aodLineDownX = ev.getX();
            host.aodLineDownY = ev.getY();
            wakeScreenForAodLineTap(host);
            return true;
        }
        if (!host.aodLineTouch) return false;
        if (action == MotionEvent.ACTION_MOVE) return true;
        if (action == MotionEvent.ACTION_UP) {
            host.aodLineTouch = false;
            float dx = ev.getX() - host.aodLineDownX;
            float dy = ev.getY() - host.aodLineDownY;
            float slop = ViewConfiguration.get(host.getContext()).getScaledTouchSlop();
            if (dx * dx + dy * dy <= slop * slop * 2.25f) {
                scheduleAodLineGlassTap(host, host.aodLineDownX, host.aodLineDownY);
            }
            return true;
        }
        if (action == MotionEvent.ACTION_CANCEL) {
            host.aodLineTouch = false;
            return true;
        }
        return false;
    }

    private static boolean isLockbarLinesAodTouchTarget(float rawX, float rawY) {
        View ojView = lockbarOjView;
        if (ojView == null) return false;
        if (isInteractiveScreen()) return false;
        if (!isLockbarLinesEffective()) return false;
        if (isLockbarExpandedAnimating(ojView)) return false;
        RectF rect = linePillRect;
        if (rect == null || rect.width() <= 4f) {
            try {
                Object h3 = lockbarGet(ojView, "h3");
                if (h3 instanceof RectF && ((RectF) h3).width() > 4f) {
                    rect = new RectF((RectF) h3);
                }
            } catch (Throwable ignored) {
            }
        }
        if (rect == null || rect.width() <= 4f || rect.height() <= 4f) return false;
        int[] loc = new int[2];
        ojView.getLocationOnScreen(loc);
        float lx = rawX - loc[0];
        float ly = rawY - loc[1];
        float density = 3f;
        try {
            density = lockbarGetFloat(ojView, "c");
        } catch (Throwable ignored) {
        }
        if (density <= 0f) density = 3f;
        float pad = 8f * density;
        return lx >= rect.left - pad && lx <= rect.right + pad
                && ly >= rect.top - pad && ly <= rect.bottom + pad;
    }

    private static void wakeScreenForAodLineTap(LockbarComposeHost host) {
        try {
            Context ctx = host.getContext();
            PowerManager pm = (PowerManager) ctx.getSystemService(Context.POWER_SERVICE);
            if (pm == null || pm.isInteractive()) return;
            boolean woke = false;
            try {
                // hidden platform API, allowed for platform-signed SystemUI
                Method m = PowerManager.class.getDeclaredMethod("wakeUp", long.class, String.class);
                m.setAccessible(true);
                m.invoke(pm, SystemClock.uptimeMillis(), "NbarAodLineTap");
                woke = true;
            } catch (Throwable ignored) {
            }
            if (!woke) {
                try {
                    Method m = PowerManager.class.getDeclaredMethod("wakeUp", long.class,
                            int.class, String.class);
                    m.setAccessible(true);
                    m.invoke(pm, SystemClock.uptimeMillis(), 4, "NbarAodLineTap");
                    woke = true;
                } catch (Throwable ignored) {
                }
            }
            if (!woke) {
                try {
                    Runtime.getRuntime().exec(new String[]{"su", "-c", "input keyevent 224"});
                    woke = true;
                } catch (Throwable ignored) {
                }
            }
            Log.i(TAG, "lockbar AOD line wake requested=" + woke);
        } catch (Throwable t) {
            Log.i(TAG, "lockbar AOD line wake failed: " + t);
        }
    }

    private static void scheduleAodLineGlassTap(final LockbarComposeHost host,
                                                final float x, final float y) {
        Handler handler = new Handler(Looper.getMainLooper());
        final int[] tries = {0};
        Runnable waitInteractive = new Runnable() {
            @Override
            public void run() {
                if (host != lockbarCurrentHost) return;
                if (!isInteractiveScreen()) {
                    if (tries[0]++ < 40) {
                        handler.postDelayed(this, 50L);
                    }
                    return;
                }
                handler.postDelayed(() -> dispatchAodLineSyntheticTap(host, x, y), 120L);
            }
        };
        handler.postDelayed(waitInteractive, 50L);
    }

    private static void dispatchAodLineSyntheticTap(LockbarComposeHost host, float x, float y) {
        if (host == null || host != lockbarCurrentHost || !isInteractiveScreen()) return;
        View ojView = lockbarOjView;
        if (ojView == null || ojView.getParent() != host) return;
        try {
            long now = SystemClock.uptimeMillis();
            MotionEvent down = MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, x, y, 0);
            host.dispatchTouchEvent(down);
            down.recycle();
            MotionEvent up = MotionEvent.obtain(now, now + 40L, MotionEvent.ACTION_UP, x, y, 0);
            host.dispatchTouchEvent(up);
            up.recycle();
            Log.i(TAG, "lockbar AOD line tap -> forwarded glass tap x=" + x + " y=" + y);
        } catch (Throwable t) {
            Log.i(TAG, "lockbar AOD line synthetic tap failed: " + t);
        }
    }

    private static void handleOjAodWake(Object oj) {
        // OneFluid p1() runs the AOD -> lock screen transition (morph/fade/pop).
        // Keep the visual state but skip all transition animation for a clean wake.
        try {
            if (lockbarAodCollapseActive) {
                lockbarAodCollapseActive = false;
                Log.i(TAG, "lockbar AOD collapse cancelled by wake");
            }
            lockbarSetBool(oj, "f4", false);
            lockbarSetBool(oj, "h4", false);
            lockbarSetBool(oj, "o4", false);
            lockbarSetBool(oj, "i4", false);
            lockbarSetFloat(oj, "S3", 1f);
            lockbarSetFloat(oj, "X3", 0f);
            lockbarSetFloat(oj, "Y3", 0f);
            lockbarSetFloat(oj, "Z3", 0f);
            lockbarSetFloat(oj, "j4", 0f);
            lockbarSetFloat(oj, "H4", 0f);
            lockbarField(oj.getClass(), "s2").setDouble(oj, -1.0d);
            if (oj instanceof View) ((View) oj).invalidate();
        } catch (Throwable t) {
            Log.i(TAG, "lockbar AOD wake hook failed: " + t);
        }
    }

    private void installGxRenderHooks(Class<?> gxClass) {
        if (!GX_RENDER_HOOKS_INSTALLED.compareAndSet(false, true)) return;
        try {
            ClassLoader cl = gxClass.getClassLoader();
            // Now Bar starts without the lockscreen/Lockbar being created, so
            // install the shared blur/material hooks here as well (idempotent).
            installBlurHooks(cl);
            Class<?> exClass = Class.forName("ex", false, cl);
            fluidbarExClass2 = exClass;
            fluidbarExAField = findFieldOrNull(exClass, "a");
            fluidbarExG2Field = findFieldOrNull(exClass, "g");
            fluidbarExHField = findFieldOrNull(exClass, "h");
            fluidbarExBField = findFieldOrNull(exClass, "b");
            fluidbarExFField = findFieldOrNull(exClass, "f");
            fluidbarExGField = findFieldOrNull(exClass, "g");
            fluidbarExIField = findFieldOrNull(exClass, "i");
            fluidbarGxH1Field = findFieldOrNull(gxClass, "H1");
            fluidbarGxO0Field = findFieldOrNull(gxClass, "O0");
            fluidbarGxN3Field = findFieldOrNull(gxClass, "n3");
            fluidbarGxZAnimField = findFieldOrNull(gxClass, "z");
            fluidbarGxO3Field = findFieldOrNull(gxClass, "o3");
            if (fluidbarGxZAnimField != null) {
                fluidbarJkAField = findFieldOrNull(fluidbarGxZAnimField.getType(), "a");
            }
            fluidbarGxM1Method = findMethodOrNull(gxClass, "m1", Paint.class, int.class);
            fluidbarGxV0Method = findMethodOrNull(gxClass, "v0", Paint.class, float.class);
            fluidbarGxVMethod = findMethodOrNull(gxClass, "V", Canvas.class, String.class,
                    float.class, float.class, float.class, boolean.class);
            if (fluidbarGxL3Field == null) fluidbarGxL3Field = findFieldOrNull(gxClass, "l3");
            if (fluidbarGxZ0Field == null) fluidbarGxZ0Field = findFieldOrNull(gxClass, "Z0");
            if (fluidbarGxO1Field == null) fluidbarGxO1Field = findFieldOrNull(gxClass, "o1");
            try {
                Class<?> cxCls = Class.forName("cx", false, cl);
                fluidbarCxIField = findFieldOrNull(cxCls, "i");
            } catch (Throwable ignored) {
            }
            if (fluidbarGxHMethod == null) fluidbarGxHMethod = findMethodOrNull(gxClass, "h");
            try {
                Class<?> uwCls = Class.forName("uw", false, cl);
                fluidbarUwKMethod = findMethodOrNull(uwCls, "k", int.class);
            } catch (Throwable ignored) {
            }
            Field w0f = findFieldOrNull(gxClass, "w0");
            if (w0f != null) fluidbarW0Field = w0f;
            Field hf = findFieldOrNull(gxClass, "h");
            if (hf != null) fluidbarGxHField = hf;
            fluidbarGxSField = findFieldOrNull(gxClass, "s");
            if (fluidbarGxSField != null) {
                fluidbarJkCMethod = findMethodOrNull(fluidbarGxSField.getType(), "c",
                        float.class, float.class, float.class);
            }
            Method aM = findMethodOrNull(gxClass, "a");
            if (aM != null) {
                hook(aM).intercept(chain -> {
                    Object res = chain.proceed();
                    if (!(res instanceof List)) return res;
                    List<?> list = (List<?>) res;
                    boolean hasIdle = false;
                    for (Object o : list) {
                        if (o instanceof RealItem && NBAR_IDLE_ID.equals(((RealItem) o).mNotiID)) {
                            hasIdle = true;
                            break;
                        }
                    }
                    if (!hasIdle) return res;
                    boolean fromOj = false;
                    try {
                        for (StackTraceElement e : new Throwable().getStackTrace()) {
                            String cn = e.getClassName();
                            if (cn.equals("oj") || cn.endsWith(".oj")) {
                                fromOj = true;
                                break;
                            }
                        }
                    } catch (Throwable ignored) {
                    }
                    if (!fromOj) return res;
                    ArrayList<Object> out = new ArrayList<>(list.size());
                    for (Object o : list) {
                        if (o instanceof RealItem && NBAR_IDLE_ID.equals(((RealItem) o).mNotiID)) continue;
                        out.add(o);
                    }
                    return out;
                });
            }
            Method z0 = findMethodOrNull(gxClass, "Z0");
            if (z0 != null) {
                hook(z0).intercept(chain -> {
                    Object res = chain.proceed();
                    try {
                        applyIdleBarWidth(chain.getThisObject());
                    } catch (Throwable ignored) {
                    }
                    return res;
                });
            }
            // OneFluid paints the expanded Now Bar's page-indicator dots/lines at the
            // end of O(Canvas, long), gated by cx.i > 1. Clamp that count just for
            // this draw so the indicator is skipped without affecting paging.
            Method oM = findMethodOrNull(gxClass, "O", Canvas.class, long.class);
            if (oM != null) {
                hook(oM).intercept(chain -> {
                    Object gxObj = chain.getThisObject();
                    Object cxObj = null;
                    int oldPages = 0;
                    boolean clamped = false;
                    try {
                        if (fluidbarGxO1Field != null && fluidbarCxIField != null) {
                            cxObj = fluidbarGxO1Field.get(gxObj);
                            if (cxObj != null) {
                                oldPages = fluidbarCxIField.getInt(cxObj);
                                if (oldPages > 1) {
                                    fluidbarCxIField.setInt(cxObj, 1);
                                    clamped = true;
                                }
                            }
                        }
                    } catch (Throwable ignored) {
                    }
                    try {
                        return chain.proceed();
                    } finally {
                        if (clamped) {
                            try {
                                fluidbarCxIField.setInt(cxObj, oldPages);
                            } catch (Throwable ignored) {
                            }
                        }
                    }
                });
            }
            Method pM = findMethodOrNull(gxClass, "P", Canvas.class, exClass, RectF.class, int.class,
                    float.class, float.class, float.class, float.class, long.class, boolean.class, boolean.class);
            if (pM != null) {
                hook(pM).intercept(chain -> {
                    Object[] a = chain.getArgs().toArray();
                    Object exObj = a[1];
                    boolean suppressedBars = false;
                    if (exObj != null && fluidbarExBField != null) {
                        try {
                            if (fluidbarExBField.getBoolean(exObj)) {
                                fluidbarExBField.setBoolean(exObj, false);
                                suppressedBars = true;
                            }
                        } catch (Throwable ignored) {
                        }
                    }
                    try {
                        String exId = null;
                        if (exObj != null && fluidbarExAField != null) {
                            try {
                                Object v = fluidbarExAField.get(exObj);
                                exId = v == null ? null : String.valueOf(v);
                            } catch (Throwable ignored) {
                            }
                        }
                        if (NBAR_IDLE_ID.equals(exId)) {
                            try {
                                drawIdleBarP(chain.getThisObject(), (Canvas) a[0], exObj, (RectF) a[2],
                                        ((Number) a[3]).intValue(), ((Number) a[4]).floatValue());
                            } catch (Throwable ignored) {
                            }
                            return null;
                        }
                        if (exObj != null) {
                            try {
                                if (interceptGxOverflowTitle(chain, a, exObj)) return null;
                            } catch (Throwable t) {
                                note("gx title override failed: " + unwrap(t));
                            }
                        }
                        return chain.proceed();
                    } finally {
                        if (suppressedBars) {
                            try {
                                fluidbarExBField.setBoolean(exObj, true);
                            } catch (Throwable ignored) {
                            }
                        }
                    }
                });
            }
            Method e1 = findMethodOrNull(gxClass, "E1", Canvas.class, TextPaint.class, CharSequence.class,
                    float.class, float.class, float.class);
            if (e1 != null) {
                hook(e1).intercept(chain -> {
                    Object[] a = chain.getArgs().toArray();
                    Canvas canvas = (Canvas) a[0];
                    TextPaint paint = (TextPaint) a[1];
                    CharSequence cs = (CharSequence) a[2];
                    if (canvas == null || paint == null || cs == null || cs.length() == 0) {
                        return chain.proceed();
                    }
                    float x = ((Number) a[3]).floatValue();
                    float yCenter = ((Number) a[4]).floatValue();
                    float maxWidth = ((Number) a[5]).floatValue();
                    if (maxWidth < 2f || paint.getAlpha() <= 1) return chain.proceed();
                    float tw = paint.measureText(cs, 0, cs.length());
                    if (tw <= maxWidth + 1f) return chain.proceed();
                    float density = 3f;
                    try {
                        if (fluidbarGxHField != null && fluidbarGxView != null) {
                            density = fluidbarGxHField.getFloat(fluidbarGxView);
                        }
                    } catch (Throwable ignored) {
                    }
                    if (density <= 0f) density = 3f;
                    Paint.FontMetrics fm = paint.getFontMetrics();
                    float baseline = yCenter - ((fm.ascent + fm.descent) / 2f);
                    nbarDrawMarqueeText(canvas, paint, cs.toString(), x, baseline, maxWidth, density, 0, tw);
                    return null;
                });
            }
            Method dM = findMethodOrNull(gxClass, "d", RemoteViews.class);
            if (dM != null) {
                hook(dM).intercept(chain -> {
                    Object res = chain.proceed();
                    try {
                        if (res instanceof View) {
                            View title = ((View) res).findViewById(R.id.nowbar_expanded_title);
                            if (title instanceof TextView) {
                                TextView tv = (TextView) title;
                                tv.setSingleLine(true);
                                tv.setEllipsize(android.text.TextUtils.TruncateAt.MARQUEE);
                                tv.setMarqueeRepeatLimit(-1);
                                tv.setSelected(true);
                            }
                        }
                    } catch (Throwable ignored) {
                    }
                    return res;
                });
            }
            note("gx render hooks installed: a=" + (aM != null) + " Z0=" + (z0 != null)
                    + " P=" + (pM != null) + " E1=" + (e1 != null) + " d=" + (dM != null));
        } catch (Throwable t) {
            note("gx render hooks failed: " + Log.getStackTraceString(t));
        }
    }

    /**
     * Draws the Now Bar collapsed title ourselves so edge fades follow the real
     * visible text edges (left fade kept while scrolled, right fade removed at
     * the end) and the DST_IN mask covers the full layer (no 1px leak).
     */
    private static boolean interceptGxOverflowTitle(XposedInterface.Chain chain, Object[] a, Object exObj)
            throws Throwable {
        Object thisObj = chain.getThisObject();
        if (!(thisObj instanceof View) || exObj == null) return false;
        View gx = (View) thisObj;
        if (gx.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL) return false;
        if (fluidbarExFField == null || fluidbarExGField == null || fluidbarExHField == null
                || fluidbarExIField == null || fluidbarGxH1Field == null || fluidbarGxO0Field == null
                || fluidbarGxN3Field == null || fluidbarGxO3Field == null || fluidbarGxL3Field == null
                || fluidbarGxHMethod == null || fluidbarGxM1Method == null || fluidbarGxV0Method == null) {
            return false;
        }
        if (fluidbarExIField.get(exObj) != null) return false;
        if (fluidbarGxO3Field.getBoolean(gx)) return false;
        Object textObj = fluidbarExFField.get(exObj);
        if (!(textObj instanceof String) || ((String) textObj).isEmpty()) return false;
        Object h1Obj = fluidbarGxH1Field.get(gx);
        Object l3Obj = fluidbarGxL3Field.get(gx);
        if (!(h1Obj instanceof TextPaint) || !(l3Obj instanceof Paint)) return false;
        float alphaF2 = ((Number) a[5]).floatValue();
        if (alphaF2 <= 0.01f) return false;
        Canvas canvas = (Canvas) a[0];
        RectF rectF = (RectF) a[2];
        if (canvas == null || rectF == null) return false;
        int colorIdx = ((Number) a[3]).intValue();
        float offsetY = ((Number) a[6]).floatValue();
        long timeMs = ((Number) a[8]).longValue();
        boolean scrolling = ((Boolean) a[9]).booleanValue();
        float density = fluidbarGxHField != null
                ? fluidbarGxHField.getFloat(gx) : gx.getResources().getDisplayMetrics().density;
        if (density <= 0f) density = 3f;
        TextPaint tp = (TextPaint) h1Obj;
        Paint mask = (Paint) l3Obj;
        String text = (String) textObj;
        float rawTextSize = fluidbarExGField.getFloat(exObj);
        float textSize = rawTextSize > 0f ? rawTextSize : 12f * density;
        tp.setTextSize(textSize);
        tp.setTypeface((Typeface) fluidbarExHField.get(exObj));
        float measure = tp.measureText(text);
        float avail = ((Number) fluidbarGxHMethod.invoke(gx)).floatValue();
        if (!(measure > avail + 1.0f) || avail <= 1f) return false;

        // Hide OneFluid's own title draw, let it paint icon/bars, then draw our title.
        fluidbarExFField.set(exObj, null);
        try {
            chain.proceed();
        } finally {
            fluidbarExFField.set(exObj, text);
        }

        int color = Color.WHITE;
        if (fluidbarUwKMethod != null) {
            try {
                Object c = fluidbarUwKMethod.invoke(null, colorIdx);
                if (c instanceof Number) color = ((Number) c).intValue();
            } catch (Throwable ignored) {
            }
        }
        tp.setTextSize(textSize);
        tp.setTypeface((Typeface) fluidbarExHField.get(exObj));
        tp.setColor(color);
        fluidbarGxM1Method.invoke(gx, tp, colorIdx);
        float n3 = fluidbarGxN3Field.getFloat(gx);
        fluidbarGxV0Method.invoke(gx, tp, n3);
        try {
            if (fluidbarGxV2Field != null) fluidbarGxV2Field.set(gx, exObj);
            if (fluidbarGxW2Field != null) fluidbarGxW2Field.set(gx, text);
            if (fluidbarGxX2Field != null) fluidbarGxX2Field.setFloat(gx, rawTextSize);
            if (fluidbarGxY2Field != null) fluidbarGxY2Field.setFloat(gx, measure);
        } catch (Throwable ignored) {
        }

        float o0 = fluidbarGxO0Field.getFloat(gx);
        float left = rectF.left + o0;
        float right = left + avail;
        float zA = 1f;
        if (fluidbarGxZAnimField != null && fluidbarJkAField != null) {
            try {
                Object zObj = fluidbarGxZAnimField.get(gx);
                if (zObj != null) zA = fluidbarJkAField.getFloat(zObj);
            } catch (Throwable ignored) {
            }
        }
        zA = Math.max(0f, Math.min(1f, zA));
        float baseX = left - ((1f - zA) * 7f * density);
        float overflow = measure - avail;
        float offset = 0f;
        if (scrolling && overflow > 1f && fluidbarGxZ0Field != null) {
            float scale = 1f;
            if (fluidbarKkMMethod != null) {
                try {
                    Object s = fluidbarKkMMethod.invoke(null);
                    if (s instanceof Number && ((Number) s).floatValue() > 0.05f) {
                        scale = ((Number) s).floatValue();
                    }
                } catch (Throwable ignored) {
                }
            }
            float duration = ((overflow / (30f * density)) * 1000f) / scale;
            if (duration < 1f) duration = 1f;
            float progress = ((float) (timeMs - fluidbarGxZ0Field.getLong(gx))) / duration;
            if (progress < 0f) progress = 0f;
            if (progress > 1f) progress = 1f;
            float eased = (3f - 2f * progress) * progress * progress;
            offset = overflow * eased;
        }
        float textX = baseX - offset;
        float textRight = textX + measure;
        boolean leftFade = textX < left - 0.5f;
        boolean rightFade = textRight > right + 0.5f;
        float centerY = rectF.centerY() + offsetY;
        Paint.FontMetrics fm = tp.getFontMetrics();
        float baseline = centerY - ((fm.ascent + fm.descent) / 2f);
        float margin = Math.max(8f * density, 24f);
        float layerL = Math.min(left, textX) - margin;
        float layerR = Math.max(right, textRight) + margin;
        float layerT = rectF.top - margin;
        float layerB = rectF.bottom + margin;
        int save = canvas.saveLayer(layerL, layerT, layerR, layerB, null);
        try {
            boolean drawn = false;
            if (fluidbarGxVMethod != null) {
                try {
                    fluidbarGxVMethod.invoke(gx, canvas, text, textX, baseline, alphaF2, scrolling);
                    drawn = true;
                } catch (Throwable ignored) {
                }
            }
            if (!drawn) canvas.drawText(text, textX, baseline, tp);
            mask.setShader(null);
            mask.setColorFilter(null);
            mask.setMaskFilter(null);
            mask.setColor(Color.BLACK);
            mask.setAlpha(255);
            float width = Math.max(1f, right - left);
            float leftStop = leftFade ? Math.min(1f, (5f * density) / width) : 0f;
            float rightStop = rightFade ? Math.max(0f, 1f - (8f * density) / width) : 1f;
            if (leftStop > rightStop) rightStop = leftStop;
            int colorL = leftFade ? 0 : Color.BLACK;
            int colorR = rightFade ? 0 : Color.BLACK;
            mask.setShader(new LinearGradient(left, 0f, right, 0f,
                    new int[]{colorL, Color.BLACK, Color.BLACK, colorR},
                    new float[]{0f, leftStop, rightStop, 1f}, Shader.TileMode.CLAMP));
            float overshoot = Math.max(32f, density * 10f);
            canvas.drawRect(layerL - overshoot, layerT - overshoot,
                    layerR + overshoot, layerB + overshoot, mask);
            mask.setShader(null);
        } finally {
            canvas.restoreToCount(save);
            tp.setMaskFilter(null);
        }
        return true;
    }

    private static void applyIdleBarWidth(Object gxObj) {
        try {
            if (!(gxObj instanceof View)) return;
            View gx = (View) gxObj;
            Context ctx = bridgeContext;
            String text = null;
            if (ctx != null && NbarSettings.idleEnabled(ctx)) {
                String t = NbarSettings.idleText(ctx);
                if (t != null && t.trim().length() > 0) text = t.trim();
            }
            List<Object> items = FakeItems.items;
            boolean idle = text != null && items != null && !items.isEmpty()
                    && items.get(0) instanceof RealItem
                    && NBAR_IDLE_ID.equals(((RealItem) items.get(0)).mNotiID);
            if (!idle) {
                lastIdleBarWidth = -1f;
                return;
            }
            if (fluidbarW0Field == null || fluidbarGxHField == null) return;
            Object w0Obj = fluidbarW0Field.get(gx);
            if (!(w0Obj instanceof RectF)) return;
            RectF w0 = (RectF) w0Obj;
            float density = fluidbarGxHField.getFloat(gx);
            if (density <= 0f) density = gx.getResources().getDisplayMetrics().density;
            float textSize = nbarIdleTextSize(density, text);
            Paint p = nbarIdlePaint(textSize, -1, 255);
            float tw = p.measureText(text);
            float h = Math.max(1f, w0.height());
            float pad = NBAR_IDLE_PAD_DP * density;
            int gw = gx.getWidth() > 0 ? gx.getWidth() : gx.getResources().getDisplayMetrics().widthPixels;
            float maxAllowed = Math.max(h, Math.min(380f * density, gw * 0.72f));
            float minW = h * NBAR_IDLE_MIN_WIDTH_RATIO;
            float desired = Math.max(minW, Math.min(maxAllowed, tw + 2f * pad));
            if (Math.abs(w0.width() - desired) > 0.5f) {
                w0.right = w0.left + desired;
            }
            if (fluidbarGxSField != null && fluidbarJkCMethod != null) {
                try {
                    Object jk = fluidbarGxSField.get(gx);
                    if (jk != null) fluidbarJkCMethod.invoke(jk, desired, 0.5f, 0.66f);
                } catch (Throwable ignored) {
                }
            }
            if (Math.abs(lastIdleBarWidth - desired) > 0.5f) {
                lastIdleBarWidth = desired;
                gx.requestLayout();
            }
        } catch (Throwable ignored) {
        }
    }

    private static float nbarIdleTextSize(float density, String text) {
        int cp = 0;
        try {
            cp = text.codePointCount(0, text.length());
        } catch (Throwable ignored) {
        }
        float scale = cp <= 2 ? 1.15f : 1.0f;
        return 13.5f * density * scale;
    }

    private static Paint nbarIdlePaint(float textSize, int color, int alpha) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setTypeface(Typeface.create(Typeface.create("sec", 0), 600, false));
        p.setTextSize(textSize);
        p.setColor(color);
        p.setAlpha(alpha);
        return p;
    }

    private static int resolveNbarTextColor(int index) {
        try {
            if (fluidbarUwKMethod != null) {
                Object v = fluidbarUwKMethod.invoke(null, index);
                if (v instanceof Number) return ((Number) v).intValue();
            }
        } catch (Throwable ignored) {
        }
        return -1;
    }

    private static void drawIdleBarP(Object gxObj, Canvas canvas, Object exObj, RectF rect,
                                     int colorIdx, float alpha) {
        if (canvas == null || rect == null || !(gxObj instanceof View)) return;
        View gx = (View) gxObj;
        Context ctx = bridgeContext;
        if (ctx == null || !NbarSettings.idleEnabled(ctx)) return;
        String text = NbarSettings.idleText(ctx);
        if (text == null || text.trim().isEmpty()) return;
        text = text.trim();
        float a = Math.max(0f, Math.min(1f, alpha));
        if (a <= 0.01f) return;
        float density = 3f;
        try {
            if (fluidbarGxHField != null) density = fluidbarGxHField.getFloat(gx);
        } catch (Throwable ignored) {
        }
        if (density <= 0f) density = 3f;
        float size = nbarIdleTextSize(density, text);
        int color = resolveNbarTextColor(colorIdx);
        Paint paint = nbarIdlePaint(size, color, Math.round(255f * a));
        float tw = paint.measureText(text);
        float pad = NBAR_IDLE_PAD_DP * density;
        float maxW = Math.max(1f, rect.width() - 2f * pad);
        Paint.FontMetrics fm = paint.getFontMetrics();
        float baseline = rect.centerY() - ((fm.ascent + fm.descent) / 2f);
        if (tw <= maxW + 0.5f) {
            canvas.drawText(text, rect.centerX() - (tw / 2f), baseline, paint);
        } else {
            nbarDrawMarqueeText(canvas, paint, text, rect.left + pad, baseline, maxW, density, 0, tw);
        }
    }

    private static void nbarDrawMarqueeText(Canvas canvas, Paint paint, String text, float left,
                                            float baseline, float maxWidth, float density, int owner,
                                            float tw) {
        long now = SystemClock.uptimeMillis();
        String key = owner + "|" + text + "|" + Math.round(paint.getTextSize()) + "|" + Math.round(maxWidth);
        MarqueeState st;
        synchronized (NBAR_MARQUEE_LOCK) {
            st = nbarMarqueeStates.get(key);
            if (st == null) {
                st = new MarqueeState();
                st.text = text;
                st.fontSize = paint.getTextSize();
                st.maxWidth = maxWidth;
                st.textWidth = tw;
                st.overflow = Math.max(1f, tw - maxWidth);
                st.owner = owner;
                st.phase = 0;
                st.phaseStart = now;
                float speedScale = 1f;
                try {
                    if (fluidbarKkMMethod != null) {
                        Object s = fluidbarKkMMethod.invoke(null);
                        if (s instanceof Number && ((Number) s).floatValue() > 0.05f) {
                            speedScale = ((Number) s).floatValue();
                        }
                    }
                } catch (Throwable ignored) {
                }
                long duration = (long) (((st.overflow / (30f * Math.max(1f, density))) * 1000f) / speedScale);
                st.duration = Math.max(200L, duration);
                nbarMarqueeStates.put(key, st);
            } else {
                st.textWidth = tw;
                st.overflow = Math.max(1f, tw - maxWidth);
            }
            st.lastSeen = now;
        }
        float offset = nbarMarqueeOffset(st, now);
        Paint.FontMetrics fm = paint.getFontMetrics();
        float clipL = left;
        float clipR = left + maxWidth;
        float clipT = baseline + fm.ascent - 2f;
        float clipB = baseline + fm.descent + 2f;
        float textX = left - offset;
        boolean leftFade = textX < clipL - 0.5f;
        boolean rightFade = textX + tw > clipR + 0.5f;
        canvas.save();
        canvas.clipRect(clipL, clipT, clipR, clipB);
        if (!leftFade && !rightFade) {
            canvas.drawText(text, textX, baseline, paint);
        } else {
            float pad = Math.max(8f * density, 24f);
            int layer = canvas.saveLayer(clipL - pad, clipT - pad, clipR + pad, clipB + pad, null);
            try {
                canvas.drawText(text, textX, baseline, paint);
                Paint mask = new Paint(Paint.ANTI_ALIAS_FLAG);
                mask.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_IN));
                mask.setColor(Color.BLACK);
                mask.setAlpha(255);
                float width = Math.max(1f, clipR - clipL);
                float leftStop = leftFade ? Math.min(1f, (5f * density) / width) : 0f;
                float rightStop = rightFade ? Math.max(0f, 1f - (8f * density) / width) : 1f;
                if (leftStop > rightStop) rightStop = leftStop;
                int colorL = leftFade ? 0 : Color.BLACK;
                int colorR = rightFade ? 0 : Color.BLACK;
                mask.setShader(new LinearGradient(clipL, 0f, clipR, 0f,
                        new int[]{colorL, Color.BLACK, Color.BLACK, colorR},
                        new float[]{0f, leftStop, rightStop, 1f}, Shader.TileMode.CLAMP));
                float overshoot = Math.max(32f, density * 10f);
                canvas.drawRect(clipL - overshoot, clipT - overshoot,
                        clipR + overshoot, clipB + overshoot, mask);
            } finally {
                canvas.restoreToCount(layer);
            }
        }
        canvas.restore();
        nbarStartMarqueeLoop();
    }

    private static float nbarMarqueeOffset(MarqueeState st, long now) {
        if (st.phase == 0) {
            if (now < st.phaseStart + NBAR_MARQUEE_PRE_MS) return 0f;
            st.phase = 1;
            st.phaseStart += NBAR_MARQUEE_PRE_MS;
        }
        if (st.phase == 1) {
            long elapsed = now - st.phaseStart;
            if (elapsed < st.duration) {
                float t = Math.max(0f, Math.min(1f, elapsed / (float) st.duration));
                float smooth = t * t * (3f - 2f * t);
                return st.overflow * smooth;
            }
            st.phase = 2;
            st.phaseStart += st.duration;
            return st.overflow;
        }
        if (st.phase == 2) {
            if (now < st.phaseStart + NBAR_MARQUEE_HOLD_MS) return st.overflow;
            st.phase = 3;
            st.phaseStart += NBAR_MARQUEE_HOLD_MS;
        }
        long elapsed = now - st.phaseStart;
        if (elapsed >= NBAR_MARQUEE_RETURN_MS) {
            st.phase = 0;
            st.phaseStart = now;
            return 0f;
        }
        float t = Math.max(0f, Math.min(1f, elapsed / (float) NBAR_MARQUEE_RETURN_MS));
        float smooth = t * t * (3f - 2f * t);
        return st.overflow * (1f - smooth);
    }

    private static void nbarStartMarqueeLoop() {
        if (nbarMarqueeLoopRunning) return;
        synchronized (NBAR_MARQUEE_LOCK) {
            if (nbarMarqueeLoopRunning) return;
            nbarMarqueeLoopRunning = true;
        }
        final Handler h = new Handler(Looper.getMainLooper());
        h.postDelayed(new Runnable() {
            @Override
            public void run() {
                long next = 100L;
                try {
                    next = nbarMarqueeTick();
                } catch (Throwable ignored) {
                }
                if (next < 0L) return;
                h.postDelayed(this, Math.max(8L, next));
            }
        }, 16L);
    }

    private static long nbarMarqueeTick() {
        long now = SystemClock.uptimeMillis();
        ArrayList<MarqueeState> list = new ArrayList<>();
        synchronized (NBAR_MARQUEE_LOCK) {
            java.util.Iterator<Map.Entry<String, MarqueeState>> it = nbarMarqueeStates.entrySet().iterator();
            while (it.hasNext()) {
                MarqueeState st = it.next().getValue();
                long age = now - st.lastSeen;
                if (st.phase == 1 || st.phase == 3) {
                    if (age > 350L) {
                        it.remove();
                        continue;
                    }
                } else if (age > 4500L) {
                    it.remove();
                    continue;
                }
                list.add(st);
            }
            if (list.isEmpty()) {
                nbarMarqueeLoopRunning = false;
                return -1L;
            }
        }
        boolean frame = false;
        long nextWake = Long.MAX_VALUE;
        for (MarqueeState st : list) {
            nbarMarqueeOffset(st, now);
            if (st.phase == 1 || st.phase == 3) {
                frame = true;
            } else {
                long wake;
                if (st.phase == 0) wake = st.phaseStart + NBAR_MARQUEE_PRE_MS;
                else wake = st.phaseStart + NBAR_MARQUEE_HOLD_MS;
                long d = wake - now;
                if (d <= 0) frame = true;
                else if (d < nextWake) nextWake = d;
            }
        }
        if (frame) {
            try {
                if (fluidbarGxView != null) fluidbarGxView.postInvalidateOnAnimation();
            } catch (Throwable ignored) {
            }
            try {
                if (lockbarOjView != null) lockbarOjView.postInvalidateOnAnimation();
            } catch (Throwable ignored) {
            }
            return 16L;
        }
        if (nextWake == Long.MAX_VALUE) return 120L;
        return Math.max(8L, Math.min(200L, nextWake));
    }

    private void dumpGxState(String phase, Object gxObj, Class<?> gxClass, Class<?> kkClass) {
        try {
            StringBuilder sb = new StringBuilder("gx state[").append(phase).append("]: ");
            if (gxObj instanceof View) {
                View v = (View) gxObj;
                sb.append("attached=").append(v.isAttachedToWindow())
                        .append(" vis=").append(v.getVisibility())
                        .append(" size=").append(v.getWidth()).append('x').append(v.getHeight())
                        .append(" alpha=").append(v.getAlpha());
            } else {
                sb.append("not-a-view");
            }
            sb.append(" g=").append(fieldString(gxClass, gxObj, "g"))
                    .append(" b1=").append(fieldString(gxClass, gxObj, "b1"))
                    .append(" c1=").append(fieldString(gxClass, gxObj, "c1"))
                    .append(" v0=").append(fieldString(gxClass, gxObj, "v0"))
                    .append(" U1=").append(fieldString(gxClass, gxObj, "U1"))
                    .append(" U2=").append(fieldString(gxClass, gxObj, "U2"))
                    .append(" w0=").append(fieldString(gxClass, gxObj, "w0"))
                    .append(" O4=").append(staticString(gxClass, "O4"))
                    .append(" C4same=").append(staticString(gxClass, "C4").equals(String.valueOf(gxObj)))
                    .append(" kk.e=").append(staticString(kkClass, "e"))
                    .append(" X4=").append(staticString(gxClass, "X4"));
            note(sb.toString());
        } catch (Throwable t) {
            note("dumpGxState failed: " + t);
        }
    }
}
