import { createElement, memo, type CSSProperties } from "react";
import { COLUMNS, LARGE_ICONS, SMALL_ICONS } from "../assets/icons/sheet";
import "../styles/icons.css";

type Small = (typeof SMALL_ICONS)[number];
type Large = (typeof LARGE_ICONS)[number];
/** `duo:` picks the large drawing with two colours, where an icon has both. */
export type IconName = Small | `duo:${Large}`;
export type IconSize = 16 | 20 | 24 | 32;

const places = new Map<string, number>(SMALL_ICONS.map((name, i) => [name, i]));
LARGE_ICONS.forEach((name, i) => places.set(`duo:${name}`, SMALL_ICONS.length + 2 * i));

const style = (index: number, prefix: string) => ({ [`--${prefix}x`]: index % COLUMNS, [`--${prefix}y`]: Math.floor(index / COLUMNS) });

/**
 * One of Maple's own icons, the same the game shows. They are pictures drawn for exactly this size
 * at every Windows scale (`fabric-mod/tools/README.md` says how to add one). An icon takes the
 * colour of the text around it, and the details of a `duo:` icon take the accent colour.
 */
export const Icon = memo(function Icon({ name, size = 20, className = "" }: { name: IconName; size?: IconSize; className?: string }) {
  const at = places.get(name) ?? 0;
  const duo = name.startsWith("duo:");
  const from = { ...style(at, "a"), ...(duo ? style(at + 1, "b") : null) } as CSSProperties;
  // An element of its own, so that a rule for the text inside a button never reaches the icon.
  return createElement("maple-icon", { "aria-hidden": true, class: `icon icon-${size}${duo ? " icon-duo" : ""} ${className}`.trim(), style: from });
});
