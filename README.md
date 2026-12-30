# Nbar (`dev.brl.nbar`) on Nothing OS 5.0

Last updated: 12/29/26

Standalone Xposed/libxposed module for the Nothing Phone 3a (Nothing OS 5.0 / Android 17, rooted SukiSU). It embeds OneFluid's Now Bar and Lockbar renderer into SystemUI. The renderer core is bundled in `bridge/assets/fluidcore.dex` and loaded through a child-first dex loader, so the standalone module needs no OneFluid APK.

## What is here

- **`bridge/`** - the active buildable Xposed module (see `bridge/README.md`).
- **`OneFluid.apk` / `OneFluid-Lite.apk`** - reference APKs kept locally; not needed by the module at runtime.
- **`jadx-full/`, `jadx-lite/`, `jadx-sysui/`, `jadx-sysui-target/`, `oneui-ref/`** - decompiled references (ignored by git).
- **`PHASE1_COMPATIBILITY.md`** - early OneFluid internals trace.
- **XML dumps/screenshots and investigation scripts** - local artifacts (ignored by git).

## Features (12/29/26)

- Embedded Now Bar in the status bar (`notification_icon_area`) with auto-measurement, max-width clamping for multiple items, and independent expanded window.
- Settings live in `Settings.Global` (`nbar_*`) and are edited in the module's Settings activity:
  - defaults for gap/cutout margin are now **-4 dp** and **-12 dp** (the user's values).
  - media, live, native-hide, actions, lockbar clock/wave, lockbar lines (`nbar_lockbar_lines`), Show on AOD (`nbar_lockbar_aod`, default on), Fit to NothingOS AOD (`nbar_lockbar_lines_nothingos`, default off), styling, lyrics (`nbar_nowbar_lyrics`, default on), excluded apps (`nbar_excluded_packages`), and idle-bar controls.
- **Idle bar**: user-chosen text or emoji shown by the Now Bar only when there are no active Now Bar cards; the Lockbar stays hidden while idle. Tight pill sizing (`8 dp` side padding, `0.82 * height` minimum width) so short text/emoji like `:)` fits closely. Settings: `nbar_idle_enabled`, `nbar_idle_text`.
- **Marquee scrolling** shared across all text surfaces (collapsed/expanded Now Bar cards, non-media cards, Lockbar/AOD line text, idle bar). Delay before scrolling is **2.8 s**, hold 1.8 s, smooth return 0.75 s; scrolling text gets Now Bar-style edge fades (`DST_IN` gradient mask, left 5 dp / right 8 dp).
- **Notifications**: silent (LOW/MIN importance) notifications are filtered out unless they are calls or progress notifications; call notifications are always allowed. Packages in `nbar_excluded_packages` are hidden from both the Now Bar and Lockbar.
- **Now Bar**: activity/equalizer bars are removed from the collapsed pill; long titles draw with edge fades that follow the real text edges; the expanded media card supports tapping the progress bar to play/pause and dragging it to scrub; the expanded card's bottom page-indicator dots/lines are removed.
- **Lockbar expanded** media title uses semibold 16 dp paint; subtitle/time uses regular 11 dp, and expanded content is shifted up 12 dp.
- **Lockbar collapsed** media pill shows the artist name instead of transport controls, has its own touch ownership/swipe guard, and tapping it opens the compact media card instead of the fullscreen player.
- **Live glass**: the pill/cards keep OneFluid's real `BackgroundBlurDrawable` and replace its milky gradient overlay with a lighter tint + glow/rim, so the live blurred wallpaper stays visible. Settings labels: **Blur opacity** (`nbopac`), **Frost** (`nbmilk`), **Blur intensity** (`nbblur`).
- **AOD**: the Lockbar stays active and steady through doze, controlled by `nbar_lockbar_aod` (default on), and is shown only when there is active Lockbar content — an empty AOD hides the host (no ghost line). OneFluid's appear fade/zoom bounce is skipped on screen-off→AOD and wake: non-interactive `oj.j1(false)` is coerced to `true`, `s2` (the pop fade/scale timestamp) is kept at `-1`, and `oj.p1()` performs a steady wake reset. When the screen turns off with an expanded Lockbar form open (compact media card or swipe-up list), OneFluid's own close animation runs first (`u()`/`v()`; the `F0()` reset is suppressed during the close), then the base glass/line morph takes over.
- Expanded Now Bar title scrolls as a single-line marquee with selection set in the RemoteViews hook (edge fades match the visible text).
- **Lockbar Lines style (12/29/26)**: toggled by `nbar_lockbar_lines` in the module Settings activity (the temporary floating LINES/GLASS button and debug screen-state strip were removed). Lines mode applies only to the collapsed lockbar pill and only on AOD; touching the AOD line wakes to glass and performs the glass tap action. It draws a white-only outline with the same content as the collapsed glass card (media title + artist, non-media title only), left-aligned at the pill's left padding with no icon space, images, glass, or black fill. Line text reuses the glass text renderer's content but is captured/deferred and drawn white at full opacity after glass fades, shifting left during the 340 ms quintic morph (so it doesn't vanish in the alpha-0 glass layer). Expanded cards/player stay normal glass and collapse with OneFluid's motion before the line morph. `Fit to NothingOS AOD` switches the AOD outline to the NothingOS style (16 dp corners, 0.5 dp border at 32% white).

## Build and install

```bash
cd /home/brl/Projects/onefluid/bridge
./build.sh
# -> Nbar.apk
adb -s 100.114.179.56:5555 install -r --no-incremental Nbar.apk
adb -s 100.114.179.56:5555 shell 'su -c "killall com.android.systemui"'
```

If logs after a SystemUI restart still show an old log format, force-restart with `killall -9 com.android.systemui`; an incremental install can leave the running process on the old module dex.

Phone access is Tailscale-only (`100.114.179.56:5555`); never use the LAN address.

## Repository

Source is published at <https://github.com/BRL26/nbar> (generated/reference artifacts and APKs are ignored).
Detailed architecture and caveats: `~/Projects/instructions/onefluid-bridge.md`.
