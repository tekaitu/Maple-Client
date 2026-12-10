import { useEffect, useMemo, useState, type FormEvent } from "react";
import { api, errorMessage } from "../api/client";
import type { PartnerServer } from "../core/servers";
import { canJoinDirectly, formatCount, matchesServer, visibleServers } from "../core/servers";
import type { ServerStatus } from "../api/types";
import type { AppData } from "../hooks/useAppData";
import { useServerStatus, type ServerStatusState } from "../hooks/useServerStatus";
import { usePlayAs } from "../hooks/usePlayAs";
import { usernameError } from "../core/game";
import { ART } from "../core/art";
import { Button } from "../components/Button";
import { CopyIcon, RefreshArrowIcon, SearchIcon, ServerIcon, UsersIcon } from "../components/Icons";
import type { PageId } from "../components/Navigation";
import { Banner } from "../components/ui";

function statusLine(state: ServerStatusState, server: PartnerServer) {
  if (state.phase === "loading" || state.phase === "unavailable" || !state.status) {
    // The reason a check failed is a tooltip, not something the card reads out.
    return { detail: null as string | null, hint: state.phase === "unavailable" ? state.message : null };
  }
  const status = state.status;
  if (!status.online) {
    return { detail: null as string | null, hint: status.error ?? "The server did not answer." };
  }
  // A partner card only shows what the server itself says about who is playing.
  const players =
    status.playersOnline !== null && status.playersMax !== null
      ? `${formatCount(status.playersOnline)} / ${formatCount(status.playersMax)} players`
      : status.playersOnline !== null
        ? `${formatCount(status.playersOnline)} players`
        : null;
  return { detail: players, hint: players ? null : `Checked ${server.address}` };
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
  const line = statusLine(state, server);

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

/**
 * Servers: the partnered servers Maple lists, each with the live status the
 * server itself reports. Nothing is hardcoded beyond what the server publishes,
 * and Join uses the real launch flow with the address passed to Minecraft.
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
  const [directAddress, setDirectAddress] = useState("");
  const [directBusy, setDirectBusy] = useState(false);
  const [directStatus, setDirectStatus] = useState<ServerStatus | null>(null);
  const [directError, setDirectError] = useState<string | null>(null);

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

  const pingDirect = async (e: FormEvent) => {
    e.preventDefault();
    const target = directAddress.trim();
    if (!target) return;
    setDirectBusy(true);
    setDirectError(null);
    try {
      const status = await api.serverStatus(target);
      setDirectStatus(status);
    } catch (err) {
      setDirectStatus(null);
      setDirectError(errorMessage(err));
    } finally {
      setDirectBusy(false);
    }
  };
  const copy = async (server: PartnerServer) => {
    try {
      await navigator.clipboard.writeText(server.address);
      setCopied(server.id);
      window.setTimeout(() => setCopied((id) => (id === server.id ? null : id)), 1800);
    } catch {
      setNotice({ tone: "warn", text: `The address could not be copied. It is ${server.address}.` });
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
              ? "Partnered Minecraft servers, with the status each one reports right now."
              : "Partnered servers will appear here once linked from the Maple backend."}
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

      <section className="sv-direct card" aria-label="Direct connect">
        <div className="sv-direct-head">
          <h2>Direct connect</h2>
          <p className="muted small">Check any Java Edition server address or join directly.</p>
        </div>
        <form className="sv-direct-form" onSubmit={(e) => void pingDirect(e)}>
          <input
            type="text"
            aria-label="Direct connect"
            placeholder="play.example.net"
            value={directAddress}
            onChange={(e) => {
              setDirectAddress(e.target.value);
              setDirectError(null);
            }}
          />
          <Button type="submit" variant="secondary" size="md" loading={directBusy} disabled={!directAddress.trim()}>
            Ping
          </Button>
          <Button
            type="button"
            variant="primary"
            size="md"
            loading={joining === "__direct__"}
            disabled={!directAddress.trim()}
            onClick={() => joinAddress("__direct__", directAddress.trim())}
          >
            Join
          </Button>
        </form>
        {directError && (
          <p className="error-text" role="alert">
            {directError}
          </p>
        )}
        {directStatus && (
          <div className="sv-direct-result" role="status">
            <span className={`sv-live sv-live-${directStatus.online ? "online" : "offline"}`}>
              <span className="sv-dot" aria-hidden="true" />
              {directStatus.online ? "Online" : "Offline"}
            </span>
            <span className="mono muted small">
              {directStatus.online
                ? [
                    directStatus.playersOnline !== null && directStatus.playersMax !== null
                      ? `${formatCount(directStatus.playersOnline)} / ${formatCount(directStatus.playersMax)} players`
                      : directStatus.playersOnline !== null
                        ? `${formatCount(directStatus.playersOnline)} players`
                        : null,
                    directStatus.version,
                    directStatus.latencyMs !== null ? `${directStatus.latencyMs} ms` : null,
                  ]
                    .filter(Boolean)
                    .join(" · ")
                : directStatus.error ?? "Server did not respond."}
            </span>
          </div>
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
              Partnered servers are cleared until the Maple backend feed is connected. Use Quick join on Home or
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
                onCopy={() => void copy(server)}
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
