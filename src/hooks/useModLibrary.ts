import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import { api } from "../api/client";
import type { InstalledMod, LibraryEntry, LibraryState } from "../api/types";

export interface ModLibrary {
  installed: InstalledMod[];
  /** What is known about each installed file, by file name. */
  entries: ReadonlyMap<string, LibraryEntry>;
  /** Null until Modrinth was asked for the first time. */
  online: boolean | null;
  checking: boolean;
  refresh: () => Promise<InstalledMod[]>;
  /** Asks for newer versions and returns how many there are, or null when that failed. */
  checkUpdates: () => Promise<number | null>;
}

const NONE: LibraryEntry[] = [];

/**
 * The installed mods of one instance. The list comes from the disk at once; which project each file
 * is, what needs it and whether it has an update follows when the mod site has answered.
 */
export function useModLibrary(version: string, profileId: string | undefined, ready: boolean): ModLibrary {
  const [installed, setInstalled] = useState<InstalledMod[]>([]);
  const [state, setState] = useState<LibraryState | null>(null);
  const [checking, setChecking] = useState(false);
  /** Only the newest question may change the page; an answer for another instance is dropped. */
  const turn = useRef(0);

  const ask = useCallback(
    async (check: boolean, mine: number): Promise<LibraryState | null> => {
      try {
        const next = await api.modLibraryState(version, profileId, check);
        if (mine !== turn.current || !next) return null;
        setState((old) => {
          if (next.checked || !old) return next;
          // Updates found earlier stay valid for files that have not changed.
          const before = new Map(old.mods.map((m) => [m.fileName, m]));
          return {
            ...next,
            checked: old.checked,
            mods: next.mods.map((m) => {
              const was = before.get(m.fileName);
              return was && was.versionId === m.versionId ? { ...m, update: was.update } : m;
            }),
          };
        });
        return next;
      } catch {
        return null;
      }
    },
    [version, profileId],
  );

  const list = useCallback(async () => {
    try {
      return (await (profileId ? api.listMods(version, profileId) : api.listMods(version))) ?? [];
    } catch {
      return [];
    }
  }, [version, profileId]);

  useEffect(() => {
    const mine = ++turn.current;
    setInstalled([]);
    setState(null);
    if (!ready) return;
    void list().then((mods) => {
      if (mine !== turn.current) return;
      setInstalled(mods);
      if (mods.length > 0) void ask(true, mine);
    });
    return () => {
      turn.current += 1;
    };
  }, [ready, list, ask]);

  const refresh = useCallback(async () => {
    const mine = ++turn.current;
    const mods = await list();
    if (mine === turn.current) {
      setInstalled(mods);
      void ask(false, mine);
    }
    return mods;
  }, [list, ask]);

  const checkUpdates = useCallback(async () => {
    setChecking(true);
    try {
      const next = await ask(true, turn.current);
      return next?.online ? next.mods.filter((m) => m.update).length : null;
    } finally {
      setChecking(false);
    }
  }, [ask]);

  const entries = useMemo(() => new Map((state?.mods ?? NONE).map((m) => [m.fileName, m])), [state]);
  return { installed, entries, online: state ? state.online : null, checking, refresh, checkUpdates };
}
