import { useEffect, useMemo, useState, type CSSProperties } from "react";
import type { ServerIdentity } from "../api/types";
import { api } from "../api/client";
import { usernameError } from "../core/game";
import { requiredJava } from "../core/instances";
import { javaForVersion } from "../core/java";
import { formatAgo } from "../core/recent";
import {
  MAX_RECENT_SERVERS,
  MAX_PINNED_RECENT_SERVERS,
  canJoinDirectly,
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
import { usePlayAs } from "../hooks/usePlayAs";
import { useServerStatus } from "../hooks/useServerStatus";
import { Button } from "./Button";
import { PlayArrowIcon, RefreshArrowIcon, ServerIcon, StarIcon, TrashIcon } from "./Icons";
import { FrontIcon } from "./FrontPrimitives";
import { ContextMenu } from "./ContextMenu";
import type { PageId } from "./Navigation";

function RecentServerItem({
  entry,
  data,
  onOpenAccount,
  onRemove,
  pinned,
  onTogglePin,
  compact = false,
}: {
  entry: RecentServerEntry;
  data: AppData;
  onOpenAccount: () => void;
  onRemove: () => void;
  pinned: boolean;
  onTogglePin: () => boolean;
  compact?: boolean;
}) {
  const playAs = usePlayAs();
  const { state, refresh } = useServerStatus(entry.address);
  const [identity, setIdentity] = useState<ServerIdentity | null>(null);
  const [failedImages, setFailedImages] = useState<string[]>([]);
  const [joining, setJoining] = useState(false);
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
  const runPhase = data.game.run.phase;
  useEffect(() => {
    if (!joining) return;
    if (runPhase === "running" || runPhase === "error" || runPhase === "ended") {
      setJoining(false);
    }
  }, [joining, runPhase]);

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
  const displayName = resolvedName || entry.address;
  const showAddressSub = Boolean(resolvedName && resolvedName.toLowerCase() !== entry.address.toLowerCase());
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
    ? playersOnline !== null && playersMax !== null
      ? `${formatCount(playersOnline)} / ${formatCount(playersMax)} online`
      : playersOnline !== null
        ? `${formatCount(playersOnline)} online`
        : "Online"
    : state.phase === "loading"
      ? "Checking…"
      : status
        ? "Offline"
        : "Status unavailable";

  const stamp = entry.lastLeftAt ?? entry.lastJoinedAt;
  const metaParts = [
    stamp > 0 ? `Played ${formatAgo(stamp)}` : "Recent session",
    entry.instanceName,
    entry.minecraft ? `MC ${entry.minecraft}` : null,
    status?.latencyMs !== null && status?.latencyMs !== undefined ? `${status.latencyMs} ms` : null,
  ].filter(Boolean);

  const version = data.selection.instance?.minecraft ?? data.selection.version;
  const javaNeeded = requiredJava(version ?? "1.21.11");
  const java = data.java.status === "ready" ? javaForVersion(data.java.data, javaNeeded) : null;
  const launchJavaPath = data.selection.instance?.javaPath ?? java?.path ?? null;

  const handleJoin = () => {
    setNotice(null);
    if (runPhase === "running" || runPhase === "starting") {
      setNotice("Minecraft is already running. Close it before joining a server.");
      return;
    }
    if (!data.game.status) {
      setNotice("Launching is only available in the Maple Client desktop app.");
      return;
    }
    if (!data.game.status.installed) {
      setNotice(`Minecraft ${version ?? ""} is not installed yet. Install it on Versions first.`.trim());
      return;
    }
    if (!version) {
      setNotice("Choose a Minecraft version first, then join the server.");
      return;
    }
    if (!launchJavaPath) {
      setNotice(`Java ${javaNeeded} is needed before Minecraft ${version} can start. Set it up in Settings.`);
      return;
    }
    const nameProblem = playAs.mode === "offline" ? usernameError(playAs.name) : null;
    if (nameProblem) {
      setNotice(nameProblem);
      onOpenAccount();
      return;
    }
    if (!canJoinDirectly(version)) {
      setNotice(`Direct server join works on Minecraft 1.20 and newer (${version} selected).`);
      return;
    }
    setJoining(true);
    data.game.play(launchJavaPath, playAs.mode, playAs.name, entry.address);
  };

  return (
    <li className={`recent-server-item ${compact ? "recent-server-item--compact" : ""}`.trim()}>
      <div className="recent-server-item-head">
        <div className="recent-server-thumb" aria-hidden={!activeImage}>
          {activeImage ? (
            <img
              src={activeImage}
              alt={`${displayName} server icon`}
              width={52}
              height={52}
              onError={() => setFailedImages((prev) => (prev.includes(activeImage) ? prev : [...prev, activeImage]))}
            />
          ) : (
            <span className="recent-server-thumb-fallback" aria-hidden="true">
              <ServerIcon />
            </span>
          )}
        </div>

        <div className="recent-server-id">
          <div className="recent-server-title-row">
            <h3>{displayName}</h3>
            <span className={`sv-live sv-live-${dotClass} recent-server-status`} role="status" aria-live="polite">
              <span className="sv-dot" aria-hidden="true" />
              {statusText}
            </span>
          </div>
          {showAddressSub && <span className="mono recent-server-addr">{entry.address}</span>}
        </div>

        <div className="recent-server-head-actions">
          <button
            type="button"
            className={`square-button recent-server-pin ${pinned ? "is-pinned" : ""}`.trim()}
            aria-label={`${pinned ? "Unpin" : "Pin"} ${displayName}`}
            aria-pressed={pinned}
            title={pinned ? "Unpin server" : "Pin server to the front"}
            onClick={() => {
              if (!onTogglePin()) setNotice("You can pin up to two servers. Unpin one first.");
              else setNotice(null);
            }}
          >
            <StarIcon filled={pinned} />
          </button>
          <button
            type="button"
            className="square-button"
            aria-label={`Refresh ${entry.address} status`}
            title="Refresh server status"
            onClick={() => void refresh(true)}
          >
            <RefreshArrowIcon />
          </button>
          <button
            type="button"
            className="square-button square-button-danger"
            aria-label={`Remove ${entry.address} from recent servers`}
            title="Remove from recent servers"
            onClick={onRemove}
          >
            <TrashIcon />
          </button>
          {compact && (
            <button
              type="button"
              className="square-button recent-server-overflow"
              aria-label={`More actions for ${displayName}`}
              aria-haspopup="menu"
              aria-expanded={actionsMenu !== null}
              onClick={(event) => {
                const rect = event.currentTarget.getBoundingClientRect();
                setActionsMenu({ x: rect.right, y: rect.bottom });
              }}
            >
              <FrontIcon name="more" size={16} />
            </button>
          )}
        </div>
      </div>

      <div className="recent-server-copy">
        <p className="recent-server-motd" title={motdText ?? undefined}>
          {motdSegments.length > 0
            ? motdSegments.map((seg, idx) => (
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
              ))
            : motdText ?? (state.phase === "loading" ? "Loading server MOTD…" : "No MOTD available")}
        </p>
        <div className="recent-server-foot">
          <span className="recent-server-meta">{metaParts.join(" · ")}</span>
          <Button
            variant="primary"
            size="sm"
            loading={joining}
            loadingLabel="Starting…"
            icon={<PlayArrowIcon />}
            aria-label={`Join recent server ${entry.address}`}
            onClick={handleJoin}
          >
            Join
          </Button>
        </div>
      </div>

      {notice && (
        <p className="recent-server-notice" role="status">
          {notice}
        </p>
      )}
      {actionsMenu && (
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
      )}
    </li>
  );
}

export function RecentServerCard({
  data,
  onNavigate,
  onOpenAccount,
  compact = false,
}: {
  data: AppData;
  onNavigate: (page: PageId, section?: string) => void;
  onOpenAccount: () => void;
  compact?: boolean;
}) {
  const [recentServers, setRecentServers] = useState<RecentServerEntry[]>(() => readRecentServers());
  const [pinnedAddresses, setPinnedAddresses] = useState<string[]>(() => readPinnedRecentServers());

  useEffect(() => {
    setRecentServers(readRecentServers());
    setPinnedAddresses(readPinnedRecentServers());
    return subscribeRecentServers(() => {
      setRecentServers(readRecentServers());
      setPinnedAddresses(readPinnedRecentServers());
    });
  }, []);

  const visible = recentServers.slice(0, compact ? MAX_RECENT_SERVERS : 4);

  if (visible.length === 0) {
    return null;
  }

  return (
    <section className={`panel recent-server-panel ${compact ? "recent-server-panel--strip" : ""}`.trim()} aria-label="Recent server">
      <div className="panel-top recent-server-panel-head">
        <div>
          <span className="section-kicker">{visible.length > 1 ? "RECENT SERVERS" : "RECENT SERVER"}</span>
          {!compact && (
            <span className="recent-server-count">
              {visible.length} recent · {pinnedAddresses.length}/{MAX_PINNED_RECENT_SERVERS} pinned
            </span>
          )}
        </div>
        <button type="button" className="ghost-button" onClick={() => onNavigate("servers")}>
          Partnered servers
        </button>
      </div>

      <ul className="recent-server-list" aria-label="Latest servers">
        {visible.map((entry) => (
          <RecentServerItem
            key={entry.address}
            entry={entry}
            data={data}
            onOpenAccount={onOpenAccount}
            pinned={pinnedAddresses.includes(normalizeServerAddress(entry.address) ?? "")}
            compact={compact}
            onTogglePin={() => {
              const key = normalizeServerAddress(entry.address) ?? "";
              const nextPinned = !pinnedAddresses.includes(key);
              if (!setRecentServerPinned(entry.address, nextPinned)) return false;
              setPinnedAddresses(readPinnedRecentServers());
              setRecentServers(readRecentServers());
              return true;
            }}
            onRemove={() => setRecentServers(removeRecentServer(entry.address))}
          />
        ))}
      </ul>
    </section>
  );
}
