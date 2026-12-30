import { useCallback, useEffect, useMemo, useRef, useState, type FormEvent, type ReactNode } from "react";
import { api, errorMessage } from "../../api/client";
import type { LibraryFile, ModHit, ModSearchResult, ModVersion } from "../../api/types";
import { FIRST_CATEGORIES, filterArgument, libraryCache, librarySearchKey, matchInstalled } from "../../core/library";
import { MOD_CATEGORIES, MOD_SORTS, PAGE_SIZE, rankModHitsByQuery, type ModCompatibilityTarget } from "../../core/mods";
import { notify } from "../../core/notifications";
import type { JobMessage, ModJobs } from "../../hooks/useModJobs";
import type { ModLibrary } from "../../hooks/useModLibrary";
import { Icon } from "../Icon";
import { Pagination } from "../Pagination";
import { Select } from "../Select";
import { CardPlaceholders, LibraryCard, type CardState } from "./LibraryCard";
import { ModDetailsDialog, type DetailsTarget, type InstalledCopy } from "./ModDetailsDialog";

const TYPING_PAUSE_MS = 220;

interface Search {
  query: string;
  categories: string[];
  anyServer: boolean;
  sort: string;
  page: number;
}

const EMPTY: Search = { query: "", categories: [], anyServer: false, sort: "", page: 1 };

/** Where the player was, so looking at the installed mods and coming back does not start over. */
function remembered(kind: string): Search {
  try {
    const saved = JSON.parse(window.sessionStorage.getItem(`maple.library.${kind}`) ?? "null") as Partial<Search> | null;
    return saved ? { ...EMPTY, ...saved } : EMPTY;
  } catch {
    return EMPTY;
  }
}

/** Mods and shaders from Modrinth: search, filters, cards and the details of one project. */
export function LibraryBrowser({
  kind,
  version,
  profileId,
  compat,
  library,
  jobs,
  blocked,
  onNeedInstance,
  children,
}: {
  kind: "mod" | "shader";
  version: string;
  profileId: string | undefined;
  compat: ModCompatibilityTarget;
  library: ModLibrary;
  jobs: ModJobs;
  /** Why nothing can be installed at the moment (wrong loader, Minecraft missing). */
  blocked: string | null;
  onNeedInstance: (label: string) => void;
  children?: ReactNode;
}) {
  const [search, setSearch] = useState<Search>(() => remembered(kind));
  const [result, setResult] = useState<(ModSearchResult & { query: string }) | null>(null);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [allCategories, setAllCategories] = useState(false);
  const [open, setOpen] = useState<DetailsTarget[]>([]);
  const turn = useRef(0);
  const timer = useRef<number | null>(null);
  const top = useRef<HTMLDivElement>(null);

  const load = useCallback(
    async (wanted: Search, again = false) => {
      if (timer.current !== null) window.clearTimeout(timer.current);
      timer.current = null;
      // An answer to an older question must never replace a newer one.
      const mine = ++turn.current;
      const filter = filterArgument(wanted.categories, wanted.anyServer);
      const key = librarySearchKey(kind, version, filter, wanted.sort, wanted.page, wanted.query);
      const kept = again ? null : (libraryCache.get(key) as ModSearchResult | null);
      setError(null);
      if (kept) {
        setResult({ ...kept, query: wanted.query });
        setLoading(false);
        return;
      }
      setLoading(true);
      try {
        const next = await ask(kind, version, wanted, filter);
        libraryCache.set(key, next);
        if (mine === turn.current) setResult({ ...next, query: wanted.query });
      } catch (e) {
        if (mine === turn.current) setError(errorMessage(e));
      } finally {
        if (mine === turn.current) setLoading(false);
      }
    },
    [kind, version],
  );

  const change = useCallback((part: Partial<Search>) => setSearch((old) => ({ ...old, page: 1, ...part })), []);

  // Typing waits for a short pause; everything else is asked at once.
  const typed = useRef(search.query);
  useEffect(() => {
    try {
      window.sessionStorage.setItem(`maple.library.${kind}`, JSON.stringify(search));
    } catch {
      /* only a convenience */
    }
    if (typed.current === search.query) {
      void load(search);
      return;
    }
    typed.current = search.query;
    timer.current = window.setTimeout(() => void load(search), TYPING_PAUSE_MS);
    return () => {
      if (timer.current !== null) window.clearTimeout(timer.current);
    };
  }, [search, load, kind]);

  useEffect(
    () => () => {
      turn.current += 1;
    },
    [],
  );

  // Another Minecraft version may have fewer pages than the one looked at before.
  useEffect(() => {
    if (result && result.hits.length === 0 && result.total > 0 && search.page > 1) change({ page: 1 });
  }, [result, search.page, change]);

  const onSubmit = (e: FormEvent) => {
    e.preventDefault();
    void load(search);
  };

  const goTo = (page: number) => {
    change({ page });
    top.current?.scrollIntoView?.({ block: "nearest" });
  };

  /** Asks for the next page as soon as someone reaches for the page numbers. */
  const fetchNext = () => {
    if (!result || search.page * PAGE_SIZE >= result.total) return;
    const wanted = { ...search, page: search.page + 1 };
    const filter = filterArgument(wanted.categories, wanted.anyServer);
    const key = librarySearchKey(kind, version, filter, wanted.sort, wanted.page, wanted.query);
    if (libraryCache.get(key)) return;
    void ask(kind, version, wanted, filter)
      .then((next) => libraryCache.set(key, next))
      .catch(() => undefined);
  };

  // Shaders are zip files beside the mods, so they have their own short list.
  const [shaders, setShaders] = useState<LibraryFile[]>([]);
  const [shaderWork, setShaderWork] = useState<ReadonlySet<string>>(new Set());
  const [shaderMessages, setShaderMessages] = useState<ReadonlyMap<string, JobMessage>>(new Map());
  const readShaders = useCallback(async () => {
    if (kind !== "shader" || blocked) return setShaders([]);
    const files = await api.libraryFiles("shader", version, profileId).catch(() => []);
    setShaders(files ?? []);
  }, [kind, blocked, version, profileId]);
  useEffect(() => void readShaders(), [readShaders]);

  const runShader = useCallback(
    async (project: { id: string; title: string }, work: () => Promise<string | void>, done: (file: string | void) => string) => {
      setShaderWork((old) => new Set(old).add(project.id));
      const say = (message: JobMessage | null) =>
        setShaderMessages((old) => {
          const next = new Map(old);
          if (message) next.set(project.id, message);
          else next.delete(project.id);
          return next;
        });
      say(null);
      try {
        const file = await work();
        notify({ title: project.title, body: done(file), tone: "good" });
        await readShaders();
      } catch (e) {
        say({ tone: "bad", text: errorMessage(e) });
      } finally {
        setShaderWork((old) => {
          const next = new Set(old);
          next.delete(project.id);
          return next;
        });
      }
    },
    [readShaders],
  );

  const copyOf = useCallback(
    (project: { id: string; title: string; pageUrl?: string | null }): InstalledCopy | null => {
      if (kind === "shader") {
        const file = shaders.find((f) => f.projectId === project.id);
        return file
          ? { fileName: file.fileName, versionId: null, versionName: file.versionName, off: false, update: null, neededBy: [], problems: [] }
          : null;
      }
      const match = matchInstalled({ ...project, pageUrl: project.pageUrl ?? null }, library.installed, library.entries);
      if (!match) return null;
      return {
        fileName: match.mod.fileName,
        versionId: match.entry?.versionId ?? null,
        versionName: match.entry?.versionName ?? match.mod.version ?? null,
        off: match.mod.enabled === false,
        update: match.entry?.update ?? null,
        neededBy: match.entry?.neededBy ?? [],
        problems: match.entry?.problems ?? [],
      };
    },
    [kind, shaders, library.installed, library.entries],
  );

  const working = kind === "shader" ? shaderWork : jobs.working;
  const messages = kind === "shader" ? shaderMessages : jobs.messages;

  const install = useCallback(
    (project: { id: string; title: string }, chosen?: ModVersion) => {
      if (!profileId) {
        setOpen([]);
        onNeedInstance(project.title);
        return;
      }
      if (kind === "shader") {
        void runShader(
          project,
          () => api.installShader(project.id, version, profileId),
          () => "The shader is in this instance. Choose it in Options, Video Settings, Shaders.",
        );
        return;
      }
      const copy = copyOf(project);
      const wanted = chosen ?? copy?.update;
      void jobs.install(project, wanted ? { versionId: wanted.id, replace: copy ? [copy.fileName] : [] } : undefined);
    },
    [profileId, onNeedInstance, kind, runShader, version, copyOf, jobs],
  );
  // Cards only draw again when their own state changes, so the handlers keep one identity.
  const latest = useRef(install);
  latest.current = install;
  const act = useCallback((hit: ModHit) => latest.current(hit), []);
  const show = useCallback((hit: ModHit) => setOpen([hit]), []);

  const remove = (project: DetailsTarget, copy: InstalledCopy) => {
    if (kind === "shader") {
      void runShader(project, () => api.removeShader(version, copy.fileName, profileId), () => "The shader was removed.");
      return;
    }
    const mod = library.installed.find((m) => m.fileName === copy.fileName);
    if (mod) void jobs.remove(project, mod);
  };

  const hits = useMemo(() => {
    if (!result) return null;
    const best = !search.sort || search.sort === "relevance";
    // Ranked for the words this answer belongs to, not for every key pressed since.
    return best && result.query.trim() ? rankModHitsByQuery(result.hits, result.query) : result.hits;
  }, [result, search.sort]);

  const pages = Math.max(1, Math.ceil((result?.total ?? 0) / PAGE_SIZE));
  const filtered = search.categories.length > 0 || search.anyServer || search.query.trim() !== "" || search.sort !== "";
  const chips = allCategories
    ? MOD_CATEGORIES
    : MOD_CATEGORIES.filter((c, i) => i < FIRST_CATEGORIES || search.categories.includes(c.id));
  const word = kind === "mod" ? "mods" : "shaders";
  const target = open[open.length - 1] ?? null;
  const targetCopy = target ? copyOf(target) : null;

  return (
    <section className="ml" aria-label={kind === "mod" ? "Mod library" : "Shader library"} ref={top}>
      <div className="ml-bar">
        <form className="ml-search" onSubmit={onSubmit} role="search">
          <Icon name="search" />
          <input
            type="search"
            aria-label={`Search ${word}`}
            placeholder={`Search ${word}…`}
            value={search.query}
            onChange={(e) => change({ query: e.target.value })}
          />
          {loading && <span className="ml-spin" role="status" aria-label="Searching" />}
        </form>
        <Select
          className="ml-sort"
          ariaLabel={kind === "mod" ? "Sort by" : "Sort shaders by"}
          value={search.sort}
          options={MOD_SORTS.map((o) => ({ value: o.id, label: o.id === "" && !search.query.trim() ? "Popular" : o.label }))}
          onChange={(sort) => change({ sort })}
          align="end"
        />
      </div>

      {children}

      {kind === "mod" && (
        <div className="ml-chips" role="group" aria-label="Categories">
          {chips.map((c) => {
            const on = search.categories.includes(c.id);
            return (
              <button
                key={c.id}
                type="button"
                className="ml-chip"
                aria-pressed={on}
                onClick={() =>
                  change({ categories: on ? search.categories.filter((x) => x !== c.id) : [...search.categories, c.id].slice(-4) })
                }
              >
                {c.label}
              </button>
            );
          })}
          <button type="button" className="ml-chip is-quiet" aria-expanded={allCategories} onClick={() => setAllCategories(!allCategories)}>
            {allCategories ? "Fewer" : "More"}
          </button>
          <span className="ml-chips__gap" />
          <button
            type="button"
            className="ml-chip"
            aria-pressed={search.anyServer}
            title="Only mods that also work when the server does not have them"
            onClick={() => change({ anyServer: !search.anyServer })}
          >
            Works on every server
          </button>
        </div>
      )}

      <p className="ml-count" aria-live="polite">
        {result && !error ? `${result.total.toLocaleString("en")} ${result.total === 1 ? word.slice(0, -1) : word} for Minecraft ${version}` : "\u00a0"}
        {filtered && (
          <button type="button" className="link-inline" onClick={() => change(EMPTY)}>
            Clear filters
          </button>
        )}
      </p>

      {error && (
        <div className="ml-empty" role="alert">
          <strong>The {kind} library could not be loaded</strong>
          <p>{/[.!?]$/.test(error) ? error : `${error}.`} Your installed mods are not affected.</p>
          <button type="button" className="btn btn-small" onClick={() => void load(search, true)}>
            Try again
          </button>
        </div>
      )}
      {!hits && !error && <CardPlaceholders label={`Loading ${word}`} />}
      {hits && hits.length === 0 && !loading && !error && (
        <div className="ml-empty">
          <strong>No {word} found</strong>
          <p>
            Nothing for Minecraft {version} matches {search.query.trim() ? `“${search.query.trim()}”` : "these filters"}. Try another word or fewer filters.
          </p>
        </div>
      )}
      {hits && hits.length > 0 && !error && (
        <>
          <ul className={`ml-grid ${loading ? "is-loading" : ""}`} aria-label={kind === "mod" ? "Mods" : "Shaders"} aria-busy={loading}>
            {hits.map((hit) => (
              <Card
                key={hit.id}
                hit={hit}
                copy={copyOf(hit)}
                working={working.has(hit.id)}
                blocked={blocked}
                message={messages.get(hit.id) ?? null}
                onOpen={show}
                onAct={act}
              />
            ))}
          </ul>
          <div onPointerEnter={fetchNext} onFocusCapture={fetchNext}>
            <Pagination page={search.page} pages={pages} onPage={goTo} />
          </div>
        </>
      )}

      {target && (
        <ModDetailsDialog
          target={target}
          kind={kind}
          compat={compat}
          installed={targetCopy}
          blocked={blocked}
          canPlan={!blocked && profileId !== undefined}
          profileId={profileId}
          working={working.has(target.id)}
          message={messages.get(target.id) ?? null}
          onInstall={(chosen) => install(target, chosen)}
          onRemove={() => targetCopy && remove(target, targetCopy)}
          onOpenProject={(p) => setOpen((old) => [...old, { id: p.projectId, title: p.title, iconUrl: p.iconUrl }])}
          onBack={open.length > 1 ? () => setOpen((old) => old.slice(0, -1)) : undefined}
          onClose={() => setOpen([])}
        />
      )}
    </section>
  );
}

async function ask(kind: "mod" | "shader", version: string, search: Search, filter: string | undefined): Promise<ModSearchResult> {
  const offset = (search.page - 1) * PAGE_SIZE;
  const answer = await (kind === "shader"
    ? api.searchShaders(search.query, version, offset, search.sort || undefined)
    : search.sort
      ? api.searchMods("modrinth", search.query, version, offset, filter, search.sort)
      : filter
        ? api.searchMods("modrinth", search.query, version, offset, filter)
        : api.searchMods("modrinth", search.query, version, offset));
  return answer ?? { hits: [], total: 0 };
}

/** Turns what is known about a project into one of the card's few states. */
function Card({
  hit,
  copy,
  working,
  blocked,
  message,
  onOpen,
  onAct,
}: {
  hit: ModHit;
  copy: InstalledCopy | null;
  working: boolean;
  blocked: string | null;
  message: JobMessage | null;
  onOpen: (hit: ModHit) => void;
  onAct: (hit: ModHit) => void;
}) {
  const update = copy?.update?.name;
  const state = useMemo<CardState>(() => {
    if (working) return { kind: "working" };
    if (update) return { kind: "update", to: update };
    if (copy) return { kind: "installed", version: copy.versionName, off: copy.off };
    if (blocked) return { kind: "blocked", reason: blocked };
    return { kind: "available" };
    // The copy is a new object each time; only these parts are shown.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [working, update, copy?.versionName, copy?.off, copy !== null, blocked]);
  return <LibraryCard item={hit} state={state} message={message} onOpen={onOpen} onAct={onAct} />;
}
