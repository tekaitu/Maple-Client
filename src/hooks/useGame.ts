import { useCallback, useEffect, useRef, useState } from "react";
import { api, errorMessage } from "../api/client";
import type { GameStatus } from "../api/types";
import { defaultInstanceName } from "../core/discord";
import { appendLog, type GameInstallerState, type LoaderId, type PlayMode, type RunState } from "../core/game";
import { markRecentServerClosed, recordRecentServer } from "../core/servers";
import { createSingleFlight } from "../core/singleFlight";

export interface LaunchedInstance {
  instanceId: string | null;
  instanceName: string;
  version: string;
  loader: LoaderId;
  mode: PlayMode;
  playerName: string | null;
  serverAddress: string | null;
}

export interface Game {
  status: GameStatus | null;
  installer: GameInstallerState;
  run: RunState;
  /** Metadata captured when the currently running instance started. */
  launched: LaunchedInstance | null;
  /** Downloads this version. `loaderVersion` pins a Fabric loader. */
  install: (loaderVersion?: string | null) => void;
  cancelInstall: () => void;
  play: (javaPath: string, mode: PlayMode, username: string, server?: string) => void;
  stop: () => void;
  dismissRun: () => void;
  refresh: () => void;
  /** Everything the game printed during the latest launch. */
  log: string;
  /** Which window is open: nothing, the live launch log, or the crash details. */
  panel: "none" | "log" | "crash";
  openLog: () => void;
  openCrash: () => void;
  closePanel: () => void;
}

export function useGame(
  version: string,
  loader: LoaderId,
  instanceId: string | null = null,
  instanceName: string | null = null,
): Game {
  const [status, setStatus] = useState<GameStatus | null>(null);
  const [installer, setInstaller] = useState<GameInstallerState>({ phase: "idle" });
  const [run, setRun] = useState<RunState>({ phase: "idle" });
  const [launched, setLaunched] = useState<LaunchedInstance | null>(null);
  // One action, one instance: a second click while a download, launch or stop is
  // still in flight is dropped at this layer, and the gate opens when it settles.
  const installGate = useRef(createSingleFlight()).current;
  const playGate = useRef(createSingleFlight()).current;
  const stopGate = useRef(createSingleFlight()).current;
  const mounted = useRef(true);
  const [log, setLog] = useState("");
  const [panel, setPanel] = useState<"none" | "log" | "crash">("none");
  const logOffset = useRef(0);
  const launchedRef = useRef<LaunchedInstance | null>(null);
  const sessionServerRef = useRef<string | null>(null);
  launchedRef.current = launched;

  useEffect(() => {
    mounted.current = true;
    return () => {
      mounted.current = false;
    };
  }, []);

  const refresh = useCallback(() => {
    void Promise.resolve()
      .then(() => api.gameStatus(version, loader))
      .then((s) => {
        if (!mounted.current) return;
        setStatus(s);
        if (s.running) {
          setRun((r) => (r.phase === "idle" ? { phase: "running" } : r));
          setLaunched((prev) =>
            prev ?? {
              instanceId,
              instanceName: instanceName?.trim() || defaultInstanceName(version, loader),
              version,
              loader,
              mode: "microsoft",
              playerName: null,
              serverAddress: null,
            },
          );
        }
      })
      .catch(() => {
        /* outside the desktop app there is no game status */
      });
  }, [version, loader, instanceId, instanceName]);

  useEffect(() => {
    setStatus(null);
  }, [version, loader]);

  /** Reads whatever the game has printed since the last read. */
  const readLog = useCallback(async () => {
    try {
      const chunk = await api.readGameLog(logOffset.current);
      if (!mounted.current) return;
      if (chunk.offset < logOffset.current) setLog(chunk.text);
      else if (chunk.text) setLog((prev) => appendLog(prev, chunk.text));
      logOffset.current = chunk.offset;
    } catch {
      /* outside the desktop app there is no log */
    }
  }, []);

  const polling = run.phase === "starting" || run.phase === "running";
  useEffect(() => {
    if (!polling) return;
    void readLog();
    const id = window.setInterval(() => void readLog(), 700);
    return () => window.clearInterval(id);
  }, [polling, readLog]);

  useEffect(() => {
    refresh();
    let unlistenExit: () => void = () => {};
    let unlistenServer: () => void = () => {};
    void api
      .onGameExited((e) => {
        if (!mounted.current) return;
        const closedServer = sessionServerRef.current ?? launchedRef.current?.serverAddress ?? null;
        if (closedServer) {
          markRecentServerClosed(closedServer, {
            instanceId: launchedRef.current?.instanceId ?? instanceId,
            instanceName: launchedRef.current?.instanceName ?? instanceName ?? defaultInstanceName(version, loader),
            minecraft: launchedRef.current?.version ?? version,
          });
        }
        sessionServerRef.current = null;
        // One last read so the log ends with the game's final lines.
        void readLog().finally(() => {
          if (!mounted.current) return;
          setLaunched(null);
          setRun({ phase: "ended", code: e.code, logPath: e.logPath, stopped: e.stopped === true, crash: e.crash ?? null });
          if (e.crash) setPanel("crash");
        });
      })
      .then((u) => {
        unlistenExit = u;
        if (!mounted.current) u();
      });
    if (typeof api.onGameServerChanged === "function") {
      void api
        .onGameServerChanged((server) => {
          if (!mounted.current) return;
          const clean = server?.trim() || null;
          if (clean) {
            sessionServerRef.current = clean;
            recordRecentServer({
              address: clean,
              instanceId: launchedRef.current?.instanceId ?? instanceId,
              instanceName: launchedRef.current?.instanceName ?? instanceName ?? defaultInstanceName(version, loader),
              minecraft: launchedRef.current?.version ?? version,
            });
          }
          setLaunched((prev) => (prev ? { ...prev, serverAddress: server } : prev));
        })
        .then((u) => {
          unlistenServer = u;
          if (!mounted.current) u();
        });
    }
    return () => {
      unlistenExit();
      unlistenServer();
    };
  }, [refresh, readLog]);

  const install = useCallback(
    (loaderVersion: string | null = null) => {
    if (installGate.busy) return;
    setInstaller({ phase: "running", progress: null, cancelling: false });
    void installGate.run(async () => {
      let unlisten: () => void = () => {};
      try {
        unlisten = await api.onGameProgress((progress) => {
          if (!mounted.current) return;
          setInstaller((prev) => (prev.phase === "running" ? { ...prev, progress } : prev));
        });
        const result = await api.installGame(version, loader, loaderVersion);
        if (!mounted.current) return;
        if (result.status === "installed") {
          // Update the status first so nothing sees "idle" with stale "not installed".
          try {
            const fresh = await api.gameStatus(version, loader);
            if (mounted.current) setStatus(fresh);
          } catch {
            /* the next refresh will correct it */
          }
          if (mounted.current) setInstaller({ phase: "idle" });
        } else if (result.status === "cancelled") {
          setInstaller({ phase: "cancelled" });
        } else {
          setInstaller({ phase: "error", message: result.message ?? "The game files could not be downloaded." });
        }
      } catch (e) {
        if (mounted.current) setInstaller({ phase: "error", message: errorMessage(e) });
      } finally {
        unlisten();
      }
    });
    },
    [version, loader, installGate],
  );

  const cancelInstall = useCallback(() => {
    setInstaller((prev) => (prev.phase === "running" ? { ...prev, cancelling: true } : prev));
    api.cancelGameInstall().catch(() => {});
  }, []);

  const play = useCallback((javaPath: string, mode: PlayMode, username: string, server?: string) => {
    if (playGate.busy) return;
    setRun({ phase: "starting" });
    setLog("");
    logOffset.current = 0;
    const who = mode === "offline" ? username.trim() : null;
    const initialServer = server?.trim() || null;
    sessionServerRef.current = initialServer;
    if (initialServer) {
      recordRecentServer({
        address: initialServer,
        instanceId,
        instanceName: instanceName?.trim() || defaultInstanceName(version, loader),
        minecraft: version,
      });
    }
    const launchMeta: LaunchedInstance = {
      instanceId,
      instanceName: instanceName?.trim() || defaultInstanceName(version, loader),
      version,
      loader,
      mode,
      playerName: who && who.length > 0 ? who : null,
      serverAddress: initialServer,
    };
    // The server argument is only sent when there is one, so a normal launch keeps its usual call.
    const start = () =>
      server
        ? api.launchGame(javaPath, mode, who, version, loader, undefined, instanceId ?? undefined, server)
        : api.launchGame(javaPath, mode, who, version, loader, undefined, instanceId ?? undefined);
    void playGate
      .run(start)
      .then((r) => {
        if (!mounted.current || !r) return;
        if (r.started) {
          setLaunched(launchMeta);
          setRun({ phase: "running" });
        } else {
          sessionServerRef.current = null;
          setLaunched(null);
          setRun({ phase: "error", message: r.message ?? "Minecraft could not be started." });
        }
      })
      .catch((e) => {
        if (mounted.current) {
          setLaunched(null);
          setRun({ phase: "error", message: errorMessage(e) });
        }
      });
  }, [version, loader, instanceId, instanceName, playGate]);

  const stop = useCallback(() => {
    void stopGate.run(() => api.stopGame()).catch(() => {});
  }, [stopGate]);

  const dismissRun = useCallback(() => {
    setLaunched(null);
    setRun({ phase: "idle" });
    setPanel((p) => (p === "crash" ? "none" : p));
  }, []);
  const openLog = useCallback(() => setPanel("log"), []);
  const openCrash = useCallback(() => setPanel("crash"), []);
  const closePanel = useCallback(() => setPanel("none"), []);

  return { status, installer, run, launched, install, cancelInstall, play, stop, dismissRun, refresh, log, panel, openLog, openCrash, closePanel };
}
