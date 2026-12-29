import { useEffect, useMemo, useState, type CSSProperties } from "react";
import type { ServerIdentity } from "../api/types";
import { api } from "../api/client";
import { formatAgo } from "../core/recent";
import {
  MAX_RECENT_SERVERS,
  cleanServerMotd,
  formatCount,
  parseMinecraftMotd,
  preserveColoredServerMotd,
  normalizeServerAddress,
  readRecentServers,
  readPinnedRecentServers,
  removeRecentServer,
  setRecentServerPinned,
  subscribeRecentServers,
  updateRecentServerMetadata,
  type RecentServerEntry,
} from "../core/servers";
import type { AppData } from "../hooks/useAppData";
import { useServerJoin } from "../hooks/useServerJoin";
import { useServerStatus } from "../hooks/useServerStatus";
import { PlayArrowIcon, RefreshArrowIcon, ServerIcon, StarIcon, TrashIcon } from "./Icons";
import { FrontIcon } from "./FrontPrimitives";
import { ContextMenu } from "./ContextMenu";

function RecentServerItem({
  entry,
  data,
  onOpenAccount,
  onRemove,
  pinned,
  onTogglePin,
  nameTaken,
}: {
  entry: RecentServerEntry;
  data: AppData;
  onOpenAccount: () => void;
  onRemove: () => void;
  pinned: boolean;
  onTogglePin: () => boolean;
  /** Another tile has the same server name, so this one shows its address. */
  nameTaken: boolean;
}) {
  const { join, joining: joiningAddress } = useServerJoin(data, onOpenAccount);
  const joining = joiningAddress === entry.address;
  const { state, refresh } = useServerStatus(entry.address);
  const [identity, setIdentity] = useState<ServerIdentity | null>(null);
  const [failedImages, setFailedImages] = useState<string[]>([]);
  const [notice, setNotice] = useState<string | null>(null);
  const [actionsMenu, setActionsMenu] = useState<{ x: number; y: number } | null>(null);

  useEffect(() => {
    setFailedImages([]);
    setNotice(null);
    let cancelled = false;
    setIdentity(null);
    if (typeof api.resolveServerIdentity === "function") {
      void api
        .resolveServerIdentity(entry.address)
        .then((res) => {
          if (!cancelled && res) setIdentity(res);
        })
        .catch(() => {
          /* live status still covers icon and MOTD */
        });
    }
    return () => {
      cancelled = true;
    };
  }, [entry.address]);

  const status = state.phase === "ready" ? state.status : null;

  const imageCandidates = useMemo(() => {
    const raw = [identity?.iconUrl, status?.icon, identity?.faviconDataUrl, entry.icon];
    const seen = new Set<string>();
    const valid: string[] = [];
    for (const item of raw) {
      if (typeof item !== "string") continue;
      const trimmed = item.trim();
      if (!trimmed || seen.has(trimmed)) continue;
      seen.add(trimmed);
      valid.push(trimmed);
    }
    return valid;
  }, [identity?.iconUrl, status?.icon, identity?.faviconDataUrl, entry.icon]);

  const activeImage = imageCandidates.find((src) => !failedImages.includes(src)) ?? null;
  const resolvedName = identity?.serverName?.trim() || entry.serverName?.trim() || null;
  const displayName = (!nameTaken && resolvedName) || entry.address;
  const motdText =
    cleanServerMotd(status?.motdFormatted ?? status?.motd) ??
    cleanServerMotd(identity?.motdFormatted ?? identity?.motd) ??
    cleanServerMotd(entry.motdFormatted ?? entry.motd) ??
    null;
  const formattedMotd =
    preserveColoredServerMotd(status?.motdFormatted ?? status?.motd) ??
    preserveColoredServerMotd(identity?.motdFormatted ?? identity?.motd) ??
    preserveColoredServerMotd(entry.motdFormatted ?? entry.motd) ??
    motdText;
  const motdSegments = useMemo(() => (formattedMotd ? parseMinecraftMotd(formattedMotd) : []), [formattedMotd]);

  useEffect(() => {
    const bestIcon = status?.icon ?? identity?.iconUrl ?? identity?.faviconDataUrl ?? null;
    const bestFormatted =
      preserveColoredServerMotd(status?.motdFormatted ?? status?.motd) ??
      preserveColoredServerMotd(identity?.motdFormatted ?? identity?.motd) ??
      null;
    if (!resolvedName && !motdText && !bestFormatted && !bestIcon) return;
    updateRecentServerMetadata(entry.address, {
      serverName: resolvedName,
      motd: motdText,
      motdFormatted: bestFormatted,
      icon: bestIcon,
    });
  }, [
    entry.address,
    resolvedName,
    motdText,
    status?.motd,
    status?.motdFormatted,
    identity?.motd,
    identity?.motdFormatted,
    status?.icon,
    identity?.iconUrl,
    identity?.faviconDataUrl,
  ]);

  const isOnline = status ? status.online : Boolean(identity?.online);
  const playersOnline = status?.playersOnline ?? identity?.playersOnline ?? null;
  const playersMax = status?.playersMax ?? identity?.playersMax ?? null;
  const dotClass =
    status || identity?.online
      ? isOnline
        ? "online"
        : "offline"
      : state.phase === "loading"
        ? "busy"
        : "unknown";

  const statusText = isOnline
    ? playersOnline !== null
      ? `${formatCount(playersOnline)} online`
      : "Online"
    : state.phase === "loading"
      ? "Checking…"
      : status
        ? "Offline"
        : "Status unavailable";

  const stamp = entry.lastLeftAt ?? entry.lastJoinedAt;
  const metaParts = [
    stamp > 0 ? `Played ${formatAgo(stamp)}` : null,
    entry.instanceName,
    entry.minecraft ? `MC ${entry.minecraft}` : null,
    playersOnline !== null && playersMax !== null ? `${formatCount(playersOnline)} / ${formatCount(playersMax)} players` : null,
    status?.latencyMs !== null && status?.latencyMs !== undefined ? `${status.latencyMs} ms` : null,
  ].filter(Boolean);

  const motdLine = motdSegments.map((seg, idx) => (
                <span
                  key={idx}
                  className="recent-server-motd-seg"
                  data-colored={seg.color ? "true" : undefined}
                  style={
                    {
                      ...(seg.color ? { "--mc-color": seg.color } : {}),
                      ...(seg.bold ? { fontWeight: 700 } : {}),
                      ...(seg.italic ? { fontStyle: "italic" } : {}),
                      ...(seg.underline || seg.strikethrough
                        ? {
                            textDecoration: [
                              seg.underline ? "underline" : "",
                              seg.strikethrough ? "line-through" : "",
                            ]
                              .filter(Boolean)
                              .join(" "),
                          }
                        : {}),
                    } as CSSProperties
                  }
                >
                  {seg.text}
                </span>
              ));
  const togglePin = () => setNotice(onTogglePin() ? null : "You can pin up to two servers. Unpin one first.");
  const menu = actionsMenu && (
        <ContextMenu
          x={actionsMenu.x}
          y={actionsMenu.y}
          title={displayName}
          onClose={() => setActionsMenu(null)}
          items={[
            { label: "Refresh server status", icon: <RefreshArrowIcon />, onSelect: () => void refresh(true) },
            { label: "Remove from recent servers", icon: <TrashIcon />, tone: "danger", onSelect: onRemove },
          ]}
        />
      );
  const handleJoin = () => setNotice(join(entry.address));

  return (
    <li className="mh-server">
      <button
        type="button"
        className="mh-server__main"
        aria-label={`Join recent server ${entry.address}`}
        aria-busy={joining || undefined}
        title={[entry.address, metaParts.join(" · ")].filter(Boolean).join("\n")}
        onClick={handleJoin}
      >
        <span className="mh-server__icon">
          {activeImage ? (
            <img
              src={activeImage}
              alt={`${displayName} server icon`}
              width={40}
              height={40}
              onError={() => setFailedImages((prev) => (prev.includes(activeImage) ? prev : [...prev, activeImage]))}
            />
          ) : (
            <ServerIcon />
          )}
          <span className={`mh-server__dot is-${dotClass}`} aria-hidden="true" />
          <span className="mh-server__play" aria-hidden="true">
            {joining ? <span className="ui-btn-spinner" /> : <PlayArrowIcon />}
          </span>
        </span>
        <span className="mh-server__copy">
          <strong>{displayName}</strong>
          <span className="mh-server__status">{statusText}</span>
        </span>
        {motdSegments.length > 0 && <span className="mh-server__motd">{motdLine}</span>}
      </button>
      <span className="mh-server__tools">
        <button
          type="button"
          className={pinned ? "is-pinned" : ""}
          aria-label={`${pinned ? "Unpin" : "Pin"} ${displayName}`}
          aria-pressed={pinned}
          title={pinned ? "Unpin server" : "Pin server to the front"}
          onClick={togglePin}
        >
          <StarIcon filled={pinned} />
        </button>
        <button
          type="button"
          aria-label={`More actions for ${displayName}`}
          aria-haspopup="menu"
          aria-expanded={actionsMenu !== null}
          onClick={(event) => {
            const rect = event.currentTarget.getBoundingClientRect();
            setActionsMenu({ x: rect.right, y: rect.bottom });
          }}
        >
          <FrontIcon name="more" size={15} />
        </button>
      </span>
      {notice && <p className="mh-server__notice" role="status">{notice}</p>}
      {menu}
    </li>
  );
}

/** The servers a player joined or added, as tiles. Renders list items for the caller's list. */
export function RecentServerTiles({ data, onOpenAccount }: { data: AppData; onOpenAccount: () => void }) {
  const [servers, setServers] = useState<RecentServerEntry[]>(() => readRecentServers());
  const [pinnedAddresses, setPinnedAddresses] = useState<string[]>(() => readPinnedRecentServers());

  useEffect(
    () =>
      subscribeRecentServers(() => {
        setServers(readRecentServers());
        setPinnedAddresses(readPinnedRecentServers());
      }),
    [],
  );

  return (
    <>
      {servers.slice(0, MAX_RECENT_SERVERS).map((entry) => {
        const pinned = pinnedAddresses.includes(normalizeServerAddress(entry.address) ?? "");
        return (
          <RecentServerItem
            key={entry.address}
            entry={entry}
            data={data}
            onOpenAccount={onOpenAccount}
            pinned={pinned}
            nameTaken={Boolean(entry.serverName) && servers.some((other) => other !== entry && other.serverName === entry.serverName)}
            onTogglePin={() => setRecentServerPinned(entry.address, !pinned)}
            onRemove={() => removeRecentServer(entry.address)}
          />
        );
      })}
    </>
  );
}
