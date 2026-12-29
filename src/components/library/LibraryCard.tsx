import { memo, useState } from "react";
import { libraryPicture, timeAgo } from "../../core/library";
import { formatDownloads } from "../../core/mods";
import { CheckIcon, ClockIcon, DownloadIcon, StarIcon, UpdateIcon, WarningIcon } from "../Icons";

export type CardState =
  | { kind: "available" }
  | { kind: "working" }
  | { kind: "installed"; version?: string | null; off?: boolean }
  | { kind: "update"; to: string }
  | { kind: "blocked"; reason: string };

export interface CardItem {
  id: string;
  title: string;
  author: string;
  description: string;
  iconUrl: string | null;
  downloads: number;
  followers?: number;
  updated?: string | null;
}

/** A project's icon, or its first letter when there is none or it cannot be loaded. */
export function ProjectIcon({ title, url, size = 48 }: { title: string; url: string | null; size?: number }) {
  const [broken, setBroken] = useState<string | null>(null);
  return (
    <span className="ml-icon" style={{ width: size, height: size }} aria-hidden="true">
      {url && broken !== url ? (
        <img
          src={libraryPicture(url, size * 2)}
          alt=""
          loading="lazy"
          decoding="async"
          width={size}
          height={size}
          referrerPolicy="no-referrer"
          onError={() => setBroken(url)}
        />
      ) : (
        title.slice(0, 1).toUpperCase()
      )}
    </span>
  );
}

/**
 * One project in the library. The whole card opens its details; the square button does the one
 * thing that makes sense now: install, update, or show that it is already there.
 */
export const LibraryCard = memo(function LibraryCard<T extends CardItem>({
  item,
  state,
  message,
  badge,
  onOpen,
  onAct,
}: {
  item: T;
  state: CardState;
  message?: { tone: "bad" | "warn"; text: string } | null;
  badge?: string | null;
  onOpen: (item: T) => void;
  onAct: (item: T) => void;
}) {
  const label =
    state.kind === "available"
      ? `Install ${item.title}`
      : state.kind === "working"
        ? `Installing ${item.title}`
        : state.kind === "update"
          ? `Update ${item.title}`
          : state.kind === "installed"
            ? `${item.title} is installed`
            : `Install ${item.title}`;
  const hint =
    state.kind === "blocked"
      ? state.reason
      : state.kind === "update"
        ? `Update to ${state.to}`
        : state.kind === "installed"
          ? `Installed${state.version ? ` · ${state.version}` : ""}${state.off ? " · switched off" : ""}`
          : label;
  const updated = timeAgo(item.updated);
  return (
    <li className={`ml-card is-${state.kind}`}>
      <div className="ml-card__head">
        <ProjectIcon title={item.title} url={item.iconUrl} />
        <div className="ml-card__name">
          <h3>
            <button type="button" className="ml-card__open" aria-haspopup="dialog" title={item.title} onClick={() => onOpen(item)}>
              {item.title}
            </button>
          </h3>
          <p>{item.author ? `by ${item.author}` : "\u00a0"}</p>
        </div>
        <button
          type="button"
          className="ml-act"
          aria-label={label}
          title={hint}
          disabled={state.kind === "blocked" || state.kind === "working"}
          onClick={() => (state.kind === "installed" ? onOpen(item) : onAct(item))}
        >
          {state.kind === "installed" ? (
            <CheckIcon />
          ) : state.kind === "update" ? (
            <UpdateIcon />
          ) : state.kind === "working" ? (
            <span className="ml-spin" aria-hidden="true" />
          ) : (
            <DownloadIcon />
          )}
        </button>
      </div>
      <p className="ml-card__text">{item.description}</p>
      {message && (
        <p className={`ml-card__message is-${message.tone}`} role={message.tone === "bad" ? "alert" : "status"}>
          <WarningIcon /> <span>{message.text}</span>
        </p>
      )}
      <p className="ml-card__foot">
        <span title={`${item.downloads.toLocaleString("en")} downloads`}>
          <DownloadIcon />
          <span>{formatDownloads(item.downloads)}</span>
          <span className="visually-hidden"> downloads</span>
        </span>
        {item.followers !== undefined && (
          <span title={`${item.followers.toLocaleString("en")} followers`}>
            <StarIcon />
            <span>{formatDownloads(item.followers)}</span>
            <span className="visually-hidden"> followers</span>
          </span>
        )}
        {updated && (
          <span className="ml-card__time" title={`Updated ${updated}`}>
            <ClockIcon />
            <span>{updated}</span>
          </span>
        )}
        {badge && <span className="ml-card__badge">{badge}</span>}
        {state.kind === "installed" && <span className="ml-card__state">{state.off ? "Off" : "Installed"}</span>}
        {state.kind === "update" && <span className="ml-card__state is-update">Update</span>}
      </p>
    </li>
  );
}) as <T extends CardItem>(props: {
  item: T;
  state: CardState;
  message?: { tone: "bad" | "warn"; text: string } | null;
  badge?: string | null;
  onOpen: (item: T) => void;
  onAct: (item: T) => void;
}) => JSX.Element;

/** Cards of the right size while the first answer is on its way, so nothing jumps. */
export function CardPlaceholders({ label, count = 9 }: { label: string; count?: number }) {
  return (
    <ul className="ml-grid is-waiting" role="status" aria-label={label}>
      {Array.from({ length: count }, (_, i) => (
        <li key={i} className="ml-card" aria-hidden="true">
          <div className="ml-card__head">
            <span className="ml-icon" style={{ width: 48, height: 48 }} />
            <div className="ml-card__name">
              <i />
              <i />
            </div>
          </div>
          <i />
          <i />
        </li>
      ))}
    </ul>
  );
}
