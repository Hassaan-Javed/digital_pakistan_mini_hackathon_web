# SafeHands — Responder Map Website

Live responder web portal for SafeHands built with **Next.js 16 (App Router, TypeScript)**, **Tailwind CSS v4**, **Leaflet** (OpenStreetMap tiles), and **Firebase** (Authentication, Firestore real-time listeners, Admin SDK for server routes & FCM alerts).

## Quick Start

1. **Install dependencies:**
   ```bash
   npm install
   ```

2. **Configure environment variables:**
   Copy `.env.example` to `.env.local` and fill in your Firebase project values:
   - `NEXT_PUBLIC_FIREBASE_API_KEY`
   - `NEXT_PUBLIC_FIREBASE_AUTH_DOMAIN`
   - `NEXT_PUBLIC_FIREBASE_PROJECT_ID`
   - `NEXT_PUBLIC_FIREBASE_APP_ID`
   - `NEXT_PUBLIC_FIREBASE_MESSAGING_SENDER_ID` (optional)
   - `FIREBASE_PROJECT_ID` (server only)
   - `FIREBASE_CLIENT_EMAIL` (server only)
   - `FIREBASE_PRIVATE_KEY` (server only — keep `\n` escapes when storing on one line)

3. **Run the development server:**
   ```bash
   npm run dev
   ```
   Open `http://localhost:3000`.

## Firebase Setup

- Deploy `firestore.rules` and `firestore.indexes.json` to your Firebase project.
- Enable **Email/Password** in Firebase Authentication and add your production domain under **Authorized domains**.
- Create responder accounts manually in Firebase Authentication and create a matching `responders/{uid}` document in Firestore with `name` and `organisation` fields.

## Routes

### Visible Pages
- `/login` — Responder email & password sign-in (Deep Plum theme)
- `/` — Protected full-screen Leaflet map with real-time `incidents` (`status == "active"`), custom SVG severity emblems (1 Warning triangle, 2 Danger diamond, 3 Catastrophe pulsing octagon), legend with live counts, stale (>60s) marker state, and live-updating status message dialog on emblem click

### Server API Routes (used by the Android app)
All require `Authorization: Bearer <Firebase ID token>`.

- `POST /api/invites` — Creates a unique 6-character invite code expiring in 24 hours
- `POST /api/links` — Validates and redeems `{ "code": "..." }` into `links/{victimUid}_{rescuerUid}`
- `POST /api/alerts` — Verifies ownership of `{ "incidentId": "..." }`, checks `lastAlertedLevel`, recomputes recipients from `links`, overwrites `incident.rescuerUids`, sends high-priority data-only FCM multicast, and removes dead tokens
