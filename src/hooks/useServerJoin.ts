import { useCallback, useEffect, useState } from "react";
import { usernameError } from "../core/game";
import { requiredJava } from "../core/instances";
import { javaForVersion } from "../core/java";
import { canJoinDirectly } from "../core/servers";
import type { AppData } from "./useAppData";
import { usePlayAs } from "./usePlayAs";

/**
 * Starts the selected game straight into a server. `join` returns why it could not,
 * or null when Minecraft is starting; `joining` is the address on its way.
 */
export function useServerJoin(data: AppData, onOpenAccount: () => void) {
  const playAs = usePlayAs();
  const [joining, setJoining] = useState<string | null>(null);
  const runPhase = data.game.run.phase;

  useEffect(() => {
    if (runPhase === "running" || runPhase === "error" || runPhase === "ended") setJoining(null);
  }, [runPhase]);

  const version = data.selection.instance?.minecraft ?? data.selection.version;
  const javaNeeded = requiredJava(version ?? "1.21.11", data.selection.instance?.loader ?? data.selection.loader);
  const java = data.java.status === "ready" ? javaForVersion(data.java.data, javaNeeded) : null;
  const javaPath = data.selection.instance?.javaPath ?? java?.path ?? null;
  const { status, play } = data.game;

  const join = useCallback(
    (address: string): string | null => {
      if (runPhase === "running" || runPhase === "starting") {
        return "Minecraft is already running. Close it before joining a server.";
      }
      if (!status) return "Launching is only available in the Maple Client desktop app.";
      if (!status.installed) {
        return `Minecraft ${version ?? ""} is not installed yet. Install it on Versions first.`.trim();
      }
      if (!version) return "Choose a Minecraft version first, then join the server.";
      if (!javaPath) return `Java ${javaNeeded} is needed before Minecraft ${version} can start. Set it up in Settings.`;
      const nameProblem = playAs.mode === "offline" ? usernameError(playAs.name) : null;
      if (nameProblem) {
        onOpenAccount();
        return nameProblem;
      }
      if (!canJoinDirectly(version)) {
        return `Direct server join works on Minecraft 1.20 and newer (${version} selected).`;
      }
      setJoining(address);
      play(javaPath, playAs.mode, playAs.name, address);
      return null;
    },
    [runPhase, status, version, javaPath, javaNeeded, playAs.mode, playAs.name, onOpenAccount, play],
  );

  return { join, joining };
}
