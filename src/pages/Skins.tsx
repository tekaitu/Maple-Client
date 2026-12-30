import { useCallback, useEffect, useMemo, useRef, useState, type ChangeEvent, type DragEvent, type FormEvent, type ReactNode } from "react";
import { api, errorMessage } from "../api/client";
import type { SkinEntry, SkinModel } from "../api/types";
import { Button, IconButton } from "../components/Button";
import { Icon } from "../components/Icon";
import { PickCard } from "../components/PickCard";
import { WardrobeStage } from "../components/WardrobeStage";
import { Banner, EmptyState, PageHeader, Segmented, Skeleton } from "../components/ui";
import { toggleFavoriteSkin, useFavoriteSkins } from "../core/cosmeticLoadouts";
import { OFFICIAL_DEFAULT_SKINS, textureToBase64, type DefaultSkin } from "../core/defaultSkins";
import { capeActor, skinActor } from "../cosmetics/assets";
import type { AppData } from "../hooks/useAppData";
import { usePlayerLook } from "../hooks/usePlayerLook";
import { useTranslation } from "../i18n";

const APPLIED_KEY = "cirrus.appliedSkin";

function readApplied(): string | null {
  try {
    return window.localStorage.getItem(APPLIED_KEY);
  } catch {
    return null;
  }
}

function rememberApplied(id: string) {
  try {
    window.localStorage.setItem(APPLIED_KEY, id);
  } catch {
    /* only marks which skin is worn */
  }
}

function fileAsBase64(file: File): Promise<string> {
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

/** What the player looks at: the skin they wear, one of theirs, or one of Minecraft's own. */
type Shown = { from: "account" } | { from: "library"; id: string } | { from: "minecraft"; skin: DefaultSkin };

/** The skins the player can wear. Wearing one changes it on the Minecraft account. */
export function SkinsPage({ data, onSignIn }: { data: AppData; onSignIn: () => void }) {
  const { t } = useTranslation();
  const look = usePlayerLook(data.account);
  const pinned = useFavoriteSkins();
  const [skins, setSkins] = useState<SkinEntry[] | null>(null);
  const [loadError, setLoadError] = useState<string | null>(null);
  const [tab, setTab] = useState<"mine" | "minecraft">("mine");
  const [shown, setShown] = useState<Shown>({ from: "account" });
  const [notice, setNotice] = useState<{ tone: "good" | "bad"; text: string } | null>(null);
  const [busy, setBusy] = useState<"wear" | "add" | "other" | null>(null);
  const [applied, setApplied] = useState(readApplied);
  const [removing, setRemoving] = useState<string | null>(null);
  const [dropping, setDropping] = useState(false);
  const [adding, setAdding] = useState(false);
  const [from, setFrom] = useState("");
  const file = useRef<HTMLInputElement>(null);

  const reloadLibrary = useCallback(async () => {
    try {
      setSkins(await api.listSkins());
      setLoadError(null);
    } catch (error) {
      setSkins([]);
      setLoadError(errorMessage(error));
    }
  }, []);
  useEffect(() => void reloadLibrary(), [reloadLibrary]);
  // Another player, another look.
  useEffect(() => setShown({ from: "account" }), [look.uuid, look.offline]);

  const entry = shown.from === "library" ? (skins?.find((skin) => skin.id === shown.id) ?? null) : null;
  const preset = shown.from === "minecraft" ? shown.skin : null;
  const own = !entry && !preset;
  const skin = entry?.dataUrl ?? preset?.texture ?? look.skin;
  const model = entry?.model ?? preset?.model ?? look.model;
  const cape = look.cape;
  const player = useCallback(async () => {
    const figure = await skinActor(skin!, model);
    // The skin is what matters here, so it is still shown when the cape can't be.
    const worn = cape ? await capeActor(cape).catch(() => null) : null;
    return worn ? [figure, worn] : [figure];
  }, [skin, model, cape]);

  const mine = useMemo(
    () => (skins ? [...skins].sort((a, b) => Number(pinned.includes(b.id)) - Number(pinned.includes(a.id))) : null),
    [skins, pinned],
  );

  const run = async (kind: "wear" | "add" | "other", work: () => Promise<string>) => {
    setBusy(kind);
    setNotice(null);
    try {
      setNotice({ tone: "good", text: await work() });
    } catch (error) {
      setNotice({ tone: "bad", text: errorMessage(error) });
    } finally {
      setBusy(null);
    }
  };

  const show = (added: SkinEntry) => {
    setTab("mine");
    setShown({ from: "library", id: added.id });
    setAdding(false);
  };

  const addFile = (chosen: File) => {
    if (!/\.png$/i.test(chosen.name) && chosen.type !== "image/png") {
      setNotice({ tone: "bad", text: t("skins.notPng") });
      return;
    }
    void run("add", async () => {
      // Which arms it was drawn for can be changed next to the preview.
      const added = await api.addSkinFile(chosen.name.replace(/\.png$/i, "").slice(0, 32) || "My skin", "classic", await fileAsBase64(chosen));
      await reloadLibrary();
      show(added);
      return t("skins.added", { name: added.name });
    });
  };

  const addFrom = (event: FormEvent) => {
    event.preventDefault();
    const text = from.trim();
    if (!text) {
      setNotice({ tone: "bad", text: t("skins.usernameNone") });
      return;
    }
    void run("add", async () => {
      const added = /^https?:\/\//i.test(text) ? await api.addSkinUrl(text, "Skin from a link", "classic") : await api.addSkinPlayer(text);
      setFrom("");
      await reloadLibrary();
      show(added);
      return t("skins.added", { name: added.name });
    });
  };

  const wear = () =>
    run("wear", async () => {
      let target = entry;
      if (!target && preset) {
        target =
          skins?.find((known) => known.name === preset.name && known.model === preset.model) ??
          (await api.addSkinFile(preset.name, preset.model, await textureToBase64(preset.texture)));
        await reloadLibrary();
      }
      if (!target) throw new Error(t("skins.usernameNone"));
      await api.applySkin(target.id);
      rememberApplied(target.id);
      setApplied(target.id);
      setShown({ from: "account" });
      look.reload();
      return t("skins.worn", { name: target.name });
    });

  const remove = (id: string, name: string) => {
    if (removing !== id) {
      setRemoving(id);
      return;
    }
    setRemoving(null);
    void run("other", async () => {
      await api.removeSkin(id);
      if (entry?.id === id) setShown({ from: "account" });
      await reloadLibrary();
      return t("skins.removed", { name });
    });
  };

  const changeArms = (arms: SkinModel) => {
    if (!entry || entry.model === arms) return;
    const before = skins;
    // Shown at once, and put back should saving fail.
    setSkins((all) => all?.map((known) => (known.id === entry.id ? { ...known, model: arms } : known)) ?? null);
    void run("other", async () => {
      try {
        await api.setSkinModel(entry.id, arms);
      } catch (error) {
        setSkins(before);
        throw error;
      }
      return t("skins.armsChanged", { model: t(arms === "slim" ? "skins.slim" : "skins.classic") });
    });
  };

  const drop = (event: DragEvent) => {
    event.preventDefault();
    setDropping(false);
    const dropped = event.dataTransfer.files?.[0];
    if (dropped) addFile(dropped);
  };

  const signedIn = Boolean(look.uuid);
  const armsName = t(model === "slim" ? "skins.slim" : "skins.classic");

  return (
    <div
      className="page wardrobe-page"
      onDragOver={(event) => {
        event.preventDefault();
        setDropping(true);
      }}
      onDragLeave={(event) => {
        if (!event.currentTarget.contains(event.relatedTarget as Node | null)) setDropping(false);
      }}
      onDrop={drop}
    >
      <PageHeader
        title={t("skins.title")}
        actions={
          <Button variant="primary" icon={<Icon name="add" />} aria-expanded={adding} aria-controls="add-skin" onClick={() => setAdding((is) => !is)}>
            {t("skins.add")}
          </Button>
        }
      >
        {t("skins.subtitle")}
      </PageHeader>

      {notice && <p className={`page-notice is-${notice.tone}`} role={notice.tone === "bad" ? "alert" : "status"}>{notice.text}</p>}

      {adding && (
        <section id="add-skin" className="add-skin" aria-label={t("skins.add")}>
          <div>
            <Button icon={<Icon name="upload" size={16} />} loading={busy === "add"} onClick={() => file.current?.click()}>
              {t("skins.choosePng")}
            </Button>
            <p>{t("skins.dropHint")}</p>
          </div>
          <form onSubmit={addFrom}>
            <label htmlFor="skin-from">{t("skins.fromPlayer")}</label>
            <div>
              <input id="skin-from" className="input" value={from} placeholder={t("skins.fromPlayerPlaceholder")} autoComplete="off" spellCheck={false} onChange={(event) => setFrom(event.target.value)} />
              <Button type="submit" disabled={busy !== null}>
                {t("skins.addButton")}
              </Button>
            </div>
          </form>
        </section>
      )}
      <input
        ref={file}
        type="file"
        accept="image/png"
        className="visually-hidden"
        tabIndex={-1}
        aria-label={t("skins.choosePng")}
        onChange={(event: ChangeEvent<HTMLInputElement>) => {
          const chosen = event.target.files?.[0];
          event.target.value = "";
          if (chosen) addFile(chosen);
        }}
      />

      <div className="wardrobe">
        <WardrobeStage
          load={player}
          turn={26}
          waiting={!skin && !look.error}
          failed={skin ? null : look.error}
          onRetry={look.reload}
          title={entry?.name ?? preset?.name ?? look.name ?? t("skins.title")}
          note={own ? (look.uuid ? t("skins.current") : t("skins.assigned")) : armsName}
        >
          {entry && (
            <Segmented
              label={t("skins.arms")}
              value={entry.model}
              options={[
                { value: "classic", label: t("skins.classic") },
                { value: "slim", label: t("skins.slim") },
              ]}
              onChange={changeArms}
            />
          )}
          {!own &&
            (signedIn ? (
              <Button variant="primary" block loading={busy === "wear"} loadingLabel={t("skins.wearing")} disabled={busy !== null} onClick={() => void wear()}>
                {t("skins.wear")}
              </Button>
            ) : (
              <>
                <p>{t("skins.wearNeedsAccount")}</p>
                <Button variant="primary" block onClick={onSignIn}>
                  {t("header.signIn")}
                </Button>
              </>
            ))}
          {!own && (
            <Button variant="ghost" size="sm" block onClick={() => setShown({ from: "account" })}>
              {t("skins.showCurrent")}
            </Button>
          )}
          {own && signedIn && (
            <div className="wardrobe-pair">
              <Button
                block
                disabled={busy !== null || !look.skin}
                onClick={() =>
                  void run("other", async () => {
                    await api.addSkinPlayer(look.name!);
                    await reloadLibrary();
                    setTab("mine");
                    return t("skins.savedCurrent");
                  })
                }
              >
                {t("skins.saveCurrent")}
              </Button>
              <IconButton label={t("skins.refresh")} icon={<Icon name="refresh" />} variant="secondary" disabled={look.loading} onClick={look.reload} />
            </div>
          )}
        </WardrobeStage>

        <div className="wardrobe-list">
          <div className="tab-bar" role="tablist" aria-label={t("skins.title")}>
            {(["mine", "minecraft"] as const).map((id) => (
              <button key={id} type="button" role="tab" aria-selected={tab === id} onClick={() => setTab(id)}>
                {t(id === "mine" ? "skins.mine" : "skins.defaults")}
                {id === "mine" && Boolean(skins?.length) && <small>{skins!.length}</small>}
              </button>
            ))}
          </div>

          {tab === "mine" && loadError && (
            <Banner tone="warn" title={t("skins.loadFailed")} actions={<Button size="sm" onClick={() => void reloadLibrary()}>{t("common.tryAgain")}</Button>}>
              {loadError}
            </Banner>
          )}
          {tab === "mine" && mine === null && <Skeleton label={t("common.loading")} lines={3} />}
          {tab === "mine" && mine?.length === 0 && !loadError && (
            <EmptyState
              icon="duo:skin"
              title={t("skins.emptyTitle")}
              action={<Button onClick={() => setTab("minecraft")}>{t("skins.defaults")}</Button>}
            >
              {t("skins.emptyText")}
            </EmptyState>
          )}
          {tab === "mine" && Boolean(mine?.length) && (
            <ul className="picks">
              {mine!.map((known) => (
                <SkinPick
                  key={known.id}
                  name={known.name}
                  texture={known.dataUrl}
                  model={known.model}
                  worn={applied === known.id && signedIn}
                  picked={entry?.id === known.id}
                  onPick={() => {
                    setRemoving(null);
                    setShown({ from: "library", id: known.id });
                  }}
                >
                  <button
                    type="button"
                    aria-pressed={pinned.includes(known.id)}
                    aria-label={t(pinned.includes(known.id) ? "skins.unpin" : "skins.pin", { name: known.name })}
                    title={t(pinned.includes(known.id) ? "skins.unpin" : "skins.pin", { name: known.name })}
                    onClick={() => toggleFavoriteSkin(known.id)}
                  >
                    <Icon name={pinned.includes(known.id) ? "star_full" : "star"} size={16} />
                  </button>
                  <button
                    type="button"
                    className={removing === known.id ? "is-danger" : ""}
                    disabled={busy !== null}
                    aria-label={t(removing === known.id ? "skins.removeSure" : "skins.remove", { name: known.name })}
                    title={t(removing === known.id ? "skins.removeSure" : "skins.remove", { name: known.name })}
                    onClick={() => remove(known.id, known.name)}
                    onBlur={() => setRemoving(null)}
                  >
                    <Icon name="delete" size={16} />
                  </button>
                </SkinPick>
              ))}
            </ul>
          )}
          {tab === "minecraft" && (
            <ul className="picks">
              {OFFICIAL_DEFAULT_SKINS.map((known) => (
                <SkinPick
                  key={known.id}
                  name={known.name}
                  texture={known.texture}
                  model={known.model}
                  worn={false}
                  picked={preset?.id === known.id}
                  onPick={() => setShown({ from: "minecraft", skin: known })}
                />
              ))}
            </ul>
          )}
        </div>
      </div>

      {dropping && (
        <div className="drop-here" aria-hidden="true">
          <Icon name="upload" size={32} />
          {t("skins.dropHere")}
        </div>
      )}
    </div>
  );
}

function SkinPick({ name, texture, model, worn, picked, onPick, children }: {
  name: string;
  texture: string;
  model: SkinModel;
  worn: boolean;
  picked: boolean;
  onPick: () => void;
  children?: ReactNode;
}) {
  const { t } = useTranslation();
  const load = useCallback(async () => [await skinActor(texture, model)], [texture, model]);
  return (
    <PickCard
      name={name}
      note={t(model === "slim" ? "skins.slim" : "skins.classic")}
      badge={worn ? t("skins.inUse") : null}
      picked={picked}
      load={load}
      turn={26}
      frame="player"
      instead={{ icon: "duo:skin" }}
      onPick={onPick}
    >
      {children}
    </PickCard>
  );
}
