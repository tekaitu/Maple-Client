import { useEffect, useMemo, useRef, useState, type FormEvent, type KeyboardEvent, type MouseEvent, type ReactNode } from "react";
import type {
  DmConversation,
  DmMessage,
  DmPolicy,
  FriendRequestsPolicy,
  PresencePolicy,
  SocialFriend,
  SocialPlayerCard,
  SocialPresence,
  SocialPresenceStatus,
  SocialRelationship,
  SocialReportCategory,
} from "../api/types";
import { Button } from "../components/Button";
import { ContextMenu, type ContextMenuItem } from "../components/ContextMenu";
import { Select } from "../components/Select";
import {
  ChatIcon,
  CheckIcon,
  CloseIcon,
  CopyIcon,
  LeafIcon,
  RefreshArrowIcon,
  SearchIcon,
  ShieldIcon,
  UserIcon,
  UsersIcon,
  WarningIcon,
} from "../components/Icons";
import type { PageId } from "../components/Navigation";
import { SkinHead } from "../components/SkinHead";
import { FriendsEcosystemPanel } from "../components/FriendsEcosystemPanel";
import { Banner } from "../components/ui";
import { resolveMapleIdentityPresentation } from "../core/mapleIdentity";
import {
  MAX_DM_BODY_CHARS,
  MAX_REPORT_REASON_CHARS,
  MIN_REPORT_REASON_CHARS,
  createClientNonce,
  formatMessageTimestamp,
  formatPresenceDisplay,
  formatRelativeTime,
  groupFriends,
  validateDmBody,
  validateReportReason,
  type PresenceBucket,
} from "../core/social";
import { api, errorMessage } from "../api/client";
import { copyText } from "../core/clipboard";
import { notify, type NotificationTarget } from "../core/notifications";
import type { Account } from "../hooks/useAuth";
import type { MapleAccount } from "../hooks/useMapleAccount";
import type { SocialController } from "../hooks/useSocial";
import { useTranslation } from "../i18n";

type FriendsTab = "chat" | "recent" | "search" | "requests" | "blocked" | "privacy";

interface ReportDraft {
  targetUuid: string;
  targetName: string;
  conversationId: string | null;
  messageId: string | null;
  messageExcerpt: string | null;
}

function MaplePlayerName({
  player,
  heading = "strong",
}: {
  player: SocialPlayerCard;
  heading?: "strong" | "h2" | "h3";
}) {
  const pres = resolveMapleIdentityPresentation(player);
  const nameEl =
    heading === "h2" ? (
      <h2 className="fr-player-username">{player.username}</h2>
    ) : heading === "h3" ? (
      <h3 className="fr-player-username">{player.username}</h3>
    ) : (
      <strong className="fr-player-username">{player.username}</strong>
    );

  return (
    <span className="fr-player-name">
      <span className="fr-maple-icon" title={pres.iconTitle} style={{ color: pres.iconColorHex }}>
        {pres.iconAssetUrl ? (
          <img src={pres.iconAssetUrl} alt="" width={18} height={18} />
        ) : (
          <LeafIcon />
        )}
      </span>
      {nameEl}
      {pres.equippedBadge && (
        <span className="fr-equipped-badge" style={{ color: pres.equippedBadge.colorHex }}>
          {pres.equippedBadge.iconAssetUrl && (
            <img src={pres.equippedBadge.iconAssetUrl} alt="" width={13} height={13} />
          )}
          <span>{pres.equippedBadge.label}</span>
        </span>
      )}
    </span>
  );
}

function compactPresenceDetail(detail?: string | null): string | null {
  if (!detail) return null;
  const trimmed = detail.trim();
  if (!trimmed) return null;
  if (/^Playing on\s+/i.test(trimmed)) return trimmed;
  const afterDot = trimmed.match(/^(?:Away|Idle|DND|Online)\s*·\s*(.+)$/i);
  if (afterDot) return afterDot[1].trim();
  return null;
}

const BUCKET_LABEL: Record<PresenceBucket, string> = {
  online: "Online",
  away: "Away",
  idle: "Idle",
  dnd: "Do Not Disturb",
  offline: "Offline",
};

function PresenceDot({ bucket, label }: { bucket: PresenceBucket; label?: string }) {
  const tip = label ?? BUCKET_LABEL[bucket];
  return <span className={`fr-presence-dot is-${bucket}`} role="img" aria-label={tip} title={tip} />;
}

function FriendsEmpty({
  icon,
  title,
  body,
  action,
}: {
  icon: ReactNode;
  title: string;
  body: string;
  action?: ReactNode;
}) {
  return (
    <div className="fr-empty">
      <div className="fr-empty-icon" aria-hidden="true">
        {icon}
      </div>
      <h3>{title}</h3>
      <p className="muted">{body}</p>
      {action && <div className="fr-empty-action">{action}</div>}
    </div>
  );
}

export function FriendsPage({
  social,
  maple,
  account,
  pendingTarget,
  onConsumeTarget,
  onNavigate,
}: {
  social: SocialController;
  maple: MapleAccount;
  account?: Account;
  pendingTarget?: Extract<NotificationTarget, { page: "friends" }> | null;
  onConsumeTarget?: () => void;
  onNavigate: (page: PageId) => void;
}) {
  const { t } = useTranslation();
  const [tab, setTab] = useState<FriendsTab>("chat");
  const [rosterFilter, setRosterFilter] = useState<"all" | "online" | "offline">("all");
  const [friendFilter, setFriendFilter] = useState("");
  const [searchQuery, setSearchQuery] = useState("");
  const [searchResults, setSearchResults] = useState<SocialPlayerCard[]>([]);
  const [searchPresences, setSearchPresences] = useState<Record<string, SocialPresence>>({});
  const [relationships, setRelationships] = useState<Record<string, SocialRelationship>>({});
  const [searching, setSearching] = useState(false);
  const [searchError, setSearchError] = useState<string | null>(null);
  const [quickAddTarget, setQuickAddTarget] = useState("");

  const [composerBody, setComposerBody] = useState("");
  const [pendingNonce, setPendingNonce] = useState<string | null>(null);
  const [sendingDm, setSendingDm] = useState(false);

  const [inspectedPlayer, setInspectedPlayer] = useState<{
    player: SocialPlayerCard;
    sinceIso?: string;
    presenceDetail?: string;
    bucket?: PresenceBucket;
  } | null>(null);

  const [reportDraft, setReportDraft] = useState<ReportDraft | null>(null);
  const [reportCategory, setReportCategory] = useState<SocialReportCategory>("harassment");
  const [reportReason, setReportReason] = useState("");
  const [reportError, setReportError] = useState<string | null>(null);
  const [submittingReport, setSubmittingReport] = useState(false);

  const [confirmRemove, setConfirmRemove] = useState<SocialFriend | null>(null);
  const [privacySaved, setPrivacySaved] = useState(false);
  const [rowMenu, setRowMenu] = useState<{
    x: number;
    y: number;
    title: string;
    items: ContextMenuItem[];
  } | null>(null);

  const [privacyDraft, setPrivacyDraft] = useState<{
    friendRequestsPolicy: FriendRequestsPolicy;
    presencePolicy: PresencePolicy;
    dmPolicy: DmPolicy;
  }>({
    friendRequestsPolicy: "everyone",
    presencePolicy: "friends",
    dmPolicy: "friends",
  });

  useEffect(() => {
    if (!social.privacy) return;
    setPrivacyDraft({
      friendRequestsPolicy: (social.privacy.friendRequestsPolicy as FriendRequestsPolicy) || "everyone",
      presencePolicy: (social.privacy.presencePolicy as PresencePolicy) || "friends",
      dmPolicy: (social.privacy.dmPolicy as DmPolicy) || "friends",
    });
  }, [social.privacy]);

  const threadScrollRef = useRef<HTMLDivElement>(null);
  const prevScrollBottomRef = useRef<{ convId: string | null; count: number; loadingOlder: boolean }>({
    convId: null,
    count: 0,
    loadingOlder: false,
  });

  useEffect(() => {
    const el = threadScrollRef.current;
    if (!el) return;
    const prev = prevScrollBottomRef.current;
    const count = social.activeMessages.length;
    if (
      social.activeConversationId !== prev.convId ||
      (!prev.loadingOlder && count > prev.count)
    ) {
      el.scrollTop = el.scrollHeight;
    }
    prevScrollBottomRef.current = {
      convId: social.activeConversationId,
      count,
      loadingOlder: social.activeThreadState.loadingOlder,
    };
  }, [social.activeConversationId, social.activeMessages.length, social.activeThreadState.loadingOlder]);

  useEffect(() => {
    setComposerBody("");
    setPendingNonce(null);
  }, [social.activeConversationId]);

  useEffect(() => {
    if (!pendingTarget || !social.eligible) return;
    if (pendingTarget.tab === "requests") {
      setTab("requests");
    } else if (pendingTarget.tab === "find") {
      setTab("search");
    } else if (pendingTarget.tab === "recent") {
      setTab("recent");
    } else {
      setTab("chat");
    }
    if (pendingTarget.conversationId) {
      void social.selectConversation(pendingTarget.conversationId);
    } else if (pendingTarget.peerUuid) {
      void social.openConversationWith(pendingTarget.peerUuid);
    }
    onConsumeTarget?.();
  }, [pendingTarget, social, onConsumeTarget]);

  useEffect(() => {
    if (!inspectedPlayer && !confirmRemove && !reportDraft) return;
    const onKey = (e: globalThis.KeyboardEvent) => {
      if (e.key !== "Escape") return;
      e.preventDefault();
      if (reportDraft) setReportDraft(null);
      else if (confirmRemove) setConfirmRemove(null);
      else if (inspectedPlayer) setInspectedPlayer(null);
    };
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, [inspectedPlayer, confirmRemove, reportDraft]);

  const grouped = useMemo(
    () => groupFriends(social.friends, friendFilter),
    [social.friends, friendFilter],
  );
  const onlineCount = useMemo(
    () =>
      social.friends.filter((f) => {
        const b = formatPresenceDisplay(f.presence).bucket;
        return b !== "offline";
      }).length,
    [social.friends],
  );

  const activeConversation: DmConversation | null = useMemo(
    () => social.conversations.find((c) => c.id === social.activeConversationId) ?? null,
    [social.conversations, social.activeConversationId],
  );

  const activePresence = activeConversation ? formatPresenceDisplay(activeConversation.peerPresence) : null;

  const snap = maple.snapshot;
  const msSignedIn = account ? account.state.phase === "signedIn" : Boolean(snap?.signedIn);

  if (!social.eligible) {
    const signedIn = Boolean(snap?.signedIn);
    const verified = Boolean(snap?.minecraftVerified);

    let gateTitle = t("friends.gateSignInTitle");
    let gateBody = t("friends.gateSignInBody");
    let gateActions: ReactNode;

    if (!msSignedIn) {
      gateTitle = t("friends.gateSignInTitle");
      gateBody = t("friends.gateNoMsBody");
      gateActions = (
        <div className="fr-gate-actions">
          {account && (
            <Button variant="primary" size="lg" icon={<UserIcon />} onClick={() => account.signIn()}>
              {t("accountDrawer.signInWithMicrosoft")}
            </Button>
          )}
          <Button variant={account ? "secondary" : "primary"} size="lg" onClick={() => onNavigate("accounts")}>
            {t("common.openAccounts")}
          </Button>
        </div>
      );
    } else if (maple.busy && !signedIn) {
      gateTitle = t("friends.gateConnectingTitle");
      gateBody = t("friends.gateConnectingBody");
      gateActions = (
        <Button variant="secondary" size="md" loading loadingLabel={t("common.loading")}>
          {t("common.loading")}
        </Button>
      );
    } else if (!signedIn) {
      gateTitle = t("friends.gateRetryTitle");
      gateBody = maple.error || t("friends.gateRetryBody");
      gateActions = (
        <div className="fr-gate-actions">
          <Button
            variant="primary"
            size="lg"
            icon={<RefreshArrowIcon />}
            loading={maple.busy}
            onClick={() => void maple.restoreAccount()}
          >
            {t("friends.retryConnection")}
          </Button>
          <Button variant="secondary" size="lg" onClick={() => onNavigate("accounts")}>
            {t("common.openAccounts")}
          </Button>
        </div>
      );
    } else if (!verified) {
      gateTitle = t("friends.gateVerifyTitle");
      gateBody = t("friends.gateVerifyBody");
      gateActions = (
        <div className="fr-gate-actions">
          <Button
            variant="primary"
            size="lg"
            icon={<RefreshArrowIcon />}
            loading={maple.busy}
            onClick={() => void maple.verifyMinecraft()}
          >
            {t("friends.verifyMicrosoft")}
          </Button>
          <Button variant="secondary" size="lg" onClick={() => onNavigate("accounts")}>
            {t("common.openAccounts")}
          </Button>
        </div>
      );
    } else {
      gateTitle = t("friends.gateRetryTitle");
      gateBody = maple.error || t("friends.gateRetryBody");
      gateActions = (
        <Button
          variant="primary"
          size="lg"
          icon={<RefreshArrowIcon />}
          onClick={() => void maple.restoreAccount()}
        >
          {t("common.retry")}
        </Button>
      );
    }

    return (
      <div className="page fr-page">
        <div className="page-head">
          <div>
            <span className="section-kicker">SOCIAL</span>
            <h1>{t("friends.pageTitle")}</h1>
            <p className="muted">{t("friends.pageSubtitle")}</p>
          </div>
        </div>

        <div className="fr-gate-card">
          <FriendsEmpty icon={<UsersIcon />} title={gateTitle} body={gateBody} action={gateActions} />
        </div>
      </div>
    );
  }

  const runSearch = async (e?: FormEvent) => {
    if (e) e.preventDefault();
    const q = searchQuery.trim();
    if (q.length < 2) {
      setSearchError("Enter at least 2 characters of a Minecraft username.");
      return;
    }
    setSearching(true);
    setSearchError(null);
    try {
      const players = await social.searchPlayers(q);
      setSearchResults(players);
      const uuids = players.slice(0, 20).map((p) => p.minecraftUuid);
      const [relEntries, presenceRes] = await Promise.all([
        Promise.all(
          players.slice(0, 10).map(async (p) => {
            try {
              const rel = await social.getRelationship(p.minecraftUuid);
              return [p.minecraftUuid, rel] as const;
            } catch {
              return null;
            }
          }),
        ),
        uuids.length > 0 && typeof api.mapleSocialBatchPresence === "function"
          ? Promise.resolve(api.mapleSocialBatchPresence(uuids)).catch(() => null)
          : Promise.resolve(null),
      ]);
      setRelationships((prev) => {
        const next = { ...prev };
        for (const item of relEntries) {
          if (item) next[item[0]] = item[1];
        }
        return next;
      });
      if (presenceRes) {
        setSearchPresences((prev) => {
          const next = { ...prev, ...(presenceRes.presences ?? {}) };
          for (const item of presenceRes.items ?? []) {
            if (item?.minecraftUuid) {
              next[item.minecraftUuid] = item;
            }
          }
          return next;
        });
      }
    } catch (err) {
      setSearchError(err instanceof Error ? err.message : String(err));
    } finally {
      setSearching(false);
    }
  };

  const handleQuickAdd = async (e: FormEvent) => {
    e.preventDefault();
    const target = quickAddTarget.trim();
    if (!target) return;
    const ok = await social.sendFriendRequest(target);
    if (ok) {
      setQuickAddTarget("");
    }
  };

  const handleOpenChat = async (targetUuid: string) => {
    const conv = await social.openConversationWith(targetUuid);
    if (conv) {
      setTab("chat");
    }
  };

  const handleSendDm = async (e?: FormEvent) => {
    if (e) e.preventDefault();
    if (!activeConversation || sendingDm) return;
    const check = validateDmBody(composerBody);
    if (!check.ok) {
      return;
    }
    const nonce = pendingNonce ?? createClientNonce();
    setPendingNonce(nonce);
    setSendingDm(true);
    const ok = await social.sendDirectMessage(activeConversation.id, composerBody, nonce);
    setSendingDm(false);
    if (ok) {
      setComposerBody("");
      setPendingNonce(null);
    }
  };

  const handleComposerKeyDown = (e: KeyboardEvent<HTMLTextAreaElement>) => {
    if (e.key === "Enter" && !e.shiftKey) {
      e.preventDefault();
      void handleSendDm();
    }
  };

  const openReportModal = (draft: ReportDraft) => {
    setReportDraft(draft);
    setReportCategory("harassment");
    setReportReason("");
    setReportError(null);
  };

  const handleSubmitReport = async (e: FormEvent) => {
    e.preventDefault();
    if (!reportDraft || submittingReport) return;
    const check = validateReportReason(reportReason);
    if (!check.ok) {
      setReportError(check.error);
      return;
    }
    setSubmittingReport(true);
    setReportError(null);
    const created = await social.submitReport({
      reportedTarget: reportDraft.targetUuid,
      category: reportCategory,
      reason: check.reason,
      conversationId: reportDraft.conversationId,
      messageId: reportDraft.messageId,
    });
    setSubmittingReport(false);
    if (created) {
      setReportDraft(null);
      setReportReason("");
    } else if (social.error) {
      setReportError(social.error);
    }
  };

  const openPlayerContextMenu = (
    event: MouseEvent<HTMLElement>,
    opts: {
      player: SocialPlayerCard;
      sinceIso?: string;
      presenceDetail?: string;
      bucket?: PresenceBucket;
      friend?: SocialFriend;
      conversationId?: string | null;
    },
  ) => {
    event.preventDefault();
    const { player } = opts;
    const friend =
      opts.friend ?? social.friends.find((f) => f.player.minecraftUuid === player.minecraftUuid);
    const items: ContextMenuItem[] = [
      {
        label: "Open chat",
        icon: <ChatIcon />,
        onSelect: () => void handleOpenChat(player.minecraftUuid),
      },
      {
        label: "View profile",
        icon: <UserIcon />,
        onSelect: () => {
          setInspectedPlayer({
            player,
            sinceIso: opts.sinceIso ?? friend?.sinceIso,
            presenceDetail: opts.presenceDetail,
            bucket: opts.bucket,
          });
        },
      },
      {
        label: "Copy username",
        icon: <CopyIcon />,
        onSelect: () =>
          void copyText(player.username).then(
            () => notify({ title: "Username copied", body: player.username, tone: "good", category: "friends" }),
            (error: unknown) => notify({ title: "Could not copy username", body: errorMessage(error), tone: "bad", category: "friends" }),
          ),
      },
      ...(friend
        ? [
            {
              label: "Remove friend",
              icon: <CloseIcon />,
              tone: "danger" as const,
              dividerBefore: true,
              onSelect: () => setConfirmRemove(friend),
            },
          ]
        : []),
      {
        label: "Block player",
        icon: <ShieldIcon />,
        tone: "danger",
        dividerBefore: !friend,
        onSelect: () => void social.blockPlayer(player.minecraftUuid),
      },
      {
        label: "Report player",
        icon: <WarningIcon />,
        tone: "danger",
        onSelect: () =>
          openReportModal({
            targetUuid: player.minecraftUuid,
            targetName: player.username,
            conversationId: opts.conversationId ?? null,
            messageId: null,
            messageExcerpt: null,
          }),
      },
    ];
    setRowMenu({
      x: event.clientX,
      y: event.clientY,
      title: player.username,
      items,
    });
  };

  const renderFriendGroup = (
    title: string,
    list: SocialFriend[],
    bucket: PresenceBucket,
  ) => {
    if (list.length === 0) return null;
    return (
      <section className="fr-group" aria-label={title}>
        <header className="fr-group-head">
          <PresenceDot bucket={bucket} />
          <span>{title}</span>
          <small className="mono">{list.length}</small>
        </header>
        <div className="fr-friend-list">
          {list.map((friend) => {
            const p = formatPresenceDisplay(friend.presence);
            const convForFriend = social.conversations.find(
              (c) => c.peerUuid === friend.player.minecraftUuid,
            );
            const isSelected = Boolean(
              convForFriend && convForFriend.id === social.activeConversationId,
            );
            return (
              <div
                key={friend.friendshipId}
                className={`fr-friend-row ${isSelected ? "is-selected" : ""}`.trim()}
                onContextMenu={(event) =>
                  openPlayerContextMenu(event, {
                    player: friend.player,
                    sinceIso: friend.sinceIso,
                    presenceDetail: p.detail,
                    bucket: p.bucket,
                    friend,
                    conversationId: convForFriend?.id ?? null,
                  })
                }
              >
                <button
                  type="button"
                  className="fr-friend-main"
                  onClick={() => void handleOpenChat(friend.player.minecraftUuid)}
                  aria-label={`Open chat with ${friend.player.username}`}
                >
                  <div className="fr-avatar-wrap">
                    <SkinHead
                      uuid={friend.player.minecraftUuid}
                      name={friend.player.username}
                      skinUrl={friend.player.skinUrl ?? undefined}
                      size={40}
                    />
                    <span
                      className={`fr-avatar-status is-${p.bucket}`}
                      role="img"
                      aria-label={p.detail}
                      title={p.detail}
                    />
                  </div>
                  <div className="fr-friend-copy">
                    <div className="fr-friend-top">
                      <MaplePlayerName player={friend.player} />
                      {convForFriend && convForFriend.unreadCount > 0 && (
                        <span className="fr-unread-count mono">{convForFriend.unreadCount}</span>
                      )}
                    </div>
                    {compactPresenceDetail(p.detail) && (
                      <span className="fr-presence-text">{compactPresenceDetail(p.detail)}</span>
                    )}
                  </div>
                </button>
                <div className="fr-friend-actions">
                  <button
                    type="button"
                    className="fr-row-action"
                    aria-label={`Inspect ${friend.player.username}`}
                    title="View profile"
                    onClick={() => {
                      setInspectedPlayer({
                        player: friend.player,
                        sinceIso: friend.sinceIso,
                        presenceDetail: p.detail,
                        bucket: p.bucket,
                      });
                    }}
                  >
                    <UserIcon />
                  </button>
                </div>
              </div>
            );
          })}
        </div>
      </section>
    );
  };

  const dmValidationError = composerBody.trim()
    ? (() => {
        const res = validateDmBody(composerBody);
        return res.ok ? null : res.error;
      })()
    : null;

  return (
    <div className="page fr-page">
      <div className="page-head fr-head">
        <div>
          <span className="section-kicker">SOCIAL</span>
          <h1>{t("friends.pageTitle")}</h1>
          <p className="muted">
            {social.limitState.isUnlimited
              ? t("friends.limit.unlimitedLabel", { count: social.limitState.count })
              : social.limitState.limit
                ? t("friends.limit.freeCountOfMax", {
                    count: social.limitState.count,
                    limit: social.limitState.limit,
                  })
                : `${social.friends.length} ${social.friends.length === 1 ? "friend" : "friends"}`}
            {" · "}
            {onlineCount} active
            {social.unreadCount > 0 ? ` · ${social.unreadCount} unread` : ""}
          </p>
        </div>
        <div className="fr-head-actions">
          <div className="fr-status-control">
            <PresenceDot bucket={social.selfStatus} />
            <Select
              id="fr-self-status"
              ariaLabel="Your online status"
              value={social.selfStatus}
              options={[
                { value: "online", label: "Online" },
                { value: "away", label: "Away" },
                { value: "idle", label: "Idle" },
                { value: "dnd", label: "Do Not Disturb" },
                { value: "offline", label: "Offline" },
              ]}
              onChange={(next) => void social.setSelfStatus(next as SocialPresenceStatus)}
            />
          </div>
          <Button
            variant="secondary"
            size="md"
            icon={<RefreshArrowIcon />}
            loading={social.loading}
            loadingLabel={t("common.loading")}
            onClick={() => void social.refreshAll()}
          >
            Refresh
          </Button>
        </div>
      </div>

      {social.error && (
        <Banner tone="bad" title={social.lastErrorFriendLimit ? t("friends.limit.reachedTitle") : t("common.unknownError")}>
          <span>
            {social.lastErrorFriendLimit
              ? t("friends.limit.backendRejectedNotice")
              : social.error}
          </span>
          {social.lastErrorFriendLimit && (
            <Button
              variant="secondary"
              size="sm"
              onClick={() =>
                void api.openWebsite().catch((error: unknown) =>
                  notify({ title: "Could not open the Maple website", body: errorMessage(error), tone: "bad", category: "system" }),
                )
              }
            >
              {t("friends.limit.upgradeCta")}
            </Button>
          )}
          <Button variant="ghost" size="sm" onClick={social.clearError}>
            {t("common.close")}
          </Button>
        </Banner>
      )}

      {!social.limitState.isUnlimited && (social.limitState.atLimit || social.limitState.nearLimit) && (
        <Banner
          tone={social.limitState.atLimit ? "bad" : "warn"}
          title={
            social.limitState.atLimit
              ? t("friends.limit.reachedTitle")
              : t("friends.limit.nearLimitTitle", {
                  count: social.limitState.count,
                  limit: social.limitState.limit ?? 100,
                })
          }
        >
          <span>
            {social.limitState.atLimit
              ? t("friends.limit.reachedBody")
              : t("friends.limit.nearLimitBody")}
          </span>
          <Button
            variant="secondary"
            size="sm"
            onClick={() =>
              void api.openWebsite().catch((error: unknown) =>
                notify({ title: "Could not open the Maple website", body: errorMessage(error), tone: "bad", category: "system" }),
              )
            }
          >
            {t("friends.limit.upgradeCta")}
          </Button>
        </Banner>
      )}

      <div className="fr-tabs" role="tablist" aria-label="Friends sections">
        <button
          type="button"
          role="tab"
          aria-selected={tab === "chat"}
          className={`fr-tab ${tab === "chat" ? "is-active" : ""}`.trim()}
          onClick={() => setTab("chat")}
        >
          <UsersIcon />
          <span>{t("friends.tabs.friends")}</span>
          {onlineCount > 0 && <span className="fr-tab-count fr-tab-count-muted mono">{onlineCount}</span>}
        </button>
        <button
          type="button"
          role="tab"
          aria-selected={tab === "recent"}
          className={`fr-tab ${tab === "recent" ? "is-active" : ""}`.trim()}
          onClick={() => setTab("recent")}
        >
          <ChatIcon />
          <span>{t("friends.tabs.recent")}</span>
          {social.unreadCount > 0 && (
            <span className="fr-tab-count mono" aria-label={`${social.unreadCount} unread messages`}>
              {social.unreadCount}
            </span>
          )}
        </button>
        <button
          type="button"
          role="tab"
          aria-selected={tab === "search"}
          className={`fr-tab ${tab === "search" ? "is-active" : ""}`.trim()}
          onClick={() => setTab("search")}
        >
          <SearchIcon />
          <span>{t("friends.tabs.find")}</span>
        </button>
        <button
          type="button"
          role="tab"
          aria-selected={tab === "requests"}
          className={`fr-tab ${tab === "requests" ? "is-active" : ""}`.trim()}
          onClick={() => setTab("requests")}
        >
          <UsersIcon />
          <span>{t("friends.tabs.requests")}</span>
          {social.pendingIncomingCount > 0 && (
            <span className="fr-tab-count mono">{social.pendingIncomingCount}</span>
          )}
        </button>
        <button
          type="button"
          role="tab"
          aria-selected={tab === "blocked"}
          className={`fr-tab ${tab === "blocked" ? "is-active" : ""}`.trim()}
          onClick={() => setTab("blocked")}
        >
          <ShieldIcon />
          <span>{t("friends.tabs.blocked")}</span>
          {social.blocks.length > 0 && <span className="fr-tab-count mono">{social.blocks.length}</span>}
        </button>
        <button
          type="button"
          role="tab"
          aria-selected={tab === "privacy"}
          className={`fr-tab ${tab === "privacy" ? "is-active" : ""}`.trim()}
          onClick={() => setTab("privacy")}
        >
          <span>{t("friends.tabs.privacy")}</span>
        </button>
      </div>

      {(tab === "chat" || tab === "recent") && (
        <div className="fr-workspace">
          {tab === "recent" ? (
            <aside className="fr-roster" aria-label={t("friends.recentTitle")}>
              <div className="fr-roster-head">
                <h2>{t("friends.recentTitle")}</h2>
                <small className="mono muted">{social.conversations.length}</small>
              </div>
              {social.conversations.length === 0 ? (
                <div className="fr-roster-empty">
                  <p className="muted">{t("friends.recentEmptyBody")}</p>
                  <Button variant="secondary" size="sm" onClick={() => setTab("chat")}>
                    {t("friends.tabs.friends")}
                  </Button>
                </div>
              ) : (
                <div className="fr-conv-list">
                  {social.conversations.map((conv) => {
                    const p = formatPresenceDisplay(conv.peerPresence);
                    const active = conv.id === social.activeConversationId;
                    return (
                      <button
                        key={conv.id}
                        type="button"
                        className={`fr-conv-row ${active ? "is-active" : ""}`.trim()}
                        onClick={() => void social.selectConversation(conv.id)}
                        onContextMenu={(event) =>
                          openPlayerContextMenu(event, {
                            player: conv.peer,
                            presenceDetail: p.detail,
                            bucket: p.bucket,
                            conversationId: conv.id,
                          })
                        }
                      >
                        <div className="fr-avatar-wrap">
                          <SkinHead
                            uuid={conv.peer.minecraftUuid}
                            name={conv.peer.username}
                            skinUrl={conv.peer.skinUrl ?? undefined}
                            size={32}
                          />
                          <span className={`fr-avatar-status is-${p.bucket}`} aria-hidden="true" />
                        </div>
                        <div className="fr-conv-copy">
                          <div className="fr-conv-top">
                            <MaplePlayerName player={conv.peer} />
                            <small>{formatRelativeTime(conv.lastMessageAtIso || conv.updatedAtIso)}</small>
                          </div>
                          <div className="fr-conv-bottom">
                            <span className="fr-conv-preview">
                              {conv.lastMessagePreview || p.detail}
                            </span>
                            {conv.unreadCount > 0 && (
                              <span className="fr-unread-count mono">{conv.unreadCount}</span>
                            )}
                          </div>
                        </div>
                      </button>
                    );
                  })}
                </div>
              )}
            </aside>
          ) : (
            <aside className="fr-roster" aria-label="Online players and friends">
              <div className="fr-roster-search">
                <SearchIcon />
                <input
                  type="search"
                  aria-label="Filter friends"
                  placeholder={t("friends.searchRosterPlaceholder")}
                  value={friendFilter}
                  onChange={(e) => setFriendFilter(e.target.value)}
                />
              </div>

              <div className="fr-roster-filter" role="group" aria-label="Filter friends by status">
                {(
                  [
                    { id: "all", label: t("friends.filterAll") },
                    { id: "online", label: t("friends.filterOnline") },
                    { id: "offline", label: t("friends.filterOffline") },
                  ] as const
                ).map((item) => (
                  <button
                    key={item.id}
                    type="button"
                    className={`fr-filter-btn ${rosterFilter === item.id ? "is-active" : ""}`.trim()}
                    onClick={() => setRosterFilter(item.id)}
                  >
                    {item.label}
                  </button>
                ))}
              </div>

              {social.friends.length === 0 ? (
                <div className="fr-roster-empty">
                  <p className="muted">{t("friends.noFriendsTitle")}</p>
                  <Button variant="secondary" size="sm" onClick={() => setTab("search")}>
                    {t("friends.findPlayersCta")}
                  </Button>
                </div>
              ) : (
                <>
                  {rosterFilter !== "offline" && renderFriendGroup(t("friends.onlinePlayers"), grouped.online, "online")}
                  {rosterFilter !== "offline" && renderFriendGroup("Away", grouped.away, "away")}
                  {rosterFilter !== "offline" && renderFriendGroup("Idle", grouped.idle, "idle")}
                  {rosterFilter !== "offline" && renderFriendGroup("Do Not Disturb", grouped.dnd, "dnd")}
                  {rosterFilter !== "online" && renderFriendGroup(t("friends.offlineFriends"), grouped.offline, "offline")}
                  {((rosterFilter === "online" &&
                    grouped.online.length === 0 &&
                    grouped.away.length === 0 &&
                    grouped.idle.length === 0 &&
                    grouped.dnd.length === 0) ||
                    (rosterFilter === "offline" && grouped.offline.length === 0) ||
                    (rosterFilter === "all" &&
                      grouped.online.length === 0 &&
                      grouped.away.length === 0 &&
                      grouped.idle.length === 0 &&
                      grouped.dnd.length === 0 &&
                      grouped.offline.length === 0)) && (
                    <p className="muted fr-filter-empty">
                      {friendFilter.trim()
                        ? `No friends match “${friendFilter}”.`
                        : "No friends in this status view."}
                    </p>
                  )}
                </>
              )}
            </aside>
          )}

          <section className="fr-chat-pane" aria-label="Direct messages">
            {!activeConversation ? (
              <div className="fr-chat-empty">
                <FriendsEmpty
                  icon={<ChatIcon />}
                  title="Select a friend to chat"
                  body="Pick a friend on the left or open any recent conversation to view message history and send 1-to-1 private messages."
                  action={
                    social.friends.length === 0 ? (
                      <Button variant="primary" size="md" onClick={() => setTab("search")}>
                        Search players
                      </Button>
                    ) : undefined
                  }
                />
              </div>
            ) : (
              <>
                <header className="fr-thread-head">
                  <div className="fr-thread-peer">
                    <div className="fr-avatar-wrap">
                      <SkinHead
                        uuid={activeConversation.peer.minecraftUuid}
                        name={activeConversation.peer.username}
                        skinUrl={activeConversation.peer.skinUrl ?? undefined}
                        size={44}
                      />
                      <span
                        className={`fr-avatar-status is-${activePresence?.bucket ?? "offline"}`}
                        role="img"
                        aria-label={activePresence?.detail ?? "Offline"}
                        title={activePresence?.detail ?? "Offline"}
                      />
                    </div>
                    <div>
                      <div className="fr-thread-name-row">
                        <MaplePlayerName player={activeConversation.peer} heading="h2" />
                        {compactPresenceDetail(activePresence?.detail) && (
                          <span className="fr-thread-status">
                            <PresenceDot
                              bucket={activePresence?.bucket ?? "offline"}
                              label={activePresence?.detail ?? "Offline"}
                            />
                            {compactPresenceDetail(activePresence?.detail)}
                          </span>
                        )}
                      </div>
                    </div>
                  </div>
                  <div className="fr-thread-actions">
                    <Button
                      variant="secondary"
                      size="sm"
                      onClick={() => {
                        setInspectedPlayer({
                          player: activeConversation.peer,
                          presenceDetail: activePresence?.detail,
                          bucket: activePresence?.bucket,
                        });
                      }}
                    >
                      Profile
                    </Button>
                    <Button
                      variant="secondary"
                      size="sm"
                      onClick={() =>
                        openReportModal({
                          targetUuid: activeConversation.peerUuid,
                          targetName: activeConversation.peer.username,
                          conversationId: activeConversation.id,
                          messageId: null,
                          messageExcerpt: null,
                        })
                      }
                    >
                      Report
                    </Button>
                  </div>
                </header>

                {social.activeThreadState.error && (
                  <div className="fr-thread-banner">
                    <Banner tone="warn" title="Messaging notice">
                      <span>{social.activeThreadState.error}</span>
                    </Banner>
                  </div>
                )}

                <div className="fr-thread-body" ref={threadScrollRef}>
                  {social.activeThreadState.hasMore && (
                    <div className="fr-load-older">
                      <Button
                        variant="secondary"
                        size="sm"
                        loading={social.activeThreadState.loadingOlder}
                        loadingLabel="Loading older…"
                        onClick={() => void social.loadOlderMessages(activeConversation.id)}
                      >
                        Load older messages
                      </Button>
                    </div>
                  )}

                  {social.activeThreadState.loading && social.activeMessages.length === 0 ? (
                    <div className="fr-thread-loading" role="status">
                      Loading conversation…
                    </div>
                  ) : social.activeMessages.length === 0 ? (
                    <div className="fr-thread-start">
                      <p className="muted">
                        No messages yet with <strong>{activeConversation.peer.username}</strong>.
                      </p>
                    </div>
                  ) : (
                    <div className="fr-messages">
                      {social.activeMessages.map((msg: DmMessage, index) => {
                        const mine = Boolean(social.selfUuid && msg.senderUuid === social.selfUuid);
                        const isLast = index === social.activeMessages.length - 1;
                        return (
                          <article
                            key={msg.id}
                            className={`fr-msg ${mine ? "is-mine" : "is-theirs"}`.trim()}
                          >
                            <div className="fr-msg-meta">
                              <strong>{mine ? "You" : activeConversation.peer.username}</strong>
                              <time dateTime={msg.createdAtIso}>
                                {formatMessageTimestamp(msg.createdAtIso)}
                              </time>
                              {!mine && (
                                <button
                                  type="button"
                                  className="fr-msg-report"
                                  aria-label={`Report message from ${activeConversation.peer.username}`}
                                  onClick={() =>
                                    openReportModal({
                                      targetUuid: activeConversation.peerUuid,
                                      targetName: activeConversation.peer.username,
                                      conversationId: activeConversation.id,
                                      messageId: msg.id,
                                      messageExcerpt: msg.body,
                                    })
                                  }
                                >
                                  Report
                                </button>
                              )}
                            </div>
                            <p className="fr-msg-body">{msg.body}</p>
                            {isLast && activeConversation.lastReadMessageId === msg.id && (
                              <span className="fr-read-receipt">
                                <CheckIcon />
                                <span>Read</span>
                              </span>
                            )}
                          </article>
                        );
                      })}
                    </div>
                  )}
                </div>

                <form className="fr-composer" onSubmit={(e) => void handleSendDm(e)}>
                  {!activeConversation.canSendDirectMessage ? (
                    <div className="fr-composer-disabled" role="status">
                      <WarningIcon />
                      <span>
                        {activeConversation.dmDisabledReason ||
                          "You cannot send direct messages to this player because of privacy or block settings."}
                      </span>
                    </div>
                  ) : (
                    <>
                      <div className="fr-composer-row">
                        <textarea
                          rows={2}
                          aria-label={`Message ${activeConversation.peer.username}`}
                          placeholder={`Message ${activeConversation.peer.username}…`}
                          value={composerBody}
                          onChange={(e) => setComposerBody(e.target.value)}
                          onKeyDown={handleComposerKeyDown}
                        />
                        <Button
                          type="submit"
                          variant="primary"
                          size="md"
                          disabled={!composerBody.trim() || Boolean(dmValidationError)}
                          loading={sendingDm}
                          loadingLabel="Sending…"
                        >
                          Send
                        </Button>
                      </div>
                      <div className="fr-composer-foot">
                        <span className={dmValidationError ? "fr-count-bad" : "muted"}>
                          {dmValidationError || "Press Enter to send · Shift+Enter for newline"}
                        </span>
                        <span className="mono muted">
                          {Array.from(composerBody).length}/{MAX_DM_BODY_CHARS}
                        </span>
                      </div>
                    </>
                  )}
                </form>
              </>
            )}
          </section>
        </div>
      )}

      {tab === "search" && (
        <div className="fr-panel">
          <div className="fr-search-grid">
            <form className="fr-search-bar" onSubmit={(e) => void runSearch(e)}>
              <SearchIcon />
              <input
                type="search"
                aria-label="Search Maple players by username"
                placeholder="Search Maple players by Minecraft username (at least 2 chars)…"
                value={searchQuery}
                onChange={(e) => setSearchQuery(e.target.value)}
              />
              <Button type="submit" variant="primary" size="md" loading={searching} loadingLabel="Searching…">
                Search
              </Button>
            </form>

            <form className="fr-quick-add" onSubmit={(e) => void handleQuickAdd(e)}>
              <input
                type="text"
                aria-label="Send friend request by Minecraft username"
                placeholder="Quick add by exact Minecraft username…"
                value={quickAddTarget}
                onChange={(e) => setQuickAddTarget(e.target.value)}
              />
              <Button
                type="submit"
                variant="secondary"
                size="md"
                disabled={!quickAddTarget.trim()}
                loading={social.busyAction?.startsWith("request:")}
              >
                Send request
              </Button>
            </form>
          </div>

          {searchError && (
            <Banner tone="warn" title="Search issue">
              <span>{searchError}</span>
            </Banner>
          )}

          {searchResults.length === 0 ? (
            <FriendsEmpty
              icon={<SearchIcon />}
              title="Find Maple players"
              body="Search by Minecraft username to view players and send a friend request."
            />
          ) : (
            <div className="fr-player-cards">
              {searchResults.map((player) => {
                const rel = relationships[player.minecraftUuid];
                const friendRecord = social.friends.find(
                  (f) => f.player.minecraftUuid === player.minecraftUuid,
                );
                const isFriend = rel?.status === "friends" || Boolean(friendRecord);
                const isBlocked = rel?.status === "blocked_by_viewer" || rel?.status === "blocked_by_target";
                const incoming = rel?.status === "incoming_request" ? rel : null;
                const outgoing = rel?.status === "outgoing_request" ? rel : null;
                const presence =
                  searchPresences[player.minecraftUuid] ?? friendRecord?.presence ?? null;
                const presDisplay = formatPresenceDisplay(presence);

                const refreshRel = async () => {
                  const nextRel = await social.getRelationship(player.minecraftUuid).catch(() => null);
                  if (nextRel) {
                    setRelationships((prev) => ({ ...prev, [player.minecraftUuid]: nextRel }));
                  }
                };

                return (
                  <article key={player.minecraftUuid} className="fr-player-card">
                    <div className="fr-player-card-id">
                      <SkinHead
                        uuid={player.minecraftUuid}
                        name={player.username}
                        skinUrl={player.skinUrl ?? undefined}
                        size={42}
                      />
                      <div>
                        <MaplePlayerName player={player} heading="h3" />
                        <span className="fr-row-status">
                          <PresenceDot bucket={presDisplay.bucket} label={presDisplay.detail} />
                          {compactPresenceDetail(presDisplay.detail) && (
                            <span>{compactPresenceDetail(presDisplay.detail)}</span>
                          )}
                        </span>
                      </div>
                    </div>
                    <div className="fr-player-card-actions">
                      <Button
                        variant="secondary"
                        size="sm"
                        aria-label={`Inspect ${player.username}`}
                        onClick={() =>
                          setInspectedPlayer({
                            player,
                            sinceIso: friendRecord?.sinceIso,
                            presenceDetail: presDisplay.detail,
                            bucket: presDisplay.bucket,
                          })
                        }
                      >
                        View profile
                      </Button>
                      {isFriend ? (
                        <Button
                          variant="primary"
                          size="sm"
                          onClick={() => void handleOpenChat(player.minecraftUuid)}
                        >
                          Open chat
                        </Button>
                      ) : incoming?.requestId ? (
                        <Button
                          variant="primary"
                          size="sm"
                          onClick={async () => {
                            const ok = await social.acceptFriendRequest(incoming.requestId!);
                            if (ok) await refreshRel();
                          }}
                        >
                          Accept request
                        </Button>
                      ) : outgoing?.requestId ? (
                        <Button
                          variant="secondary"
                          size="sm"
                          onClick={async () => {
                            const ok = await social.cancelFriendRequest(outgoing.requestId!);
                            if (ok) await refreshRel();
                          }}
                        >
                          Cancel request
                        </Button>
                      ) : rel?.status === "self" ? (
                        <span className="muted small">You</span>
                      ) : (
                        <Button
                          variant="primary"
                          size="sm"
                          disabled={isBlocked || rel?.canSendFriendRequest === false}
                          loading={social.busyAction === `request:${player.minecraftUuid}`}
                          onClick={async () => {
                            const ok = await social.sendFriendRequest(player.minecraftUuid);
                            if (ok) await refreshRel();
                          }}
                        >
                          {isBlocked
                            ? "Blocked"
                            : rel?.canSendFriendRequest === false
                              ? "Requests closed"
                              : "Add friend"}
                        </Button>
                      )}
                      {rel?.status !== "self" && !isBlocked && (
                        <Button
                          variant="secondary"
                          size="sm"
                          onClick={async () => {
                            const ok = await social.blockPlayer(player.minecraftUuid);
                            if (ok) await refreshRel();
                          }}
                        >
                          Block
                        </Button>
                      )}
                    </div>
                  </article>
                );
              })}
            </div>
          )}
        </div>
      )}

      {tab === "requests" && (
        <div className="fr-panel fr-requests-grid">
          <section className="fr-req-col" aria-label={t("friends.requestsIncomingTitle")}>
            <header className="fr-section-title">
              <h2>{t("friends.requestsIncomingTitle")}</h2>
              <span className="mono muted">{social.incomingRequests.length}</span>
            </header>
            {social.incomingRequests.length === 0 ? (
              <p className="muted">{t("friends.requestsEmpty")}</p>
            ) : (
              <div className="fr-req-list">
                {social.incomingRequests.map((req) => (
                  <article key={req.id} className="fr-req-card">
                    <div className="fr-player-card-id">
                      <SkinHead
                        uuid={req.player.minecraftUuid}
                        name={req.player.username}
                        skinUrl={req.player.skinUrl ?? undefined}
                        size={38}
                      />
                      <div>
                        <MaplePlayerName player={req.player} />
                        <small className="muted">{formatRelativeTime(req.createdAtIso)}</small>
                      </div>
                    </div>
                    <div className="fr-req-actions">
                      <Button
                        variant="primary"
                        size="sm"
                        loading={social.busyAction === `accept:${req.id}`}
                        onClick={() => void social.acceptFriendRequest(req.id)}
                      >
                        {t("friends.acceptRequest")}
                      </Button>
                      <Button
                        variant="secondary"
                        size="sm"
                        loading={social.busyAction === `reject:${req.id}`}
                        onClick={() => void social.rejectFriendRequest(req.id)}
                      >
                        {t("friends.declineRequest")}
                      </Button>
                    </div>
                  </article>
                ))}
              </div>
            )}
          </section>

          <section className="fr-req-col" aria-label={t("friends.requestsOutgoingTitle")}>
            <header className="fr-section-title">
              <h2>{t("friends.requestsOutgoingTitle")}</h2>
              <span className="mono muted">{social.outgoingRequests.length}</span>
            </header>
            {social.outgoingRequests.length === 0 ? (
              <p className="muted">{t("friends.requestsEmpty")}</p>
            ) : (
              <div className="fr-req-list">
                {social.outgoingRequests.map((req) => (
                  <article key={req.id} className="fr-req-card">
                    <div className="fr-player-card-id">
                      <SkinHead
                        uuid={req.player.minecraftUuid}
                        name={req.player.username}
                        skinUrl={req.player.skinUrl ?? undefined}
                        size={38}
                      />
                      <div>
                        <MaplePlayerName player={req.player} />
                        <small className="muted">Sent {formatRelativeTime(req.createdAtIso)}</small>
                      </div>
                    </div>
                    <div className="fr-req-actions">
                      <Button
                        variant="secondary"
                        size="sm"
                        loading={social.busyAction === `cancel:${req.id}`}
                        onClick={() => void social.cancelFriendRequest(req.id)}
                      >
                        {t("friends.cancelRequest")}
                      </Button>
                    </div>
                  </article>
                ))}
              </div>
            )}
          </section>
        </div>
      )}

      {tab === "blocked" && (
        <div className="fr-panel">
          <header className="fr-section-title">
            <h2>{t("friends.blockedTitle")}</h2>
            <span className="mono muted">{social.blocks.length}</span>
          </header>
          {social.blocks.length === 0 ? (
            <FriendsEmpty
              icon={<ShieldIcon />}
              title={t("friends.blockedTitle")}
              body={t("friends.blockedEmpty")}
            />
          ) : (
            <div className="fr-player-cards">
              {social.blocks.map((entry) => (
                <article key={entry.blockedUuid} className="fr-player-card">
                  <div className="fr-player-card-id">
                    <SkinHead
                      uuid={entry.blockedUuid}
                      name={entry.player?.username ?? "Blocked player"}
                      skinUrl={entry.player?.skinUrl ?? undefined}
                      size={38}
                    />
                    <div>
                      {entry.player ? (
                        <MaplePlayerName player={entry.player} heading="h3" />
                      ) : (
                        <h3>Blocked player</h3>
                      )}
                      <small className="muted">
                        Blocked {formatRelativeTime(entry.createdAtIso)}
                        {entry.reason ? ` · ${entry.reason}` : ""}
                      </small>
                    </div>
                  </div>
                  <div className="fr-player-card-actions">
                    <Button
                      variant="secondary"
                      size="sm"
                      loading={social.busyAction === `unblock:${entry.blockedUuid}`}
                      onClick={() => void social.unblockPlayer(entry.blockedUuid)}
                    >
                      {t("friends.unblockPlayer")}
                    </Button>
                  </div>
                </article>
              ))}
            </div>
          )}
        </div>
      )}

      {tab === "privacy" && (
        <div className="fr-panel fr-privacy-panel">
          <header className="fr-section-title">
            <h2>{t("friends.privacyTitle")}</h2>
          </header>
          <p className="muted">
            Changes sync immediately across the Maple Website, Launcher, and in-game Mod.
          </p>

          <div className="fr-privacy-grid">
            <div className="fr-privacy-field">
              <label className="fr-privacy-label" htmlFor="fr-privacy-requests">
                {t("friends.privacyFriendRequests")}
              </label>
              <Select
                id="fr-privacy-requests"
                ariaLabel="Who can send you friend requests"
                value={privacyDraft.friendRequestsPolicy}
                options={[
                  { value: "everyone", label: "Everyone" },
                  { value: "friends_of_friends", label: "Friends of friends" },
                  { value: "nobody", label: "Nobody" },
                ]}
                onChange={(next) => {
                  const val = next as FriendRequestsPolicy;
                  setPrivacyDraft((p) => ({ ...p, friendRequestsPolicy: val }));
                  void social.updatePrivacy({ friendRequestsPolicy: val }).then((ok) => {
                    if (ok) {
                      setPrivacySaved(true);
                      window.setTimeout(() => setPrivacySaved(false), 1800);
                    }
                  });
                }}
              />
            </div>

            <div className="fr-privacy-field">
              <label className="fr-privacy-label" htmlFor="fr-privacy-presence">
                Who can see your online & server presence
              </label>
              <Select
                id="fr-privacy-presence"
                ariaLabel="Who can see your online and server presence"
                value={privacyDraft.presencePolicy}
                options={[
                  { value: "everyone", label: "Everyone" },
                  { value: "friends", label: "Friends only" },
                  { value: "nobody", label: "Hidden (appear offline)" },
                ]}
                onChange={(next) => {
                  const val = next as PresencePolicy;
                  setPrivacyDraft((p) => ({ ...p, presencePolicy: val }));
                  void social.updatePrivacy({ presencePolicy: val }).then((ok) => {
                    if (ok) {
                      setPrivacySaved(true);
                      window.setTimeout(() => setPrivacySaved(false), 1800);
                    }
                  });
                }}
              />
            </div>

            <div className="fr-privacy-field">
              <label className="fr-privacy-label" htmlFor="fr-privacy-dm">
                Who can send you 1-to-1 private messages
              </label>
              <Select
                id="fr-privacy-dm"
                ariaLabel="Who can send you 1-to-1 private messages"
                value={privacyDraft.dmPolicy}
                options={[
                  { value: "friends", label: "Friends only" },
                  { value: "everyone", label: "Everyone" },
                  { value: "nobody", label: "Nobody" },
                ]}
                onChange={(next) => {
                  const val = next as DmPolicy;
                  setPrivacyDraft((p) => ({ ...p, dmPolicy: val }));
                  void social.updatePrivacy({ dmPolicy: val }).then((ok) => {
                    if (ok) {
                      setPrivacySaved(true);
                      window.setTimeout(() => setPrivacySaved(false), 1800);
                    }
                  });
                }}
              />
            </div>
          </div>
          {privacySaved && (
            <p className="muted small" role="status">
              Saved
            </p>
          )}
        </div>
      )}

      {inspectedPlayer && (
        <div
          className="modal-backdrop"
          role="presentation"
          onClick={(e) => {
            if (e.target === e.currentTarget) setInspectedPlayer(null);
          }}
        >
          <div className="fr-modal" role="dialog" aria-modal="true" aria-label={`Profile: ${inspectedPlayer.player.username}`}>
            <header className="fr-modal-head">
              <MaplePlayerName player={inspectedPlayer.player} heading="h2" />
              <button
                type="button"
                className="icon-btn"
                aria-label="Close profile dialog"
                onClick={() => setInspectedPlayer(null)}
              >
                <CloseIcon />
              </button>
            </header>
            <div className="fr-profile-body">
              <SkinHead
                uuid={inspectedPlayer.player.minecraftUuid}
                name={inspectedPlayer.player.username}
                skinUrl={inspectedPlayer.player.skinUrl ?? undefined}
                size={64}
              />
              <div className="fr-profile-details">
                {inspectedPlayer.presenceDetail && (
                  <p className="fr-thread-status">
                    <PresenceDot
                      bucket={inspectedPlayer.bucket ?? "offline"}
                      label={inspectedPlayer.presenceDetail}
                    />
                    {compactPresenceDetail(inspectedPlayer.presenceDetail)}
                  </p>
                )}
                {inspectedPlayer.sinceIso && (
                  <p className="muted small">Friends since {formatRelativeTime(inspectedPlayer.sinceIso)}</p>
                )}
              </div>
            </div>
            <footer className="fr-modal-actions">
              <Button
                variant="primary"
                size="sm"
                onClick={() => {
                  const uuid = inspectedPlayer.player.minecraftUuid;
                  setInspectedPlayer(null);
                  void handleOpenChat(uuid);
                }}
              >
                Open chat
              </Button>
              {(() => {
                const friend = social.friends.find(
                  (f) => f.player.minecraftUuid === inspectedPlayer.player.minecraftUuid,
                );
                return friend ? (
                  <Button
                    variant="secondary"
                    size="sm"
                    onClick={() => {
                      setInspectedPlayer(null);
                      setConfirmRemove(friend);
                    }}
                  >
                    Remove friend
                  </Button>
                ) : null;
              })()}
              <Button
                variant="secondary"
                size="sm"
                onClick={() => {
                  const uuid = inspectedPlayer.player.minecraftUuid;
                  setInspectedPlayer(null);
                  void social.blockPlayer(uuid);
                }}
              >
                Block player
              </Button>
              <Button
                variant="secondary"
                size="sm"
                onClick={() => {
                  const p = inspectedPlayer.player;
                  setInspectedPlayer(null);
                  openReportModal({
                    targetUuid: p.minecraftUuid,
                    targetName: p.username,
                    conversationId: null,
                    messageId: null,
                    messageExcerpt: null,
                  });
                }}
              >
                Report
              </Button>
            </footer>
          </div>
        </div>
      )}

      {confirmRemove && (
        <div
          className="modal-backdrop"
          role="presentation"
          onClick={(e) => {
            if (e.target === e.currentTarget) setConfirmRemove(null);
          }}
        >
          <div className="fr-modal" role="dialog" aria-modal="true" aria-label="Remove friend">
            <header className="fr-modal-head">
              <h2>Remove {confirmRemove.player.username}?</h2>
              <button
                type="button"
                className="icon-btn"
                aria-label="Close confirmation"
                onClick={() => setConfirmRemove(null)}
              >
                <CloseIcon />
              </button>
            </header>
            <p className="muted">
              This ends your Maple friendship with {confirmRemove.player.username}. Existing private message history follows your DM privacy settings.
            </p>
            <footer className="fr-modal-actions">
              <Button variant="secondary" size="sm" onClick={() => setConfirmRemove(null)}>
                Cancel
              </Button>
              <Button
                variant="primary"
                size="sm"
                onClick={async () => {
                  const target = confirmRemove.player.minecraftUuid;
                  setConfirmRemove(null);
                  await social.removeFriend(target);
                }}
              >
                Remove friend
              </Button>
            </footer>
          </div>
        </div>
      )}

      {reportDraft && (
        <div
          className="modal-backdrop"
          role="presentation"
          onClick={(e) => {
            if (e.target === e.currentTarget) setReportDraft(null);
          }}
        >
          <form
            className="fr-modal"
            role="dialog"
            aria-modal="true"
            aria-label={`Report ${reportDraft.targetName}`}
            onSubmit={(e) => void handleSubmitReport(e)}
          >
            <header className="fr-modal-head">
              <h2>Report {reportDraft.targetName}</h2>
              <button
                type="button"
                className="icon-btn"
                aria-label="Close report dialog"
                onClick={() => setReportDraft(null)}
              >
                <CloseIcon />
              </button>
            </header>

            {reportDraft.messageExcerpt && (
              <blockquote className="fr-report-excerpt">{reportDraft.messageExcerpt}</blockquote>
            )}

            <div className="fr-privacy-field">
              <label className="fr-privacy-label" htmlFor="fr-report-category">
                Category
              </label>
              <Select
                id="fr-report-category"
                ariaLabel="Report category"
                value={reportCategory}
                options={[
                  { value: "harassment", label: "Harassment" },
                  { value: "spam", label: "Spam" },
                  { value: "scam", label: "Scam or phishing" },
                  { value: "impersonation", label: "Impersonation" },
                  { value: "inappropriate_content", label: "Inappropriate content" },
                  { value: "other", label: "Other" },
                ]}
                onChange={(next) => setReportCategory(next as SocialReportCategory)}
              />
            </div>

            <label className="fr-privacy-field">
              <span className="fr-privacy-label">
                Details ({MIN_REPORT_REASON_CHARS}–{MAX_REPORT_REASON_CHARS} characters)
              </span>
              <textarea
                rows={4}
                placeholder="Describe what happened so Maple moderators can review it…"
                value={reportReason}
                onChange={(e) => setReportReason(e.target.value)}
              />
            </label>

            {reportError && <p className="fr-count-bad">{reportError}</p>}

            <footer className="fr-modal-actions">
              <Button variant="secondary" size="sm" onClick={() => setReportDraft(null)}>
                Cancel
              </Button>
              <Button
                type="submit"
                variant="primary"
                size="sm"
                loading={submittingReport}
                loadingLabel="Submitting…"
              >
                Submit report
              </Button>
            </footer>
          </form>
        </div>
      )}

      {rowMenu && (
        <ContextMenu
          x={rowMenu.x}
          y={rowMenu.y}
          title={rowMenu.title}
          items={rowMenu.items}
          onClose={() => setRowMenu(null)}
        />
      )}

      <FriendsEcosystemPanel friends={social.friends} blocked={social.blocks} />
    </div>
  );
}
