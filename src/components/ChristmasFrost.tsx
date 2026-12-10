/**
 * Temporary seasonal Christmas window-edge frost overlay.
 * Toggle `SEASONAL_CHRISTMAS_FROST` to `false` after the holidays to disable cleanly.
 */
export const SEASONAL_CHRISTMAS_FROST = true;

function CornerFrostSvg({ corner }: { corner: "tl" | "tr" | "bl" | "br" }) {
  return (
    <svg
      className={`christmas-frost-corner christmas-frost-corner--${corner}`}
      viewBox="0 0 120 120"
      fill="none"
      aria-hidden="true"
    >
      <defs>
        <radialGradient id={`frost-glow-${corner}`} cx="0%" cy="0%" r="100%">
          <stop offset="0%" stopColor="currentColor" stopOpacity="0.22" />
          <stop offset="48%" stopColor="currentColor" stopOpacity="0.07" />
          <stop offset="100%" stopColor="currentColor" stopOpacity="0" />
        </radialGradient>
      </defs>
      <path d="M0 0 H112 C74 14 14 74 0 112 Z" fill={`url(#frost-glow-${corner})`} />
      <g stroke="currentColor" strokeLinecap="round" strokeLinejoin="round" opacity="0.52">
        <path d="M4 4 L48 48" strokeWidth="1.25" />
        <path d="M14 14 L30 9 M14 14 L9 30" strokeWidth="1" />
        <path d="M26 26 L44 20 M26 26 L20 44" strokeWidth="0.95" />
        <path d="M38 38 L52 34 M38 38 L34 52" strokeWidth="0.8" />
        <path d="M6 22 C18 20 28 16 42 7" strokeWidth="0.95" opacity="0.7" />
        <path d="M22 6 C20 18 16 28 7 42" strokeWidth="0.95" opacity="0.7" />
        <path d="M60 4 L72 14 M84 3 L92 10" strokeWidth="0.85" opacity="0.55" />
        <path d="M4 60 L14 72 M3 84 L10 92" strokeWidth="0.85" opacity="0.55" />
      </g>
      <g className="christmas-frost-sparkle" stroke="currentColor" strokeLinecap="round" strokeWidth="1" opacity="0.65">
        <path d="M22 10 V16 M19 13 H25" />
        <path d="M12 35 V40 M9.5 37.5 H14.5" />
        <path d="M54 12 V16 M52 14 H56" />
      </g>
    </svg>
  );
}

export function ChristmasFrost() {
  if (!SEASONAL_CHRISTMAS_FROST) return null;
  return (
    <div className="christmas-frost" aria-hidden="true">
      <div className="christmas-frost-edge" />
      <CornerFrostSvg corner="tl" />
      <CornerFrostSvg corner="tr" />
      <CornerFrostSvg corner="bl" />
      <CornerFrostSvg corner="br" />
    </div>
  );
}
