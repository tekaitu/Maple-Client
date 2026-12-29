import { useCallback, useRef, useState } from "react";
import { api, errorMessage } from "../api/client";
import type { InstalledMod } from "../api/types";
import { installSummary } from "../core/library";
import { notify } from "../core/notifications";
import type { ModLibrary } from "./useModLibrary";

export interface JobMessage {
  tone: "bad" | "warn";
  text: string;
}

export interface ModJobs {
  /** Projects being installed right now. Several may run; the launcher does them one after another. */
  working: ReadonlySet<string>;
  /** What went wrong, or what to know, per project. */
  messages: ReadonlyMap<string, JobMessage>;
  install: (project: { id: string; title: string }, chosen?: { versionId: string; replace: string[]; repair?: boolean; quiet?: boolean }) => Promise<boolean>;
  remove: (project: { id: string; title: string }, mod: InstalledMod) => Promise<boolean>;
}

/** Installs, updates and removals, each with its own progress and its own answer. */
export function useModJobs(version: string, profileId: string | undefined, library: ModLibrary, onChanged?: () => void): ModJobs {
  const [working, setWorking] = useState<ReadonlySet<string>>(new Set());
  const [messages, setMessages] = useState<ReadonlyMap<string, JobMessage>>(new Map());
  const running = useRef(new Set<string>());
  const { refresh } = library;

  const say = useCallback((id: string, message: JobMessage | null) => {
    setMessages((old) => {
      if (!message && !old.has(id)) return old;
      const next = new Map(old);
      if (message) next.set(id, message);
      else next.delete(id);
      return next;
    });
  }, []);

  const run = useCallback(
    async (id: string, work: () => Promise<void>): Promise<boolean> => {
      if (running.current.has(id)) return false;
      running.current.add(id);
      setWorking(new Set(running.current));
      say(id, null);
      try {
        await work();
        await refresh();
        onChanged?.();
        return true;
      } catch (e) {
        say(id, { tone: "bad", text: errorMessage(e) });
        return false;
      } finally {
        running.current.delete(id);
        setWorking(new Set(running.current));
      }
    },
    [refresh, onChanged, say],
  );

  const install = useCallback<ModJobs["install"]>(
    (project, chosen) =>
      run(project.id, async () => {
        const report = await (chosen
          ? api.installModVersion(project.id, chosen.versionId, version, profileId, chosen.replace)
          : profileId
            ? api.installMod("modrinth", project.id, version, profileId)
            : api.installMod("modrinth", project.id, version));
        if (chosen?.repair && report.installed.length + (report.enabled?.length ?? 0) === 0) {
          throw new Error("What this mod needs is not listed on Modrinth. Its own page may say where to get it.");
        }
        const updated = (report.removed?.length ?? 0) > 0;
        if (!chosen?.quiet) notify({
          title: chosen?.repair && !report.warnings?.length ? `${project.title} is ready` : updated ? `${project.title} updated` : `${project.title} installed`,
          body: chosen?.repair && !report.warnings?.length ? "What it needs is in place." : updated && report.installed.length === 1 ? "The new version is in place." : installSummary(project.title, report),
          tone: "good",
        });
        if (report.warnings?.length) say(project.id, { tone: "warn", text: report.warnings.join(" ") });
      }),
    [run, version, profileId, say],
  );

  const remove = useCallback<ModJobs["remove"]>(
    (project, mod) =>
      run(project.id, () => (profileId ? api.removeMod(version, mod.fileName, profileId) : api.removeMod(version, mod.fileName))),
    [run, version, profileId],
  );

  return { working, messages, install, remove };
}
