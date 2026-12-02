import { useCallback, useEffect, useRef, useState, type ChangeEvent, type DragEvent } from "react";
import { createPortal } from "react-dom";
import { api, errorMessage } from "../api/client";
import type { OwnedCape, SkinEntry, SkinModel } from "../api/types";
import { Button } from "../components/Button";
import {
  CheckIcon,
  CloseIcon,
  EditIcon,
  PlusIcon,
  RefreshArrowIcon,
  ShirtIcon,
  TrashIcon,
  UploadIcon,
  WarningIcon,
} from "../components/Icons";
import { CapeThumb, SkinFigure } from "../components/SkinModel";
import { SkinViewer } from "../components/SkinViewer";
import { Badge, Banner, Skeleton } from "../components/ui";
import { usePlayerAppearance } from "../hooks/useAppearance";
import type { AppData } from "../hooks/useAppData";
import type { PageId } from "../components/Navigation";

const APPLIED_KEY = "cirrus.appliedSkin";
const PREVIOUS_KEY = "cirrus.previousSkin";

function read(key: string): string | null {
  try {
    return window.localStorage.getItem(key);
  } catch {
    return null;
  }
}

function remember(key: string, value: string | null) {
  try {
    if (value) window.localStorage.setItem(key, value);
    else window.localStorage.removeItem(key);
  } catch {
    /* only used to mark which skin is in use */
  }
}

const MODEL_LABEL: Record<SkinModel, string> = { classic: "Classic", slim: "Slim" };

/** Reads a chosen file as base64 (without the "data:" prefix). */
function readFileBase64(file: File): Promise<string> {
  return new Promise((resolve, reject) => {
    const reader = new FileReader();
    reader.onerror = () => reject(new Error("The file could not be read."));
    reader.onload = () => {
      const text = String(reader.result ?? "");
      resolve(text.slice(text.indexOf(",") + 1));
    };
    reader.readAsDataURL(file);
  });
}

/**
 * Skins & Capes studio: live 3D character stage with click-to-animate,
 * simple PNG drag-and-drop / file picker, real saved skins & real account
 * capes only (zero templates, zero visible filenames, zero sync/camera clutter).
 */
export function SkinsPage({ data, onNavigate }: { data: AppData; onNavigate: (page: PageId) => void }) {
  const [skins, setSkins] = useState<SkinEntry[] | null>(null);
  const [loadError, setLoadError] = useState<string | null>(null);
  const [selectedId, setSelectedId] = useState<string | null>(null);
  const [notice, setNotice] = useState<{ tone: "good" | "bad"; text: string } | null>(null);
  const [busy, setBusy] = useState(false);
  const [applied, setApplied] = useState<string | null>(() => read(APPLIED_KEY));
  const [previous, setPrevious] = useState<string | null>(() => read(PREVIOUS_KEY));
  const [confirmDelete, setConfirmDelete] = useState<string | null>(null);
  const [dropping, setDropping] = useState(false);
  const [preview, setPreview] = useState<"account" | "library">("account");
  const [previewModel, setPreviewModel] = useState<SkinModel | null>(null);
  const [capes, setCapes] = useState<OwnedCape[] | null>(null);
  const [capeId, setCapeId] = useState<string | null>(null);
  const [stageAnimateToken, setStageAnimateToken] = useState(0);
  const [cardAnimate, setCardAnimate] = useState<Record<string, number>>({});

  // Editing skin modal state
  const [editOpen, setEditOpen] = useState(false);
  const [editModel, setEditModel] = useState<SkinModel>("classic");
  const [editCapeId, setEditCapeId] = useState<string>("none");
  const [editAnimateToken, setEditAnimateToken] = useState(0);
  const [editPendingFile, setEditPendingFile] = useState<{ name: string; base64: string; previewUrl: string } | null>(null);

  const fileRef = useRef<HTMLInputElement>(null);
  const editFileRef = useRef<HTMLInputElement>(null);

  const account = data.account.state;
  const player = account.phase === "signedIn" ? account.profile : null;
  const { appearance, loading, error, reload } = usePlayerAppearance(player?.id ?? null);

  const pulseCard = useCallback((id: string) => {
    setCardAnimate((prev) => ({ ...prev, [id]: (prev[id] ?? 0) + 1 }));
    setStageAnimateToken((t) => t + 1);
  }, []);

  const reloadLibrary = useCallback(async () => {
    try {
      const list = await api.listSkins();
      setSkins(list);
      setLoadError(null);
      setSelectedId((cur) => (cur && list.some((s) => s.id === cur) ? cur : (list[0]?.id ?? null)));
    } catch (e) {
      setLoadError(errorMessage(e));
      setSkins([]);
    }
  }, []);

  useEffect(() => {
    void reloadLibrary();
  }, [reloadLibrary]);

  // Reset stage context when account changes.
  useEffect(() => {
    setPreview(player ? "account" : "library");
    setConfirmDelete(null);
    setPreviewModel(null);
  }, [player]);

  // Only load capes that belong to the signed-in Microsoft/Minecraft profile.
  useEffect(() => {
    setCapes(null);
    setCapeId(null);
    if (!player?.id) return;
    let live = true;
    void (async () => {
      try {
        const list = await api.accountCapes();
        if (live) setCapes(list);
      } catch {
        if (live) setCapes([]);
      }
    })();
    return () => {
      live = false;
    };
  }, [player?.id]);

  const selected = skins?.find((s) => s.id === selectedId) ?? null;
  const showingAccount = preview === "account" && player !== null;
  const showingLibrary = !showingAccount && selected !== null;

  const accountModel = appearance?.model ?? "classic";
  const stageModel: SkinModel = showingLibrary && selected
    ? (previewModel ?? selected.model)
    : accountModel;

  const ownedCapes: OwnedCape[] = player
    ? capes && capes.length > 0
      ? capes
      : appearance?.cape
        ? [{ id: "account", alias: "Minecraft cape", active: true, cape: appearance.cape }]
        : []
    : [];

  const chosenCape =
    capeId === "none"
      ? null
      : (ownedCapes.find((c) => c.id === capeId) ??
        (player ? (ownedCapes.find((c) => c.active) ?? ownedCapes[0] ?? null) : null));

  const stageSkinUrl = showingLibrary && selected
    ? selected.dataUrl
    : (appearance?.skin ?? selected?.dataUrl ?? null);

  const stageLegacy = showingAccount ? (appearance?.legacy ?? false) : false;

  const run = async (work: () => Promise<SkinEntry | void>, done: (r: SkinEntry | void) => string) => {
    setBusy(true);
    setNotice(null);
    try {
      const result = await work();
      setNotice({ tone: "good", text: done(result) });
    } catch (e) {
      setNotice({ tone: "bad", text: errorMessage(e) });
    } finally {
      setBusy(false);
    }
  };

  const addFile = (file: File) => {
    if (!/\.png$/i.test(file.name) && file.type !== "image/png") {
      setNotice({ tone: "bad", text: "Choose a PNG skin: Maple only sends PNG files to Minecraft." });
      return;
    }
    void run(
      async () => {
        const base64 = await readFileBase64(file);
        const name = file.name.replace(/\.png$/i, "").slice(0, 32) || "My skin";
        const added = await api.addSkinFile(name, "classic", base64);
        await reloadLibrary();
        setSelectedId(added.id);
        setPreview("library");
        setStageAnimateToken((t) => t + 1);
        return added;
      },
      () => "Skin added. Preview it in 3D, then apply it to your account.",
    );
  };

  const onFile = (e: ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    e.target.value = "";
    if (file) addFile(file);
  };

  const onDrop = (e: DragEvent<HTMLDivElement>) => {
    e.preventDefault();
    setDropping(false);
    const file = e.dataTransfer.files?.[0];
    if (file) addFile(file);
  };

  const changeModel = (model: SkinModel) => {
    if (!selected) return;
    setPreviewModel(model);
    setBusy(true);
    setNotice(null);
    void api
      .setSkinModel(selected.id, model)
      .then(async () => {
        await reloadLibrary();
        setPreviewModel(null);
        setStageAnimateToken((t) => t + 1);
        setNotice({ tone: "good", text: `Skin type changed to ${MODEL_LABEL[model]}.` });
      })
      .catch((e: unknown) => {
        setPreviewModel(null);
        setNotice({ tone: "bad", text: errorMessage(e) });
      })
      .finally(() => setBusy(false));
  };

  const apply = () => {
    if (!selected) return;
    const target = selected;
    void run(
      async () => {
        await api.applySkin(target.id);
        if (applied && applied !== target.id) {
          remember(PREVIOUS_KEY, applied);
          setPrevious(applied);
        }
        remember(APPLIED_KEY, target.id);
        setApplied(target.id);
        setPreview("account");
        setStageAnimateToken((t) => t + 1);
        reload();
      },
      () => "Skin applied. It shows up in game after the next launch.",
    );
  };

  const restorePrevious = () => {
    const target = skins?.find((s) => s.id === previous);
    if (!target) return;
    const before = applied;
    void run(
      async () => {
        await api.applySkin(target.id);
        remember(APPLIED_KEY, target.id);
        remember(PREVIOUS_KEY, before);
        setApplied(target.id);
        setPrevious(before);
        setSelectedId(target.id);
        setPreview("account");
        setStageAnimateToken((t) => t + 1);
        reload();
      },
      () => "Previous skin restored.",
    );
  };

  const remove = (id: string) => {
    if (confirmDelete !== id) {
      setConfirmDelete(id);
      return;
    }
    setConfirmDelete(null);
    void run(
      async () => {
        await api.removeSkin(id);
        await reloadLibrary();
      },
      () => "Skin removed from your library.",
    );
  };

  const saveAccountSkin = () => {
    if (!player) return;
    void run(
      async () => {
        const added = await api.addSkinPlayer(player.name);
        await reloadLibrary();
        setSelectedId(added.id);
        return added;
      },
      () => "Your current skin was saved to the library.",
    );
  };

  const openEditModal = () => {
    setEditModel(stageModel);
    setEditCapeId(chosenCape?.id ?? "none");
    setEditPendingFile(null);
    setEditAnimateToken((t) => t + 1);
    setEditOpen(true);
  };

  const onEditFile = async (e: ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    e.target.value = "";
    if (!file) return;
    if (!/\.png$/i.test(file.name) && file.type !== "image/png") {
      setNotice({ tone: "bad", text: "Choose a PNG skin: Maple only sends PNG files to Minecraft." });
      return;
    }
    try {
      const base64 = await readFileBase64(file);
      const name = file.name.replace(/\.png$/i, "").slice(0, 32) || "My skin";
      setEditPendingFile({
        name,
        base64,
        previewUrl: `data:image/png;base64,${base64}`,
      });
      setEditAnimateToken((t) => t + 1);
    } catch (err) {
      setNotice({ tone: "bad", text: errorMessage(err) });
    }
  };

  const saveEditModal = () => {
    setCapeId(editCapeId);
    if (editPendingFile) {
      const pending = editPendingFile;
      setEditOpen(false);
      void run(
        async () => {
          const added = await api.addSkinFile(pending.name, editModel, pending.base64);
          await reloadLibrary();
          setSelectedId(added.id);
          setPreview("library");
          setStageAnimateToken((t) => t + 1);
          return added;
        },
        () => "Skin saved and preview updated.",
      );
      return;
    }
    if (showingLibrary && selected && editModel !== selected.model) {
      changeModel(editModel);
    }
    setStageAnimateToken((t) => t + 1);
    setEditOpen(false);
  };

  const applyBlocked = !player
    ? "Sign in with Microsoft to change your account's skin. Offline players have no account skin."
    : null;

  const editCapePreview = editCapeId === "none" ? null : (ownedCapes.find((c) => c.id === editCapeId)?.cape ?? null);
  const editSkinPreview = editPendingFile?.previewUrl ?? stageSkinUrl;
  const hasStageCharacter = Boolean(stageSkinUrl) && (!showingAccount || (!loading && Boolean(appearance)));

  return (
    <div className="page studio-page">
      <header className="page-head">
        <p className="eyebrow">Skin selector</p>
        <h1>Skins</h1>
        <p className="muted">
          {player
            ? `${player.name}'s 3D Minecraft character and saved skins.`
            : "Upload a PNG skin to preview and animate it in 3D, or sign in with Microsoft to load your character."}
        </p>
      </header>

      {notice && (
        <Banner tone={notice.tone} title={notice.tone === "good" ? "Done" : "That did not work"}>
          {notice.text}
        </Banner>
      )}
      {loadError && (
        <Banner tone="warn" title="Your saved skins are only available in the desktop app">
          {loadError}
        </Banner>
      )}

      <div className="studio-grid">
        <section className="studio-stage-card" aria-label="Skin preview">
          <div
            className={`studio-stage ${dropping ? "is-dropping" : ""}`.trim()}
            onDragOver={(e) => {
              e.preventDefault();
              setDropping(true);
            }}
            onDragLeave={() => setDropping(false)}
            onDrop={onDrop}
          >
            {showingAccount && loading && !appearance ? (
              <div className="studio-stage-loading" role="status" aria-label="Loading your Minecraft character">
                <Skeleton lines={4} label="Loading your Minecraft character" />
              </div>
            ) : showingAccount && !appearance ? (
              <div className="studio-stage-empty" role="alert">
                <span className="studio-stage-icon studio-stage-icon-bad" aria-hidden="true">
                  <WarningIcon />
                </span>
                <h2>Your character could not be loaded</h2>
                <p className="muted small">{error ?? "Minecraft did not return a skin for this account."}</p>
                <Button variant="secondary" size="md" icon={<RefreshArrowIcon />} onClick={reload}>
                  Try again
                </Button>
              </div>
            ) : !stageSkinUrl ? (
              <div className="studio-stage-empty">
                <span className="studio-stage-icon" aria-hidden="true">
                  <ShirtIcon />
                </span>
                <h2>No skin selected</h2>
                <p className="muted small">
                  Upload a 64 × 64 PNG skin file or sign in with Microsoft to inspect your character in 3D.
                </p>
                <div className="studio-panel-actions">
                  <Button variant="primary" size="md" icon={<UploadIcon />} disabled={busy} onClick={() => fileRef.current?.click()}>
                    Upload PNG skin
                  </Button>
                  <Button variant="secondary" size="md" onClick={() => onNavigate("accounts")}>
                    Sign in with Microsoft
                  </Button>
                </div>
              </div>
            ) : (
              <div className="studio-figure">
                <SkinViewer
                  key={player?.id ?? selected?.id ?? "guest-stage"}
                  skin={stageSkinUrl}
                  model={stageModel}
                  legacy={stageLegacy}
                  cape={chosenCape?.cape ?? null}
                  initialScale={11}
                  playerTag={showingAccount && player ? player.name : undefined}
                  animateToken={stageAnimateToken}
                  onFigureClick={() => setStageAnimateToken((t) => t + 1)}
                  stageActions={
                    <>
                      <Button size="sm" variant="secondary" icon={<EditIcon />} onClick={openEditModal}>
                        Edit skin
                      </Button>
                      {player && !showingAccount && (
                        <Button
                          size="sm"
                          variant="ghost"
                          onClick={() => {
                            setPreview("account");
                            setStageAnimateToken((t) => t + 1);
                          }}
                        >
                          Back to my character
                        </Button>
                      )}
                    </>
                  }
                  label={`${showingAccount && player ? player.name : "Minecraft skin"}, ${MODEL_LABEL[stageModel]} model${chosenCape ? ", cape" : ""}`}
                />
              </div>
            )}
            <div className="studio-drop">
              <UploadIcon />
              <span>Drop a 64 × 64 PNG skin here</span>
            </div>
          </div>
        </section>

        <aside className="studio-side">
          <section className="studio-panel" aria-label="Skin library">
            <div className="studio-panel-head">
              <h2>Saved skins</h2>
              {skins && skins.length > 0 && <span className="muted small">{skins.length}</span>}
            </div>

            <input
              ref={fileRef}
              type="file"
              accept="image/png"
              aria-label="Skin file"
              className="visually-hidden"
              tabIndex={-1}
              onChange={onFile}
            />

            {skins === null && <Skeleton label="Loading skins" lines={2} />}
            {skins && skins.length === 0 && (
              <div className="empty">
                <ShirtIcon />
                <h2>No skins yet</h2>
                <p className="muted small">
                  Upload a 64 × 64 PNG file or drop it onto the 3D stage to build your skin collection.
                </p>
                <Button
                  variant="primary"
                  size="md"
                  icon={<UploadIcon />}
                  disabled={busy}
                  onClick={() => fileRef.current?.click()}
                >
                  Choose a PNG file
                </Button>
              </div>
            )}
            {skins && skins.length > 0 && (
              <ul className="studio-skin-grid">
                <li>
                  <button
                    type="button"
                    className="studio-skin-add-tile"
                    disabled={busy}
                    onClick={() => fileRef.current?.click()}
                  >
                    <span className="studio-skin-add-plus" aria-hidden="true">
                      <PlusIcon />
                    </span>
                    <span className="studio-skin-tile-name">Add skin</span>
                    <span className="muted small">Choose PNG or drop</span>
                  </button>
                </li>
                {skins.map((s, idx) => {
                  const isActive = (showingLibrary || !player) && selectedId === s.id;
                  return (
                    <li key={s.id} className={`studio-skin-tile ${isActive ? "is-selected" : ""}`.trim()}>
                      {(applied === s.id || isActive) && (
                        <span className="studio-skin-check" aria-hidden="true">
                          <CheckIcon />
                        </span>
                      )}
                      <button
                        type="button"
                        className="studio-skin-tile-btn"
                        aria-label={`Select saved skin ${idx + 1}`}
                        aria-pressed={selectedId === s.id}
                        onClick={() => {
                          setSelectedId(s.id);
                          setPreviewModel(null);
                          setPreview("library");
                          setConfirmDelete(null);
                          pulseCard(s.id);
                        }}
                      >
                        <span className="studio-skin-tile-3d" aria-hidden="true">
                          <SkinFigure
                            skin={s.dataUrl}
                            model={s.model}
                            view="front"
                            scale={2.5}
                            cape={isActive ? (chosenCape?.cape ?? null) : null}
                            idle={false}
                            animateToken={cardAnimate[s.id] ?? 0}
                            label=""
                          />
                        </span>
                        <span className="studio-skin-tile-meta">
                          <span className="muted small">
                            {applied === s.id ? <Badge tone="good">In use</Badge> : MODEL_LABEL[s.model]}
                          </span>
                        </span>
                      </button>
                      <button
                        type="button"
                        className={`icon-btn icon-btn-danger studio-skin-tile-delete ${
                          confirmDelete === s.id ? "confirm" : ""
                        }`.trim()}
                        aria-label={confirmDelete === s.id ? `Confirm removing saved skin ${idx + 1}` : `Remove saved skin ${idx + 1}`}
                        title={confirmDelete === s.id ? "Click again to remove" : "Remove"}
                        disabled={busy}
                        onClick={() => remove(s.id)}
                      >
                        <TrashIcon />
                      </button>
                    </li>
                  );
                })}
              </ul>
            )}

            {selected && (
              <>
                <div className="studio-type">
                  <span id="skin-type-label" className="field-label">
                    Skin type
                  </span>
                  <div className="seg" role="radiogroup" aria-labelledby="skin-type-label">
                    {(["classic", "slim"] as SkinModel[]).map((m) => (
                      <button
                        key={m}
                        type="button"
                        role="radio"
                        aria-checked={selected.model === m}
                        className={selected.model === m ? "seg-on" : ""}
                        disabled={busy}
                        onClick={() => changeModel(m)}
                      >
                        {MODEL_LABEL[m]}
                      </button>
                    ))}
                  </div>
                </div>

                <div className="studio-selected">
                  <Button
                    variant="primary"
                    size="md"
                    block
                    className="studio-apply"
                    icon={<ShirtIcon />}
                    loading={busy}
                    loadingLabel="Applying…"
                    disabled={busy || applyBlocked !== null}
                    onClick={apply}
                  >
                    Apply to my account
                  </Button>
                  {applyBlocked && <p className="muted small">{applyBlocked}</p>}
                  {previous && previous !== applied && skins?.some((s) => s.id === previous) && (
                    <Button
                      variant="secondary"
                      size="sm"
                      className="btn-wide"
                      icon={<RefreshArrowIcon />}
                      disabled={busy || applyBlocked !== null}
                      onClick={restorePrevious}
                    >
                      Restore previous skin
                    </Button>
                  )}
                </div>
              </>
            )}
          </section>

          <section className="studio-panel" aria-label="Account and capes">
            <div className="studio-panel-head">
              <h2>Account &amp; capes</h2>
              {player && <Badge tone="info">{appearance ? MODEL_LABEL[accountModel] : "Loading"}</Badge>}
            </div>
            {player ? (
              <>
                <p className="studio-account-name">{player.name}</p>
                {!appearance ? (
                  <p className="muted small">{loading ? "Loading your capes…" : "Capes are unavailable for this account."}</p>
                ) : ownedCapes.length > 0 ? (
                  <>
                    <div className="studio-panel-actions">
                      <Badge tone="good">Equipped and synced</Badge>
                      <span className="muted small">Account cape</span>
                    </div>
                    <div className="cape-grid-cards" role="radiogroup" aria-label="Capes on this account">
                      <button
                        type="button"
                        role="radio"
                        aria-checked={!chosenCape}
                        aria-label="No cape"
                        className={`cape-portrait-card cape-none-card ${!chosenCape ? "is-on" : ""}`.trim()}
                        onClick={() => {
                          setCapeId("none");
                          setStageAnimateToken((t) => t + 1);
                        }}
                      >
                        <CloseIcon />
                        <span>None</span>
                      </button>
                      {ownedCapes.map((cape) => {
                        const on = chosenCape?.id === cape.id;
                        return (
                          <button
                            key={cape.id}
                            type="button"
                            role="radio"
                            aria-checked={on}
                            aria-label={`${cape.alias}${cape.active ? ", equipped" : ""}`}
                            title={cape.alias}
                            className={`cape-portrait-card ${on ? "is-on" : ""}`.trim()}
                            onClick={() => {
                              setCapeId(cape.id);
                              setStageAnimateToken((t) => t + 1);
                            }}
                          >
                            {cape.cape ? <CapeThumb texture={cape.cape} /> : <ShirtIcon />}
                          </button>
                        );
                      })}
                    </div>
                  </>
                ) : (
                  <>
                    <p className="muted small">
                      <strong>No cape equipped</strong>
                    </p>
                    <p className="muted small">
                      Capes can only be equipped on minecraft.net. Maple shows the cape your account already owns and
                      never adds one that is not there.
                    </p>
                  </>
                )}
                <div className="studio-panel-actions">
                  <Button
                    size="sm"
                    variant="secondary"
                    icon={<RefreshArrowIcon />}
                    loading={loading}
                    loadingLabel="Refreshing…"
                    onClick={reload}
                  >
                    Refresh
                  </Button>
                  <Button size="sm" variant="ghost" disabled={busy || !appearance} onClick={saveAccountSkin}>
                    Save skin to library
                  </Button>
                </div>
              </>
            ) : (
              <>
                <p className="muted small">
                  Sign in with Microsoft to load the character, skin and cape that belong to your account.
                </p>
                <div className="studio-panel-actions">
                  <Button variant="primary" size="sm" onClick={() => onNavigate("accounts")}>
                    Sign in with Microsoft
                  </Button>
                </div>
              </>
            )}
          </section>
        </aside>
      </div>

      {editOpen &&
        hasStageCharacter &&
        editSkinPreview &&
        createPortal(
          <div
            className="modal-backdrop"
            role="presentation"
            onClick={(e) => {
              if (e.target === e.currentTarget) setEditOpen(false);
            }}
          >
            <div className="skin-edit-modal" role="dialog" aria-modal="true" aria-labelledby="edit-skin-title">
              <header className="skin-edit-head">
                <h2 id="edit-skin-title">Editing skin</h2>
                <button
                  type="button"
                  className="icon-btn"
                  aria-label="Close"
                  onClick={() => setEditOpen(false)}
                >
                  <CloseIcon />
                </button>
              </header>

              <div className="skin-edit-body">
                <div className="skin-edit-stage">
                  <SkinFigure
                    skin={editSkinPreview}
                    model={editModel}
                    legacy={editPendingFile ? false : stageLegacy}
                    cape={editCapePreview}
                    scale={8.5}
                    autoRotate
                    draggable
                    animateToken={editAnimateToken}
                    onClick={() => setEditAnimateToken((t) => t + 1)}
                    label={`Editing skin preview, ${MODEL_LABEL[editModel]} model`}
                  />
                  <p className="skin-viewer-hint small">Drag to rotate · click to animate</p>
                </div>

                <div className="skin-edit-controls">
                  <div className="skin-edit-group">
                    <span className="skin-edit-label">Texture</span>
                    <div className="studio-panel-actions">
                      <Button
                        size="sm"
                        variant="secondary"
                        icon={<UploadIcon />}
                        onClick={() => editFileRef.current?.click()}
                      >
                        Replace texture
                      </Button>
                      {editPendingFile && <Badge tone="info">New texture ready</Badge>}
                    </div>
                    <input
                      ref={editFileRef}
                      type="file"
                      accept="image/png"
                      aria-label="Replace skin texture"
                      className="visually-hidden"
                      tabIndex={-1}
                      onChange={onEditFile}
                    />
                  </div>

                  <div className="skin-edit-group">
                    <span id="edit-arm-style" className="skin-edit-label">
                      Arm style
                    </span>
                    <div className="seg" role="radiogroup" aria-labelledby="edit-arm-style">
                      {(["classic", "slim"] as SkinModel[]).map((m) => (
                        <button
                          key={m}
                          type="button"
                          role="radio"
                          aria-checked={editModel === m}
                          className={editModel === m ? "seg-on" : ""}
                          onClick={() => {
                            setEditModel(m);
                            setEditAnimateToken((t) => t + 1);
                          }}
                        >
                          {m === "classic" ? "Wide" : "Slim"}
                        </button>
                      ))}
                    </div>
                  </div>

                  <div className="skin-edit-group">
                    <span id="edit-cape-label" className="skin-edit-label">
                      Cape
                    </span>
                    {ownedCapes.length > 0 ? (
                      <div className="cape-grid-cards" role="radiogroup" aria-labelledby="edit-cape-label">
                        <button
                          type="button"
                          role="radio"
                          aria-checked={editCapeId === "none"}
                          aria-label="No cape"
                          className={`cape-portrait-card cape-none-card ${editCapeId === "none" ? "is-on" : ""}`.trim()}
                          onClick={() => {
                            setEditCapeId("none");
                            setEditAnimateToken((t) => t + 1);
                          }}
                        >
                          <CloseIcon />
                          <span>None</span>
                        </button>
                        {ownedCapes.map((cape) => {
                          const on = editCapeId === cape.id;
                          return (
                            <button
                              key={cape.id}
                              type="button"
                              role="radio"
                              aria-checked={on}
                              aria-label={cape.alias}
                              title={cape.alias}
                              className={`cape-portrait-card ${on ? "is-on" : ""}`.trim()}
                              onClick={() => {
                                setEditCapeId(cape.id);
                                setEditAnimateToken((t) => t + 1);
                              }}
                            >
                              {cape.cape ? <CapeThumb texture={cape.cape} /> : <ShirtIcon />}
                            </button>
                          );
                        })}
                      </div>
                    ) : (
                      <p className="muted small">No account cape equipped.</p>
                    )}
                  </div>
                </div>
              </div>

              <footer className="skin-edit-foot">
                <Button size="sm" variant="secondary" icon={<CloseIcon />} onClick={() => setEditOpen(false)}>
                  Cancel
                </Button>
                <Button size="sm" variant="primary" icon={<CheckIcon />} onClick={saveEditModal}>
                  Save skin
                </Button>
              </footer>
            </div>
          </div>,
          document.body,
        )}
    </div>
  );
}
