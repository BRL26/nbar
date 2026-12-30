# Nbar (`dev.brl.nbar`)

Last updated: 12/29/26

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
adb -s 100.114.179.56:5555 install -r --no-incremental Nbar.apk
adb -s 100.114.179.56:5555 shell 'su -c "killall com.android.systemui"'
adb -s 100.114.179.56:5555 shell 'su -c "logcat -d -s Nbar:V | tail -120"'
```

If logs after a SystemUI restart still show an old format, force-restart with `killall -9 com.android.systemui`; an incremental install can leave the running process on the old module dex.

Phone access is Tailscale-only; never use the LAN IP.

## Settings keys (`Settings.Global`)

- `nbar_nowbar_enabled`, `nbar_lockbar_enabled` (default on)
- `nbar_show_media`, `nbar_show_live`, `nbar_hide_native_live`, `nbar_hide_native_lock_live`, `nbar_live_actions` (default on)
- `nbar_lockbar_clock`, `nbar_lockbar_wave`, `nbar_lockbar_lines` (default off; lines = white-only outline on AOD), `nbar_lockbar_aod` (default on; show Lockbar on AOD), `nbar_lockbar_lines_nothingos` (default off; thin 16 dp-corner NothingOS AOD line style)
- `nbar_gap_dp` default **-4**, `nbar_cutout_margin_dp` default **-12**
- `nbar_nowbar_lyrics` default `1` (synced lyrics in the expanded Now Bar media card; passed to OneFluid as `nblyr`)
- `nbar_excluded_packages` default empty (comma/space/newline-separated package names hidden from Now Bar and Lockbar)
- `nbar_idle_enabled` default `0`, `nbar_idle_text` default empty (text or emoji shown only when no active Now Bar cards exist)
- Styling keys for look/tone/color/milk/round are applied through `wa.j` at Now Bar startup. Labels in Settings: **Blur opacity** (`nbopac`), **Frost** (`nbmilk`), **Blur intensity** (`nbblur`).

## Hooks and behavior (12/29/26)

- Now Bar: `gx` collapsed view embedded in `notification_icon_area` via `FluidNowBarSlot`; expanded stays an independent `FluidNowBar` window moved by `FluidNowBarWindowProxy`. Pre-draw listener anchors to the measured clock/notification area and clamps width for multiple items. `nnbcard=1` forced. Silent (LOW/MIN importance) notifications are filtered out except calls and progress notifications; call notifications are included; `nbar_excluded_packages` filters items and live chips from both Now Bar and Lockbar. Expanded bottom page indicator is removed by clamping `cx.i` to 1 during `gx.O(Canvas, long)` then restoring it.
- Lockbar: Compose Root element hook wraps `LockscreenElementFactoryImpl` and emits an `AndroidView` (`LockbarComposeHost`) containing `oj`; clock/wave suppressed as before. The host owns bar touches to keep the lockscreen from intercepting Lockbar swipes. On AOD the host is visible only when `nbar_lockbar_aod=1` and there is active Lockbar content (`oj.Q != null` or expanded `E/F2/f3`); an empty AOD hides it.
- Live glass: shared `installBlurHooks` (installed from both `oj` and `gx` hook setup) forces `gz.a` / `gx.r1` / `gx.p1` false and resets `uw.X` fallback; `uw.h` (attached/expanded glass) and `uw.e` (non-attached Now Bar pill material) are hooked after OneFluid draws its real `BackgroundBlurDrawable`, painting a light tint + glow/rim instead of the milky gradient (`nbmilk` controls frost).
- Render hooks (`oj` / `gx`):
  - `oj.m0`: Lockbar collapsed media pill draws artist on the second line and suppresses transport buttons/ripples (`fk.q` depth guard); tapping the collapsed pill opens the compact media card (`openLockbarMediaCard`) instead of the fullscreen player.
  - `oj.G`: expanded content shifted up 12 dp (`E2` adjustment while `F2` is active).
  - `oj.i1` and `gx.E1`: shared marquee engine. Pre-scroll delay `2800 ms`, hold `1800 ms`, return `750 ms`. `nbarDrawMarqueeText` applies Now Bar-style edge fades with a `DST_IN` linear-gradient mask (left 5 dp while scrolled, right 8 dp until the text reaches its end).
  - `gx.Z0` / `gx.P`: idle bar width and centered text/emoji drawing (marquee if wider than the pill). Idle item is `nbar-idle`, injected only when the active Now Bar list is empty and filtered out of the Lockbar list. Idle width uses `8 dp` side padding and `0.82 * pill height` minimum width, so short text/emoji like `:)` gets a tight capsule. `gx.P` also suppresses `ex.b` activity/equalizer bars and overrides overflowing collapsed titles with edge fades matching the visible text (full-layer DST_IN mask; left fade kept while scrolled, right fade removed at the end).
  - `gx.d(RemoteViews)`: expanded title marquee selected. Expanded media progress bar supports tap play/pause and drag scrubbing through `MediaController`.
  - `oj.p1`: steady wake reset (skips AOD-to-Lockbar morph/pop, clears translations and `s2=-1`, cancels any active AOD collapse).
  - `oj.Y`: triggers `triggerLockbarAodCollapse(force)` then returns, so screen-off/AOD cannot park the Lockbar; expanded forms close with OneFluid's own motion before the base line morph.
  - `oj.j1`: triggers AOD collapse and coerces non-interactive `j1(false)` to `j1(true)` while the host is the embedded Lockbar, keeping OneFluid's tick active.
  - `oj.F0`: skipped while `lockbarAodCollapseActive` so OneFluid's instant spring reset cannot snap an expanded→AOD collapse.
  - Expanded→AOD collapse: screen-off with `F2` compact media card invokes cached `oj.u()`; `E` swipe-up list invokes `oj.v()`; `f3` fullscreen player clears `f3` and lets `d3` decay. `isLockbarExpandedAnimating` checks `E/F2/f3` plus active close springs (`A2.b >= 0.002 || |A2.c| >= 0.02`, `d3.b > 0.0005`, list `s[i].b > 0.02 || |s[i].c| > 0.05`), keeping `oj.onDraw` on the native glass path until the collapse settles, then the 340 ms base glass↔line morph runs.
  - AOD drive: pre-draw listener + 100 ms poll reset `s2=-1`; while non-interactive with active content `driveLockbarAod` forces `f4/h4/i4/o4=false`, `S3=1` and invokes `oj.j1(true)` every 500 ms. When there is no active content (or `nbar_lockbar_aod=0`) the host is hidden instead, so empty AOD shows no ghost line. Result: Lockbar stays visible and steady on AOD and wake without the appear fade/scale bounce.
  - **Lockbar Lines / AOD (12/29/26)**: `nbar_lockbar_lines=1` (set in module Settings; the temporary floating LINES/GLASS button and debug screen-state strip were removed). Lines mode applies only to the collapsed lockbar pill on AOD (`isLockbarExpandedAnimating` keeps glass for expanded media cards/player and their close springs). `oj.onDraw` captures the pill rect from `uw.h`, suppresses glass draw (`uw.h` / `k0` / `m0` / `E` / `I0` etc.) once the 340 ms quintic morph finishes, and draws the outline (`drawLockbarLines`) plus captured line text. `oj.i1` reuses the glass text, shifts it left to the line inset (`18 dp`), tints it white, and defers drawing via `lineTextCaptures` until after the glass fade/scale layer is restored at full opacity (fixes invisible AOD text); text marquee uses the shared edge-fade mask. `nbar_lockbar_lines_nothingos=1` draws the NothingOS AOD look (16 dp radius, 0.5 dp border, 32% white). Touching the AOD line wakes the screen, morphs back to glass, and forwards the glass tap action (`lockbar AOD line tap -> forwarded glass tap`). `nbar_lockbar_aod=0` or no active content hides the host on AOD; no line overlay is drawn when nothing is active.
- Lockbar expanded media title paint swapped to semibold 16 dp; subtitle/time regular 11 dp.

## Repository

<https://github.com/BRL26/nbar>
