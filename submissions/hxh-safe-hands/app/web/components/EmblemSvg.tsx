import type { IncidentLevel } from "@/lib/types";

interface EmblemSvgProps {
  level: IncidentLevel;
  sizeClass?: string;
  inverted?: boolean;
}

export function EmblemSvg({
  level,
  sizeClass = "w-6 h-6",
  inverted = false,
}: EmblemSvgProps) {
  if (level === 1) {
    return (
      <svg
        viewBox="0 0 28 28"
        className={`${sizeClass} shrink-0`}
        aria-hidden="true"
      >
        <polygon
          points="14,3 25,24 3,24"
          fill={inverted ? "#FFFAF7" : "#D9A5B3"}
          stroke="#35213F"
          strokeWidth={2}
          strokeLinejoin="round"
        />
        <text
          x="14"
          y="20"
          textAnchor="middle"
          fill="#35213F"
          fontFamily="var(--font-plus-jakarta-sans), Plus Jakarta Sans, sans-serif"
          fontWeight={700}
          fontSize="10"
        >
          1
        </text>
      </svg>
    );
  }

  if (level === 2) {
    return (
      <svg
        viewBox="0 0 28 28"
        className={`${sizeClass} shrink-0`}
        aria-hidden="true"
      >
        <polygon
          points="14,2 26,14 14,26 2,14"
          fill={inverted ? "#D9A5B3" : "#653B55"}
          stroke={inverted ? "#653B55" : "#FFFAF7"}
          strokeWidth={1.5}
          strokeLinejoin="round"
        />
        <text
          x="14"
          y="18"
          textAnchor="middle"
          fill={inverted ? "#35213F" : "#FFFAF7"}
          fontFamily="var(--font-plus-jakarta-sans), Plus Jakarta Sans, sans-serif"
          fontWeight={700}
          fontSize="10"
        >
          2
        </text>
      </svg>
    );
  }

  return (
    <svg
      viewBox="0 0 28 28"
      className={`${sizeClass} shrink-0`}
      aria-hidden="true"
    >
      <polygon
        points="9,3 19,3 25,9 25,19 19,25 9,25 3,19 3,9"
        fill={inverted ? "#D9A5B3" : "#35213F"}
        stroke={inverted ? "#35213F" : "#FFFAF7"}
        strokeWidth={1.5}
        strokeLinejoin="round"
      />
      <text
        x="14"
        y="18"
        textAnchor="middle"
        fill={inverted ? "#35213F" : "#FFFAF7"}
        fontFamily="var(--font-plus-jakarta-sans), Plus Jakarta Sans, sans-serif"
        fontWeight={700}
        fontSize="10"
      >
        3
      </text>
    </svg>
  );
}
