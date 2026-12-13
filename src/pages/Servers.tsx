import { useCallback, useEffect, useMemo, useState } from "react";
import { api, errorMessage } from "../api/client";
import type { ServerStatus } from "../api/types";
import {
  canJoinDirectly,
  formatCount,
  matchesServer,
  normalizePartnerServer,
  serverTags,
  visibleServers,
  type NormalizedPartnerServer,
} from "../core/servers";
import type { AppData } from "../hooks/useAppData";
import { useServerStatus, type ServerStatusState } from "../hooks/useServerStatus";
import { usePlayAs } from "../hooks/usePlayAs";
import { usernameError } from "../core/game";
import { ART } from "../core/art";
import { Button } from "../components/Button";
import { CopyIcon, ExternalIcon, RefreshArrowIcon, SearchIcon, ServerIcon, UsersIcon } from "../components/Icons";
import type { PageId } from "../components/Navigation";
import { Banner } from "../components/ui";

function statusLine(state: ServerStatusState, address: string) {
  if (state.phase === "loading" || state.phase === "unavailable" || !state.status) {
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
  const dot = !status ? (state.phase === "loading" ? "busy" : "unknown") : status.online ? "online" : "offline";
  return (
    <span className={`sv-live sv-live-${dot}`} aria-live="polite">
      <span className="sv-dot" aria-hidden="true" />
      {line ?? (status?.online ? "Online" : "Offline")}
    </span>
  );
}

/**
 * One partnered server: official artwork, live server status, tags, verified links,
 * and direct launch CTA.
 */
function PartnerCard({
  server,
  joining,
  onJoin,
  onCopy,
  copied,
}: {
  server: NormalizedPartnerServer;
  joining: boolean;
  onJoin: () => void;
  onCopy: () => void;
  copied: boolean;
}) {
  const { state, refresh } = useServerStatus(server.address);
  const line = statusLine(state, server.address);
  const status = state.phase === "ready" ? state.status : null;
  const logoSrc = server.logoUrl ?? status?.icon ?? null;
  const badgeText = server.partnerTag ?? (server.featured ? "Partnered" : null);

  return (
    <article className="sv-card sv-card-compact" aria-label={server.name}>
      <div className="sv-art sv-partner-banner">
        {server.bannerUrl ? (
          <img className="sv-art-img" src={server.bannerUrl} alt="" />
        ) : (
          <img className="sv-art-img sv-art-neutral" src={ART.wilderness.full} alt="" />
        )}
        <span className="sv-art-shade" aria-hidden="true" />
        <div className="sv-art-id">
          {logoSrc ? (
            <img className="sv-icon" src={logoSrc} alt="" width={56} height={56} />
          ) : (
            <span className="sv-icon sv-icon-fallback" aria-hidden="true">
              <ServerIcon />
            </span>
          )}
          <div className="sv-art-text">
            <h2 className="sv-name">{server.name}</h2>
          </div>
          {badgeText && <span className="sv-featured">{badgeText}</span>}
        </div>
      </div>

      <div className="sv-body">
        {server.description && <p className="sv-desc">{server.description}</p>}

        {server.tags.length > 0 && (
          <div className="sv-tags" aria-label="Server tags">
            {server.tags.slice(0, 4).map((tag) => (
              <span key={tag} className="tag-badge">
                {tag}
              </span>
            ))}
          </div>
        )}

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

        {(server.websiteUrl || server.discordUrl) && (
          <div className="sv-partner-links">
            {server.websiteUrl && (
              <a href={server.websiteUrl} target="_blank" rel="noopener noreferrer">
                <ExternalIcon /> Website
              </a>
            )}
            {server.discordUrl && (
              <a href={server.discordUrl} target="_blank" rel="noopener noreferrer">
                <ExternalIcon /> Discord
              </a>
            )}
          </div>
        )}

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

/**
 * Servers: strictly partnered servers published by the Maple backend (`GET /api/v1/client/servers/partners`).
 * Recent servers live on the Home page only so this directory stays focused on partners.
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
  const [selectedTag, setSelectedTag] = useState<string | null>(null);
  const [notice, setNotice] = useState<{ tone: "good" | "warn"; text: string } | null>(null);
  const [joining, setJoining] = useState<string | null>(null);
  const [copied, setCopied] = useState<string | null>(null);
  const [remoteServers, setRemoteServers] = useState<NormalizedPartnerServer[] | null>(null);
  const [loadingFeed, setLoadingFeed] = useState(false);
  const [feedError, setFeedError] = useState<string | null>(null);

  const loadPartnerServers = useCallback(async () => {
    if (typeof api.fetchPartnerServers !== "function") return;
    setLoadingFeed(true);
    setFeedError(null);
    try {
      const result = await api.fetchPartnerServers();
      if (Array.isArray(result)) {
        setRemoteServers(result.map(normalizePartnerServer));
      }
    } catch (err) {
      setFeedError(errorMessage(err));
    } finally {
      setLoadingFeed(false);
    }
  }, []);

  useEffect(() => {
    void loadPartnerServers();
  }, [loadPartnerServers]);

  const fallbackList = useMemo(() => visibleServers().map(normalizePartnerServer), []);
  const all = useMemo(() => {
    if (remoteServers && remoteServers.length > 0) return remoteServers;
    if (fallbackList.length > 0) return fallbackList;
    return remoteServers ?? [];
  }, [remoteServers, fallbackList]);

  const tags = useMemo(() => serverTags(all), [all]);
  const shown = useMemo(
    () => all.filter((server) => matchesServer(server, query, selectedTag)),
    [all, query, selectedTag],
  );

  const version = data.selection.instance?.minecraft ?? data.selection.version;
  const java = data.java.status === "ready" ? data.java.data.selected : null;

  // A launch that settles clears the button; the game's own state stays the source of truth.
  const runPhase = data.game.run.phase;
  useEffect(() => {
    if (!joining) return;
    if (runPhase === "running" || runPhase === "error" || runPhase === "ended") setJoining(null);
  }, [joining, runPhase]);

  const join = (server: NormalizedPartnerServer) => {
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
        text: `Minecraft ${version} cannot be opened straight into a server. Joining from here works on 1.20 and newer; add ${server.address} in Multiplayer with this version instead.`,
      });
      return;
    }
    setJoining(server.id);
    if (data.maple?.snapshot?.signedIn && data.maple.reportPartnerParticipation) {
      void data.maple.reportPartnerParticipation(server.id || server.address).catch(() => {});
    }
    data.game.play(java.path, playAs.mode, playAs.name, server.address);
  };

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
          <p>Browse partnered servers published by Maple with live player counts.</p>
        </div>
        <div className="sv-tools">
          {all.length > 0 && (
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
          )}
          <Button
            variant="secondary"
            size="sm"
            loading={loadingFeed}
            loadingLabel="Refreshing…"
            icon={<RefreshArrowIcon />}
            onClick={() => void loadPartnerServers()}
          >
            Refresh
          </Button>
        </div>
      </header>

      {notice && (
        <Banner tone={notice.tone} title="Before Minecraft starts">
          {notice.text}
        </Banner>
      )}

      {feedError && (
        <Banner
          tone="warn"
          title="Partner server feed unavailable"
          actions={
            <Button variant="secondary" size="sm" onClick={() => void loadPartnerServers()}>
              Retry
            </Button>
          }
        >
          {feedError}
        </Banner>
      )}

      {tags.length > 0 && (
        <div className="cosmetics-cat-row" role="group" aria-label="Filter servers by tag">
          <button
            type="button"
            className={`cosmetics-cat-btn ${selectedTag === null ? "is-on" : ""}`}
            onClick={() => setSelectedTag(null)}
          >
            All
          </button>
          {tags.map((tag) => (
            <button
              key={tag}
              type="button"
              className={`cosmetics-cat-btn ${selectedTag === tag ? "is-on" : ""}`}
              onClick={() => setSelectedTag((cur) => (cur === tag ? null : tag))}
            >
              {tag}
            </button>
          ))}
        </div>
      )}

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
            <h3>{loadingFeed ? "Loading partnered servers…" : "No partnered servers yet"}</h3>
            <p className="muted small">
              Partnered servers will appear here once published by the Maple backend. Your latest played servers are
              available directly from the main menu.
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
            <Button
              variant="secondary"
              size="sm"
              onClick={() => {
                setQuery("");
                setSelectedTag(null);
              }}
            >
              Clear filters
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
