"use client";

import { useCallback, useEffect, useMemo, useState } from "react";
import Image from "next/image";
import { collection, onSnapshot, query, where } from "firebase/firestore";
import { AuthGate } from "@/components/AuthGate";
import { LogoutIcon, SpinnerIcon, WifiOffIcon } from "@/components/Icons";
import { IncidentDialog } from "@/components/IncidentDialog";
import { IncidentMap } from "@/components/IncidentMap";
import { Legend } from "@/components/Legend";
import { getFirebaseDb } from "@/lib/firebaseClient";
import { normalizeLevel, toTimestampMs } from "@/lib/incidentUtils";
import type { ActiveIncident, IncidentLevel, ResponderProfile } from "@/lib/types";

function parseIncidentDoc(
  id: string,
  data: Record<string, unknown>
): ActiveIncident | null {
  const location = data.location as
    | { latitude?: number; longitude?: number }
    | undefined;
  const lat =
    location && typeof location.latitude === "number"
      ? location.latitude
      : null;
  const lng =
    location && typeof location.longitude === "number"
      ? location.longitude
      : null;

  if (
    lat === null ||
    lng === null ||
    !Number.isFinite(lat) ||
    !Number.isFinite(lng) ||
    lat < -90 ||
    lat > 90 ||
    lng < -180 ||
    lng > 180
  ) {
    return null;
  }

  return {
    id,
    level: normalizeLevel(data.level),
    status: data.status === "resolved" ? "resolved" : "active",
    statusMessage:
      typeof data.statusMessage === "string" ? data.statusMessage : "",
    statusMessageUpdatedAtMs: toTimestampMs(data.statusMessageUpdatedAt),
    latitude: lat,
    longitude: lng,
    accuracyM:
      typeof data.accuracyM === "number" && Number.isFinite(data.accuracyM)
        ? data.accuracyM
        : null,
    createdAtMs: toTimestampMs(data.createdAt),
    updatedAtMs: toTimestampMs(data.updatedAt),
  };
}

interface ResponderMapViewProps {
  responder: ResponderProfile;
  signingOut: boolean;
  onSignOut: () => Promise<void>;
}

function ResponderMapView({
  signingOut,
  onSignOut,
}: ResponderMapViewProps) {
  const [incidents, setIncidents] = useState<ActiveIncident[]>([]);
  const [incidentsReady, setIncidentsReady] = useState(false);
  const [connectionLost, setConnectionLost] = useState(false);
  const [connectionError, setConnectionError] = useState<string | null>(null);
  const [isOffline, setIsOffline] = useState(false);
  const [retryAttempt, setRetryAttempt] = useState(0);
  const [selectedIncidentId, setSelectedIncidentId] = useState<string | null>(
    null
  );
  const [nowMs, setNowMs] = useState(() => Date.now());

  // Track browser online/offline status
  useEffect(() => {
    const syncOnlineStatus = () => {
      setIsOffline(!navigator.onLine);
    };
    syncOnlineStatus();
    window.addEventListener("online", syncOnlineStatus);
    window.addEventListener("offline", syncOnlineStatus);
    return () => {
      window.removeEventListener("online", syncOnlineStatus);
      window.removeEventListener("offline", syncOnlineStatus);
    };
  }, []);

  // Tick every 5s so stale badges and relative "last update" labels stay fresh
  useEffect(() => {
    const timer = window.setInterval(() => {
      setNowMs(Date.now());
    }, 5_000);
    return () => window.clearInterval(timer);
  }, []);

  // Subscribe to active incidents in real time with automatic reconnect
  useEffect(() => {
    let retryTimer: number | undefined;
    const db = getFirebaseDb();
    const activeQuery = query(
      collection(db, "incidents"),
      where("status", "==", "active")
    );

    const unsubscribe = onSnapshot(
      activeQuery,
      (snapshot) => {
        const next: ActiveIncident[] = [];
        snapshot.forEach((docSnap) => {
          const parsed = parseIncidentDoc(
            docSnap.id,
            docSnap.data() as Record<string, unknown>
          );
          if (parsed && parsed.status === "active") {
            next.push(parsed);
          }
        });
        setIncidents(next);
        setIncidentsReady(true);
        setConnectionLost(false);
        setConnectionError(null);
        setNowMs(Date.now());
      },
      (err) => {
        const code =
          typeof err === "object" && err !== null && "code" in err
            ? String((err as { code: unknown }).code)
            : "";

        setConnectionLost(true);
        setIncidentsReady(true);

        if (code === "permission-denied") {
          setConnectionError(
            "Responder access revoked or Firestore rules denied read access."
          );
          return;
        }

        setConnectionError(null);
        retryTimer = window.setTimeout(() => {
          setRetryAttempt((prev) => prev + 1);
        }, 5_000);
      }
    );

    return () => {
      if (retryTimer !== undefined) {
        window.clearTimeout(retryTimer);
      }
      unsubscribe();
    };
  }, [retryAttempt]);

  const disconnected = isOffline || connectionLost;

  const counts = useMemo<Record<IncidentLevel, number>>(() => {
    const acc: Record<IncidentLevel, number> = { 1: 0, 2: 0, 3: 0 };
    for (const incident of incidents) {
      acc[incident.level] += 1;
    }
    return acc;
  }, [incidents]);

  const selectedIncident = useMemo(
    () =>
      selectedIncidentId
        ? incidents.find((inc) => inc.id === selectedIncidentId) ?? null
        : null,
    [incidents, selectedIncidentId]
  );

  // Close open dialog automatically when its incident is resolved / removed
  const effectiveSelectedId = selectedIncident ? selectedIncident.id : null;

  const handleSelectIncident = useCallback((incidentId: string) => {
    setSelectedIncidentId(incidentId);
  }, []);

  const handleCloseDialog = useCallback(() => {
    setSelectedIncidentId(null);
  }, []);

  return (
    <div className="relative h-screen w-screen overflow-hidden bg-light-surface">
      {/* Full-Viewport Leaflet Map */}
      <main className="relative h-full w-full overflow-hidden">
        <IncidentMap
          incidents={incidents}
          incidentsReady={incidentsReady}
          selectedIncidentId={effectiveSelectedId}
          nowMs={nowMs}
          onSelectIncident={handleSelectIncident}
          onDismissDialog={handleCloseDialog}
        />

        {/* Top Floating Navigation Bar */}
        <header className="pointer-events-none fixed top-0 left-0 right-0 z-[500] p-4 sm:p-6 flex items-center justify-between gap-2 sm:gap-3">
          <div className="pointer-events-auto inline-flex items-center gap-2.5 sm:gap-3 px-3 sm:px-4 py-2 sm:py-2.5 rounded-xl bg-light-surface-container-lowest border border-light-outline-variant shadow-sm min-w-0">
            <Image
              src="/safehands-logo.png"
              alt="SafeHands"
              width={32}
              height={32}
              priority
              className="w-8 h-8 rounded-md object-cover border border-light-outline-variant shrink-0"
            />
            <div className="flex flex-col min-w-0">
              <h1 className="font-headline text-title-md text-light-primary truncate">
                SafeHands Responder Map
              </h1>
              <div className="flex items-center gap-1.5">
                <span
                  className={`w-2 h-2 rounded-full shrink-0 ${
                    disconnected
                      ? "bg-light-secondary-container"
                      : "bg-light-primary"
                  }`}
                  aria-hidden="true"
                />
                <span className="font-body text-body-sm text-light-on-surface-variant truncate">
                  {disconnected
                    ? connectionError
                      ? "Access denied"
                      : "Connection lost — reconnecting"
                    : !incidentsReady
                      ? "Connecting to Firestore..."
                      : `Live Firestore sync • ${incidents.length} active`}
                </span>
              </div>
            </div>
          </div>

          <button
            type="button"
            onClick={onSignOut}
            disabled={signingOut}
            className="pointer-events-auto shrink-0 inline-flex items-center gap-1.5 sm:gap-2 px-3 sm:px-4 py-2 sm:py-2.5 rounded-xl bg-light-surface-container-lowest border border-light-outline-variant text-light-on-surface hover:bg-light-surface-container disabled:opacity-60 transition-colors duration-100 shadow-sm focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-light-primary"
          >
            {signingOut ? (
              <SpinnerIcon className="w-[18px] h-[18px] text-light-secondary" />
            ) : (
              <LogoutIcon className="w-[18px] h-[18px] text-light-secondary" />
            )}
            <span className="font-body text-label-lg">Sign out</span>
          </button>
        </header>

        {/* Connection Lost Banner */}
        {disconnected && (
          <div
            role="status"
            className="fixed top-24 left-1/2 -translate-x-1/2 z-[550] inline-flex items-center gap-2 px-4 py-2 rounded-full bg-light-secondary-container text-light-on-secondary-container border border-light-outline-variant shadow-sm"
          >
            <WifiOffIcon className="w-4 h-4 shrink-0" />
            <span className="font-body text-label-sm">
              {connectionError ?? "Connection lost — waiting for live updates"}
            </span>
          </div>
        )}

        {/* Empty State Pill */}
        {incidentsReady && !disconnected && incidents.length === 0 && (
          <div
            role="status"
            className="pointer-events-none fixed top-24 left-1/2 -translate-x-1/2 z-[500] inline-flex items-center gap-2 px-4 py-2 rounded-full bg-light-surface-container-lowest border border-light-outline-variant text-light-on-surface-variant shadow-sm"
          >
            <span
              className="w-2 h-2 rounded-full bg-light-secondary-container shrink-0"
              aria-hidden="true"
            />
            <span className="font-body text-body-sm whitespace-nowrap">
              No active incidents — monitoring live
            </span>
          </div>
        )}

        {/* Bottom-Left Legend Card */}
        <Legend counts={counts} />

        {/* Incident Status Dialog */}
        {selectedIncident && (
          <IncidentDialog
            incident={selectedIncident}
            nowMs={nowMs}
            onClose={handleCloseDialog}
          />
        )}
      </main>
    </div>
  );
}

export default function HomePage() {
  return (
    <AuthGate>
      {({ responder, signingOut, onSignOut }) => (
        <ResponderMapView
          responder={responder}
          signingOut={signingOut}
          onSignOut={onSignOut}
        />
      )}
    </AuthGate>
  );
}
