import { EmblemSvg } from "@/components/EmblemSvg";
import { LEVEL_META } from "@/lib/incidentUtils";
import type { IncidentLevel } from "@/lib/types";

interface LegendProps {
  counts: Record<IncidentLevel, number>;
}

const LEVELS: IncidentLevel[] = [1, 2, 3];

export function Legend({ counts }: LegendProps) {
  const total = counts[1] + counts[2] + counts[3];

  return (
    <aside
      aria-label="Incident severity legend"
      className="fixed bottom-12 sm:bottom-5 left-4 sm:left-6 z-[500] w-52 sm:w-64 rounded-xl bg-light-surface-container-lowest border border-light-outline-variant p-3.5 sm:p-4 shadow-sm flex flex-col gap-3"
    >
      <div className="flex items-center justify-between gap-2">
        <h2 className="font-headline text-label-lg text-light-on-surface">
          Incident Legend
        </h2>
        <span className="font-mono text-mono-sm text-light-on-surface-variant tabular-nums">
          {total} total
        </span>
      </div>

      <ul className="flex flex-col gap-2.5">
        {LEVELS.map((level) => {
          const meta = LEVEL_META[level];
          return (
            <li
              key={level}
              className="flex items-center justify-between gap-2"
            >
              <div className="flex items-center gap-2.5">
                <EmblemSvg level={level} />
                <span className="font-body text-body-md text-light-on-surface">
                  {meta.name}
                </span>
              </div>
              <span
                className={`px-2 py-0.5 rounded-full font-mono text-mono-sm tabular-nums ${meta.countPillClasses}`}
              >
                {counts[level]}
              </span>
            </li>
          );
        })}
      </ul>
    </aside>
  );
}
