import { cachedPicture } from "../core/pictures";
import { useCallback, useEffect, useRef, useState, type FormEvent } from "react";
import { api, errorMessage } from "../api/client";
import type { InstalledPack, LibraryFile, PackDetails, PackHit, PackSearchResult } from "../api/types";
import { notify } from "../core/notifications";
import { formatDownloads, formatFileSize } from "../core/mods";
import {
  PACK_PAGE_SIZE,
  PACK_RESOLUTIONS,
  PACK_SORTS,
  activeSummary,
  packCache,
  packDetailsKey,
  packMetaLine,
  packSearchKey,
  packSiteName,
  resolutionText,
} from "../core/packs";
import { CardPlaceholders, LibraryCard, type CardState } from "./library/LibraryCard";
import { DownloadIcon, ExternalIcon, RefreshArrowIcon, SearchIcon, TrashIcon } from "./Icons";
import { Pagination } from "./Pagination";
import { Select } from "./Select";
import { Banner, Skeleton } from "./ui";

interface OpenPack {
  hit: PackHit;
  details: PackDetails | null;
  loading: boolean;
  error: string | null;
}

/**
 * Texture packs, as a second shelf of the same library: the same search line,
 * the same site switch and the same card language as mods, but with big
 * pictures, a details view and a separate list of installed packs.
 */
export function PackBrowser({
  version,
  profileId,
  gameInstalled,
}: {
  version: string;
  profileId?: string;
  /** Resource packs need an installed game folder to write into. */
  gameInstalled: boolean;
}) {
  const [tab, setTab] = useState<"browse" | "installed">("browse");
  const [query, setQuery] = useState("");
  const [submitted, setSubmitted] = useState("");
  const [resolution, setResolution] = useState("");
  const [sort, setSort] = useState("");
  const [page, setPage] = useState(1);
  const [hits, setHits] = useState<PackHit[] | null>(null);
  const [total, setTotal] = useState(0);
  const [searching, setSearching] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [open, setOpen] = useState<OpenPack | null>(null);
  const [preview, setPreview] = useState(0);
  /** The pack being installed, and what went wrong with others. */
  const [installing, setInstalling] = useState<string | null>(null);
  const [failed, setFailed] = useState<Record<string, string>>({});
  /** Installed files and the project each one came from, so cards can show what is already here. */
  const [files, setFiles] = useState<LibraryFile[]>([]);
  const turn = useRef(0);
  const timer = useRef<number | null>(null);
  const [notice, setNotice] = useState<{ tone: "good" | "bad"; text: string } | null>(null);
  const [installed, setInstalled] = useState<InstalledPack[] | null>(null);
  const [installedError, setInstalledError] = useState<string | null>(null);
  const [busyFile, setBusyFile] = useState<string | null>(null);
  const [confirmRemove, setConfirmRemove] = useState<string | null>(null);
  const mounted = useRef(true);

  useEffect(() => {
    mounted.current = true;
    return () => {
      mounted.current = false;
      if (timer.current !== null) window.clearTimeout(timer.current);
    };
  }, []);

  const search = useCallback(
    async (text: string, pageNo: number, options?: { resolution?: string; sort?: string }) => {
      const useResolution = options?.resolution ?? resolution;
      const useSort = options?.sort ?? sort;
      const offset = (pageNo - 1) * PACK_PAGE_SIZE;
      const key = packSearchKey({
        provider: "modrinth",
        query: text,
        version,
        resolution: useResolution,
        sort: useSort,
        offset,
      });
      // An answer to an older question must never replace a newer one.
      const mine = ++turn.current;
      const cached = packCache.get(key) as PackSearchResult | null;
      if (cached) {
        setHits(cached.hits);
        setTotal(cached.total);
        setPage(pageNo);
        setError(null);
        setSearching(false);
        return;
      }
      setSearching(true);
      setError(null);
      try {
        const result = await api.searchResourcePacks("modrinth", text, version, offset, useResolution || undefined, useSort || undefined);
        packCache.set(key, result);
        if (!mounted.current || mine !== turn.current) return;
        setHits(result.hits);
        setTotal(result.total);
        setPage(pageNo);
      } catch (e) {
        if (mounted.current && mine === turn.current) {
          setError(errorMessage(e));
          setHits([]);
        }
      } finally {
        if (mounted.current && mine === turn.current) setSearching(false);
      }
    },
    [resolution, sort, version],
  );

  // Popular packs for the chosen version on Modrinth.
  useEffect(() => {
    void search(submitted, 1);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [version, resolution, sort]);

  const refreshInstalled = useCallback(async () => {
    try {
      const list = await (profileId ? api.listResourcePacks(version, profileId) : api.listResourcePacks(version));
      if (mounted.current) {
        setInstalled(list);
        setInstalledError(null);
      }
    } catch (e) {
      if (mounted.current) {
        setInstalled([]);
        setInstalledError(errorMessage(e));
      }
    }
  }, [version, profileId]);

  const refreshFiles = useCallback(async () => {
    if (!gameInstalled) return setFiles([]);
    const list = await api.libraryFiles("resourcepack", version, profileId).catch(() => []);
    if (mounted.current) setFiles(list ?? []);
  }, [gameInstalled, version, profileId]);

  useEffect(() => {
    if (tab === "installed") void refreshInstalled();
    else void refreshFiles();
  }, [tab, refreshInstalled, refreshFiles]);

  useEffect(() => {
    setInstalled(null);
    setConfirmRemove(null);
    setOpen(null);
  }, [version, profileId]);

  const openPack = async (hit: PackHit) => {
    setOpen({ hit, details: null, loading: true, error: null });
    setPreview(0);
    setNotice(null);
    const key = packDetailsKey(hit.provider, hit.id, version);
    const cached = packCache.get(key) as PackDetails | null;
    if (cached) {
      setOpen({ hit, details: cached, loading: false, error: null });
      return;
    }
    try {
      const details = await api.resourcePackDetails(hit.provider, hit.id, version);
      if (!mounted.current) return;
      packCache.set(key, details);
      setOpen({ hit, details, loading: false, error: null });
    } catch (e) {
      if (mounted.current) setOpen({ hit, details: null, loading: false, error: errorMessage(e) });
    }
  };

  const install = async (hit: PackHit) => {
    setInstalling(hit.id);
    setNotice(null);
    setFailed(({ [hit.id]: _gone, ...rest }) => rest);
    try {
      const pack = await api.installResourcePack(hit.provider, hit.id, version, profileId);
      if (!mounted.current) return;
      setNotice({
        tone: "good",
        text: `${pack.fileName} is installed. Turn it on in Installed. Maple never switches a pack on by itself.`,
      });
      notify({ title: "Texture pack installed", body: pack.fileName, tone: "good" });
      setInstalled((current) => (current ? [...current, pack] : current));
      await refreshFiles();
      if (tab === "installed") await refreshInstalled();
    } catch (e) {
      if (mounted.current) {
        if (open) setNotice({ tone: "bad", text: errorMessage(e) });
        else setFailed((all) => ({ ...all, [hit.id]: errorMessage(e) }));
      }
    } finally {
      if (mounted.current) setInstalling(null);
    }
  };

  const stateOf = (hit: PackHit): CardState => {
    if (installing === hit.id) return { kind: "working" };
    const file = files.find((f) => f.projectId === hit.id);
    if (file) return { kind: "installed", version: file.versionName };
    if (!gameInstalled) return { kind: "blocked", reason: `Set up Minecraft ${version} first.` };
    if (installing) return { kind: "blocked", reason: "Another pack is being installed." };
    return { kind: "available" };
  };

  const toggle = async (pack: InstalledPack) => {
    setBusyFile(pack.fileName);
    setNotice(null);
    try {
      await api.setResourcePackEnabled(version, pack.fileName, !pack.enabled, profileId);
      await refreshInstalled();
    } catch (e) {
      setNotice({ tone: "bad", text: errorMessage(e) });
    } finally {
      if (mounted.current) setBusyFile(null);
    }
  };

  const remove = async (pack: InstalledPack) => {
    if (confirmRemove !== pack.fileName) {
      setConfirmRemove(pack.fileName);
      return;
    }
    setConfirmRemove(null);
    setBusyFile(pack.fileName);
    try {
      await api.removeResourcePack(version, pack.fileName, profileId);
      await refreshInstalled();
    } catch (e) {
      setNotice({ tone: "bad", text: errorMessage(e) });
    } finally {
      if (mounted.current) setBusyFile(null);
    }
  };

  const onSubmit = (e: FormEvent) => {
    e.preventDefault();
    submit(query);
  };
  const submit = (text: string) => {
    if (timer.current !== null) window.clearTimeout(timer.current);
    timer.current = null;
    setSubmitted(text);
    void search(text, 1);
  };
  /** Searches after a short pause, like the mod library. */
  const type = (text: string) => {
    setQuery(text);
    if (timer.current !== null) window.clearTimeout(timer.current);
    timer.current = window.setTimeout(() => submit(text), 220);
  };

  const pages = Math.max(1, Math.ceil(total / PACK_PAGE_SIZE));
  const gallery = open?.details?.gallery ?? [];
  const large = gallery[preview] ?? open?.details?.iconUrl ?? open?.hit.iconUrl ?? null;

  return (
    <div className="packs-browser">
      <div className="browse-tabs" role="tablist" aria-label="Texture packs">
        {(
          [
            ["browse", "Browse packs"],
            ["installed", `Installed${installed ? ` (${installed.length})` : ""}`],
          ] as const
        ).map(([id, label]) => (
          <button
            key={id}
            type="button"
            role="tab"
            aria-selected={tab === id}
            className={tab === id ? "browse-tab-on" : ""}
            onClick={() => {
              setTab(id);
              setNotice(null);
            }}
          >
            {label}
          </button>
        ))}
        <button
          type="button"
          className="link-inline browse-tabs-end"
          onClick={() => {
            setTab("installed");
            void refreshInstalled();
          }}
        >
          <RefreshArrowIcon /> Refresh installed
        </button>
      </div>

      {notice && (
        <Banner tone={notice.tone} title={notice.tone === "good" ? "Done" : "That did not work"}>
          {notice.text}
        </Banner>
      )}

      {tab === "browse" && !open && (
        <div className="ml">
          <div className="ml-bar">
            <form className="ml-search" onSubmit={onSubmit} role="search">
              <SearchIcon />
              <input
                type="search"
                aria-label="Search texture packs"
                placeholder="Search texture packs…"
                value={query}
                onChange={(e) => type(e.target.value)}
              />
              {searching && <span className="ml-spin" role="status" aria-label="Searching" />}
            </form>
            <Select
              className="ml-sort"
              ariaLabel="Sort by"
              value={sort}
              options={PACK_SORTS.map((o) => ({ value: o.id, label: o.label }))}
              onChange={setSort}
              align="end"
            />
          </div>
          <div className="ml-chips" role="group" aria-label="Resolution">
            {PACK_RESOLUTIONS.map((r) => (
              <button
                key={r.id || "any"}
                type="button"
                className="ml-chip"
                aria-pressed={resolution === r.id}
                onClick={() => setResolution(r.id)}
              >
                {r.id ? r.label : "Any resolution"}
              </button>
            ))}
          </div>

            {error && (
              <div className="browse-error" role="alert">
                <p className="error-text">{error}</p>
                <button type="button" className="btn btn-small" onClick={() => void search(submitted, page)}>
                  Try again
                </button>
              </div>
            )}
            {hits === null && !error && <CardPlaceholders label="Looking for texture packs" />}
            {!gameInstalled && !searching && (
              <p className="muted small">
                Browsing works now; install Minecraft {version} to be able to add a pack to it.
              </p>
            )}
            {hits && hits.length === 0 && !searching && !error && (
              <div className="empty">
                <SearchIcon />
                <h2>No packs found</h2>
                <p className="muted small">
                  Nothing matches {submitted ? `“${submitted}”` : "these filters"} for Minecraft {version}
                  {resolution ? ` at ${resolution}` : ""}. Try another search or another resolution.
                </p>
                <button
                  type="button"
                  className="btn btn-small"
                  onClick={() => {
                    setQuery("");
                    setSubmitted("");
                    setResolution("");
                    setSort("");
                    void search("", 1, { resolution: "", sort: "" });
                  }}
                >
                  Clear filters
                </button>
              </div>
            )}
            {hits && hits.length > 0 && (
              <ul className={`ml-grid ${searching ? "is-loading" : ""}`} aria-label="Texture packs">
                {hits.map((hit) => (
                  <LibraryCard
                    key={`${hit.provider}:${hit.id}`}
                    item={hit}
                    state={stateOf(hit)}
                    badge={hit.resolution}
                    message={failed[hit.id] ? { tone: "bad", text: failed[hit.id] } : null}
                    onOpen={(p) => void openPack(p)}
                    onAct={(p) => void install(p)}
                  />
                ))}
              </ul>
            )}
            <Pagination page={page} pages={pages} onPage={(n) => void search(submitted, n)} />
        </div>
      )}

      {tab === "browse" && open && (
        <article className="pack-detail" aria-label={`${open.hit.title} details`}>
          <div className="pack-detail-back">
            <button
              type="button"
              className="link-inline"
              onClick={() => {
                setOpen(null);
                setNotice(null);
              }}
            >
              ← Back to texture packs
            </button>
            <span className="muted small">
              From {packSiteName(open.hit.provider)} · {open.hit.pageUrl ?? packSiteName(open.hit.provider)}
            </span>
          </div>

          {open.loading && <Skeleton lines={5} label="Loading pack details" />}
          {open.error && (
            <Banner tone="bad" title="This pack could not be loaded">
              {open.error}
            </Banner>
          )}

          {open.details && (
            <div className="pack-detail-body">
              <div className="pack-detail-gallery">
                {large ? (
                  <img
                    className="pack-detail-image"
                    src={cachedPicture(large)}
                    alt={`${open.details.title} preview`}
                    loading="lazy"
                    referrerPolicy="no-referrer"
                  />
                ) : (
                  <div className="pack-detail-empty">
                    <span>{open.details.title.slice(0, 1).toUpperCase()}</span>
                    <p className="muted small">This pack has no preview picture.</p>
                  </div>
                )}
                {gallery.length > 1 && (
                  <div className="pack-detail-thumbs">
                    {gallery.map((image, index) => (
                      <button
                        key={image}
                        type="button"
                        className={`pack-thumb ${index === preview ? "is-on" : ""}`}
                        aria-label={`Preview ${index + 1}`}
                        aria-pressed={index === preview}
                        onClick={() => setPreview(index)}
                      >
                        <img src={cachedPicture(image, 256)} alt="" loading="lazy" referrerPolicy="no-referrer" />
                      </button>
                    ))}
                  </div>
                )}
              </div>

              <div className="pack-detail-info">
                <h2>{open.details.title}</h2>
                <p className="muted small">
                  {open.details.author || open.hit.author ? `by ${open.details.author || open.hit.author}` : "Author not listed"}
                  {" · "}
                  {resolutionText(open.details.resolution ?? open.hit.resolution)}
                  {" · "}
                  {formatDownloads(open.details.downloads || open.hit.downloads)} downloads
                </p>
                <p className="pack-detail-desc">{open.details.description || open.hit.description}</p>

                <dl className="pack-facts">
                  <div>
                    <dt>Supported Minecraft</dt>
                    <dd>
                      {open.details.versions.length > 0 ? open.details.versions.slice(0, 8).join(", ") : "Not listed"}
                    </dd>
                  </div>
                  <div>
                    <dt>File</dt>
                    <dd>
                      {open.details.fileName
                        ? `${open.details.fileName}${open.details.fileSize ? ` · ${formatFileSize(open.details.fileSize)}` : ""}`
                        : "No file for this Minecraft version"}
                    </dd>
                  </div>
                  <div>
                    <dt>Source</dt>
                    <dd>
                      {packSiteName(open.hit.provider)}
                      {open.hit.pageUrl ? ` · ${open.hit.pageUrl}` : ""}
                    </dd>
                  </div>
                </dl>

                <div className="pack-detail-actions">
                  <button
                    type="button"
                    className="btn btn-primary"
                    disabled={!gameInstalled || installing !== null || !open.details.fileName || stateOf(open.hit).kind === "installed"}
                    onClick={() => void install(open.hit)}
                  >
                    {installing ? "Installing…" : stateOf(open.hit).kind === "installed" ? "Installed" : "Install pack"}
                  </button>
                  {!open.details.fileName && (
                    <span className="muted small">No build for Minecraft {version}.</span>
                  )}
                  {!gameInstalled && <span className="muted small">Install Minecraft {version} first.</span>}
                  {open.hit.pageUrl && (
                    <span className="pack-detail-attribution muted small">
                      <ExternalIcon /> {packSiteName(open.hit.provider)}
                    </span>
                  )}
                </div>

                {open.details.longDescription && (
                  <div className="pack-detail-long">
                    <h3>About this pack</h3>
                    <p>{open.details.longDescription}</p>
                  </div>
                )}
              </div>
            </div>
          )}
        </article>
      )}

      {tab === "installed" && (
        <section className="pack-installed" aria-label="Installed texture packs">
          <div className="pack-installed-head">
            <div>
              <h2>Installed packs</h2>
              <p className="muted small">
                {activeSummary(installed ?? [])} · Minecraft {version}
              </p>
            </div>
            <button type="button" className="btn btn-small" onClick={() => void refreshInstalled()}>
              <RefreshArrowIcon /> Refresh
            </button>
          </div>

          {installedError && (
            <Banner tone="warn" title="Installed packs could not be read">
              {installedError}
            </Banner>
          )}
          {installed === null && !installedError && <Skeleton lines={3} label="Loading installed texture packs" />}
          {installed && installed.length === 0 && (
            <div className="empty">
              <DownloadIcon />
              <h2>No texture packs installed</h2>
              <p className="muted small">
                Install one from Browse packs. Packs are kept apart from mods, and Maple only lists the ones in this
                version's resourcepacks folder.
              </p>
              <button type="button" className="btn btn-small" onClick={() => setTab("browse")}>
                Browse packs
              </button>
            </div>
          )}
          {installed && installed.length > 0 && (
            <ul className="pack-installed-list">
              {installed.map((pack) => (
                <li key={pack.fileName} className={`pack-installed-item ${pack.enabled ? "is-on" : ""}`}>
                  <span className="pack-installed-icon" aria-hidden="true">
                    {pack.icon ? <img src={pack.icon} alt="" width={36} height={36} /> : pack.fileName.slice(0, 1).toUpperCase()}
                  </span>
                  <div className="pack-installed-body">
                    <p className="pack-installed-name">{pack.fileName}</p>
                    <p className="muted small">{pack.description ?? "No description in this pack."}</p>
                    <p className="muted small">{packMetaLine(pack, formatFileSize(pack.size))}</p>
                  </div>
                  <div className="pack-installed-actions">
                    <button
                      type="button"
                      role="switch"
                      aria-checked={pack.enabled}
                      aria-label={`${pack.enabled ? "Switch off" : "Switch on"} ${pack.fileName}`}
                      className="toggle"
                      disabled={busyFile !== null}
                      onClick={() => void toggle(pack)}
                    />
                    <button
                      type="button"
                      className={`icon-btn icon-btn-danger ${confirmRemove === pack.fileName ? "confirm" : ""}`.trim()}
                      aria-label={confirmRemove === pack.fileName ? `Confirm removing ${pack.fileName}` : `Remove ${pack.fileName}`}
                      title={confirmRemove === pack.fileName ? "Click again to remove" : "Remove"}
                      disabled={busyFile !== null}
                      onClick={() => void remove(pack)}
                    >
                      <TrashIcon />
                    </button>
                  </div>
                </li>
              ))}
            </ul>
          )}
          <p className="muted small">
            Switching a pack on changes Minecraft's own options.txt, so it applies the next time the game starts.
            Removing a pack never touches your mods.
          </p>
        </section>
      )}

    </div>
  );
}
