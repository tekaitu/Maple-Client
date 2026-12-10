import { useEffect, useMemo, useState, type CSSProperties } from "react";
import type { ServerIdentity } from "../api/types";
import { api } from "../api/client";
import { usernameError } from "../core/game";
import { requiredJava } from "../core/instances";
import { javaForVersion } from "../core/java";
import { formatAgo } from "../core/recent";
import {
  canJoinDirectly,
  cleanServerMotd,
  formatCount,
  parseMinecraftMotd,
  preserveColoredServerMotd,
  readRecentServers,
  subscribeRecentServers,
  updateRecentServerMetadata,
  type RecentServerEntry,
} from "../core/servers";
import type { AppData } from "../hooks/useAppData";
import { usePlayAs } from "../hooks/usePlayAs";
import { useServerStatus } from "../hooks/useServerStatus";
import { Button } from "./Button";
import { PlayArrowIcon, RefreshArrowIcon, ServerIcon } from "./Icons";
import type { PageId } from "./Navigation";

function RecentServerActive({
  entry,
  totalCount,
  data,
  onNavigate,
  onOpenAccount,
}: {
  entry: RecentServerEntry;
  totalCount: number;
  data: AppData;
  onNavigate: (page: PageId, section?: string) => void;
  onOpenAccount: () => void;
}) {
  const playAs = usePlayAs();
  const { state, refresh } = useServerStatus(entry.address);
  const [identity, setIdentity] = useState<ServerIdentity | null>(null);
  const [failedImages, setFailedImages] = useState<string[]>([]);
  const [joining, setJoining] = useState(false);
  const [notice, setNotice] = useState<string | null>(null);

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
    <section className="panel recent-server-panel" aria-label="Recent server">
      <div className="panel-top">
        <div>
          <span className="section-kicker">RECENT SERVER</span>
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
            className="square-button"
            aria-label={`Refresh ${entry.address} status`}
            title="Refresh server status"
            onClick={() => void refresh(true)}
          >
            <RefreshArrowIcon />
          </button>
          <button type="button" className="ghost-button" onClick={() => onNavigate("servers")}>
            {totalCount > 1 ? `All servers (${totalCount})` : "Servers"}
          </button>
        </div>
      </div>

      <div className="recent-server-body">
        <div className="recent-server-thumb" aria-hidden={!activeImage}>
          {activeImage ? (
            <img
              src={activeImage}
              alt={`${displayName} server icon`}
              width={56}
              height={56}
              onError={() => setFailedImages((prev) => (prev.includes(activeImage) ? prev : [...prev, activeImage]))}
            />
          ) : (
            <span className="recent-server-thumb-fallback" aria-hidden="true">
              <ServerIcon />
            </span>
          )}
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
      </div>

      {notice && (
        <p className="recent-server-notice" role="status">
          {notice}
        </p>
      )}
    </section>
  );
}

export function RecentServerCard({
  data,
  onNavigate,
  onOpenAccount,
}: {
  data: AppData;
  onNavigate: (page: PageId, section?: string) => void;
  onOpenAccount: () => void;
}) {
  const [recentServers, setRecentServers] = useState<RecentServerEntry[]>(() => readRecentServers());

  useEffect(() => {
    setRecentServers(readRecentServers());
    return subscribeRecentServers(() => setRecentServers(readRecentServers()));
  }, []);

  const latest = recentServers[0] ?? null;

  if (!latest) {
    return null;
  }

  return (
    <RecentServerActive
      entry={latest}
      totalCount={recentServers.length}
      data={data}
      onNavigate={onNavigate}
      onOpenAccount={onOpenAccount}
    />
  );
}
