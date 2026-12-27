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

## Build
```bash
./gradlew assembleDebug
```
Output APK: `app/build/outputs/apk/debug/app-debug.apk`
