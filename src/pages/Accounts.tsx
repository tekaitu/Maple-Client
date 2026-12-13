import type { PageId } from "../components/Navigation";
import { AccountPanel } from "../components/AccountPanel";
import { CharacterPreview } from "../components/CharacterPreview";
import {
  CheckIcon,
  ClockIcon,
  CopyIcon,
  PlayArrowIcon,
  PlusIcon,
  RefreshArrowIcon,
  ShieldIcon,
  SparkIcon,
  UserIcon,
  WarningIcon,
} from "../components/Icons";
import { Button } from "../components/Button";
import { SkinHead } from "../components/SkinHead";
import { api } from "../api/client";
import { Badge, Banner, Card } from "../components/ui";
import type { AppData } from "../hooks/useAppData";
import { useState, type FormEvent } from "react";
import { formatUuid } from "../core/auth";
import { usernameError } from "../core/game";
import { formatPlaytime, summarizePlaytime } from "../core/instances";
import { usePlayerAppearance } from "../hooks/useAppearance";
import { usePlayAs } from "../hooks/usePlayAs";
import { MapleIdentityTag } from "../components/MapleIdentityTag";
import {
  formatCosmeticKind,
  isEntitlementExpired,
  isMaplePlusActive,
  normalizeOwnedBadges,
  resolveEquippedBadge,
  resolveMapleRankIdentity,
} from "../core/maplePlatform";

/**
 * Name, character and identity of one signed-in Minecraft account. The UUID is
 * shown because it is the account's public Minecraft identity, not a secret;
 * the sign-in token never reaches the interface.
 */
function ProfileCard({
  player,
  onNavigate,
}: {
  player: { name: string; id: string; ownsMinecraft?: boolean };
  onNavigate: (page: PageId) => void;
}) {
  const appearance = usePlayerAppearance(player.id);
  const character = appearance.appearance;
  const [uuidCopied, setUuidCopied] = useState(false);
  return (
    <Card
      title="Minecraft profile"
      icon={<UserIcon />}
      description="The account Maple will start Minecraft with."
      action={<Badge tone="good">Active account</Badge>}
    >
      <div className="account-profile-card">
        <div className="account-profile-figure">
          <CharacterPreview player={player} scale={7} />
        </div>
        <div className="account-profile-content">
          <span className="account-kicker">MINECRAFT: JAVA EDITION</span>
          <h2>{player.name}</h2>
          <span className="account-online-status">
            <span className="dot dot-live" aria-hidden="true" /> Microsoft account connected
          </span>
          <dl className="account-details">
            <div>
              <dt>Player name</dt>
              <dd>{player.name}</dd>
            </div>
            <div>
              <dt>Minecraft UUID</dt>
              <dd className="account-uuid mono">{formatUuid(player.id)}</dd>
            </div>
            <div>
              <dt>Ownership</dt>
              <dd>
                {player.ownsMinecraft
                  ? "Minecraft: Java Edition owned"
                  : "Ownership not reported by this build"}
              </dd>
            </div>
            <div>
              <dt>Skin model</dt>
              <dd>{character ? (character.model === "slim" ? "Slim" : "Classic") : appearance.loading ? "Loading…" : "Not loaded"}</dd>
            </div>
            <div>
              <dt>Cape</dt>
              <dd>{character?.cape ? "Equipped on your account" : "None equipped"}</dd>
            </div>
            <div>
              <dt>Skin</dt>
              <dd>{character ? "Loaded from your account" : "Unavailable"}</dd>
            </div>
          </dl>
          <div className="row account-profile-actions">
            <Button
              variant="primary"
              size="md"
              onClick={() => onNavigate("skins")}
              icon={<UserIcon />}
            >
              Change skin
            </Button>
            <Button
              variant="secondary"
              size="md"
              icon={<CopyIcon />}
              aria-label="Copy Minecraft UUID"
              onClick={() => {
                void Promise.resolve(navigator.clipboard?.writeText(formatUuid(player.id)))
                  .then(() => {
                    setUuidCopied(true);
                    window.setTimeout(() => setUuidCopied(false), 1800);
                  })
                  .catch(() => {});
              }}
            >
              {uuidCopied ? "UUID copied" : "Copy Minecraft UUID"}
            </Button>
          </div>
        </div>
      </div>
    </Card>
  );
}

/** Every account saved on this PC, with a way to switch or forget each one. */
function SavedAccounts({ data }: { data: AppData }) {
  const account = data.account;
  const [confirm, setConfirm] = useState<string | null>(null);
  if (account.accounts.length === 0) return null;
  return (
    <Card
      title="Accounts on this PC"
      icon={<UserIcon />}
      description="Switch without signing in again."
      action={
        <Button variant="secondary" size="sm" icon={<PlusIcon />} onClick={() => account.signIn()}>
          Add account
        </Button>
      }
    >
      <ul className="account-list">
        {account.accounts.map((entry) => {
          const active = entry.id === account.activeId;
          const asking = confirm === entry.id;
          return (
            <li key={entry.id} className={active ? "on" : ""}>
              <SkinHead uuid={entry.id} name={entry.name} size={38} />
              <div className="account-list-text">
                <strong>{entry.name}</strong>
                <span className="muted small">{active ? "Active account" : "Saved account"}</span>
              </div>
              {active ? (
                <Badge tone="good">In use</Badge>
              ) : (
                <button
                  type="button"
                  className="btn btn-small"
                  aria-label={`Switch to ${entry.name}`}
                  onClick={() => account.switchAccount(entry.id)}
                >
                  Use
                </button>
              )}
              {asking ? (
                <span className="account-confirm" role="group" aria-label={`Remove ${entry.name}?`}>
                  <button
                    type="button"
                    className="btn btn-danger btn-small"
                    aria-label={`Confirm removing ${entry.name}`}
                    onClick={() => {
                      setConfirm(null);
                      account.signOut(entry.id);
                    }}
                  >
                    Remove
                  </button>
                  <button type="button" className="btn btn-quiet btn-small" onClick={() => setConfirm(null)}>
                    Cancel
                  </button>
                </span>
              ) : (
                <button
                  type="button"
                  className="btn btn-quiet btn-small"
                  aria-label={`Remove ${entry.name}`}
                  onClick={() => setConfirm(entry.id)}
                >
                  Remove
                </button>
              )}
            </li>
          );
        })}
      </ul>
      <p className="muted small">
        Removing an account only forgets its sign-in on this PC. Your Minecraft account and worlds are untouched.
      </p>
    </Card>
  );
}

/** Authoritative Maple account: Maple+, cosmetics, Discord linking, Role rank, single equipped Badge, active sessions, and Minecraft verification. */
function MapleEcosystemCard({ data }: { data: AppData }) {
  const maple = data.maple;
  const snap = maple?.snapshot;
  const [code, setCode] = useState("");
  const [showSessions, setShowSessions] = useState(false);

  if (!maple) return null;

  const plusActive = isMaplePlusActive(snap);
  const plusExpired = isEntitlementExpired(snap);
  const plusPlan = snap?.maplePlusPlanId ?? snap?.entitlement.planId ?? null;
  const plusExpiry = snap?.maplePlusExpiresAtIso ?? snap?.entitlement.expiresAt ?? null;
  const rank = resolveMapleRankIdentity(snap);
  const ownedBadges = normalizeOwnedBadges(snap);
  const equippedBadge = resolveEquippedBadge(snap);
  const msSignedIn = data.account.state.phase === "signedIn";
  const canExchangeMinecraft =
    data.account.state.phase === "signedIn" && data.account.state.profile.ownsMinecraft !== false;

  const submitCode = (e: FormEvent) => {
    e.preventDefault();
    if (!code.trim()) return;
    void maple.signIn(code.trim()).then(() => setCode(""));
  };

  return (
    <Card
      title="Maple Account & Ecosystem"
      icon={<SparkIcon />}
      description="Unified account synced with mapleclient.net for Maple+, cosmetics, Discord link, rank identity, and badges."
      action={
        <Badge tone={snap?.signedIn ? (plusActive ? "good" : "info") : "neutral"}>
          {snap?.signedIn ? (plusActive ? "+Maple" : "Connected") : "Not connected"}
        </Badge>
      }
    >
      {maple.error && (
        <Banner tone="bad" title="Maple account notice">
          {maple.error}
        </Banner>
      )}

      {!snap?.signedIn ? (
        <div className="maple-account-signin">
          <p className="muted small">
            Connect with your signed-in Microsoft / Minecraft account in one click, or authorize in your browser on
            mapleclient.net. Ownership, +Maple, ranks, badges, and cosmetics are verified by the Maple backend.
          </p>
          <div className="row">
            <Button
              type="button"
              variant="primary"
              size="md"
              loading={maple.busy && !maple.pkceWaiting}
              disabled={!canExchangeMinecraft}
              onClick={() => void maple.signInWithMinecraft()}
            >
              Connect with Microsoft account
            </Button>
            {maple.pkceWaiting ? (
              <Button type="button" variant="secondary" size="md" onClick={() => void maple.cancelPkce()}>
                Cancel browser sign-in
              </Button>
            ) : (
              <Button
                type="button"
                variant="secondary"
                size="md"
                loading={maple.busy}
                onClick={() => void maple.pkceSignIn()}
              >
                Sign in on mapleclient.net
              </Button>
            )}
            <Button type="button" variant="secondary" size="md" onClick={() => void api.openWebsite().catch(() => {})}>
              Open mapleclient.net
            </Button>
          </div>
          {!msSignedIn && (
            <p className="muted small">
              Sign in with Microsoft above first for 1-click Maple connection.
            </p>
          )}
          <form className="row" onSubmit={submitCode}>
            <input
              type="text"
              aria-label="Maple launcher link code"
              placeholder="Paste PKCE handoff code (if finishing manually)"
              value={code}
              onChange={(e) => setCode(e.target.value)}
            />
            <Button type="submit" variant="secondary" size="md" loading={maple.busy} disabled={!code.trim()}>
              Connect Maple account
            </Button>
          </form>
        </div>
      ) : (
        <div className="maple-account-details">
          <dl className="account-details">
            <div>
              <dt>Maple User</dt>
              <dd>
                <MapleIdentityTag
                  name={snap.username ?? snap.accountId ?? "Player"}
                  rank={rank}
                  badge={equippedBadge}
                  large
                />
                <span className="maple-badges-row">
                  <Badge tone="neutral">{rank.label}</Badge>
                  {snap.verifiedBadge && (
                    <Badge tone="good">
                      <CheckIcon /> Verified player
                    </Badge>
                  )}
                </span>
              </dd>
            </div>
            {snap.accountId && (
              <div>
                <dt>Maple Account ID</dt>
                <dd className="mono">{snap.accountId}</dd>
              </div>
            )}
            <div>
              <dt>Maple+</dt>
              <dd>
                {plusActive
                  ? `Active${plusPlan ? ` (${plusPlan})` : ""}${plusExpiry ? ` · expires ${plusExpiry}` : ""}`
                  : plusExpired
                    ? `Expired${plusExpiry ? ` (${plusExpiry})` : ""}`
                    : "Free tier"}
              </dd>
            </div>
            <div>
              <dt>Minecraft Verification</dt>
              <dd>
                {snap.minecraftVerified
                  ? `Verified${snap.minecraftUuid ? ` (${formatUuid(snap.minecraftUuid)})` : " Java Edition profile"}`
                  : "Not verified yet"}
              </dd>
            </div>
            <div>
              <dt>Discord Account</dt>
              <dd>
                {snap.discord.linked
                  ? `Linked (${snap.discord.username ?? snap.discord.discordId ?? "Discord user"})`
                  : "Not linked"}
              </dd>
            </div>
          </dl>

          <div className="maple-badges-section">
            <p className="field-label">Badges (1 equipped at a time)</p>
            {ownedBadges.length === 0 ? (
              <p className="muted small">
                No badges earned yet. Partner, event, and creator badges appear here after backend verification.
              </p>
            ) : (
              <div className="badge-grid">
                {ownedBadges.map((b) => (
                  <div key={b.id} className={`badge-slot-card ${b.equipped ? "is-equipped" : ""}`}>
                    <div className="badge-slot-meta">
                      <span className="badge-slot-title">
                        {b.iconUrl && (
                          <img
                            src={b.iconUrl}
                            alt=""
                            aria-hidden="true"
                            className="maple-equipped-badge-icon"
                            draggable={false}
                          />
                        )}
                        <strong style={{ color: b.color }}>{b.label}</strong>
                      </span>
                      <span className="muted small">{b.category}</span>
                    </div>
                    <Button
                      type="button"
                      variant={b.equipped ? "secondary" : "primary"}
                      size="sm"
                      disabled={maple.busy}
                      onClick={() => void maple.equipBadge(b.equipped ? null : b.id)}
                    >
                      {b.equipped ? "Unequip" : "Equip"}
                    </Button>
                  </div>
                ))}
              </div>
            )}
          </div>

          <div className="row">
            <Button type="button" variant="secondary" size="sm" loading={maple.busy} onClick={() => void maple.refresh()}>
              <RefreshArrowIcon /> Sync account
            </Button>
            {!snap.minecraftVerified && msSignedIn && (
              <Button type="button" variant="primary" size="sm" loading={maple.busy} onClick={() => void maple.verifyMinecraft()}>
                Verify Microsoft account
              </Button>
            )}
            {!snap.discord.linked && (
              <Button type="button" variant="secondary" size="sm" loading={maple.busy} onClick={() => void maple.startDiscordLink()}>
                Link Discord
              </Button>
            )}
            <Button
              type="button"
              variant="secondary"
              size="sm"
              loading={maple.busy}
              onClick={() => void maple.refreshCosmetics()}
            >
              Refresh cosmetics
            </Button>
            <Button
              type="button"
              variant="secondary"
              size="sm"
              loading={maple.busy}
              onClick={() => {
                const next = !showSessions;
                setShowSessions(next);
                if (next) void maple.loadSessions();
              }}
            >
              {showSessions ? "Hide sessions" : "Active sessions"}
            </Button>
            <Button type="button" variant="secondary" size="sm" loading={maple.busy} onClick={() => void maple.syncSettings()}>
              Sync settings
            </Button>
            <Button type="button" variant="ghost" size="sm" loading={maple.busy} onClick={() => void maple.signOut()}>
              Disconnect
            </Button>
          </div>

          {showSessions && (
            <div className="maple-sessions">
              <p className="field-label">Active Launcher &amp; Mod Sessions</p>
              {maple.sessions.length === 0 ? (
                <p className="muted small">No active launcher sessions reported.</p>
              ) : (
                <ul className="account-list">
                  {maple.sessions.map((sess) => {
                    const isMod = sess.tokenScope.toLowerCase().startsWith("mod");
                    return (
                      <li key={sess.id} className={sess.current ? "on" : ""}>
                        <div className="account-list-text">
                          <strong>{sess.deviceLabel}</strong>
                          <span className="muted small">
                            {sess.tokenScope} · seen {sess.lastSeenAtIso}
                          </span>
                        </div>
                        {sess.current && <Badge tone="good">This device</Badge>}
                        {isMod && <Badge tone="info">Mod session</Badge>}
                        <Button
                          type="button"
                          variant="secondary"
                          size="sm"
                          disabled={maple.busy}
                          onClick={() => void maple.revokeSession(sess.id)}
                        >
                          Revoke
                        </Button>
                      </li>
                    );
                  })}
                </ul>
              )}
            </div>
          )}

          {snap.cosmetics.length > 0 && (
            <div className="maple-cosmetics">
              <p className="field-label">Maple Cosmetics</p>
              <ul className="account-list">
                {snap.cosmetics.map((c) => (
                  <li key={c.id} className={c.equipped ? "on" : ""}>
                    <div className="account-list-text">
                      <strong>{c.name}</strong>
                      <span className="muted small">{formatCosmeticKind(c.kind)}</span>
                    </div>
                    <Button
                      type="button"
                      variant={c.equipped ? "secondary" : "primary"}
                      size="sm"
                      disabled={maple.busy}
                      onClick={() => void maple.equipCosmetic(c.id, !c.equipped)}
                    >
                      {c.equipped ? "Unequip" : "Equip"}
                    </Button>
                  </li>
                ))}
              </ul>
            </div>
          )}
        </div>
      )}
    </Card>
  );
}

/** Microsoft sign-in, saved accounts, offline play guidance and credential handling. */
export function AccountsPage({
  data,
  onNavigate,
}: {
  data: AppData;
  onNavigate: (page: PageId, section?: string) => void;
}) {
  // Keep a stable reference so TypeScript can narrow the discriminated union.
  const accountState = data.account.state;
  const signedIn = accountState.phase === "signedIn";
  const instances = data.instances.status === "ready" ? data.instances.data : [];
  const playtime = summarizePlaytime(instances, data.playtime?.status === "ready" ? data.playtime.data : null);
  const playAs = usePlayAs();
  const [offlineName, setOfflineName] = useState(playAs.name);
  const [offlineError, setOfflineError] = useState<string | null>(null);
  const [offlineSaved, setOfflineSaved] = useState(false);

  return (
    <div className="page accounts-page">
      <header className="page-head accounts-page-head">
        <div>
          <p className="eyebrow">Identity</p>
          <h1>Accounts</h1>
          <p>Your Microsoft account is what Minecraft uses for skins, capes and online servers.</p>
        </div>
        <div className="page-actions">
          <div className={`account-connection-pill ${signedIn ? "is-connected" : "is-disconnected"}`}>
            <span className="account-connection-indicator" />
            {signedIn ? "Microsoft connected" : "No Microsoft account"}
          </div>
          {!signedIn && (
            <Button variant="primary" size="md" onClick={() => data.account.signIn()} icon={<PlusIcon />}>
              Add account
            </Button>
          )}
        </div>
      </header>

      <div className="accounts-grid">
        <div className="accounts-main">
          {accountState.phase === "signedIn" && (
            <ProfileCard player={accountState.profile} onNavigate={onNavigate} />
          )}
          {accountState.phase === "error" && (
            <div className="banner banner-bad" role="alert">
              <WarningIcon />
              <div>
                <strong>Sign-in problem</strong>
                <p>{accountState.message}</p>
              </div>
            </div>
          )}
          <MapleEcosystemCard data={data} />
          <SavedAccounts data={data} />
          <AccountPanel account={data.account} />
        </div>

        <aside className="accounts-side" aria-label="Account information">
          <Card title="Playtime overview" icon={<ClockIcon />} description="Tracked across every instance on this PC.">
            <dl className="account-details">
              <div>
                <dt>Total playtime</dt>
                <dd>{formatPlaytime(playtime.totalMs)}</dd>
              </div>
              <div>
                <dt>Sessions launched</dt>
                <dd>{playtime.totalSessions}</dd>
              </div>
              <div>
                <dt>Active instances</dt>
                <dd>{playtime.activeInstances}</dd>
              </div>
            </dl>
          </Card>

          <Card title="Offline play" icon={<UserIcon />}>
            <p className="muted small">Play singleplayer or offline-mode servers with any name, no account needed.</p>
            <form
              className="field"
              onSubmit={(e) => {
                e.preventDefault();
                const trimmed = offlineName.trim();
                const problem = usernameError(trimmed);
                if (problem) {
                  setOfflineError(problem);
                  return;
                }
                setOfflineError(null);
                playAs.useOffline(trimmed);
                setOfflineSaved(true);
                window.setTimeout(() => setOfflineSaved(false), 1800);
              }}
            >
              <label htmlFor="accounts-offline-name">Offline player name</label>
              <div className="row">
                <input
                  id="accounts-offline-name"
                  type="text"
                  maxLength={16}
                  autoComplete="off"
                  spellCheck={false}
                  placeholder="Steve"
                  value={offlineName}
                  onChange={(e) => {
                    setOfflineName(e.target.value);
                    setOfflineError(null);
                    setOfflineSaved(false);
                  }}
                />
                <button type="submit" className="btn btn-small">
                  Use offline name
                </button>
              </div>
              {offlineError && <p className="error-text" role="alert">{offlineError}</p>}
              {offlineSaved && <p className="ok-text" role="status">Offline name updated.</p>}
            </form>
            <button type="button" className="btn" onClick={() => onNavigate("versions")}>
              <PlayArrowIcon />
              Choose a player name
            </button>
          </Card>

          <Card title="Your sign-in is protected" icon={<ShieldIcon />}>
            <p className="muted small">
              You sign in on Microsoft's own page; Maple never sees your password. Each account's sign-in token is
              kept in Windows Credential Manager, never in a settings file.
            </p>
          </Card>
        </aside>
      </div>
    </div>
  );
}
