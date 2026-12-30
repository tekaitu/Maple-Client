import { ShardIcon } from "../components/ShardIcon";
import type { PageId } from "../components/Navigation";
import { AccountPanel } from "../components/AccountPanel";
import { PlayerStage } from "../components/PlayerStage";
import { capeActor, skinActor } from "../cosmetics/assets";
import { Icon } from "../components/Icon";
import { Button } from "../components/Button";
import { PlaytimeCard } from "../components/PlaytimeCard";
import { SkinHead } from "../components/SkinHead";
import { api, errorMessage } from "../api/client";
import { notify } from "../core/notifications";
import { Badge, Banner, Card, PageHeader, Spinner } from "../components/ui";
import type { AppData } from "../hooks/useAppData";
import { useCallback, useState, type FormEvent } from "react";
import { usernameError } from "../core/game";
import { usePlayerAppearance } from "../hooks/useAppearance";
import { usePlayAs } from "../hooks/usePlayAs";
import {
  isEntitlementExpired,
  isMaplePlusActive,
  normalizeMapleBadges,
} from "../core/maplePlatform";
import { useTranslation } from "../i18n";

/** The signed-in Minecraft account: how it looks in the game, and what can be done with it. */
function ProfileCard({ data, player, onNavigate }: {
  data: AppData;
  player: { name: string; id: string };
  onNavigate: (page: PageId) => void;
}) {
  const { t } = useTranslation();
  const { appearance, loading, error, reload } = usePlayerAppearance(player.id);
  const { state } = data.account;
  const skin = appearance?.skin ?? null;
  const model = appearance?.model ?? "classic";
  const cape = appearance?.cape ?? null;
  const load = useCallback(
    async () => (skin ? Promise.all([skinActor(skin, model), ...(cape ? [capeActor(cape)] : [])]) : []),
    [skin, model, cape],
  );
  return (
    <section className="card id-card" aria-labelledby="id-card-name">
      <div className="id-card-stage">
        {skin ? (
          <PlayerStage load={load} label={t("skins.previewAria")} turn={28} plays={false} />
        ) : (
          <div className="stage-message">{loading ? <Spinner label={t("stage.loading")} /> : <Icon name="singleplayer" size={32} />}</div>
        )}
      </div>
      <div className="id-card-text">
        <h2 id="id-card-name">{player.name}</h2>
        <p>{t("profile.microsoft")}</p>
        {error && !loading && <p role="alert">{t("skins.appearanceFailed")} {error}</p>}
        {state.phase === "signedIn" && state.note && <p>{state.note}</p>}
        <div className="row">
          <Button variant="primary" onClick={() => onNavigate("skins")}>
            {t("profile.changeSkin")}
          </Button>
          <Button onClick={() => onNavigate("capes")}>{t("nav.capes")}</Button>
          <Button onClick={() => onNavigate("closet")}>{t("nav.closet")}</Button>
          <Button variant="ghost" icon={<Icon name="refresh" />} loading={loading} onClick={reload}>
            Refresh profile
          </Button>
        </div>
      </div>
    </section>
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
      icon={<Icon name="singleplayer" />}
      description="Switch without signing in again."
      action={
        <Button variant="secondary" size="sm" icon={<Icon name="add" />} onClick={() => account.signIn()}>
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
  const { lang } = useTranslation();
  const maple = data.maple;
  const snap = maple?.snapshot;
  const [code, setCode] = useState("");
  const [showTx, setShowTx] = useState(false);
  const [showSessions, setShowSessions] = useState(false);

  if (!maple) return null;

  const plusActive = isMaplePlusActive(snap);
  const plusExpired = isEntitlementExpired(snap);
  const plusPlan = snap?.maplePlusPlanId ?? snap?.entitlement.planId ?? null;
  const plusExpiryAt = Date.parse(snap?.maplePlusExpiresAtIso ?? snap?.entitlement.expiresAt ?? "");
  const plusExpiry = Number.isNaN(plusExpiryAt) ? null : new Date(plusExpiryAt).toLocaleDateString(lang, { dateStyle: "medium" });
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
      title="Maple account"
      icon={<Icon name="sparkles" />}
      description="Shards, cosmetics and friends belong to it."
      action={
        <Badge tone={snap?.signedIn ? "good" : "neutral"}>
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
              <dt>Maple name</dt>
              <dd>
                <strong>{snap.username ?? snap.accountId ?? "Player"}</strong>
                <span className="maple-badges-row">
                  {snap.verifiedBadge && (
                    <Badge tone="good">
                      <Icon name="check" /> Verified player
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
                  ? `Active${plusPlan ? ` (${plusPlan})` : ""}${plusExpiry ? `, expires ${plusExpiry}` : ""}`
                  : plusExpired
                    ? `Expired${plusExpiry ? ` (${plusExpiry})` : ""}`
                    : "Not active"}
              </dd>
            </div>
            <div>
              <dt>Shards</dt>
              <dd className="shard-count">
                <ShardIcon size={18} />
                {snap.shardsBalance.toLocaleString("en")}
                {(snap.pendingShardsBalance ?? 0) > 0 && (
                  <span className="muted small"> (+{snap.pendingShardsBalance} pending)</span>
                )}
              </dd>
            </div>
            <div>
              <dt>Minecraft profile</dt>
              <dd>{snap.minecraftVerified ? "Connected to Java Edition" : "Needs Microsoft refresh"}</dd>
            </div>
            <div>
              <dt>Discord</dt>
              <dd>
                {snap.discord.linked
                  ? `Linked (${snap.discord.username ?? snap.discord.discordId ?? "Discord user"})`
                  : "Not linked"}
              </dd>
            </div>
          </dl>

          <div className="row">
            <Button type="button" variant="secondary" size="sm" loading={maple.busy} onClick={() => void maple.refresh()} icon={<Icon name="refresh" />}>
              Sync account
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
                      <strong className="mono">{t.amount >= 0 ? `+${t.amount}` : t.amount} Shards</strong>, {t.reason} (
                      <span>{new Date(t.createdAt).toLocaleString(lang)}</span>)
                    </li>
                  ))}
                </ul>
              )}
            </div>
          )}

          {showSessions && (
            <div className="maple-sessions">
              <p className="field-label">Active launcher sessions</p>
              {maple.sessions.length === 0 ? (
                <p className="muted small">No active launcher sessions reported.</p>
              ) : (
                <ul className="account-list">
                  {maple.sessions.map((sess) => (
                    <li key={sess.id} className={sess.current ? "on" : ""}>
                      <div className="account-list-text">
                        <strong>{sess.deviceLabel}</strong>
                        <span className="muted small">
                          Last seen {new Date(sess.lastSeenAtIso).toLocaleString(lang)}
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
  const { t } = useTranslation();
  // Keep a stable reference so TypeScript can narrow the discriminated union.
  const accountState = data.account.state;
  const signedIn = accountState.phase === "signedIn";
  const playAs = usePlayAs();
  const [offlineName, setOfflineName] = useState(playAs.name);
  const [offlineError, setOfflineError] = useState<string | null>(null);
  const [offlineSaved, setOfflineSaved] = useState(false);

  return (
    <div className="page accounts-page">
      <PageHeader
        title={t("accounts.title")}
        actions={
          !signedIn && (
              <Button variant="primary" size="md" onClick={() => data.account.signIn()} icon={<Icon name="add" />}>
                {t("accounts.addAccount")}
              </Button>
          )
        }
      >
        {t("accounts.subtitle")}
      </PageHeader>

      <div className="accounts-grid">
        <div className="accounts-main">
          {accountState.phase === "signedIn" && (
            <ProfileCard data={data} player={accountState.profile} onNavigate={onNavigate} />
          )}
          <MapleEcosystemCard data={data} />
          <SavedAccounts data={data} />
          {!signedIn && <AccountPanel account={data.account} />}
        </div>

        <aside className="accounts-side" aria-label="Account information">
          <PlaytimeCard data={data} />

          <Card title={t("accounts.supportCardTitle")} icon={<Icon name="shield" />} description={t("support.subtitle")}>
            <button type="button" className="btn" onClick={() => onNavigate("settings", "support")}>
              <Icon name="shield" />
              {t("common.openSupport")}
            </button>
          </Card>

          <Card title={t("accounts.offlinePlayTitle")} icon={<Icon name="singleplayer" />}>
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
          </Card>

          <Card title={t("accounts.protectedTitle")} icon={<Icon name="shield" />}>
            <p className="muted small">{t("accounts.protectedBody")}</p>
          </Card>
        </aside>
      </div>
    </div>
  );
}
