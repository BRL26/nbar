# Nbar (`dev.brl.nbar`)

Last updated: 12/28/26

Standalone Xposed/libxposed API 102 module scoped to `com.android.systemui`. It bundles OneFluid's renderer core (`assets/fluidcore.dex`) and loads it with a child-first classloader; SystemUI hosts the embedded Now Bar and Lockbar directly.

## Layout

- `src/dev/brl/nbar/NbarModule.java` - module entrypoint, settings dispatch, Now Bar embedding/measurement/clamping, Lockbar Compose Root integration, notification hooks, idle bar, marquee engine and render hooks.
- `src/dev/brl/nbar/NbarSettings.java` - `Settings.Global` `nbar_*` keys/defaults, clamps, reset.
- `src/dev/brl/nbar/SettingsActivity.java` - in-app settings UI (switches, sliders, dialogs including idle text/emoji).
- `src/dev/brl/nbar/ChildFirstDexLoader.java` - child-first loader over `assets/fluidcore.dex` + module APK, parent = host SystemUI loader.
- `src/dev/brl/nbar/ClockAnchorView.java`, `FakeItem.java`, `FakeItems.java`, `RealItem.java` - host-side anchor/item types.
- `src/android/...`, `src/de/robv/android/xposed/...` - bundled compatibility shims used by the core.
- `assets/fluidcore.dex`, `assets/xposed_init`, `META-INF/xposed/` - packaged module payload and metadata.
- `res/` - settings UI, now-bar action button and expanded-card layout.
- `build.sh` - direct `aapt2` + `javac --release 8` + `d8` + `zipalign` + `apksigner` build (no Gradle).

## Build

Requirements: Android SDK with build-tools, `javac`/`keytool`, and the libxposed API jar. `XPOSED_API` defaults to `~/Projects/iconpeel/libs/libxposed-api-102.jar`.

```bash
cd /home/brl/Projects/onefluid/bridge
./build.sh
# -> Nbar.apk
```

If `onefluid-bridge.keystore` is missing, `build.sh` generates one automatically (it is git-ignored).

## Install / test

```bash
adb -s 100.114.179.56:5555 install -r Nbar.apk
adb -s 100.114.179.56:5555 shell 'su -c "killall com.android.systemui"'
adb -s 100.114.179.56:5555 shell 'su -c "logcat -d -s Nbar:V | tail -120"'
```

Phone access is Tailscale-only; never use the LAN IP.

## Settings keys (`Settings.Global`)

- `nbar_nowbar_enabled`, `nbar_lockbar_enabled` (default on)
- `nbar_show_media`, `nbar_show_live`, `nbar_hide_native_live`, `nbar_hide_native_lock_live`, `nbar_live_actions` (default on)
- `nbar_lockbar_clock`, `nbar_lockbar_wave` (default off)
- `nbar_gap_dp` default **-4**, `nbar_cutout_margin_dp` default **-12**
- `nbar_nowbar_lyrics` default `1` (synced lyrics in the expanded Now Bar media card; passed to OneFluid as `nblyr`)
- `nbar_excluded_packages` default empty (comma/space/newline-separated package names hidden from Now Bar and Lockbar)
- `nbar_idle_enabled` default `0`, `nbar_idle_text` default empty (text or emoji shown only when no active Now Bar cards exist)
- Styling keys for look/tone/color/milk/round are applied through `wa.j` at Now Bar startup.

## Hooks and behavior (12/28/26)

- Now Bar: `gx` collapsed view embedded in `notification_icon_area` via `FluidNowBarSlot`; expanded stays an independent `FluidNowBar` window moved by `FluidNowBarWindowProxy`. Pre-draw listener anchors to the measured clock/notification area and clamps width for multiple items. `nnbcard=1` forced. Silent (LOW/MIN importance) notifications are filtered out except calls and progress notifications; call notifications are included; `nbar_excluded_packages` filters items and live chips from both Now Bar and Lockbar.
- Lockbar: Compose Root element hook wraps `LockscreenElementFactoryImpl` and emits an `AndroidView` (`LockbarComposeHost`) containing `oj`; clock/wave suppressed as before. The host owns bar touches to keep the lockscreen from intercepting Lockbar swipes.
- Render hooks (`oj` / `gx`):
  - `oj.m0`: Lockbar collapsed media pill draws artist on the second line and suppresses transport buttons/ripples (`fk.q` depth guard); tapping the collapsed pill opens the compact media card (`openLockbarMediaCard`) instead of the fullscreen player.
  - `oj.G`: expanded content shifted up 12 dp (`E2` adjustment while `F2` is active).
  - `oj.i1` and `gx.E1`: shared marquee engine. Pre-scroll delay `2800 ms`, hold `1800 ms`, return `750 ms`.
  - `gx.Z0` / `gx.P`: idle bar width and centered text/emoji drawing (marquee if wider than the pill). Idle item is `nbar-idle`, injected only when the active Now Bar list is empty and filtered out of the Lockbar list. `gx.P` also suppresses `ex.b` activity/equalizer bars and overrides overflowing collapsed titles with edge fades matching the visible text (full-layer DST_IN mask; left fade kept while scrolled, right fade removed at the end).
  - `gx.d(RemoteViews)`: expanded title marquee selected. Expanded media progress bar supports tap play/pause and drag scrubbing through `MediaController`.
  - `oj.p1`: steady wake reset (skips AOD-to-Lockbar morph/pop, clears translations and `s2=-1`).
  - `oj.Y`: no-op, so screen-off/AOD cannot park the Lockbar.
  - `oj.j1`: non-interactive `j1(false)` coerced to `j1(true)` while the host is the embedded Lockbar, keeping OneFluid's tick active.
  - AOD drive: pre-draw listener + 100 ms poll reset `s2=-1`; while non-interactive `driveLockbarAod` forces `f4/h4/i4/o4=false`, `S3=1` and invokes `oj.j1(true)` every 500 ms; overlay visibility is never hidden while non-interactive. Result: Lockbar stays visible and steady on AOD and wake without the appear fade/scale bounce.
- Lockbar expanded media title paint swapped to semibold 16 dp; subtitle/time regular 11 dp.

## Repository

<https://github.com/BRL26/nbar>
