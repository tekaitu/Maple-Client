import { useEffect, useMemo, useState } from "react";
import { api, errorMessage } from "../../api/client";
import type { ModDependencyInfo, ModDetails, ModInstallPlan, ModVersion } from "../../api/types";
import { categoryLabel, libraryCache, libraryPicture, nameList, sideText, timeAgo } from "../../core/library";
import {
  evaluateModVersionCompatibility,
  formatDownloads,
  formatFileSize,
  sortModVersionsForTarget,
  type ModCompatibilityTarget,
} from "../../core/mods";
import type { JobMessage } from "../../hooks/useModJobs";
import { Icon } from "../Icon";
import { Skeleton } from "../ui";
import { ProjectIcon } from "./LibraryCard";
import { LibraryDialog } from "./LibraryDialog";
import { Markdown } from "./Markdown";

export interface DetailsTarget {
  id: string;
  title: string;
  iconUrl: string | null;
  author?: string;
  description?: string;
}

export interface InstalledCopy {
  fileName: string;
  versionId: string | null;
  versionName: string | null;
  off: boolean;
  update: ModVersion | null;
  neededBy: string[];
  problems: string[];
}

type Tab = "about" | "versions";

/** Loads something once per key, from the library's cache when it is there. */
function useCached<T>(key: string | null, load: () => Promise<T>): { data: T | null; error: string | null; retry: () => void } {
  const [state, setState] = useState<{ key: string | null; data: T | null; error: string | null }>({ key: null, data: null, error: null });
  const [attempt, setAttempt] = useState(0);
  useEffect(() => {
    if (!key) return;
    const kept = libraryCache.get(key) as T | null;
    if (kept) {
      setState({ key, data: kept, error: null });
      return;
    }
    let current = true;
    setState({ key, data: null, error: null });
    Promise.resolve()
      .then(load)
      .then((data) => {
        if (data) libraryCache.set(key, data);
        if (current) setState({ key, data: data ?? null, error: data ? null : "Nothing came back." });
      })
      .catch((e: unknown) => current && setState({ key, data: null, error: errorMessage(e) }));
    return () => {
      current = false;
    };
    // `load` only depends on what is in the key.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [key, attempt]);
  const fresh = state.key === key;
  return { data: fresh ? state.data : null, error: fresh ? state.error : null, retry: () => setAttempt((n) => n + 1) };
}

/**
 * Everything about one mod or shader before installing it: what it is, whether it fits this
 * instance, what else an install brings along, and every published version.
 */
export function ModDetailsDialog({
  target,
  kind,
  compat,
  installed,
  blocked,
  canPlan,
  profileId,
  working,
  message,
  initialTab = "about",
  onInstall,
  onRemove,
  onOpenProject,
  onBack,
  onClose,
}: {
  target: DetailsTarget;
  kind: "mod" | "shader";
  compat: ModCompatibilityTarget;
  installed: InstalledCopy | null;
  /** Why nothing can be installed right now, whatever the mod is. */
  blocked: string | null;
  /** Whether there is an instance the plan can be worked out for. */
  canPlan: boolean;
  profileId: string | undefined;
  working: boolean;
  message: JobMessage | null;
  initialTab?: Tab;
  /** Without a version the newest fitting one is taken. */
  onInstall: (version?: ModVersion) => void;
  onRemove: () => void;
  onOpenProject: (project: ModDependencyInfo) => void;
  onBack?: () => void;
  onClose: () => void;
}) {
  const mc = compat.minecraft;
  const [tab, setTab] = useState<Tab>(initialTab);
  const [picture, setPicture] = useState<number | null>(null);
  const [confirming, setConfirming] = useState(false);
  const info = useCached<ModDetails>(`details|${kind}|${mc}|${target.id}`, () => api.modDetails(target.id, mc, kind));
  const versions = useCached<ModVersion[]>(tab === "versions" ? `versions|${target.id}` : null, () => api.allModVersions(target.id));
  const [plan, setPlan] = useState<ModInstallPlan | null>(null);
  const details = info.data;

  useEffect(() => {
    setTab(initialTab);
    setPicture(null);
    setConfirming(false);
  }, [target.id, initialTab]);

  // The plan depends on what is installed, so it is never kept.
  const latestId = details?.latest?.id ?? null;
  const planned = kind === "mod" && canPlan && !installed && latestId !== null && !working;
  useEffect(() => {
    setPlan(null);
    if (!planned) return;
    let current = true;
    Promise.resolve()
      .then(() => api.modInstallPlan(target.id, null, mc, profileId))
      .then((next) => current && setPlan(next ?? null))
      .catch(() => undefined);
    return () => {
      current = false;
    };
  }, [planned, target.id, mc, profileId]);

  const fits = details ? details.latest !== null : null;
  const conflicts = plan?.conflicts ?? [];
  const extra = plan?.items.filter((i) => i.required) ?? [];
  const reason =
    blocked ?? (fits === false ? `There is no version for Minecraft ${mc}${kind === "mod" ? " with Fabric" : ""}.` : (conflicts[0] ?? null));
  const requires = details?.dependencies.filter((d) => d.kind === "required") ?? [];
  const optional = details?.dependencies.filter((d) => d.kind === "optional") ?? [];
  const against = details?.dependencies.filter((d) => d.kind === "incompatible") ?? [];
  const sides = kind === "mod" ? sideText(details?.clientSide, details?.serverSide) : null;
  const total = (details?.fileSize ?? 0) + extra.reduce((sum, i) => sum + (i.size ?? 0), 0);

  const projects = (list: ModDependencyInfo[]) => (
    <ul className="ml-links">
      {list.map((d) => (
        <li key={d.projectId}>
          <button type="button" onClick={() => onOpenProject(d)}>
            <ProjectIcon title={d.title} url={d.iconUrl} size={24} />
            <span>{d.title}</span>
          </button>
        </li>
      ))}
    </ul>
  );

  return (
    <LibraryDialog label={target.title} className="ml-details" onClose={onClose}>
      <header className="ml-details__head">
        <ProjectIcon title={target.title} url={details?.iconUrl ?? target.iconUrl} size={64} />
        <div className="ml-details__name">
          {onBack && (
            <button type="button" className="ml-back" onClick={onBack}>
              ← Back
            </button>
          )}
          <h2>{details?.title || target.title}</h2>
          <p>
            {(details?.author || target.author) && <span>by {details?.author || target.author}</span>}
            {details && (
              <>
                <span>
                  <Icon name="download" /> {formatDownloads(details.downloads)}
                </span>
                <span>
                  <Icon name="star" /> {formatDownloads(details.followers)}
                </span>
              </>
            )}
          </p>
        </div>
        <div className="ml-details__actions">
          {installed ? (
            <>
              {installed.update ? (
                <button type="button" className="btn btn-primary" disabled={working || blocked !== null} onClick={() => onInstall(installed.update ?? undefined)}>
                  <Icon name="update" /> {working ? "Updating…" : "Update"}
                </button>
              ) : (
                <span className="ml-here">
                  <Icon name="check" /> {installed.off ? "Installed, switched off" : "Installed"}
                </span>
              )}
              <button
                type="button"
                className="btn"
                disabled={working}
                onClick={() => (installed.neededBy.length > 0 && !confirming ? setConfirming(true) : onRemove())}
              >
                <Icon name="delete" /> {confirming ? "Remove anyway" : "Remove"}
              </button>
            </>
          ) : (
            <button type="button" className="btn btn-primary" disabled={working || reason !== null || !details} onClick={() => onInstall()}>
              <Icon name="download" /> {working ? "Installing…" : "Install"}
            </button>
          )}
          <button type="button" className="icon-btn" aria-label="Close" onClick={onClose}>
            <Icon name="close" />
          </button>
        </div>
      </header>

      {(message || confirming || (!installed && reason) || (installed && installed.problems.length > 0)) && (
        <div className="ml-details__notes">
          {message && (
            <p className={`ml-note is-${message.tone}`} role={message.tone === "bad" ? "alert" : "status"}>
              <Icon name="warning" /> <span>{message.text}</span>
            </p>
          )}
          {confirming && installed && (
            <p className="ml-note is-warn" role="alert">
              <Icon name="warning" />
              <span>
                {nameList(installed.neededBy)} {installed.neededBy.length === 1 ? "needs" : "need"} this mod and will stop working without it.
              </span>
            </p>
          )}
          {!installed && !message && reason && (
            <p className="ml-note is-warn" role="status">
              <Icon name="warning" /> <span>{reason}</span>
            </p>
          )}
          {installed?.problems.map((p) => (
            <p key={p} className="ml-note is-warn">
              <Icon name="warning" /> <span>{p}</span>
            </p>
          ))}
        </div>
      )}

      <div className="ml-tabs" role="tablist" aria-label="About this project">
        {(["about", "versions"] as const).map((id) => (
          <button key={id} type="button" role="tab" aria-selected={tab === id} className={tab === id ? "is-on" : ""} onClick={() => setTab(id)}>
            {id === "about" ? "About" : "Versions"}
          </button>
        ))}
      </div>

      {tab === "about" ? (
        <div className="ml-details__body" key={target.id}>
          <div className="ml-details__main">
            {info.error && (
              <div className="ml-empty" role="alert">
                <p>{info.error}</p>
                <button type="button" className="btn btn-small" onClick={info.retry}>
                  Try again
                </button>
              </div>
            )}
            {!details && !info.error && <Skeleton lines={6} label={`Loading ${target.title}`} />}
            {details && (
              <>
                {details.gallery.length > 0 && (
                  <div className="ml-pictures">
                    {details.gallery.map((g, i) => (
                      <button
                        key={g.url}
                        type="button"
                        aria-label={g.title ? `Show “${g.title}”` : `Show picture ${i + 1}`}
                        aria-expanded={picture === i}
                        onClick={() => setPicture(picture === i ? null : i)}
                      >
                        <img src={libraryPicture(g.url, 256)} alt="" loading="lazy" decoding="async" referrerPolicy="no-referrer" />
                      </button>
                    ))}
                  </div>
                )}
                {picture !== null && details.gallery[picture] && (
                  <img
                    className="ml-picture"
                    src={libraryPicture(details.gallery[picture].url)}
                    alt={details.gallery[picture].title ?? `${details.title} picture ${picture + 1}`}
                    referrerPolicy="no-referrer"
                  />
                )}
                <p className="ml-lead">{details.description}</p>
                <Markdown source={details.body} />
              </>
            )}
          </div>
          {details && (
            <aside className="ml-facts" aria-label="Facts">
              <section>
                <h3>For this instance</h3>
                <p className={`ml-fit ${fits ? "is-good" : "is-bad"}`}>
                  {fits ? <Icon name="check" /> : <Icon name="warning" />}
                  <span>
                    {fits
                      ? `Fits Minecraft ${mc}${kind === "mod" ? " with Fabric" : ""}`
                      : `No version for Minecraft ${mc}${kind === "mod" ? " with Fabric" : ""}`}
                  </span>
                </p>
                {installed?.versionName && <p>Installed: {installed.versionName}</p>}
                {details.latest && (!installed || installed.update) && (
                  <p>
                    {installed ? "New" : "Version"}: {details.latest.name}
                    {details.latest.versionType !== "release" && ` (${details.latest.versionType})`}
                  </p>
                )}
                {sides && <p>{sides}</p>}
              </section>
              {!installed && (extra.length > 0 || (plan?.enable.length ?? 0) > 0) && (
                <section>
                  <h3>Also installs</h3>
                  <ul className="ml-plan">
                    {extra.map((i) => (
                      <li key={i.projectId}>
                        <span>{i.title}</span>
                        {i.size !== null && <small>{formatFileSize(i.size)}</small>}
                      </li>
                    ))}
                    {plan?.enable.map((name) => (
                      <li key={name}>
                        <span>{name}</span>
                        <small>switches on</small>
                      </li>
                    ))}
                  </ul>
                </section>
              )}
              {requires.length > 0 && extra.length === 0 && (
                <section>
                  <h3>Needs</h3>
                  {projects(requires)}
                </section>
              )}
              {optional.length > 0 && (
                <section>
                  <h3>Works well with</h3>
                  {projects(optional)}
                </section>
              )}
              {against.length > 0 && (
                <section>
                  <h3>Does not work with</h3>
                  {projects(against)}
                </section>
              )}
              <section>
                <h3>Details</h3>
                {total > 0 && !installed && <p>Download: {formatFileSize(total)}</p>}
                {details.updated && <p>Updated {timeAgo(details.updated)}</p>}
                {details.license && <p>Licence: {details.license}</p>}
                {details.categories.length > 0 && <p>{details.categories.map(categoryLabel).join(", ")}</p>}
                <button type="button" className="link-inline ml-outside" onClick={() => void api.openModPage(kind, target.id).catch(() => undefined)}>
                  <Icon name="external" /> Open on Modrinth
                </button>
              </section>
            </aside>
          )}
        </div>
      ) : (
        <VersionList
          versions={versions.data}
          error={versions.error}
          onRetry={versions.retry}
          kind={kind}
          compat={compat}
          installed={installed}
          busy={working}
          blocked={blocked}
          onPick={onInstall}
        />
      )}
    </LibraryDialog>
  );
}

const FIRST_VERSIONS = 40;

function VersionList({
  versions,
  error,
  onRetry,
  kind,
  compat,
  installed,
  busy,
  blocked,
  onPick,
}: {
  versions: ModVersion[] | null;
  error: string | null;
  onRetry: () => void;
  kind: "mod" | "shader";
  compat: ModCompatibilityTarget;
  installed: InstalledCopy | null;
  busy: boolean;
  blocked: string | null;
  onPick: (version: ModVersion) => void;
}) {
  const [all, setAll] = useState(false);
  const [shown, setShown] = useState(FIRST_VERSIONS);
  const rows = useMemo(
    () =>
      sortModVersionsForTarget(versions ?? [], compat).map((version) => {
        const judged = evaluateModVersionCompatibility(version, compat);
        // A shader is not loaded by Fabric, so only the Minecraft version counts.
        const compatible = kind === "shader" ? !version.gameVersions?.length || version.gameVersions.includes(compat.minecraft) : judged.compatible;
        return { version, compatible, reason: compatible ? null : judged.reason };
      }),
    [versions, compat, kind],
  );
  const fitting = rows.filter((r) => r.compatible).length;
  const list = all ? rows : rows.slice(0, fitting);

  if (error)
    return (
      <div className="ml-empty" role="alert">
        <p>{error}</p>
        <button type="button" className="btn btn-small" onClick={onRetry}>
          Try again
        </button>
      </div>
    );
  if (!versions) return <Skeleton lines={6} label="Loading versions" />;
  return (
    <div className="ml-versions">
      <div className="ml-versions__bar">
        <p>
          {fitting === 0
            ? `No version fits Minecraft ${compat.minecraft}${kind === "mod" ? " with Fabric" : ""}.`
            : `${fitting} of ${rows.length} versions fit Minecraft ${compat.minecraft}${kind === "mod" ? " with Fabric" : ""}.`}
        </p>
        {fitting < rows.length && (
          <button type="button" className="ml-chip" aria-pressed={all} onClick={() => setAll(!all)}>
            Show the others too
          </button>
        )}
      </div>
      <ul>
        {list.slice(0, shown).map(({ version, compatible, reason }) => {
          const here = installed?.versionId === version.id;
          return (
            <li key={version.id} className={compatible ? "" : "is-off"}>
              <div>
                <strong>{version.name}</strong>
                <span>
                  {version.versionType !== "release" && <em>{version.versionType}</em>}
                  {[timeAgo(version.published), `${formatDownloads(version.downloads)} downloads`].filter(Boolean).join(", ")}
                </span>
                {reason && <span>{reason}</span>}
              </div>
              {here ? (
                <span className="ml-here">
                  <Icon name="check" /> Installed
                </span>
              ) : kind === "mod" ? (
                <button
                  type="button"
                  className="btn btn-small"
                  disabled={!compatible || busy || blocked !== null}
                  title={reason ?? blocked ?? undefined}
                  aria-label={`${installed ? "Switch to" : "Install"} ${version.name}`}
                  onClick={() => onPick(version)}
                >
                  {installed ? "Switch" : "Install"}
                </button>
              ) : null}
            </li>
          );
        })}
      </ul>
      {list.length > shown && (
        <button type="button" className="btn btn-small" onClick={() => setShown(shown + 100)}>
          Show more
        </button>
      )}
    </div>
  );
}
