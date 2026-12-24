"use client";

import { useEffect } from "react";
import { EmblemSvg } from "@/components/EmblemSvg";
import { CloseIcon } from "@/components/Icons";
import {
  formatAccuracy,
  formatClockTime,
  formatRelativeTime,
  isIncidentStale,
  LEVEL_META,
} from "@/lib/incidentUtils";
import type { ActiveIncident } from "@/lib/types";

interface IncidentDialogProps {
  incident: ActiveIncident;
  nowMs: number;
  onClose: () => void;
}

export function IncidentDialog({
  incident,
  nowMs,
  onClose,
}: IncidentDialogProps) {
  useEffect(() => {
    const handleKeyDown = (event: KeyboardEvent) => {
      if (event.key === "Escape") {
        onClose();
      }
    };
    window.addEventListener("keydown", handleKeyDown);
    return () => window.removeEventListener("keydown", handleKeyDown);
  }, [onClose]);

  const meta = LEVEL_META[incident.level];
  const stale = isIncidentStale(incident.updatedAtMs, nowMs);
  const hasMessage = incident.statusMessage.trim().length > 0;
  const displayMessage = hasMessage
    ? `"${incident.statusMessage.trim()}"`
    : "No status message sent yet";

  return (
    <section
      role="dialog"
      aria-labelledby="dialog-level-title"
      className="fixed top-24 right-4 sm:right-6 z-[600] w-[calc(100%-2rem)] max-w-sm rounded-2xl bg-light-surface-container-lowest border border-light-outline-variant p-5 shadow-md flex flex-col gap-4"
    >
      <header className="flex items-start justify-between gap-3">
        <div className="flex flex-wrap items-center gap-2">
          <span
            className={`inline-flex items-center gap-2 px-3 py-1 rounded-full ${meta.badgeClasses}`}
          >
            <EmblemSvg
              level={incident.level}
              sizeClass="w-4 h-4"
              inverted={incident.level !== 1}
            />
            <span
              id="dialog-level-title"
              className="font-body text-label-sm whitespace-nowrap"
            >
              Level {incident.level} • {meta.name}
            </span>
          </span>
          {stale && (
            <span className="inline-flex items-center px-2.5 py-1 rounded-full bg-light-surface-container text-light-on-surface-variant">
              <span className="font-body text-label-sm">Stale (&gt;60s)</span>
            </span>
          )}
        </div>
        <button
          type="button"
          onClick={onClose}
          aria-label="Close incident dialog"
          className="w-8 h-8 rounded-full bg-light-surface-container-low text-light-on-surface hover:bg-light-surface-container flex items-center justify-center transition-colors duration-100 shrink-0 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-light-primary"
        >
          <CloseIcon />
        </button>
      </header>

      {/* Victim's Live Status Message */}
      <div className="rounded-xl bg-light-surface-container-low border border-light-outline-variant p-3.5 flex flex-col gap-1.5">
        <div className="flex items-center justify-between gap-2">
          <span className="font-body text-label-sm text-light-secondary">
            Victim Live Status
          </span>
          <span className="font-mono text-mono-sm text-light-on-surface-variant tabular-nums">
            {hasMessage ? formatClockTime(incident.statusMessageUpdatedAtMs) : "—"}
          </span>
        </div>
        <p
          className={`font-body text-body-lg text-pretty break-words ${
            hasMessage
              ? "text-light-on-surface"
              : "text-light-on-surface-variant italic"
          }`}
        >
          {displayMessage}
        </p>
      </div>

      {/* Incident Metadata Grid */}
      <dl className="grid grid-cols-3 gap-2 pt-2 border-t border-light-outline-variant m-0">
        <div className="flex flex-col gap-0.5">
          <dt className="font-body text-body-sm text-light-on-surface-variant">
            Started
          </dt>
          <dd className="font-mono text-mono-sm text-light-on-surface tabular-nums m-0">
            {formatClockTime(incident.createdAtMs)}
          </dd>
        </div>
        <div className="flex flex-col gap-0.5">
          <dt className="font-body text-body-sm text-light-on-surface-variant">
            Last update
          </dt>
          <dd className="font-mono text-mono-sm text-light-on-surface tabular-nums m-0">
            {formatRelativeTime(incident.updatedAtMs, nowMs)}
          </dd>
        </div>
        <div className="flex flex-col gap-0.5">
          <dt className="font-body text-body-sm text-light-on-surface-variant">
            Accuracy
          </dt>
          <dd className="font-mono text-mono-sm text-light-on-surface tabular-nums m-0">
            {formatAccuracy(incident.accuracyM)}
          </dd>
        </div>
      </dl>
    </section>
  );
}
