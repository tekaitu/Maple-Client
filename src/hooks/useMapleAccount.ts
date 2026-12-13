import { useCallback, useEffect, useRef, useState } from "react";
import { api, errorMessage } from "../api/client";
import type {
  MapleAccountSnapshot,
  MapleClientSessionInfo,
  MapleShardTransaction,
} from "../api/types";
import { isMaplePlusActive } from "../core/maplePlatform";
import { createSingleFlight } from "../core/singleFlight";
import { setSubscribed } from "./useSubscription";

export interface MapleAccount {
  snapshot: MapleAccountSnapshot | null;
  transactions: MapleShardTransaction[];
  sessions: MapleClientSessionInfo[];
  pkceWaiting: boolean;
  busy: boolean;
  error: string | null;
  clearError: () => void;
  refresh: () => Promise<void>;
  signInWithMinecraft: () => Promise<void>;
  pkceSignIn: () => Promise<void>;
  cancelPkce: () => Promise<void>;
  signIn: (code: string) => Promise<void>;
  signOut: () => Promise<void>;
  verifyMinecraft: () => Promise<void>;
  startDiscordLink: () => Promise<void>;
  loadTransactions: () => Promise<void>;
  loadSessions: () => Promise<void>;
  revokeSession: (sessionId: string) => Promise<void>;
  refreshCosmetics: () => Promise<void>;
  equipCosmetic: (cosmeticId: string, equipped: boolean) => Promise<void>;
  equipBadge: (badgeId: string | null) => Promise<void>;
  reportPartnerParticipation: (partnerIdOrAddress: string) => Promise<void>;
  syncSettings: () => Promise<void>;
}

const DEFAULT_SNAPSHOT: MapleAccountSnapshot = {
  signedIn: false,
  websiteUrl: "https://mapleclient.net",
  accountId: null,
  username: null,
  minecraftUuid: null,
  minecraftVerified: false,
  verifiedBadge: false,
  role: null,
  badges: [],
  badgeDetails: [],
  discord: { linked: false, discordId: null, username: null, linkedAt: null },
  entitlement: { maplePlus: false, tier: "free", expiresAt: null, badge: "none" },
  shardsBalance: 0,
  pendingShardsBalance: 0,
  cosmetics: [],
  syncedSettings: null,
  syncedAt: null,
  message: null,
};

export function useMapleAccount(enabled: boolean): MapleAccount {
  const [snapshot, setSnapshot] = useState<MapleAccountSnapshot | null>(null);
  const [transactions, setTransactions] = useState<MapleShardTransaction[]>([]);
  const [sessions, setSessions] = useState<MapleClientSessionInfo[]>([]);
  const [pkceWaiting, setPkceWaiting] = useState(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const refreshFlight = useRef(createSingleFlight());
  const txFlight = useRef(createSingleFlight());
  const sessionsFlight = useRef(createSingleFlight());

  const applySnapshot = useCallback((next: MapleAccountSnapshot) => {
    setSnapshot(next);
    setSubscribed(isMaplePlusActive(next));
    if (!next.signedIn) {
      setTransactions([]);
      setSessions([]);
    }
  }, []);

  useEffect(() => {
    if (!enabled) return;
    if (typeof api.mapleRestoreAccount !== "function") {
      applySnapshot(DEFAULT_SNAPSHOT);
      return;
    }
    let alive = true;
    void api
      .mapleRestoreAccount()
      .then((snap) => {
        if (alive) {
          applySnapshot(snap);
          if (!snap.signedIn && snap.message) {
            setError(snap.message);
          }
        }
      })
      .catch((e) => {
        if (alive) {
          applySnapshot(DEFAULT_SNAPSHOT);
          setError(errorMessage(e));
        }
      });
    return () => {
      alive = false;
    };
  }, [enabled, applySnapshot]);

  const run = useCallback(
    async (work: () => Promise<MapleAccountSnapshot>) => {
      setBusy(true);
      setError(null);
      try {
        const next = await work();
        applySnapshot(next);
      } catch (e) {
        setError(errorMessage(e));
      } finally {
        setBusy(false);
      }
    },
    [applySnapshot],
  );

  const refresh = useCallback(async () => {
    if (typeof api.mapleSyncAccount !== "function") return;
    await refreshFlight.current.run(() =>
      run(() => (snapshot?.signedIn ? api.mapleSyncAccount() : api.mapleAccountStatus())),
    );
  }, [run, snapshot?.signedIn]);

  const signInWithMinecraft = useCallback(async () => {
    if (typeof api.mapleSignInWithMinecraft !== "function") return;
    await run(() => api.mapleSignInWithMinecraft());
  }, [run]);

  const pkceSignIn = useCallback(async () => {
    if (typeof api.maplePkceSignIn !== "function") return;
    setPkceWaiting(true);
    try {
      await run(() => api.maplePkceSignIn());
    } finally {
      setPkceWaiting(false);
    }
  }, [run]);

  const cancelPkce = useCallback(async () => {
    if (typeof api.maplePkceCancel !== "function") return;
    await api.maplePkceCancel().catch(() => false);
    setPkceWaiting(false);
  }, []);

  const signIn = useCallback(
    async (code: string) => {
      if (typeof api.mapleSignIn !== "function") return;
      await run(() => api.mapleSignIn(code));
    },
    [run],
  );

  const signOut = useCallback(async () => {
    if (typeof api.mapleSignOut !== "function") return;
    setTransactions([]);
    setSessions([]);
    await run(() => api.mapleSignOut());
  }, [run]);

  const verifyMinecraft = useCallback(async () => {
    if (typeof api.mapleVerifyMinecraft !== "function") return;
    await run(() => api.mapleVerifyMinecraft());
  }, [run]);

  const startDiscordLink = useCallback(async () => {
    if (typeof api.mapleStartDiscordLink !== "function") return;
    setBusy(true);
    setError(null);
    try {
      await api.mapleStartDiscordLink();
    } catch (e) {
      setError(errorMessage(e));
    } finally {
      setBusy(false);
    }
  }, []);

  const loadTransactions = useCallback(async () => {
    if (typeof api.mapleTransactions !== "function") return;
    await txFlight.current.run(async () => {
      setBusy(true);
      setError(null);
      try {
        const list = await api.mapleTransactions();
        setTransactions(list);
      } catch (e) {
        setError(errorMessage(e));
      } finally {
        setBusy(false);
      }
    });
  }, []);

  const loadSessions = useCallback(async () => {
    if (typeof api.mapleSessions !== "function") return;
    await sessionsFlight.current.run(async () => {
      setBusy(true);
      setError(null);
      try {
        const list = await api.mapleSessions();
        setSessions(list);
      } catch (e) {
        setError(errorMessage(e));
      } finally {
        setBusy(false);
      }
    });
  }, []);

  const revokeSession = useCallback(
    async (sessionId: string) => {
      if (typeof api.mapleRevokeSession !== "function") return;
      setBusy(true);
      setError(null);
      try {
        const target = sessions.find((s) => s.id === sessionId);
        const wasCurrent = Boolean(target?.current);
        await api.mapleRevokeSession(sessionId);
        if (wasCurrent) {
          const nextStatus =
            typeof api.mapleAccountStatus === "function"
              ? await api.mapleAccountStatus().catch(() => null)
              : null;
          applySnapshot(nextStatus && !nextStatus.signedIn ? nextStatus : DEFAULT_SNAPSHOT);
          return;
        }
        if (!target && typeof api.mapleAccountStatus === "function") {
          const nextStatus = await api.mapleAccountStatus().catch(() => null);
          if (nextStatus && !nextStatus.signedIn) {
            applySnapshot(nextStatus);
            return;
          }
        }
        if (typeof api.mapleSessions === "function") {
          const updated = await api.mapleSessions().catch(() => null);
          if (updated) setSessions(updated);
          else setSessions((prev) => prev.filter((s) => s.id !== sessionId));
        } else {
          setSessions((prev) => prev.filter((s) => s.id !== sessionId));
        }
      } catch (e) {
        setError(errorMessage(e));
      } finally {
        setBusy(false);
      }
    },
    [applySnapshot, sessions],
  );

  const refreshCosmetics = useCallback(async () => {
    if (typeof api.mapleRefreshCosmetics !== "function") return;
    await run(() => api.mapleRefreshCosmetics());
  }, [run]);

  const equipCosmetic = useCallback(
    async (cosmeticId: string, equipped: boolean) => {
      if (typeof api.mapleEquipCosmetic !== "function") return;
      await run(() => api.mapleEquipCosmetic(cosmeticId, equipped));
    },
    [run],
  );

  const equipBadge = useCallback(
    async (badgeId: string | null) => {
      if (typeof api.mapleEquipBadge !== "function") return;
      await run(() => api.mapleEquipBadge(badgeId));
    },
    [run],
  );

  const reportPartnerParticipation = useCallback(
    async (partnerIdOrAddress: string) => {
      if (typeof api.mapleReportPartnerParticipation !== "function") return;
      await run(() => api.mapleReportPartnerParticipation(partnerIdOrAddress));
    },
    [run],
  );

  const syncSettings = useCallback(async () => {
    if (typeof api.mapleSyncSettings !== "function") return;
    await run(() => api.mapleSyncSettings());
  }, [run]);

  return {
    snapshot,
    transactions,
    sessions,
    pkceWaiting,
    busy,
    error,
    clearError: () => setError(null),
    refresh,
    signInWithMinecraft,
    pkceSignIn,
    cancelPkce,
    signIn,
    signOut,
    verifyMinecraft,
    startDiscordLink,
    loadTransactions,
    loadSessions,
    revokeSession,
    refreshCosmetics,
    equipCosmetic,
    equipBadge,
    reportPartnerParticipation,
    syncSettings,
  };
}
