import { useMemo, useState } from "react";
import { api, errorMessage } from "../api/client";
import type { InstanceView } from "../api/types";
import {
  CONTEXTUAL_ACCENTS,
  collectAllTags,
  getInstanceMeta,
  toggleInstanceFavorite,
  updateInstanceMeta,
  useInstanceMetaMap,
} from "../core/instanceMeta";
import { formatPlaytime, lastPlayedText } from "../core/instances";
import {
  createInstanceSnapshot,
  deleteInstanceSnapshot,
  diffSnapshotAgainstInstance,
  generateShareCode,
  parseShareCode,
  useInstanceSnapshots,
  verifySnapshotIntegrity,
  type InstanceSnapshot,
} from "../core/snapshots";
import type { AppData } from "../hooks/useAppData";
import { Badge, Banner } from "./ui";

type ToolsTab = "dashboard" | "metadata" | "snapshots" | "share";

export function InstanceLibraryTools({
  data,
  onEditInstance,
}: {
  data: AppData;
  onEditInstance: (id: string) => void;
}) {
  const instances = data.instances.status === "ready" ? data.instances.data : [];
  const selected = data.selection.instance;
  const metaMap = useInstanceMetaMap();
  const snapshots = useInstanceSnapshots();

  const [tab, setTab] = useState<ToolsTab>("dashboard");
  const [search, setSearch] = useState("");
  const [tagFilter, setTagFilter] = useState("");
  const [onlyFavs, setOnlyFavs] = useState(false);

  // Metadata form
  const activeMeta = getInstanceMeta(selected?.id);
  const [descDraft, setDescDraft] = useState("");
  const [tagsDraft, setTagsDraft] = useState("");
  const [notesDraft, setNotesDraft] = useState("");
  const [metaSaved, setMetaSaved] = useState<string | null>(null);

  // Snapshot form
  const [snapLabel, setSnapLabel] = useState("");
  const [diffSnapId, setDiffSnapId] = useState<string | null>(null);
  const [snapNotice, setSnapNotice] = useState<{ tone: "good" | "bad"; text: string } | null>(null);

  // Share code form
  const [generatedCode, setGeneratedCode] = useState("");
  const [importInput, setImportInput] = useState("");
  const [importError, setImportError] = useState<string | null>(null);
  const [copyDone, setCopyDone] = useState(false);
  const [importing, setImporting] = useState(false);

  const allTags = useMemo(() => collectAllTags(metaMap), [metaMap]);

  const filteredInstances = useMemo(() => {
    const q = search.trim().toLowerCase();
    return instances.filter((inst) => {
      const m = metaMap[inst.id];
      if (onlyFavs && !m?.favorite) return false;
      if (tagFilter && !m?.tags.includes(tagFilter)) return false;
      if (!q) return true;
      return `${inst.name} ${inst.minecraft} ${inst.loader} ${(m?.tags ?? []).join(" ")} ${m?.description ?? ""}`
        .toLowerCase()
        .includes(q);
    });
  }, [instances, metaMap, onlyFavs, tagFilter, search]);

  const instanceSnapshots = useMemo(
    () => (selected ? snapshots.filter((s) => s.instanceId === selected.id) : snapshots),
    [snapshots, selected],
  );

  const parsedShare = useMemo(() => {
    if (!importInput.trim()) return null;
    return parseShareCode(importInput);
  }, [importInput]);

  const loadMetaIntoDraft = (inst: InstanceView | null) => {
    if (!inst) return;
    const m = getInstanceMeta(inst.id);
    setDescDraft(m.description);
    setTagsDraft(m.tags.join(", "));
    setNotesDraft(m.notes);
    setMetaSaved(null);
  };

  const handleSaveMeta = () => {
    if (!selected) return;
    const tags = tagsDraft
      .split(",")
      .map((s) => s.trim())
      .filter(Boolean);
    updateInstanceMeta(selected.id, {
      description: descDraft,
      tags,
      notes: notesDraft,
    });
    setMetaSaved(`Saved details for “${selected.name}”.`);
  };

  const handleCreateSnapshot = () => {
    if (!selected) return;
    const m = metaMap[selected.id];
    const snap = createInstanceSnapshot(
      selected,
      snapLabel.trim() || `Before changes (${new Date().toLocaleDateString()})`,
      { tags: m?.tags, description: m?.description },
    );
    setSnapLabel("");
    setSnapNotice({ tone: "good", text: `Created snapshot “${snap.label}” (${snap.sizeBytes} bytes, hash ${snap.integrityHash.slice(0, 8)}).` });
  };

  const handleRestoreSnapshot = async (snap: InstanceSnapshot) => {
    const target = instances.find((i) => i.id === snap.instanceId);
    if (!target) {
      setSnapNotice({ tone: "bad", text: "The original instance for this snapshot no longer exists." });
      return;
    }
    if (!verifySnapshotIntegrity(snap)) {
      setSnapNotice({ tone: "bad", text: "Snapshot integrity check failed — restore cancelled to protect your instance." });
      return;
    }
    try {
      await api.saveInstance({
        id: target.id,
        name: snap.payload.name,
        minecraft: snap.payload.minecraft,
        loader: snap.payload.loader,
        loaderVersion: snap.payload.loaderVersion,
        icon: snap.payload.icon,
        javaPath: target.javaPath,
        memoryMb: snap.payload.memoryMb,
        gameDir: target.customGameDir ? target.gameDir : null,
        jvmArgs: snap.payload.jvmArgs,
        lastPlayed: target.lastPlayed,
        clonedFrom: target.clonedFrom,
      });
      updateInstanceMeta(target.id, {
        tags: snap.payload.tags,
        description: snap.payload.description,
      });
      data.reloadInstances();
      setSnapNotice({
        tone: "good",
        text: `Restored configuration from “${snap.label}”. Worlds and mod files were not deleted.`,
      });
    } catch (e) {
      setSnapNotice({ tone: "bad", text: errorMessage(e) });
    }
  };

  const handleGenerateShare = () => {
    if (!selected) return;
    const m = metaMap[selected.id];
    const code = generateShareCode(selected, { tags: m?.tags, description: m?.description });
    setGeneratedCode(code);
    setCopyDone(false);
  };

  const handleCopyShare = () => {
    if (!generatedCode) return;
    void Promise.resolve(navigator.clipboard?.writeText(generatedCode))
      .then(() => setCopyDone(true))
      .catch(() => {});
  };

  const handleImportShare = async () => {
    if (!parsedShare?.ok) return;
    setImporting(true);
    setImportError(null);
    try {
      const p = parsedShare.payload;
      const id = `shared-${Date.now().toString(36)}-${Math.random().toString(36).slice(2, 6)}`;
      const created = await api.saveInstance({
        id,
        name: p.label,
        minecraft: p.minecraft,
        loader: p.loader,
        loaderVersion: p.loaderVersion,
        icon: 0,
        javaPath: null,
        memoryMb: p.memoryMb,
        gameDir: null,
        jvmArgs: p.jvmArgs,
        lastPlayed: 0,
        clonedFrom: null,
      });
      if (p.tags.length > 0 || p.description) {
        updateInstanceMeta(created.id, { tags: p.tags, description: p.description });
      }
      data.reloadInstances();
      data.selection.selectInstance(created);
      setImportInput("");
      setSnapNotice({ tone: "good", text: `Imported “${created.name}” from verified share code.` });
    } catch (e) {
      setImportError(errorMessage(e));
    } finally {
      setImporting(false);
    }
  };

  return (
    <section className="eco-panel" aria-label="Instance ecosystem tools">
      <div className="eco-panel-head">
        <div>
          <span className="section-kicker">LIBRARY WORKSPACE</span>
          <h2 className="eco-panel-title">Dashboard, Profiles, Snapshots &amp; Share Codes</h2>
        </div>
        <div className="seg" role="tablist" aria-label="Library tool views">
          {(
            [
              ["dashboard", "Dashboard"],
              ["metadata", "Profile & Theme"],
              ["snapshots", `Snapshots (${snapshots.length})`],
              ["share", "Share Codes"],
            ] as const
          ).map(([id, label]) => (
            <button
              key={id}
              type="button"
              role="tab"
              aria-selected={tab === id}
              className={tab === id ? "seg-on" : ""}
              onClick={() => {
                setTab(id);
                if (id === "metadata") loadMetaIntoDraft(selected);
              }}
            >
              {label}
            </button>
          ))}
        </div>
      </div>

      {snapNotice && (
        <Banner tone={snapNotice.tone} title={snapNotice.tone === "good" ? "Updated" : "Action stopped"}>
          {snapNotice.text}
        </Banner>
      )}

      {tab === "dashboard" && (
        <div className="eco-tab-body">
          <div className="eco-toolbar">
            <input
              type="search"
              className="input"
              placeholder="Filter instances by name, version, tag…"
              value={search}
              onChange={(e) => setSearch(e.target.value)}
            />
            {allTags.length > 0 && (
              <select
                className="input"
                aria-label="Filter by tag"
                value={tagFilter}
                onChange={(e) => setTagFilter(e.target.value)}
              >
                <option value="">All tags</option>
                {allTags.map((tag) => (
                  <option key={tag} value={tag}>
                    #{tag}
                  </option>
                ))}
              </select>
            )}
            <button
              type="button"
              className={`btn btn-small ${onlyFavs ? "btn-primary" : ""}`.trim()}
              onClick={() => setOnlyFavs((v) => !v)}
              aria-pressed={onlyFavs}
            >
              {onlyFavs ? "★ Favorites only" : "☆ Favorites"}
            </button>
          </div>

          {filteredInstances.length === 0 ? (
            <p className="muted small">No instances match your current filter.</p>
          ) : (
            <div className="eco-table-wrap">
              <table className="eco-table">
                <thead>
                  <tr>
                    <th>Instance</th>
                    <th>Version</th>
                    <th>Loader</th>
                    <th>Mods</th>
                    <th>Playtime</th>
                    <th>Last played</th>
                    <th>Actions</th>
                  </tr>
                </thead>
                <tbody>
                  {filteredInstances.map((inst) => {
                    const m = metaMap[inst.id];
                    const isCurrent = selected?.id === inst.id;
                    return (
                      <tr key={inst.id} className={isCurrent ? "is-current" : ""}>
                        <td>
                          <div className="eco-inst-cell">
                            <button
                              type="button"
                              className="eco-star-btn"
                              aria-label={m?.favorite ? `Unfavorite ${inst.name}` : `Favorite ${inst.name}`}
                              onClick={() => toggleInstanceFavorite(inst.id)}
                            >
                              {m?.favorite ? "★" : "☆"}
                            </button>
                            <div>
                              <strong>{inst.name}</strong>
                              {m?.tags && m.tags.length > 0 && (
                                <div className="eco-tag-row">
                                  {m.tags.map((tag) => (
                                    <span key={tag} className="eco-tag">
                                      #{tag}
                                    </span>
                                  ))}
                                </div>
                              )}
                            </div>
                          </div>
                        </td>
                        <td className="mono">{inst.minecraft}</td>
                        <td>
                          <Badge tone={inst.loader === "fabric" ? "info" : "neutral"}>
                            {inst.loader === "fabric" ? "Fabric" : "Vanilla"}
                          </Badge>
                        </td>
                        <td className="mono">{inst.modCount}</td>
                        <td className="mono">{formatPlaytime(inst.playTimeMs ?? 0)}</td>
                        <td className="muted small">{lastPlayedText(inst.lastPlayed)}</td>
                        <td>
                          <div className="row" style={{ gap: 6 }}>
                            <button
                              type="button"
                              className="btn btn-small"
                              onClick={() => data.selection.selectInstance(inst)}
                            >
                              {isCurrent ? "Selected" : "Select"}
                            </button>
                            <button
                              type="button"
                              className="btn btn-small"
                              onClick={() => onEditInstance(inst.id)}
                            >
                              Edit
                            </button>
                          </div>
                        </td>
                      </tr>
                    );
                  })}
                </tbody>
              </table>
            </div>
          )}
        </div>
      )}

      {tab === "metadata" && (
        <div className="eco-tab-body">
          {!selected ? (
            <p className="muted small">Select an instance first to customize its profile, tags, notes, and contextual Home accent.</p>
          ) : (
            <div className="eco-meta-form">
              <div className="eco-field">
                <label className="eco-field-label" htmlFor="eco-meta-desc">
                  Description for “{selected.name}”
                </label>
                <input
                  id="eco-meta-desc"
                  type="text"
                  className="input"
                  placeholder="Short summary shown on the Home console"
                  maxLength={180}
                  value={descDraft}
                  onChange={(e) => setDescDraft(e.target.value)}
                />
              </div>
              <div className="eco-field">
                <label className="eco-field-label" htmlFor="eco-meta-tags">
                  Tags (comma separated)
                </label>
                <input
                  id="eco-meta-tags"
                  type="text"
                  className="input"
                  placeholder="pvp, survival, smp, recording"
                  value={tagsDraft}
                  onChange={(e) => setTagsDraft(e.target.value)}
                />
              </div>
              <div className="eco-field">
                <label className="eco-field-label" htmlFor="eco-meta-notes">
                  Notes
                </label>
                <textarea
                  id="eco-meta-notes"
                  className="input eco-textarea"
                  rows={3}
                  maxLength={800}
                  placeholder="Server IPs, mod notes, shader reminders…"
                  value={notesDraft}
                  onChange={(e) => setNotesDraft(e.target.value)}
                />
              </div>
              <div className="eco-field">
                <span className="eco-field-label">Contextual Home Accent (this instance only)</span>
                <div className="eco-accent-row">
                  {CONTEXTUAL_ACCENTS.map((accent) => {
                    const active = activeMeta.accentHex === accent.hex;
                    return (
                      <button
                        key={accent.id}
                        type="button"
                        className={`eco-accent-btn ${active ? "is-active" : ""}`.trim()}
                        aria-pressed={active}
                        onClick={() => updateInstanceMeta(selected.id, { accentHex: accent.hex })}
                      >
                        <span
                          className="eco-accent-swatch"
                          style={{ background: accent.hex ?? "#E25303" }}
                          aria-hidden="true"
                        />
                        {accent.label}
                      </button>
                    );
                  })}
                </div>
              </div>
              <div className="row" style={{ gap: 10, alignItems: "center" }}>
                <button type="button" className="btn btn-primary" onClick={handleSaveMeta}>
                  Save profile details
                </button>
                {metaSaved && <span className="muted small">{metaSaved}</span>}
              </div>
            </div>
          )}
        </div>
      )}

      {tab === "snapshots" && (
        <div className="eco-tab-body">
          <div className="eco-toolbar">
            <input
              type="text"
              className="input"
              placeholder={selected ? `Snapshot label for “${selected.name}”` : "Select an instance to create a snapshot"}
              value={snapLabel}
              disabled={!selected}
              onChange={(e) => setSnapLabel(e.target.value)}
            />
            <button type="button" className="btn btn-primary" disabled={!selected} onClick={handleCreateSnapshot}>
              Create snapshot
            </button>
          </div>
          <p className="muted small">
            Snapshots store a checksummed backup of instance settings (Minecraft version, loader, RAM, JVM flags, tags, and mod count metadata). Worlds and mod files are never deleted on restore.
          </p>
          {instanceSnapshots.length === 0 ? (
            <p className="muted small">No snapshots saved yet.</p>
          ) : (
            <ul className="eco-snap-list">
              {instanceSnapshots.map((snap) => {
                const target = instances.find((i) => i.id === snap.instanceId);
                const valid = verifySnapshotIntegrity(snap);
                const diffs = target && diffSnapId === snap.id ? diffSnapshotAgainstInstance(snap, target) : null;
                return (
                  <li key={snap.id} className="eco-snap-card">
                    <div className="eco-snap-head">
                      <div>
                        <strong>{snap.label}</strong>
                        <p className="muted small mono">
                          {snap.payload.minecraft} ({snap.payload.loader}) · {snap.sizeBytes} B · hash {snap.integrityHash.slice(0, 8)} ·{" "}
                          {valid ? "Integrity OK" : "Checksum mismatch"}
                        </p>
                      </div>
                      <div className="row" style={{ gap: 6 }}>
                        <button
                          type="button"
                          className="btn btn-small"
                          onClick={() => setDiffSnapId(diffSnapId === snap.id ? null : snap.id)}
                        >
                          {diffSnapId === snap.id ? "Hide diff" : "Compare"}
                        </button>
                        <button
                          type="button"
                          className="btn btn-small btn-primary"
                          disabled={!target || !valid}
                          onClick={() => void handleRestoreSnapshot(snap)}
                        >
                          Restore config
                        </button>
                        <button
                          type="button"
                          className="btn btn-small"
                          onClick={() => deleteInstanceSnapshot(snap.id)}
                        >
                          Delete
                        </button>
                      </div>
                    </div>
                    {diffs && (
                      <div className="eco-diff-box">
                        {diffs.length === 0 ? (
                          <span className="muted small">No differences from current instance configuration.</span>
                        ) : (
                          <ul className="eco-diff-list">
                            {diffs.map((d) => (
                              <li key={d.field} className="mono small">
                                <strong>{d.field}:</strong> {d.before} → {d.after}
                              </li>
                            ))}
                          </ul>
                        )}
                      </div>
                    )}
                  </li>
                );
              })}
            </ul>
          )}
        </div>
      )}

      {tab === "share" && (
        <div className="eco-tab-body eco-share-grid">
          <div className="eco-share-box">
            <h3>Export Share Code</h3>
            <p className="muted small">
              Share a checksum-verified <code className="mono">MAPLE1:</code> instance preset with friends. Contains configuration metadata only — never credentials, worlds, or scripts.
            </p>
            <button type="button" className="btn btn-primary" disabled={!selected} onClick={handleGenerateShare}>
              {selected ? `Generate for “${selected.name}”` : "Select an instance first"}
            </button>
            {generatedCode && (
              <div className="eco-code-out">
                <textarea className="input mono" rows={3} readOnly value={generatedCode} aria-label="Generated share code" />
                <button type="button" className="btn btn-small" onClick={handleCopyShare}>
                  {copyDone ? "Copied!" : "Copy share code"}
                </button>
              </div>
            )}
          </div>
          <div className="eco-share-box">
            <h3>Import Share Code</h3>
            <p className="muted small">
              Paste a <code className="mono">MAPLE1:</code> code to verify integrity and preview settings before creating an instance.
            </p>
            <textarea
              className="input mono"
              rows={3}
              placeholder="MAPLE1:..."
              value={importInput}
              onChange={(e) => {
                setImportInput(e.target.value);
                setImportError(null);
              }}
              aria-label="Paste share code"
            />
            {parsedShare && !parsedShare.ok && (
              <p className="muted small" style={{ color: "#f87171" }}>{parsedShare.error}</p>
            )}
            {parsedShare?.ok && (
              <div className="eco-share-preview">
                <p className="small">
                  <strong>{parsedShare.payload.label}</strong> · Minecraft{" "}
                  <span className="mono">{parsedShare.payload.minecraft}</span> ·{" "}
                  {parsedShare.payload.loader} · {parsedShare.payload.memoryMb} MB RAM
                </p>
                <p className="muted small mono">Integrity verified ({parsedShare.hash.slice(0, 8)})</p>
                <button
                  type="button"
                  className="btn btn-primary btn-small"
                  disabled={importing}
                  onClick={() => void handleImportShare()}
                >
                  {importing ? "Creating instance…" : "Create instance from code"}
                </button>
              </div>
            )}
            {importError && <p className="muted small" style={{ color: "#f87171" }}>{importError}</p>}
          </div>
        </div>
      )}
    </section>
  );
}
