import { useEffect, useMemo, useRef, useState, type FormEvent, type KeyboardEvent } from "react";
import type {
  DmMessage,
  DmPolicy,
  FriendRequestsPolicy,
  PresencePolicy,
  SocialPlayerCard,
  SocialPresence,
  SocialReportCategory,
} from "../api/types";
import { Button } from "../components/Button";
import { FrontIcon } from "../components/FrontPrimitives";
import { RefreshArrowIcon } from "../components/Icons";
import { MapleIdentityTag } from "../components/MapleIdentityTag";
import type { PageId } from "../components/Navigation";
import { SkinHead } from "../components/SkinHead";
import { Banner } from "../components/ui";
import {
  normalizeUuidHex,
  resolveSocialPlayerPresentation,
  summarizePresence,
} from "../core/social";
import type { MapleAccount } from "../hooks/useMapleAccount";
import type { MapleSocialState } from "../hooks/useMapleSocial";

type RosterTab = "friends" | "requests" | "find" | "blocked" | "privacy";

interface ReportTarget {
  uuid: string;
  username: string;
  conversationId?: string | null;
  message?: DmMessage | null;
}

const REPORT_CATEGORIES: ReadonlyArray<{ id: SocialReportCategory; label: string }> = [
  { id: "harassment", label: "Harassment" },
  { id: "spam", label: "Spam" },
  { id: "scam", label: "Scam / Phishing" },
  { id: "impersonation", label: "Impersonation" },
  { id: "inappropriate_content", label: "Inappropriate Content" },
  { id: "other", label: "Other" },
];

function formatShortTime(iso: string | null | undefined): string {
  if (!iso) return "";
  const ms = Date.parse(iso);
  if (!Number.isFinite(ms)) return "";
  return new Date(ms).toLocaleTimeString([], { hour: "2-digit", minute: "2-digit" });
}

function formatShortDate(iso: string | null | undefined): string {
  if (!iso) return "";
  const ms = Date.parse(iso);
  if (!Number.isFinite(ms)) return "";
  return new Date(ms).toLocaleDateString([], { year: "numeric", month: "short", day: "numeric" });
}

function presenceToneClass(status: string | undefined, hidden?: boolean): string {
  if (hidden || status === "offline" || !status) return "is-offline";
  if (status === "away") return "is-away";
  return "is-online";
}

function presenceStateLabel(status: string | undefined, hidden?: boolean): "Online" | "Away" | "Offline" {
  if (hidden || status === "offline" || !status) return "Offline";
  if (status === "away") return "Away";
  return "Online";
}

function insideDesktopRuntime(): boolean {
  return typeof window !== "undefined" && "__TAURI_INTERNALS__" in window;
}

function fallbackCard(uuid: string, username?: string | null): SocialPlayerCard {
  return {
    minecraftUuid: uuid,
    username: username?.trim() || uuid,
    skinUrl: null,
    skinVariant: null,
    mapleVerified: true,
    rank: null,
    primaryRole: null,
    mapleIcon: null,
    maplePlusActive: false,
    equippedBadgeId: null,
    equippedBadge: null,
  };
}

export function SocialPage({
  maple,
  social,
  activeServer,
  onNavigate,
}: {
  maple: MapleAccount;
  social: MapleSocialState;
  activeServer: string | null;
  onNavigate: (page: PageId) => void;
}) {
  const [tab, setTab] = useState<RosterTab>("friends");
  const [searchQuery, setSearchQuery] = useState("");
  const [quickUsername, setQuickUsername] = useState("");
  const [composer, setComposer] = useState("");
  const [feedback, setFeedback] = useState<{ tone: "good" | "info"; text: string } | null>(null);
  const [reportTarget, setReportTarget] = useState<ReportTarget | null>(null);
  const [reportCategory, setReportCategory] = useState<SocialReportCategory>("harassment");
  const [reportReason, setReportReason] = useState("");

  const threadEndRef = useRef<HTMLDivElement>(null);
  const signedIn = Boolean(maple.snapshot?.signedIn);
  const selfUuid = normalizeUuidHex(maple.snapshot?.minecraftUuid);

  const sortedFriends = useMemo(() => {
    const rank = (status: string, hidden?: boolean) => {
      if (hidden || status === "offline") return 2;
      if (status === "away") return 1;
      return 0;
    };
    return [...social.friends].sort((a, b) => {
      const diff = rank(a.presence.status, a.presence.hidden) - rank(b.presence.status, b.presence.hidden);
      if (diff !== 0) return diff;
      return (a.player.username ?? a.player.minecraftUuid).localeCompare(
        b.player.username ?? b.player.minecraftUuid,
      );
    });
  }, [social.friends]);

  const activeConversation = useMemo(
    () => social.conversations.find((c) => c.id === social.activeConversationId) ?? null,
    [social.conversations, social.activeConversationId],
  );

  const activeMessages = useMemo(
    () => (activeConversation ? (social.messagesByConversation[activeConversation.id] ?? []) : []),
    [activeConversation, social.messagesByConversation],
  );

  useEffect(() => {
    const node = threadEndRef.current;
    if (node && typeof node.scrollIntoView === "function") {
      node.scrollIntoView({ behavior: "smooth", block: "end" });
    }
  }, [activeMessages.length, activeConversation?.id]);

  // Auto-select first conversation on initial entry if none is selected.
  useEffect(() => {
    if (!signedIn || social.activeConversationId || social.conversations.length === 0) return;
    const first = social.conversations[0];
    if (first) {
      void social.openConversation({ peerUuid: first.peerUuid });
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [signedIn, social.conversations.length]);

  useEffect(() => {
    const onKey = (e: KeyboardEvent | globalThis.KeyboardEvent) => {
      if (e.key !== "Escape") return;
      if (reportTarget) {
        setReportTarget(null);
      } else if (social.inspectedProfile) {
        social.closePlayerProfile();
      }
    };
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, [reportTarget, social]);

  const incomingCount = social.incomingRequests.length;
  const outgoingCount = social.outgoingRequests.length;
  const totalRequests = incomingCount + outgoingCount;

  const relationshipLookup = useMemo(() => {
    const friendUuids = new Set(social.friends.map((f) => normalizeUuidHex(f.player.minecraftUuid)));
    const friendByUuid = new Map(
      social.friends.map((f) => [normalizeUuidHex(f.player.minecraftUuid), f]),
    );
    const incomingMap = new Map(
      social.incomingRequests.map((r) => [normalizeUuidHex(r.senderUuid), r.id]),
    );
    const outgoingMap = new Map(
      social.outgoingRequests.map((r) => [normalizeUuidHex(r.recipientUuid), r.id]),
    );
    const blockedUuids = new Set(social.blocks.map((b) => normalizeUuidHex(b.blockedUuid)));
    return { friendUuids, friendByUuid, incomingMap, outgoingMap, blockedUuids };
  }, [social.friends, social.incomingRequests, social.outgoingRequests, social.blocks]);

  const otherConversations = useMemo(
    () =>
      social.conversations.filter(
        (c) => !relationshipLookup.friendUuids.has(normalizeUuidHex(c.peerUuid)),
      ),
    [social.conversations, relationshipLookup.friendUuids],
  );

  const convUnreadByPeer = useMemo(() => {
    const map = new Map<string, number>();
    for (const c of social.conversations) {
      if (c.unreadCount > 0) map.set(normalizeUuidHex(c.peerUuid), c.unreadCount);
    }
    return map;
  }, [social.conversations]);

  const presenceFor = (uuid: string, direct?: SocialPresence | null): SocialPresence | null => {
    const hex = normalizeUuidHex(uuid);
    return (hex ? social.presenceByUuid[hex] : undefined) ?? direct ?? null;
  };

  if (!signedIn) {
    return (
      <div className="page social-page">
        <header className="page-head">
          <div>
            <span className="section-kicker">MAPLE SOCIAL</span>
            <h1>Friends &amp; Private Chat</h1>
            <p className="muted">
              Connect your verified Maple Account to see friends online, send friend requests, and message privately across the Launcher and Fabric Mod.
            </p>
          </div>
        </header>

        <section className="social-empty-card">
          <div className="social-empty-icon" aria-hidden="true">
            <FrontIcon name="users" size={28} />
          </div>
          <h2>Sign in to Maple Social</h2>
          <p className="muted">
            Friends, presence status, and 1-to-1 private messages use your verified Minecraft account linked to Maple.
          </p>
          <div className="row">
            <Button variant="primary" size="md" onClick={() => onNavigate("accounts")}>
              Go to Accounts
            </Button>
            {!insideDesktopRuntime() && (
              <Button
                variant="secondary"
                size="md"
                onClick={() => void maple.signIn("demo")}
              >
                Enable Browser Preview Demo
              </Button>
            )}
          </div>
        </section>
      </div>
    );
  }

  const handleSend = async (e?: FormEvent) => {
    if (e) e.preventDefault();
    if (!activeConversation || !composer.trim() || !social.isOnline) return;
    const text = composer;
    const ok = await social.sendMessage(activeConversation.id, text);
    if (ok) {
      setComposer("");
      setFeedback(null);
    }
  };

  const handleComposerKeyDown = (e: KeyboardEvent<HTMLTextAreaElement>) => {
    if (e.key === "Enter" && !e.shiftKey) {
      e.preventDefault();
      void handleSend();
    }
  };

  const handleQuickAdd = async (e: FormEvent) => {
    e.preventDefault();
    const target = quickUsername.trim();
    if (!target || !social.isOnline) return;
    const ok = await social.sendFriendRequest({ targetUsername: target });
    if (ok) {
      setQuickUsername("");
      setFeedback({ tone: "good", text: `Friend request sent to ${target}.` });
    }
  };

  const handleSearch = async (e: FormEvent) => {
    e.preventDefault();
    await social.searchPlayers(searchQuery);
  };

  const handleSubmitReport = async (e: FormEvent) => {
    e.preventDefault();
    if (!reportTarget || !reportReason.trim()) return;
    const ok = await social.submitReport({
      reportedUuid: reportTarget.uuid,
      reportedUsername: reportTarget.username,
      category: reportCategory,
      reason: reportReason.trim(),
      conversationId: reportTarget.conversationId ?? null,
      messageId: reportTarget.message?.id ?? null,
    });
    if (ok) {
      setReportTarget(null);
      setReportReason("");
      setFeedback({ tone: "info", text: "Report submitted to Maple moderation." });
    }
  };

  const renderPlayerName = (
    player: SocialPlayerCard | null | undefined,
    fallbackName = "Maple Player",
    showRoleLabel = true,
  ) => {
    const info = resolveSocialPlayerPresentation(player, fallbackName);
    return (
      <span className="social-player-identity">
        <MapleIdentityTag name={info.displayName} rank={info.rank} badge={info.badge} />
        {showRoleLabel && info.primaryRoleLabel && (
          <span
            className="social-role-label"
            style={
              info.primaryRoleColor
                ? {
                    color: info.primaryRoleColor,
                    borderColor: `${info.primaryRoleColor}44`,
                    backgroundColor: `${info.primaryRoleColor}14`,
                  }
                : undefined
            }
          >
            {info.primaryRoleLabel}
          </span>
        )}
      </span>
    );
  };

  const activePeerName =
    activeConversation?.peer?.username?.trim() || activeConversation?.peerUuid || "Player";
  const activePeerPresence = activeConversation
    ? presenceFor(activeConversation.peerUuid, activeConversation.peerPresence)
    : null;

  const inspected = social.inspectedProfile;
  const inspectedUuid = inspected ? normalizeUuidHex(inspected.player.minecraftUuid) : "";
  const inspectedPresence = inspected
    ? presenceFor(inspectedUuid, inspected.presence)
    : null;
  const inspectedFriend = inspectedUuid ? relationshipLookup.friendByUuid.get(inspectedUuid) : undefined;
  const inspectedIncomingId = inspectedUuid ? relationshipLookup.incomingMap.get(inspectedUuid) : undefined;
  const inspectedOutgoingId = inspectedUuid ? relationshipLookup.outgoingMap.get(inspectedUuid) : undefined;
  const inspectedBlocked = inspectedUuid ? relationshipLookup.blockedUuids.has(inspectedUuid) : false;

  const relStatus = inspected?.relationship?.status;
  const profileIsFriend = relStatus === "friends" || Boolean(inspectedFriend);
  const profileIsSelf = relStatus === "self" || (Boolean(selfUuid) && inspectedUuid === selfUuid);
  const profileBlockedByYou = relStatus === "blocked_by_you" || inspectedBlocked;
  const profileBlockedByThem = relStatus === "blocked_by_them";
  const profileIncomingId =
    relStatus === "incoming_request"
      ? inspected?.relationship?.requestId ?? inspectedIncomingId ?? null
      : inspectedIncomingId ?? null;
  const profileOutgoingId =
    relStatus === "outgoing_request"
      ? inspected?.relationship?.requestId ?? inspectedOutgoingId ?? null
      : inspectedOutgoingId ?? null;
  const profileName = inspected?.player.username?.trim() || inspectedUuid || "Maple Player";

  return (
    <div className="page social-page">
      <header className="page-head page-head-row social-head">
        <div>
          <span className="section-kicker">MAPLE SOCIAL</span>
          <h1>Friends &amp; Chat</h1>
          <p className="muted small">
            {activeServer
              ? `Broadcasting presence on ${activeServer}`
              : "Live presence & 1-to-1 private messages across Launcher and Mod"}
          </p>
        </div>

        <div className="social-head-actions">
          <div className="seg" role="group" aria-label="My online presence">
            <button
              type="button"
              className={social.manualStatus === "online" ? "seg-on" : ""}
              aria-pressed={social.manualStatus === "online"}
              onClick={() => void social.setManualPresence("online")}
            >
              Online
            </button>
            <button
              type="button"
              className={social.manualStatus === "away" ? "seg-on" : ""}
              aria-pressed={social.manualStatus === "away"}
              onClick={() => void social.setManualPresence("away")}
            >
              Away
            </button>
          </div>
          <Button
            type="button"
            variant="ghost"
            size="sm"
            loading={social.loading}
            icon={<RefreshArrowIcon />}
            onClick={() => void social.refreshAll()}
          >
            Refresh
          </Button>
        </div>
      </header>

      {!social.isOnline && (
        <Banner tone="warn" title="You are offline">
          Connection unavailable. Friends, live presence, and direct messages will resume automatically when your network reconnects.
        </Banner>
      )}

      {social.error && (
        <Banner tone="bad" title="Social action could not be completed">
          <div className="social-banner-row">
            <span>{social.error}</span>
            <div className="row">
              <Button type="button" size="sm" variant="secondary" onClick={() => void social.refreshAll()}>
                Retry
              </Button>
              <Button type="button" size="sm" variant="ghost" onClick={social.clearError}>
                Dismiss
              </Button>
            </div>
          </div>
        </Banner>
      )}

      {feedback && (
        <Banner tone={feedback.tone} title="Social update">
          <div className="social-banner-row">
            <span>{feedback.text}</span>
            <Button type="button" size="sm" variant="ghost" onClick={() => setFeedback(null)}>
              Dismiss
            </Button>
          </div>
        </Banner>
      )}

      <div className="social-workspace">
        <aside className="social-roster" aria-label="Friends and social directory">
          <div className="social-tabs" role="tablist" aria-label="Social views">
            {(
              [
                { id: "friends", label: `Friends (${sortedFriends.length})` },
                { id: "requests", label: `Requests${totalRequests > 0 ? ` (${totalRequests})` : ""}` },
                { id: "find", label: "Find" },
                { id: "blocked", label: "Blocked" },
                { id: "privacy", label: "Privacy" },
              ] as ReadonlyArray<{ id: RosterTab; label: string }>
            ).map((item) => (
              <button
                key={item.id}
                type="button"
                role="tab"
                aria-selected={tab === item.id}
                className={`social-tab ${tab === item.id ? "is-on" : ""}`.trim()}
                onClick={() => setTab(item.id)}
              >
                {item.label}
              </button>
            ))}
          </div>

          {tab === "friends" && (
            <div className="social-list-wrap">
              <form className="social-quick-add" onSubmit={handleQuickAdd}>
                <input
                  type="text"
                  placeholder="Add friend by IGN…"
                  aria-label="Add friend by IGN"
                  value={quickUsername}
                  onChange={(e) => setQuickUsername(e.target.value)}
                />
                <Button
                  type="submit"
                  size="sm"
                  variant="secondary"
                  disabled={social.busy || !social.isOnline || !quickUsername.trim()}
                >
                  Add
                </Button>
              </form>

              {social.loading && sortedFriends.length === 0 ? (
                <div className="social-pane-empty">
                  <p className="muted small">Loading friends…</p>
                </div>
              ) : sortedFriends.length === 0 ? (
                <div className="social-pane-empty">
                  <p className="muted small">
                    No Maple friends yet. Switch to <strong>Find</strong> or enter an IGN above to send a friend request.
                  </p>
                </div>
              ) : (
                <ul className="social-friend-list">
                  {sortedFriends.map((entry) => {
                    const uuid = normalizeUuidHex(entry.player.minecraftUuid);
                    const isSelected = activeConversation?.peerUuid === uuid;
                    const unread = convUnreadByPeer.get(uuid) ?? 0;
                    const presence = presenceFor(uuid, entry.presence);
                    const tone = presenceToneClass(presence?.status, presence?.hidden);
                    const playerLabel = entry.player.username ?? uuid;
                    return (
                      <li
                        key={entry.friendshipId}
                        className={`social-friend-row ${isSelected ? "is-active" : ""}`.trim()}
                      >
                        <button
                          type="button"
                          className="social-friend-main"
                          onClick={() => void social.openConversation({ peerUuid: uuid })}
                        >
                          <span className="social-avatar-wrap">
                            <SkinHead uuid={uuid} name={entry.player.username} size={36} />
                            <span
                              className={`social-presence-dot ${tone}`}
                              aria-hidden="true"
                            />
                          </span>
                          <span className="social-friend-copy">
                            <span className="social-friend-name">{renderPlayerName(entry.player)}</span>
                            <small className={`social-friend-presence ${tone}`}>
                              {summarizePresence(
                                presence?.status,
                                presence?.serverAddress,
                                presence?.hidden,
                              )}
                            </small>
                          </span>
                          {unread > 0 && (
                            <span className="social-unread-badge" aria-label={`${unread} unread messages`}>
                              {unread > 99 ? "99+" : unread}
                            </span>
                          )}
                        </button>
                        <div className="social-row-actions">
                          <Button
                            type="button"
                            size="sm"
                            variant="ghost"
                            aria-label={`View ${playerLabel} profile`}
                            onClick={() => void social.inspectPlayerProfile(entry.player, presence)}
                          >
                            Profile
                          </Button>
                          <Button
                            type="button"
                            size="sm"
                            variant="ghost"
                            aria-label={`Remove ${playerLabel}`}
                            onClick={() => void social.removeFriend(uuid)}
                          >
                            Remove
                          </Button>
                        </div>
                      </li>
                    );
                  })}
                </ul>
              )}

              {otherConversations.length > 0 && (
                <>
                  <h3 className="social-subhead">Other conversations ({otherConversations.length})</h3>
                  <ul className="social-friend-list">
                    {otherConversations.map((conv) => {
                      const uuid = normalizeUuidHex(conv.peerUuid);
                      const isSelected = activeConversation?.id === conv.id;
                      const peerCard = conv.peer ?? fallbackCard(uuid, conv.peerUuid);
                      const presence = presenceFor(uuid, conv.peerPresence);
                      const tone = presenceToneClass(presence?.status, presence?.hidden);
                      return (
                        <li
                          key={conv.id}
                          className={`social-friend-row ${isSelected ? "is-active" : ""}`.trim()}
                        >
                          <button
                            type="button"
                            className="social-friend-main"
                            onClick={() => void social.openConversation({ peerUuid: uuid })}
                          >
                            <span className="social-avatar-wrap">
                              <SkinHead uuid={uuid} name={peerCard.username} size={34} />
                              <span className={`social-presence-dot ${tone}`} aria-hidden="true" />
                            </span>
                            <span className="social-friend-copy">
                              <span className="social-friend-name">{renderPlayerName(peerCard, uuid)}</span>
                              <small className="social-friend-presence">
                                {conv.lastMessagePreview || "Direct message"}
                              </small>
                            </span>
                            {conv.unreadCount > 0 && (
                              <span className="social-unread-badge" aria-label={`${conv.unreadCount} unread messages`}>
                                {conv.unreadCount > 99 ? "99+" : conv.unreadCount}
                              </span>
                            )}
                          </button>
                          <div className="social-row-actions">
                            <Button
                              type="button"
                              size="sm"
                              variant="ghost"
                              aria-label={`View ${peerCard.username ?? uuid} profile`}
                              onClick={() => void social.inspectPlayerProfile(peerCard, presence)}
                            >
                              Profile
                            </Button>
                          </div>
                        </li>
                      );
                    })}
                  </ul>
                </>
              )}
            </div>
          )}

          {tab === "requests" && (
            <div className="social-list-wrap">
              <h3 className="social-subhead">Incoming ({incomingCount})</h3>
              {incomingCount === 0 ? (
                <p className="muted small">No incoming friend requests.</p>
              ) : (
                <ul className="social-friend-list">
                  {social.incomingRequests.map((req) => {
                    const card = req.player ?? fallbackCard(req.senderUuid, req.senderUuid);
                    return (
                      <li key={req.id} className="social-friend-row">
                        <button
                          type="button"
                          className="social-friend-main"
                          onClick={() => void social.inspectPlayerProfile(card)}
                        >
                          <SkinHead
                            uuid={req.player?.minecraftUuid ?? req.senderUuid}
                            name={req.player?.username ?? req.senderUuid}
                            size={34}
                          />
                          <span className="social-friend-copy">
                            <span className="social-friend-name">{renderPlayerName(req.player, req.senderUuid)}</span>
                            <small className="social-friend-presence">Wants to be friends</small>
                          </span>
                        </button>
                        <div className="social-row-actions">
                          <Button
                            type="button"
                            size="sm"
                            variant="primary"
                            disabled={social.busy}
                            onClick={() => void social.acceptFriendRequest(req.id)}
                          >
                            Accept
                          </Button>
                          <Button
                            type="button"
                            size="sm"
                            variant="ghost"
                            disabled={social.busy}
                            onClick={() => void social.rejectFriendRequest(req.id)}
                          >
                            Decline
                          </Button>
                        </div>
                      </li>
                    );
                  })}
                </ul>
              )}

              <h3 className="social-subhead">Outgoing ({outgoingCount})</h3>
              {outgoingCount === 0 ? (
                <p className="muted small">No outgoing friend requests.</p>
              ) : (
                <ul className="social-friend-list">
                  {social.outgoingRequests.map((req) => {
                    const card = req.player ?? fallbackCard(req.recipientUuid, req.recipientUuid);
                    return (
                      <li key={req.id} className="social-friend-row">
                        <button
                          type="button"
                          className="social-friend-main"
                          onClick={() => void social.inspectPlayerProfile(card)}
                        >
                          <SkinHead
                            uuid={req.player?.minecraftUuid ?? req.recipientUuid}
                            name={req.player?.username ?? req.recipientUuid}
                            size={34}
                          />
                          <span className="social-friend-copy">
                            <span className="social-friend-name">{renderPlayerName(req.player, req.recipientUuid)}</span>
                            <small className="social-friend-presence">Pending response</small>
                          </span>
                        </button>
                        <div className="social-row-actions">
                          <Button
                            type="button"
                            size="sm"
                            variant="ghost"
                            disabled={social.busy}
                            onClick={() => void social.cancelFriendRequest(req.id)}
                          >
                            Cancel
                          </Button>
                        </div>
                      </li>
                    );
                  })}
                </ul>
              )}
            </div>
          )}

          {tab === "find" && (
            <div className="social-list-wrap">
              <form className="social-quick-add" onSubmit={handleSearch} role="search">
                <input
                  type="search"
                  placeholder="Search Maple players…"
                  aria-label="Search Maple players"
                  value={searchQuery}
                  onChange={(e) => setSearchQuery(e.target.value)}
                />
                <Button type="submit" size="sm" variant="primary" loading={social.searching} disabled={!social.isOnline}>
                  Search
                </Button>
              </form>

              {social.searchResults.length === 0 ? (
                <p className="muted small">
                  {searchQuery.trim()
                    ? social.searching
                      ? "Searching directory…"
                      : "No players matched your query."
                    : "Enter a Minecraft username to search verified Maple players."}
                </p>
              ) : (
                <ul className="social-friend-list">
                  {social.searchResults.map((p) => {
                    const uuid = normalizeUuidHex(p.minecraftUuid);
                    const isFriend = relationshipLookup.friendUuids.has(uuid);
                    const incomingReqId = relationshipLookup.incomingMap.get(uuid);
                    const outgoingReqId = relationshipLookup.outgoingMap.get(uuid);
                    const isBlocked = relationshipLookup.blockedUuids.has(uuid);
                    const presence = presenceFor(uuid);
                    const tone = presenceToneClass(presence?.status, presence?.hidden);
                    const relLabel = isFriend
                      ? "Friend"
                      : isBlocked
                        ? "Blocked"
                        : outgoingReqId
                          ? "Request sent"
                          : incomingReqId
                            ? "Incoming request"
                            : "Maple player";
                    const presLabel = presence
                      ? summarizePresence(presence.status, presence.serverAddress, presence.hidden)
                      : "Offline";

                    return (
                      <li key={uuid} className="social-friend-row">
                        <button
                          type="button"
                          className="social-friend-main"
                          onClick={() => void social.inspectPlayerProfile(p, presence)}
                        >
                          <span className="social-avatar-wrap">
                            <SkinHead uuid={uuid} name={p.username} size={34} />
                            <span className={`social-presence-dot ${tone}`} aria-hidden="true" />
                          </span>
                          <span className="social-friend-copy">
                            <span className="social-friend-name">{renderPlayerName(p)}</span>
                            <small className={`social-friend-presence ${tone}`}>
                              {presLabel} · {relLabel}
                            </small>
                          </span>
                        </button>
                        <div className="social-row-actions">
                          <Button
                            type="button"
                            size="sm"
                            variant="ghost"
                            aria-label={`View ${p.username ?? uuid} profile`}
                            onClick={() => void social.inspectPlayerProfile(p, presence)}
                          >
                            Profile
                          </Button>
                          {isFriend ? (
                            <Button
                              type="button"
                              size="sm"
                              variant="secondary"
                              onClick={() => void social.openConversation({ peerUuid: uuid })}
                            >
                              Message
                            </Button>
                          ) : incomingReqId ? (
                            <Button
                              type="button"
                              size="sm"
                              variant="primary"
                              disabled={social.busy}
                              onClick={() => void social.acceptFriendRequest(incomingReqId)}
                            >
                              Accept
                            </Button>
                          ) : outgoingReqId ? (
                            <Button
                              type="button"
                              size="sm"
                              variant="ghost"
                              disabled={social.busy}
                              onClick={() => void social.cancelFriendRequest(outgoingReqId)}
                            >
                              Cancel
                            </Button>
                          ) : !isBlocked ? (
                            <Button
                              type="button"
                              size="sm"
                              variant="primary"
                              disabled={social.busy}
                              onClick={() => void social.sendFriendRequest({ targetUuid: uuid })}
                            >
                              Add friend
                            </Button>
                          ) : null}
                        </div>
                      </li>
                    );
                  })}
                </ul>
              )}
            </div>
          )}

          {tab === "blocked" && (
            <div className="social-list-wrap">
              {social.blocks.length === 0 ? (
                <p className="muted small">You have not blocked any players.</p>
              ) : (
                <ul className="social-friend-list">
                  {social.blocks.map((b) => {
                    const card = b.player ?? fallbackCard(b.blockedUuid, b.blockedUuid);
                    return (
                      <li key={b.blockedUuid} className="social-friend-row">
                        <button
                          type="button"
                          className="social-friend-main"
                          onClick={() => void social.inspectPlayerProfile(card)}
                        >
                          <SkinHead uuid={b.blockedUuid} name={b.player?.username ?? b.blockedUuid} size={34} />
                          <span className="social-friend-copy">
                            <span className="social-friend-name">
                              {b.player ? renderPlayerName(b.player) : b.blockedUuid}
                            </span>
                            <small className="social-friend-presence">Blocked player</small>
                          </span>
                        </button>
                        <div className="social-row-actions">
                          <Button
                            type="button"
                            size="sm"
                            variant="secondary"
                            disabled={social.busy}
                            onClick={() => void social.unblockPlayer(b.blockedUuid)}
                          >
                            Unblock
                          </Button>
                        </div>
                      </li>
                    );
                  })}
                </ul>
              )}
            </div>
          )}

          {tab === "privacy" && (
            <div className="social-list-wrap social-privacy-form">
              <label className="social-privacy-field">
                <span>Who can send you friend requests</span>
                <select
                  aria-label="Friend request privacy"
                  value={social.privacy?.friendRequestsPolicy ?? "everyone"}
                  disabled={social.busy}
                  onChange={(e) =>
                    void social.updatePrivacy({
                      friendRequestsPolicy: e.target.value as FriendRequestsPolicy,
                    })
                  }
                >
                  <option value="everyone">Everyone</option>
                  <option value="friends_of_friends">Friends of friends</option>
                  <option value="nobody">Nobody</option>
                </select>
              </label>

              <label className="social-privacy-field">
                <span>Who can see your online status</span>
                <select
                  aria-label="Presence visibility privacy"
                  value={social.privacy?.presencePolicy ?? "friends"}
                  disabled={social.busy}
                  onChange={(e) =>
                    void social.updatePrivacy({
                      presencePolicy: e.target.value as PresencePolicy,
                    })
                  }
                >
                  <option value="everyone">Everyone</option>
                  <option value="friends">Friends only</option>
                  <option value="nobody">Hidden (appear offline)</option>
                </select>
              </label>

              <label className="social-privacy-field">
                <span>Who can send you direct messages</span>
                <select
                  aria-label="Direct message privacy"
                  value={social.privacy?.dmPolicy ?? "friends"}
                  disabled={social.busy}
                  onChange={(e) =>
                    void social.updatePrivacy({
                      dmPolicy: e.target.value as DmPolicy,
                    })
                  }
                >
                  <option value="everyone">Everyone</option>
                  <option value="friends">Friends only</option>
                  <option value="nobody">Nobody</option>
                </select>
              </label>

              <p className="muted small">
                Blocked players can never message you or send friend requests regardless of these settings.
              </p>
            </div>
          )}
        </aside>

        <section className="social-chat-pane" aria-label="Direct message conversation">
          {!activeConversation ? (
            <div className="social-pane-empty">
              <FrontIcon name="message" size={28} />
              <h2>Select a friend to chat</h2>
              <p className="muted small">
                Private 1-to-1 messages sync live between Maple Launcher and Maple Client in-game.
              </p>
            </div>
          ) : (
            <>
              <header className="social-chat-head">
                <div className="social-chat-peer">
                  <span className="social-avatar-wrap">
                    <SkinHead
                      uuid={activeConversation.peerUuid}
                      name={activePeerName}
                      size={38}
                    />
                    <span
                      className={`social-presence-dot ${presenceToneClass(
                        activePeerPresence?.status,
                        activePeerPresence?.hidden,
                      )}`}
                      aria-hidden="true"
                    />
                  </span>
                  <div>
                    <div className="social-chat-peer-name">
                      {renderPlayerName(activeConversation.peer, activePeerName)}
                    </div>
                    <small
                      className={`social-friend-presence ${presenceToneClass(
                        activePeerPresence?.status,
                        activePeerPresence?.hidden,
                      )}`}
                    >
                      {summarizePresence(
                        activePeerPresence?.status,
                        activePeerPresence?.serverAddress,
                        activePeerPresence?.hidden,
                      )}
                    </small>
                  </div>
                </div>
                <div className="row">
                  <Button
                    type="button"
                    size="sm"
                    variant="ghost"
                    onClick={() =>
                      void social.inspectPlayerProfile(
                        activeConversation.peer ?? fallbackCard(activeConversation.peerUuid, activePeerName),
                        activePeerPresence,
                      )
                    }
                  >
                    Profile
                  </Button>
                  <Button
                    type="button"
                    size="sm"
                    variant="ghost"
                    onClick={() =>
                      setReportTarget({
                        uuid: activeConversation.peerUuid,
                        username: activePeerName,
                        conversationId: activeConversation.id,
                      })
                    }
                  >
                    Report
                  </Button>
                  <Button
                    type="button"
                    size="sm"
                    variant="danger"
                    disabled={social.busy}
                    onClick={() => void social.blockPlayer({ targetUuid: activeConversation.peerUuid })}
                  >
                    Block
                  </Button>
                </div>
              </header>

              <div className="social-message-list" role="log" aria-label={`Messages with ${activePeerName}`}>
                {social.hasMoreByConversation[activeConversation.id] && (
                  <div className="social-load-older">
                    <Button
                      type="button"
                      size="sm"
                      variant="ghost"
                      disabled={social.busy}
                      onClick={() => void social.loadOlderMessages(activeConversation.id)}
                    >
                      Load older messages
                    </Button>
                  </div>
                )}

                {social.loadingMessages && activeMessages.length === 0 ? (
                  <p className="muted small social-thread-empty">Loading conversation…</p>
                ) : activeMessages.length === 0 ? (
                  <p className="muted small social-thread-empty">
                    No messages yet. Say hello to {activePeerName}!
                  </p>
                ) : (
                  activeMessages.map((msg) => {
                    const isSelf = normalizeUuidHex(msg.senderUuid) === selfUuid;
                    return (
                      <div
                        key={msg.id}
                        className={`social-msg ${isSelf ? "is-self" : "is-peer"}`.trim()}
                      >
                        <div className="social-msg-meta">
                          <strong>{isSelf ? "You" : activePeerName}</strong>
                          <span>{formatShortTime(msg.createdAtIso)}</span>
                          {!isSelf && (
                            <button
                              type="button"
                              className="social-msg-report-btn"
                              aria-label="Report this message"
                              onClick={() =>
                                setReportTarget({
                                  uuid: activeConversation.peerUuid,
                                  username: activePeerName,
                                  conversationId: activeConversation.id,
                                  message: msg,
                                })
                              }
                            >
                              Report
                            </button>
                          )}
                        </div>
                        <p className="social-msg-body">{msg.body}</p>
                      </div>
                    );
                  })
                )}

                {activeConversation.lastReadAtIso && activeMessages.length > 0 && (
                  <div className="social-read-receipt">
                    Caught up · {formatShortTime(activeConversation.lastReadAtIso)}
                  </div>
                )}

                <div ref={threadEndRef} />
              </div>

              <form className="social-composer" onSubmit={handleSend}>
                {!activeConversation.canSendDirectMessage ? (
                  <p className="social-composer-disabled muted small">
                    {activeConversation.dmDisabledReason ?? "You cannot send direct messages to this player."}
                  </p>
                ) : (
                  <>
                    <textarea
                      rows={2}
                      maxLength={1000}
                      disabled={!social.isOnline}
                      placeholder={
                        social.isOnline
                          ? `Message ${activePeerName}… (Enter to send)`
                          : "Reconnect to send direct messages…"
                      }
                      aria-label={`Message ${activePeerName}`}
                      value={composer}
                      onChange={(e) => setComposer(e.target.value)}
                      onKeyDown={handleComposerKeyDown}
                    />
                    <div className="social-composer-bar">
                      <span className="muted small">{composer.length} / 1000</span>
                      <Button
                        type="submit"
                        size="sm"
                        variant="primary"
                        disabled={!composer.trim() || !social.isOnline || Date.now() < social.rateLimitUntilMs}
                      >
                        Send
                      </Button>
                    </div>
                  </>
                )}
              </form>
            </>
          )}
        </section>
      </div>

      {inspected && (
        <div
          className="modal-backdrop"
          onClick={(e) => {
            if (e.target === e.currentTarget) social.closePlayerProfile();
          }}
        >
          <div className="modal-card social-profile-dialog" role="dialog" aria-modal="true" aria-label="Player profile">
            <div className="social-profile-head">
              <span className="social-avatar-wrap">
                <SkinHead uuid={inspectedUuid} name={profileName} size={56} />
                <span
                  className={`social-presence-dot ${presenceToneClass(
                    inspectedPresence?.status,
                    inspectedPresence?.hidden,
                  )}`}
                  aria-hidden="true"
                />
              </span>
              <div className="social-profile-identity">
                {renderPlayerName(inspected.player, profileName, true)}
                <div className="social-profile-sub">
                  <span
                    className={`social-presence-pill ${presenceToneClass(
                      inspectedPresence?.status,
                      inspectedPresence?.hidden,
                    )}`}
                  >
                    <span className="social-presence-pill-dot" aria-hidden="true" />
                    {presenceStateLabel(inspectedPresence?.status, inspectedPresence?.hidden)}
                  </span>
                  {inspected.player.mapleVerified && (
                    <span className="social-meta-chip">Verified Maple</span>
                  )}
                  {inspected.player.maplePlusActive && (
                    <span className="social-meta-chip is-plus">Maple+</span>
                  )}
                </div>
              </div>
              <Button type="button" size="sm" variant="ghost" onClick={social.closePlayerProfile}>
                Close
              </Button>
            </div>

            <div className="social-profile-details">
              <div className="social-profile-row">
                <span>Activity</span>
                <strong>
                  {summarizePresence(
                    inspectedPresence?.status,
                    inspectedPresence?.serverAddress,
                    inspectedPresence?.hidden,
                  )}
                </strong>
              </div>
              <div className="social-profile-row">
                <span>Relationship</span>
                <strong>
                  {inspected.loading
                    ? "Checking…"
                    : profileIsSelf
                      ? "You"
                      : profileIsFriend
                        ? inspectedFriend?.sinceIso
                          ? `Friends since ${formatShortDate(inspectedFriend.sinceIso)}`
                          : "Friends"
                        : profileBlockedByYou
                          ? "Blocked by you"
                          : profileBlockedByThem
                            ? "Unavailable"
                            : profileIncomingId
                              ? "Incoming friend request"
                              : profileOutgoingId
                                ? "Friend request sent"
                                : "Not friends"}
                </strong>
              </div>
            </div>

            {!profileIsSelf && (
              <div className="social-profile-actions">
                {!profileBlockedByYou && !profileBlockedByThem && (profileIsFriend || inspected.relationship?.canSendDirectMessage) && (
                  <Button
                    type="button"
                    size="sm"
                    variant="primary"
                    onClick={() => {
                      social.closePlayerProfile();
                      void social.openConversation({ peerUuid: inspectedUuid });
                    }}
                  >
                    Message
                  </Button>
                )}

                {profileIsFriend ? (
                  <Button
                    type="button"
                    size="sm"
                    variant="ghost"
                    disabled={social.busy}
                    onClick={() => {
                      void social.removeFriend(inspectedUuid).then((ok) => {
                        if (ok) social.closePlayerProfile();
                      });
                    }}
                  >
                    Remove friend
                  </Button>
                ) : profileIncomingId ? (
                  <>
                    <Button
                      type="button"
                      size="sm"
                      variant="primary"
                      disabled={social.busy}
                      onClick={() =>
                        void social.acceptFriendRequest(profileIncomingId).then((ok) => {
                          if (ok) void social.inspectPlayerProfile(inspected.player, inspectedPresence);
                        })
                      }
                    >
                      Accept request
                    </Button>
                    <Button
                      type="button"
                      size="sm"
                      variant="ghost"
                      disabled={social.busy}
                      onClick={() =>
                        void social.rejectFriendRequest(profileIncomingId).then((ok) => {
                          if (ok) void social.inspectPlayerProfile(inspected.player, inspectedPresence);
                        })
                      }
                    >
                      Decline
                    </Button>
                  </>
                ) : profileOutgoingId ? (
                  <Button
                    type="button"
                    size="sm"
                    variant="ghost"
                    disabled={social.busy}
                    onClick={() =>
                      void social.cancelFriendRequest(profileOutgoingId).then((ok) => {
                        if (ok) void social.inspectPlayerProfile(inspected.player, inspectedPresence);
                      })
                    }
                  >
                    Cancel request
                  </Button>
                ) : profileBlockedByYou ? (
                  <Button
                    type="button"
                    size="sm"
                    variant="secondary"
                    disabled={social.busy}
                    onClick={() =>
                      void social.unblockPlayer(inspectedUuid).then((ok) => {
                        if (ok) void social.inspectPlayerProfile(inspected.player, inspectedPresence);
                      })
                    }
                  >
                    Unblock
                  </Button>
                ) : !profileBlockedByThem && (inspected.relationship?.canSendFriendRequest ?? true) ? (
                  <Button
                    type="button"
                    size="sm"
                    variant="primary"
                    disabled={social.busy}
                    onClick={() =>
                      void social.sendFriendRequest({ targetUuid: inspectedUuid }).then((ok) => {
                        if (ok) void social.inspectPlayerProfile(inspected.player, inspectedPresence);
                      })
                    }
                  >
                    Add friend
                  </Button>
                ) : null}

                {!profileBlockedByYou && (
                  <Button
                    type="button"
                    size="sm"
                    variant="danger"
                    disabled={social.busy}
                    onClick={() =>
                      void social.blockPlayer({ targetUuid: inspectedUuid }).then((ok) => {
                        if (ok) social.closePlayerProfile();
                      })
                    }
                  >
                    Block
                  </Button>
                )}

                <Button
                  type="button"
                  size="sm"
                  variant="ghost"
                  onClick={() => {
                    social.closePlayerProfile();
                    setReportTarget({ uuid: inspectedUuid, username: profileName });
                  }}
                >
                  Report
                </Button>
              </div>
            )}
          </div>
        </div>
      )}

      {reportTarget && (
        <div
          className="modal-backdrop"
          onClick={(e) => {
            if (e.target === e.currentTarget) setReportTarget(null);
          }}
        >
          <div className="modal-card social-report-dialog" role="dialog" aria-modal="true" aria-label="Report player">
            <h2>Report {reportTarget.username}</h2>
            {reportTarget.message && (
              <p className="social-report-excerpt muted small">
                Message: “{reportTarget.message.body}”
              </p>
            )}
            <form onSubmit={handleSubmitReport} className="social-report-form">
              <label className="social-privacy-field">
                <span>Reason category</span>
                <select
                  value={reportCategory}
                  onChange={(e) => setReportCategory(e.target.value as SocialReportCategory)}
                >
                  {REPORT_CATEGORIES.map((c) => (
                    <option key={c.id} value={c.id}>
                      {c.label}
                    </option>
                  ))}
                </select>
              </label>
              <label className="social-privacy-field">
                <span>Details</span>
                <textarea
                  rows={3}
                  maxLength={500}
                  required
                  placeholder="Describe the issue for Maple moderation…"
                  value={reportReason}
                  onChange={(e) => setReportReason(e.target.value)}
                />
              </label>
              <div className="row" style={{ justifyContent: "flex-end" }}>
                <Button type="button" variant="ghost" size="sm" onClick={() => setReportTarget(null)}>
                  Cancel
                </Button>
                <Button type="submit" variant="danger" size="sm" disabled={social.busy || !reportReason.trim()}>
                  Submit report
                </Button>
              </div>
            </form>
          </div>
        </div>
      )}
    </div>
  );
}
