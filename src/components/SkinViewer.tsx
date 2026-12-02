import type { ReactNode } from "react";
import type { SkinModel } from "../api/types";
import { SkinFigure } from "./SkinModel";

/**
 * The Minecraft character viewer: a clean 3D stage with drag-to-rotate and
 * click-to-animate interaction, without extra camera or zoom toolbars.
 */
export function SkinViewer({
  skin,
  model,
  legacy = false,
  cape = null,
  label,
  playerTag,
  initialScale = 10,
  animateToken = 0,
  autoRotateDefault = false,
  onFigureClick,
  stageActions,
  className = "",
}: {
  skin: string;
  model: SkinModel;
  legacy?: boolean;
  cape?: string | null;
  /** Read out by screen readers: who this is and what they are wearing. */
  label: string;
  /** Optional username pill displayed above the 3D model for a signed-in account. */
  playerTag?: string | null;
  initialScale?: number;
  /** Increment to trigger the click/sync animation on the 3D character. */
  animateToken?: number;
  autoRotateDefault?: boolean;
  onFigureClick?: () => void;
  stageActions?: ReactNode;
  className?: string;
}) {
  return (
    <div className={`skin-viewer ${className}`.trim()}>
      <div className="skin-viewer-stage">
        {playerTag && <span className="skin-viewer-nametag">{playerTag}</span>}
        <SkinFigure
          skin={skin}
          model={model}
          view={autoRotateDefault ? "spin" : "front"}
          scale={initialScale}
          legacy={legacy}
          draggable
          cape={cape}
          autoRotate={autoRotateDefault}
          animateToken={animateToken}
          onClick={onFigureClick}
          label={label}
        />
        <span className="skin-viewer-floor" aria-hidden="true" />
      </div>

      {stageActions && <div className="skin-viewer-stage-actions">{stageActions}</div>}

      <p className="skin-viewer-hint small">Drag to rotate · click character to animate</p>
    </div>
  );
}
