# SafeHands: Android App PRD

**Event:** Digital Pakistan Mini Hackathon
**Version:** 1.0 draft, 24 December 2026
**Team name:** `TBD`  **Problem number (1 to 8):** `TBD`
**Companion document:** `SafeHands_Web_PRD.md`

**Source tags used in this document**

| Tag | Meaning |
|---|---|
| **[P]** | From the SafeHands proposal |
| **[U]** | From the team's instructions or answers |
| **[A]** | Assumption or recommendation. Confirm or change it |

---

## 1. Product overview

SafeHands is a native Android app (Kotlin, XML, Firebase) paired with a 3-button ESP32 wearable. A user in danger presses one of three buttons without unlocking her phone. The phone then shares her location, alerts trusted rescuers with a level-specific alarm, and at higher levels records video and calls emergency contacts. She can also use an in-app status chatbox to post and update a live status message (such as "I am being followed" or "I fear being kidnapped") in Firebase, which updates in real time on the rescuer screen. Logged-in responders see the incident on a web map. **[P][U]**

**Guiding principle:** Unity (Ittehad). One button press brings together the protected user, her rescuers and the authorities. **[P]**

## 2. Problem statement

When a woman feels followed, harassed or physically threatened, taking out her phone, unlocking it and dialling is slow and may escalate the danger. A single panic button cannot express how serious the situation is, and a missed call wastes time. Responders lack a live location. **[P]**

## 3. Target audience

| User | Description | Need |
|---|---|---|
| Protected user (victim) | Female university students and daily commuters in Pakistan **[P]** | Get help silently and quickly |
| Rescuer | Trusted family or community member **[P]** | Be woken or interrupted reliably and know where to go |
| Responder | Police control room or campus security desk **[P]** | See active incidents on a map (web only) |

## 4. Proposed solution and value

Three parts: the ESP32 wearable, one Android app with a Victim screen and a Rescuer screen, and a Next.js responder map. **[P][U]**

**Unique value proposition:** Eyes-free, three-level help. The user chooses the severity by touch, and the response scales to match it. **[P]**

> **Pitch note [A]:** The proposal says existing safety apps offer only one panic button. This has not been verified. Check it before saying it to judges, or say "SafeHands offers three levels" instead.

## 5. MVP scope

| Must have (P0) | Should have (P1) | Out of scope |
|---|---|---|
| Sign in, permissions, emergency contacts | Fake caller name setting | Video upload or remote viewing |
|  Reconnect wearable automatically | Victim screen with three buttons  | iOS app |
| ESP32 over Bluetooth Low Energy (BLE) **[U]** | Incident history | Real police system integration |
| Live location | Urdu interface | SMS alerts |
| FCM alerts with 3 sounds of 30 s or more **[U]** | | Home screen widget |
| Fake call, video recording, call cascade | | Play Store release |
| Rescuer screen with map and live status updates **[U]** | | |
| Live status message chatbox synced via Firebase **[U]** | | |
| In-app button between Victim and Rescuer screens **[U]** | | |

### Changes from the original proposal

| Proposal says | MVP does | Reason |
|---|---|---|
| Upload video evidence | Saves video on the victim's phone only | The team is staying on the free plan **[U]**, and [Cloud Storage for Firebase requires the paid Blaze plan](https://firebase.google.com/docs/storage/faqs-storage-changes-announced-sept-2024) |
| Call until someone answers | Uses call duration and in-app acknowledgement | Android gives a normal app no direct "answered" signal for outgoing calls **[A]** |
| Police escalation | Shows the incident on the responder map | No police integration was provided |
| Authorities dashboard with video | Map and incidents only | Team instruction **[U]** |

## 6. Core behaviour: the three levels

| Action | 1 Warning | 2 Danger | 3 Catastrophe |
|---|:-:|:-:|:-:|
| Live location | Yes | Yes | Yes |
| Live status message (chatbox) **[U]** | Yes | Yes | Yes |
| Alert to rescuers | Warning sound | Danger sound | Siren |
| Fake incoming call | Yes | No | No |
| Video recording | No | Yes | Yes |
| Sequential calls to contacts | No | No | Yes |
| Shown on responder map | Yes | Yes | Yes, marked highest priority |

Rules **[A]**:

1. Only one active incident per user.
2. A higher button upgrades the active incident. A lower or equal button is ignored.
3. Only the user can end an incident, with **I am safe** (hold for 3 seconds).
4. Upgrading from Warning closes the fake call screen.
5. The user can update her live status message from the chatbox at any time (before or during an incident), and it syncs to Firebase and updates live on linked rescuers' screens. **[U][A]**

## 7. User stories and acceptance criteria

| ID | Story | Acceptance criteria (Given / When / Then) |
|---|---|---|
| US-01 | As a user, I want to set up contacts and permissions once | Given a new account, when setup ends, then at least 1 contact is saved and missing permissions are listed |
| US-02 | As a user, I want to pair my wearable | Given a powered wearable, when I select it, then the app shows Connected |
| US-03 | As a user, I want to trigger help with the phone locked | Given Protection Mode is on and the screen is locked, when I hold a wearable button, then the matching level starts |
| US-04 | As a user, I want a believable way to leave | Given no incident, when I trigger Warning, then a full-screen incoming call rings and can be answered or declined |
| US-05 | As a user, I want evidence recorded | Given Protection Mode is on, when I trigger Danger, then a playable video is saved on the phone |
| US-06 | As a user, I want contacts called in turn | Given 2 contacts, when contact 1 does not answer a Catastrophe call, then contact 2 is called |
| US-07 | As a user, I want to stop a false alarm | Given an active incident, when I hold I am safe, then recording, calls and location stop and rescuers see Resolved |
| US-08 | As a rescuer, I want to link to a user | Given her invite code, when I enter it, then I appear in her rescuer list |
| US-09 | As a rescuer, I want to tell the level by sound | Given my app is in the background, when an alert arrives, then that level's sound plays for at least 30 s unless I acknowledge |
| US-10 | As a rescuer, I want to see where she is | Given an active incident, when I open it, then her marker and last update time are shown and refresh |
| US-11 | As a user who is also a rescuer, I want to switch screens | Given the Victim screen, when I tap the Rescuer button, then the Rescuer screen opens |
| US-12 | As a responder, I want to open the web map from the app | Given the Rescuer screen, when I tap Responder map, then the website opens and asks for login |
| US-13 | As a user, I want to update my status via a chatbox | Given I am on the Victim or Active incident screen, when I type or pick a message (e.g. "I am being followed" or "I fear being kidnapped") and tap Send, then my status message and timestamp update in Firebase |
| US-14 | As a rescuer, I want to see the user's live status message | Given a linked user updates her status message, when I view the Rescuer home or Incident detail screen, then the new status message and update time appear automatically |

## 8. Functional requirements

### Account and setup
| ID | Requirement | Priority | Source |
|---|---|---|---|
| FR-01 | Email and password sign-in with Firebase Authentication | P0 | [A] |
| FR-02 | Store up to 5 emergency contacts, in calling order, on the phone only | P0 | [P][A] |
| FR-03 | Explain each permission before requesting it, and show a readiness checklist | P0 | [A] |
| FR-04 | Generate an invite code and link a rescuer who enters it. The user can remove a rescuer | P0 | [A] |

### Triggers and wearable
| ID | Requirement | Priority | Source |
|---|---|---|---|
| FR-05 | Three physical buttons, press  | P0 | [P][A] |
| FR-06 | Scan, pair and connect to the ESP32 over BLE and show connection state | P0 | [U] |
| FR-07 | Receive button events while the screen is locked, during Protection Mode | P0 | [P] |
| FR-08 (Exclude this feature )|  Vibrate the phone once, twice or three times to confirm the level | P0 | [A] |
| FR-09 | Warn the user when the wearable disconnects, and retry, simple notificaton | P0 | [A] |

### Incident actions
| ID | Requirement | Priority | Source |
|---|---|---|---|
| FR-10 | Create a Firestore incident and update location about every 5 s until resolved | P0 | [P][A] |
| FR-11 | Warning: show a fake incoming call with ringtone and a configurable caller name | P0 | [P] |
| FR-12 | Danger and Catastrophe: record video with audio in segments of about 60 s | P0 | [P][A] |
| FR-13 | Catastrophe: call contacts one by one (rules below) | P0 | [P] |
| FR-14 | Ask the server to send FCM alerts on creation and on each upgrade | P0 | [U] |
| FR-15 | If offline, still run local actions and calls, queue the incident and send when online | P0 | [A] |

**Call cascade rules [A]**

1. Call contact 1. When the call ends, read its duration from the call log.
2. If the duration is 0, call the next contact. If above 0, stop.
3. Stop as soon as any rescuer taps **I am responding** (no new calls are placed).
4. Repeat the list at most 2 times.
5. Limitation: a voicemail pickup counts as answered.

### Rescuer screen
| ID | Requirement | Priority | Source |
|---|---|---|---|
| FR-16 | List active incidents from linked users, highest level first | P0 | [P] |
| FR-17 | Play a distinct sound of at least 30 s per level | P0 | [U] |
| FR-18 | Show the victim's live location on an in-app map | P0 | [P] |
| FR-19 | **I am responding** and **Silence** actions | P0 | [A] |
| FR-20 | **Directions** button that opens an installed map app | P1 | [A] |
| FR-21 | **Responder map** button that opens the website in a Custom Tab | P0 | [U] |

### Live status message chatbox
| ID | Requirement | Priority | Source |
|---|---|---|---|
| FR-22 | Provide a status chatbox on Victim home and Active incident screens where the user can type a custom status or tap quick presets (e.g. "I am being followed", "I fear being kidnapped") and send it | P0 | [U][A] |
| FR-23 | Save and update the user's latest status message and timestamp in Cloud Firestore (synced to any active incident; queued locally if offline and synced when reconnected) | P0 | [U][A] |
| FR-24 | Listen to Firestore in real time on the Rescuer home and Incident detail screens so status message updates appear immediately with their last updated time | P0 | [U] |

## 9. Non-functional requirements

The numbers are proposed targets to test, not measured results. **[A]**

| ID | Area | Requirement |
|---|---|---|
| NFR-01 | Speed | Local actions start within 2 s of a button press |
| NFR-02 | Alerts | Rescuer alert arrives within 10 s on a good network. FCM delivery is not guaranteed |
| NFR-03 | Reliability | Protection Mode survives at least 1 hour with the screen off on each demo phone |
| NFR-04 | Security | Only the user, her linked rescuers and approved responders can read an incident or her live status message |
| NFR-05 | Privacy | Location is sent only during an incident. Contact numbers and video stay on the phone |
| NFR-06 | Usability | Large touch targets. Levels differ by shape and label as well as colour |
| NFR-07 | Compatibility | `minSdk 30` (Android 11+), `targetSdk 36` (`compileSdk 37`) |
| NFR-08 | Cost | Free tiers only. No Blaze plan **[U]** |

## 10. User journeys

**Setup:** Install, sign up, grant permissions, add contacts, share invite code, pair wearable, turn on Protection Mode.

**Warning:** She feels uneasy on her commute and holds button 1. The phone vibrates once and rings with a fake call. Her brother hears the warning sound and watches her location. She leaves and holds I am safe.

**Escalation:** The person keeps following. She types "I am being followed" in the status chatbox (which immediately appears on her brother's screen) and holds button 2. Recording starts, and rescuers hear the danger sound. It gets worse—she updates her status to "I fear being kidnapped" and holds button 3. The siren sounds, contacts are called, and the responder map marks her as a catastrophe.

**Rescuer:** His phone plays the alarm. He taps the notification, sees the level, her live status message and her location, taps I am responding, and opens directions.

## 11. Screen-by-screen UI/UX

All screens use XML layouts and Material Components. **[U][A]**

| # | Screen | Elements | States and notes |
|---|---|---|---|
| S1 | Splash and Sign in | Logo, email, password, sign in, create account | Loading, wrong password, no network |
| S2 | Permissions checklist | One row per permission with reason and Grant button | Granted, missing, open settings |
| S3 | Emergency contacts | Ordered list, add from phone or type, reorder, delete | Empty state blocks Protection Mode |
| S4 | **Victim home** | Protection Mode switch, wearable status, three large buttons, status message chatbox (text input, send, quick presets), **Rescuer** floating button **[U]** | Off, ready, disconnected, offline |
| S5 | Pair wearable | Scan button, device list, test press | Scanning, not found, connected |
| S6 | Active incident | Level banner, elapsed time, recording indicator, call status, live status message chatbox (current message, text input, send, quick presets) **[U]**, who is responding, I am safe | Discreet dark layout |
| S7 | Fake call | Caller name, answer, decline, then in-call timer | Shows over lock screen |
| S8 | **Rescuer home** | Active incident list (with latest status message preview) **[U]**, linked users' latest status banner, enter invite code, Responder map button, **Victim** button | Empty state: "No active alerts" |
| S9 | Incident detail | Map, level emblem, name, live status message card (message + updated time) **[U]**, last location update, responding, silence, call, directions | Stale location warning after 60 s, Resolved |
| S10 | Settings | Rescuers, contacts, fake caller name, recordings, sign out | Delete recording asks to confirm |

**Level styling:** 1 amber triangle, 2 orange diamond, 3 red octagon. The same emblems are used on the website.

## 12. Technical architecture

```text
ESP32 wearable --BLE--> Victim's Android app --> Cloud Firestore <-- Web responder map
                              |                        ^
                              | HTTPS + ID token       |
                              v                        |
                        Next.js API route (Admin SDK)--+
                              |
                              v
                             FCM --> Rescuer's Android app
```

**Why a Next.js route sends alerts:** Deploying [Cloud Functions requires the Blaze plan](https://firebase.google.com/docs/functions/faq-and-troubleshooting). The website's server holds the Firebase Admin key instead. The key must never be inside the APK. **[A]**

### Stack
| Need | Choice | Source |
|---|---|---|
| App | Kotlin, XML, ViewBinding, MVVM, coroutines | [U][A] |
| Backend | Firebase Auth, Firestore, FCM | [U][A] |
| Server routes | Next.js, hosted on a free tier such as Vercel Hobby (check its terms) | [A] |
| Maps | MapLibre Native Android with [OpenFreeMap](https://openfreemap.org) tiles, no API key | [U][A] |
| Location | Fused Location Provider | [A] |
| Video | CameraX `VideoCapture` | [A] |
| Wearable | Android BLE GATT client; ESP32 as GATT server | [U][A] |

OpenFreeMap's public service is provided without an uptime guarantee. Keep the map attribution visible.

### App components
- `ProtectionService`: foreground service (`connectedDevice|location|camera|microphone`). Holds the BLE link and runs incident actions.
- `AlertMessagingService`: receives FCM data messages.
- `AlertSoundService`: `mediaPlayback` foreground service that plays the alarm.
- `IncidentRepository`, `ContactStore`, `BleManager`, `CallCascadeManager`.

### Android constraints that shape the design

Test these first. They are the largest technical risks.

1. **Camera from a locked phone.** Android [does not let a background app create a camera or microphone foreground service](https://developer.android.com/develop/background-work/services/fgs/restrictions-bg-start). The user must turn on Protection Mode while the app is open. It must be turned on again after a restart or force stop.
2. **Alarm sound.** Use a high-priority FCM data message, start `AlertSoundService`, and play with `MediaPlayer` and `USAGE_ALARM`. Keep the notification channel silent to avoid double audio. Apps targeting API 37 face [stricter background audio rules](https://developer.android.com/about/versions/17/behavior-changes-17), so the MVP targets 36.
3. **Full-screen alerts.** Android 14 and higher [limit full-screen intents to calling and alarm apps](https://source.android.com/docs/core/permissions/fsi-limits). Check `canUseFullScreenIntent()` and send the user to settings if needed.
4. **Placing calls from the background.** Try `TelecomManager.placeCall()`. If a test phone blocks it, request "Display over other apps". **[A]**
5. **Microphone during calls.** Video audio may be silent while a phone call is active. **[A]**
6. **Battery management.** Some phone makers stop background apps. Exempt SafeHands from battery optimisation on demo phones.

### Permissions
Location (fine), camera, microphone, notifications, Bluetooth scan and connect (location covers older scanning), call phone, phone state, read call log, full-screen intent, foreground service types, internet. Install the demo APK from Android Studio or `adb`, because call log access is restricted for some other install methods.

### Alert sounds
| File in `res/raw` | Level | Character | Length |
|---|---|---|---|
| `alert_warning.ogg` | 1 | Slow two-tone chime | 30 s or more |
| `alert_danger.ogg` | 2 | Fast repeating beeps | 30 s or more |
| `alert_catastrophe.ogg` | 3 | Rising and falling siren | 30 s or more |

The team must create or source licensed audio. Sound plays on the alarm stream, so alarm volume and Do Not Disturb settings still affect it.

### BLE contract with the ESP32 [A]
| Item | Value |
|---|---|
| Device name | `SafeHands-XXXX` |
| Service UUID | `7a1e0001-5afe-4a8d-9c3b-5afe4a9d0001` |
| Button characteristic (notify) | `7a1e0002-5afe-4a8d-9c3b-5afe4a9d0001` |
| Payload | 2 bytes: level (1 to 3), sequence number (to drop duplicates) |

Firmware: three physically distinct buttons, debounce, send only after a 1 s hold, advertise again after disconnect. Board model, pins, battery and enclosure are `TBD`.

### Data model (Firestore)
```text
users/{uid}           displayName, fcmToken, createdAt
userStatuses/{uid}    victimUid, victimName, message, rescuerUids[], updatedAt
links/{victim_rescuer} victimUid, rescuerUid, createdAt          (server writes)
inviteCodes/{code}    victimUid, expiresAt                       (server only)
responders/{uid}      name, organisation                         (added by hand in console)
incidents/{id}        victimUid, victimName, level (1-3), status (active|resolved),
                      statusMessage, statusMessageUpdatedAt,
                      rescuerUids[], ackBy[], location (GeoPoint), accuracyM,
                      createdAt, updatedAt, resolvedAt
```

**Status sync note [A]:** Sending a message in the chatbox writes to `userStatuses/{uid}` and, if an incident is active, also updates `statusMessage` and `statusMessageUpdatedAt` on `incidents/{id}` (and copies any existing `userStatuses/{uid}` message when a new incident starts). Rescuer screens subscribe with Firestore real-time listeners (`addSnapshotListener`), so updates appear automatically without needing a server route. Clearing or resolving an incident resets the active status message.

### Server routes
All require a valid Firebase ID token.

| Route | Input | Action |
|---|---|---|
| `POST /api/invites` | none | Creates a code for the caller |
| `POST /api/links` | `code` | Links the caller as rescuer |
| `POST /api/alerts` | `incidentId` | Checks the caller owns it, then sends FCM to linked rescuers only, once per level |

FCM data payload: `type`, `incidentId`, `level`, `victimName`, `status`.

## 13. Build order

1. **Risk spikes:** BLE press on a locked phone, then camera recording, call placement, and a 30 s FCM alarm on real phones.
2. Sign in, contacts, permissions.
3. Incidents, location, live status chatbox, server routes, rescuer alerts and map.
4. Fake call, recording, call cascade.
5. Web map (see web PRD).
6. Polish, offline handling, rehearsal.

If time runs short, cut P1 items first. Keep the on-screen buttons as the demo fallback if BLE fails.

## 14. Test and demo plan

**Equipment [A]:** 2 Android phones (victim, rescuer), 1 ESP32, 1 laptop. A third phone helps show the call cascade.

**Demo script**
1. Lock the victim phone.
2. Press Warning: fake call rings, rescuer phone plays the warning sound.
3. Update the status chatbox with "I am being followed": confirm it updates live in Firebase and appears on the rescuer phone.
4. Press Danger: update status to "I fear being kidnapped", and play back the recorded clip afterwards.
5. Press Catastrophe: siren, call to a teammate, red marker on the web map.
6. Rescuer acknowledges. Victim holds I am safe. The marker disappears and the status clears.

**Never call real police or emergency numbers during testing or the demo.** Use teammates' numbers only.

## 15. Risks

| Risk | Effect | Mitigation |
|---|---|---|
| Phone maker kills the service | Button press missed | Battery exemption, rehearse on the actual phones |
| Venue network is weak | Late or no alert | Mobile hotspot; calls work without data |
| BLE drops | Wearable fails | Disconnect warning, on-screen buttons |
| False alarms | Loss of trust | Hold to trigger, I am safe |
| Phone taken or damaged | Video lost | State this limitation; upload is future work |
| Judges ask about video evidence | Proposal and build differ | Say recording is local in the MVP and update the proposal |

## 16. Assumptions to confirm

1. Email login is acceptable.
2. Up to 5 contacts, and 2 rounds of calls.
3. Videos stay on the phone.
4. Sound stops early if the rescuer acknowledges or silences.
5. English interface for the MVP.
6. Demo phones run Android 11 or newer (`minSdk 30`, `targetSdk 36`).
7. Hold times of 1 s (wearable) and 1.5 s (screen).
8. Status chatbox updates a single live status message in Firestore (with optional quick-tap presets like "I am being followed" and "I fear being kidnapped") rather than a two-way chat thread, and clears when the incident is resolved.
9. Wearable pairing uses `CompanionDeviceManager` first with manual BLE scan fallback (`D9`).
10. Location writes are throttled to every 5 s when moved ≥ 3 m or every 30 s when stationary (`D11`).
11. Victim phone number (`victimPhone`) may be shared with linked rescuers for the Call button and can be toggled off in Victim Settings (`D7`).

## 17. Open questions

1. What are the team name and problem number?
2. How long is the hackathon, and how many people are building?
3. Which Android versions and phone brands will you demo on?
4. Which ESP32 board do you have, and who writes the firmware?
5. Do judges require video upload? If so, you need Blaze or another storage provider.
6. Should Catastrophe also offer a manual "Call police" button?
