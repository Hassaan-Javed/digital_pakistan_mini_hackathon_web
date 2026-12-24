import type { IncidentLevel } from "@/lib/types";

export const STALE_THRESHOLD_MS = 60_000;

export const PAKISTAN_CENTER: [number, number] = [30.3753, 69.3451];
export const PAKISTAN_DEFAULT_ZOOM = 5;

export interface LevelMeta {
  level: IncidentLevel;
  name: string;
  badgeClasses: string;
  countPillClasses: string;
  fill: string;
  stroke: string;
  textColor: string;
  zIndexOffset: number;
}

export const LEVEL_META: Record<IncidentLevel, LevelMeta> = {
  1: {
    level: 1,
    name: "Warning",
    badgeClasses:
      "bg-light-secondary-container text-light-on-secondary-container",
    countPillClasses:
      "bg-light-secondary-container text-light-on-secondary-container",
    fill: "#D9A5B3",
    stroke: "#35213F",
    textColor: "#35213F",
    zIndexOffset: 100,
  },
  2: {
    level: 2,
    name: "Danger",
    badgeClasses: "bg-light-secondary text-light-on-secondary",
    countPillClasses: "bg-light-secondary text-light-on-secondary",
    fill: "#653B55",
    stroke: "#FFFAF7",
    textColor: "#FFFAF7",
    zIndexOffset: 200,
  },
  3: {
    level: 3,
    name: "Catastrophe",
    badgeClasses: "bg-light-primary text-light-on-primary",
    countPillClasses: "bg-light-primary text-light-on-primary",
    fill: "#35213F",
    stroke: "#FFFAF7",
    textColor: "#FFFAF7",
    zIndexOffset: 500,
  },
};

export function normalizeLevel(value: unknown): IncidentLevel {
  if (value === 3) return 3;
  if (value === 2) return 2;
  return 1;
}

export function isIncidentStale(
  updatedAtMs: number | null,
  nowMs: number
): boolean {
  if (updatedAtMs === null) return false;
  return nowMs - updatedAtMs > STALE_THRESHOLD_MS;
}

export function formatClockTime(timestampMs: number | null): string {
  if (timestampMs === null) return "—";
  const date = new Date(timestampMs);
  if (Number.isNaN(date.getTime())) return "—";
  return date.toLocaleTimeString([], {
    hour: "2-digit",
    minute: "2-digit",
    second: "2-digit",
    hour12: false,
  });
}

export function formatRelativeTime(
  timestampMs: number | null,
  nowMs: number
): string {
  if (timestampMs === null) return "—";
  const diffSec = Math.max(0, Math.floor((nowMs - timestampMs) / 1000));
  if (diffSec < 5) return "just now";
  if (diffSec < 60) return `${diffSec}s ago`;
  const mins = Math.floor(diffSec / 60);
  const remSec = diffSec % 60;
  if (mins < 60) {
    return remSec > 0 ? `${mins}m ${remSec}s ago` : `${mins}m ago`;
  }
  const hrs = Math.floor(mins / 60);
  const remMin = mins % 60;
  return remMin > 0 ? `${hrs}h ${remMin}m ago` : `${hrs}h ago`;
}

export function formatAccuracy(accuracyM: number | null): string {
  if (accuracyM === null || !Number.isFinite(accuracyM)) return "—";
  return `±${Math.round(accuracyM)} m`;
}

export function toTimestampMs(value: unknown): number | null {
  if (value === null || value === undefined) return null;
  if (typeof value === "number" && Number.isFinite(value)) return value;
  if (typeof value === "string") {
    const parsed = Date.parse(value);
    return Number.isNaN(parsed) ? null : parsed;
  }
  if (typeof value === "object") {
    const maybeTimestamp = value as {
      toMillis?: () => number;
      seconds?: number;
      nanoseconds?: number;
    };
    if (typeof maybeTimestamp.toMillis === "function") {
      return maybeTimestamp.toMillis();
    }
    if (typeof maybeTimestamp.seconds === "number") {
      const nanos =
        typeof maybeTimestamp.nanoseconds === "number"
          ? maybeTimestamp.nanoseconds
          : 0;
      return maybeTimestamp.seconds * 1000 + Math.floor(nanos / 1_000_000);
    }
  }
  return null;
}

export function getMarkerSvgMarkup(
  level: IncidentLevel,
  stale: boolean,
  selected: boolean
): string {
  const dashAttr = stale ? ' stroke-dasharray="4 2"' : "";
  const opacityStyle = stale ? ' style="opacity:0.75;"' : "";
  const label = `Level ${level} ${LEVEL_META[level].name} incident${
    stale ? " (stale)" : ""
  }`;

  if (level === 1) {
    return `<button type="button" class="safehands-marker-btn" data-selected="${selected}" aria-label="${label}"${opacityStyle}>
      <svg viewBox="0 0 44 44" width="44" height="44" style="filter: drop-shadow(0 1px 2px rgba(53,33,63,0.22));">
        <polygon points="22,4 40,38 4,38" fill="#D9A5B3" stroke="#35213F" stroke-width="2.5" stroke-linejoin="round"${dashAttr}></polygon>
        <text x="22" y="31" text-anchor="middle" fill="#35213F" font-family="Plus Jakarta Sans, sans-serif" font-weight="700" font-size="14">1</text>
      </svg>
    </button>`;
  }

  if (level === 2) {
    return `<button type="button" class="safehands-marker-btn" data-selected="${selected}" aria-label="${label}"${opacityStyle}>
      <svg viewBox="0 0 46 46" width="48" height="48" style="filter: drop-shadow(0 2px 4px rgba(53,33,63,0.25));">
        <polygon points="23,3 43,23 23,43 3,23" fill="#653B55" stroke="#FFFAF7" stroke-width="2.5" stroke-linejoin="round"${dashAttr}></polygon>
        <text x="23" y="28" text-anchor="middle" fill="#FFFAF7" font-family="Plus Jakarta Sans, sans-serif" font-weight="700" font-size="15">2</text>
      </svg>
    </button>`;
  }

  const pulseCircle = stale
    ? ""
    : '<circle cx="32" cy="32" r="28" fill="#D9A5B3" class="catastrophe-pulse"></circle>';

  return `<button type="button" class="safehands-marker-btn" data-selected="${selected}" aria-label="${label}"${opacityStyle}>
    <svg viewBox="0 0 64 64" width="64" height="64" style="filter: drop-shadow(0 3px 6px rgba(53,33,63,0.32));">
      ${pulseCircle}
      <polygon points="22,8 42,8 56,22 56,42 42,56 22,56 8,42 8,22" fill="#35213F" stroke="#FFFAF7" stroke-width="2.5" stroke-linejoin="round"${dashAttr}></polygon>
      <text x="32" y="38" text-anchor="middle" fill="#FFFAF7" font-family="Plus Jakarta Sans, sans-serif" font-weight="700" font-size="18">3</text>
    </svg>
  </button>`;
}

export function getMarkerDimensions(level: IncidentLevel): [number, number] {
  if (level === 3) return [64, 64];
  if (level === 2) return [48, 48];
  return [44, 44];
}
