import { useEffect, useState } from "react";
import { canJoinDirectly, formatCount, matchesServer } from "../core/servers";
import type { PartnerServer, ServerStatus } from "../api/types";
import type { AppData } from "../hooks/useAppData";
import { usePartnerServers } from "../hooks/usePartnerServers";
import { useServerStatus, type ServerStatusState } from "../hooks/useServerStatus";
import { usePlayAs } from "../hooks/usePlayAs";
import { usernameError } from "../core/game";
import { requiredJava } from "../core/instances";
import { javaForVersion } from "../core/java";
import { ART } from "../core/art";
import { Button } from "../components/Button";
import { PageHeading } from "../components/LauncherDesign";
import { CopyIcon, RefreshArrowIcon, SearchIcon, ServerIcon, UsersIcon } from "../components/Icons";
import type { PageId } from "../components/Navigation";
import { Banner } from "../components/ui";
import { WebPicture } from "../components/WebPicture";
import { useTranslation } from "../i18n";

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
  const { t } = useTranslation();
  const { state, refresh } = useServerStatus(server.address);
  const line = statusLine(state, server.address);
  // Without a logo on the website, the icon that the server itself sends is used.
  const icon = server.icon ?? (state.phase === "ready" ? state.status.icon : null);

  return (
    <article className="sv-card sv-card-compact" aria-label={server.name}>
      <div className="sv-art">
        <WebPicture
          className="sv-art-img"
          src={server.banner}
          fallback={<img className="sv-art-img sv-art-neutral" src={ART.wilderness.full} alt="" />}
        />
        <span className="sv-art-shade" aria-hidden="true" />
        <div className="sv-art-id">
          <WebPicture
            className="sv-icon"
            src={icon}
            size={128}
            width={56}
            height={56}
            fallback={
              <span className="sv-icon sv-icon-fallback" aria-hidden="true">
                <ServerIcon />
              </span>
            }
          />
          <div className="sv-art-text">
            <h2 className="sv-name">{server.name}</h2>
          </div>
          {server.featured && <span className="sv-featured">Featured</span>}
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
            {t("servers.joinServer")}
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
 * Servers: strictly partnered servers published by Maple. Recent servers live
 * in the main menu instead so this directory stays focused on partners.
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
  const { t } = useTranslation();
  const playAs = usePlayAs();
  const [query, setQuery] = useState("");
  const [notice, setNotice] = useState<{ tone: "good" | "warn"; text: string } | null>(null);
  const [joining, setJoining] = useState<string | null>(null);
  const [copied, setCopied] = useState<string | null>(null);

  const partners = usePartnerServers();
  const all = partners.servers;
  const shown = all.filter((server) => matchesServer(server, query, null));

  const version = data.selection.instance?.minecraft ?? data.selection.version;
  // The same choice as the Play button: the instance's own Java first, then one that fits its version.
  const javaPath =
    data.selection.instance?.javaPath ??
    (data.java.status === "ready" ? javaForVersion(data.java.data, requiredJava(version, data.selection.instance?.loader ?? data.selection.loader))?.path : null) ??
    null;

  // A launch that settles clears the button; the game's own state stays the source of truth.
  const runPhase = data.game.run.phase;
  useEffect(() => {
    if (!joining) return;
    if (runPhase === "running" || runPhase === "error" || runPhase === "ended") setJoining(null);
  }, [joining, runPhase]);

  const join = (server: PartnerServer) => {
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
    if (!javaPath) {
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
    data.game.play(javaPath, playAs.mode, playAs.name, server.address);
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
      <PageHeading
        className="page-head page-head-row sv-head"
        eyebrow={t("servers.eyebrowCommunity")}
        title={t("servers.title")}
        description={t("servers.subtitle")}
        actions={all.length > 0 ? (
          <div className="sv-tools">
            <div className="search-box sv-search">
              <SearchIcon />
              <input
                type="search"
                aria-label={t("servers.searchPlaceholder")}
                placeholder={t("servers.searchPlaceholder")}
                value={query}
                onChange={(e) => setQuery(e.target.value)}
              />
            </div>
          </div>
        ) : undefined}
      />

      {notice && (
        <Banner tone={notice.tone} title="Before Minecraft starts">
          {notice.text}
        </Banner>
      )}

      <section className="sv-section" aria-labelledby="partnered-title">
        <header className="sv-section-head">
          <h2 id="partnered-title">
            <ServerIcon /> {t("servers.partneredHeading")}
          </h2>
          {all.length > 0 && (
            <span className="muted small">
              <UsersIcon /> Live player counts come from the server itself
            </span>
          )}
        </header>

        {all.length === 0 && partners.phase === "loading" ? (
          <div className="sv-empty" role="status">
            <ServerIcon />
            <h3>Loading partnered servers…</h3>
          </div>
        ) : all.length === 0 && partners.phase === "unavailable" ? (
          <div className="sv-empty">
            <ServerIcon />
            <h3>Partnered servers could not be loaded</h3>
            <p className="muted small">{partners.message}</p>
            <Button variant="secondary" size="sm" onClick={() => void partners.retry()}>
              Try again
            </Button>
          </div>
        ) : all.length === 0 ? (
          <div className="sv-empty">
            <ServerIcon />
            <h3>{t("servers.emptyTitle")}</h3>
            <p className="muted small">
              Servers appear here when Maple announces a partner. Your latest played servers are available directly from
              the main menu.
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
        Partners are published on Maple&apos;s website. Who is online is read from each server&apos;s
        own status answer, and Join needs the server&apos;s version installed —{" "}
        <button type="button" className="link-inline" onClick={() => onNavigate("versions")}>
          manage versions
        </button>
        .
      </p>
    </div>
  );
}
