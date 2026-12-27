# Cue — Free Offline Voice-Follow Teleprompter for Android

**Cue** is a 100% free, ad-free, open-source Android teleprompter built with **Kotlin, Jetpack Compose, CameraX, and offline Vosk speech recognition** — designed for creators who want zero character limits, zero paywalls, and full native camera quality.

## Key Features
- **Voice-Follow Mode (Offline + Zero Mic Conflict):** Uses a single shared `AudioRecord` stream (`16kHz` PCM16) feeding **both** offline Vosk speech recognition and AAC audio muxed into your recorded MP4 (`MediaMuxer`), so Voice-Follow works simultaneously while recording video on Android/Samsung One UI.
- **Smart Skip Recovery & Improvisation-Safe:** Waits patiently when you improvise off-script, advances word-by-word at your natural pace, and automatically jumps to catch up if you skip a word or move to a later line (`28`-word smart lookahead).
- **Auto-Speed (WPM) Fallback:** Touch-resilient `80–400 WPM` smooth scroll scaled to exact script height and reading duration.
- **Built-in CameraX Studio:** Native sensor recording (4K UHD / 1080p FHD), `9:16` / `16:9` / `Full` framing, front/rear camera switch, tap-to-focus, AE/AF lock, 3–2–1 countdown, mirror mode, and **Discard & Retake** without saving bad takes.
- **Floating Overlay Mode:** Translucent, draggable prompter window that floats above your stock Camera app, Instagram, or TikTok.
- **Unlimited Scripts:** Local JSON storage with no character or script limits.

## Tech Stack
- **UI:** Kotlin + Jetpack Compose (Material 3)
- **Camera & Media:** CameraX (`1.4.1`), `AudioRecord`, `MediaCodec` (AAC-LC), `MediaMuxer`, `MediaStore`
- **Offline Speech:** `vosk-android` (`0.3.47`) with `vosk-model-small-en-us-0.15`

## Install & Run (Android)

### Option 1: Direct APK (Easiest)
1. Download **`Cue-v1.0.0.apk`** from [GitHub Releases](https://github.com/anacodermisra/Cue-Teleprompter/releases/tag/v1.0.0).
2. Open the APK on your Android phone and allow **Install unknown apps** if prompted. *(If Google Play Protect shows a warning for an indie debug-signed APK, tap **More details → Install anyway**.)*
3. Grant **Camera**, **Microphone**, and (optional for Float mode) **Display over other apps** permissions.

### Option 2: Auto-Updates via Obtainium
Paste `https://github.com/anacodermisra/Cue-Teleprompter` into **Obtainium** to receive future GitHub releases automatically.

### Option 3: Build from Source
```bash
./gradlew assembleDebug
```
Output APK: `app/build/outputs/apk/debug/app-debug.apk`

---

## Publishing Roadmap (Google Play & Apple App Store)

### Google Play Store (Android)
1. **Play Console Account:** Register ($25 one-time fee) and complete ID verification.
2. **Signed Release `.aab`:** Generate a release keystore (`.jks`), configure `signingConfigs` + ProGuard/R8 keep rules for Vosk/JNA in `app/build.gradle.kts`, and run `./gradlew bundleRelease` to generate `app-release.aab`.
3. **Store Listing & Privacy:** Add a Privacy Policy URL (stating all scripts, audio, and video stay offline on-device), complete the Data Safety form (*No data collected or shared*), and upload screenshots + 512×512 icon + 1024×500 feature graphic.
4. **Closed Testing (New Personal Accounts):** Run a 14-day closed test with 12+ opted-in testers before unlocking Production rollout.

### Apple App Store (iOS)
* **Codebase Note:** This repository is native Android (Kotlin + Jetpack Compose + CameraX). An iOS release requires a Swift/SwiftUI + `AVFoundation` port in Xcode (or a cross-platform rewrite).
* **Platform Difference:** iOS does not permit floating overlays above the stock Camera app, so iOS relies on the built-in Camera Studio (`SFSpeechRecognizer` works natively alongside `AVCaptureSession`).
* **Launch Checklist:** Apple Developer Program ($99/year) + Xcode on macOS → `NSCameraUsageDescription`, `NSMicrophoneUsageDescription`, `NSSpeechRecognitionUsageDescription` → TestFlight → App Store Review.
