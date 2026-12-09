import { useCallback, useEffect, useRef, useState, type ChangeEvent, type DragEvent, type FormEvent } from "react";
import { api, errorMessage } from "../api/client";
import type { OwnedCape, SkinEntry, SkinModel } from "../api/types";
import { Button } from "../components/Button";
import {
  PlusIcon,
  RefreshArrowIcon,
  ShirtIcon,
  TrashIcon,
  UploadIcon,
  WarningIcon,
} from "../components/Icons";
import { SkinViewer } from "../components/SkinViewer";
import { SkinHead } from "../components/SkinHead";
import { FrontIcon, PixelHead } from "../components/FrontPrimitives";
import {
  OFFICIAL_DEFAULT_SKINS,
  defaultSkinById,
  readSelectedDefaultSkinId,
  textureToBase64,
  writeSelectedDefaultSkinId,
  type DefaultSkin,
  type DefaultSkinId,
} from "../core/defaultSkins";
import { Badge, Banner, Skeleton } from "../components/ui";
import { usePlayerAppearance } from "../hooks/useAppearance";
import type { AppData } from "../hooks/useAppData";
import { usePlayAs } from "../hooks/usePlayAs";
import type { PageId } from "../components/Navigation";

const APPLIED_KEY = "cirrus.appliedSkin";
const PREVIOUS_KEY = "cirrus.previousSkin";
const MODEL_PREF_KEY = "maple.playerModel";

function readModelPref(): "Steve" | "Alex" {
  try {
    return window.localStorage.getItem(MODEL_PREF_KEY) === "Steve" ? "Steve" : "Alex";
  } catch {
    return "Alex";
  }
}

function writeModelPref(model: "Steve" | "Alex") {
  try {
    window.localStorage.setItem(MODEL_PREF_KEY, model);
  } catch {
    /* local convenience only */
  }
}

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

function sourceLabel(source: string): string {
  if (source.startsWith("player:")) return `Copied from ${source.slice(7)}`;
  if (source === "url") return "From a link";
  return "From a file";
}

/**
 * Skins: the signed-in account's real Minecraft character in the middle, its own
 * skin, arm model and equipped cape on screen, and the ways to change that skin
 * through the account. Everything the figure shows is the appearance Mojang
 * returns for this account; the library only holds skins the player added or
 * uploaded themselves.
 */
export function SkinsPage({ data, onNavigate }: { data: AppData; onNavigate: (page: PageId) => void }) {
  const [skins, setSkins] = useState<SkinEntry[] | null>(null);
  const [loadError, setLoadError] = useState<string | null>(null);
  const [selectedId, setSelectedId] = useState<string | null>(null);
  const [notice, setNotice] = useState<{ tone: "good" | "bad"; text: string } | null>(null);
  const [input, setInput] = useState("");
  const [newModel, setNewModel] = useState<SkinModel>("classic");
  const [busy, setBusy] = useState(false);
  const [applied, setApplied] = useState<string | null>(() => read(APPLIED_KEY));
  const [previous, setPrevious] = useState<string | null>(() => read(PREVIOUS_KEY));
  const [confirmDelete, setConfirmDelete] = useState<string | null>(null);
  const [dropping, setDropping] = useState(false);
  const [preview, setPreview] = useState<"account" | "library">("account");
  // The arm type the figure is drawn with right now. A library skin's saved
  // model is the truth, but the toggle updates this first so the preview
  // changes the moment it is clicked, then follows the saved copy.
  const [previewModel, setPreviewModel] = useState<SkinModel | null>(null);
  const [capes, setCapes] = useState<OwnedCape[] | null>(null);
  const [capeId, setCapeId] = useState<string | null>(null);
  const [modelPref, setModelPref] = useState<"Steve" | "Alex">(readModelPref);
  const [defaultSkinId, setDefaultSkinId] = useState<DefaultSkinId>(readSelectedDefaultSkinId);
  const fileRef = useRef<HTMLInputElement>(null);

  const activeDefaultSkin = defaultSkinById(defaultSkinId);

  const playAs = usePlayAs();
  const offlineMode = playAs.mode === "offline";
  const offlineName = offlineMode ? playAs.name.trim() : "";
  const account = data.account.state;
  const player = account.phase === "signedIn" ? account.profile : null;
  const { appearance, loading, error, reload } = usePlayerAppearance(player?.id ?? null);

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

  // A new account means a new character: show it, not a skin from the old one.
  useEffect(() => {
    setPreview("account");
    setConfirmDelete(null);
    setPreviewModel(null);
  }, [player?.id]);

  // The capes this account owns, read from Minecraft's own profile. Without a
  // session the equipped cape from the appearance request is used instead.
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
  const showingLibrary = preview === "library" && selected !== null;
  const accountModel = appearance?.model ?? "classic";
  // The toggle wins for the moment it takes the library to save the new type.
  const stageModel: SkinModel = showingLibrary
    ? (previewModel ?? selected?.model ?? accountModel)
    : accountModel;

  const effectiveModel: "Steve" | "Alex" = showingLibrary
    ? stageModel === "classic"
      ? "Steve"
      : "Alex"
    : player && appearance
      ? appearance.model === "classic"
        ? "Steve"
        : "Alex"
      : modelPref;

  // Every cape this account can show: the full library when Minecraft lists
  // it, otherwise the one cape the session profile reports as equipped.
  const ownedCapes: OwnedCape[] =
    capes && capes.length > 0
      ? capes
      : appearance?.cape
        ? [{ id: "account", alias: "Minecraft cape", active: true, cape: appearance.cape }]
        : [];
  const chosenCape =
    ownedCapes.find((c) => c.id === capeId) ?? ownedCapes.find((c) => c.active) ?? ownedCapes[0] ?? null;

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
        const added = await api.addSkinFile(name, newModel, base64);
        await reloadLibrary();
        setSelectedId(added.id);
        setPreview("library");
        return added;
      },
      (r) => `Added “${(r as SkinEntry).name}”. Check it, then apply it to your account.`,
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

  const addFromInput = (e: FormEvent) => {
    e.preventDefault();
    const text = input.trim();
    if (!text) {
      setNotice({ tone: "bad", text: "Enter a Minecraft username or a skin link first." });
      return;
    }
    const isLink = /^https?:\/\//i.test(text);
    void run(
      async () => {
        const added = isLink ? await api.addSkinUrl(text, "Skin from a link", newModel) : await api.addSkinPlayer(text);
        setInput("");
        await reloadLibrary();
        setSelectedId(added.id);
        setPreview("library");
        return added;
      },
      (r) => `Added “${(r as SkinEntry).name}”.`,
    );
  };

  const changeModel = (model: SkinModel) => {
    if (!selected) return;
    // Draw the new arm type immediately, then save it. No second upload and no
    // second click: the figure follows the toggle straight away.
    setPreviewModel(model);
    setBusy(true);
    setNotice(null);
    void api
      .setSkinModel(selected.id, model)
      .then(async () => {
        await reloadLibrary();
        setPreviewModel(null);
        setNotice({ tone: "good", text: `Skin type changed to ${MODEL_LABEL[model]}.` });
      })
      .catch((e: unknown) => {
        setPreviewModel(null);
        setNotice({ tone: "bad", text: errorMessage(e) });
      })
      .finally(() => setBusy(false));
  };

  const chooseModelPref = (model: "Steve" | "Alex") => {
    setModelPref(model);
    writeModelPref(model);
    const nextDefault: DefaultSkinId = model === "Steve" ? "steve" : "alex";
    setDefaultSkinId(nextDefault);
    writeSelectedDefaultSkinId(nextDefault);
    if (selected && showingLibrary) {
      changeModel(model === "Steve" ? "classic" : "slim");
    }
  };

  const selectDefaultSkin = (skin: DefaultSkin) => {
    setDefaultSkinId(skin.id);
    writeSelectedDefaultSkinId(skin.id);
    const nextModelPref = skin.model === "classic" ? "Steve" : "Alex";
    setModelPref(nextModelPref);
    writeModelPref(nextModelPref);
    setPreview("account");
  };

  const saveDefaultToLibrary = (skin: DefaultSkin) => {
    void run(
      async () => {
        const base64 = await textureToBase64(skin.texture);
        const added = await api.addSkinFile(skin.name, skin.model, base64);
        await reloadLibrary();
        setSelectedId(added.id);
        setPreview("library");
        return added;
      },
      (r) => `Added official “${(r as SkinEntry).name}” skin to your library.`,
    );
  };

  const apply = () => {
    if (!selected) return;
    const target = selected;
    void run(
      async () => {
        await api.applySkin(target.id);
        // Keep the skin that was in use so it can be restored with one click.
        if (applied && applied !== target.id) {
          remember(PREVIOUS_KEY, applied);
          setPrevious(applied);
        }
        remember(APPLIED_KEY, target.id);
        setApplied(target.id);
        setPreview("account");
        // Ask Mojang for the account's new look instead of keeping the old figure.
        reload();
      },
      () => `“${target.name}” is now your skin. It shows up in game after the next launch.`,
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
        reload();
      },
      () => `Restored “${target.name}”.`,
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
      () => "Skin removed from the library.",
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

  const applyBlocked = !player
    ? "Sign in with Microsoft to change your account's skin. Offline players have no account skin."
    : null;

  return (
    <div className="page studio-page">
      <header className="page-head">
        <p className="eyebrow">Skins &amp; capes</p>
        <h1>Skins</h1>
        <p className="muted">
          {player
            ? `${player.name}'s Minecraft character, read from the account Maple is signed in with.`
            : "Sign in with Microsoft to see and change your Minecraft character."}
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
            {!player && !showingLibrary ? (
              <>
                <div className="studio-figure">
                  <SkinViewer
                    key="default-preview"
                    skin={activeDefaultSkin.texture}
                    model={activeDefaultSkin.model}
                    initialScale={11}
                    label={`${activeDefaultSkin.name} official Minecraft default character preview`}
                  />
                </div>
                <div className="studio-badge-row">
                  <span className="studio-badge">
                    {activeDefaultSkin.name} · {activeDefaultSkin.model === "classic" ? "Classic" : "Slim"} model
                  </span>
                  <span className="studio-badge">Official Minecraft default</span>
                </div>
                <div className="studio-stage-signedout">
                  <p className="muted small">Sign in with Microsoft to load your own skin and cape, or save a default look.</p>
                  <Button variant="primary" size="sm" onClick={() => onNavigate("accounts")}>
                    Sign in with Microsoft
                  </Button>
                </div>
              </>
            ) : !player && showingLibrary && selected ? (
              <>
                <div className="studio-figure">
                  <SkinViewer
                    key={`library-${selected.id}`}
                    skin={selected.dataUrl}
                    model={stageModel}
                    legacy={false}
                    cape={null}
                    initialScale={11}
                    label={`${selected.name}, ${MODEL_LABEL[stageModel]} model, preview`}
                  />
                </div>
                <div className="studio-badge-row">
                  <span className="studio-badge">{MODEL_LABEL[stageModel]} model</span>
                  <span className="studio-badge">Preview only</span>
                  {applied !== selected.id && (
                    <span className="studio-badge studio-badge-accent">Not applied yet</span>
                  )}
                </div>
              </>
            ) : loading && !appearance ? (
              <div className="studio-stage-loading" role="status" aria-label="Loading your Minecraft character">
                <Skeleton lines={4} label="Loading your Minecraft character" />
              </div>
            ) : !appearance ? (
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
            ) : (
              <>
                <div className="studio-figure">
                  <SkinViewer
                    key={`${showingLibrary ? "library" : "account"}-${showingLibrary ? selected?.id : appearance.id}`}
                    skin={showingLibrary && selected ? selected.dataUrl : appearance.skin}
                    model={stageModel}
                    legacy={showingLibrary ? false : (appearance.legacy ?? false)}
                    cape={chosenCape?.cape ?? null}
                    initialScale={11}
                    label={
                      showingLibrary && selected
                        ? `${selected.name}, ${MODEL_LABEL[stageModel]} model, preview${chosenCape ? ", cape" : ""}`
                        : `${appearance.name}, ${MODEL_LABEL[appearance.model]} model${chosenCape ? ", cape" : ""}`
                    }
                  />
                </div>
                <div className="studio-badge-row">
                  <span className="studio-badge">{MODEL_LABEL[stageModel]} model</span>
                  <span className="studio-badge">
                    {showingLibrary ? "Preview only" : chosenCape ? "Account cape" : "No cape"}
                  </span>
                  {showingLibrary && applied !== selected?.id && (
                    <span className="studio-badge studio-badge-accent">Not applied yet</span>
                  )}
                </div>
              </>
            )}
            <div className="studio-drop">
              <UploadIcon />
              <span>Drop a 64 × 64 PNG skin here</span>
            </div>
          </div>

          <div className="studio-toolbar">
            <div className="studio-toolbar-end">
              {showingLibrary && (
                <Button size="sm" variant="ghost" onClick={() => setPreview("account")}>
                  Back to my character
                </Button>
              )}
              <span className={`studio-sync studio-sync-${error ? "bad" : loading ? "busy" : "good"}`}>
                <span className="dot" aria-hidden="true" />
                {error ? "Out of sync" : loading ? "Syncing…" : "In sync with Minecraft"}
              </span>
            </div>
          </div>
        </section>

        <aside className="studio-side">
          <section className="studio-panel" aria-label="Account appearance">
            <div className="studio-panel-head">
              <h2>Your account</h2>
              {player && <Badge tone="info">{appearance ? MODEL_LABEL[accountModel] : "Loading"}</Badge>}
            </div>
            {player ? (
              <>
                <p className="studio-account-name">{player.name}</p>
                <dl className="studio-facts">
                  <div>
                    <dt>Skin</dt>
                    <dd>{appearance ? "From your Minecraft profile" : loading ? "Loading…" : "Unavailable"}</dd>
                  </div>
                  <div>
                    <dt>Cape</dt>
                    <dd className="studio-cape-fact">
                      {appearance?.cape ? "Equipped and synced" : "No cape equipped"}
                    </dd>
                  </div>
                </dl>
                {!appearance?.cape && (
                  <p className="muted small">
                    Capes can only be equipped on minecraft.net. Maple shows the cape your account already owns and
                    never adds one that is not there.
                  </p>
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
              <p className="muted small">
                Sign in with Microsoft to load the character, skin and cape that belong to your account.
              </p>
            )}
          </section>

          <section className="studio-panel" aria-label="Character model">
            <div className="panel-top">
              <div>
                <span className="section-kicker">PLAYER PROFILE</span>
                <h2>Character model</h2>
              </div>
              <span className={`connected-pill ${!player && !offlineMode ? "is-off" : ""}`}>
                <i /> {player ? "Connected" : offlineMode ? "Offline" : "Signed out"}
              </span>
            </div>

            <div className="player-profile">
              <div className="avatar-large">
                <SkinHead
                  uuid={player?.id ?? null}
                  name={player?.name ?? (offlineName || activeDefaultSkin.name)}
                  size={57}
                  model={effectiveModel}
                  skinUrl={!player && !showingLibrary ? activeDefaultSkin.texture : undefined}
                />
              </div>
              <div className="player-copy">
                <strong>
                  {player ? player.name : offlineName || (offlineMode ? "No offline name" : activeDefaultSkin.name)}
                </strong>
                <small>
                  {player
                    ? "UUID synced with Microsoft"
                    : offlineMode
                      ? "Offline identity · singleplayer & offline servers"
                      : `${activeDefaultSkin.tagline} · official Minecraft default`}
                </small>
              </div>
            </div>

            <div className="model-selector" aria-label="Choose player model">
              {(["Steve", "Alex"] as const).map((model) => (
                <button
                  key={model}
                  type="button"
                  className={effectiveModel === model ? "is-selected" : ""}
                  onClick={() => chooseModelPref(model)}
                >
                  <PixelHead small model={model} />
                  <span>
                    <strong>{model}</strong>
                    <small>{model === "Steve" ? "Classic arms" : "Slim arms"}</small>
                  </span>
                  {effectiveModel === model && <FrontIcon name="check" size={15} />}
                </button>
              ))}
            </div>
          </section>

          {!player && (
            <section className="studio-panel" aria-label="Official default skins">
              <div className="studio-panel-head">
                <h2>Default Minecraft skins</h2>
                <Badge tone="neutral">{OFFICIAL_DEFAULT_SKINS.length}</Badge>
              </div>
              <p className="muted small">
                Official Minecraft cast shown as skin heads while signed out. Select one to preview or save it.
              </p>
              <div className="default-heads-grid" role="list" aria-label="Official Minecraft default skins">
                {OFFICIAL_DEFAULT_SKINS.map((skin) => {
                  const isCurrent = !showingLibrary && activeDefaultSkin.id === skin.id;
                  return (
                    <button
                      key={skin.id}
                      type="button"
                      role="listitem"
                      className={`default-head-btn ${isCurrent ? "is-selected" : ""}`.trim()}
                      aria-label={`Preview ${skin.name} default skin`}
                      aria-pressed={isCurrent}
                      title={`${skin.name} · ${skin.tagline}`}
                      onClick={() => selectDefaultSkin(skin)}
                    >
                      <PixelHead
                        model={skin.model === "classic" ? "Steve" : "Alex"}
                        skinUrl={skin.texture}
                        label={`${skin.name} head`}
                      />
                    </button>
                  );
                })}
              </div>
              <div className="default-heads-footer">
                <span className="default-heads-active">
                  <strong>{activeDefaultSkin.name}</strong>
                  <small>{activeDefaultSkin.tagline}</small>
                </span>
                <Button
                  size="sm"
                  variant="secondary"
                  icon={<PlusIcon />}
                  disabled={busy}
                  onClick={() => saveDefaultToLibrary(activeDefaultSkin)}
                >
                  Save to library
                </Button>
              </div>
            </section>
          )}

          <section className="studio-panel" aria-label="Capes">
            <div className="studio-panel-head">
              <h2>Capes</h2>
              {player && (
                <Badge tone={ownedCapes.length ? "good" : "info"}>
                  {ownedCapes.length ? `${ownedCapes.length} owned` : "None"}
                </Badge>
              )}
            </div>
            {!player ? (
              <p className="muted small">Sign in with Microsoft to see the capes your account owns.</p>
            ) : !appearance ? (
              <p className="muted small">{loading ? "Loading your capes…" : "Capes are unavailable for this account."}</p>
            ) : ownedCapes.length > 0 ? (
              <>
                <div className="cape-options" role="radiogroup" aria-label="Capes on this account">
                  {ownedCapes.map((cape) => {
                    const on = chosenCape?.id === cape.id;
                    return (
                      <button
                        key={cape.id}
                        type="button"
                        role="radio"
                        aria-checked={on}
                        aria-label={`${cape.alias}${cape.active ? ", equipped" : ""}`}
                        className={`cape-option ${on ? "cape-option-on" : ""}`.trim()}
                        onClick={() => setCapeId(cape.id)}
                      >
                        <span className="cape-art" aria-hidden="true">
                          {cape.cape ? <img src={cape.cape} alt="" loading="lazy" decoding="async" /> : <ShirtIcon />}
                        </span>
                        <span className="cape-option-name">
                          {cape.alias}
                          {cape.active && <Badge tone="good">Equipped</Badge>}
                        </span>
                      </button>
                    );
                  })}
                </div>
                <p className="muted small">
                  These are the capes your account owns, synced from Minecraft. Pick one to preview it on the figure;
                  Minecraft has no public way for another launcher to change a cape, so equip it on minecraft.net and
                  it then appears here as equipped.
                </p>
              </>
            ) : (
              <>
                <p className="muted small">No cape is equipped on this account.</p>
                <p className="muted small">
                  Capes are granted by Mojang or event organisers. Once your account has one, it is shown here and on the
                  figure above; Maple never adds a cape that is not there.
                </p>
              </>
            )}
            <p className="muted small">
              Maple capes are not available yet. When the Maple platform confirms ownership of one, it will appear in
              this list and only then can it be equipped.
            </p>
          </section>

          <section className="studio-panel" aria-label="Change skin">
            <div className="studio-panel-head">
              <h2>Change skin</h2>
            </div>
            <p className="muted small">
              Upload a 64 × 64 PNG or copy a skin from a username or link. Pick it in the library, then apply it to your
              account.
            </p>

            <button type="button" className="studio-upload" disabled={busy} onClick={() => fileRef.current?.click()}>
              <span className="studio-upload-icon" aria-hidden="true">
                <UploadIcon />
              </span>
              <span>
                <strong>Choose a PNG file</strong>
                <span className="muted small">or drop it on the preview</span>
              </span>
            </button>
            <input
              ref={fileRef}
              type="file"
              accept="image/png"
              aria-label="Skin file"
              className="visually-hidden"
              tabIndex={-1}
              onChange={onFile}
            />

            <form className="studio-add" onSubmit={addFromInput} role="search">
              <input
                type="text"
                aria-label="Username or skin link"
                placeholder="Username or textures.minecraft.net link"
                value={input}
                onChange={(e) => setInput(e.target.value)}
                disabled={busy}
              />
              <Button type="submit" size="md" variant="secondary" icon={<PlusIcon />} disabled={busy}>
                Add
              </Button>
            </form>

            <div className="studio-model-row">
              <span id="new-skin-type" className="field-label">
                Type for new skins
              </span>
              <div className="seg" role="radiogroup" aria-labelledby="new-skin-type">
                {(["classic", "slim"] as SkinModel[]).map((m) => (
                  <button
                    key={m}
                    type="button"
                    role="radio"
                    aria-checked={newModel === m}
                    aria-label={`${MODEL_LABEL[m]} for new skins`}
                    className={newModel === m ? "seg-on" : ""}
                    onClick={() => setNewModel(m)}
                  >
                    {MODEL_LABEL[m]}
                  </button>
                ))}
              </div>
            </div>

            {selected && (
              <div className="studio-selected">
                <div>
                  <p className="studio-selected-name">{selected.name}</p>
                  <p className="muted small">
                    {MODEL_LABEL[selected.model]} · {sourceLabel(selected.source)}
                    {applied === selected.id ? " · currently applied" : ""}
                  </p>
                </div>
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
            )}
          </section>

          <section className="studio-panel" aria-label="Skin library">
            <div className="studio-panel-head">
              <h2>Library</h2>
              {skins && skins.length > 0 && <span className="muted small mono">{skins.length}</span>}
            </div>

            {skins === null && <Skeleton label="Loading skins" lines={2} />}
            {skins && skins.length === 0 && (
              <div className="empty">
                <ShirtIcon />
                <h2>No skins yet</h2>
                <p className="muted small">
                  Upload a PNG, add a username, or save your current skin{player ? " above." : " after signing in."}
                </p>
              </div>
            )}
            {skins && skins.length > 0 && (
              <ul className="studio-library">
                {skins.map((s) => (
                  <li key={s.id} className={`studio-library-item ${selectedId === s.id ? "is-selected" : ""}`.trim()}>
                    <button
                      type="button"
                      className="studio-library-main"
                      aria-label={`Select ${s.name}`}
                      aria-pressed={selectedId === s.id}
                      onClick={() => {
                        setSelectedId(s.id);
                        setPreviewModel(null);
                        setPreview("library");
                        setConfirmDelete(null);
                      }}
                    >
                      <span className="studio-library-art">
                        <SkinHead dataUrl={s.dataUrl} name={s.name} size={40} />
                      </span>
                      <span className="studio-library-text">
                        <span className="studio-library-name">{s.name}</span>
                        <span className="muted small">{MODEL_LABEL[s.model]}</span>
                      </span>
                      {applied === s.id && <Badge tone="good">In use</Badge>}
                    </button>
                    <button
                      type="button"
                      className={`icon-btn icon-btn-danger studio-library-delete ${
                        confirmDelete === s.id ? "confirm" : ""
                      }`.trim()}
                      aria-label={confirmDelete === s.id ? `Confirm removing ${s.name}` : `Remove ${s.name}`}
                      title={confirmDelete === s.id ? "Click again to remove" : "Remove"}
                      disabled={busy}
                      onClick={() => remove(s.id)}
                    >
                      <TrashIcon />
                    </button>
                  </li>
                ))}
              </ul>
            )}

            {selected && (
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
            )}
          </section>

          <section className="studio-panel" aria-label="Maple cosmetics">
            <div className="studio-panel-head">
              <h2>Maple Cosmetics</h2>
              {data.maple?.snapshot?.signedIn && (
                <Badge tone="good">{data.maple.snapshot.cosmetics.length}</Badge>
              )}
            </div>
            {data.maple?.snapshot?.signedIn ? (
              data.maple.snapshot.cosmetics.length === 0 ? (
                <p className="muted small">
                  No Maple cosmetics unlocked on this account yet. Visit mapleclient.net to browse cosmetics with Maple
                  Shards.
                </p>
              ) : (
                <ul className="studio-library">
                  {data.maple.snapshot.cosmetics.map((cos) => (
                    <li key={cos.id} className={`studio-library-item ${cos.equipped ? "is-selected" : ""}`.trim()}>
                      <div className="studio-library-text">
                        <span className="studio-library-name">{cos.name}</span>
                        <span className="muted small">{cos.kind}</span>
                      </div>
                      <Button
                        type="button"
                        variant={cos.equipped ? "secondary" : "primary"}
                        size="sm"
                        disabled={data.maple.busy}
                        onClick={() => void data.maple.equipCosmetic(cos.id, !cos.equipped)}
                      >
                        {cos.equipped ? "Equipped" : "Equip"}
                      </Button>
                    </li>
                  ))}
                </ul>
              )
            ) : (
              <div className="studio-selected">
                <p className="muted small">
                  Connect your Maple Account to synchronize owned Maple capes, wings, and badges into Minecraft.
                </p>
                <Button type="button" variant="secondary" size="sm" onClick={() => onNavigate("accounts")}>
                  Open Accounts
                </Button>
              </div>
            )}
          </section>
        </aside>
      </div>
    </div>
  );
}
