import { useEffect, useMemo, useState } from "react";
import { api, errorMessage } from "../api/client";
import type { InstanceView } from "../api/types";
import {
  CONTEXTUAL_ACCENTS,
  getInstanceMeta,
  updateInstanceMeta,
  useInstanceMetaMap,
} from "../core/instanceMeta";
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
import { useTranslation } from "../i18n";
import { Banner } from "./ui";

type ToolsTab = "metadata" | "snapshots" | "share";

export function InstanceLibraryTools({
  data,
}: {
  data: AppData;
}) {
  const { t } = useTranslation();
  const instances = data.instances.status === "ready" ? data.instances.data : [];
  const selected = data.selection.instance;
  const metaMap = useInstanceMetaMap();
  const snapshots = useInstanceSnapshots();

  const [tab, setTab] = useState<ToolsTab>("metadata");

  // Metadata form
  const activeMeta = getInstanceMeta(selected?.id);
  const [descDraft, setDescDraft] = useState("");
  const [tagsDraft, setTagsDraft] = useState("");
  const [notesDraft, setNotesDraft] = useState("");
  const [metaSaved, setMetaSaved] = useState<string | null>(null);

  // Snapshot form
  const [snapLabel, setSnapLabel] = useState("");
  const [diffSnapId, setDiffSnapId] = useState<string | null>(null);
  const [confirmRestoreId, setConfirmRestoreId] = useState<string | null>(null);
  const [confirmDeleteSnapId, setConfirmDeleteSnapId] = useState<string | null>(null);
  const [snapNotice, setSnapNotice] = useState<{ tone: "good" | "bad"; text: string } | null>(null);

  // Share code form
  const [generatedCode, setGeneratedCode] = useState("");
  const [importInput, setImportInput] = useState("");
  const [importError, setImportError] = useState<string | null>(null);
  const [copyState, setCopyState] = useState<"idle" | "ok" | "err">("idle");
  const [importing, setImporting] = useState(false);

  const loadMetaIntoDraft = (inst: InstanceView | null) => {
    if (!inst) {
      setDescDraft("");
      setTagsDraft("");
      setNotesDraft("");
      setMetaSaved(null);
      return;
    }
    const m = getInstanceMeta(inst.id);
    setDescDraft(m.description);
    setTagsDraft(m.tags.join(", "));
    setNotesDraft(m.notes);
    setMetaSaved(null);
  };

  // Sync draft automatically when switching the active instance.
  useEffect(() => {
    loadMetaIntoDraft(selected);
    setGeneratedCode("");
    setCopyState("idle");
    setConfirmRestoreId(null);
    setConfirmDeleteSnapId(null);
  }, [selected?.id]); // eslint-disable-line react-hooks/exhaustive-deps

  const instanceSnapshots = useMemo(
    () => (selected ? snapshots.filter((s) => s.instanceId === selected.id) : snapshots),
    [snapshots, selected],
  );

  const parsedShare = useMemo(() => {
    if (!importInput.trim()) return null;
    return parseShareCode(importInput);
  }, [importInput]);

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
    setMetaSaved(t("ecosystem.library.metaSaved", { name: selected.name }));
  };

  const handleCreateSnapshot = () => {
    if (!selected) return;
    const m = metaMap[selected.id];
    const snap = createInstanceSnapshot(
      selected,
      snapLabel.trim() || `${selected.name} (${new Date().toLocaleDateString()})`,
      { tags: m?.tags, description: m?.description },
    );
    setSnapLabel("");
    setSnapNotice({
      tone: "good",
      text: t("ecosystem.library.snapshotCreated", {
        label: snap.label,
        size: snap.sizeBytes,
        hash: snap.integrityHash.slice(0, 8),
      }),
    });
  };

  const handleRestoreSnapshot = async (snap: InstanceSnapshot) => {
    const target = instances.find((i) => i.id === snap.instanceId);
    setConfirmRestoreId(null);
    if (!target) {
      setSnapNotice({ tone: "bad", text: t("ecosystem.library.snapshotMissingTarget") });
      return;
    }
    if (!verifySnapshotIntegrity(snap)) {
      setSnapNotice({ tone: "bad", text: t("ecosystem.library.snapshotBadHash") });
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
        text: t("ecosystem.library.snapshotRestored", { label: snap.label }),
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
    setCopyState("idle");
  };

  const handleCopyShare = () => {
    if (!generatedCode) return;
    void Promise.resolve(navigator.clipboard?.writeText(generatedCode))
      .then(() => setCopyState("ok"))
      .catch(() => setCopyState("err"));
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
      setSnapNotice({ tone: "good", text: t("ecosystem.library.importedNotice", { name: created.name }) });
    } catch (e) {
      setImportError(errorMessage(e));
    } finally {
      setImporting(false);
    }
  };

  return (
    <section className="eco-panel" aria-label={t("ecosystem.library.title")}>
      <div className="eco-panel-head">
        <div>
          <h2 className="eco-panel-title">{t("ecosystem.library.title")}</h2>
        </div>
        <div className="seg" role="tablist" aria-label={t("ecosystem.library.title")}>
          {(
            [
              ["metadata", t("ecosystem.library.tabMetadata")],
              ["snapshots", t("ecosystem.library.tabSnapshots", { count: snapshots.length })],
              ["share", t("ecosystem.library.tabShare")],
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
        <Banner tone={snapNotice.tone} title={snapNotice.tone === "good" ? t("ecosystem.common.done") : t("ecosystem.common.cancel")}>
          {snapNotice.text}
        </Banner>
      )}

      {tab === "metadata" && (
        <div className="eco-tab-body">
          {!selected ? (
            <p className="muted small">{t("ecosystem.library.selectInstanceMeta")}</p>
          ) : (
            <form
              className="eco-meta-form"
              onSubmit={(e) => {
                e.preventDefault();
                handleSaveMeta();
              }}
            >
              <div className="eco-field">
                <label className="eco-field-label" htmlFor="eco-meta-desc">
                  {t("ecosystem.library.metaDescLabel", { name: selected.name })}
                </label>
                <input
                  id="eco-meta-desc"
                  type="text"
                  className="input"
                  placeholder={t("ecosystem.library.metaDescPlaceholder")}
                  maxLength={180}
                  value={descDraft}
                  onChange={(e) => setDescDraft(e.target.value)}
                />
              </div>
              <div className="eco-field">
                <label className="eco-field-label" htmlFor="eco-meta-tags">
                  {t("ecosystem.library.metaTagsLabel")}
                </label>
                <input
                  id="eco-meta-tags"
                  type="text"
                  className="input"
                  placeholder={t("ecosystem.library.metaTagsPlaceholder")}
                  value={tagsDraft}
                  onChange={(e) => setTagsDraft(e.target.value)}
                />
              </div>
              <div className="eco-field">
                <label className="eco-field-label" htmlFor="eco-meta-notes">
                  {t("ecosystem.library.metaNotesLabel")}
                </label>
                <textarea
                  id="eco-meta-notes"
                  className="input eco-textarea"
                  rows={3}
                  maxLength={800}
                  placeholder={t("ecosystem.library.metaNotesPlaceholder")}
                  value={notesDraft}
                  onChange={(e) => setNotesDraft(e.target.value)}
                />
              </div>
              <div className="eco-field">
                <span className="eco-field-label">{t("ecosystem.library.metaAccentLabel")}</span>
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
              <div className="row" style={{ gap: 10, alignItems: "center", flexWrap: "wrap" }}>
                <button type="submit" className="btn btn-primary">
                  {t("ecosystem.library.saveProfile")}
                </button>
                {metaSaved && (
                  <span className="eco-inline-notice" role="status">
                    {metaSaved}
                  </span>
                )}
              </div>
            </form>
          )}
        </div>
      )}

      {tab === "snapshots" && (
        <div className="eco-tab-body">
          <form
            className="eco-toolbar"
            onSubmit={(e) => {
              e.preventDefault();
              handleCreateSnapshot();
            }}
          >
            <input
              type="text"
              className="input"
              placeholder={
                selected
                  ? t("ecosystem.library.snapshotPlaceholder", { name: selected.name })
                  : t("ecosystem.library.snapshotNeedInstance")
              }
              value={snapLabel}
              disabled={!selected}
              onChange={(e) => setSnapLabel(e.target.value)}
            />
            <button type="submit" className="btn btn-primary" disabled={!selected}>
              {t("ecosystem.library.createSnapshot")}
            </button>
          </form>
          <p className="muted small">{t("ecosystem.library.snapshotHelp")}</p>
          {instanceSnapshots.length === 0 ? (
            <p className="muted small">{t("ecosystem.library.noSnapshots")}</p>
          ) : (
            <ul className="eco-snap-list">
              {instanceSnapshots.map((snap) => {
                const target = instances.find((i) => i.id === snap.instanceId);
                const valid = verifySnapshotIntegrity(snap);
                const diffs = target && diffSnapId === snap.id ? diffSnapshotAgainstInstance(snap, target) : null;
                const confirmingRestore = confirmRestoreId === snap.id;
                const confirmingDelete = confirmDeleteSnapId === snap.id;
                return (
                  <li key={snap.id} className="eco-snap-card">
                    <div className="eco-snap-head">
                      <div>
                        <strong>{snap.label}</strong>
                        <p className="muted small mono">
                          {snap.payload.minecraft} ({snap.payload.loader}), {snap.sizeBytes} B, {snap.integrityHash.slice(0, 8)},{" "}
                          {valid ? t("ecosystem.library.integrityOk") : t("ecosystem.library.integrityBad")}
                        </p>
                      </div>
                      <div className="row" style={{ gap: 6, flexWrap: "wrap" }}>
                        <button
                          type="button"
                          className="btn btn-small"
                          onClick={() => setDiffSnapId(diffSnapId === snap.id ? null : snap.id)}
                        >
                          {diffSnapId === snap.id ? t("ecosystem.library.hideDiff") : t("ecosystem.library.compare")}
                        </button>
                        <button
                          type="button"
                          className="btn btn-small btn-primary"
                          disabled={!target || !valid}
                          onClick={() => {
                            setConfirmRestoreId(snap.id);
                            setConfirmDeleteSnapId(null);
                          }}
                        >
                          {t("ecosystem.library.restoreConfig")}
                        </button>
                        {confirmingDelete ? (
                          <>
                            <button
                              type="button"
                              className="btn btn-small btn-primary"
                              onClick={() => {
                                deleteInstanceSnapshot(snap.id);
                                setConfirmDeleteSnapId(null);
                              }}
                            >
                              {t("ecosystem.common.confirmDelete")}
                            </button>
                            <button
                              type="button"
                              className="btn btn-small"
                              onClick={() => setConfirmDeleteSnapId(null)}
                            >
                              {t("ecosystem.common.cancel")}
                            </button>
                          </>
                        ) : (
                          <button
                            type="button"
                            className="btn btn-small"
                            onClick={() => {
                              setConfirmDeleteSnapId(snap.id);
                              setConfirmRestoreId(null);
                            }}
                          >
                            {t("ecosystem.common.delete")}
                          </button>
                        )}
                      </div>
                    </div>
                    {confirmingRestore && target && (
                      <div className="eco-confirm-box" role="alertdialog" aria-label={t("ecosystem.library.restoreConfig")}>
                        <p className="small" style={{ margin: 0 }}>
                          {t("ecosystem.library.restoreConfirmText", { label: snap.label, name: target.name })}
                        </p>
                        <div className="row" style={{ gap: 8 }}>
                          <button
                            type="button"
                            className="btn btn-primary btn-small"
                            onClick={() => void handleRestoreSnapshot(snap)}
                          >
                            {t("ecosystem.library.confirmRestore")}
                          </button>
                          <button
                            type="button"
                            className="btn btn-small"
                            onClick={() => setConfirmRestoreId(null)}
                          >
                            {t("ecosystem.common.cancel")}
                          </button>
                        </div>
                      </div>
                    )}
                    {diffs && (
                      <div className="eco-diff-box">
                        {diffs.length === 0 ? (
                          <span className="muted small">{t("ecosystem.library.noDiff")}</span>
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
            <h3>{t("ecosystem.library.exportTitle")}</h3>
            <p className="muted small">{t("ecosystem.library.exportHelp")}</p>
            <button type="button" className="btn btn-primary" disabled={!selected} onClick={handleGenerateShare}>
              {selected
                ? t("ecosystem.library.generateFor", { name: selected.name })
                : t("ecosystem.library.snapshotNeedInstance")}
            </button>
            {generatedCode && (
              <div className="eco-code-out">
                <textarea className="input mono" rows={3} readOnly value={generatedCode} aria-label={t("ecosystem.library.exportTitle")} />
                <button type="button" className="btn btn-small" onClick={handleCopyShare}>
                  {copyState === "ok"
                    ? t("ecosystem.common.copied")
                    : copyState === "err"
                      ? t("ecosystem.common.copyFailed")
                      : t("ecosystem.library.copyCode")}
                </button>
              </div>
            )}
          </div>
          <div className="eco-share-box">
            <h3>{t("ecosystem.library.importTitle")}</h3>
            <p className="muted small">{t("ecosystem.library.importHelp")}</p>
            <textarea
              className="input mono"
              rows={3}
              placeholder="MAPLE1:..."
              value={importInput}
              onChange={(e) => {
                setImportInput(e.target.value);
                setImportError(null);
              }}
              aria-label={t("ecosystem.library.importTitle")}
            />
            {parsedShare && !parsedShare.ok && (
              <p className="eco-error-text small">{parsedShare.error}</p>
            )}
            {parsedShare?.ok && (
              <div className="eco-share-preview">
                <p className="small" style={{ margin: 0 }}>
                  <strong>{parsedShare.payload.label}</strong>, Minecraft{" "}
                  <span className="mono">{parsedShare.payload.minecraft}</span>,{" "}
                  {parsedShare.payload.loader}, {parsedShare.payload.memoryMb} MB RAM
                </p>
                <p className="muted small mono" style={{ margin: 0 }}>
                  {t("ecosystem.library.integrityVerified", { hash: parsedShare.hash.slice(0, 8) })}
                </p>
                <button
                  type="button"
                  className="btn btn-primary btn-small"
                  disabled={importing}
                  onClick={() => void handleImportShare()}
                >
                  {importing ? t("ecosystem.library.creatingInstance") : t("ecosystem.library.createFromCode")}
                </button>
              </div>
            )}
            {importError && <p className="eco-error-text small">{importError}</p>}
          </div>
        </div>
      )}
    </section>
  );
}
