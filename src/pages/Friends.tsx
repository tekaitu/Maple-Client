import { useEffect, useMemo, useRef, useState, type FormEvent, type KeyboardEvent, type ReactNode } from "react";
import type {
  DmConversation,
  DmMessage,
  DmPolicy,
  FriendRequestsPolicy,
  PresencePolicy,
  SocialFriend,
  SocialPlayerCard,
  SocialRelationship,
  SocialReportCategory,
} from "../api/types";
import { Button } from "../components/Button";
import {
  ChatIcon,
  CheckIcon,
  CloseIcon,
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
import { Banner } from "../components/ui";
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
import type { MapleAccount } from "../hooks/useMapleAccount";
import type { SocialController } from "../hooks/useSocial";

type FriendsTab = "chat" | "search" | "requests" | "blocked" | "privacy";

interface ReportDraft {
  targetUuid: string;
  targetName: string;
  conversationId: string | null;
  messageId: string | null;
  messageExcerpt: string | null;
}

const SAFE_COLOR_RE = /^#[0-9a-fA-F]{3,8}$/;
function safeHex(raw: string | null | undefined, fallback: string): string {
  const trimmed = raw?.trim();
  return trimmed && SAFE_COLOR_RE.test(trimmed) ? trimmed : fallback;
}

function MapleRoleBadgeLine({ player }: { player: SocialPlayerCard }) {
  const iconColor = safeHex(player.mapleIcon?.colorHex, "var(--maple)");
  const roleColor = safeHex(player.primaryRole?.iconColorHex, "var(--text-soft)");
  const badge = player.equippedBadge;
  const badgeColor = safeHex(badge?.colorHex, "var(--accent-soft-text)");
  const badgeLabel = badge?.label?.trim() || badge?.name?.trim() || null;

  return (
    <div className="fr-identity-meta">
      <span
        className="fr-maple-icon"
        title={player.mapleIcon?.roleName ? `Maple Icon (${player.mapleIcon.roleName})` : "Maple Icon"}
        style={{ color: iconColor }}
      >
        {player.mapleIcon?.iconAssetUrl ? (
          <img src={player.mapleIcon.iconAssetUrl} alt="" width={13} height={13} />
        ) : (
          <LeafIcon />
        )}
      </span>
      <span className="fr-role-name" style={{ color: roleColor }}>
        {player.primaryRole?.name || "Member"}
      </span>
      {badgeLabel && (
        <span className="fr-equipped-badge" style={{ color: badgeColor }}>
          {(badge?.iconAssetUrl || badge?.iconUrl) && (
            <img src={badge.iconAssetUrl || badge.iconUrl || ""} alt="" width={12} height={12} />
          )}
          <span>· {badgeLabel}</span>
        </span>
      )}
    </div>
  );
}

function PresenceDot({ bucket }: { bucket: "online" | "away" | "offline" }) {
  return <span className={`fr-presence-dot is-${bucket}`} aria-hidden="true" />;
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
  onNavigate,
}: {
  social: SocialController;
  maple: MapleAccount;
  onNavigate: (page: PageId) => void;
}) {
  const [tab, setTab] = useState<FriendsTab>("chat");
  const [friendFilter, setFriendFilter] = useState("");
  const [searchQuery, setSearchQuery] = useState("");
  const [searchResults, setSearchResults] = useState<SocialPlayerCard[]>([]);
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
    bucket?: "online" | "away" | "offline";
  } | null>(null);

  const [reportDraft, setReportDraft] = useState<ReportDraft | null>(null);
  const [reportCategory, setReportCategory] = useState<SocialReportCategory>("harassment");
  const [reportReason, setReportReason] = useState("");
  const [reportError, setReportError] = useState<string | null>(null);
  const [submittingReport, setSubmittingReport] = useState(false);

  const [confirmRemove, setConfirmRemove] = useState<SocialFriend | null>(null);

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
        return b === "online" || b === "away";
      }).length,
    [social.friends],
  );

  const activeConversation: DmConversation | null = useMemo(
    () => social.conversations.find((c) => c.id === social.activeConversationId) ?? null,
    [social.conversations, social.activeConversationId],
  );

  const activePresence = activeConversation ? formatPresenceDisplay(activeConversation.peerPresence) : null;

  const snap = maple.snapshot;
  if (!social.eligible) {
    const signedIn = Boolean(snap?.signedIn);
    const verified = Boolean(snap?.minecraftVerified);
    return (
      <div className="page fr-page">
        <div className="page-head">
          <div>
            <h1>Friends</h1>
            <p className="muted">
              Manage your Maple friends, live online status, and 1-to-1 private messages directly in the launcher.
            </p>
          </div>
        </div>

        <div className="fr-gate-card">
          <FriendsEmpty
            icon={<UsersIcon />}
            title={
              !signedIn
                ? "Sign in to your Maple account"
                : !verified
                  ? "Verify Minecraft ownership to use Friends"
                  : "Social profile unavailable"
            }
            body={
              !signedIn
                ? "Sign in with your Maple account in Accounts to see who is online, accept friend requests, and message friends directly."
                : "Your Maple account must finish Minecraft ownership verification before you can add friends or send direct messages."
            }
            action={
              <Button variant="primary" size="lg" icon={<UserIcon />} onClick={() => onNavigate("accounts")}>
                Open Accounts
              </Button>
            }
          />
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
      const relEntries = await Promise.all(
        players.slice(0, 10).map(async (p) => {
          try {
            const rel = await social.getRelationship(p.minecraftUuid);
            return [p.minecraftUuid, rel] as const;
          } catch {
            return null;
          }
        }),
      );
      setRelationships((prev) => {
        const next = { ...prev };
        for (const item of relEntries) {
          if (item) next[item[0]] = item[1];
        }
        return next;
      });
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

  const renderFriendGroup = (
    title: string,
    list: SocialFriend[],
    bucket: "online" | "away" | "offline",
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
                      size={36}
                    />
                    <span className={`fr-avatar-status is-${p.bucket}`} aria-hidden="true" />
                  </div>
                  <div className="fr-friend-copy">
                    <div className="fr-friend-top">
                      <strong>{friend.player.username}</strong>
                      {convForFriend && convForFriend.unreadCount > 0 && (
                        <span className="fr-unread-count mono">{convForFriend.unreadCount}</span>
                      )}
                    </div>
                    <MapleRoleBadgeLine player={friend.player} />
                    <span className="fr-presence-text">{p.detail}</span>
                  </div>
                </button>
                <div className="fr-friend-actions">
                  <button
                    type="button"
                    className="fr-row-action"
                    aria-label={`Inspect ${friend.player.username}`}
                    title="View profile"
                    onClick={() =>
                      setInspectedPlayer({
                        player: friend.player,
                        sinceIso: friend.sinceIso,
                        presenceDetail: p.detail,
                        bucket: p.bucket,
                      })
                    }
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
          <h1>Friends</h1>
          <p className="muted">
            {social.friends.length} {social.friends.length === 1 ? "friend" : "friends"} ·{" "}
            {onlineCount} active
            {social.unreadCount > 0 ? ` · ${social.unreadCount} unread` : ""}
          </p>
        </div>
        <div className="fr-head-actions">
          <Button
            variant="secondary"
            size="md"
            icon={<RefreshArrowIcon />}
            loading={social.loading}
            loadingLabel="Syncing…"
            onClick={() => void social.refreshAll()}
          >
            Refresh
          </Button>
        </div>
      </div>

      {social.error && (
        <Banner tone="bad" title="Social action failed">
          <span>{social.error}</span>
          <Button variant="ghost" size="sm" onClick={social.clearError}>
            Dismiss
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
          <ChatIcon />
          <span>Friends & Chat</span>
          {social.unreadCount > 0 && <span className="fr-tab-count mono">{social.unreadCount}</span>}
        </button>
        <button
          type="button"
          role="tab"
          aria-selected={tab === "search"}
          className={`fr-tab ${tab === "search" ? "is-active" : ""}`.trim()}
          onClick={() => setTab("search")}
        >
          <SearchIcon />
          <span>Find players</span>
        </button>
        <button
          type="button"
          role="tab"
          aria-selected={tab === "requests"}
          className={`fr-tab ${tab === "requests" ? "is-active" : ""}`.trim()}
          onClick={() => setTab("requests")}
        >
          <UsersIcon />
          <span>Requests</span>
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
          <span>Blocked</span>
          {social.blocks.length > 0 && <span className="fr-tab-count mono">{social.blocks.length}</span>}
        </button>
        <button
          type="button"
          role="tab"
          aria-selected={tab === "privacy"}
          className={`fr-tab ${tab === "privacy" ? "is-active" : ""}`.trim()}
          onClick={() => setTab("privacy")}
        >
          <span>Privacy</span>
        </button>
      </div>

      {tab === "chat" && (
        <div className="fr-workspace">
          <aside className="fr-roster" aria-label="Friends and conversations">
            <div className="fr-roster-search">
              <SearchIcon />
              <input
                type="search"
                aria-label="Filter friends"
                placeholder="Filter friends or server…"
                value={friendFilter}
                onChange={(e) => setFriendFilter(e.target.value)}
              />
            </div>

            {social.conversations.length > 0 && (
              <section className="fr-group" aria-label="Recent conversations">
                <header className="fr-group-head">
                  <span>Recent chats</span>
                  <small className="mono">{social.conversations.length}</small>
                </header>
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
                            <strong>{conv.peer.username}</strong>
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
              </section>
            )}

            {social.friends.length === 0 ? (
              <div className="fr-roster-empty">
                <p className="muted">No friends added yet.</p>
                <Button variant="secondary" size="sm" onClick={() => setTab("search")}>
                  Find players
                </Button>
              </div>
            ) : (
              <>
                {renderFriendGroup("Online", grouped.online, "online")}
                {renderFriendGroup("Away", grouped.away, "away")}
                {renderFriendGroup("Offline", grouped.offline, "offline")}
                {grouped.online.length === 0 &&
                  grouped.away.length === 0 &&
                  grouped.offline.length === 0 && (
                    <p className="muted fr-filter-empty">No friends match &ldquo;{friendFilter}&rdquo;.</p>
                  )}
              </>
            )}
          </aside>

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
                        size={40}
                      />
                      <span
                        className={`fr-avatar-status is-${activePresence?.bucket ?? "offline"}`}
                        aria-hidden="true"
                      />
                    </div>
                    <div>
                      <div className="fr-thread-name-row">
                        <h2>{activeConversation.peer.username}</h2>
                        <span className="fr-thread-status">
                          <PresenceDot bucket={activePresence?.bucket ?? "offline"} />
                          {activePresence?.detail ?? "Offline"}
                        </span>
                      </div>
                      <MapleRoleBadgeLine player={activeConversation.peer} />
                    </div>
                  </div>
                  <div className="fr-thread-actions">
                    <Button
                      variant="secondary"
                      size="sm"
                      onClick={() =>
                        setInspectedPlayer({
                          player: activeConversation.peer,
                          presenceDetail: activePresence?.detail,
                          bucket: activePresence?.bucket,
                        })
                      }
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
                aria-label="Send friend request by exact username or UUID"
                placeholder="Quick add by exact username or UUID…"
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
              body="Search by Minecraft username to inspect their Maple profile, primary role, badge, and send a friend request."
            />
          ) : (
            <div className="fr-player-cards">
              {searchResults.map((player) => {
                const rel = relationships[player.minecraftUuid];
                const isFriend = rel?.status === "friends" || social.friends.some((f) => f.player.minecraftUuid === player.minecraftUuid);
                const isBlocked = rel?.status === "blocked_by_viewer" || rel?.status === "blocked_by_target";
                const incoming = rel?.status === "incoming_request" ? rel : null;
                const outgoing = rel?.status === "outgoing_request" ? rel : null;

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
                        <h3>{player.username}</h3>
                        <MapleRoleBadgeLine player={player} />
                        <small className="mono muted">{player.minecraftUuid}</small>
                      </div>
                    </div>
                    <div className="fr-player-card-actions">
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
                          onClick={() => void social.acceptFriendRequest(incoming.requestId!)}
                        >
                          Accept request
                        </Button>
                      ) : outgoing?.requestId ? (
                        <Button
                          variant="secondary"
                          size="sm"
                          onClick={() => void social.cancelFriendRequest(outgoing.requestId!)}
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
                            if (ok) {
                              const nextRel = await social.getRelationship(player.minecraftUuid).catch(() => null);
                              if (nextRel) {
                                setRelationships((prev) => ({ ...prev, [player.minecraftUuid]: nextRel }));
                              }
                            }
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
                          onClick={() => void social.blockPlayer(player.minecraftUuid)}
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
          <section className="fr-req-col" aria-label="Incoming friend requests">
            <header className="fr-section-title">
              <h2>Incoming requests</h2>
              <span className="mono muted">{social.incomingRequests.length}</span>
            </header>
            {social.incomingRequests.length === 0 ? (
              <p className="muted">No pending incoming friend requests.</p>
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
                        <strong>{req.player.username}</strong>
                        <MapleRoleBadgeLine player={req.player} />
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
                        Accept
                      </Button>
                      <Button
                        variant="secondary"
                        size="sm"
                        loading={social.busyAction === `reject:${req.id}`}
                        onClick={() => void social.rejectFriendRequest(req.id)}
                      >
                        Decline
                      </Button>
                    </div>
                  </article>
                ))}
              </div>
            )}
          </section>

          <section className="fr-req-col" aria-label="Outgoing friend requests">
            <header className="fr-section-title">
              <h2>Outgoing requests</h2>
              <span className="mono muted">{social.outgoingRequests.length}</span>
            </header>
            {social.outgoingRequests.length === 0 ? (
              <p className="muted">No outgoing friend requests waiting for response.</p>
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
                        <strong>{req.player.username}</strong>
                        <MapleRoleBadgeLine player={req.player} />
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
                        Cancel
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
            <h2>Blocked players</h2>
            <span className="mono muted">{social.blocks.length}</span>
          </header>
          {social.blocks.length === 0 ? (
            <FriendsEmpty
              icon={<ShieldIcon />}
              title="No blocked players"
              body="Blocking a player removes any existing friendship and prevents direct messages and friend requests in both directions."
            />
          ) : (
            <div className="fr-player-cards">
              {social.blocks.map((entry) => (
                <article key={entry.blockedUuid} className="fr-player-card">
                  <div className="fr-player-card-id">
                    <SkinHead
                      uuid={entry.blockedUuid}
                      name={entry.player?.username ?? entry.blockedUuid}
                      skinUrl={entry.player?.skinUrl ?? undefined}
                      size={38}
                    />
                    <div>
                      <h3>{entry.player?.username ?? entry.blockedUuid}</h3>
                      {entry.player && <MapleRoleBadgeLine player={entry.player} />}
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
                      Unblock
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
            <h2>Social & privacy controls</h2>
          </header>
          <p className="muted">
            Changes sync immediately across the Maple Website, Launcher, and in-game Mod.
          </p>

          <div className="fr-privacy-grid">
            <label className="fr-privacy-field">
              <span className="fr-privacy-label">Who can send you friend requests</span>
              <select
                value={privacyDraft.friendRequestsPolicy}
                onChange={(e) => {
                  const val = e.target.value as FriendRequestsPolicy;
                  setPrivacyDraft((p) => ({ ...p, friendRequestsPolicy: val }));
                  void social.updatePrivacy({ friendRequestsPolicy: val });
                }}
              >
                <option value="everyone">Everyone</option>
                <option value="nobody">Nobody</option>
              </select>
            </label>

            <label className="fr-privacy-field">
              <span className="fr-privacy-label">Who can see your online & server presence</span>
              <select
                value={privacyDraft.presencePolicy}
                onChange={(e) => {
                  const val = e.target.value as PresencePolicy;
                  setPrivacyDraft((p) => ({ ...p, presencePolicy: val }));
                  void social.updatePrivacy({ presencePolicy: val });
                }}
              >
                <option value="friends">Friends only</option>
                <option value="nobody">Hidden (appear offline)</option>
              </select>
            </label>

            <label className="fr-privacy-field">
              <span className="fr-privacy-label">Who can send you 1-to-1 private messages</span>
              <select
                value={privacyDraft.dmPolicy}
                onChange={(e) => {
                  const val = e.target.value as DmPolicy;
                  setPrivacyDraft((p) => ({ ...p, dmPolicy: val }));
                  void social.updatePrivacy({ dmPolicy: val });
                }}
              >
                <option value="friends">Friends only</option>
                <option value="everyone">Everyone</option>
                <option value="nobody">Nobody</option>
              </select>
            </label>
          </div>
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
              <h2>{inspectedPlayer.player.username}</h2>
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
                <MapleRoleBadgeLine player={inspectedPlayer.player} />
                {inspectedPlayer.presenceDetail && (
                  <p className="fr-thread-status">
                    <PresenceDot bucket={inspectedPlayer.bucket ?? "offline"} />
                    {inspectedPlayer.presenceDetail}
                  </p>
                )}
                <p className="mono muted">{inspectedPlayer.player.minecraftUuid}</p>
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
              <Button
                variant="secondary"
                size="sm"
                onClick={() => {
                  const friend = social.friends.find(
                    (f) => f.player.minecraftUuid === inspectedPlayer.player.minecraftUuid,
                  );
                  setInspectedPlayer(null);
                  if (friend) setConfirmRemove(friend);
                }}
              >
                Remove friend
              </Button>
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

            <label className="fr-privacy-field">
              <span className="fr-privacy-label">Category</span>
              <select
                value={reportCategory}
                onChange={(e) => setReportCategory(e.target.value as SocialReportCategory)}
              >
                <option value="harassment">Harassment</option>
                <option value="spam">Spam</option>
                <option value="scam">Scam or phishing</option>
                <option value="impersonation">Impersonation</option>
                <option value="other">Other</option>
              </select>
            </label>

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
    </div>
  );
}
