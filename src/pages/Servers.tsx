import { useEffect, useMemo, useState } from "react";
import type { PartnerServer, RecentServerEntry } from "../core/servers";
import {
  canJoinDirectly,
  clearRecentServers,
  formatCount,
  matchesServer,
  readRecentServers,
  removeRecentServer,
  subscribeRecentServers,
  visibleServers,
} from "../core/servers";
import type { ServerStatus } from "../api/types";
import type { AppData } from "../hooks/useAppData";
import { useServerStatus, type ServerStatusState } from "../hooks/useServerStatus";
import { usePlayAs } from "../hooks/usePlayAs";
import { formatAgo } from "../core/recent";
import { usernameError } from "../core/game";
import { ART } from "../core/art";
import { Button } from "../components/Button";
import { ClockIcon, CopyIcon, PlayArrowIcon, RefreshArrowIcon, SearchIcon, ServerIcon, TrashIcon, UsersIcon } from "../components/Icons";
import type { PageId } from "../components/Navigation";
import { Banner } from "../components/ui";

function statusLine(state: ServerStatusState, address: string) {
  if (state.phase === "loading" || state.phase === "unavailable" || !state.status) {
    // The reason a check failed is a tooltip, not something the card reads out.
    return { detail: null as string | null, hint: state.phase === "unavailable" ? state.message : null };
  }
  const status = state.status;
  if (!status.online) {
    return { detail: null as string | null, hint: status.error ?? "The server did not answer." };
  }
  const players =
    status.playersOnline !== null && status.playersMax !== null
      ? `${formatCount(status.playersOnline)} / ${formatCount(status.playersMax)} players`
      : status.playersOnline !== null
        ? `${formatCount(status.playersOnline)} players`
        : null;
  const meta = [players, status.latencyMs !== null ? `${status.latencyMs} ms` : null].filter(Boolean).join(" · ");
  return { detail: meta || null, hint: meta ? null : `Checked ${address}` };
}

/** A live status dot, a real player count and whatever else the server itself sent. */
function LiveStatus({ state }: { state: ServerStatusState }) {
  const status: ServerStatus | null = state.phase === "ready" ? state.status : null;
  const line = status ? null : state.phase === "loading" ? "Checking…" : "Status unavailable";
  // An unanswered check is not the same as a server that said it is offline.
  const dot = !status ? (state.phase === "loading" ? "busy" : "unknown") : status.online ? "online" : "offline";
  return (
    <span className={`sv-live sv-live-${dot}`} aria-live="polite">
      <span className="sv-dot" aria-hidden="true" />
      {line ?? (status?.online ? "Online" : "Offline")}
    </span>
  );
}

/**
 * One partnered server: the official banner and icon, who is online right now,
 * and the button that starts the game straight into it. Nothing else.
 */
function PartnerCard({
  server,
  joining,
  onJoin,
  onCopy,
  copied,
}: {
  server: PartnerServer;
  joining: boolean;
  onJoin: () => void;
  onCopy: () => void;
  copied: boolean;
}) {
  const { state, refresh } = useServerStatus(server.address);
  const line = statusLine(state, server.address);

  return (
    <article className="sv-card sv-card-compact" aria-label={server.name}>
      <div className="sv-art">
        {server.banner ? (
          <img className="sv-art-img" src={server.banner} alt="" />
        ) : (
          <img className="sv-art-img sv-art-neutral" src={ART.wilderness.full} alt="" />
        )}
        <span className="sv-art-shade" aria-hidden="true" />
        <div className="sv-art-id">
          {server.icon ? (
            <img className="sv-icon" src={server.icon} alt="" width={56} height={56} />
          ) : (
            <span className="sv-icon sv-icon-fallback" aria-hidden="true">
              <ServerIcon />
            </span>
          )}
          <div className="sv-art-text">
            <h2 className="sv-name">{server.name}</h2>
          </div>
          {server.featured && <span className="sv-featured">Partnered</span>}
        </div>
      </div>

      <div className="sv-body">
        <div className="sv-status" role="status">
          <LiveStatus state={state} />
          <span className="sv-status-detail mono" title={line.hint ?? undefined}>
            {line.detail ?? ""}
          </span>
          <button
            type="button"
            className="sv-refresh icon-btn"
            aria-label={`Check ${server.name} again`}
            title="Check again"
            onClick={() => void refresh(true)}
          >
            <RefreshArrowIcon />
          </button>
        </div>

        <div className="sv-actions">
          <Button
            variant="primary"
            size="lg"
            block
            loading={joining}
            loadingLabel="Starting Minecraft…"
            onClick={onJoin}
            icon={<ServerIcon />}
          >
            Join server
          </Button>
          <button type="button" className="sv-address" onClick={onCopy} title="Copy the server address">
            <CopyIcon />
            <span className="mono">{copied ? "Address copied" : server.address}</span>
          </button>
        </div>
      </div>
    </article>
  );
}

/** One recently played server row (kept as <li> inside <ul>). */
function LatestServerRow({
  entry,
  joining,
  copied,
  onJoin,
  onCopy,
  onRemove,
}: {
  entry: RecentServerEntry;
  joining: boolean;
  copied: boolean;
  onJoin: () => void;
  onCopy: () => void;
  onRemove: () => void;
}) {
  const { state, refresh } = useServerStatus(entry.address);
  const line = statusLine(state, entry.address);
  const stamp = entry.lastLeftAt ?? entry.lastJoinedAt;

  return (
    <li className="sv-latest-row">
      <div className="sv-latest-main">
        <span className="sv-latest-icon" aria-hidden="true">
          <ServerIcon />
        </span>
        <div className="sv-latest-info">
          <div className="sv-latest-top">
            <span className="sv-latest-address mono">{entry.address}</span>
            <LiveStatus state={state} />
            {line.detail && (
              <span className="sv-status-detail mono muted small" title={line.hint ?? undefined}>
                {line.detail}
              </span>
            )}
          </div>
          <div className="sv-latest-meta">
            <span>{stamp > 0 ? `${entry.lastLeftAt ? "Last session ended" : "Joined"} ${formatAgo(stamp)}` : "Recent session"}</span>
            {entry.instanceName && (
              <>
                <span>·</span>
                <span>{entry.instanceName}</span>
              </>
            )}
            {entry.minecraft && (
              <>
                <span>·</span>
                <span className="mono">MC {entry.minecraft}</span>
              </>
            )}
          </div>
        </div>
      </div>

      <div className="sv-latest-row-actions">
        <button
          type="button"
          className="icon-btn"
          aria-label={`Check ${entry.address} again`}
          title="Check status"
          onClick={() => void refresh(true)}
        >
          <RefreshArrowIcon />
        </button>
        <button
          type="button"
          className="btn btn-small"
          aria-label={`Copy ${entry.address}`}
          onClick={onCopy}
        >
          <CopyIcon />
          {copied ? "Copied" : "Copy"}
        </button>
        <Button
          variant="primary"
          size="sm"
          loading={joining}
          loadingLabel="Starting…"
          aria-label={`Join ${entry.address}`}
          icon={<PlayArrowIcon />}
          onClick={onJoin}
        >
          Join
        </Button>
        <button
          type="button"
          className="icon-btn icon-btn-danger"
          aria-label={`Remove ${entry.address} from latest servers`}
          title="Remove from list"
          onClick={onRemove}
        >
          <TrashIcon />
        </button>
      </div>
    </li>
  );
}

/**
 * Servers: the latest servers the player joined before closing Minecraft, plus
 * partnered servers published by Maple.
 */
export function ServersPage({
  data,
  onNavigate,
  onOpenAccount,
}: {
  data: AppData;
  onNavigate: (page: PageId) => void;
  onOpenAccount: () => void;
}) {
  const playAs = usePlayAs();
  const [query, setQuery] = useState("");
  const [notice, setNotice] = useState<{ tone: "good" | "warn"; text: string } | null>(null);
  const [joining, setJoining] = useState<string | null>(null);
  const [copied, setCopied] = useState<string | null>(null);
  const [recentServers, setRecentServers] = useState<RecentServerEntry[]>(() => readRecentServers());

  useEffect(() => {
    setRecentServers(readRecentServers());
    return subscribeRecentServers(() => setRecentServers(readRecentServers()));
  }, []);

  const all = useMemo(() => visibleServers(), []);
  const shown = all.filter((server) => matchesServer(server, query, null));

  const version = data.selection.instance?.minecraft ?? data.selection.version;
  const java = data.java.status === "ready" ? data.java.data.selected : null;

  // A launch that settles clears the button; the game's own state stays the source of truth.
  const runPhase = data.game.run.phase;
  useEffect(() => {
    if (!joining) return;
    if (runPhase === "running" || runPhase === "error" || runPhase === "ended") setJoining(null);
  }, [joining, runPhase]);

  const joinAddress = (targetId: string, address: string) => {
    setNotice(null);
    if (runPhase === "running" || runPhase === "starting") {
      setNotice({ tone: "warn", text: "Minecraft is already running. Close it before joining a server." });
      return;
    }
    if (!data.game.status) {
      setNotice({ tone: "warn", text: "Launching is only available in the Maple Client desktop app." });
      return;
    }
    if (!data.game.status.installed) {
      setNotice({
        tone: "warn",
        text: `Minecraft ${version ?? ""} is not installed yet, so there is nothing to join with. Install it on the Versions page first.`.trim(),
      });
      return;
    }
    if (!version) {
      setNotice({ tone: "warn", text: "Choose a Minecraft version first, then join the server." });
      return;
    }
    if (!java) {
      setNotice({ tone: "warn", text: "Java is needed before Minecraft can start. Set it up in Settings." });
      return;
    }
    const nameProblem = playAs.mode === "offline" ? usernameError(playAs.name) : null;
    if (nameProblem) {
      setNotice({ tone: "warn", text: nameProblem });
      onOpenAccount();
      return;
    }
    if (!canJoinDirectly(version)) {
      setNotice({
        tone: "warn",
        text: `Minecraft ${version} cannot be opened straight into a server. Joining from here works on 1.20 and newer; add ${address} in Multiplayer with this version instead.`,
      });
      return;
    }
    setJoining(targetId);
    data.game.play(java.path, playAs.mode, playAs.name, address);
  };

  const join = (server: PartnerServer) => joinAddress(server.id, server.address);

  const copyAddress = async (key: string, address: string) => {
    try {
      await navigator.clipboard.writeText(address);
      setCopied(key);
      window.setTimeout(() => setCopied((id) => (id === key ? null : id)), 1800);
    } catch {
      setNotice({ tone: "warn", text: `The address could not be copied. It is ${address}.` });
    }
  };

  return (
    <div className="page servers-page">
      <header className="page-head page-head-row sv-head">
        <div>
          <p className="eyebrow">Community</p>
          <h1>Servers</h1>
          <p>
            {all.length > 0
              ? "Jump back into your latest servers or browse partnered servers."
              : "Jump back into the servers you last played before closing Minecraft."}
          </p>
        </div>
        {all.length > 0 && (
          <div className="sv-tools">
            <div className="search-box sv-search">
              <SearchIcon />
              <input
                type="search"
                aria-label="Search servers"
                placeholder="Search servers…"
                value={query}
                onChange={(e) => setQuery(e.target.value)}
              />
            </div>
          </div>
        )}
      </header>

      {notice && (
        <Banner tone={notice.tone} title="Before Minecraft starts">
          {notice.text}
        </Banner>
      )}

      <section className="sv-section sv-latest" aria-labelledby="latest-servers-title">
        <header className="sv-section-head">
          <h2 id="latest-servers-title">
            <ClockIcon /> Latest servers
          </h2>
          {recentServers.length > 0 && (
            <div className="sv-latest-actions">
              <span className="muted small">
                {recentServers.length} {recentServers.length === 1 ? "server" : "servers"} saved
              </span>
              <button
                type="button"
                className="btn btn-small"
                onClick={() => setRecentServers(clearRecentServers())}
              >
                Clear history
              </button>
            </div>
          )}
        </header>

        {recentServers.length === 0 ? (
          <div className="sv-empty">
            <ClockIcon />
            <h3>No recent servers yet</h3>
            <p className="muted small">
              When you connect to a multiplayer server and close Minecraft, it appears here so you can rejoin in one click.
            </p>
          </div>
        ) : (
          <ul className="sv-latest-list" aria-label="Latest servers">
            {recentServers.map((entry) => (
              <LatestServerRow
                key={entry.address}
                entry={entry}
                joining={joining === `latest:${entry.address}`}
                copied={copied === `latest:${entry.address}`}
                onJoin={() => joinAddress(`latest:${entry.address}`, entry.address)}
                onCopy={() => void copyAddress(`latest:${entry.address}`, entry.address)}
                onRemove={() => setRecentServers(removeRecentServer(entry.address))}
              />
            ))}
          </ul>
        )}
      </section>

      <section className="sv-section" aria-labelledby="partnered-title">
        <header className="sv-section-head">
          <h2 id="partnered-title">
            <ServerIcon /> Partnered servers
          </h2>
          {all.length > 0 && (
            <span className="muted small">
              <UsersIcon /> Live player counts come from the server itself
            </span>
          )}
        </header>

        {all.length === 0 ? (
          <div className="sv-empty">
            <ServerIcon />
            <h3>No partnered servers yet</h3>
            <p className="muted small">
              Partnered servers are cleared until the Maple backend feed is connected. Use Latest servers above or
              launch Multiplayer in Minecraft in the meantime.
            </p>
          </div>
        ) : shown.length > 0 ? (
          <div className="sv-grid">
            {shown.map((server) => (
              <PartnerCard
                key={server.id}
                server={server}
                joining={joining === server.id}
                onJoin={() => join(server)}
                onCopy={() => void copyAddress(server.id, server.address)}
                copied={copied === server.id}
              />
            ))}
          </div>
        ) : (
          <div className="sv-empty">
            <SearchIcon />
            <h3>No server matches</h3>
            <p className="muted small">Try another name or clear the tag filter.</p>
            <Button variant="secondary" size="sm" onClick={() => setQuery("")}>
              Clear search
            </Button>
          </div>
        )}
      </section>

      <p className="muted small sv-foot">
        Partners are published by the Maple backend, not hardcoded locally. Who is online is read from each server&apos;s
        own status answer, and Join needs the server&apos;s version installed —{" "}
        <button type="button" className="link-inline" onClick={() => onNavigate("versions")}>
          manage versions
        </button>
        .
      </p>
    </div>
  );
}
