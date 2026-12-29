# OneFluid → Nothing OS 5.0 (Android 17) compatibility report (Phase 1)

Date: 12/27/26
Target: Nothing Phone 3a (A059 / asteroids), Nothing OS 5.0, Android 17, SystemUI `com.android.systemui`.
References: OneFluid Full 4.131.1-test (`com.fluidmilk.notifications`), OneFluid Lite 1.23.1 (`com.fluidmilk.notifications.lite`), Nothing SystemUI APK (13 dex), One UI 8 source (`oneui-ref/`).

---

## 1. What runs where

### OneFluid Full (the Xposed module)
- Entry: legacy Xposed `assets/xposed_init` = `com.fluidmilk.notifications.Hook`.
- Vector/LSPosed scope in the APK: `com.android.systemui`, `com.samsung.android.biometrics.app.setting`, `android`, `com.samsung.android.bixby.agent`, `com.spotify.music`, `com.sec.android.app.launcher`. Only `com.android.systemui` matters on Nothing OS; Vector's DB currently has scope `com.android.systemui` only.
- The app process `com.fluidmilk.notifications` only hosts settings (`SettingsActivity`, provider `content://com.fluidmilk.notifications.settings`), settings UI, LiteWall/DepthJob/ClockWidgetProvider and ML Kit. The Now Bar / Lockbar rendering code runs inside **`com.android.systemui`** through the Xposed module classloader.
- App manifest permissions: `POST_NOTIFICATIONS`, `VIBRATE`, `USE_FULL_SCREEN_INTENT`, `READ_CONTACTS`, `QUERY_ALL_PACKAGES`, `ACCESS_NETWORK_STATE`, `INTERNET`. **No `SYSTEM_ALERT_WINDOW`.**
- Root is used for setup only (shell `su` commands from the app: sets `Settings.Global heads_up_notifications_enabled=0` in root mode, saves/restores `fluidmilk_prev_edge_lighting`, `fluidmilk_lock_notes_off`, `fluidmilk_headline`, restarts SystemUI / toggles island). It is **not** Shizuku.
- Inside SystemUI, OneFluid uses its own Xposed hooks in `kk` (Now Bar) and `pj` (Lockbar), a `NotificationListener` hook to receive notifications (`Hook.k`), and reflection into SystemUI internals. It never uses an accessibility service or a separate overlay app.

### OneFluid Lite (non-root)
- Separate app `com.fluidmilk.notifications.lite` with a `NotificationListenerService` (`LiteListener`) and an `AccessibilityService` (`LiteAccess`).
- Same renderer code (`wx`, the same class as Full's `gx`) with `this.a = viewGroup == null`; in that mode it creates window type `LiteAccess.c() ? 2032 : 2038` (accessibility overlay) and an `alpha=0.8` window. Lite also contains Lockbar code (`qj`) but it lives in the Lite app process, not SystemUI.
- Lite was tested earlier: notification listener + accessibility access are granted; it was left on the Fluid Island settings page. Its overlay is useful as a **visual reference / fallback**, not as the SystemUI bridge base.

---

## 2. Fluid Bar (Now Bar) trace — Full

- Renderer: `defpackage.gx extends FrameLayout` (Full sets instance field `this.a = false` in the constructor).
- Window: created in the `gx(ViewGroup)` constructor via `createWindowContext(display0, 2017, null)` (context from the anchor view); `WindowManager.LayoutParams(-1, 1, 2017, 25166632, -3)`, gravity `START|TOP`, `layoutInDisplayCutoutMode=3`, `fitInsetsTypes=0`, title **`FluidNowBar`**, `privateFlags |= 536870992` (in non-`a` mode).
- Attach path: `gx.g(ViewGroup anchor)` → static `l0(anchor)` caches Samsung ids → `new gx(anchor)` → `b()` adds the window via `WindowManager.addView`, sets `gx.C4`, logs `now bar: window added`; in non-`a` mode it disables the anchor RecyclerView item animator and sets the anchor alpha to 0; in `a` mode it instead posts `a2` and relies on a standalone bar.
- Data: static `gx.a()` reads field `mOngoingActivityLists` (static List) of Samsung class `com.android.systemui.statusbar.phone.ongoingactivity.OngoingActivityDataHelper` using OneFluid's `kk.a` SystemUI classloader. Each item is read by reflection (`Z()`): `mNotiID`, `mIsMediaOngoingData`, `mPrimaryInfo`, `mSecondaryInfo`, `mOngoingOAExpandView` (RemoteViews card), `mCustomExpandedCardView`, `mPendingIntent`, `mChipBackground`, `mUserId`, `mAppIcon`, `mCardIcon`, `mChipIcon`, `mNotificationEntry.mSbn`.
- Media: SBN extra `android.mediaSession` token → `MediaController`; fallback `MediaSessionManager.getActiveSessions`.
- Charging: `m4` battery `BroadcastReceiver` (`ACTION_BATTERY_CHANGED`), gated by setting `nbchg`.
- Hooks (`kk.f()`):
  - Samsung only: `OngoingChipAdapter` (`onBindViewHolder`, `getItemCount`), `VisibilityTransition.createScaleAnimation`, `ChipAnimationController$startChipTransitionAnimation$3.run`, `TouchInterceptFrameLayout.onTouchEvent`, `OngoingActivityController` (`initCapsuleLayout`, `updateParentViewVisibility`, `shouldVisible`, `onAsyncInflationFinished`, `OaDataListChanged`, `update`, `updateMediaChipData`, `add$1`, `remove`, `updateChipInfo`, `onConfigChanged`), card opener.
  - Surviving on Nothing OS: `NotificationPanelViewController.updateExpansionAndVisibility` and `StatusBarWindowStateController$commandQueueCallback$1.setWindowState` only → on-device log `FluidMilk: now bar: hooked, 2`; no window is ever added.
- Samsung view/resource dependencies: ids `ongoing_activity_chip_primary`, `ongoing_activity_chip_secondary`, `samsung_ongoing_cast_chip`, `capsule_item_top_layout`, `capsule_item_app_icon`, `capsule_item_noti_expanded_info`, `capsule_remote_container`, `ongoing_activity_capsule`, `capsule_recyclerview`, `ongoing_activity_chip_background`, `ongoing_activity_chip_icon`, `clock`, `status_bar_height`, `notificationIcons`; dimens `ongoing_activity_chip_height`, `ongoing_appops_chip_height`, `capsule_height`, `ongoing_activity_capsule_height`, `status_bar_padding_top/start`, `status_bar_clock_size`, `rounded_corner_content_padding`; font `Typeface.create("sec")`.
- Full has a second rendering path behind instance field **`this.a`**: `a=true` is the standalone/AOSP-like bar (used by Lite's `wx` when no anchor exists); it does not need Samsung chip views. Full's constructor still sets `a=false` and always makes a type-2017 window. Setting `a=true` before `b()` avoids Samsung view inflation, but `gx.a()` still needs a data list; static `gx.V4` caches the reflected `mOngoingActivityLists` field, so a bridge can set `V4` to a bridge-owned Field or hook `gx.a()`.
- Settings seen in ``wa`` (OneFluid preference keys): `nb` (master Now Bar, default 0), `nblook`, `nblx`, `nbchg`, `nbcard`, etc. Defaults when no settings are loaded: `nb=0, lb=0, fclk=-1, aodc=-1` (the last two are derived in `wa.d(null)`: `fclk = lb && lbclock`, `aodc = fclk`).

---

## 3. Lockbar trace — Full

- Renderer: `defpackage.oj extends View`, fullscreen overlay window title **`FluidLockbar`**, `LayoutParams(-1, -1, 2017, 25166632, -3)`, gravity 51, `layoutInDisplayCutoutMode=3`, `privateFlags |= 536870992`, created in `vg` case 21 via `createWindowContext(display0, 2017, null)` when `pj.o() || pj.l() || pj.a()` (`lb` / `fclk` / `aodc`) and `pj.a`/`pj.b` set. Separate AOD clock window title **`FluidAodClock`** type **2036**, flags `16778008`, `r0()`.
- Hooks `pj.h()`:
  - `StatusBarKeyguardViewManager` constructors + `reset`, `onStartedWakingUp`, `onScreenTurnedOn`, `updateStates`, `show`, `hide`, `onFinishedGoingToSleep`, `setOccluded`, `onKeyguardFadedAway`.
  - `KeyguardViewMediator` `keyguardGoingAway`, `handleStartKeyguardExitAnimation`, `onStartedGoingToSleep`, `onStartedWakingUp`.
  - `DozeServiceHost.dozeTimeTick`.
  - `NotificationShadeWindowView.dispatchTouchEvent` (tries `com.android.systemui.shade.NotificationShadeWindowView` first, then legacy `...statusbar.phone...`).
  - `KeyguardStateControllerImpl` `notifyKeyguardGoingAway`, `notifyKeyguardFadingAway`, `notifyKeyguardState`, `notifyKeyguardDoneFading`.
  - All these classes exist on Nothing OS; method names verified present (e.g. `StatusBarKeyguardViewManager.show/hide/reset/updateStates/onStartedWakingUp/onFinishedGoingToSleep/setOccluded/onKeyguardFadedAway`, `KeyguardViewMediator.onStartedGoingToSleep/onStartedWakingUp/handleStartKeyguardExitAnimation`, `DozeServiceHost.dozeTimeTick`, `NotificationShadeWindowView.dispatchTouchEvent`).
- **What `fclk` controls** (`pj.l()` = `wa.j("fclk")`): it is the "Fluid Clock" master switch. `wa` derives it as `lb && lbclock` when unset; `aodc` mirrors it. Lockbar gating requires **`fclk=1`** (`pj.l()`) and **`N3 != null`**; `fclk=0` forces Lockbar off, and also disables OneFluid's own clock drawing and AOD clock. It is not the Lockbar card switch itself (`lb` is).
- Clock anchor `N3`: `oj.M()` reads `V` = NotificationShade root view (from `WindowManagerGlobal.mViews`, title contains `NotificationShade`); first searches all descendants for resource entry name `facewidget_clock_container`; otherwise `t()` heuristic finds views whose class or resource id contains `clock` (excluding names containing header/status/statusbar/fluidmilk), height 40dp..45% screen, top area < 50%. If none, `Q3 = "Samsung's not found (ours off)"` and Lockbar stays off (`z3 = ... && pj.l() && N3 != null && !s()`).
- Native clock hiding: `oj.N0()` sets `transitionAlpha=0` on `N3` and other clock views found by `q0`/`t`; `U()`/`X()` restore them. This only touches views it found; it cannot hide Nothing's Compose clock unless we expose an equivalent view/controller.
- Lockbar content data: `gx.a()` Samsung list + DND notifications (channel id contains `ZEN`) + `Hook` notification cache (`vy.v`) + `MediaSessionManager` active sessions + notification-count card (`lbcnt`) + Samsung extras (`com.samsung.android.biometrics.app.setting` LOCK_TOUCH broadcasts, `sem_fingerprint_vi_effect`, `Typeface("sec")`, Settings.System `aod_show_state`).

---

## 4. Nothing OS 5.0 equivalents found in SystemUI

### Keyguard / lock screen view hierarchy
- `com.android.systemui.shade.NotificationShadeWindowView` contains `R.id.keyguard_root_view` (from `ShadeViewProviderModule`; also referenced by `SceneWindowRootView` `findViewById(R.id.keyguard_root_view)`).
- `com.android.systemui.keyguard.ui.view.KeyguardRootView extends ConstraintLayout` (id `keyguard_root_view`), bound by `KeyguardRootViewBinder.bind(...)` from `KeyguardViewConfigurator`.
- Clock views are **real Views** added into that ConstraintLayout by `KeyguardClockViewBinder.addClockViews(ClockController, ConstraintLayout)`; small/large clock ids from `ClockViewIds.LOCKSCREEN_CLOCK_VIEW_SMALL/LARGE`; `ClockSection` applies constraints and sets visibility/alpha per active clock face; `KeyguardClockViewBinder` also handles burn-in layer and clock size transitions.
- On top of that, the visible lock screen is Compose: `SceneWindowRootView` → `scene_container_root_composable` → `LockscreenScene` / `LockscreenContent` (Compose) with `LockscreenElements`; `ClockRegionElementProvider` emits Compose `SmallClockRegionElement` / `LargeClockRegionElement` using `KeyguardClockViewModel` state (`clockBounds` = `VRectF`, `isClockVisible`, `hideByUnlockTransition`, `clockShouldBeCentered`, `widgetExpanded`) and draws/positions the clock region inside the scene. `LockscreenContent` also tags a Compose node `sysuiResTag("keyguard_root_view")` and drives `KeyguardRootViewTransitionController`.
- Practical note: at runtime we must enumerate `NotificationShadeWindowView` and locate the visible clock view/bounds; there may be both view-based clock views in `keyguard_root_view` (possibly hidden/visibility 4 when Compose path active) and the Compose clock element.

### Keyguard transitions / state
- `StatusBarKeyguardViewManager`, `KeyguardViewMediator`, `KeyguardStateControllerImpl`, `StatusBarWindowStateController` (all present; OneFluid hooks mostly resolve).
- `KeyguardRootViewTransitionController` (`hideByUnlockTransition` StateFlow, fingerprint auth handling, conceal holds) and `KeyguardRootViewVisibilityController` (DozeHost + `AODController` callbacks, wakefulness, `visibilityFlow`/`visibilityLive`).
- `KeyguardInteractor` exposes `isDozing()`, `dozeTimeTick()`, `dozeAmount()`, `isKeyguardShowing()`, `isKeyguardOccluded()`, `isDreaming()`, `isAodAvailable()` etc.
- `KeyguardClockViewModel` (StateFlows: `isClockVisible`, `hideByUnlockTransition`, `clockSize`, `currentClock`, `clockShouldBeCentered`, `getClockEventController().getSmallClockBounds()`, `burnInLayer`).

### AOD / doze
- `com.nothing.systemui.doze.AODController`: `shouldShowAOD` StateFlow; `AODControllerCallback.showAODStateChange()`; reads Settings.Secure `aod_display_mode`, `nt_aod_start_time`, `nt_aod_end_time`, `wake_gesture_enabled`, `doze_tap_gesture`; no `aod_show_state` Settings.System key exists.
- `DozeServiceHost` (`dozeTimeTick()` present), `DozeServiceHostEx`, `KeyguardRootViewVisibilityController` (listens to AODController + DozeHost), `KeyguardViewMediator`, `KeyguardInteractor`.
- Nothing's `KeyguardClockState` (`mClockAlignCentered`, `mClockSizeNormal`) is a tiny state holder used around lock clock layout.

### Ongoing activity chip model (AOSP, present in Nothing SystemUI)
- `OngoingActivityChipsViewModel` combines only these sources: `ScreenRecordChipViewModel`, `ShareToAppChipViewModel`, `CastToOtherDeviceChipViewModel`, `CallChipViewModel`, `NotifChipsViewModel` (status-bar notification chips). There is **no** Samsung `OngoingActivityDataHelper`/`OngoingActivityController`/`OngoingChipAdapter` in Nothing OS.
- `OngoingActivityChipModel`:
  - `Inactive(shouldAnimate, transitionManager)`
  - `Active(key, notificationKey, isScreenShareNotification, managingPackageName, isImportantForPrivacy, icon: ChipIcon, content: Content, colors: ColorsModel, clickBehavior, transitionManager, isHidden, shouldAnimate, decorativeIcon, instanceId)`
  - `Content` subtypes: `IconOnly`, `Timer(Chronometer, Format, SystemClock)`, `ShortTimeDelta(time, SystemClock)`, `Countdown`, `Text`, `TextVariants`.
  - `ChipIcon` subtypes: `StatusBarNotificationIcon`, `SingleColorIcon`.
  - Click behaviors: `None`, `ExpandAction`, `ShowHeadsUpNotification`, `HideHeadsUpNotification`.
- Also present: `StatusBarHeadline` / `HeadlineImpl` (AOSP headline pill) and `SystemEventChipAnimationController(+Ex)`, `OngoingActivityChipKt` Compose rendering.
- Data source mapping for the bridge:
  - Media: `MediaSessionManager.getActiveSessions` / SBN `android.mediaSession` extra (works in SystemUI without Samsung extras).
  - Timer: notifications (e.g. Google Clock stopwatch/timer ongoing notification extras, or any notification carrying `android.chronometer` / `setUsesChronometer`) from `NotificationListener` / `vy` notification cache.
  - Charging: `ACTION_BATTERY_CHANGED` receiver (standard Android) / Nothing `m4` equivalent.
  - NotificationListener exists at `com.android.systemui.statusbar.NotificationListener` and OneFluid's own NotificationListener hook already attaches on Nothing OS (`FluidMilk: started, source: SystemUI listener hook (1)`).

---

## 5. Compatibility table

Legend: **Bridge** = what the OneFluid compatibility module (SystemUI scope) has to do; **Risk** = technical risk on Nothing OS 5.0.

| # | OneFluid need | Nothing OS equivalent | Bridge | Risk |
|---|---|---|---|---|
| 1 | Fluid Bar drawing surface (`gx` full-screen-ish overlay, type 2017, title `FluidNowBar`) | SystemUI itself can create type-2017 windows with its own WindowManager/window context; Nothing uses SystemUI windows for shade/keyguard | Run Full's own `gx` renderer from the bridge inside SystemUI (obtain class via module classloader/load Full APK classes); let `gx` keep its own type-2017 `FluidNowBar` window | Medium: class/cl loader access to Full's `gx` not yet proven; SystemUI has `INTERNAL_SYSTEM_WINDOW`, so window add should work |
| 2 | Samsung `OngoingActivityDataHelper.mOngoingActivityLists` data | `OngoingActivityChipsViewModel` (AOSP) + `NotificationListener` + `MediaSessionManager` + battery broadcast | Bridge feeds `gx.a()` (set `gx.V4` to a bridge Field, or hook `gx.a()`) and synthesizes the fields `gx.Z()` reads; real data from media sessions, notifications, battery | Medium: synthetic item types must match `gx` reflection expectations (`mNotiID`, `mIsMediaOngoingData`, `mPrimaryInfo`, `mNotificationEntry.mSbn`, etc.) |
| 3 | Samsung chip views / layouts (`ongoing_activity_capsule`, `capsule_*`, `ongoing_activity_chip_primary`, Samsung `sec` font) | Nothing has some AOSP resource names (`ongoing_activity_chip_*` layouts/ids/dimens, `clock` id) but **no** Samsung capsule/facewidget views | Flip Full `gx.a=true` (standalone drawing path) so Samsung chip views are not inflated; ignore Samsung capsule ids cached by `l0()` | Low-Medium: standalone path was compiled into Full but hardcoded off; constructor still makes a type-2017 window; need runtime test |
| 4 | Samsung hook triggers (`OngoingChipAdapter`, `OngoingActivityController`, `TouchInterceptFrameLayout`, `ChipAnimationController`) | Classes absent; only `NotificationPanelViewController.updateExpansionAndVisibility` + `StatusBarWindowStateController$commandQueueCallback$1.setWindowState` resolve | Bridge creates/attaches `gx` itself and updates it on system events (unlock, shade, rotation, battery, media) instead of relying on Samsung triggers | Medium: lifecycle/touch interception/expand behavior must be driven from bridge |
| 5 | Notification capture (`Hook` notification cache / `NotificationListener`) | `com.android.systemui.statusbar.NotificationListener` exists and OneFluid's hook starts on it | Reuse OneFluid's captured SBNs or hook the same Nothing `NotificationListener`; no Samsung class needed | Low |
| 6 | Charging (`m4` battery receiver, `nbchg`) | Standard `Intent.ACTION_BATTERY_CHANGED`; Nothing's battery/alerts stack | Bridge (or existing `m4`) registers a battery receiver and feeds charging item to `gx` | Low |
| 7 | Media controls (SBN `android.mediaSession` / `MediaSessionManager`) | Standard Android media session APIs + Nothing media controls; `MediaElementProvider` on lockscreen | Bridge reads active `MediaController` (or SBN token) and feeds media item; reuse Full's own `MediaController` drawing | Low-Medium |
| 8 | Lockbar overlay (`oj`, type 2017 `FluidLockbar`; AOD clock type 2036 `FluidAodClock`) | Standard SystemUI window types; SystemUI uid can add them | Reuse Full's `oj`/`vg`/`pj` code; create anchor/clock; keep OneFluid hooks on standard SystemUI classes | Medium: AOD window type 2036 + flags need runtime verification; `oj` uses Samsung-only minor pieces (biometric broadcast, `sec` font) that should be optional |
| 9 | Lockbar clock anchor `N3` (`facewidget_clock_container` view or `clock`-named View) | No `facewidget_clock_container`; view-based clock views (`ClockViewIds`) in `keyguard_root_view` + Compose clock region | Add invisible View at the real clock bounds inside `keyguard_root_view` (or scene view) and hand it to `oj` as `N3`; keep bounds synced to clock view/layout changes | Medium: need exact clock view/bounds at runtime, visibility on AOD/unlock, rotation; if Compose clock has no View, anchor must track Compose bounds from `KeyguardClockViewModel.clockBounds` |
| 10 | Hide Nothing's native clock (`oj` sets `transitionAlpha=0` on found clock views) | View clock in `keyguard_root_view` can be hidden with `setTransitionAlpha/setAlpha`; Compose clock is rendered inside scene (`ClockRegionElementProvider` reads `KeyguardClockViewModel.isClockVisible`/alpha state) | First hide/suppress view-based clock if present; for Compose clock, hook/observe `KeyguardClockViewModel` (`isClockVisible` StateFlow) or `ClockRegionElementProvider`/`KeyguardClockViewBinder`, or alpha the Compose host only for clock element | High: Compose state/Kotlin flow internals; must research and verify, do not hide native clock until anchor works |
| 11 | Samsung `Settings.System aod_show_state` | No such key; Nothing has `AODController.shouldShowAOD` StateFlow + `DozeServiceHost` + `KeyguardRootViewVisibilityController` | Bridge listens to `AODController` / `DozeServiceHost` / DozeHost callbacks (or hook `AODController`/`KeyguardRootViewVisibilityController`) and drives Lockbar/AOD states | Medium |
| 12 | Samsung Lockbar extras (`com.samsung.android.biometrics.app.setting` LOCK_TOUCH, `sem_fingerprint_vi_effect`) | Nothing has `NTUdfpsView`, `UdfpsTouchOverlay`, fingerprint controller; no Samsung broadcasts | Skip Samsung broadcasts/haptics; rely on standard keyguard state and Nothing fingerprint state if needed | Low for core; cosmetic/haptic gaps |
| 13 | Samsung `Typeface.create("sec")` | Missing font falls back to default typeface | Keep as-is (fallback) or map to Nothing's font; purely visual | Low |
| 14 | OneFluid settings (`wa.j`) / Vector scope | OneFluid settings provider works (`content://com.fluidmilk.notifications.settings`, via root; `content call` output capture over adbssh was empty but provider is present) | Bridge reads/writes its own prefs or uses OneFluid provider; for a separately loaded `gx` copy set `wa.j` defaults/fields via reflection; if using live Full module classloader settings are already loaded | Low-Medium |
| 15 | AOD/lockscreen system events for full behavior | `KeyguardViewMediator`, `StatusBarKeyguardViewManager`, `KeyguardStateControllerImpl`, `DozeServiceHost`, `AODController`, `KeyguardRootViewTransitionController` | Hook AODController/DozeServiceHost + standard keyguard hooks; test lock/unlock/AOD/rotation/SystemUI restart | Medium |

### Things that cannot (or should not) be carried over
- **Samsung `OngoingActivityDataHelper` / `OngoingActivityController` / `OngoingChipAdapter` / `TouchInterceptFrameLayout` / chip animation classes**: absent from Nothing SystemUI; cannot be hooked. Any behavior relying on Samsung's ongoing-activity pipeline must be recreated in the bridge or replaced by `gx`'s standalone path.
- **Samsung lock screen `facewidget_clock_container` and `KeyguardClockSwitch`**: absent; must use a bridged anchor + Compose-aware clock handling.
- **Samsung biometrics broadcasts / One UI's `sec` font / `aod_show_state` setting**: not present; only cosmetic/optional or replaced by Nothing AOD APIs.
- **Repackaging or modifying OneFluid/SystemUI APKs**: not done; the bridge uses runtime hooks/loads from installed APKs only.
- **Full's Samsung chip path (`gx.a=false`)**: cannot work unmodified on Nothing OS (needs Samsung views/data/triggers); do not rely on it. Standalone `gx.a=true` path is the reuse target for Fluid Bar.

### Full vs Lite: better base per feature
- **Fluid Bar: Full is the better base.** Same renderer implementation as Lite, but Full's `gx` is designed for SystemUI (type 2017 window, SystemUI window context, SystemUI Xposed hooks, existing notification capture) and the user-requested experiment is `gx.a=true` in Full. Lite's `wx` is the same UI code with an accessibility overlay wrapper (`LiteAccess` check → 2032/2038), so Lite is useful as a **rendering reference** and as a non-root fallback if Full classloading fails, but it is not the preferred SystemUI bridge base.
- **Lockbar: Full is the only real base for the SystemUI bridge.** Lite bundles `qj` renderer code too, but runs it from the Lite app process (overlay/accessibility context), not SystemUI; Full has the keyguard/doze hooks (`pj.h()`) and SystemUI window privileges. The bridge should reuse Full's `oj`/`pj`/`vg` with the standard keyguard hooks, plus our N3 anchor and AOD/doze bridge.
- **AOD/doze and unlock transitions: Full + bridge**, because Full already hooks `DozeServiceHost.dozeTimeTick`, `KeyguardViewMediator`, `StatusBarKeyguardViewManager`, `NotificationShadeWindowView.dispatchTouchEvent`; we add `AODController`/`DozeServiceHost` handling for Nothing's AOD state.

---

## 6. Proposed bridge scope and experiment plan

- Separate Vector module `dev.brl.onefluidbridge`, scope `com.android.systemui` only. No OneFluid or SystemUI APK modifications.
- Phase 2a: module loads and logs; verify Vector CLI enable/disable from adb.
- Phase 2b: load Full's `gx` via the bridge (classloader test first), flip `gx.a=true`, set `gx.V4`/`gx.a()` to return one hardcoded item, attach the bar → screenshot + logs. If classloader access fails, fall back to loading classes from the installed OneFluid APK with a `DexClassLoader` and supply Xposed API stubs.
- Phase 2c: confirm `fclk` controls Fluid Clock/Lockbar gate; inject invisible View into `keyguard_root_view` at the Compose clock bounds; hand to OneFluid as `N3`; verify Lockbar on. Do not hide Nothing's clock yet; investigate Compose-level hiding (`KeyguardClockViewModel.isClockVisible`, `ClockRegionElementProvider`, `KeyguardClockViewBinder`) and report.
- Later: real data (charging from `ACTION_BATTERY_CHANGED`, media from MediaSession, timers from notification extras), anchor tracking for clock size/position changes, native clock hiding, AOD/transition handling, rotation/SystemUI restart robustness.
