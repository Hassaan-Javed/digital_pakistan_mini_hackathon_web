import { NextResponse } from "next/server";
import { FieldValue } from "firebase-admin/firestore";
import { jsonError, requireAuthenticatedUid } from "@/lib/apiHelpers";
import { getAdminDb } from "@/lib/firebaseAdmin";

class LinkRouteError extends Error {
  constructor(
    public status: number,
    public code: string,
    message: string
  ) {
    super(message);
  }
}

export async function POST(request: Request) {
  const auth = await requireAuthenticatedUid(request);
  if (!auth.ok) return auth.response;

  let body: unknown;
  try {
    body = await request.json();
  } catch {
    return jsonError(400, "invalid_json", "Request body must be valid JSON.");
  }

  const rawCode =
    typeof body === "object" && body !== null && "code" in body
      ? (body as { code: unknown }).code
      : "";
  const code = typeof rawCode === "string" ? rawCode.trim().toUpperCase() : "";

  if (!code) {
    return jsonError(400, "missing_code", "Invite code is required.");
  }

  const db = getAdminDb();

  try {
    const result = await db.runTransaction(async (tx) => {
      const codeRef = db.collection("inviteCodes").doc(code);
      const codeSnap = await tx.get(codeRef);

      if (!codeSnap.exists) {
        throw new LinkRouteError(
          404,
          "invalid_code",
          "Invite code not found."
        );
      }

      const codeData = codeSnap.data() ?? {};
      const victimUid =
        typeof codeData.victimUid === "string" ? codeData.victimUid : "";
      const used = codeData.used === true;
      const expiresAt = codeData.expiresAt as
        | { toMillis?: () => number }
        | undefined;
      const expiresAtMs =
        expiresAt && typeof expiresAt.toMillis === "function"
          ? expiresAt.toMillis()
          : 0;

      if (!victimUid || used || expiresAtMs <= Date.now()) {
        throw new LinkRouteError(
          404,
          "expired_or_used",
          "Invite code is expired or has already been used."
        );
      }

      if (victimUid === auth.uid) {
        throw new LinkRouteError(
          400,
          "self_link",
          "You cannot link to your own invite code."
        );
      }

      const victimUserRef = db.collection("users").doc(victimUid);
      const victimUserSnap = await tx.get(victimUserRef);
      const victimName =
        victimUserSnap.exists &&
        typeof victimUserSnap.data()?.displayName === "string"
          ? (victimUserSnap.data()?.displayName as string)
          : "";

      const statusRef = db.collection("userStatuses").doc(victimUid);
      const statusSnap = await tx.get(statusRef);

      const linkRef = db.collection("links").doc(`${victimUid}_${auth.uid}`);
      tx.set(linkRef, {
        victimUid,
        rescuerUid: auth.uid,
        createdAt: FieldValue.serverTimestamp(),
      });

      tx.update(codeRef, {
        used: true,
        usedBy: auth.uid,
        usedAt: FieldValue.serverTimestamp(),
      });

      if (statusSnap.exists) {
        tx.update(statusRef, {
          rescuerUids: FieldValue.arrayUnion(auth.uid),
        });
      }

      return { victimUid, victimName };
    });

    return NextResponse.json(result, { status: 200 });
  } catch (err) {
    if (err instanceof LinkRouteError) {
      return jsonError(err.status, err.code, err.message);
    }
    console.error("POST /api/links failed:", err);
    return jsonError(500, "internal_error", "Failed to redeem invite code.");
  }
}
