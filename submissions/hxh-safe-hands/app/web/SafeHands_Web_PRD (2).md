# SafeHands: Responder Map Website PRD

**Version:** 1.0 draft, 24 December 2026
**Stack:** Next.js and Firebase
**Companion document:** `SafeHands_Android_PRD.md`

**Source tags:** **[P]** proposal, **[U]** team instructions or answers, **[A]** assumption to confirm.

## 1. Overview

A simple website, linked from the Android app, that shows active Warnings, Dangers and Catastrophes on a live map with a different emblem for each. **[U]** Clicking an emblem opens a dialog box displaying the live status message written by the victim (such as "I am being followed" or "I fear being kidnapped"). **[U]** Only logged-in responders can see them. **[U]**

## 2. Problem and audience

Police control rooms and campus security desks need to see where an active emergency is. **[P]** In the hackathon, team members play these roles with test accounts. **[A]**

**Value:** One screen shows every active incident, its severity, its latest location and the victim's live status message.

## 3. Scope

| In | Out |
|---|---|
| Responder login | Video viewing |
| Full-screen map with active incidents | Assigning or dispatching officers |
| Three emblems and a legend | Editing or resolving incidents |
| Emblem click dialog showing the victim's live status message **[U]** | History, analytics, reports |
| Live updates | Public access, self sign-up |
| Server routes used by the app (no visible pages) | |

The team asked for the site to show the map, dangers and a dialog box when clicking an emblem to display the message written by the victim. **[U]** Login and the legend are the only other additions to the visible interface. The server routes exist because the free Firebase plan rules out Cloud Functions.

## 4. User stories and acceptance criteria

| ID | Story | Acceptance criteria |
|---|---|---|
| WS-01 | As a responder, I want to sign in | Given an approved account, when I sign in, then the map opens |
| WS-02 | As a user's safeguard, unapproved people must see nothing | Given no login or an unapproved account, when the map is requested, then no incident data is returned |
| WS-03 | As a responder, I want to see severity at a glance | Given one incident of each level, then three different emblems appear |
| WS-04 | As a responder, I want live changes | Given the map is open, when an incident is created, moves, upgrades or its status message updates, then the marker and any open dialog update without a reload |
| WS-05 | As a responder, I want only current cases | Given an incident is resolved, then its marker disappears |
| WS-06 | As a responder, I want to read the victim's message on click **[U]** | Given an active incident on the map, when I click its emblem, then a dialog box opens showing the victim's latest status message (or a fallback if none was sent), message timestamp, level, start time, last update and accuracy |

## 5. Functional requirements

| ID | Requirement | Priority |
|---|---|---|
| WR-01 | Firebase email and password login; accounts created by the team | P0 |
| WR-02 | Access only if `responders/{uid}` exists, enforced by Firestore rules | P0 |
| WR-03 | Subscribe to `incidents` where `status == "active"` | P0 |
| WR-04 | One marker per incident at its latest location | P0 |
| WR-05 | Emblem chosen by `level` | P0 |
| WR-06 | On first load, fit the map to active incidents; with none, show a default view of Pakistan | P0 |
| WR-07 | Legend with a count per level | P0 |
| WR-08 | Mark a marker as stale if not updated for 60 s | P1 |
| WR-09 | Clicking an emblem opens a dialog box showing the victim's live status message (`statusMessage` and `statusMessageUpdatedAt`) and incident details, updating in real time while open (with a fallback if no message was written) **[U]** | P0 |
| WR-10 | Sign out | P0 |

## 6. Emblems

| Level | Shape | Colour | Extra |
|---|---|---|---|
| 1 Warning | Triangle | Amber | None |
| 2 Danger | Diamond | Orange | None |
| 3 Catastrophe | Octagon | Red | Gentle pulse, drawn above other markers |

Use SVG icons with the level number inside, so colour is never the only difference. Turn the pulse off when the device asks for reduced motion.

## 7. Journey

The responder taps **Responder map** in the app, or opens the link on a laptop. They sign in, the map loads, and markers appear and move as incidents change. Clicking any emblem opens a dialog box showing the live status message written by the victim (such as "I am being followed" or "I fear being kidnapped") along with the incident level and timestamps. A rescuer who is not an approved responder sees "You do not have responder access" and can sign out.

## 8. Screens

| Route | Elements | States |
|---|---|---|
| `/login` | Product name, email, password, sign in | Loading, wrong details, no network |
| `/` | Full-screen map, legend with counts, incident dialog on emblem click (victim's live status message, timestamp, level, last update, close button) **[U]**, sign out, OpenStreetMap attribution | Loading, no active incidents, dialog open (message present / no message yet), connection lost, access denied |

Desktop first, usable on a phone because the app opens it in a Custom Tab.

## 9. Non-functional requirements

Targets are proposed and need testing. **[A]**

| Area | Requirement |
|---|---|
| Speed | A change appears on the map within 5 s on a good network |
| Security | HTTPS only. Admin key kept in server environment variables, never in the browser or repository |
| Privacy | No contact numbers or video exist on the server. The dialog shows the victim's status message and incident details with no name by default **[A]**. The incident record holds a display name that approved responders could read |
| Browsers | Current Chrome on desktop and Android |
| Cost | Free tiers only **[U]** |

## 10. Architecture

| Part | Choice |
|---|---|
| Framework | Next.js (App Router), TypeScript **[U][A]** |
| Map | MapLibre GL JS with [OpenFreeMap](https://openfreemap.org) tiles, free and without an API key |
| Data | Firestore `onSnapshot` in a client component |
| Auth | Firebase Authentication |
| Server | Route handlers with Firebase Admin SDK (Node runtime) |
| Hosting | A free tier such as Vercel Hobby (check its terms) **[A]** |

```text
app/
  login/page.tsx
  page.tsx                  map page
  api/invites/route.ts
  api/links/route.ts
  api/alerts/route.ts
components/  IncidentMap.tsx  IncidentDialog.tsx  Legend.tsx  AuthGate.tsx
lib/         firebaseClient.ts  firebaseAdmin.ts
```

The data model and API contract are in section 12 of the Android PRD.

### Firestore security rules (starting point)

```javascript
rules_version = '2';
service cloud.firestore {
  match /databases/{database}/documents {
    function signedIn() { return request.auth != null; }
    function isResponder() {
      return signedIn() &&
        exists(/databases/$(database)/documents/responders/$(request.auth.uid));
    }

    match /users/{uid} {
      allow read, write: if signedIn() && request.auth.uid == uid;
    }
    match /userStatuses/{uid} {
      allow read: if isResponder() || (signedIn() &&
        (uid == request.auth.uid ||
         request.auth.uid in resource.data.rescuerUids));
      allow write: if signedIn() && request.auth.uid == uid;
    }
    match /responders/{uid} {
      allow read: if signedIn() && request.auth.uid == uid;
      allow write: if false;
    }
    match /links/{id} {
      allow read: if signedIn() &&
        (resource.data.victimUid == request.auth.uid ||
         resource.data.rescuerUid == request.auth.uid);
      allow delete: if signedIn() && resource.data.victimUid == request.auth.uid;
    }
    match /incidents/{id} {
      allow read: if isResponder() || (signedIn() &&
        (resource.data.victimUid == request.auth.uid ||
         request.auth.uid in resource.data.rescuerUids));
      allow create: if signedIn() &&
        request.resource.data.victimUid == request.auth.uid &&
        request.resource.data.level in [1, 2, 3];
      allow update: if signedIn() && (
        (resource.data.victimUid == request.auth.uid &&
         request.resource.data.victimUid == resource.data.victimUid &&
         request.resource.data.level in [1, 2, 3] &&
         request.resource.data.level >= resource.data.level) ||
        (request.auth.uid in resource.data.rescuerUids &&
         request.resource.data.diff(resource.data).affectedKeys().hasOnly(['ackBy']))
      );
    }
  }
}
```

`inviteCodes` has no rule, so clients are denied. Test these rules in the Firebase Rules Playground before the demo. The alert route must check `links` itself and not trust `rescuerUids` from the app.

## 11. Test checklist

- [ ] Signed-out visitor sees only the login page
- [ ] Signed-in non-responder gets no incident data
- [ ] Three levels show three emblems
- [ ] Marker moves and upgrades without reload
- [ ] Clicking an emblem opens a dialog box showing the victim's live status message (or fallback if empty)
- [ ] Open dialog updates live when the victim sends a new status message
- [ ] Resolved incident disappears (and closes any open dialog for it)
- [ ] Empty state works
- [ ] App button opens the site

## 12. Assumptions and open questions

**Assumptions:** Team creates responder accounts by hand. One shared view for police and campus security. No names on the map. Clicking an emblem opens a dismissible dialog (with a placeholder such as "No status message sent yet" when empty), which updates live and closes automatically if the incident is resolved.

**Open questions**
1. Should responders see the user's name and phone number? This helps them act but stores and shows more personal data.
2. Should police and campus security see different areas?
3. Which city should the default map view use?
4. Do you have a domain name, or is the free hosting address enough?
