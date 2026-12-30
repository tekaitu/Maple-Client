import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import { api, errorMessage } from "../api/client";
import type {
  DmConversation,
  DmMessage,
  DmPolicy,
  FriendRequestsPolicy,
  MapleAccountSnapshot,
  PresencePolicy,
  SocialBlockEntry,
  SocialFriend,
  SocialFriendRequest,
  SocialPlayerCard,
  SocialPresenceStatus,
  SocialPrivacySettings,
  SocialRelationship,
  SocialReport,
  SocialReportCategory,
} from "../api/types";
import { notify } from "../core/notifications";
import {
  applySocialEvents,
  createClientNonce,
  isFriendLimitError,
  mergeDmMessages,
  resolveFriendsLimitState,
  sortConversations,
  totalSocialAttentionCount,
  totalUnreadMessages,
  validateDmBody,
  validateReportReason,
  type FriendsLimitMeta,
  type FriendsLimitState,
} from "../core/social";

export interface ThreadCursorState {
  hasMore: boolean;
  prevCursor: string | null;
  loading: boolean;
  loadingOlder: boolean;
  error: string | null;
}

export interface UseSocialOptions {
  mapleSnapshot: MapleAccountSnapshot | null;
  activeOnFriendsPage: boolean;
  gameRunning: boolean;
  serverAddress: string | null;
}

export interface SocialController {
  eligible: boolean;
  selfUuid: string | null;
  selfStatus: SocialPresenceStatus;
  loading: boolean;
  error: string | null;
  friends: SocialFriend[];
  incomingRequests: SocialFriendRequest[];
  outgoingRequests: SocialFriendRequest[];
  blocks: SocialBlockEntry[];
  conversations: DmConversation[];
  activeConversationId: string | null;
  activeMessages: DmMessage[];
  activeThreadState: ThreadCursorState;
  privacy: SocialPrivacySettings | null;
  limitState: FriendsLimitState;
  lastErrorFriendLimit: boolean;
  unreadCount: number;
  pendingIncomingCount: number;
  attentionCount: number;
  busyAction: string | null;
  clearError: () => void;
  setSelfStatus: (status: SocialPresenceStatus) => Promise<void>;
  refreshAll: () => Promise<void>;
  selectConversation: (conversationId: string | null) => Promise<void>;
  openConversationWith: (targetUuid: string) => Promise<DmConversation | null>;
  loadOlderMessages: (conversationId: string) => Promise<void>;
  sendDirectMessage: (conversationId: string, rawBody: string, nonceOverride?: string | null) => Promise<boolean>;
  markConversationRead: (conversationId: string, lastReadMessageId?: string | null) => Promise<void>;
  searchPlayers: (query: string) => Promise<SocialPlayerCard[]>;
  getRelationship: (targetUuid: string) => Promise<SocialRelationship>;
  sendFriendRequest: (target: string) => Promise<boolean>;
  acceptFriendRequest: (requestId: string) => Promise<boolean>;
  rejectFriendRequest: (requestId: string) => Promise<boolean>;
  cancelFriendRequest: (requestId: string) => Promise<boolean>;
  removeFriend: (targetUuid: string) => Promise<boolean>;
  blockPlayer: (target: string, reason?: string | null) => Promise<boolean>;
  unblockPlayer: (targetUuid: string) => Promise<boolean>;
  updatePrivacy: (patch: {
    friendRequestsPolicy?: FriendRequestsPolicy;
    presencePolicy?: PresencePolicy;
    dmPolicy?: DmPolicy;
  }) => Promise<boolean>;
  submitReport: (input: {
    reportedTarget: string;
    category: SocialReportCategory | string;
    reason: string;
    conversationId?: string | null;
    messageId?: string | null;
  }) => Promise<SocialReport | null>;
}

const DEFAULT_THREAD_STATE: ThreadCursorState = {
  hasMore: false,
  prevCursor: null,
  loading: false,
  loadingOlder: false,
  error: null,
};

export function useSocial({
  mapleSnapshot,
  activeOnFriendsPage,
  gameRunning,
  serverAddress,
}: UseSocialOptions): SocialController {
  const eligible = Boolean(
    mapleSnapshot?.signedIn && mapleSnapshot.minecraftVerified && mapleSnapshot.minecraftUuid,
  );
  const selfUuid = eligible ? mapleSnapshot?.minecraftUuid ?? null : null;

  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [busyAction, setBusyAction] = useState<string | null>(null);

  const [friends, setFriends] = useState<SocialFriend[]>([]);
  const [incomingRequests, setIncomingRequests] = useState<SocialFriendRequest[]>([]);
  const [outgoingRequests, setOutgoingRequests] = useState<SocialFriendRequest[]>([]);
  const [blocks, setBlocks] = useState<SocialBlockEntry[]>([]);
  const [conversations, setConversations] = useState<DmConversation[]>([]);
  const [messagesByConversation, setMessagesByConversation] = useState<Record<string, DmMessage[]>>({});
  const [threadStateByConversation, setThreadStateByConversation] = useState<Record<string, ThreadCursorState>>({});
  const [activeConversationId, setActiveConversationId] = useState<string | null>(null);
  const [privacy, setPrivacy] = useState<SocialPrivacySettings | null>(null);
  const [limitMeta, setLimitMeta] = useState<FriendsLimitMeta | null>(null);
  const [lastErrorFriendLimit, setLastErrorFriendLimit] = useState(false);
  const [selfStatus, setSelfStatusState] = useState<SocialPresenceStatus>("online");
  const selfStatusRef = useRef<SocialPresenceStatus>("online");
  selfStatusRef.current = selfStatus;

  const eventsCursorRef = useRef<string | null>(null);
  const activeConversationIdRef = useRef<string | null>(null);
  activeConversationIdRef.current = activeConversationId;
  const activeOnFriendsPageRef = useRef(activeOnFriendsPage);
  activeOnFriendsPageRef.current = activeOnFriendsPage;

  const friendsRef = useRef(friends);
  friendsRef.current = friends;
  const incomingRef = useRef(incomingRequests);
  incomingRef.current = incomingRequests;
  const outgoingRef = useRef(outgoingRequests);
  outgoingRef.current = outgoingRequests;
  const blocksRef = useRef(blocks);
  blocksRef.current = blocks;
  const conversationsRef = useRef(conversations);
  conversationsRef.current = conversations;
  const messagesRef = useRef(messagesByConversation);
  messagesRef.current = messagesByConversation;

  const resetAll = useCallback(() => {
    setLoading(false);
    setError(null);
    setBusyAction(null);
    setFriends([]);
    setIncomingRequests([]);
    setOutgoingRequests([]);
    setBlocks([]);
    setConversations([]);
    setMessagesByConversation({});
    setThreadStateByConversation({});
    setActiveConversationId(null);
    setPrivacy(null);
    setLimitMeta(null);
    setLastErrorFriendLimit(false);
    eventsCursorRef.current = null;
  }, []);

  const loadFriendsAndRequests = useCallback(async () => {
    if (!eligible) return;
    const [friendsRes, reqRes, blocksRes] = await Promise.all([
      api.mapleSocialListFriends(),
      api.mapleSocialListRequests(),
      api.mapleSocialListBlocks(),
    ]);
    setFriends(friendsRes?.friends ?? []);
    setLimitMeta(
      friendsRes
        ? {
            count: friendsRes.count,
            limit: friendsRes.limit,
            maxFriends: friendsRes.maxFriends,
            remaining: friendsRes.remaining,
            isUnlimited: friendsRes.isUnlimited,
            maplePlusActive: friendsRes.maplePlusActive,
          }
        : null,
    );
    setIncomingRequests(reqRes?.incoming ?? []);
    setOutgoingRequests(reqRes?.outgoing ?? []);
    setBlocks(blocksRes?.blocks ?? []);
  }, [eligible]);

  const loadConversationsList = useCallback(async () => {
    if (!eligible) return;
    const res = await api.mapleSocialListConversations(50);
    setConversations(sortConversations(res?.conversations ?? []));
  }, [eligible]);

  const refreshAll = useCallback(async () => {
    if (!eligible) {
      resetAll();
      return;
    }
    setLoading(true);
    setError(null);
    try {
      // One part that can't be had must not take the others with it.
      const problems: unknown[] = [];
      const part = <T,>(load: Promise<T>, show: (value: T) => void) =>
        load.then(show, (problem: unknown) => {
          problems.push(problem);
        });
      await Promise.all([
        part(api.mapleSocialListFriends(), (res) => {
          setFriends(res?.friends ?? []);
          setLimitMeta(
            res
              ? {
                  count: res.count,
                  limit: res.limit,
                  maxFriends: res.maxFriends,
                  remaining: res.remaining,
                  isUnlimited: res.isUnlimited,
                  maplePlusActive: res.maplePlusActive,
                }
              : null,
          );
        }),
        part(api.mapleSocialListRequests(), (res) => {
          setIncomingRequests(res?.incoming ?? []);
          setOutgoingRequests(res?.outgoing ?? []);
        }),
        part(api.mapleSocialListBlocks(), (res) => setBlocks(res?.blocks ?? [])),
        part(api.mapleSocialListConversations(50), (res) => setConversations(sortConversations(res?.conversations ?? []))),
        part(api.mapleSocialGetPrivacy(), (res) => {
          if (res) setPrivacy(res);
        }),
      ]);
      if (problems.length > 0) throw problems[0];
    } catch (e) {
      const msg = errorMessage(e);
      setError(msg);
      setLastErrorFriendLimit(isFriendLimitError(msg));
    } finally {
      setLoading(false);
    }
  }, [eligible, resetAll]);

  const markConversationRead = useCallback(
    async (conversationId: string, lastReadMessageId?: string | null) => {
      if (!eligible) return;
      try {
        const res = await api.mapleSocialMarkRead(conversationId, lastReadMessageId ?? null);
        setConversations((prev) =>
          prev.map((c) =>
            c.id === conversationId
              ? {
                  ...c,
                  unreadCount: res.unreadCount ?? 0,
                  lastReadMessageId: res.lastReadMessageId ?? c.lastReadMessageId,
                  lastReadAtIso: res.lastReadAtIso ?? c.lastReadAtIso,
                }
              : c,
          ),
        );
      } catch {
        // Non-fatal; next sync retries read update cleanly.
      }
    },
    [eligible],
  );

  const loadInitialMessages = useCallback(
    async (conversationId: string) => {
      if (!eligible) return;
      setThreadStateByConversation((prev) => ({
        ...prev,
        [conversationId]: {
          ...(prev[conversationId] ?? DEFAULT_THREAD_STATE),
          loading: true,
          error: null,
        },
      }));
      try {
        const page = await api.mapleSocialFetchMessages(conversationId, { limit: 40 });
        const sorted = mergeDmMessages([], page.messages ?? []);
        setMessagesByConversation((prev) => ({
          ...prev,
          [conversationId]: sorted,
        }));
        setThreadStateByConversation((prev) => ({
          ...prev,
          [conversationId]: {
            hasMore: Boolean(page.hasMore),
            prevCursor: page.prevCursor ?? null,
            loading: false,
            loadingOlder: false,
            error: null,
          },
        }));
        const newest = sorted[sorted.length - 1];
        const targetConv = conversationsRef.current.find((c) => c.id === conversationId);
        if (newest && (targetConv?.unreadCount ?? 0) > 0) {
          void markConversationRead(conversationId, newest.id);
        }
      } catch (e) {
        setThreadStateByConversation((prev) => ({
          ...prev,
          [conversationId]: {
            ...(prev[conversationId] ?? DEFAULT_THREAD_STATE),
            loading: false,
            error: errorMessage(e),
          },
        }));
      }
    },
    [eligible, markConversationRead],
  );

  const selectConversation = useCallback(
    async (conversationId: string | null) => {
      setActiveConversationId(conversationId);
      if (!conversationId || !eligible) return;
      await loadInitialMessages(conversationId);
    },
    [eligible, loadInitialMessages],
  );

  const openConversationWith = useCallback(
    async (targetUuid: string): Promise<DmConversation | null> => {
      if (!eligible) return null;
      setBusyAction(`open:${targetUuid}`);
      setError(null);
      try {
        const res = await api.mapleSocialOpenConversation(targetUuid);
        const conv = res.conversation;
        setConversations((prev) => {
          const rest = prev.filter((c) => c.id !== conv.id);
          return sortConversations([conv, ...rest]);
        });
        setActiveConversationId(conv.id);
        await loadInitialMessages(conv.id);
        return conv;
      } catch (e) {
        setError(errorMessage(e));
        return null;
      } finally {
        setBusyAction(null);
      }
    },
    [eligible, loadInitialMessages],
  );

  const loadOlderMessages = useCallback(
    async (conversationId: string) => {
      if (!eligible) return;
      const state = threadStateByConversation[conversationId];
      if (!state?.hasMore || !state.prevCursor || state.loadingOlder) return;
      setThreadStateByConversation((prev) => ({
        ...prev,
        [conversationId]: {
          ...(prev[conversationId] ?? DEFAULT_THREAD_STATE),
          loadingOlder: true,
          error: null,
        },
      }));
      try {
        const page = await api.mapleSocialFetchMessages(conversationId, {
          before: state.prevCursor,
          limit: 40,
        });
        setMessagesByConversation((prev) => ({
          ...prev,
          [conversationId]: mergeDmMessages(prev[conversationId] ?? [], page.messages ?? []),
        }));
        setThreadStateByConversation((prev) => ({
          ...prev,
          [conversationId]: {
            hasMore: Boolean(page.hasMore),
            prevCursor: page.prevCursor ?? null,
            loading: false,
            loadingOlder: false,
            error: null,
          },
        }));
      } catch (e) {
        setThreadStateByConversation((prev) => ({
          ...prev,
          [conversationId]: {
            ...(prev[conversationId] ?? DEFAULT_THREAD_STATE),
            loadingOlder: false,
            error: errorMessage(e),
          },
        }));
      }
    },
    [eligible, threadStateByConversation],
  );

  const sendDirectMessage = useCallback(
    async (conversationId: string, rawBody: string, nonceOverride?: string | null): Promise<boolean> => {
      if (!eligible) return false;
      const checked = validateDmBody(rawBody);
      if (!checked.ok) {
        setThreadStateByConversation((prev) => ({
          ...prev,
          [conversationId]: {
            ...(prev[conversationId] ?? DEFAULT_THREAD_STATE),
            error: checked.error,
          },
        }));
        return false;
      }
      const nonce = nonceOverride?.trim() || createClientNonce();
      setBusyAction(`send:${conversationId}`);
      setThreadStateByConversation((prev) => ({
        ...prev,
        [conversationId]: {
          ...(prev[conversationId] ?? DEFAULT_THREAD_STATE),
          error: null,
        },
      }));
      try {
        const res = await api.mapleSocialSendMessage(conversationId, checked.body, nonce);
        const sent = res.message;
        setMessagesByConversation((prev) => ({
          ...prev,
          [conversationId]: mergeDmMessages(prev[conversationId] ?? [], [sent]),
        }));
        setConversations((prev) =>
          sortConversations(
            prev.map((conv) =>
              conv.id === conversationId
                ? {
                    ...conv,
                    lastMessageId: sent.id,
                    lastMessagePreview: sent.body.slice(0, 140),
                    lastMessageAtIso: sent.createdAtIso,
                    updatedAtIso: sent.createdAtIso,
                    unreadCount: 0,
                    lastReadMessageId: sent.id,
                    lastReadAtIso: sent.createdAtIso,
                  }
                : conv,
            ),
          ),
        );
        return true;
      } catch (e) {
        setThreadStateByConversation((prev) => ({
          ...prev,
          [conversationId]: {
            ...(prev[conversationId] ?? DEFAULT_THREAD_STATE),
            error: errorMessage(e),
          },
        }));
        return false;
      } finally {
        setBusyAction(null);
      }
    },
    [eligible],
  );

  // Initial sync when user signs in and verifies Minecraft.
  useEffect(() => {
    if (!eligible) {
      resetAll();
      return;
    }
    void refreshAll();
  }, [eligible, refreshAll, resetAll]);

  const setSelfStatus = useCallback(
    async (next: SocialPresenceStatus) => {
      setSelfStatusState(next);
      selfStatusRef.current = next;
      if (!eligible) return;
      try {
        await api.mapleSocialPresenceHeartbeat({
          status: next,
          clientSurface: gameRunning ? "mod" : "launcher",
          serverAddress: next === "offline" ? null : (gameRunning ? serverAddress : null),
        });
      } catch {
        // Non-fatal; next heartbeat retries status update cleanly.
      }
    },
    [eligible, gameRunning, serverAddress],
  );

  // Presence heartbeat (45s + immediate surface/server transitions + visibility awareness).
  useEffect(() => {
    if (!eligible) return;
    let alive = true;
    const sendHeartbeat = () => {
      if (!alive) return;
      const hidden = typeof document !== "undefined" && document.hidden;
      const preferred = selfStatusRef.current;
      const status: SocialPresenceStatus = preferred === "online" && hidden ? "away" : preferred;
      const clientSurface = gameRunning ? "mod" : "launcher";
      void Promise.resolve(
        api.mapleSocialPresenceHeartbeat({
          status,
          clientSurface,
          serverAddress: status === "offline" ? null : (gameRunning ? serverAddress : null),
        }),
      ).catch(() => {});
    };

    sendHeartbeat();
    const timer = window.setInterval(sendHeartbeat, 45_000);
    const onVisibility = () => sendHeartbeat();
    document.addEventListener("visibilitychange", onVisibility);

    return () => {
      alive = false;
      window.clearInterval(timer);
      document.removeEventListener("visibilitychange", onVisibility);
    };
  }, [eligible, gameRunning, serverAddress]);

  // Incremental event polling (4s when Friends page is open, 20s in background).
  useEffect(() => {
    if (!eligible) return;
    let alive = true;
    let timeoutId: number | null = null;
    let inFlight = false;

    const pollOnce = async () => {
      if (!alive || inFlight) return;
      inFlight = true;
      try {
        let safety = 0;
        let hasMore = true;
        while (alive && hasMore && safety < 5) {
          safety += 1;
          const res = await api.mapleSocialPollEvents(eventsCursorRef.current, 50);
          if (!res) break;
          eventsCursorRef.current = res.cursorIso;
          hasMore = Boolean(res.hasMore && res.events.length > 0);
          if (res.events.length === 0) break;

          const focusedConv = activeOnFriendsPageRef.current ? activeConversationIdRef.current : null;
          const applied = applySocialEvents(
            {
              friends: friendsRef.current,
              incomingRequests: incomingRef.current,
              outgoingRequests: outgoingRef.current,
              blocks: blocksRef.current,
              conversations: conversationsRef.current,
              messagesByConversation: messagesRef.current,
            },
            res.events,
            { selfUuid, activeConversationId: focusedConv },
          );

          setFriends(applied.next.friends);
          setConversations(applied.next.conversations);
          setMessagesByConversation(applied.next.messagesByConversation);

          if (focusedConv) {
            const focusedNew = res.events.filter(
              (ev) => ev.type === "dm_message" && ev.conversationId === focusedConv,
            );
            if (focusedNew.length > 0) {
              const lastEv = focusedNew[focusedNew.length - 1];
              if (lastEv?.type === "dm_message") {
                void markConversationRead(focusedConv, lastEv.message.id);
              }
            }
          }

          for (const msg of applied.newIncomingMessages) {
            const conv = applied.next.conversations.find((c) => c.id === msg.conversationId);
            const sender = conv?.peer.username ?? "Friend";
            notify({
              title: `Message from ${sender}`,
              body: msg.body.slice(0, 90),
              tone: "info",
              importance: "important",
              dedupeKey: `dm:${msg.conversationId}`,
              target: { page: "friends", tab: "recent", conversationId: msg.conversationId },
            });
          }

          for (const req of applied.newIncomingRequests) {
            const sender =
              applied.next.friends.find((f) => f.player.minecraftUuid === req.senderUuid)?.player
                .username ?? "A Maple player";
            notify({
              title: "New friend request",
              body: `${sender} sent you a friend request.`,
              tone: "info",
              importance: "important",
              dedupeKey: `friend-req:${req.requestId}`,
              target: { page: "friends", tab: "requests" },
            });
          }

          if (applied.needsFriendsReload || applied.needsRequestsReload) {
            void loadFriendsAndRequests().catch(() => {});
          }
          if (applied.missingConversationIds.length > 0) {
            void loadConversationsList().catch(() => {});
          }
        }
      } catch {
        // Silent background retry on transient failures.
      } finally {
        inFlight = false;
        if (alive) {
          // Quick only while someone is looking at the chat.
          const delay = activeOnFriendsPage && !document.hidden ? 4000 : 20000;
          timeoutId = window.setTimeout(pollOnce, delay);
        }
      }
    };

    const initialDelay = activeOnFriendsPage ? 1200 : 8000;
    timeoutId = window.setTimeout(pollOnce, initialDelay);

    return () => {
      alive = false;
      if (timeoutId !== null) window.clearTimeout(timeoutId);
    };
  }, [
    eligible,
    activeOnFriendsPage,
    selfUuid,
    loadFriendsAndRequests,
    loadConversationsList,
    markConversationRead,
  ]);

  const searchPlayers = useCallback(
    async (query: string) => {
      if (!eligible) return [];
      return api.mapleSocialSearchPlayers(query.trim(), 20);
    },
    [eligible],
  );

  const getRelationship = useCallback(
    async (targetUuid: string) => {
      if (!eligible) {
        throw new Error("Sign in and verify Minecraft to view player relationships.");
      }
      return api.mapleSocialRelationship(targetUuid);
    },
    [eligible],
  );

  const runAction = useCallback(
    async (actionKey: string, work: () => Promise<void>): Promise<boolean> => {
      if (!eligible) return false;
      setBusyAction(actionKey);
      setError(null);
      setLastErrorFriendLimit(false);
      try {
        await work();
        return true;
      } catch (e) {
        const msg = errorMessage(e);
        setError(msg);
        setLastErrorFriendLimit(isFriendLimitError(msg));
        return false;
      } finally {
        setBusyAction(null);
      }
    },
    [eligible],
  );

  const sendFriendRequest = useCallback(
    (target: string) =>
      runAction(`request:${target}`, async () => {
        const res = await api.mapleSocialSendRequest(target);
        if (res.action === "auto_accepted" && res.friendship) {
          notify({
            title: "Friend added",
            body: `${res.friendship.player.username} is now your friend.`,
            tone: "good",
            dedupeKey: `friend-added:${res.friendship.player.minecraftUuid}`,
            target: { page: "friends", tab: "friends", peerUuid: res.friendship.player.minecraftUuid },
          });
        }
        await loadFriendsAndRequests();
      }),
    [loadFriendsAndRequests, runAction],
  );

  const acceptFriendRequest = useCallback(
    (requestId: string) =>
      runAction(`accept:${requestId}`, async () => {
        const res = await api.mapleSocialAcceptRequest(requestId);
        if (res.friendship) {
          notify({
            title: "Friend request accepted",
            body: `You are now friends with ${res.friendship.player.username}.`,
            tone: "good",
            dedupeKey: `friend-accepted:${res.friendship.player.minecraftUuid}`,
            target: { page: "friends", tab: "friends", peerUuid: res.friendship.player.minecraftUuid },
          });
        }
        await loadFriendsAndRequests();
      }),
    [loadFriendsAndRequests, runAction],
  );

  const rejectFriendRequest = useCallback(
    (requestId: string) =>
      runAction(`reject:${requestId}`, async () => {
        await api.mapleSocialRejectRequest(requestId);
        await loadFriendsAndRequests();
      }),
    [loadFriendsAndRequests, runAction],
  );

  const cancelFriendRequest = useCallback(
    (requestId: string) =>
      runAction(`cancel:${requestId}`, async () => {
        await api.mapleSocialCancelRequest(requestId);
        await loadFriendsAndRequests();
      }),
    [loadFriendsAndRequests, runAction],
  );

  const removeFriend = useCallback(
    (targetUuid: string) =>
      runAction(`remove:${targetUuid}`, async () => {
        await api.mapleSocialRemoveFriend(targetUuid);
        await Promise.all([loadFriendsAndRequests(), loadConversationsList()]);
      }),
    [loadConversationsList, loadFriendsAndRequests, runAction],
  );

  const blockPlayer = useCallback(
    (target: string, reason?: string | null) =>
      runAction(`block:${target}`, async () => {
        await api.mapleSocialBlockPlayer(target, reason ?? null);
        await Promise.all([loadFriendsAndRequests(), loadConversationsList()]);
      }),
    [loadConversationsList, loadFriendsAndRequests, runAction],
  );

  const unblockPlayer = useCallback(
    (targetUuid: string) =>
      runAction(`unblock:${targetUuid}`, async () => {
        await api.mapleSocialUnblockPlayer(targetUuid);
        await Promise.all([loadFriendsAndRequests(), loadConversationsList()]);
      }),
    [loadConversationsList, loadFriendsAndRequests, runAction],
  );

  const updatePrivacy = useCallback(
    (patch: {
      friendRequestsPolicy?: FriendRequestsPolicy;
      presencePolicy?: PresencePolicy;
      dmPolicy?: DmPolicy;
    }) =>
      runAction("privacy", async () => {
        const updated = await api.mapleSocialUpdatePrivacy(patch);
        setPrivacy(updated);
      }),
    [runAction],
  );

  const submitReport = useCallback(
    async (input: {
      reportedTarget: string;
      category: SocialReportCategory | string;
      reason: string;
      conversationId?: string | null;
      messageId?: string | null;
    }): Promise<SocialReport | null> => {
      if (!eligible) return null;
      const checked = validateReportReason(input.reason);
      if (!checked.ok) {
        setError(checked.error);
        return null;
      }
      setBusyAction("report");
      setError(null);
      try {
        const created = await api.mapleSocialSubmitReport({
          ...input,
          reason: checked.reason,
        });
        notify({
          title: "Report submitted",
          body: "Maple moderation has received your report.",
          tone: "good",
        });
        return created;
      } catch (e) {
        setError(errorMessage(e));
        return null;
      } finally {
        setBusyAction(null);
      }
    },
    [eligible],
  );

  const unreadCount = useMemo(() => totalUnreadMessages(conversations), [conversations]);
  const pendingIncomingCount = useMemo(
    () => incomingRequests.filter((r) => r.status === "pending").length,
    [incomingRequests],
  );
  const attentionCount = useMemo(
    () => totalSocialAttentionCount(conversations, incomingRequests),
    [conversations, incomingRequests],
  );

  const maplePlusActive = Boolean(
    mapleSnapshot?.signedIn &&
      mapleSnapshot.entitlement?.maplePlus &&
      (!mapleSnapshot.entitlement.expiresAt ||
        Date.parse(mapleSnapshot.entitlement.expiresAt) > Date.now()),
  );
  const limitState = useMemo(
    () => resolveFriendsLimitState(limitMeta, friends.length, maplePlusActive),
    [limitMeta, friends.length, maplePlusActive],
  );

  const activeMessages = activeConversationId ? messagesByConversation[activeConversationId] ?? [] : [];
  const activeThreadState = activeConversationId
    ? threadStateByConversation[activeConversationId] ?? DEFAULT_THREAD_STATE
    : DEFAULT_THREAD_STATE;

  return {
    eligible,
    selfUuid,
    selfStatus,
    loading,
    error,
    friends,
    incomingRequests,
    outgoingRequests,
    blocks,
    conversations,
    activeConversationId,
    activeMessages,
    activeThreadState,
    privacy,
    limitState,
    lastErrorFriendLimit,
    unreadCount,
    pendingIncomingCount,
    attentionCount,
    busyAction,
    clearError: () => {
      setError(null);
      setLastErrorFriendLimit(false);
    },
    setSelfStatus,
    refreshAll,
    selectConversation,
    openConversationWith,
    loadOlderMessages,
    sendDirectMessage,
    markConversationRead,
    searchPlayers,
    getRelationship,
    sendFriendRequest,
    acceptFriendRequest,
    rejectFriendRequest,
    cancelFriendRequest,
    removeFriend,
    blockPlayer,
    unblockPlayer,
    updatePrivacy,
    submitReport,
  };
}
