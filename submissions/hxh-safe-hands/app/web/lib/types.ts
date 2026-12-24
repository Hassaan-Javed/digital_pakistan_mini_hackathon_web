export type IncidentLevel = 1 | 2 | 3;

export interface ActiveIncident {
  id: string;
  level: IncidentLevel;
  status: "active" | "resolved";
  statusMessage: string;
  statusMessageUpdatedAtMs: number | null;
  latitude: number;
  longitude: number;
  accuracyM: number | null;
  createdAtMs: number | null;
  updatedAtMs: number | null;
}

export interface ResponderProfile {
  uid: string;
  email: string | null;
  name?: string;
  organisation?: string;
}

export interface ApiErrorBody {
  error: string;
  message: string;
}
