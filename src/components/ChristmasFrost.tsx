import { CORNER_FROST_PIXELS, CORNER_FROST_SIZE, FROST_TEXEL_SIZE, type FrostPixel } from "../core/frostPixels";
import { useSeasonalExperience } from "../core/seasonal";

/**
 * Legacy constant kept for backwards compatibility; runtime visibility is now
 * controlled by the user's seasonal experience preference in `src/core/seasonal.ts`.
 */
export const SEASONAL_CHRISTMAS_FROST = true;

function FrostPixelRects({ pixels }: { pixels: readonly FrostPixel[] }) {
  return (
    <>
      {pixels.map((px) => (
        <rect
          key={`${px.x}-${px.y}`}
          x={px.x * FROST_TEXEL_SIZE}
          y={px.y * FROST_TEXEL_SIZE}
          width={FROST_TEXEL_SIZE}
          height={FROST_TEXEL_SIZE}
          className={`christmas-frost-px christmas-frost-px--t${px.tone}${px.sparkle ? " christmas-frost-sparkle" : ""}`}
        />
      ))}
    </>
  );
}

function CornerFrostSvg() {
  const size = CORNER_FROST_SIZE * FROST_TEXEL_SIZE;
  return (
    <svg
      className="christmas-frost-corner christmas-frost-corner--br"
      viewBox={`0 0 ${size} ${size}`}
      shapeRendering="crispEdges"
      fill="none"
      aria-hidden="true"
    >
      <FrostPixelRects pixels={CORNER_FROST_PIXELS} />
    </svg>
  );
}

export function ChristmasFrost() {
  const { activeSeason } = useSeasonalExperience();

  if (activeSeason === "none") return null;

  if (activeSeason === "halloween") {
    return <div className="seasonal-overlay seasonal-overlay--halloween" aria-hidden="true" />;
  }

  if (activeSeason === "summer") {
    return <div className="seasonal-overlay seasonal-overlay--summer" aria-hidden="true" />;
  }

  // Only in the corner where nothing else is: along the edges it lay over the menu, the logo and the window buttons.
  return (
    <div className="christmas-frost" aria-hidden="true">
      <CornerFrostSvg />
    </div>
  );
}
