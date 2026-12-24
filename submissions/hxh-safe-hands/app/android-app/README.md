# SafeHands Android App (`com.hxh.besafe`)

Native Android safety application (Kotlin, XML, Material 3, ViewBinding, Firebase, BLE) paired with a 3-button ESP32 wearable.

## Key Features
- **Dual Material 3 Deep Plum interface** with a top segmented **Victim / Rescuer** switch (same account can act as both).
- **3-level eyes-free safety engine** (hold 1.5 s on screen or 1 s on ESP32):
  1. **Warning** — Discreet fake incoming call (`CallStyle` + lock-screen `FakeCallActivity`), live GPS.
  2. **Danger** — Local CameraX 60 s segmented video recording (saved on phone only), live GPS.
  3. **Catastrophe** — Video recording + sequential call cascade (max 5 contacts, 2 rounds, stops on answer or rescuer acknowledgement), highest-priority alert.
- **Live status message chatbox** synced in real time to Firebase Firestore (`userStatuses/{uid}` + `incidents/{id}.statusMessage`), visible on both the Rescuer screens and the Next.js Responder Web Map dialog.
- **ESP32 BLE Wearable** using `CompanionDeviceManager` pairing, manual BLE scan fallback, serialized GATT queue, auto-reconnect, frame deduplication, and optional battery/control feedback.
- **Firebase-optional build**: Runs immediately in **Local Demo Mode** if `app/google-services.json` is not present, and switches automatically to real Firebase Auth/Firestore/FCM once dropped in.

## Firebase Setup
1. Follow `SafeHands_Firebase_Setup.md` to create your Spark-plan Firebase project and register Android package `com.hxh.besafe`.
2. Download `google-services.json` and place it at `app/google-services.json`.
3. Rebuild in Android Studio (the Google Services plugin is applied automatically when the file exists).
4. For testing against a local Next.js API server on a USB-connected phone:
   ```bash
   adb reverse tcp:3000 tcp:3000
   ```

## ESP32 BLE Contract & Firmware
Reference Arduino sketch (uses built-in ESP32 BLE library — no external libraries required): [`firmware/safehands_esp32/safehands_esp32.ino`](firmware/safehands_esp32/safehands_esp32.ino)

| Item | Value |
|---|---|
| Advertised name | `SafeHands-XXXX` (last 4 hex digits of MAC) |
| Service UUID | `7a1e0001-5afe-4a8d-9c3b-5afe4a9d0001` |
| Button Event (Notify, Read) | `7a1e0002-5afe-4a8d-9c3b-5afe4a9d0001` (`[level 1..3, seq 0..255]`) |
| Device Control (Write, optional) | `7a1e0003-5afe-4a8d-9c3b-5afe4a9d0001` (`0x00` off, `0x01` confirm, `0x02` error) |
| Battery Service (optional) | `0x180F` / `0x2A19` |

Default suggested GPIO wiring (`INPUT_PULLDOWN`, active HIGH from `3.3V`, instant OFF→ON trigger with 50 ms debounce): Warning `GPIO 25`, Danger `GPIO 26`, Catastrophe `GPIO 27`.

## Testing Without ESP32 Hardware (Debug Builds)
In **Victim Settings**, use the `DEBUG: ESP32 BLE Simulator` buttons, or run:
```bash
adb shell am broadcast -a com.hxh.besafe.DEBUG_BUTTON --ei level 2
adb shell am broadcast -a com.hxh.besafe.DEBUG_CONNECT --ez connected true
```

## Asset Scripts
- `tools/make_icons.py` — Generates adaptive launcher foreground and shield logo from `assets/logo.jpeg` (requires Pillow).
- `tools/make_sounds.py` — Synthesizes the three 32-second licence-free alert WAV files in `app/src/main/res/raw/`.

## Build & Unit Tests
```powershell
.\gradlew.bat -Dorg.gradle.java.home="C:/Program Files/Android/Android Studio/jbr" testDebugUnitTest assembleDebug
```
