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
  restoreAccount: () => Promise<void>;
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
  /** Wears exactly these cosmetics and takes everything else off. */
  wearCosmetics: (cosmeticIds: string[]) => Promise<void>;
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
  const restoreFlight = useRef(createSingleFlight());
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

  const restoreAccount = useCallback(async () => {
    if (typeof api.mapleRestoreAccount !== "function") {
      applySnapshot(DEFAULT_SNAPSHOT);
      return;
    }
    await restoreFlight.current.run(async () => {
      setBusy(true);
      try {
        const snap = await api.mapleRestoreAccount();
        applySnapshot(snap);
        if (!snap.signedIn && snap.message) {
          setError(snap.message);
        } else {
          setError(null);
        }
      } catch (e) {
        applySnapshot(DEFAULT_SNAPSHOT);
        setError(errorMessage(e));
      } finally {
        setBusy(false);
      }
    });
  }, [applySnapshot]);

  useEffect(() => {
    if (!enabled) return;
    void restoreAccount();
  }, [enabled, restoreAccount]);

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
      run(() => (snapshot?.signedIn ? api.mapleSyncAccount() : api.mapleRestoreAccount())),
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
      const revokingCurrent = sessions.some((s) => s.id === sessionId && s.current);
      setBusy(true);
      setError(null);
      try {
        await api.mapleRevokeSession(sessionId);
        if (revokingCurrent) {
          if (typeof api.mapleAccountStatus === "function") {
            const statusSnap = await api.mapleAccountStatus();
            applySnapshot(statusSnap);
          } else {
            applySnapshot(DEFAULT_SNAPSHOT);
          }
          return;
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

  const wearCosmetics = useCallback(
    async (cosmeticIds: string[]) => {
      if (typeof api.mapleWearCosmetics !== "function") return;
      await run(() => api.mapleWearCosmetics(cosmeticIds));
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
    restoreAccount,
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
    wearCosmetics,
    syncSettings,
  };
}
