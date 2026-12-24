import { NextResponse } from "next/server";
import { FieldValue } from "firebase-admin/firestore";
import { jsonError, requireAuthenticatedUid } from "@/lib/apiHelpers";
import { getAdminDb, getAdminMessaging } from "@/lib/firebaseAdmin";

const DEAD_TOKEN_CODES = new Set([
  "messaging/registration-token-not-registered",
  "messaging/invalid-registration-token",
]);

const MAX_MULTICAST_TOKENS = 500;

export async function POST(request: Request) {
  const auth = await requireAuthenticatedUid(request);
  if (!auth.ok) return auth.response;

  let body: unknown;
  try {
    body = await request.json();
  } catch {
    return jsonError(400, "invalid_json", "Request body must be valid JSON.");
  }

  const rawIncidentId =
    typeof body === "object" && body !== null && "incidentId" in body
      ? (body as { incidentId: unknown }).incidentId
      : "";
  const incidentId =
    typeof rawIncidentId === "string" ? rawIncidentId.trim() : "";

  if (!incidentId) {
    return jsonError(400, "missing_incident_id", "incidentId is required.");
  }

  const db = getAdminDb();

  try {
    const incidentRef = db.collection("incidents").doc(incidentId);
    const incidentSnap = await incidentRef.get();

    if (!incidentSnap.exists) {
      return jsonError(404, "not_found", "Incident not found.");
    }

    const incident = incidentSnap.data() ?? {};
    if (incident.victimUid !== auth.uid) {
      return jsonError(
        403,
        "forbidden",
        "You can only trigger alerts for your own incident."
      );
    }

    if (incident.status !== "active") {
      return jsonError(
        400,
        "incident_not_active",
        "Alerts can only be sent for active incidents."
      );
    }

    const level =
      typeof incident.level === "number" && [1, 2, 3].includes(incident.level)
        ? incident.level
        : 1;
    const lastAlertedLevel =
      typeof incident.lastAlertedLevel === "number"
        ? incident.lastAlertedLevel
        : 0;

    if (level <= lastAlertedLevel) {
      return NextResponse.json({ sent: 0, skipped: true }, { status: 200 });
    }

    // Recompute authoritative recipients from links collection (never trust client rescuerUids)
    const linksSnap = await db
      .collection("links")
      .where("victimUid", "==", auth.uid)
      .get();

    const rescuerUidSet = new Set<string>();
    linksSnap.forEach((docSnap) => {
      const uid = docSnap.data()?.rescuerUid;
      if (typeof uid === "string" && uid.trim().length > 0) {
        rescuerUidSet.add(uid.trim());
      }
    });
    const verifiedRescuerUids = Array.from(rescuerUidSet);

    const tokenToUids = new Map<string, string[]>();
    if (verifiedRescuerUids.length > 0) {
      const userRefs = verifiedRescuerUids.map((uid) =>
        db.collection("users").doc(uid)
      );
      const userSnaps = await db.getAll(...userRefs);

      for (const userSnap of userSnaps) {
        if (!userSnap.exists) continue;
        const token = userSnap.data()?.fcmToken;
        if (typeof token === "string" && token.trim().length > 0) {
          const cleanToken = token.trim();
          const owners = tokenToUids.get(cleanToken) ?? [];
          owners.push(userSnap.id);
          tokenToUids.set(cleanToken, owners);
        }
      }
    }

    const tokens = Array.from(tokenToUids.keys());
    const victimName =
      typeof incident.victimName === "string" ? incident.victimName : "";
    const statusMessage =
      typeof incident.statusMessage === "string"
        ? incident.statusMessage.trim()
        : "";

    const dataPayload: Record<string, string> = {
      type: "incident_alert",
      incidentId,
      level: String(level),
      victimName,
      status: "active",
    };
    if (statusMessage) {
      dataPayload.statusMessage = statusMessage;
    }

    let sent = 0;
    let failed = 0;
    let transientFailureCount = 0;
    const deadUids = new Set<string>();

    if (tokens.length > 0) {
      const messaging = getAdminMessaging();

      for (let i = 0; i < tokens.length; i += MAX_MULTICAST_TOKENS) {
        const chunk = tokens.slice(i, i + MAX_MULTICAST_TOKENS);
        const response = await messaging.sendEachForMulticast({
          tokens: chunk,
          data: dataPayload,
          android: {
            priority: "high",
            ttl: 120_000,
            collapseKey: incidentId,
          },
        });

        sent += response.successCount;
        failed += response.failureCount;

        response.responses.forEach((res, idx) => {
          if (res.success) return;
          const errorCode = res.error?.code ?? "";
          if (DEAD_TOKEN_CODES.has(errorCode)) {
            const owners = tokenToUids.get(chunk[idx]) ?? [];
            owners.forEach((uid) => deadUids.add(uid));
          } else {
            transientFailureCount += 1;
          }
        });
      }
    }

    // Remove dead tokens
    if (deadUids.size > 0) {
      const batch = db.batch();
      deadUids.forEach((uid) => {
        batch.update(db.collection("users").doc(uid), {
          fcmToken: FieldValue.delete(),
        });
      });
      await batch.commit();
    }

    // Record authoritative rescuerUids and advance lastAlertedLevel unless every token failed transiently
    const updateData: Record<string, unknown> = {
      rescuerUids: verifiedRescuerUids,
    };
    if (
      tokens.length === 0 ||
      sent > 0 ||
      transientFailureCount < tokens.length
    ) {
      updateData.lastAlertedLevel = level;
    }
    await incidentRef.update(updateData);

    return NextResponse.json({ sent, failed }, { status: 200 });
  } catch (err) {
    console.error("POST /api/alerts failed:", err);
    return jsonError(500, "internal_error", "Failed to send incident alerts.");
  }
}
