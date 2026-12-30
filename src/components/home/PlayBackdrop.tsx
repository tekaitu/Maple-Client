import { useEffect, useRef, useState, type CSSProperties, type PointerEvent } from "react";
import { errorMessage } from "../../api/client";
import {
  BUILT_IN_BACKGROUNDS,
  MAX_ZOOM,
  backgroundSrc,
  chooseBackground,
  loadOwnPicture,
  removeOwnPicture,
  resetBackground,
  saveOwnPicture,
  setBackgroundView,
  usePlayBackground,
} from "../../core/playBackground";
import { versionArt } from "../../core/art";
import { useTranslation } from "../../i18n";
import { Button } from "../Button";
import { Icon } from "../Icon";
import { Slider } from "../Slider";

/** The picture behind the Play area. While it is edited it can be dragged into place. */
export function PlayBackdrop({ version, editing }: { version: string; editing: boolean }) {
  const background = usePlayBackground();
  const [broken, setBroken] = useState<string | null>(null);
  const picture = useRef<HTMLImageElement>(null);
  const grab = useRef<{ x: number; y: number; from: { x: number; y: number } } | null>(null);
  const { view } = background;

  useEffect(() => {
    if (background.choice === "custom") void loadOwnPicture();
  }, [background.choice]);

  const src = backgroundSrc(background, version);
  if (!src || src === broken) return null;

  const onPointerDown = (event: PointerEvent<HTMLDivElement>) => {
    if (event.button !== 0) return;
    event.currentTarget.setPointerCapture(event.pointerId);
    grab.current = { x: event.clientX, y: event.clientY, from: { x: view.x, y: view.y } };
  };
  const onPointerMove = (event: PointerEvent<HTMLDivElement>) => {
    const start = grab.current;
    const image = picture.current;
    if (!start || !image) return;
    const box = event.currentTarget;
    // How much of the picture lies outside the frame decides how far one pixel moves it.
    const cover = Math.max(box.clientWidth / image.naturalWidth, box.clientHeight / image.naturalHeight) * view.zoom;
    const hiddenX = image.naturalWidth * cover - box.clientWidth;
    const hiddenY = image.naturalHeight * cover - box.clientHeight;
    setBackgroundView({
      x: hiddenX > 1 ? start.from.x - ((event.clientX - start.x) / hiddenX) * 100 : start.from.x,
      y: hiddenY > 1 ? start.from.y - ((event.clientY - start.y) / hiddenY) * 100 : start.from.y,
    });
  };
  const drop = () => {
    grab.current = null;
  };

  return (
    <div
      className={`play-backdrop ${editing ? "is-editing" : ""}`.trim()}
      style={{ "--dim": `${view.dim}%` } as CSSProperties}
      {...(editing ? { onPointerDown, onPointerMove, onPointerUp: drop, onPointerCancel: drop } : {})}
    >
      <img
        ref={picture}
        src={src}
        alt=""
        decoding="async"
        draggable={false}
        style={{ objectPosition: `${view.x}% ${view.y}%`, transformOrigin: `${view.x}% ${view.y}%`, transform: view.zoom > 1 ? `scale(${view.zoom})` : undefined }}
        onError={() => setBroken(src)}
      />
    </div>
  );
}

/** Choosing the picture, right on the Play area, so every change is seen where it will be. */
export function BackgroundPicker({ version, onDone }: { version: string; onDone: () => void }) {
  const { t } = useTranslation();
  const background = usePlayBackground();
  const { choice, view, picture, pictureState } = background;
  const input = useRef<HTMLInputElement>(null);
  const [busy, setBusy] = useState(false);
  const [problem, setProblem] = useState<string | null>(null);

  useEffect(() => {
    void loadOwnPicture();
    const onKey = (event: KeyboardEvent) => {
      if (event.key !== "Escape") return;
      event.preventDefault();
      onDone();
    };
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, [onDone]);

  const run = async (work: () => Promise<void>) => {
    setBusy(true);
    setProblem(null);
    try {
      await work();
    } catch (error) {
      setProblem(errorMessage(error));
    } finally {
      setBusy(false);
    }
  };

  const name = (id: string) =>
    id === "auto" ? t("launcher.backgroundAuto") : id === "plain" ? t("launcher.backgroundPlain") : id === "custom" ? t("launcher.backgroundOwn") : `Minecraft ${id}`;

  return (
    <div className="bg-picker glass" role="region" aria-label={t("launcher.background")}>
      <div className="bg-picker__choices" role="radiogroup" aria-label={t("launcher.background")}>
        <input
          ref={input}
          type="file"
          accept="image/png,image/jpeg,image/webp"
          hidden
          aria-label={t("launcher.backgroundUpload")}
          onChange={(event) => {
            const file = event.target.files?.[0];
            event.target.value = "";
            if (file) void run(() => saveOwnPicture(file));
          }}
        />
        <button type="button" className="bg-tile is-upload" disabled={busy} onClick={() => input.current?.click()}>
          <span>{busy ? <i className="ui-btn-spinner" /> : <Icon name="upload" />}</span>
          <small>{t("launcher.backgroundUpload")}</small>
        </button>
        {picture && (
          <button type="button" role="radio" aria-checked={choice === "custom"} className="bg-tile" onClick={() => chooseBackground("custom")}>
            <span><img src={picture} alt="" /></span>
            <small>{name("custom")}</small>
          </button>
        )}
        {BUILT_IN_BACKGROUNDS.map((id) => {
          const art = id === "plain" ? null : versionArt(id === "auto" ? version : id);
          return (
            <button key={id} type="button" role="radio" aria-checked={choice === id} className="bg-tile" onClick={() => chooseBackground(id)}>
              <span>{art && <img src={art} alt="" loading="lazy" decoding="async" />}</span>
              <small>{name(id)}</small>
            </button>
          );
        })}
      </div>
      {(problem || pictureState === "missing") && (
        <p className="bg-picker__problem" role="alert">{problem ?? t("launcher.backgroundMissing")}</p>
      )}
      <div className="bg-picker__row">
        {choice !== "plain" && (
          <>
            <label>
              {t("launcher.backgroundZoom")}
              <Slider min={1} max={MAX_ZOOM} step={0.05} value={view.zoom} onChange={(event) => setBackgroundView({ zoom: Number(event.target.value) })} />
            </label>
            <label>
              {t("launcher.backgroundDim")}
              <Slider min={0} max={80} step={5} value={view.dim} onChange={(event) => setBackgroundView({ dim: Number(event.target.value) })} />
            </label>
            <p>{t("launcher.backgroundDrag")}</p>
          </>
        )}
        <span className="bg-picker__end">
          {picture && (
            <Button size="sm" variant="ghost" disabled={busy} onClick={() => void run(removeOwnPicture)}>{t("launcher.backgroundRemove")}</Button>
          )}
          <Button size="sm" variant="ghost" onClick={resetBackground}>{t("launcher.backgroundReset")}</Button>
          <Button size="sm" variant="primary" onClick={onDone}>{t("launcher.editDone")}</Button>
        </span>
      </div>
    </div>
  );
}
