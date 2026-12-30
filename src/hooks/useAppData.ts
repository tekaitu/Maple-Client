import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import { api } from "../api/client";
import type {
  AppInfo,
  InstanceView,
  JavaDetectionRaw,
  PlaytimeStats,
  SettingsState,
  SystemInfo,
} from "../api/types";
import { analyzeJava, toJavaView, type JavaView } from "../core/java";
import { requiredJava } from "../core/instances";
import { useAuth, type Account } from "./useAuth";
import { useGame, type Game } from "./useGame";
import { useMapleAccount, type MapleAccount } from "./useMapleAccount";
import { useSelection, type Selection } from "./useSelection";
import { useJavaInstaller, type JavaInstaller } from "./useJavaInstaller";
import { useResource, type ResourceState } from "./useResource";

export interface AppData {
  app: ResourceState<AppInfo>;
  system: ResourceState<SystemInfo>;
  settings: ResourceState<SettingsState>;
  java: ResourceState<JavaView>;
  installer: JavaInstaller;
  account: Account;
  maple: MapleAccount;
  game: Game;
  selection: Selection;
  /** Every installed game with its own settings; what the Library lists. */
  instances: ResourceState<InstanceView[]>;
  /** Overall playtime aggregated across all active and archived instances. */
  playtime?: ResourceState<PlaytimeStats>;
  reloadInstances: () => void;
  reloadAll: () => void;
  reloadSettings: () => void;
  reloadJava: () => void;
  applySettings: (state: SettingsState) => void;
}

/** Loads everything the pages need once, so switching pages never repeats the work. */
export function useAppData(): AppData {
  const app = useResource(() => api.getAppInfo());
  const system = useResource(() => api.getSystemInfo());
  const settings = useResource(() => api.loadSettings());

  // The instance list comes first: it decides which Minecraft version Play will
  // start, and that version decides which Java is old enough or new enough.
  const [instancesTick, setInstancesTick] = useState(0);
  // The last list stays while a new one is read. Without it the selected instance
  // is gone for that moment, and an action would not belong to any instance.
  const instanceList = useResource<{ tick: number; list: InstanceView[] }>(
    async () => ({ tick: instancesTick, list: await api.listInstanceViews() }),
    String(instancesTick),
    { keep: true },
  );
  const read = instanceList.state;
  const instances = useMemo<ResourceState<InstanceView[]>>(
    () => (read.status === "ready" ? { status: "ready", data: read.data.list } : read),
    [read],
  );
  const playtime = useResource<PlaytimeStats>(() => api.getPlaytimeStats(), String(instancesTick), { keep: true });
  const selection = useSelection(
    instances.status === "ready" ? instances.data : null,
    read.status === "ready" && read.data.tick === instancesTick,
  );

  // Java detection waits for settings (a custom Java path changes what is
  // checked) and re-runs when that path changes. If settings failed to load,
  // detect anyway.
  const s = settings.state;
  const javaKey = s.status === "ready" ? (s.data.settings.javaPath ?? "") : s.status === "error" ? "" : null;
  const detection = useResource<JavaDetectionRaw>(
    async () => api.detectJava(javaKey ? javaKey : null),
    javaKey,
  );

  // Detection is cached; the requirement is applied in memory, so switching from
  // 1.21.11 to 1.8.9 does not run `java -version` on every candidate again.
  const javaNeeded = requiredJava(selection.version, selection.loader);
  const detected = detection.state;
  const java = useMemo<ResourceState<JavaView>>(() => {
    if (detected.status !== "ready") return detected;
    const raw = detected.data;
    return {
      status: "ready",
      data: toJavaView(
        raw.installs.map((install) => analyzeJava(install, javaNeeded)),
        raw.candidatesChecked,
        raw.notes ?? [],
        javaNeeded,
      ),
    };
  }, [detected, javaNeeded]);

  const installer = useJavaInstaller({
    onSettings: settings.set,
    onNoSettingsChange: detection.reload,
  });

  const account = useAuth(s.status !== "loading");
  const maple = useMapleAccount(s.status !== "loading" && account.state.phase !== "checking");

  const activeMsUuid =
    account.state.phase === "signedIn" && account.state.profile.ownsMinecraft !== false
      ? account.state.profile.id
      : null;
  const lastSyncedMsUuidRef = useRef<string | null | undefined>(undefined);
  useEffect(() => {
    if (s.status === "loading" || account.state.phase === "checking") return;
    if (lastSyncedMsUuidRef.current === undefined) {
      // Initial mount sync is handled by useMapleAccount(enabled) right above.
      lastSyncedMsUuidRef.current = activeMsUuid;
      return;
    }
    if (lastSyncedMsUuidRef.current !== activeMsUuid) {
      lastSyncedMsUuidRef.current = activeMsUuid;
      void maple.restoreAccount();
    }
  }, [s.status, account.state.phase, activeMsUuid, maple.restoreAccount]);

  const game = useGame(
    selection.version,
    selection.loader,
    selection.instance?.id ?? null,
    selection.instance?.name ?? null,
  );

  const reloadInstances = useCallback(() => setInstancesTick((n) => n + 1), []);
  const reloadRef = useRef(reloadInstances);
  reloadRef.current = reloadInstances;

  // One extra load when a download settles, so the Library shows the new instance.
  const [lastPhase, setLastPhase] = useState(game.installer.phase);
  useEffect(() => {
    if (game.installer.phase !== lastPhase) {
      setLastPhase(game.installer.phase);
      if (lastPhase === "running" || game.installer.phase === "idle") reloadRef.current();
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [game.installer.phase]);

  // Reload instances and aggregated playtime right after a game session ends.
  const [lastRunPhase, setLastRunPhase] = useState(game.run.phase);
  useEffect(() => {
    if (game.run.phase !== lastRunPhase) {
      setLastRunPhase(game.run.phase);
      if (lastRunPhase === "running" || game.run.phase === "ended") reloadRef.current();
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [game.run.phase]);

  return {
    installer,
    account,
    maple,
    game,
    selection,
    instances,
    playtime: playtime.state,
    reloadInstances,
    app: app.state,
    system: system.state,
    settings: settings.state,
    java,
    reloadAll: () => {
      app.reload();
      system.reload();
      settings.reload();
      detection.reload();
      reloadInstances();
    },
    reloadSettings: settings.reload,
    reloadJava: detection.reload,
    applySettings: settings.set,
  };
}
