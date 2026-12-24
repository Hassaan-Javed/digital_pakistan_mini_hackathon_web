"use client";

import { useEffect, useState, type FormEvent } from "react";
import Image from "next/image";
import { useRouter } from "next/navigation";
import { onAuthStateChanged, signInWithEmailAndPassword } from "firebase/auth";
import {
  ErrorIcon,
  EyeIcon,
  EyeOffIcon,
  LockIcon,
  LoginIcon,
  SpinnerIcon,
  VerifiedUserIcon,
} from "@/components/Icons";
import {
  getFirebaseAuth,
  isFirebaseClientConfigured,
} from "@/lib/firebaseClient";

function getLoginErrorMessage(err: unknown): string {
  const code =
    typeof err === "object" && err !== null && "code" in err
      ? String((err as { code: unknown }).code)
      : "";

  switch (code) {
    case "auth/invalid-credential":
    case "auth/wrong-password":
    case "auth/user-not-found":
    case "auth/invalid-email":
      return "Invalid email or password. Please check your credentials and try again.";
    case "auth/too-many-requests":
      return "Too many failed attempts. Please wait a moment and try again.";
    case "auth/network-request-failed":
      return "No network connection. Check your internet connection and try again.";
    case "auth/user-disabled":
      return "This responder account has been disabled. Contact your administrator.";
    case "auth/configuration-not-found":
    case "auth/operation-not-allowed":
      return "Email/Password sign-in is not enabled in Firebase Authentication yet. Enable it in Firebase Console → Authentication → Sign-in method.";
    case "auth/invalid-api-key":
      return "Invalid Firebase API key. Check NEXT_PUBLIC_FIREBASE_API_KEY in .env.local.";
    case "auth/unauthorized-domain":
      return "This domain is not authorized in Firebase Authentication settings.";
    default:
      return "Unable to sign in right now. Please try again.";
  }
}

export default function LoginPage() {
  const router = useRouter();
  const configured = isFirebaseClientConfigured();

  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");
  const [showPassword, setShowPassword] = useState(false);
  const [submitting, setSubmitting] = useState(false);
  const [errorMessage, setErrorMessage] = useState<string | null>(
    configured
      ? null
      : "Firebase is not configured yet. Add NEXT_PUBLIC_FIREBASE_* values in .env.local."
  );

  useEffect(() => {
    if (!configured) return;
    const unsubscribe = onAuthStateChanged(getFirebaseAuth(), (user) => {
      if (user) {
        router.replace("/");
      }
    });
    return () => unsubscribe();
  }, [configured, router]);

  const handleSubmit = async (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    if (!configured) {
      setErrorMessage(
        "Firebase is not configured yet. Add NEXT_PUBLIC_FIREBASE_* values in .env.local."
      );
      return;
    }

    const trimmedEmail = email.trim();
    if (!trimmedEmail || !trimmedEmail.includes("@")) {
      setErrorMessage("Please enter a valid responder email address.");
      return;
    }

    setErrorMessage(null);
    setSubmitting(true);

    try {
      await signInWithEmailAndPassword(
        getFirebaseAuth(),
        trimmedEmail,
        password
      );
      setPassword("");
      setShowPassword(false);
      router.replace("/");
    } catch (err) {
      setErrorMessage(getLoginErrorMessage(err));
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <div className="relative overflow-hidden min-h-screen bg-light-surface flex flex-col justify-between p-6 md:p-10">
      {/* Subtle Soft Deep Plum Ambient Gradient */}
      <div
        aria-hidden="true"
        className="pointer-events-none select-none absolute inset-0"
        style={{
          background:
            "radial-gradient(circle at 12% 18%, rgba(217,165,179,0.38) 0%, transparent 46%), radial-gradient(circle at 88% 82%, rgba(101,59,85,0.16) 0%, transparent 48%)",
        }}
      />

      {/* Top Brand Header */}
      <header className="relative z-10 flex flex-wrap items-center justify-between gap-3 max-w-6xl w-full mx-auto">
        <div className="flex items-center gap-3">
          <Image
            src="/safehands-logo.png"
            alt="SafeHands emblem"
            width={40}
            height={40}
            priority
            className="w-10 h-10 rounded-lg object-cover border border-light-outline-variant shadow-sm"
          />
          <div className="flex flex-col">
            <span className="font-headline text-title-md text-light-primary">
              SafeHands
            </span>
            <span className="font-body text-body-sm text-light-on-surface-variant">
              Responder Map Portal
            </span>
          </div>
        </div>

        <span className="inline-flex items-center gap-1.5 px-3 py-1 rounded-full bg-light-secondary-container text-light-on-secondary-container">
          <VerifiedUserIcon className="w-4 h-4" />
          <span className="font-body text-label-sm">
            Authorized Responders Only
          </span>
        </span>
      </header>

      {/* Centered Auth Card */}
      <main className="relative z-10 flex-1 flex items-center justify-center py-8">
        <section
          aria-label="Responder Sign In"
          className="w-full max-w-md rounded-xl bg-light-surface-container-lowest border border-light-outline-variant p-6 sm:p-8 shadow-sm flex flex-col gap-6"
        >
          <div className="flex flex-col gap-2">
            <h1 className="font-headline text-headline-lg text-light-on-surface text-balance">
              Responder Sign In
            </h1>
            <p className="font-body text-body-md text-light-on-surface-variant text-pretty">
              Sign in with your team-issued responder account to view active
              incidents and live status messages.
            </p>
          </div>

          {/* Inline Error Banner */}
          {errorMessage && (
            <div
              role="alert"
              className="rounded-md bg-light-secondary-container text-light-on-secondary-container px-4 py-3 flex items-start gap-2.5"
            >
              <ErrorIcon className="w-[18px] h-[18px] shrink-0 mt-0.5" />
              <span className="font-body text-body-sm">{errorMessage}</span>
            </div>
          )}

          <form onSubmit={handleSubmit} className="flex flex-col gap-4">
            <div className="flex flex-col gap-1.5">
              <label
                htmlFor="responder-email"
                className="font-body text-label-md text-light-on-surface"
              >
                Responder Email
              </label>
              <input
                id="responder-email"
                type="email"
                required
                autoComplete="email"
                value={email}
                onChange={(e) => setEmail(e.target.value)}
                disabled={submitting}
                placeholder="controlroom@safehands.org"
                className="w-full px-3.5 py-2.5 rounded-md bg-light-surface-container-lowest border border-light-outline-variant font-body text-body-md text-light-on-surface placeholder:text-light-on-surface-variant focus:outline-none focus:border-light-primary focus:ring-1 focus:ring-light-primary disabled:opacity-60"
              />
            </div>

            <div className="flex flex-col gap-1.5">
              <label
                htmlFor="responder-password"
                className="font-body text-label-md text-light-on-surface"
              >
                Password
              </label>
              <div className="relative flex items-center">
                <input
                  id="responder-password"
                  type={showPassword ? "text" : "password"}
                  required
                  autoComplete="current-password"
                  value={password}
                  onChange={(e) => setPassword(e.target.value)}
                  disabled={submitting}
                  placeholder="Enter your password"
                  className="w-full pr-11 pl-3.5 py-2.5 rounded-md bg-light-surface-container-lowest border border-light-outline-variant font-body text-body-md text-light-on-surface placeholder:text-light-on-surface-variant focus:outline-none focus:border-light-primary focus:ring-1 focus:ring-light-primary disabled:opacity-60"
                />
                <button
                  type="button"
                  onClick={() => setShowPassword((prev) => !prev)}
                  aria-label={showPassword ? "Hide password" : "Show password"}
                  className="absolute right-2 p-1.5 rounded-md text-light-on-surface-variant hover:text-light-on-surface focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-light-primary"
                >
                  {showPassword ? <EyeOffIcon /> : <EyeIcon />}
                </button>
              </div>
            </div>

            <button
              type="submit"
              disabled={submitting || !configured}
              className="mt-2 w-full min-h-[44px] px-4 py-3 rounded-md bg-light-primary text-light-on-primary hover:bg-light-primary-container disabled:opacity-60 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-light-primary focus-visible:ring-offset-2 transition-colors duration-100 flex items-center justify-center gap-2"
            >
              {submitting ? <SpinnerIcon /> : <LoginIcon />}
              <span className="font-body text-label-lg">
                {submitting ? "Signing in..." : "Sign in to Responder Map"}
              </span>
            </button>
          </form>

          <div className="pt-3 border-t border-light-outline-variant flex items-center gap-2 text-light-on-surface-variant">
            <LockIcon className="w-4 h-4 text-light-secondary shrink-0" />
            <span className="font-body text-body-sm">
              Accounts are provisioned by your control room admin. Public
              sign-up is disabled.
            </span>
          </div>
        </section>
      </main>

      {/* Minimal Footer */}
      <footer className="relative z-10 max-w-6xl w-full mx-auto flex flex-wrap items-center justify-between gap-2 text-light-on-surface-variant">
        <span className="font-body text-body-sm">
          SafeHands Responder Web Portal
        </span>
        <span className="font-body text-body-sm">HTTPS Encrypted Session</span>
      </footer>
    </div>
  );
}
