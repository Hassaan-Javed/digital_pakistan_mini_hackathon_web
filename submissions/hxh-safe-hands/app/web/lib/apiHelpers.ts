import { NextResponse } from "next/server";
import { getAdminAuth, isFirebaseAdminConfigured } from "@/lib/firebaseAdmin";

export function jsonError(status: number, error: string, message: string) {
  return NextResponse.json({ error, message }, { status });
}

export type AuthResult =
  | { ok: true; uid: string }
  | { ok: false; response: NextResponse };

export async function requireAuthenticatedUid(
  request: Request
): Promise<AuthResult> {
  if (!isFirebaseAdminConfigured()) {
    return {
      ok: false,
      response: jsonError(
        503,
        "server_unconfigured",
        "Firebase Admin credentials are not configured on the server."
      ),
    };
  }

  const header = request.headers.get("authorization") ?? "";
  const match = header.match(/^Bearer\s+(.+)$/i);
  const token = match?.[1]?.trim();

  if (!token) {
    return {
      ok: false,
      response: jsonError(
        401,
        "unauthorized",
        "Missing Authorization Bearer token."
      ),
    };
  }

  try {
    const decoded = await getAdminAuth().verifyIdToken(token);
    return { ok: true, uid: decoded.uid };
  } catch {
    return {
      ok: false,
      response: jsonError(
        401,
        "invalid_token",
        "Invalid or expired Firebase ID token."
      ),
    };
  }
}
