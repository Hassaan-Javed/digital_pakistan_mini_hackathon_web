"use client";

import { useEffect, useState, type ReactNode } from "react";
import Image from "next/image";
import { useRouter } from "next/navigation";
import { onAuthStateChanged, signOut } from "firebase/auth";
import { doc, getDoc } from "firebase/firestore";
import { LogoutIcon, ShieldAlertIcon, SpinnerIcon } from "@/components/Icons";
import {
  getFirebaseAuth,
  getFirebaseDb,
  isFirebaseClientConfigured,
} from "@/lib/firebaseClient";
import type { ResponderProfile } from "@/lib/types";

const RESPONDER_CHECK_TIMEOUT_MS = 12_000;

function withTimeout<T>(promise: Promise<T>, ms: number): Promise<T> {
  return new Promise<T>((resolve, reject) => {
    const timer = window.setTimeout(() => {
      reject({ code: "timeout", message: "Request timed out." });
    }, ms);
    promise.then(
      (value) => {
        window.clearTimeout(timer);
        resolve(value);
      },
      (err) => {
        window.clearTimeout(timer);
        reject(err);
      }
    );
  });
}

type GateState =
  | { status: "unconfigured" }
  | { status: "loading" }
  | { status: "unauthenticated" }
  | { status: "denied"; email: string | null }
  | { status: "error"; message: string }
  | { status: "authorized"; responder: ResponderProfile };

interface AuthGateProps {
  children: (ctx: {
    responder: ResponderProfile;
    signingOut: boolean;
    onSignOut: () => Promise<void>;
  }) => ReactNode;
}

export function AuthGate({ children }: AuthGateProps) {
  const router = useRouter();
  const [state, setState] = useState<GateState>(() =>
    isFirebaseClientConfigured()
      ? { status: "loading" }
      : { status: "unconfigured" }
  );
  const [signingOut, setSigningOut] = useState(false);

  useEffect(() => {
    if (!isFirebaseClientConfigured()) {
      return;
    }

    let cancelled = false;
    let checkSeq = 0;
    const auth = getFirebaseAuth();
    const db = getFirebaseDb();

    const unsubscribe = onAuthStateChanged(auth, async (user) => {
      const seq = ++checkSeq;
      if (cancelled) return;

      if (!user) {
        setState({ status: "unauthenticated" });
        router.replace("/login");
        return;
      }

      setState({ status: "loading" });

      try {
        const responderDoc = await withTimeout(
          getDoc(doc(db, "responders", user.uid)),
          RESPONDER_CHECK_TIMEOUT_MS
        );
        if (cancelled || seq !== checkSeq) return;

        if (!responderDoc.exists()) {
          setState({ status: "denied", email: user.email });
          return;
        }

        const data = responderDoc.data();
        setState({
          status: "authorized",
          responder: {
            uid: user.uid,
            email: user.email,
            name: typeof data.name === "string" ? data.name : undefined,
            organisation:
              typeof data.organisation === "string"
                ? data.organisation
                : undefined,
          },
        });
      } catch (err) {
        if (cancelled || seq !== checkSeq) return;
        const code =
          typeof err === "object" && err !== null && "code" in err
            ? String((err as { code: unknown }).code)
            : "";

        if (code === "permission-denied") {
          setState({ status: "denied", email: user.email });
          return;
        }

        if (code === "timeout" || code === "unavailable") {
          setState({
            status: "error",
            message:
              "Timed out verifying responder access. Ensure Cloud Firestore is enabled and your network connection is active, then retry.",
          });
          return;
        }

        setState({
          status: "error",
          message:
            "Could not verify responder access. Check your connection and try again.",
        });
      }
    });

    return () => {
      cancelled = true;
      unsubscribe();
    };
  }, [router]);

  const handleSignOut = async () => {
    if (!isFirebaseClientConfigured()) return;
    setSigningOut(true);
    try {
      await signOut(getFirebaseAuth());
      router.replace("/login");
    } catch (err) {
      console.error("Sign out failed:", err);
    } finally {
      setSigningOut(false);
    }
  };

  if (state.status === "unconfigured") {
    return (
      <main className="min-h-screen bg-light-surface flex items-center justify-center p-6">
        <section className="w-full max-w-md rounded-xl bg-light-surface-container-lowest border border-light-outline-variant p-6 sm:p-8 shadow-sm flex flex-col gap-4">
          <div className="flex items-center gap-3">
            <Image
              src="/safehands-logo.png"
              alt="SafeHands"
              width={40}
              height={40}
              priority
              className="w-10 h-10 rounded-lg object-cover border border-light-outline-variant"
            />
            <div>
              <h1 className="font-headline text-headline-md text-light-primary">
                Firebase Not Configured
              </h1>
              <p className="font-body text-body-sm text-light-on-surface-variant">
                SafeHands Responder Portal
              </p>
            </div>
          </div>
          <p className="font-body text-body-md text-light-on-surface">
            Add your Firebase web configuration variables (
            <code className="font-mono text-mono-sm bg-light-surface-container px-1.5 py-0.5 rounded">
              NEXT_PUBLIC_FIREBASE_*
            </code>
            ) to{" "}
            <code className="font-mono text-mono-sm bg-light-surface-container px-1.5 py-0.5 rounded">
              .env.local
            </code>{" "}
            and restart the dev server to enable responder sign-in and live
            incident sync.
          </p>
          <p className="font-body text-body-sm text-light-on-surface-variant">
            See{" "}
            <code className="font-mono text-mono-sm bg-light-surface-container px-1.5 py-0.5 rounded">
              .env.example
            </code>{" "}
            for the required variable names.
          </p>
        </section>
      </main>
    );
  }

  if (state.status === "loading" || state.status === "unauthenticated") {
    return (
      <main className="min-h-screen bg-light-surface flex flex-col items-center justify-center gap-3 p-6">
        <Image
          src="/safehands-logo.png"
          alt="SafeHands"
          width={48}
          height={48}
          priority
          className="w-12 h-12 rounded-xl object-cover border border-light-outline-variant shadow-sm"
        />
        <div className="flex items-center gap-2 text-light-primary">
          <SpinnerIcon className="w-4 h-4" />
          <span className="font-body text-body-md">
            {state.status === "unauthenticated"
              ? "Redirecting to sign in..."
              : "Verifying responder access..."}
          </span>
        </div>
      </main>
    );
  }

  if (state.status === "denied") {
    return (
      <main className="min-h-screen bg-light-surface flex items-center justify-center p-6">
        <section
          role="alert"
          className="w-full max-w-md rounded-xl bg-light-surface-container-lowest border border-light-outline-variant p-6 sm:p-8 shadow-sm flex flex-col gap-5"
        >
          <div className="w-12 h-12 rounded-xl bg-light-secondary-container text-light-primary flex items-center justify-center">
            <ShieldAlertIcon />
          </div>
          <div className="flex flex-col gap-1.5">
            <h1 className="font-headline text-headline-md text-light-on-surface">
              You do not have responder access
            </h1>
            <p className="font-body text-body-md text-light-on-surface-variant">
              This account{state.email ? ` (${state.email})` : ""} is not listed
              as an approved responder. No incident data has been loaded.
            </p>
          </div>
          <button
            type="button"
            onClick={handleSignOut}
            disabled={signingOut}
            className="w-full min-h-[44px] px-4 py-2.5 rounded-md bg-light-primary text-light-on-primary hover:bg-light-primary-container disabled:opacity-60 transition-colors duration-100 flex items-center justify-center gap-2 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-light-primary focus-visible:ring-offset-2"
          >
            {signingOut ? <SpinnerIcon /> : <LogoutIcon />}
            <span className="font-body text-label-lg">Sign out</span>
          </button>
        </section>
      </main>
    );
  }

  if (state.status === "error") {
    return (
      <main className="min-h-screen bg-light-surface flex items-center justify-center p-6">
        <section
          role="alert"
          className="w-full max-w-md rounded-xl bg-light-surface-container-lowest border border-light-outline-variant p-6 sm:p-8 shadow-sm flex flex-col gap-5"
        >
          <div className="flex flex-col gap-1.5">
            <h1 className="font-headline text-headline-md text-light-on-surface">
              Unable to verify access
            </h1>
            <p className="font-body text-body-md text-light-on-surface-variant">
              {state.message}
            </p>
          </div>
          <div className="flex gap-3">
            <button
              type="button"
              onClick={() => window.location.reload()}
              className="flex-1 min-h-[44px] px-4 py-2.5 rounded-md bg-light-primary text-light-on-primary hover:bg-light-primary-container transition-colors duration-100 font-body text-label-lg"
            >
              Retry
            </button>
            <button
              type="button"
              onClick={handleSignOut}
              disabled={signingOut}
              className="min-h-[44px] px-4 py-2.5 rounded-md bg-light-surface-container-lowest border border-light-outline-variant text-light-on-surface hover:bg-light-surface-container transition-colors duration-100 font-body text-label-lg inline-flex items-center gap-2"
            >
              <LogoutIcon />
              <span>Sign out</span>
            </button>
          </div>
        </section>
      </main>
    );
  }

  return (
    <>
      {children({
        responder: state.responder,
        signingOut,
        onSignOut: handleSignOut,
      })}
    </>
  );
}
