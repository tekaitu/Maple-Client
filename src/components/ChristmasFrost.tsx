import {
  CORNER_FROST_PIXELS,
  CORNER_FROST_SIZE,
  EDGE_FROST_COLS,
  EDGE_FROST_PIXELS,
  EDGE_FROST_ROWS,
  FROST_TEXEL_SIZE,
  SIDE_FROST_COLS,
  SIDE_FROST_PIXELS,
  SIDE_FROST_ROWS,
  type FrostPixel,
} from "../core/frostPixels";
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

function SideFrostStrip({ side }: { side: "left" | "right" | "top" | "bottom" }) {
  const vertical = side === "left" || side === "right";
  const tileW = (vertical ? SIDE_FROST_COLS : EDGE_FROST_COLS) * FROST_TEXEL_SIZE;
  const tileH = (vertical ? SIDE_FROST_ROWS : EDGE_FROST_ROWS) * FROST_TEXEL_SIZE;
  const patternId = `mc-frost-tile-${side}`;
  const pixels = vertical ? SIDE_FROST_PIXELS : EDGE_FROST_PIXELS;

  return (
    <svg
      className={`christmas-frost-strip christmas-frost-strip--${side}`}
      shapeRendering="crispEdges"
      aria-hidden="true"
    >
      <defs>
        <pattern id={patternId} width={tileW} height={tileH} patternUnits="userSpaceOnUse">
          <FrostPixelRects pixels={pixels} />
        </pattern>
      </defs>
      <rect width="100%" height="100%" fill={`url(#${patternId})`} />
    </svg>
  );
}

function CornerFrostSvg({ corner }: { corner: "tl" | "tr" | "bl" | "br" }) {
  const size = CORNER_FROST_SIZE * FROST_TEXEL_SIZE;
  return (
    <svg
      className={`christmas-frost-corner christmas-frost-corner--${corner}`}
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

  return (
    <div className="christmas-frost" aria-hidden="true">
      <div className="christmas-frost-edge">
        <SideFrostStrip side="left" />
        <SideFrostStrip side="right" />
        <SideFrostStrip side="top" />
        <SideFrostStrip side="bottom" />
      </div>
      <CornerFrostSvg corner="tl" />
      <CornerFrostSvg corner="tr" />
      <CornerFrostSvg corner="bl" />
      <CornerFrostSvg corner="br" />
    </div>
  );
}
