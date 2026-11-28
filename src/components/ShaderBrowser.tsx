import { FormEvent, useCallback, useEffect, useRef, useState } from "react";
import { api, errorMessage } from "../api/client";
import type { ModHit } from "../api/types";
import { DownloadIcon, SearchIcon, SparkIcon, SunIcon } from "./Icons";
import { Pagination } from "./Pagination";
import { Spinner } from "./ui";
import { MOD_SORTS, PAGE_SIZE, formatDownloads } from "../core/mods";

/**
 * Shaders from Modrinth. A shader is a zip in the instance's `shaderpacks`
 * folder; Iris (a Fabric mod) or OptiFine is what draws it, so the page can
 * install Iris too instead of pretending the zip alone changes the game.
 */
export function ShaderBrowser({
  version,
  profileId,
  onNeedInstance,
}: {
  version: string;
  profileId: string | undefined;
  onNeedInstance: (label: string) => void;
}) {
  const [query, setQuery] = useState("");
  const [hits, setHits] = useState<ModHit[] | null>(null);
  const [total, setTotal] = useState(0);
  const [page, setPage] = useState(1);
  const [sort, setSort] = useState("");
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState<string | null>(null);
  const [notice, setNotice] = useState<{ tone: "good" | "bad"; text: string } | null>(null);
  const mounted = useRef(true);

  useEffect(() => {
    mounted.current = true;
    return () => {
      mounted.current = false;
    };
  }, []);

  const search = useCallback(
    async (text: string, pageNo: number) => {
      setLoading(true);
      setError(null);
      try {
        const result = await api.searchShaders(text, version, (pageNo - 1) * PAGE_SIZE, sort || undefined);
        if (!mounted.current) return;
        setHits(result.hits);
        setTotal(result.total);
        setPage(pageNo);
      } catch (e) {
        if (!mounted.current) return;
        setError(errorMessage(e));
        setHits([]);
      } finally {
        if (mounted.current) setLoading(false);
      }
    },
    [version, sort],
  );

  useEffect(() => {
    setNotice(null);
    void search("", 1);
  }, [search]);

  const onSubmit = (e: FormEvent) => {
    e.preventDefault();
    void search(query, 1);
  };

  const install = async (hit: ModHit) => {
    if (!profileId) {
      onNeedInstance(hit.title);
      return;
    }
    setBusy(hit.id);
    setNotice(null);
    try {
      const file = await api.installShader(hit.id, version, profileId);
      if (!mounted.current) return;
      setNotice({
        tone: "good",
        text: `${hit.title} is in the instance's shaderpacks folder as ${file}. Choose it in Options → Video Settings → Shaders, once Iris is installed.`,
      });
    } catch (e) {
      if (mounted.current) setNotice({ tone: "bad", text: `${hit.title} could not be installed: ${errorMessage(e)}` });
    } finally {
      if (mounted.current) setBusy(null);
    }
  };

  const getIris = async () => {
    if (!profileId) {
      onNeedInstance("Iris");
      return;
    }
    setBusy("iris");
    setNotice(null);
    try {
      const report = await api.installMod("modrinth", "iris", version, profileId);
      if (!mounted.current) return;
      setNotice({
        tone: "good",
        text:
          report.installed.length > 0
            ? "Iris is installed. Start the game to pick a shader in Options → Video Settings → Shaders."
            : "Iris was already installed in this instance.",
      });
    } catch (e) {
      if (mounted.current) setNotice({ tone: "bad", text: `Iris could not be installed: ${errorMessage(e)}` });
    } finally {
      if (mounted.current) setBusy(null);
    }
  };

  const pages = Math.max(1, Math.ceil(total / PAGE_SIZE));

  return (
    <div className="shaders-browse">
      <div className="shader-note">
        <SunIcon />
        <p>
          Shaders need <strong>Iris</strong> (Fabric) or <strong>OptiFine</strong>. The file is put in this instance's
          shaderpacks folder; nothing is switched on for you.
        </p>
        <button type="button" className="btn btn-small" disabled={busy !== null} onClick={() => void getIris()}>
          <SparkIcon />
          {busy === "iris" ? "Installing Iris…" : "Install Iris"}
        </button>
      </div>

      {notice && (
        <p className={notice.tone === "bad" ? "error-text" : "muted small"} role={notice.tone === "bad" ? "alert" : undefined}>
          {notice.text}
        </p>
      )}

      <div className="browse-bar">
        <form className="search-box search-grow" onSubmit={onSubmit} role="search">
          <SearchIcon />
          <input
            type="text"
            aria-label="Search shaders"
            placeholder="Search shaders…"
            value={query}
            onChange={(e) => setQuery(e.target.value)}
          />
          <button type="submit" className="btn btn-primary btn-small" disabled={loading}>
            Search
          </button>
        </form>
        <label className="sort-pick">
          <span className="visually-hidden">Sort by</span>
          <select aria-label="Sort shaders by" value={sort} onChange={(e) => setSort(e.target.value)}>
            {MOD_SORTS.map((option) => (
              <option key={option.id} value={option.id}>
                {option.label}
              </option>
            ))}
          </select>
        </label>
      </div>

      {error && (
        <p className="error-text" role="alert">
          {error}
        </p>
      )}
      {loading && hits === null && <Spinner label="Searching shaders" />}
      {hits && hits.length === 0 && !loading && !error && (
        <p className="muted">No shaders found for Minecraft {version}.</p>
      )}
      {hits && hits.length > 0 && (
        <ul className={`mod-results ${loading ? "is-loading" : ""}`}>
          {hits.map((hit) => (
            <li key={hit.id} className="mod-card">
              <div className="mod-card-art" aria-hidden="true">
                {hit.iconUrl ? (
                  <img
                    className="mod-icon"
                    src={hit.iconUrl}
                    alt=""
                    loading="lazy"
                    width={72}
                    height={72}
                    referrerPolicy="no-referrer"
                  />
                ) : (
                  <span className="mod-icon mod-icon-empty">{hit.title.slice(0, 1).toUpperCase()}</span>
                )}
              </div>
              <div className="mod-body">
                <h3>{hit.title}</h3>
                <p className="mod-by">{hit.author ? `by ${hit.author}` : "\u00a0"}</p>
                <p className="mod-desc">{hit.description}</p>
              </div>
              <div className="mod-foot">
                <span className="mod-downloads">
                  <DownloadIcon />
                  {formatDownloads(hit.downloads)}
                  <span className="visually-hidden"> downloads</span>
                </span>
                <button
                  type="button"
                  className="btn btn-primary btn-small"
                  disabled={busy !== null}
                  aria-label={`Install ${hit.title}`}
                  onClick={() => void install(hit)}
                >
                  {busy === hit.id ? "Installing…" : "Install"}
                </button>
              </div>
            </li>
          ))}
        </ul>
      )}
      <Pagination page={page} pages={pages} onPage={(n) => void search(query, n)} />
    </div>
  );
}
