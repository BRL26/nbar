# Nbar (`dev.brl.nbar`) on Nothing OS 5.0

Last updated: 12/28/26

Standalone Xposed/libxposed module for the Nothing Phone 3a (Nothing OS 5.0 / Android 17, rooted SukiSU). It embeds OneFluid's Now Bar and Lockbar renderer into SystemUI. The renderer core is bundled in `bridge/assets/fluidcore.dex` and loaded through a child-first dex loader, so the standalone module needs no OneFluid APK.

## What is here

- **`bridge/`** - the active buildable Xposed module (see `bridge/README.md`).
- **`OneFluid.apk` / `OneFluid-Lite.apk`** - reference APKs kept locally; not needed by the module at runtime.
- **`jadx-full/`, `jadx-lite/`, `jadx-sysui/`, `jadx-sysui-target/`, `oneui-ref/`** - decompiled references (ignored by git).
- **`PHASE1_COMPATIBILITY.md`** - early OneFluid internals trace.
- **XML dumps/screenshots and investigation scripts** - local artifacts (ignored by git).

## Features (12/28/26)

- Embedded Now Bar in the status bar (`notification_icon_area`) with auto-measurement, max-width clamping for multiple items, and independent expanded window.
- Settings live in `Settings.Global` (`nbar_*`) and are edited in the module's Settings activity:
  - defaults for gap/cutout margin are now **-4 dp** and **-12 dp** (the user's values).
  - media, live, native-hide, actions, lockbar clock/wave, styling and idle-bar controls.
- **Idle bar**: user-chosen text or emoji shown by the Now Bar only when there are no active Now Bar cards; the Lockbar stays hidden while idle. Settings: `nbar_idle_enabled`, `nbar_idle_text`.
- **Marquee scrolling** shared across all text surfaces (collapsed/expanded Now Bar cards, non-media cards, Lockbar canvas text, idle bar). Delay before scrolling is **2.8 s**, hold 1.8 s, smooth return 0.75 s.
- **Lockbar expanded** media title uses semibold 16 dp paint; subtitle/time uses regular 11 dp.
- **Lockbar collapsed** media pill shows the artist name instead of transport controls.
- **AOD**: the Lockbar turn-on pop animation is skipped and the host stays visible while the screen is non-interactive; Lockbar still hides when idle on AOD.
- Expanded Now Bar title scrolls as a single-line marquee with selection set in the RemoteViews hook.

## Build and install

```bash
cd /home/brl/Projects/onefluid/bridge
./build.sh
# -> Nbar.apk
adb -s 100.114.179.56:5555 install -r Nbar.apk
adb -s 100.114.179.56:5555 shell 'su -c "killall com.android.systemui"'
```

Phone access is Tailscale-only (`100.114.179.56:5555`); never use the LAN address.

## Repository

Source is published at <https://github.com/BRL26/nbar> (generated/reference artifacts and APKs are ignored).
Detailed architecture and caveats: `~/Projects/instructions/onefluid-bridge.md`.
