"use client";

import "leaflet/dist/leaflet.css";
import { useEffect, useRef } from "react";
import L from "leaflet";
import {
  getMarkerDimensions,
  getMarkerSvgMarkup,
  isIncidentStale,
  LEVEL_META,
  PAKISTAN_CENTER,
  PAKISTAN_DEFAULT_ZOOM,
} from "@/lib/incidentUtils";
import type { ActiveIncident, IncidentLevel } from "@/lib/types";

interface MarkerMeta {
  lat: number;
  lng: number;
  level: IncidentLevel;
  stale: boolean;
  selected: boolean;
  zIndexOffset: number;
}

interface IncidentMapCanvasProps {
  incidents: ActiveIncident[];
  incidentsReady: boolean;
  selectedIncidentId: string | null;
  nowMs: number;
  onSelectIncident: (incidentId: string) => void;
  onDismissDialog: () => void;
}

export default function IncidentMapCanvas({
  incidents,
  incidentsReady,
  selectedIncidentId,
  nowMs,
  onSelectIncident,
  onDismissDialog,
}: IncidentMapCanvasProps) {
  const containerRef = useRef<HTMLDivElement | null>(null);
  const mapRef = useRef<L.Map | null>(null);
  const markersRef = useRef<Map<string, L.Marker>>(new Map());
  const markerMetaRef = useRef<Map<string, MarkerMeta>>(new Map());
  const hasFittedInitialBoundsRef = useRef(false);
  const onSelectRef = useRef(onSelectIncident);
  const onDismissRef = useRef(onDismissDialog);

  useEffect(() => {
    onSelectRef.current = onSelectIncident;
  }, [onSelectIncident]);

  useEffect(() => {
    onDismissRef.current = onDismissDialog;
  }, [onDismissDialog]);

  // Initialize Leaflet map once
  useEffect(() => {
    const el = containerRef.current;
    if (!el || mapRef.current) return;

    const map = L.map(el, {
      center: PAKISTAN_CENTER,
      zoom: PAKISTAN_DEFAULT_ZOOM,
      zoomControl: false,
      attributionControl: true,
    });

    L.tileLayer("https://{s}.tile.openstreetmap.org/{z}/{x}/{y}.png", {
      attribution:
        '&copy; <a href="https://www.openstreetmap.org/copyright" target="_blank" rel="noreferrer">OpenStreetMap</a> contributors',
      maxZoom: 19,
    }).addTo(map);

    L.control.zoom({ position: "bottomright" }).addTo(map);

    map.on("click", () => {
      onDismissRef.current();
    });

    mapRef.current = map;
    const markersMap = markersRef.current;
    const markerMetaMap = markerMetaRef.current;

    const resizeTimer = window.setTimeout(() => {
      map.invalidateSize();
    }, 150);

    return () => {
      window.clearTimeout(resizeTimer);
      markersMap.clear();
      markerMetaMap.clear();
      map.remove();
      mapRef.current = null;
      hasFittedInitialBoundsRef.current = false;
    };
  }, []);

  // Sync markers and fit initial bounds
  useEffect(() => {
    const map = mapRef.current;
    if (!map) return;

    const markers = markersRef.current;
    const markerMeta = markerMetaRef.current;
    const activeIds = new Set<string>();

    for (const incident of incidents) {
      activeIds.add(incident.id);
      const stale = isIncidentStale(incident.updatedAtMs, nowMs);
      const selected = incident.id === selectedIncidentId;
      const zIndexOffset =
        LEVEL_META[incident.level].zIndexOffset + (selected ? 1000 : 0);

      const existing = markers.get(incident.id);
      if (existing) {
        const prev = markerMeta.get(incident.id);
        if (!prev || prev.lat !== incident.latitude || prev.lng !== incident.longitude) {
          existing.setLatLng([incident.latitude, incident.longitude]);
        }
        if (
          !prev ||
          prev.level !== incident.level ||
          prev.stale !== stale ||
          prev.selected !== selected
        ) {
          const [width, height] = getMarkerDimensions(incident.level);
          const icon = L.divIcon({
            className: "safehands-marker",
            html: getMarkerSvgMarkup(incident.level, stale, selected),
            iconSize: [width, height],
            iconAnchor: [width / 2, height / 2],
          });
          existing.setIcon(icon);
        }
        if (!prev || prev.zIndexOffset !== zIndexOffset) {
          existing.setZIndexOffset(zIndexOffset);
        }
      } else {
        const [width, height] = getMarkerDimensions(incident.level);
        const icon = L.divIcon({
          className: "safehands-marker",
          html: getMarkerSvgMarkup(incident.level, stale, selected),
          iconSize: [width, height],
          iconAnchor: [width / 2, height / 2],
        });

        const marker = L.marker([incident.latitude, incident.longitude], {
          icon,
          zIndexOffset,
          keyboard: false,
        }).addTo(map);

        marker.on("click", (event) => {
          L.DomEvent.stopPropagation(event);
          onSelectRef.current(incident.id);
        });

        markers.set(incident.id, marker);
      }

      markerMeta.set(incident.id, {
        lat: incident.latitude,
        lng: incident.longitude,
        level: incident.level,
        stale,
        selected,
        zIndexOffset,
      });
    }

    for (const [id, marker] of markers.entries()) {
      if (!activeIds.has(id)) {
        marker.remove();
        markers.delete(id);
        markerMeta.delete(id);
      }
    }

    if (incidentsReady && !hasFittedInitialBoundsRef.current) {
      hasFittedInitialBoundsRef.current = true;
      if (incidents.length === 1) {
        const single = incidents[0];
        map.setView([single.latitude, single.longitude], 14, {
          animate: false,
        });
      } else if (incidents.length > 1) {
        const bounds = L.latLngBounds(
          incidents.map(
            (inc) => [inc.latitude, inc.longitude] as [number, number]
          )
        );
        map.fitBounds(bounds, {
          padding: [80, 80],
          maxZoom: 15,
          animate: false,
        });
      } else {
        map.setView(PAKISTAN_CENTER, PAKISTAN_DEFAULT_ZOOM, { animate: false });
      }
    }
  }, [incidents, incidentsReady, selectedIncidentId, nowMs]);

  return (
    <div
      ref={containerRef}
      aria-label="Live responder incident map"
      className="safehands-map absolute inset-0 w-full h-full z-0"
    />
  );
}
