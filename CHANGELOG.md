# Changelog

All notable changes to Quick Edge, newest first. The same list is shown inside the app under **Settings → About & changes**.

## 1.37
- New app icon (adaptive, with a themed / monochrome layer): a swipe that starts on the edge handle and flies toward the quick panel, soft violet with a mint accent.
- CI: every build is published as a GitHub Release tagged `v<version>` with the changes of that version (taken from this file) as the release notes. Older releases are never deleted.

## 1.36
- Gesture feedback window: a narrow strip on the touched edge instead of the whole screen; no redraw when nothing moves.
- Root helpers: time limit on every root command, idle root shells close after a minute, touch listener limited to the touchscreen (and polled at most ~40 times a second).
- Assigned gestures cached in the edge strip; Action lookup is O(1); torch lookup off the main thread; app icons cached without a PackageManager call.
- R8 shrinking for the release build (`MINIFY=false` in version.properties turns it off).

## 1.35
- New: Settings -> Updates -> Check for updates (reads the latest GitHub release, shows version / build / size, downloads with a progress bar, installs silently with root or through the system installer). Optional once-a-day automatic check.
- New permissions: INTERNET (this feature only) and REQUEST_INSTALL_PACKAGES (non-root install). The repository is baked in by the CI build (`GITHUB_REPOSITORY`); `UPDATE_REPO` in version.properties overrides it for local builds.
- The service starts again by itself after an update (MY_PACKAGE_REPLACED).

## 1.34
- Performance, step 3 (root helper): started only when needed, ends by itself after 2 minutes idle (no resident memory while unused). The first tap / key press after a pause is a little slower; the following ones are instant.
- Back, Home, Recents, Previous app, Screenshot, Screen off, media keys and Assistant are injected through the helper instead of spawning a Java `input` process per gesture (`input keyevent` stays as fallback).
- The helper acknowledges every command, so a forwarded tap is released right after it was injected.

## 1.33
- Performance, step 2 (quick panel): no more 0.8 s refresh timer; tiles update on system change events (plus a slow 5 s safety check) and their states are read off the main thread.
- Volume slider follows volume / ringer broadcasts instead of polling; brightness slider follows the setting through an observer.
- Auto-brightness + root: the real brightness is read every 2.5 s through one persistent root shell (closed when the panel closes) instead of a new `su` process per read.
- Auto-sync tile now updates when sync is changed elsewhere.

## 1.32
- Performance, step 1: changing haptics, quick panel or launcher settings no longer rebuilds the edge windows (only settings that change the strips do).
- Dragging a handle / keyboard slider in Settings no longer writes to storage or refreshes the whole page on every move; the value is saved once when you let go.
- No root `pm grant` process on every service start (only when the permission is missing); the root check is remembered (5 min if root, 3 s if not).

## 1.31
- The gesture handle now looks like the old edge-slider handle (slim Material You tab on the screen edge, light / dark aware, grows while touched).
- **Edge sliders removed.** The quick panel's horizontal volume and brightness sliders are now regular items of its list: add, remove and reorder them in Settings -> Customize quick panel (an existing panel keeps them at the top).
- New **About & changes** screen with the change log of every release (add new notes in `Changelog` + `res/values*/changelog.xml`).
- Credits at the bottom of Settings.

## 1.30
- Level popup is now solid (opaque colors).

## 1.29
- Edge sliders: new **Handle length** setting; the level popup now looks like the system volume panel (round icon button + vertical slider); the keyboard test window is just a text field.

## 1.28
- Edge slider handle redesigned: a slim tab attached to the screen edge (no icon, no arrows), soft light Material You color that follows the system light / dark theme.
- Smoother, tunable drag: the value starts exactly where the drag starts, finger jitter is filtered, volume steps have hysteresis, and Settings -> Edge sliders has a Sensitivity slider.
- The level popup fill uses the same soft color.

## 1.27
- **Settings backup**: Settings -> Backup. Export writes every setting to a JSON file you can save anywhere (system file picker); Import restores it. The on/off state of the service is not changed by an import.
- **Edge sliders**: a dedicated Material You handle on each edge (colors follow the system theme, light or dark). Press it, then drag up / down to change volume or brightness; a level popup slides in and out. Settings -> Edge sliders: choose Off / Volume / Brightness per edge and the handle position.
- Keyboard test dialog: the Run button was removed, the report refreshes by itself while the dialog is open.

## 1.24
- Brightness slider: only the newest value is sent to root, so it no longer lags behind the finger.
- Quick panel no longer refreshes all tiles while brightness is changing.
- App icons are cached and preloaded.
- Keyboard detection runs only when it can actually resize a handle.

## 1.23
- A single tap on the handle is always passed to the system (root); the on/off switch was removed.

## 1.20
- Quick panel and app launcher tiles are icon-only (no labels) to save space.
- Quick panel: the icon next to the volume slider cycles the sound mode (normal / vibrate / silent); the icon next to the brightness slider toggles manual / automatic brightness; both sliders sit on one soft dark rounded backdrop; long-pressing a tile opens the matching system settings page.
- List editor (panel / launcher): drag the handle to reorder, with a delete button next to every item.

## 1.19
- Quick panel tiles are now synced with the real system state instantly (settings observers + system broadcasts, with the 0.8 s refresh kept as a safety net). Fixed state detection for Wi-Fi (airplane mode), Bluetooth, Do Not Disturb and dark mode; a toggled tile shows the new state at once and falls back to the real state if the change did not happen.

## 1.18
- Quick panel tiles now follow the Android 16 quick-settings tile shapes: inactive = fully round, active = filled rounded square, with a spring corner morph on toggle and on press.

## 1.17
16 new actions, and the action pickers are now grouped (Panels / System & navigation / Sound & media / Connectivity / Display / Utilities):
Vibrate mode, Silent mode, Volume panel, Brightness up / down, Auto brightness, Night light, Extra dim, Battery saver, NFC, Location, Auto-sync, Data saver, System settings, Close current app (force stop), Restart SystemUI.
Most toggles need root (without it they open the matching settings screen); Vibrate, Silent, Auto-sync and Volume panel work without root (ringer mode may need Do-Not-Disturb access, which root grants automatically).

## 1.16
- Removed the One-handed mode action.
- The panel / launcher list editors no longer hide the Add button under the navigation bar.
- New **Keep screen on** action (like the Caffeine tile): keeps the screen lit until you tap it again or switch the screen off.

## 1.15
- **Mobile data tile fixed**: the on/off state is read from the default data SIM (multi-SIM safe) and updates immediately, so it can be turned off again. Quick Edge asks root to grant READ_PHONE_STATE for the exact state.
- **Sliders** (volume / brightness): drag as before, and a single tap jumps to the tapped position.
- **Dark mode** action (toggle via `cmd uimode night`), available for gestures and the quick panel.
- **Icons**: all action icons are now Material Symbols Rounded (same family as the Android quick settings icons); tiles switch to the "off" icon (e.g. crossed Bluetooth) when inactive.

## 1.14
- **Keyboard lag fixed**: detection no longer runs `dumpsys input_method` (it made the keyboard app dump its own state while you type). It now reads only the InputMethod window, slowly, at low priority, and the full-screen feedback window is attached only while a strip is being touched.
- **Gesture angles** moved to Settings only: one card for both edges, drag the colored dots on the preview to set the angles, presets (Strict / Default / Wide), sliders, and a finger test.
- **App launcher** window animates exactly like the quick panel (no per-icon animation).
- **On/Off pill button** next to the app title.
- **Accessibility service removed**: Quick Edge is root-based.

## 1.13
- Left edge | Right edge | Settings tabs; app launcher (rows/columns); simplified keyboard detection.
