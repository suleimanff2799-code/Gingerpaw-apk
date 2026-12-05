# GingerPaws 🐈

A ginger cat that lives above your other apps. Native Android: Kotlin, Jetpack Compose UI, `WindowManager` overlay
(`TYPE_APPLICATION_OVERLAY`) hosted by a foreground service. No accessibility service, no network.

## Get the APK (no Android Studio needed)
1. Create a new GitHub repo and push this folder (or upload via the web UI).
2. Open the repo's **Actions** tab → **Build APK** (runs on every push; also "Run workflow").
3. Download the `GingerPaws-apk` artifact → install `app-debug.apk` (enable "install unknown apps").
   Or locally: `gradle assembleDebug` (Gradle 8.7, JDK 17, Android SDK 34) → `app/build/outputs/apk/debug/`.

## Layout
- `CatBrain.kt` – autonomous behaviour engine (weighted random actions, anti-repeat, tiredness, reactions)
- `CatView.kt` – rendering (crossfade + procedural squash/sway/bob) and gesture recognition
- `CatOverlayService.kt` – overlay window, adaptive ticker, screen on/off handling, long-press menu, notification
- `MainActivity.kt` – Compose UI (home, settings, permission flow)
- `assets/cat/classic/*.png` – 20 transparent poses cut from your sheet + generated `sit_blink.png`
- `res/raw/*.wav` – synthesized meow / purr / sleep / play sounds (placeholders; swap in real recordings)

## Status
**Not yet compiled or run on a device** (written in a sandbox without the Android SDK). See `TESTING.md`.
