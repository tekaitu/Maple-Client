import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import { api } from "../api/client";
import type {
  DmConversation,
  DmMessage,
  DmPolicy,
  FriendRequestsPolicy,
  PresencePolicy,
  PresenceStatus,
  SocialBlockEntry,
  SocialFriendEntry,
  SocialFriendRequestsList,
  SocialPlayerCard,
  SocialPrivacySettings,
  SocialReportCategory,
} from "../api/types";
import {
  applySocialEvents,
  countUnreadMessages,
  generateClientNonce,
  mergeDmMessages,
  normalizeUuidHex,
  parseSocialError,
  sortConversations,
  validateDmBody,
} from "../core/social";

export interface MapleSocialState {
  friends: SocialFriendEntry[];
  incomingRequests: SocialFriendRequestsList["incoming"];
  outgoingRequests: SocialFriendRequestsList["outgoing"];
  blocks: SocialBlockEntry[];
  conversations: DmConversation[];
  activeConversationId: string | null;
  messagesByConversation: Record<string, DmMessage[]>;
  hasMoreByConversation: Record<string, boolean>;
  prevCursorByConversation: Record<string, string | null>;
  privacy: SocialPrivacySettings | null;
  searchResults: SocialPlayerCard[];
  searching: boolean;
  loading: boolean;
  busy: boolean;
  error: string | null;
  rateLimitUntilMs: number;
  unreadCount: number;
  clearError: () => void;
  setActiveConversationId: (id: string | null) => void;
  refreshAll: () => Promise<void>;
  openConversation: (input: { peerUuid?: string | null; peerUsername?: string | null }) => Promise<DmConversation | null>;
  loadOlderMessages: (conversationId: string) => Promise<void>;
  sendMessage: (conversationId: string, body: string) => Promise<boolean>;
  markRead: (conversationId: string, lastReadMessageId?: string | null) => Promise<void>;
  searchPlayers: (query: string) => Promise<void>;
  sendFriendRequest: (input: { targetUuid?: string | null; targetUsername?: string | null }) => Promise<boolean>;
  acceptFriendRequest: (requestId: string) => Promise<boolean>;
  rejectFriendRequest: (requestId: string) => Promise<boolean>;
  cancelFriendRequest: (requestId: string) => Promise<boolean>;
  removeFriend: (targetUuid: string) => Promise<boolean>;
  blockPlayer: (input: { targetUuid?: string | null; targetUsername?: string | null; reason?: string | null }) => Promise<boolean>;
  unblockPlayer: (targetUuid: string) => Promise<boolean>;
  updatePrivacy: (input: {
    friendRequestsPolicy?: FriendRequestsPolicy | null;
    presencePolicy?: PresencePolicy | null;
    dmPolicy?: DmPolicy | null;
  }) => Promise<boolean>;
  submitReport: (input: {
    reportedUuid?: string | null;
    reportedUsername?: string | null;
    category: SocialReportCategory;
    reason: string;
    conversationId?: string | null;
    messageId?: string | null;
  }) => Promise<boolean>;
  setManualPresence: (status: PresenceStatus) => Promise<void>;
}

const HEARTBEAT_INTERVAL_MS = 50_000;
const ACTIVE_POLL_INTERVAL_MS = 4_000;
const BACKGROUND_POLL_INTERVAL_MS = 20_000;

function safeInvoke<T>(fn: (() => Promise<T>) | undefined): Promise<T> | null {
  if (typeof fn !== "function") return null;
  try {
    const res = fn();
    if (res && typeof res.then === "function") return res;
    return null;
  } catch {
    return null;
  }
}

export function useMapleSocial(opts: {
  signedIn: boolean;
  selfUuid: string | null;
  activeServer: string | null;
  onSocialPage: boolean;
}): MapleSocialState {
  const { signedIn, selfUuid, activeServer, onSocialPage } = opts;

  const [friends, setFriends] = useState<SocialFriendEntry[]>([]);
  const [incomingRequests, setIncomingRequests] = useState<SocialFriendRequestsList["incoming"]>([]);
  const [outgoingRequests, setOutgoingRequests] = useState<SocialFriendRequestsList["outgoing"]>([]);
  const [blocks, setBlocks] = useState<SocialBlockEntry[]>([]);
  const [conversations, setConversations] = useState<DmConversation[]>([]);
  const [activeConversationId, setActiveConversationId] = useState<string | null>(null);
  const [messagesByConversation, setMessagesByConversation] = useState<Record<string, DmMessage[]>>({});
  const [hasMoreByConversation, setHasMoreByConversation] = useState<Record<string, boolean>>({});
  const [prevCursorByConversation, setPrevCursorByConversation] = useState<Record<string, string | null>>({});
  const [privacy, setPrivacy] = useState<SocialPrivacySettings | null>(null);
  const [searchResults, setSearchResults] = useState<SocialPlayerCard[]>([]);
  const [searching, setSearching] = useState(false);
  const [loading, setLoading] = useState(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [rateLimitUntilMs, setRateLimitUntilMs] = useState(0);
  const [manualStatus, setManualStatus] = useState<PresenceStatus>("online");

  const cursorIsoRef = useRef<string | null>(null);
  const stateRef = useRef({
    friends,
    incomingRequests,
    outgoingRequests,
    conversations,
    activeConversationId,
    messagesByConversation,
  });
  stateRef.current = {
    friends,
    incomingRequests,
    outgoingRequests,
    conversations,
    activeConversationId,
    messagesByConversation,
  };

  const recordError = useCallback((err: unknown) => {
    const parsed = parseSocialError(err);
    setError(parsed.message);
    if (parsed.code === "RATE_LIMITED" || parsed.status === 429) {
      const waitSec = parsed.retryAfterSeconds ?? 10;
      setRateLimitUntilMs(Date.now() + waitSec * 1000);
    }
  }, []);

  const refreshStructural = useCallback(async () => {
    if (!signedIn) return;
    const fReq = safeInvoke(() => api.mapleSocialFriends());
    const rReq = safeInvoke(() => api.mapleSocialFriendRequests());
    const cReq = safeInvoke(() => api.mapleSocialConversations(50));
    const bReq = safeInvoke(() => api.mapleSocialBlocks());
    const pReq = safeInvoke(() => api.mapleSocialGetPrivacy());

    const results = await Promise.allSettled([
      fReq ?? Promise.resolve(null),
      rReq ?? Promise.resolve(null),
      cReq ?? Promise.resolve(null),
      bReq ?? Promise.resolve(null),
      pReq ?? Promise.resolve(null),
    ]);

    const fRes = results[0];
    if (fRes.status === "fulfilled" && Array.isArray(fRes.value)) {
      setFriends(fRes.value);
    }
    const rRes = results[1];
    if (rRes.status === "fulfilled" && rRes.value) {
      setIncomingRequests(rRes.value.incoming ?? []);
      setOutgoingRequests(rRes.value.outgoing ?? []);
    }
    const cRes = results[2];
    if (cRes.status === "fulfilled" && Array.isArray(cRes.value)) {
      setConversations(sortConversations(cRes.value));
    }
    const bRes = results[3];
    if (bRes.status === "fulfilled" && Array.isArray(bRes.value)) {
      setBlocks(bRes.value);
    }
    const pRes = results[4];
    if (pRes.status === "fulfilled" && pRes.value) {
      setPrivacy(pRes.value);
    }
  }, [signedIn]);

  const refreshAll = useCallback(async () => {
    if (!signedIn) return;
    setLoading(true);
    setError(null);
    try {
      await refreshStructural();
      if (stateRef.current.activeConversationId) {
        const page = await safeInvoke(() =>
          api.mapleSocialMessages(stateRef.current.activeConversationId!, { limit: 40 }),
        );
        if (page) {
          setMessagesByConversation((prev) => ({
            ...prev,
            [page.conversationId]: mergeDmMessages(prev[page.conversationId] ?? [], page.messages),
          }));
          setHasMoreByConversation((prev) => ({ ...prev, [page.conversationId]: page.hasMore }));
          setPrevCursorByConversation((prev) => ({
            ...prev,
            [page.conversationId]: page.prevCursor,
          }));
        }
      }
    } catch (e) {
      recordError(e);
    } finally {
      setLoading(false);
    }
  }, [signedIn, refreshStructural, recordError]);

  // Reset state cleanly on sign-out, bootstrap when signed in.
  const wasSignedInRef = useRef(false);
  useEffect(() => {
    if (!signedIn) {
      if (wasSignedInRef.current) {
        void safeInvoke(() =>
          api.mapleSocialHeartbeat({ status: "offline", clientSurface: "launcher", serverAddress: null }),
        )?.catch(() => {});
      }
      wasSignedInRef.current = false;
      cursorIsoRef.current = null;
      setFriends([]);
      setIncomingRequests([]);
      setOutgoingRequests([]);
      setBlocks([]);
      setConversations([]);
      setActiveConversationId(null);
      setMessagesByConversation({});
      setHasMoreByConversation({});
      setPrevCursorByConversation({});
      setPrivacy(null);
      setSearchResults([]);
      setError(null);
      return;
    }

    wasSignedInRef.current = true;
    cursorIsoRef.current = new Date().toISOString();
    void refreshAll();
  }, [signedIn, refreshAll]);

  // Presence heartbeat every 50 seconds + visibility away state + offline on unload.
  useEffect(() => {
    if (!signedIn) return;
    const sendBeat = (overrideStatus?: PresenceStatus) => {
      if (Date.now() < rateLimitUntilMs) return;
      const hidden = typeof document !== "undefined" && document.visibilityState === "hidden";
      const status: PresenceStatus =
        overrideStatus ?? (manualStatus === "away" || hidden ? "away" : "online");
      void safeInvoke(() =>
        api.mapleSocialHeartbeat({
          status,
          clientSurface: "launcher",
          serverAddress: status === "offline" ? null : activeServer,
        }),
      )?.catch(() => {});
    };

    sendBeat();
    const timer = window.setInterval(() => sendBeat(), HEARTBEAT_INTERVAL_MS);
    const onVisibility = () => sendBeat();
    const onUnload = () => sendBeat("offline");
    document.addEventListener("visibilitychange", onVisibility);
    window.addEventListener("beforeunload", onUnload);
    return () => {
      window.clearInterval(timer);
      document.removeEventListener("visibilitychange", onVisibility);
      window.removeEventListener("beforeunload", onUnload);
    };
  }, [signedIn, activeServer, manualStatus, rateLimitUntilMs]);

  // Adaptive incremental polling for `GET /api/v1/client/social/events`.
  useEffect(() => {
    if (!signedIn) return;
    let alive = true;
    let timerId: number | null = null;

    const intervalMs =
      onSocialPage && activeConversationId ? ACTIVE_POLL_INTERVAL_MS : BACKGROUND_POLL_INTERVAL_MS;

    const scheduleNext = (delayMs: number) => {
      if (!alive) return;
      timerId = window.setTimeout(() => void pollOnce(), delayMs);
    };

    const pollOnce = async () => {
      if (!alive) return;
      if (Date.now() < rateLimitUntilMs) {
        scheduleNext(Math.max(1000, rateLimitUntilMs - Date.now() + 250));
        return;
      }
      try {
        let pages = 0;
        let hasMore = true;
        let needsRefresh = false;

        while (alive && hasMore && pages < 5) {
          pages += 1;
          const req = safeInvoke(() => api.mapleSocialEvents(cursorIsoRef.current, 100));
          if (!req) break;
          const page = await req;
          if (!alive) return;
          cursorIsoRef.current = page.cursorIso || page.serverTimeIso || cursorIsoRef.current;
          hasMore = Boolean(page.hasMore);
          if (page.events && page.events.length > 0) {
            const snap = stateRef.current;
            const reduced = applySocialEvents(snap, page.events, selfUuid);
            setFriends(reduced.next.friends);
            setConversations(reduced.next.conversations);
            setMessagesByConversation(reduced.next.messagesByConversation);
            if (reduced.needsStructuralRefresh) {
              needsRefresh = true;
            }
          }
        }

        if (needsRefresh && alive) {
          await refreshStructural();
        }
        scheduleNext(intervalMs);
      } catch (e) {
        if (!alive) return;
        const parsed = parseSocialError(e);
        if (parsed.code === "RATE_LIMITED" || parsed.status === 429) {
          const waitSec = parsed.retryAfterSeconds ?? 10;
          setRateLimitUntilMs(Date.now() + waitSec * 1000);
          scheduleNext(waitSec * 1000 + 500);
        } else {
          scheduleNext(Math.max(intervalMs, 15_000));
        }
      }
    };

    scheduleNext(intervalMs);
    return () => {
      alive = false;
      if (timerId !== null) window.clearTimeout(timerId);
    };
  }, [signedIn, onSocialPage, activeConversationId, selfUuid, refreshStructural, rateLimitUntilMs]);

  const markRead = useCallback(async (conversationId: string, lastReadMessageId?: string | null) => {
    setConversations((prev) =>
      prev.map((c) => (c.id === conversationId ? { ...c, unreadCount: 0 } : c)),
    );
    const req = safeInvoke(() => api.mapleSocialMarkRead(conversationId, lastReadMessageId));
    if (!req) return;
    try {
      const res = await req;
      setConversations((prev) =>
        prev.map((c) =>
          c.id === conversationId
            ? {
                ...c,
                unreadCount: res.unreadCount,
                lastReadMessageId: res.lastReadMessageId,
                lastReadAtIso: res.lastReadAtIso,
              }
            : c,
        ),
      );
    } catch {
      /* read receipt retry handled on next open */
    }
  }, []);

  const openConversation = useCallback(
    async (input: { peerUuid?: string | null; peerUsername?: string | null }): Promise<DmConversation | null> => {
      if (!signedIn) return null;
      setBusy(true);
      setError(null);
      try {
        const openReq = safeInvoke(() => api.mapleSocialOpenConversation(input));
        if (!openReq) return null;
        const opened = await openReq;
        const conv = opened.conversation;
        setConversations((prev) => {
          const filtered = prev.filter((c) => c.id !== conv.id);
          return sortConversations([conv, ...filtered]);
        });
        setActiveConversationId(conv.id);

        const msgReq = safeInvoke(() => api.mapleSocialMessages(conv.id, { limit: 40 }));
        if (msgReq) {
          const page = await msgReq;
          setMessagesByConversation((prev) => ({
            ...prev,
            [conv.id]: mergeDmMessages(prev[conv.id] ?? [], page.messages),
          }));
          setHasMoreByConversation((prev) => ({ ...prev, [conv.id]: page.hasMore }));
          setPrevCursorByConversation((prev) => ({ ...prev, [conv.id]: page.prevCursor }));
          const lastId = page.messages[page.messages.length - 1]?.id ?? conv.lastMessageId;
          if (conv.unreadCount > 0 || lastId) {
            void markRead(conv.id, lastId);
          }
        }
        return conv;
      } catch (e) {
        recordError(e);
        return null;
      } finally {
        setBusy(false);
      }
    },
    [signedIn, markRead, recordError],
  );

  const loadOlderMessages = useCallback(
    async (conversationId: string) => {
      const before = prevCursorByConversation[conversationId];
      if (!before) return;
      setBusy(true);
      try {
        const req = safeInvoke(() => api.mapleSocialMessages(conversationId, { before, limit: 40 }));
        if (!req) return;
        const page = await req;
        setMessagesByConversation((prev) => ({
          ...prev,
          [conversationId]: mergeDmMessages(page.messages, prev[conversationId] ?? []),
        }));
        setHasMoreByConversation((prev) => ({ ...prev, [conversationId]: page.hasMore }));
        setPrevCursorByConversation((prev) => ({ ...prev, [conversationId]: page.prevCursor }));
      } catch (e) {
        recordError(e);
      } finally {
        setBusy(false);
      }
    },
    [prevCursorByConversation, recordError],
  );

  const sendMessage = useCallback(
    async (conversationId: string, rawBody: string): Promise<boolean> => {
      const check = validateDmBody(rawBody);
      if (!check.ok) {
        setError(check.error);
        return false;
      }
      const conv = stateRef.current.conversations.find((c) => c.id === conversationId);
      const nonce = generateClientNonce("dm");
      const tempId = `optimistic-${nonce}`;
      const optimisticMsg: DmMessage = {
        id: tempId,
        conversationId,
        senderUuid: normalizeUuidHex(selfUuid),
        recipientUuid: conv?.peerUuid ?? "",
        body: check.body,
        clientNonce: nonce,
        createdAtIso: new Date().toISOString(),
        editedAtIso: null,
        deletedAtIso: null,
      };
      setMessagesByConversation((prev) => ({
        ...prev,
        [conversationId]: mergeDmMessages(prev[conversationId] ?? [], [optimisticMsg]),
      }));
      setError(null);
      try {
        const req = safeInvoke(() => api.mapleSocialSendMessage(conversationId, check.body, nonce));
        if (!req) return false;
        const sent = await req;
        setMessagesByConversation((prev) => {
          const withoutTemp = (prev[conversationId] ?? []).filter((m) => m.id !== tempId);
          return {
            ...prev,
            [conversationId]: mergeDmMessages(withoutTemp, [sent.message]),
          };
        });
        setConversations((prev) =>
          sortConversations(
            prev.map((c) =>
              c.id === conversationId
                ? {
                    ...c,
                    lastMessageId: sent.message.id,
                    lastMessagePreview: sent.message.body.slice(0, 120),
                    lastMessageAtIso: sent.message.createdAtIso,
                    updatedAtIso: sent.message.createdAtIso,
                  }
                : c,
            ),
          ),
        );
        return true;
      } catch (e) {
        setMessagesByConversation((prev) => ({
          ...prev,
          [conversationId]: (prev[conversationId] ?? []).filter((m) => m.id !== tempId),
        }));
        recordError(e);
        return false;
      }
    },
    [selfUuid, recordError],
  );

  const searchPlayers = useCallback(
    async (query: string) => {
      const q = query.trim();
      if (!q) {
        setSearchResults([]);
        return;
      }
      setSearching(true);
      setError(null);
      try {
        const req = safeInvoke(() => api.mapleSocialSearchPlayers(q, 15));
        if (req) setSearchResults(await req);
      } catch (e) {
        recordError(e);
      } finally {
        setSearching(false);
      }
    },
    [recordError],
  );

  const runMutation = useCallback(
    async (work: () => Promise<unknown>): Promise<boolean> => {
      setBusy(true);
      setError(null);
      try {
        await work();
        await refreshStructural();
        return true;
      } catch (e) {
        recordError(e);
        return false;
      } finally {
        setBusy(false);
      }
    },
    [refreshStructural, recordError],
  );

  const sendFriendRequest = useCallback(
    (input: { targetUuid?: string | null; targetUsername?: string | null }) =>
      runMutation(async () => {
        const req = safeInvoke(() => api.mapleSocialSendFriendRequest(input));
        if (req) await req;
      }),
    [runMutation],
  );

  const acceptFriendRequest = useCallback(
    (requestId: string) =>
      runMutation(async () => {
        const req = safeInvoke(() => api.mapleSocialAcceptFriendRequest(requestId));
        if (req) await req;
      }),
    [runMutation],
  );

  const rejectFriendRequest = useCallback(
    (requestId: string) =>
      runMutation(async () => {
        const req = safeInvoke(() => api.mapleSocialRejectFriendRequest(requestId));
        if (req) await req;
      }),
    [runMutation],
  );

  const cancelFriendRequest = useCallback(
    (requestId: string) =>
      runMutation(async () => {
        const req = safeInvoke(() => api.mapleSocialCancelFriendRequest(requestId));
        if (req) await req;
      }),
    [runMutation],
  );

  const removeFriend = useCallback(
    (targetUuid: string) =>
      runMutation(async () => {
        const req = safeInvoke(() => api.mapleSocialRemoveFriend(targetUuid));
        if (req) await req;
      }),
    [runMutation],
  );

  const blockPlayer = useCallback(
    (input: { targetUuid?: string | null; targetUsername?: string | null; reason?: string | null }) =>
      runMutation(async () => {
        const req = safeInvoke(() => api.mapleSocialBlockPlayer(input));
        if (req) await req;
      }),
    [runMutation],
  );

  const unblockPlayer = useCallback(
    (targetUuid: string) =>
      runMutation(async () => {
        const req = safeInvoke(() => api.mapleSocialUnblockPlayer(targetUuid));
        if (req) await req;
      }),
    [runMutation],
  );

  const updatePrivacy = useCallback(
    async (input: {
      friendRequestsPolicy?: FriendRequestsPolicy | null;
      presencePolicy?: PresencePolicy | null;
      dmPolicy?: DmPolicy | null;
    }): Promise<boolean> => {
      setBusy(true);
      setError(null);
      try {
        const req = safeInvoke(() => api.mapleSocialUpdatePrivacy(input));
        if (req) {
          setPrivacy(await req);
        }
        return true;
      } catch (e) {
        recordError(e);
        return false;
      } finally {
        setBusy(false);
      }
    },
    [recordError],
  );

  const submitReport = useCallback(
    async (input: {
      reportedUuid?: string | null;
      reportedUsername?: string | null;
      category: SocialReportCategory;
      reason: string;
      conversationId?: string | null;
      messageId?: string | null;
    }): Promise<boolean> => {
      setBusy(true);
      setError(null);
      try {
        const req = safeInvoke(() => api.mapleSocialSubmitReport(input));
        if (req) await req;
        return true;
      } catch (e) {
        recordError(e);
        return false;
      } finally {
        setBusy(false);
      }
    },
    [recordError],
  );

  const setManualPresence = useCallback(async (status: PresenceStatus) => {
    setManualStatus(status);
    const req = safeInvoke(() =>
      api.mapleSocialHeartbeat({
        status,
        clientSurface: "launcher",
        serverAddress: status === "offline" ? null : activeServer,
      }),
    );
    if (req) await req.catch(() => {});
  }, [activeServer]);

  const unreadCount = useMemo(() => countUnreadMessages(conversations), [conversations]);

  return {
    friends,
    incomingRequests,
    outgoingRequests,
    blocks,
    conversations,
    activeConversationId,
    messagesByConversation,
    hasMoreByConversation,
    prevCursorByConversation,
    privacy,
    searchResults,
    searching,
    loading,
    busy,
    error,
    rateLimitUntilMs,
    unreadCount,
    clearError: () => setError(null),
    setActiveConversationId,
    refreshAll,
    openConversation,
    loadOlderMessages,
    sendMessage,
    markRead,
    searchPlayers,
    sendFriendRequest,
    acceptFriendRequest,
    rejectFriendRequest,
    cancelFriendRequest,
    removeFriend,
    blockPlayer,
    unblockPlayer,
    updatePrivacy,
    submitReport,
    setManualPresence,
  };
}
