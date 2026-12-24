import { randomInt } from "node:crypto";
import { NextResponse } from "next/server";
import { FieldValue, Timestamp } from "firebase-admin/firestore";
import { jsonError, requireAuthenticatedUid } from "@/lib/apiHelpers";
import { getAdminDb } from "@/lib/firebaseAdmin";

const CODE_ALPHABET = "ABCDEFGHJKMNPQRSTUVWXYZ23456789";
const CODE_LENGTH = 6;
const TTL_MS = 24 * 60 * 60 * 1000;
const MAX_ATTEMPTS = 8;

function generateInviteCode(): string {
  let code = "";
  for (let i = 0; i < CODE_LENGTH; i += 1) {
    code += CODE_ALPHABET[randomInt(0, CODE_ALPHABET.length)];
  }
  return code;
}

export async function POST(request: Request) {
  const auth = await requireAuthenticatedUid(request);
  if (!auth.ok) return auth.response;

  const db = getAdminDb();
  const expiresAtDate = new Date(Date.now() + TTL_MS);
  const expiresAt = Timestamp.fromDate(expiresAtDate);

  try {
    for (let attempt = 0; attempt < MAX_ATTEMPTS; attempt += 1) {
      const code = generateInviteCode();
      const docRef = db.collection("inviteCodes").doc(code);

      try {
        await docRef.create({
          victimUid: auth.uid,
          expiresAt,
          used: false,
          createdAt: FieldValue.serverTimestamp(),
        });

        return NextResponse.json(
          { code, expiresAt: expiresAtDate.toISOString() },
          { status: 200 }
        );
      } catch (err) {
        const errorCode =
          typeof err === "object" && err !== null && "code" in err
            ? (err as { code: unknown }).code
            : null;
        // Retry only on document-already-exists collisions (gRPC code 6)
        if (errorCode === 6 || errorCode === "already-exists") {
          continue;
        }
        throw err;
      }
    }

    return jsonError(
      500,
      "code_generation_failed",
      "Could not generate a unique invite code. Please try again."
    );
  } catch (err) {
    console.error("POST /api/invites failed:", err);
    return jsonError(500, "internal_error", "Failed to create invite code.");
  }
}
