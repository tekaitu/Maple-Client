import { useState, type ReactNode } from "react";
import type { Actor } from "../cosmetics/scene";
import { Icon, type IconName } from "./Icon";
import { PlayerStage } from "./PlayerStage";

/**
 * Something to wear, drawn the way it is worn. Animated ones play only while pointed at or picked,
 * so that a full closet costs no more than a still one.
 */
export function PickCard({ name, note, badge, picked, load, turn, frame = "content", instead, onPick, children, label }: {
  name: string;
  note?: string;
  /** Shown over the picture, for what is worn now. */
  badge?: string | null;
  picked: boolean;
  /** Left out where there is nothing to draw. */
  load?: () => Promise<readonly Actor[]>;
  turn?: number;
  frame?: "player" | "content";
  /** What to show where there is nothing to draw, or where drawing failed. */
  instead: { icon: IconName; text?: string };
  onPick: () => void;
  /** What can be done with it right here. */
  children?: ReactNode;
  /** What the card is called for screen readers, when the name alone does not say it. */
  label?: string;
}) {
  const [pointed, setPointed] = useState(false);
  const nothing = (
    <span className="pick-nothing">
      <Icon name={instead.icon} size={32} />
      {instead.text && <small>{instead.text}</small>}
    </span>
  );
  return (
    <li className={`pick ${picked ? "is-picked" : ""}`} onPointerEnter={() => setPointed(true)} onPointerLeave={() => setPointed(false)}>
      <button type="button" className="pick-main" aria-pressed={picked} aria-label={label ?? name} onClick={onPick} onFocus={() => setPointed(true)} onBlur={() => setPointed(false)}>
        <span className="pick-art">
          {load ? (
            <PlayerStage load={load} label="" turn={turn} frame={frame} plays={pointed || picked}>
              {(state) => (state === "failed" ? nothing : null)}
            </PlayerStage>
          ) : (
            nothing
          )}
          {badge && <span className="pick-badge">{badge}</span>}
        </span>
        <span className="pick-name">
          <strong>{name}</strong>
          {note && <small>{note}</small>}
        </span>
      </button>
      {children && <div className="pick-tools">{children}</div>}
    </li>
  );
}
