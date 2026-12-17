# LUMORA – Smart Light Show
**Designed by Mr.PC** · *Turn Your Phone Into a Light Show*

Android (Kotlin, Jetpack Compose, Material 3, MVVM-style `LumoraVM`). minSdk 26, targetSdk 34. Persian (RTL) + English (LTR).

## Build
1. Install Android Studio (Koala or newer, JDK 17 is bundled). Open the `LUMORA` folder.
2. Let Gradle sync (needs internet once). If asked for a Gradle version use 8.9.
3. Debug APK: *Build ▸ Build APK(s)* (or `gradle assembleDebug`) → `app/build/outputs/apk/debug/`.
4. Release AAB/APK: *Build ▸ Generate Signed App Bundle / APK* and create your own keystore.
> The project has been written but NOT compiled or run on a device in the environment that produced it (no Android SDK there). Expect to fix a few small compile/lint issues on first sync, and test on real phones.

## What is implemented
- **Light engine**: 20 effects + solid + custom; screen (window brightness forced to max while running, restored on stop), flash (`CameraManager.setTorchMode`, max strength on Android 13+); modes Screen / Flash / Dual sync / Dual independent; speed, intensity, colour, flash on/off gate.
- **Music**: pick a song (no copy), decoded with MediaCodec, FFT (1024) → 8 bands, bass-energy peak picking with adaptive threshold, BPM estimate, waveform + live equalizer, manual BPM, audio-delay compensation, tap calibration. Optional live microphone analysis (never recorded).
- **Group**: room code, host/clients over TCP on shared Wi-Fi or the host's hotspot (no internet), UDP discovery, QR (ZXing) + manual IP, NTP-style clock sync, future start time in every command, auto-reconnect, safe stop on disconnect, 12 group modes, host/DJ controller, cinematic countdown (voice + beep + vibration).
- **Studio**: multi-segment timeline effects, save/edit/delete, share via text, import from clipboard; presets.
- **Safety**: first-run photosensitivity warning, flash-rate limiter (also applied to screen), big STOP, run-time limit, thermal/battery-temperature guard, flash off when app leaves foreground.

## Honest limitations
- **Bluetooth LE and Wi-Fi Direct are not implemented.** Group sync uses Wi-Fi (same router or hotspot), the same approach SHAREit uses. Phones can also join through the host's hotspot.
- Audio Playback Capture (other apps' sound) is not implemented; use a file or the microphone.
- `Room` DB, `DataStore` and Lottie are replaced by SharedPreferences and Canvas animations.
- Several of the 28 listed screens are merged (Screen/Flash/Dual share one screen, Create/Join/Members share the Party screen, Privacy/Help/About share one info screen, Timeline editor lives in Studio).
- Wi-Fi sync accuracy is typically within a few tens of milliseconds, not frame-exact; torch response time varies by phone.
- QR scanning needs Google Play services; otherwise type the code.
