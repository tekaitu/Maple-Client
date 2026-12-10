import { useEffect, useRef } from "react";
import { api } from "../api/client";
import { presenceFor, presenceKey } from "../core/discord";
import type { PageId } from "../components/Navigation";
import { usePlayerAppearance } from "./useAppearance";

interface Options {
  enabled: boolean;
  page: PageId;
  running: boolean;
  version: string;
  loader: string;
  instanceName?: string | null;
  playerName?: string | null;
  playerUuid?: string | null;
  serverAddress?: string | null;
}

const IDLE_DEBOUNCE_MS = 250;

/**
 * Keeps the Discord status in step with the launcher, active player, and running instance.
 * Failures are ignored on purpose: Discord not being open must never get in the way of playing.
 */
export function useDiscordPresence({
  enabled,
  page,
  running,
  version,
  loader,
  instanceName = null,
  playerName = null,
  playerUuid = null,
  serverAddress = null,
}: Options): void {
  const openedAt = useRef(Math.floor(Date.now() / 1000));
  const gameStartedAt = useRef<number | null>(null);
  const lastInstanceKey = useRef<string | null>(null);
  const lastSentKey = useRef<string | null>(null);
  const wasRunning = useRef(false);

  // Share the global appearance cache so Discord gets updated skinHash on skin changes without extra fetches.
  const { appearance } = usePlayerAppearance(playerUuid ?? null);
  const skinHash = appearance?.skinHash ?? null;

  useEffect(() => {
    const clear = () => {
      if (lastSentKey.current === null) return;
      lastSentKey.current = null;
      void Promise.resolve()
        .then(() => api.discordClearPresence())
        .catch(() => {});
    };
    window.addEventListener("pagehide", clear);
    window.addEventListener("beforeunload", clear);
    return () => {
      window.removeEventListener("pagehide", clear);
      window.removeEventListener("beforeunload", clear);
      clear();
    };
  }, []);

  useEffect(() => {
    if (!enabled) {
      gameStartedAt.current = null;
      lastInstanceKey.current = null;
      wasRunning.current = false;
      lastSentKey.current = null;
      void Promise.resolve()
        .then(() => api.discordClearPresence())
        .catch(() => {});
      return;
    }

    const activeInstanceKey = running ? `${instanceName ?? ""}|${version}|${loader}` : null;
    if (running) {
      if (!wasRunning.current || lastInstanceKey.current !== activeInstanceKey || gameStartedAt.current === null) {
        gameStartedAt.current = Math.floor(Date.now() / 1000);
      }
      lastInstanceKey.current = activeInstanceKey;
    } else {
      if (wasRunning.current) {
        // Reset elapsed launcher time when Minecraft closes so presence cleanly resets.
        openedAt.current = Math.floor(Date.now() / 1000);
      }
      gameStartedAt.current = null;
      lastInstanceKey.current = null;
    }
    const transitionImmediate = running || wasRunning.current !== running || lastSentKey.current === null;
    wasRunning.current = running;

    const presence = presenceFor({
      page,
      running,
      version,
      loader,
      instanceName,
      playerName,
      playerUuid,
      skinHash,
      serverAddress,
      startedAt: gameStartedAt.current ?? openedAt.current,
    });
    const nextKey = presenceKey(presence);
    if (nextKey === lastSentKey.current) return;

    const send = () => {
      lastSentKey.current = nextKey;
      void Promise.resolve()
        .then(() => api.discordSetPresence(presence))
        .catch(() => {});
    };

    if (transitionImmediate) {
      send();
      return;
    }

    const timer = window.setTimeout(send, IDLE_DEBOUNCE_MS);
    return () => window.clearTimeout(timer);
  }, [enabled, page, running, version, loader, instanceName, playerName, playerUuid, skinHash, serverAddress]);
}
