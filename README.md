<div align="center">

<img src="docs/images/icon.png" alt="Quick Edge icon" width="96"/>

<img src="docs/images/banner.png" alt="Quick Edge: Do more with one swipe. Easier to use. Time saved." width="100%"/>

# Quick Edge

**Root-based edge gestures for Android: swipe, long-swipe, double-tap or hold on the edge of your screen and get a quick panel, an app launcher and 40+ shortcuts at your fingertip.**

![Android](https://img.shields.io/badge/Android-12%2B-3DDC84?logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-Jetpack%20Compose-7F52FF?logo=kotlin&logoColor=white)
![Material You](https://img.shields.io/badge/Material%20You-dynamic%20colors-6750A4)
![Root](https://img.shields.io/badge/Requires-root-critical)
![Languages](https://img.shields.io/badge/Languages-English%20%7C%20%D8%A7%D9%84%D8%B9%D8%B1%D8%A8%D9%8A%D8%A9-informational)

[English](README.md) · [العربية](README.ar.md) · [Changelog](CHANGELOG.md)

</div>

---

## ✨ What is Quick Edge?

Quick Edge puts a slim handle on the left and right edges of your screen (you can also hide it and keep the gestures). Every gesture on it can run any action you choose: go Home, open Recents, take a screenshot, open a **quick settings panel** or an **app launcher**, toggle Wi-Fi, flip the flashlight and much more.

It needs **no accessibility service**: it runs as a lightweight overlay and talks to the system through root, so it is fast, reliable and does not show the "accessibility is on" warning.

## 🚀 Highlights

| | |
|---|---|
| 🖐️ **Edge gestures** | 10 gestures per edge: swipe up / down, diagonal up / down, **long** versions of each, double tap and long press. Each edge is configured on its own. |
| 🎛️ **Quick panel** | Android 16 style tiles (round when off, rounded square when on), volume and brightness sliders, instant sync with the real system state, long-press a tile to open its system settings. |
| 🚀 **App launcher** | Your favorite apps in a grid you size yourself (rows × columns), opened from any gesture. |
| ⚡ **40+ actions** | Navigation, sound & media, connectivity, display and utilities, grouped and ready to assign to any gesture or add to the panel. |
| 🎨 **Material You** | Dynamic colors, light and dark theme, smooth spring animations. The edge handle follows your wallpaper colors. |
| 🛠️ **Make it yours** | Handle width, height, position and distance from the edge; gesture angles; swipe distance; haptic strength; panel size. |
| ⌨️ **Keyboard aware** | The handle shortens while the keyboard is open so it never blocks typing. |
| 💾 **Backup** | Export every setting to a JSON file and import it back anytime. |
| 🌍 **Arabic + English** | Full RTL support and an in-app language switch. |

## 📸 Screenshots

<table>
  <tr>
    <td align="center"><img src="docs/images/gestures.png" width="240"/><br/><sub><b>Gestures per edge</b></sub></td>
    <td align="center"><img src="docs/images/quick-panel.png" width="240"/><br/><sub><b>Quick panel</b></sub></td>
    <td align="center"><img src="docs/images/app-launcher.png" width="240"/><br/><sub><b>App launcher</b></sub></td>
  </tr>
  <tr>
    <td align="center"><img src="docs/images/settings-angles.png" width="240"/><br/><sub><b>Haptics &amp; gesture angles</b></sub></td>
    <td align="center"><img src="docs/images/panel-editor.png" width="240"/><br/><sub><b>Customize the panel</b></sub></td>
    <td align="center"><img src="docs/images/launcher-editor.png" width="240"/><br/><sub><b>Choose launcher apps</b></sub></td>
  </tr>
</table>

## 🖐️ Gestures

Each edge has its own page where you pick the action of every gesture (set it to **None** and the gesture is ignored completely).

| Gesture | Default action |
|---|---|
| Double tap | Recent apps |
| Long press | Quick panel |
| Swipe up | Home |
| Swipe down | Notification shade |
| Diagonal swipe up | Screenshot |
| Diagonal swipe down | Turn screen off |
| Long swipe up / down, long diagonal up / down | None (assign what you like) |

Good to know:

- A **single tap** on the handle is passed through to the app underneath, so the strip never steals normal taps.
- The **system back gesture keeps priority**; horizontal swipes are left to Android (with an optional Back fallback).
- **Visual feedback** (arrows and dots) and **haptics** can be switched off or tuned.
- **Gesture angles** are adjusted visually: drag the colored dots on the preview, use the Strict / Default / Wide presets, or slide a finger over it to test.

## ⚡ Actions

<details>
<summary><b>Show all actions</b></summary>

| Group | Actions |
|---|---|
| **Panels** | Quick panel, App launcher |
| **System & navigation** | Back, Home, Recents, Previous app, Notifications, Quick settings, System settings, Screenshot, Turn screen off, Power menu, Assistant, Camera, Close current app, Restart SystemUI |
| **Sound & media** | Volume up / down, Mute, Volume panel, Vibrate mode, Silent mode, Do Not Disturb, Play / Pause, Next, Previous |
| **Connectivity** | Wi-Fi, Mobile data, Bluetooth, Airplane mode, NFC, Location, Auto-sync, Data saver |
| **Display** | Brightness up / down, Auto brightness, Dark mode, Night light, Extra dim, Auto-rotate, Keep screen on (caffeine) |
| **Utilities** | Flashlight, Battery saver |
| **Quick panel only** | Volume slider, Brightness slider |

</details>

Most toggles need root; without it they open the matching system settings screen instead. Vibrate, Silent, Auto-sync, the Volume panel, the Camera and media keys work without root.

## 📲 Install

1. Download the latest `QuickEdge-vX.Y.apk` from the [**Releases**](../../releases) page.
2. Install it (every build is signed with the same key, so it updates over the previous one).
3. Open Quick Edge → **Grant permissions via root** → switch **On**.

### Requirements

- Android **12 or newer**
- **Root** (Magisk, KernelSU, etc.) for the full experience. Without root the app runs in a limited mode: overlay and a few actions only.
- Permission to *display over other apps* (granted for you by the root button)

## 🔨 Build it yourself

**On GitHub (no setup):**

1. Create a repository and upload everything in this folder (including `.github/` and `keystore/`).
2. Push to `main`. GitHub Actions builds the APK and publishes it under **Releases**.
3. Optional: use your own signing key with the secrets `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD` and `KEY_ALIAS`.

**Locally:** open the project in Android Studio (JDK 17, SDK 35) or run `gradle :app:assembleRelease`.

## 🗂️ Project layout

```
app/src/main/java/com/quickedge/
├── EdgeService.kt      foreground service that owns the edge strips
├── EdgeView.kt         the touch strip + handle: gesture detection
├── HandleStyle.kt      Material You look of the handle
├── Actions.kt          every action (enum + implementation)
├── PanelUi.kt          quick panel UI (tiles, sliders)
├── Launcher.kt         app launcher window
├── PanelEditor.kt      reorder / add / remove panel items
├── AnglesCard.kt       gesture angle editor
├── Backup.kt           settings export / import
├── About.kt            About & changes screen
└── MainActivity.kt     settings screens
```

## 🔢 Versioning & releases

The version shown in the app, the APK name and the GitHub Release all come from [`version.properties`](version.properties). To publish a new version:

1. Bump `VERSION_NAME` (for example `1.37` → `1.38`).
2. Add a `## 1.38` section to [`CHANGELOG.md`](CHANGELOG.md) and the same notes to the in-app change log (`About.kt` + `res/values*/changelog.xml`).
3. Push to `main`.

GitHub Actions then builds the APK and publishes a release named **Quick Edge 1.38**, tagged `v1.38`, with the changes of that version as the release notes. **Older releases are kept**: every version stays available under Releases. Pushing again without bumping the version only refreshes that version's release. `versionCode` is generated from the build time, so every APK installs over the previous one.

## 📝 Changelog

See [CHANGELOG.md](CHANGELOG.md) for the full history, or **Settings → About & changes** inside the app.

---

<div align="center">

Designed &amp; developed by **Ahmed Abd El-Aziz**

Made in Egypt 🇪🇬❤️

</div>
