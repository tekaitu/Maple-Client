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
import { Icon } from "../components/Icon";
import type { PageId } from "../components/Navigation";
import { SkinHead } from "../components/SkinHead";
import { FriendFace, FriendsEmpty, MaplePlayerName, PlayerPortrait, PresenceDot, serverOf, whereText } from "../components/friends/FriendParts";
import { FriendsOverview } from "../components/friends/FriendsOverview";
import { Banner, PageHeader } from "../components/ui";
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
} from "../core/social";
import { api, errorMessage } from "../api/client";
import { copyText } from "../core/clipboard";
import { notify, type NotificationTarget } from "../core/notifications";
import type { AppData } from "../hooks/useAppData";
import type { Account } from "../hooks/useAuth";
import type { MapleAccount } from "../hooks/useMapleAccount";
import { useServerJoin } from "../hooks/useServerJoin";
import type { SocialController } from "../hooks/useSocial";
import { useTranslation } from "../i18n";

type FriendsTab = "chat" | "recent" | "search" | "requests" | "privacy";

interface ReportDraft {
  targetUuid: string;
  targetName: string;
  conversationId: string | null;
  messageId: string | null;
  messageExcerpt: string | null;
}

export function FriendsPage({
  data,
  social,
  maple,
  account,
  pendingTarget,
  onConsumeTarget,
  onNavigate,
  onOpenAccount,
}: {
  data: AppData;
  social: SocialController;
  maple: MapleAccount;
  account?: Account;
  pendingTarget?: Extract<NotificationTarget, { page: "friends" }> | null;
  onConsumeTarget?: () => void;
  onNavigate: (page: PageId) => void;
  onOpenAccount: () => void;
}) {
  const { t, lang } = useTranslation();
  const { join, joining } = useServerJoin(data, onOpenAccount);
  const [tab, setTab] = useState<FriendsTab>("chat");
  const [showOffline, setShowOffline] = useState(true);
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
    presence?: SocialPresence | null;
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
  const here = [...grouped.online, ...grouped.away, ...grouped.idle, ...grouped.dnd];
  const filtering = friendFilter.trim().length > 0;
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

  const activeServer = activeConversation ? serverOf(activeConversation.peerPresence) : null;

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
            <Button variant="primary" size="lg" icon={<Icon name="singleplayer" />} onClick={() => account.signIn()}>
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
            icon={<Icon name="refresh" />}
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
            icon={<Icon name="refresh" />}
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
          icon={<Icon name="refresh" />}
          onClick={() => void maple.restoreAccount()}
        >
          {t("common.retry")}
        </Button>
      );
    }

    return (
      <div className="page fr-page">
        <PageHeader title={t("friends.pageTitle")}>{t("friends.pageSubtitle")}</PageHeader>

        <div className="fr-gate-card">
          <FriendsEmpty icon={<Icon name="multiplayer" />} title={gateTitle} body={gateBody} action={gateActions} />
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

  const joinFriend = (server: string) => {
    const problem = join(server);
    if (problem) notify({ title: t("friends.join"), body: problem, tone: "warn", category: "friends" });
  };
  const gameBusy = data.game.run.phase === "running" || data.game.run.phase === "starting";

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
      presence?: SocialPresence | null;
      friend?: SocialFriend;
      conversationId?: string | null;
    },
  ) => {
    event.preventDefault();
    const { player } = opts;
    const friend =
      opts.friend ?? social.friends.find((f) => f.player.minecraftUuid === player.minecraftUuid);
    const server = serverOf(opts.presence);
    const items: ContextMenuItem[] = [
      ...(server
        ? [{ label: t("friends.join"), detail: server, icon: <Icon name="play" />, disabled: gameBusy, onSelect: () => joinFriend(server) }]
        : []),
      {
        label: t("friends.message"),
        icon: <Icon name="chat" />,
        onSelect: () => void handleOpenChat(player.minecraftUuid),
      },
      {
        label: t("friends.viewProfile"),
        icon: <Icon name="singleplayer" />,
        onSelect: () => {
          setInspectedPlayer({
            player,
            sinceIso: friend?.sinceIso,
            presence: opts.presence,
          });
        },
      },
      {
        label: t("friends.copyName"),
        icon: <Icon name="copy" />,
        onSelect: () =>
          void copyText(player.username).then(
            () => notify({ title: "Username copied", body: player.username, tone: "good", category: "friends" }),
            (error: unknown) => notify({ title: "Could not copy username", body: errorMessage(error), tone: "bad", category: "friends" }),
          ),
      },
      ...(friend
        ? [
            {
              label: t("friends.removeFriend"),
              icon: <Icon name="close" />,
              tone: "danger" as const,
              dividerBefore: true,
              onSelect: () => setConfirmRemove(friend),
            },
          ]
        : []),
      {
        label: t("friends.block"),
        icon: <Icon name="shield" />,
        tone: "danger",
        dividerBefore: !friend,
        onSelect: () => void social.blockPlayer(player.minecraftUuid),
      },
      {
        label: t("friends.report"),
        icon: <Icon name="warning" />,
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
    // Opened with the keyboard or its button there is no pointer to go by.
    const box = event.currentTarget.getBoundingClientRect();
    const byPointer = event.type === "contextmenu" && event.clientX > 0;
    setRowMenu({
      x: byPointer ? event.clientX : box.left,
      y: byPointer ? event.clientY : box.bottom + 4,
      title: player.username,
      items,
    });
  };

  const renderFriend = (friend: SocialFriend) => {
    const conversation = social.conversations.find((c) => c.peerUuid === friend.player.minecraftUuid);
    const selected = Boolean(conversation && conversation.id === social.activeConversationId);
    const server = serverOf(friend.presence);
    const name = friend.player.username;
    const openMenu = (event: MouseEvent<HTMLElement>) =>
      openPlayerContextMenu(event, {
        player: friend.player,
        presence: friend.presence,
        friend,
        conversationId: conversation?.id ?? null,
      });
    return (
      <div key={friend.friendshipId} className={`fr-friend-row ${selected ? "is-selected" : ""}`.trim()} onContextMenu={openMenu}>
        <button
          type="button"
          className="fr-friend-main"
          onClick={() => void handleOpenChat(friend.player.minecraftUuid)}
          aria-label={`Open chat with ${name}`}
          aria-current={selected || undefined}
        >
          <FriendFace player={friend.player} presence={friend.presence} size={40} />
          <span className="fr-friend-copy">
            <MaplePlayerName player={friend.player} />
            <span className={`fr-presence-text ${server ? "is-playing" : ""}`.trim()}>{whereText(friend.presence, t)}</span>
          </span>
          {conversation && conversation.unreadCount > 0 && <span className="fr-unread-count">{conversation.unreadCount}</span>}
        </button>
        <span className="fr-friend-actions">
          {server && (
            <button
              type="button"
              className="fr-row-action"
              disabled={gameBusy || joining !== null}
              aria-label={`${t("friends.join")} ${name}`}
              title={`${t("friends.join")}: ${server}`}
              onClick={() => joinFriend(server)}
            >
              <Icon name="play" />
            </button>
          )}
          <button
            type="button"
            className="fr-row-action"
            aria-label={`Inspect ${name}`}
            title={t("friends.viewProfile")}
            onClick={() => setInspectedPlayer({ player: friend.player, sinceIso: friend.sinceIso, presence: friend.presence })}
          >
            <Icon name="singleplayer" />
          </button>
          <button type="button" className="fr-row-action" aria-haspopup="menu" aria-label={t("friends.moreActions", { name })} title={t("friends.moreActions", { name })} onClick={openMenu}>
            <Icon name="more" />
          </button>
        </span>
      </div>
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
      <PageHeader
        title={t("friends.pageTitle")}
        actions={
        <div className="fr-head-actions">
          <div className="fr-status-control">
            <span className={`fr-presence-dot is-${social.selfStatus}`} aria-hidden="true" />
            <Select
              id="fr-self-status"
              ariaLabel={t("friends.yourStatus")}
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
          <Button iconOnly aria-label={t("friends.refresh")} title={t("friends.refresh")} loading={social.loading} onClick={() => void social.refreshAll()}>
            <Icon name="refresh" />
          </Button>
          {tab !== "search" && (
            <Button variant="primary" icon={<Icon name="add_friend" />} onClick={() => setTab("search")}>
              {t("launcher.addFriend")}
            </Button>
          )}
        </div>
        }
      >
        {social.limitState.isUnlimited
              ? t("friends.limit.unlimitedLabel", { count: social.limitState.count })
              : social.limitState.limit
                ? t("friends.limit.freeCountOfMax", {
                    count: social.limitState.count,
                    limit: social.limitState.limit,
                  })
                : `${social.friends.length} ${social.friends.length === 1 ? "friend" : "friends"}`}
        {`, ${onlineCount} online`}
        {social.unreadCount > 0 ? `, ${social.unreadCount} unread` : ""}
      </PageHeader>

      {social.error && (
        <Banner tone="bad" title={social.lastErrorFriendLimit ? t("friends.limit.reachedTitle") : t("friends.actionFailed")}>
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

      <div className="tab-bar" role="tablist" aria-label="Friends sections">
        <button
          type="button"
          role="tab"
          aria-selected={tab === "chat"}
          onClick={() => setTab("chat")}
        >
          <Icon name="multiplayer" />
          <span>{t("friends.tabs.friends")}</span>
          {onlineCount > 0 && <span className="fr-tab-count fr-tab-count-muted">{onlineCount}</span>}
        </button>
        <button
          type="button"
          role="tab"
          aria-selected={tab === "recent"}
          onClick={() => setTab("recent")}
        >
          <Icon name="chat" />
          <span>{t("friends.tabs.recent")}</span>
          {social.unreadCount > 0 && (
            <span className="fr-tab-count" aria-label={`${social.unreadCount} unread messages`}>
              {social.unreadCount}
            </span>
          )}
        </button>
        <button
          type="button"
          role="tab"
          aria-selected={tab === "search"}
          onClick={() => setTab("search")}
        >
          <Icon name="search" />
          <span>{t("friends.tabs.find")}</span>
        </button>
        <button
          type="button"
          role="tab"
          aria-selected={tab === "requests"}
          onClick={() => setTab("requests")}
        >
          <Icon name="add_friend" />
          <span>{t("friends.tabs.requests")}</span>
          {social.pendingIncomingCount > 0 && (
            <span className="fr-tab-count">{social.pendingIncomingCount}</span>
          )}
        </button>
        <button
          type="button"
          role="tab"
          aria-selected={tab === "privacy"}
          onClick={() => setTab("privacy")}
        >
          <Icon name="shield" />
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
                            presence: conv.peerPresence,
                            conversationId: conv.id,
                          })
                        }
                      >
                        <FriendFace player={conv.peer} presence={conv.peerPresence} size={40} />
                        <div className="fr-conv-copy">
                          <div className="fr-conv-top">
                            <MaplePlayerName player={conv.peer} />
                            <small>{formatRelativeTime(conv.lastMessageAtIso || conv.updatedAtIso)}</small>
                          </div>
                          <div className="fr-conv-bottom">
                            <span className="fr-conv-preview">
                              {conv.lastMessagePreview || whereText(conv.peerPresence, t)}
                            </span>
                            {conv.unreadCount > 0 && (
                              <span className="fr-unread-count">{conv.unreadCount}</span>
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
                <Icon name="search" />
                <input
                  type="search"
                  aria-label="Filter friends"
                  placeholder={t("friends.filterPlaceholder")}
                  value={friendFilter}
                  onChange={(e) => setFriendFilter(e.target.value)}
                />
              </div>

              {social.friends.length === 0 && social.loading && (
                <div className="fr-roster-loading" role="status" aria-label={t("common.loading")}>
                  {[0, 1, 2, 3].map((row) => (
                    <span key={row} />
                  ))}
                </div>
              )}
              {here.length > 0 && (
                <section className="fr-group" aria-label={t("friends.onlinePlayers")}>
                  <h3 className="fr-group-head">
                    {t("friends.onlinePlayers")} <small>{here.length}</small>
                  </h3>
                  {here.map(renderFriend)}
                </section>
              )}
              {grouped.offline.length > 0 && (
                <section className="fr-group" aria-label={t("friends.offlineFriends")}>
                  <h3 className="fr-group-head">
                    <button type="button" aria-expanded={showOffline || filtering} disabled={filtering} onClick={() => setShowOffline((shown) => !shown)}>
                      {t("friends.offlineFriends")} <small>{grouped.offline.length}</small>
                      <Icon name="chevron_down" />
                    </button>
                  </h3>
                  {(showOffline || filtering) && grouped.offline.map(renderFriend)}
                </section>
              )}
              {filtering && here.length + grouped.offline.length === 0 && (
                <p className="muted fr-filter-empty">{t("friends.noMatch", { query: friendFilter.trim() })}</p>
              )}
              {social.friends.length === 0 && !social.loading && <p className="muted fr-filter-empty">{t("friends.noFriendsTitle")}</p>}
            </aside>
          )}

          <section className="fr-chat-pane" aria-label="Direct messages">
            {!activeConversation ? (
              <FriendsOverview
                friends={social.friends}
                blocked={social.blocks}
                joining={joining}
                onJoin={gameBusy ? null : joinFriend}
                onMessage={(friend) => void handleOpenChat(friend.player.minecraftUuid)}
                onProfile={(friend) => setInspectedPlayer({ player: friend.player, sinceIso: friend.sinceIso, presence: friend.presence })}
                onFind={() => setTab("search")}
              />
            ) : (
              <>
                <header className="fr-thread-head">
                  <div className="fr-thread-peer">
                    <FriendFace player={activeConversation.peer} presence={activeConversation.peerPresence} size={44} />
                    <div className="fr-friend-copy">
                      <MaplePlayerName player={activeConversation.peer} heading="h2" />
                      <span className="fr-presence-text">{whereText(activeConversation.peerPresence, t)}</span>
                    </div>
                  </div>
                  <div className="fr-thread-actions">
                    {activeServer && !gameBusy && (
                      <Button variant="primary" size="sm" loading={joining === activeServer} onClick={() => joinFriend(activeServer)}>
                        {t("friends.join")}
                      </Button>
                    )}
                    <Button
                      size="sm"
                      onClick={() => setInspectedPlayer({ player: activeConversation.peer, presence: activeConversation.peerPresence })}
                    >
                      {t("friends.viewProfile")}
                    </Button>
                    <Button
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
                    <Button size="sm" iconOnly aria-label={t("friends.backToOverview")} title={t("friends.backToOverview")} onClick={() => void social.selectConversation(null)}>
                      <Icon name="close" />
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
                                <Icon name="check" />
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
                      <Icon name="warning" />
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
                          {dmValidationError || "Press Enter to send, Shift+Enter for newline"}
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
              <Icon name="search" />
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
              icon={<Icon name="search" />}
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
                          <span>{whereText(presence, t)}</span>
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
                            presence,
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

      {tab === "privacy" && (
        <div className="fr-panel">
          <header className="fr-section-title">
            <h2>{t("friends.blockedTitle")}</h2>
            <span className="mono muted">{social.blocks.length}</span>
          </header>
          {social.blocks.length === 0 ? (
            <p className="muted">{t("friends.blockedEmpty")}</p>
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
                        {entry.reason ? `, ${entry.reason}` : ""}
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
                <Icon name="close" />
              </button>
            </header>
            <div className="fr-profile-body">
              <div className="fr-profile-look">
                <PlayerPortrait player={inspectedPlayer.player} frame="player" />
              </div>
              <div className="fr-profile-details">
                {inspectedPlayer.player.primaryRole.name && <strong>{inspectedPlayer.player.primaryRole.name}</strong>}
                <p className="fr-thread-status">
                  <PresenceDot bucket={formatPresenceDisplay(inspectedPlayer.presence).bucket} />
                  {whereText(inspectedPlayer.presence, t)}
                </p>
                {inspectedPlayer.sinceIso && (
                  <p className="muted">
                    {t("friends.friendsSince", { time: new Date(inspectedPlayer.sinceIso).toLocaleDateString(lang, { dateStyle: "long" }) })}
                  </p>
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
                <Icon name="close" />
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
                <Icon name="close" />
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

    </div>
  );
}
