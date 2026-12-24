"use client";

import dynamic from "next/dynamic";
import { SpinnerIcon } from "@/components/Icons";
import type { ActiveIncident } from "@/lib/types";

const IncidentMapCanvas = dynamic(
  () => import("@/components/IncidentMapCanvas"),
  {
    ssr: false,
    loading: () => (
      <div className="absolute inset-0 bg-light-surface flex items-center justify-center">
        <div className="inline-flex items-center gap-2 px-4 py-2.5 rounded-xl bg-light-surface-container-lowest border border-light-outline-variant text-light-primary shadow-sm">
          <SpinnerIcon className="w-4 h-4" />
          <span className="font-body text-body-md">Loading map...</span>
        </div>
      </div>
    ),
  }
);

interface IncidentMapProps {
  incidents: ActiveIncident[];
  incidentsReady: boolean;
  selectedIncidentId: string | null;
  nowMs: number;
  onSelectIncident: (incidentId: string) => void;
  onDismissDialog: () => void;
}

export function IncidentMap(props: IncidentMapProps) {
  return <IncidentMapCanvas {...props} />;
}
