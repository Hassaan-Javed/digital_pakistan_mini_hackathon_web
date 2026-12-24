# SafeHands

## Quaid's principle
**Unity (Ittehad) and Integrity** — One eyes-free button press unites the victim, her trusted rescuers, and official responders in real time, while keeping video evidence and emergency contacts private on the user's phone.

## The problem
Women commuting or on campus often cannot safely unlock their phone and dial for help during harassment or physical threats. Single panic buttons cannot express urgency, missed calls waste time, and responders lack live location and context.

## Our solution
SafeHands combines a **3-button ESP32 BLE wearable**, a **dual-role Android app** (Victim & Rescuer), and a **Next.js Responder Map**:
- **Level 1 (Warning):** Live GPS, rescuer warning alarm, and a discreet fake incoming call.
- **Level 2 (Danger):** Danger alarm and local 60-second segmented video recording.
- **Level 3 (Catastrophe):** Siren alarm, video recording, sequential call cascade (up to 5 contacts), and highest-priority map marker.
- **Live Status Chatbox:** Victim updates her status (e.g., *"I am being followed"*) in real time to rescuers and the responder web map dialog.

## Who benefits
- **Victims:** Female students and daily commuters needing discreet, graduated help.
- **Rescuers:** Family and trusted contacts receiving reliable alarms, live GPS, and status updates.
- **Responders:** Campus security and police control rooms monitoring active incidents on one live map.

## How to test it
1. **Web (`app/web`):** Copy `.env.example` to `.env.local` with Firebase credentials, run `npm install` then `npm run dev`, and sign in at `http://localhost:3000/login` with a responder account (`responders/{uid}` in Firestore).
2. **Android (`app/android-app`):** Open in Android Studio (Android 11+) and run. Without `google-services.json`, it runs in Local Demo Mode. Use the built-in **DEBUG: ESP32 BLE Simulator** in Victim Settings if testing without an ESP32.
3. **Try:** Trigger Warning → send a status message → escalate to Danger/Catastrophe (use test numbers only) → view live emblems and status dialog on the web map → hold **I am safe** to resolve.

## Credits
- **Web:** Next.js, React, TypeScript, Tailwind CSS, Leaflet, OpenStreetMap.
- **Android & Backend:** Kotlin, AndroidX (Material 3, CameraX), MapLibre + OpenFreeMap, Firebase (Auth, Firestore, FCM, Admin SDK), ESP32 BLE.
- **Assets:** Custom SVG emblems, Pillow-generated icons (`tools/make_icons.py`), and synthesized alert audio (`tools/make_sounds.py`).
