# SafeHands: Firebase Setup and Integration Guide

**Version:** 1.0 draft, 24 December 2026
**Audience:** Android team and Web team (shared contract)
**Derived from:** `SafeHands_Android_PRD.md` and `SafeHands_Web_PRD.md`
**Plan:** Firebase Spark (free). No Blaze, so no Cloud Functions and no Cloud Storage. **[U]**

**Source tags:** **[P]** proposal, **[U]** team instruction, **[A]** assumption or recommendation to confirm. Items marked **[NEW]** are additions made in this document that are not yet in either PRD. Both PRDs should be updated if the team accepts them.

> [!IMPORTANT]
> **One Firebase project is shared by the Android app and the website.** Whoever owns the console (the "Firebase owner") adds both teams as project members and hands out only the configuration each side needs. Never share or commit the service account key (section 9).

---

## 1. Who does what

| Area | Owner | Notes |
|---|---|---|
| Create Firebase project, enable services, add members | Firebase owner (one person) | Do this first. Everything else depends on it |
| Firestore rules and indexes | Web team writes and deploys, Android team reviews | Section 7 and 8 are the canonical versions |
| Server routes (`/api/invites`, `/api/links`, `/api/alerts`) | Web team | Hosted on the website. Section 10 |
| Admin SDK key and FCM sending | Web team | Section 9 and 11 |
| `google-services.json`, Auth sign-in, Firestore reads and writes in the app, FCM token upload | Android team | Section 5, 6, 12 |
| Responder accounts and `responders/{uid}` documents | Web team (by hand in console) | Section 13 |
| Base URL of the deployed website | Web team gives it to Android team | Section 10 |

## 2. System overview

```text
                     +-------------------------------+
                     |       Firebase project        |
                     |  Auth  |  Firestore  |  FCM   |
                     +-------------------------------+
   Victim app  --(client SDK: read/write own data)-->  Firestore
   Rescuer app --(client SDK: listen, acknowledge)-->  Firestore
   Responder web --(client SDK: listen, read-only)-->  Firestore
   Victim app  --HTTPS + ID token--> Next.js API --Admin SDK--> Firestore + FCM
   FCM --(high-priority data message)--> Rescuer app (plays alarm)
```

Key points:

1. **Client apps never hold an Admin key.** The Android app and the browser use the public Firebase config plus the signed-in user's token.
2. **Only the Next.js server sends FCM.** Android and web clients cannot send notifications themselves. **[A]**
3. **The live status message does not use FCM.** It travels through Firestore and is shown by real-time listeners (`addSnapshotListener` on Android, `onSnapshot` on the web). **[U]**
4. **The website has no web push.** The web team needs no VAPID key, no service worker and no FCM web setup. Notifications go to Android rescuers only.

## 3. Create the project (Firebase owner)

1. Go to the Firebase console, create a project named `safehands` (or similar). Google Analytics is optional; leave it off for simplicity. **[A]**
2. Stay on the **Spark** plan. Do not enable Blaze.
3. **Authentication** > Sign-in method > enable **Email/Password**.
4. **Firestore Database** > Create database > **Production mode** (the rules below replace the default deny-all).
   - Choose the region carefully: **it cannot be changed later.** Pick the closest to Pakistan that is available on your plan, for example `asia-south1` (Mumbai). **[A]**
5. **Project settings** > **Users and permissions**: add every Android and web teammate (role Editor, or Viewer for people who only need to read config).
6. Register the apps (sections 5 and 6).
7. Generate the service account key for the server (section 9).

Free-tier limits to keep in mind (check current numbers in the Firebase pricing page before the demo) **[A]**:

| Service | Spark limit (approximate) | Impact |
|---|---|---|
| Firestore reads | about 50,000 per day | Each open listener re-reads a document on every change. Keep the demo to a few devices |
| Firestore writes | about 20,000 per day | Location every 5 s = 720 writes per hour per active incident. Fine for demos, so do not leave test incidents running overnight |
| Firestore storage | about 1 GiB | Not a concern |
| Authentication (email) | Generous | Not a concern |
| FCM | No cost, no hard cap | Not a concern |

## 4. Environments and naming

| Item | Value |
|---|---|
| Firebase project ID | `TBD` (fill in once created) |
| Android application ID (package name) | `TBD` (must match the registered Android app exactly) |
| Website production URL | `TBD` (for example a Vercel address) |
| Website local URL | `http://localhost:3000` |

**[A]** Use a single project for the hackathon. If time permits, a second project (`safehands-dev`) avoids polluting demo data during development.

## 5. Android app registration (Android team)

1. Firebase console > Project settings > **Add app** > Android.
2. Enter the **application ID** exactly as in `build.gradle`.
3. SHA-1 fingerprint: optional for email and password sign-in. Add the debug SHA-1 anyway (`./gradlew signingReport`) in case Google sign-in or App Check is added later. **[A]**
4. Download `google-services.json` and place it in `app/`. It is safe to commit privately, but it is not a secret. Do not post it publicly regardless.
5. Gradle dependencies (use the Firebase BoM): `firebase-auth`, `firebase-firestore`, `firebase-messaging`, and the `com.google.gms.google-services` plugin.
6. Android calls the website API using a base URL stored in `BuildConfig` (for example `API_BASE_URL`). Add a debug value (local or preview deployment) and a release value. **[A]**

**What the Android app needs from the web team:** the deployed base URL, the three route contracts in section 10, and deployed Firestore rules and indexes.

## 6. Web app registration (Web team)

1. Firebase console > Project settings > **Add app** > Web. No Firebase Hosting is needed (the site is hosted elsewhere).
2. Copy the config object into environment variables (section 9). These `NEXT_PUBLIC_` values are safe in the browser.
3. **Authentication** > Settings > **Authorized domains**: add the production site domain (the `localhost` domain is there by default). Login fails on any domain not listed. Preview URLs on Vercel are different domains and must be added separately.

## 7. Firestore data model (canonical)

All timestamps are Firestore `Timestamp` values set with the **server timestamp** (`FieldValue.serverTimestamp()` in both the Android and Admin SDKs) so devices with wrong clocks do not break "stale" checks. **[A]**

### 7.1 Collections at a glance

| Collection | Document ID | Written by | Read by |
|---|---|---|---|
| `users` | Auth `uid` | The user | The user (server reads via Admin) |
| `userStatuses` | Auth `uid` of the victim | The victim | The victim, her rescuers, responders |
| `links` | `{victimUid}_{rescuerUid}` | **Server only** | Victim and rescuer in that link |
| `inviteCodes` | The code | **Server only** | **Server only** |
| `responders` | Auth `uid` | **Console, by hand** | The responder (own document) |
| `incidents` | Auto ID | Victim (create and update), rescuer (acknowledge only), server (alert bookkeeping) | Victim, linked rescuers, responders |

### 7.2 `users/{uid}`

| Field | Type | Notes |
|---|---|---|
| `displayName` | string | Shown to rescuers. Copied into `incidents.victimName` |
| `fcmToken` | string | The latest FCM registration token of the user's phone |
| `createdAt` | timestamp | |

The Android app updates `fcmToken` on every login and in `onNewToken`. One token per user (single device) **[A]**.

### 7.3 `userStatuses/{uid}` (live status message) **[U]**

| Field | Type | Notes |
|---|---|---|
| `victimUid` | string | Equals the document ID |
| `victimName` | string | |
| `message` | string | At most 200 characters. Empty string means "no status" |
| `rescuerUids` | array of string | The user's linked rescuers at the time of writing |
| `updatedAt` | timestamp | |

### 7.4 `links/{victimUid}_{rescuerUid}` (server writes)

| Field | Type |
|---|---|
| `victimUid` | string |
| `rescuerUid` | string |
| `createdAt` | timestamp |

### 7.5 `inviteCodes/{code}` (server only)

| Field | Type | Notes |
|---|---|---|
| `victimUid` | string | Owner of the code |
| `expiresAt` | timestamp | **[A]** 24 hours after creation |
| `used` | boolean | **[NEW]** Optional. Set to true to make codes single-use |

Code format **[A]**: 6 characters from `ABCDEFGHJKMNPQRSTUVWXYZ23456789` (no look-alike characters), unique per document ID.

### 7.6 `responders/{uid}` (console only)

| Field | Type |
|---|---|
| `name` | string |
| `organisation` | string |

### 7.7 `incidents/{incidentId}`

| Field | Type | Written by | Notes |
|---|---|---|---|
| `victimUid` | string | Victim at create | Never changes |
| `victimName` | string | Victim at create | |
| `level` | number (1 to 3) | Victim | Can only increase |
| `status` | string | Victim | `active` or `resolved` |
| `statusMessage` | string | Victim | Latest chatbox message (max 200 chars). Copied from `userStatuses` at creation and updated with each send **[U]** |
| `statusMessageUpdatedAt` | timestamp | Victim | |
| `rescuerUids` | array of string | Victim at create, server re-checks | See section 14 (known gap) |
| `ackBy` | array of string | Rescuers | "I am responding" |
| `location` | GeoPoint | Victim, about every 5 s | |
| `accuracyM` | number | Victim | Metres |
| `createdAt` | timestamp | Victim | |
| `updatedAt` | timestamp | Victim | Updated with each location or level change |
| `resolvedAt` | timestamp or null | Victim | Set when "I am safe" is held |
| `lastAlertedLevel` | number | **Server only** | **[NEW]** Highest level already sent by FCM. Gives the "once per level" guarantee |
| `batteryPct` | number or null | Victim | **[NEW F2]** Device battery percent shown on Rescuer incident card |
| `victimPhone` | string or null | Victim | **[NEW F3]** Optional E.164 phone number for Rescuer Call button (user toggleable in Settings) |

> **Contract notes from Android app implementation [NEW F1–F6]:**
> - **F1:** `links/{id}` should also store `victimName` and `rescuerName` (written by `/api/links`) so both "My rescuers" and Rescuer safe-circle views can display names without exposing `users/{uid}`.
> - **F2–F3:** `incidents` accepts optional `batteryPct` and `victimPhone`.
> - **F4:** Composite index `incidents (victimUid ASC, createdAt DESC)` supports the Victim History tab.
> - **F5:** `incidents.location` may be `null` before the first GPS fix; web and Android clients display "Locating…".
> - **F6:** `/api/alerts` must return HTTP `404` (not `500`) if the incident document has not replicated to the server yet, so `AlertSyncWorker` retries with exponential backoff.

Sample document:

```json
{
  "victimUid": "uid_victim_1",
  "victimName": "Ayesha",
  "level": 2,
  "status": "active",
  "statusMessage": "I am being followed",
  "statusMessageUpdatedAt": "2026-12-24T01:10:12Z",
  "rescuerUids": ["uid_brother_1"],
  "ackBy": [],
  "location": { "latitude": 31.5204, "longitude": 74.3587 },
  "accuracyM": 12,
  "createdAt": "2026-12-24T01:08:00Z",
  "updatedAt": "2026-12-24T01:10:15Z",
  "resolvedAt": null,
  "lastAlertedLevel": 2
}
```

### 7.8 Status message flow **[U]**

1. The victim sends a message from the chatbox.
2. The app writes `userStatuses/{uid}` (`message`, `updatedAt`, `rescuerUids`).
3. If the user has an active incident, the same write also updates `incidents/{id}.statusMessage` and `statusMessageUpdatedAt` (use a single batched write so both succeed together).
4. When a new incident starts, the app copies the current `userStatuses` message into the new incident.
5. When an incident is resolved, the app sets `userStatuses/{uid}.message` to `""`. **[A]**
6. The website dialog reads **`incidents.statusMessage`** (it never needs `userStatuses`). The rescuer home screen can listen to `userStatuses` for linked users who have no incident yet.
7. If the phone is offline, Firestore queues the write and sends it when the connection returns. Offline persistence is on by default on Android. **[A]**

## 8. Firestore rules (canonical, deploy these)

This version merges the rules in the Web PRD with the `userStatuses` rules and a few hardening changes marked **[NEW]**. The web team deploys them, using the console Rules tab or the Firebase CLI.

```javascript
rules_version = '2';
service cloud.firestore {
  match /databases/{database}/documents {

    function signedIn() { return request.auth != null; }

    function isResponder() {
      return signedIn() &&
        exists(/databases/$(database)/documents/responders/$(request.auth.uid));
    }

    // [NEW] Status message must be absent or at most 200 characters
    function statusOk(data, field) {
      return !(field in data) || (data[field] is string && data[field].size() <= 200);
    }

    match /users/{uid} {
      allow read, write: if signedIn() && request.auth.uid == uid;
    }

    match /userStatuses/{uid} {
      allow read: if isResponder() || (signedIn() &&
        (uid == request.auth.uid ||
         request.auth.uid in resource.data.rescuerUids));
      allow create, update: if signedIn() && request.auth.uid == uid &&
        request.resource.data.victimUid == uid &&
        statusOk(request.resource.data, 'message');
      allow delete: if false;
    }

    match /responders/{uid} {
      allow read: if signedIn() && request.auth.uid == uid;
      allow write: if false;
    }

    match /links/{id} {
      allow read: if signedIn() &&
        (resource.data.victimUid == request.auth.uid ||
         resource.data.rescuerUid == request.auth.uid);
      allow create, update: if false;
      allow delete: if signedIn() && resource.data.victimUid == request.auth.uid;
    }

    match /incidents/{id} {
      allow read: if isResponder() || (signedIn() &&
        (resource.data.victimUid == request.auth.uid ||
         request.auth.uid in resource.data.rescuerUids));

      allow create: if signedIn() &&
        request.resource.data.victimUid == request.auth.uid &&
        request.resource.data.level in [1, 2, 3] &&
        request.resource.data.status == 'active' &&                 // [NEW]
        statusOk(request.resource.data, 'statusMessage');           // [NEW]

      allow update: if signedIn() && (
        // Victim: update own active incident, level can only go up
        (resource.data.victimUid == request.auth.uid &&
         resource.data.status == 'active' &&                        // [NEW] resolved is final
         request.resource.data.victimUid == resource.data.victimUid &&
         request.resource.data.level in [1, 2, 3] &&
         request.resource.data.level >= resource.data.level &&
         statusOk(request.resource.data, 'statusMessage')) ||       // [NEW]
        // Rescuer: may only add to ackBy
        (request.auth.uid in resource.data.rescuerUids &&
         request.resource.data.diff(resource.data).affectedKeys().hasOnly(['ackBy']))
      );

      allow delete: if false;
    }

    // inviteCodes has no rule: clients are denied. Only the Admin SDK touches it.
  }
}
```

Notes:

- The Admin SDK used by the server **bypasses all rules**, so route handlers must do their own checks (section 10).
- A victim could still write any value into `rescuerUids`. This is a known hackathon-level gap, explained and mitigated in section 14. 
- Test every rule in the **Rules Playground** (Firestore > Rules > Rules playground) with these cases before the demo:

| Case | Expected |
|---|---|
| Signed-out reads `incidents` | Denied |
| Non-responder, non-linked user reads someone's incident | Denied |
| Responder reads any incident | Allowed |
| Victim lowers `level` | Denied |
| Victim edits a `resolved` incident | Denied |
| Rescuer changes `level` or `status` | Denied |
| Rescuer adds own uid to `ackBy` | Allowed |
| Client creates `links` or reads `inviteCodes` | Denied |
| Victim writes a 500-character message | Denied |

## 9. Keys, secrets and environment variables

### 9.1 What is secret and what is not

| Item | Secret? | Where it lives |
|---|---|---|
| Android `google-services.json` | No (public identifiers) but keep private | Android project (`app/`) |
| Web config (`apiKey`, `authDomain`, `projectId`, `appId`, etc.) | **No.** Firebase web keys identify the project and are protected by rules | `NEXT_PUBLIC_*` environment variables |
| **Service account private key** (Admin SDK) | **YES. Highest secrecy** | Server environment variables only |
| FCM "server key" | **Do not use.** The legacy FCM API is retired. Sending uses the HTTP v1 API through the Admin SDK and the service account | Nothing to configure |
| VAPID key | Not needed (no web push) | |

> [!CAUTION]
> The service account key can read and write the whole database and send notifications as your project. Never put it in the repository, in the APK, in a chat message, in a screenshot or in any `NEXT_PUBLIC_` variable. If it leaks, delete the key in Google Cloud console > IAM > Service accounts and create a new one.

### 9.2 Generate the service account key (Firebase owner or web team lead)

1. Firebase console > Project settings > **Service accounts**.
2. **Generate new private key**. A JSON file downloads. It holds `project_id`, `client_email` and `private_key`.
3. Copy the three values into the host's environment variables. Delete or securely store the JSON file. Do not commit it.
4. Add `*.json` service account files and `.env*` files to `.gitignore`.

### 9.3 Website environment variables

| Variable | Public? | Source | Used by |
|---|---|---|---|
| `NEXT_PUBLIC_FIREBASE_API_KEY` | Yes | Web app config | Browser |
| `NEXT_PUBLIC_FIREBASE_AUTH_DOMAIN` | Yes | Web app config | Browser |
| `NEXT_PUBLIC_FIREBASE_PROJECT_ID` | Yes | Web app config | Browser |
| `NEXT_PUBLIC_FIREBASE_APP_ID` | Yes | Web app config | Browser |
| `NEXT_PUBLIC_FIREBASE_MESSAGING_SENDER_ID` | Yes | Web app config | Browser (optional) |
| `FIREBASE_PROJECT_ID` | No | Service account JSON `project_id` | Server |
| `FIREBASE_CLIENT_EMAIL` | **Secret** | Service account JSON `client_email` | Server |
| `FIREBASE_PRIVATE_KEY` | **Secret** | Service account JSON `private_key` | Server |

Set these in `.env.local` for development and in the hosting provider's dashboard for production (for Vercel: Project > Settings > Environment Variables, mark the three server values as **Sensitive**).

**Private key newline gotcha:** most hosts store `\n` as the two characters backslash and n. Restore real newlines when initialising:

```ts
// lib/firebaseAdmin.ts (server only, never import from a client component)
import { cert, getApps, initializeApp } from "firebase-admin/app";
import { getAuth } from "firebase-admin/auth";
import { getFirestore } from "firebase-admin/firestore";
import { getMessaging } from "firebase-admin/messaging";

const app = getApps()[0] ?? initializeApp({
  credential: cert({
    projectId: process.env.FIREBASE_PROJECT_ID,
    clientEmail: process.env.FIREBASE_CLIENT_EMAIL,
    privateKey: process.env.FIREBASE_PRIVATE_KEY?.replace(/\\n/g, "\n"),
  }),
});

export const adminAuth = getAuth(app);
export const adminDb = getFirestore(app);
export const adminMessaging = getMessaging(app);
```

Route handlers that import this file must use the **Node.js runtime** (`export const runtime = "nodejs";`), not Edge. **[A]**

## 10. Server routes: full contract

All routes live on the website (`SafeHands_Web_PRD.md`, section 10). The Android app calls them over HTTPS.

**Common rules**

- Header: `Authorization: Bearer <Firebase ID token>`; `Content-Type: application/json`.
- The server verifies the token with `adminAuth.verifyIdToken(token)` and uses the resulting `uid`. It never trusts a `uid` sent in the body.
- Android gets the token with `FirebaseAuth.getInstance().currentUser.getIdToken(false)`. Tokens last 1 hour, and the SDK refreshes them.
- Errors use this JSON shape: `{ "error": "<code>", "message": "<text>" }`.
- CORS is not needed because the caller is a native app. The website does not call these routes itself. **[A]**

| Status | Meaning |
|---|---|
| 200 | Success |
| 400 | Bad body, for example a missing field |
| 401 | Missing or invalid ID token |
| 403 | Authenticated but not allowed (for example not the incident owner) |
| 404 | Not found (for example unknown or expired code) |
| 429 | Optional rate limit **[A]** |
| 500 | Server error |

### 10.1 `POST /api/invites`

| | |
|---|---|
| Body | none |
| Action | Generate a unique code, write `inviteCodes/{code}` with `victimUid = caller uid` and `expiresAt = now + 24 h` |
| Response 200 | `{ "code": "K7M2QX", "expiresAt": "2026-12-25T01:10:00Z" }` |

### 10.2 `POST /api/links`

| | |
|---|---|
| Body | `{ "code": "K7M2QX" }` (convert to upper case and trim) |
| Checks | Code exists, is not expired, and is not used. The caller must not be the code's owner |
| Action | Create `links/{victimUid}_{callerUid}` (using a transaction), optionally mark the code `used`. Optionally add the rescuer to the victim's `userStatuses.rescuerUids` **[A]** |
| Response 200 | `{ "victimUid": "...", "victimName": "Ayesha" }` |
| Errors | 404 invalid or expired code, 400 linking to yourself |

### 10.3 `POST /api/alerts`

| | |
|---|---|
| Body | `{ "incidentId": "abc123" }` |
| Checks | The incident exists. `incident.victimUid == caller uid` (otherwise 403). `incident.status == "active"` |
| Skip rule | If `incident.level <= incident.lastAlertedLevel`, return 200 with `{ "sent": 0, "skipped": true }` (once per level) |
| Recipients | Query `links` where `victimUid == caller uid`. Do **not** use `incident.rescuerUids` from the app. Load each rescuer's `users/{uid}.fcmToken` |
| Action | Send an FCM data message (section 11). Then set `lastAlertedLevel = level` on the incident. **[NEW]** Optionally overwrite `incident.rescuerUids` with the verified list from `links` (this closes the gap in section 14) |
| Response 200 | `{ "sent": 2, "failed": 0 }` |

The victim app calls it right after creating the incident and again after each upgrade (FR-14). If the phone is offline, the request is retried when connectivity returns (FR-15).

Quick smoke test with curl (replace values):

```bash
curl -X POST https://<site>/api/alerts \
  -H "Authorization: Bearer <ID_TOKEN>" \
  -H "Content-Type: application/json" \
  -d '{"incidentId":"abc123"}'
```

## 11. Notifications (FCM) in detail

### 11.1 Message design **[A]**

- **Data-only message** (no `notification` block). A data message wakes `AlertMessagingService`, which starts `AlertSoundService` and shows its own notification. A `notification` block would let the system show a plain, silent-or-default notification and the app would not get control reliably in the background.
- **High priority** so Android delivers it immediately, even in Doze.
- **TTL 120 s.** An alarm older than 2 minutes is not useful.
- **Collapse key = incident ID.** An upgrade replaces any undelivered earlier alert for the same incident.

Data payload (all values must be strings):

| Key | Example | Notes |
|---|---|---|
| `type` | `incident_alert` | Lets the app ignore other message types |
| `incidentId` | `abc123` | |
| `level` | `2` | String, the app parses it |
| `victimName` | `Ayesha` | |
| `status` | `active` | |

**[NEW, optional]** Add `statusMessage` to the payload so the alert notification can show "I am being followed" immediately. Later changes still arrive through Firestore listeners.

### 11.2 Server send code (Admin SDK)

```ts
import { adminMessaging } from "@/lib/firebaseAdmin";

const response = await adminMessaging.sendEachForMulticast({
  tokens,                                    // up to 500 per call
  data: {
    type: "incident_alert",
    incidentId,
    level: String(level),
    victimName,
    status: "active",
  },
  android: {
    priority: "high",
    ttl: 120000,                             // milliseconds
    collapseKey: incidentId,
  },
});

// Clean up dead tokens
response.responses.forEach((r, i) => {
  if (!r.success && r.error?.code === "messaging/registration-token-not-registered") {
    // remove tokens[i] from the matching users/{uid}.fcmToken
  }
});
```

### 11.3 Android side checklist

| Step | Detail |
|---|---|
| Get token | `FirebaseMessaging.getInstance().token` after login. Save to `users/{uid}.fcmToken` |
| Token refresh | Override `onNewToken` and save again (only when signed in) |
| Receive | `AlertMessagingService.onMessageReceived` reads the data map, starts `AlertSoundService` (`mediaPlayback` foreground service), plays the level sound for 30 s or more |
| Notification channel | Create a channel with importance high and **no sound** (sound comes from `MediaPlayer`, to avoid double audio) |
| Runtime permission | `POST_NOTIFICATIONS` on Android 13 and above, plus full-screen intent permission on Android 14 and above |
| Battery | Exempt the app from battery optimisation on demo phones |

### 11.4 Limitations to state honestly

- FCM delivery is not guaranteed, and some phone makers delay it. Target 10 s on good networks. **[A]**
- Force-stopped apps do not receive FCM messages until the user opens the app again.
- A rescuer who logs out or reinstalls has a new token. The server only sees the token currently stored in `users/{uid}`.

## 12. Real-time listeners each client must use

| Client | Screen | Query or document | Notes |
|---|---|---|---|
| Rescuer app | Rescuer home | `incidents` where `rescuerUids array-contains <uid>` and `status == "active"`, order by `level` descending | Needs the composite index in section 13.2 |
| Rescuer app | Incident detail | `incidents/{id}` | Shows status message card, location, `ackBy` |
| Rescuer app | Rescuer home (optional banner) | `userStatuses` where `rescuerUids array-contains <uid>` | Latest message even without an incident |
| Victim app | Active incident | `incidents/{id}` | Shows who is responding (`ackBy`) |
| Website | Map | `incidents` where `status == "active"` | Single-field query. No composite index needed. Dialog reads the same documents |

Write operations from the apps:

| Action | Who | Write |
|---|---|---|
| Create incident | Victim | `incidents` (add) then call `/api/alerts` |
| Upgrade level | Victim | Update `level`, `updatedAt` then call `/api/alerts` |
| Location tick | Victim | Update `location`, `accuracyM`, `updatedAt` |
| Send status message | Victim | Batched write: `userStatuses/{uid}` and, if active, `incidents/{id}` |
| I am responding | Rescuer | `ackBy` arrayUnion own uid (rules allow only `ackBy`) |
| I am safe | Victim | `status = "resolved"`, `resolvedAt`, and clear the status message |

## 13. Indexes and seed data

### 13.1 Authentication accounts

| Account | Created by | How |
|---|---|---|
| Victim and rescuer users | The Android app | Email and password sign-up |
| Responder users (website) | The team | Console > Authentication > Add user |

### 13.2 Composite index

The rescuer home query combines an `array-contains`, an equality filter and an ordering:

| Collection | Fields | Query scope |
|---|---|---|
| `incidents` | `rescuerUids` (Arrays), `status` (Ascending), `level` (Descending) | Collection |
| `incidents` | `victimUid` (Ascending), `createdAt` (Descending) | Collection (History tab **[NEW F4]**) |

Create it from the link in the Android Logcat error the first time the query runs, or define it in `firestore.indexes.json` and deploy. **[A]** Indexes take a few minutes to build.

### 13.3 Seed responder documents

For each responder account, create in the console: Firestore > `responders` > Add document with **Document ID = the user's Auth UID**, fields `name` (string) and `organisation` (string). Without this document the website shows "You do not have responder access".

## 14. Known gaps and recommended fixes

| Gap | Risk | Fix |
|---|---|---|
| `rescuerUids` on `incidents` and `userStatuses` is written by the victim's phone | A malicious user could add an arbitrary uid and let that person read her own incident. That only exposes her own data, but it could also be used to spam fake incidents to someone she is not linked to | `/api/alerts` recomputes recipients from `links` and overwrites `rescuerUids` using the Admin SDK (section 10.3). Notifications then only reach verified rescuers |
| A victim could fabricate incidents for anyone's `victimName` | False data on the responder map | Accepted for the hackathon. Production would require server-created incidents |
| Anyone can sign up with an email | Spam accounts | Accepted. They cannot see anyone else's incidents. Responders must still be in `responders/` |
| Free-tier daily quotas | Writes stop when exceeded | Keep demos short, resolve all test incidents, avoid leaving a phone in an active incident |
| Single FCM token per user | A second phone gets no alert | Accepted for the MVP **[A]** |
| Website sees `victimName` in the incident document | Privacy | Do not render the name in the dialog by default. Confirm with the team (Web PRD open question 1) |

## 15. Setup checklist (in order)

**Firebase owner**

- [ ] Create project on the Spark plan; add teammates
- [ ] Enable Email/Password authentication
- [ ] Create Firestore in production mode (region chosen carefully)
- [ ] Register the Android app and share `google-services.json`
- [ ] Register the web app and share the config values
- [ ] Generate the service account key and hand it to the web lead through a secure channel

**Web team**

- [ ] Put the config in `.env.local` and the host dashboard
- [ ] Add the production domain under Authentication > Authorized domains
- [ ] Deploy the rules from section 8 and the index from section 13.2
- [ ] Implement and deploy the three routes (section 10)
- [ ] Create responder users and the `responders/{uid}` documents
- [ ] Send the base URL to the Android team

**Android team**

- [ ] Add `google-services.json` and the Firebase dependencies
- [ ] Sign-up and sign-in, then save `users/{uid}` and `fcmToken`
- [ ] Implement the incident, `userStatuses` and `ackBy` writes using the field names in section 7
- [ ] Call the three routes with the ID token and the base URL
- [ ] Implement `onNewToken`, `AlertMessagingService` and `AlertSoundService`

## 16. End-to-end integration test

Run with two phones (victim, rescuer) and one browser logged in as a responder.

| # | Step | Expected result |
|---|---|---|
| 1 | Victim signs up, creates an invite code | `inviteCodes/{code}` exists |
| 2 | Rescuer enters the code | `links/{victim}_{rescuer}` exists |
| 3 | Both devices sign in | `users/{uid}.fcmToken` is filled for both |
| 4 | Victim presses Warning (level 1) | `incidents` document created, rescuer phone plays the warning sound within 10 s, marker appears on the map |
| 5 | Victim sends "I am being followed" | `statusMessage` updates. Rescuer detail screen updates without refresh. Website dialog shows the same text |
| 6 | Victim presses Danger (level 2), then repeats Danger | One FCM message for level 2, the repeat is skipped (`lastAlertedLevel`) |
| 7 | Victim sends "I fear being kidnapped", then presses Catastrophe | Message updates live. Level 3 alarm plays. Marker becomes the red octagon |
| 8 | Rescuer taps I am responding | `ackBy` contains the rescuer uid. Victim screen shows the responder |
| 9 | Non-responder user opens the website | Access denied, no incident data |
| 10 | Victim holds I am safe | `status = resolved`. Marker disappears, any open dialog closes, `userStatuses.message` is empty |
| 11 | Put the victim phone in airplane mode, send a status, then reconnect | Message arrives on the rescuer phone after reconnecting |

## 17. Open questions

1. What are the Firebase project ID, Android application ID and the production site URL (section 4)?
2. Which Firestore region will be used?
3. Should invite codes be single-use and expire after 24 hours? (section 7.5)
4. Should the FCM payload include the status message? (section 11.1)
5. Should `/api/alerts` overwrite `rescuerUids` from `links` as the authoritative list? (Recommended, section 10.3)
6. Do the PRDs get updated with the **[NEW]** items (`lastAlertedLevel`, stricter rules, status length limit, `used` flag)?
