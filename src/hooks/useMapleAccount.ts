import { useCallback, useEffect, useState } from "react";
import { api, errorMessage } from "../api/client";
import type { MapleAccountSnapshot, MapleShardTransaction } from "../api/types";
import { setSubscribed } from "./useSubscription";

export interface MapleAccount {
  snapshot: MapleAccountSnapshot | null;
  transactions: MapleShardTransaction[];
  busy: boolean;
  error: string | null;
  clearError: () => void;
  refresh: () => Promise<void>;
  signIn: (code: string) => Promise<void>;
  signOut: () => Promise<void>;
  verifyMinecraft: () => Promise<void>;
  startDiscordLink: () => Promise<void>;
  loadTransactions: () => Promise<void>;
  equipCosmetic: (cosmeticId: string, equipped: boolean) => Promise<void>;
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
  discord: { linked: false, discordId: null, username: null, linkedAt: null },
  entitlement: { maplePlus: false, tier: "free", expiresAt: null, badge: "none" },
  shardsBalance: 0,
  cosmetics: [],
  syncedSettings: null,
  syncedAt: null,
  message: null,
};

export function useMapleAccount(enabled: boolean): MapleAccount {
  const [snapshot, setSnapshot] = useState<MapleAccountSnapshot | null>(null);
  const [transactions, setTransactions] = useState<MapleShardTransaction[]>([]);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const applySnapshot = useCallback((next: MapleAccountSnapshot) => {
    setSnapshot(next);
    setSubscribed(Boolean(next.signedIn && next.entitlement?.maplePlus));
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
        if (alive) applySnapshot(snap);
      })
      .catch(() => {
        if (alive) applySnapshot(DEFAULT_SNAPSHOT);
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
    await run(() => (snapshot?.signedIn ? api.mapleSyncAccount() : api.mapleAccountStatus()));
  }, [run, snapshot?.signedIn]);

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
  }, []);

  const equipCosmetic = useCallback(
    async (cosmeticId: string, equipped: boolean) => {
      if (typeof api.mapleEquipCosmetic !== "function") return;
      await run(() => api.mapleEquipCosmetic(cosmeticId, equipped));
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
    busy,
    error,
    clearError: () => setError(null),
    refresh,
    signIn,
    signOut,
    verifyMinecraft,
    startDiscordLink,
    loadTransactions,
    equipCosmetic,
    syncSettings,
  };
}
