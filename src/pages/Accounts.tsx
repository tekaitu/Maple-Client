import type { PageId } from "../components/Navigation";
import { AccountPanel } from "../components/AccountPanel";
import { PageHeading, StatusPill } from "../components/LauncherDesign";
import { CharacterPreview } from "../components/CharacterPreview";
import {
  CheckIcon,
  ClockIcon,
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
import { api, errorMessage } from "../api/client";
import { notify } from "../core/notifications";
import { Badge, Banner, Card } from "../components/ui";
import type { AppData } from "../hooks/useAppData";
import { useState, type FormEvent } from "react";
import { usernameError } from "../core/game";
import { formatPlaytime, summarizePlaytime } from "../core/instances";
import { usePlayerAppearance } from "../hooks/useAppearance";
import { usePlayAs } from "../hooks/usePlayAs";
import {
  formatCosmeticKind,
  isEntitlementExpired,
  isMaplePlusActive,
  normalizeMapleBadges,
} from "../core/maplePlatform";
import { formatPlaytimeLocalized, useTranslation } from "../i18n";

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
              <dt>Cape</dt>
              <dd>{character?.cape ? "Equipped on your account" : "None equipped"}</dd>
            </div>
            <div>
              <dt>Skin</dt>
              <dd>{character ? "Loaded from your account" : appearance.loading ? "Loading…" : "Unavailable"}</dd>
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
          </div>
        </div>
      </div>
    </Card>
  );
}

/** Every account saved on this PC, with a way to switch or forget each one. */
function SavedAccounts({ data }: { data: AppData }) {
  const account = data.account;
  const playAs = usePlayAs();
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
                  onClick={() => {
                    account.switchAccount(entry.id);
                    playAs.useMicrosoft();
                  }}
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

/** Authoritative Maple account: Maple+, Shards, cosmetics, Discord linking, Role/Partner badges, active sessions, and Minecraft verification. */
function MapleEcosystemCard({ data }: { data: AppData }) {
  const maple = data.maple;
  const snap = maple?.snapshot;
  const [code, setCode] = useState("");
  const [showTx, setShowTx] = useState(false);
  const [showSessions, setShowSessions] = useState(false);

  if (!maple) return null;

  const plusActive = isMaplePlusActive(snap);
  const plusExpired = isEntitlementExpired(snap);
  const plusPlan = snap?.maplePlusPlanId ?? snap?.entitlement.planId ?? null;
  const plusExpiry = snap?.maplePlusExpiresAtIso ?? snap?.entitlement.expiresAt ?? null;
  const badges = normalizeMapleBadges(
    snap?.role,
    snap?.badges,
    Boolean(snap?.signedIn),
    snap?.badgeDetails,
  );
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
      title="Maple Account"
      icon={<SparkIcon />}
      description="Sync Shards, cosmetics, Discord linking, and Friends across Maple Client."
      action={
        <Badge tone={snap?.signedIn ? (plusActive ? "good" : "info") : "neutral"}>
          {snap?.signedIn ? (plusActive ? "Maple+" : "Connected") : "Not connected"}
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
            Signing in with Microsoft automatically connects your account to Maple Friends, cosmetics, and Maple+.
            Sign in below if you want to link your mapleclient.net session directly.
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
            <Button
              type="button"
              variant="secondary"
              size="md"
              onClick={() =>
                void api.openWebsite().catch((error: unknown) =>
                  notify({ title: "Could not open the Maple website", body: errorMessage(error), tone: "bad", category: "system" }),
                )
              }
            >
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
              placeholder="Paste sign-in code (if finishing manually)"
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
                <strong>{snap.username ?? snap.accountId ?? "Player"}</strong>
                <span className="maple-badges-row">
                  {snap.verifiedBadge && (
                    <Badge tone="good">
                      <CheckIcon /> Verified player
                    </Badge>
                  )}
                  {badges.map((b) => (
                    <Badge key={b.id} tone={b.tone} className={b.variantClass}>
                      {b.label}
                    </Badge>
                  ))}
                </span>
              </dd>
            </div>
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
              <dt>Maple Shards</dt>
              <dd className="mono">
                {snap.shardsBalance} Shards
                {(snap.pendingShardsBalance ?? 0) > 0 && (
                  <span className="muted small"> (+{snap.pendingShardsBalance} pending)</span>
                )}
              </dd>
            </div>
            <div>
              <dt>Minecraft Profile</dt>
              <dd>{snap.minecraftVerified ? "Connected to Java Edition" : "Needs Microsoft refresh"}</dd>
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

          <div className="row">
            <Button type="button" variant="secondary" size="sm" loading={maple.busy} onClick={() => void maple.refresh()}>
              <RefreshArrowIcon /> Sync account
            </Button>
            {!snap.minecraftVerified && msSignedIn && (
              <Button type="button" variant="primary" size="sm" loading={maple.busy} onClick={() => void maple.verifyMinecraft()}>
                Refresh Microsoft link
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
                const next = !showTx;
                setShowTx(next);
                if (next) void maple.loadTransactions();
              }}
            >
              {showTx ? "Hide Shards history" : "Shards history"}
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

          {showTx && (
            <div className="maple-transactions">
              <p className="field-label">Recent Shards transactions</p>
              {maple.transactions.length === 0 ? (
                <p className="muted small">No Shards transactions recorded yet.</p>
              ) : (
                <ul className="muted small">
                  {maple.transactions.slice(0, 10).map((t) => (
                    <li key={t.id}>
                      <strong className="mono">{t.amount >= 0 ? `+${t.amount}` : t.amount} Shards</strong> · {t.reason} (
                      <span className="mono">{t.createdAt}</span>)
                    </li>
                  ))}
                </ul>
              )}
            </div>
          )}

          {showSessions && (
            <div className="maple-sessions">
              <p className="field-label">Active Launcher Sessions</p>
              {maple.sessions.length === 0 ? (
                <p className="muted small">No active launcher sessions reported.</p>
              ) : (
                <ul className="account-list">
                  {maple.sessions.map((sess) => (
                    <li key={sess.id} className={sess.current ? "on" : ""}>
                      <div className="account-list-text">
                        <strong>{sess.deviceLabel}</strong>
                        <span className="muted small">
                          Active session · {sess.lastSeenAtIso}
                        </span>
                      </div>
                      {sess.current && <Badge tone="good">This device</Badge>}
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
                  ))}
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
  const { t, lang } = useTranslation();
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
      <PageHeading
        className="page-head accounts-page-head"
        eyebrow={t("accounts.eyebrowIdentity")}
        title={t("accounts.title")}
        description={t("accounts.subtitle")}
        actions={
          <>
            <StatusPill tone={signedIn ? "good" : "neutral"} className="account-connection-pill">
              <span className="account-connection-indicator" />
              {signedIn ? t("accounts.microsoftConnected") : t("accounts.noMicrosoftAccount")}
            </StatusPill>
            {!signedIn && (
              <Button variant="primary" size="md" onClick={() => data.account.signIn()} icon={<PlusIcon />}>
                {t("accounts.addAccount")}
              </Button>
            )}
          </>
        }
      />

      <div className="accounts-grid">
        <div className="accounts-main">
          {accountState.phase === "signedIn" && (
            <ProfileCard player={accountState.profile} onNavigate={onNavigate} />
          )}
          {accountState.phase === "error" && (
            <div className="banner banner-bad" role="alert">
              <WarningIcon />
              <div>
                <strong>{t("accounts.signInProblem")}</strong>
                <p>{accountState.message}</p>
              </div>
            </div>
          )}
          <MapleEcosystemCard data={data} />
          <SavedAccounts data={data} />
          <AccountPanel account={data.account} />
        </div>

        <aside className="accounts-side" aria-label="Account information">
          <Card title={t("accounts.playtimeCardTitle")} icon={<ClockIcon />} description={t("playtime.totalAcrossGames")}>
            <div className="playtime-summary-grid">
              <div className="playtime-stat-box">
                <small>{t("playtime.totalLabel")}</small>
                <strong className="mono">{formatPlaytimeLocalized(playtime.totalMs, lang)}</strong>
              </div>
              {data.selection.instance && (
                <div className="playtime-stat-box">
                  <small>{t("playtime.thisInstanceLabel")} ({data.selection.instance.name})</small>
                  <strong className="mono">{formatPlaytime(data.selection.instance.playTimeMs ?? 0)}</strong>
                </div>
              )}
              <div className="playtime-stat-box">
                <small>{t("playtime.sessionsLabel", { count: playtime.totalSessions })}</small>
                <strong className="mono">{playtime.totalSessions}</strong>
              </div>
              <div className="playtime-stat-box">
                <small>Active instances</small>
                <strong className="mono">{playtime.activeInstances}</strong>
              </div>
            </div>
            {playtime.archivedMs > 0 && (
              <p className="muted small" style={{ marginTop: 8 }}>
                {t("playtime.archivedHint", { duration: formatPlaytime(playtime.archivedMs) })}
              </p>
            )}
            {(data.playtime?.status === "ready" && (data.playtime.data.recoveredCrashMs ?? 0) > 0) && (
              <p className="muted small" style={{ marginTop: 6 }}>
                {t("playtime.crashRecoveredNotice")}
              </p>
            )}
            <p className="muted small" style={{ marginTop: 8 }}>
              {signedIn ? "Synced to your Microsoft account" : "Sign in with Microsoft to link your playtime across sessions."}
            </p>
            <p className="muted small" style={{ marginTop: 4 }}>
              {t("playtime.syncStatusLocal")}
            </p>
          </Card>

          <Card title={t("accounts.supportCardTitle")} icon={<ShieldIcon />} description={t("support.subtitle")}>
            <button type="button" className="btn" onClick={() => onNavigate("settings", "support")}>
              <ShieldIcon />
              {t("common.openSupport")}
            </button>
          </Card>

          <Card title={t("accounts.offlinePlayTitle")} icon={<UserIcon />}>
            <p className="muted small">{t("accounts.offlinePlayBody")}</p>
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
              <label htmlFor="accounts-offline-name">{t("accounts.offlineNameLabel")}</label>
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
                  {t("accounts.useOfflineName")}
                </button>
              </div>
              {offlineError && <p className="error-text" role="alert">{offlineError}</p>}
              {offlineSaved && <p className="ok-text" role="status">{t("accounts.offlineUpdated")}</p>}
            </form>
            <button type="button" className="btn" onClick={() => onNavigate("versions")}>
              <PlayArrowIcon />
              {t("accounts.choosePlayerName")}
            </button>
          </Card>

          <Card title={t("accounts.protectedTitle")} icon={<ShieldIcon />}>
            <p className="muted small">{t("accounts.protectedBody")}</p>
          </Card>
        </aside>
      </div>
    </div>
  );
}
