import { useSyncExternalStore } from "react";
import { api } from "../api/client";
import { versionArt } from "./art";

/** The picture behind the Play area: Minecraft's art for the version, a fixed one, the player's own, or none. */
export type BuiltInBackground = "auto" | "plain" | "1.21" | "1.20" | "1.19" | "1.18" | "1.17" | "1.16" | "1.12" | "1.8";
export type BackgroundChoice = BuiltInBackground | "custom";

export const BUILT_IN_BACKGROUNDS: readonly BuiltInBackground[] = ["auto", "1.21", "1.20", "1.19", "1.18", "1.17", "1.16", "1.12", "1.8", "plain"];

/** Which part of the picture is visible, in percent, how far it is enlarged, and how much it is darkened for the text. */
export interface BackgroundView {
  x: number;
  y: number;
  zoom: number;
  dim: number;
}

/** Minecraft's art carries its title in the upper third, so the scene below it is shown. */
export const DEFAULT_VIEW: Readonly<BackgroundView> = { x: 50, y: 88, zoom: 1, dim: 30 };
const CUSTOM_VIEW: Readonly<BackgroundView> = { ...DEFAULT_VIEW, y: 50 };
export const MAX_ZOOM = 3;

export interface PlayBackground {
  choice: BackgroundChoice;
  view: BackgroundView;
  /** The player's own picture once it was read. "missing": chosen, but the file is gone or damaged. */
  picture: string | null;
  pictureState: "none" | "loading" | "ready" | "missing";
}

const KEY = "maple.playBackground.v1";
const OLD_KEY = "maple.heroArt.v1";
const listeners = new Set<() => void>();

const defaultView = (choice: BackgroundChoice): BackgroundView => ({ ...(choice === "custom" ? CUSTOM_VIEW : DEFAULT_VIEW) });
const between = (value: unknown, min: number, max: number, fallback: number) => {
  const number = Number(value);
  return value !== null && value !== undefined && Number.isFinite(number) ? Math.min(max, Math.max(min, number)) : fallback;
};

function readView(raw: unknown, choice: BackgroundChoice): BackgroundView {
  const saved = (typeof raw === "object" && raw !== null ? raw : {}) as Partial<BackgroundView>;
  const base = defaultView(choice);
  return {
    x: between(saved.x, 0, 100, base.x),
    y: between(saved.y, 0, 100, base.y),
    zoom: between(saved.zoom, 1, MAX_ZOOM, base.zoom),
    dim: between(saved.dim, 0, 80, base.dim),
  };
}

function load(): PlayBackground {
  let choice: BackgroundChoice = "auto";
  let view: unknown = null;
  let hasPicture = false;
  try {
    const saved = JSON.parse(window.localStorage.getItem(KEY) ?? "null") as Record<string, unknown> | null;
    const wanted = saved ? saved.choice : window.localStorage.getItem(OLD_KEY);
    if (wanted === "custom" || BUILT_IN_BACKGROUNDS.includes(wanted as BuiltInBackground)) choice = wanted as BackgroundChoice;
    view = saved?.view;
    hasPicture = saved?.hasPicture === true;
  } catch {
    /* the default is fine */
  }
  return { choice, view: readView(view, choice), picture: null, pictureState: hasPicture ? "loading" : "none" };
}

let state = load();
let reading: Promise<void> | null = null;

function show(next: PlayBackground): void {
  state = next;
  try {
    window.localStorage.setItem(
      KEY,
      JSON.stringify({ choice: next.choice, view: next.view, hasPicture: next.pictureState !== "none" }),
    );
  } catch {
    /* remembered when possible */
  }
  listeners.forEach((listener) => listener());
}

/** Reads the player's picture from the launcher's folder. It is only read when something shows it. */
export function loadOwnPicture(): Promise<void> {
  if (state.pictureState !== "loading") return Promise.resolve();
  reading ??= api
    .readPlayBackground()
    .then((picture) => show({ ...state, picture, pictureState: picture ? "ready" : "missing" }))
    .catch(() => show({ ...state, picture: null, pictureState: "missing" }))
    .finally(() => {
      reading = null;
    });
  return reading;
}

export function chooseBackground(choice: BackgroundChoice): void {
  if (choice !== state.choice) show({ ...state, choice, view: defaultView(choice) });
}

export const setBackgroundView = (view: Partial<BackgroundView>): void =>
  show({ ...state, view: readView({ ...state.view, ...view }, state.choice) });

export const resetBackground = (): void => show({ ...state, choice: "auto", view: defaultView("auto") });

/** Checks, shrinks and saves a picture from the player's computer, and shows it. Rejects with a sentence for the player. */
export async function saveOwnPicture(file: File): Promise<void> {
  const picture = await preparePicture(file);
  await api.savePlayBackground(picture);
  show({ choice: "custom", view: defaultView("custom"), picture, pictureState: "ready" });
}

export async function removeOwnPicture(): Promise<void> {
  await api.savePlayBackground(null);
  const choice = state.choice === "custom" ? "auto" : state.choice;
  show({ choice, view: choice === state.choice ? state.view : defaultView(choice), picture: null, pictureState: "none" });
}

export function usePlayBackground(): PlayBackground {
  return useSyncExternalStore((listener) => {
    listeners.add(listener);
    return () => listeners.delete(listener);
  }, () => state);
}

/** What to show for a choice. A missing picture of the player's own falls back to the version's art. */
export function backgroundSrc(background: PlayBackground, version: string): string | null {
  const { choice } = background;
  if (choice === "plain") return null;
  if (choice === "custom") {
    if (background.pictureState === "loading") return null;
    return background.picture ?? versionArt(version);
  }
  return versionArt(choice === "auto" ? version : choice);
}

export const MAX_FILE_MB = 25;
const MAX_SIDE = 2560;
const MIN_WIDTH = 640;
const MIN_HEIGHT = 240;

/** The kind of a picture by its first bytes, because a file name can say anything. */
export function pictureKind(bytes: Uint8Array): "image/png" | "image/jpeg" | "image/webp" | null {
  const text = (from: number, to: number) => String.fromCharCode(...bytes.slice(from, to));
  if (bytes[0] === 0x89 && text(1, 4) === "PNG") return "image/png";
  if (bytes[0] === 0xff && bytes[1] === 0xd8 && bytes[2] === 0xff) return "image/jpeg";
  if (text(0, 4) === "RIFF" && text(8, 12) === "WEBP") return "image/webp";
  return null;
}

function readAsDataUrl(blob: Blob): Promise<string> {
  return new Promise((resolve, reject) => {
    const reader = new FileReader();
    reader.onload = () => resolve(String(reader.result));
    reader.onerror = () => reject(new Error("The picture could not be read."));
    reader.readAsDataURL(blob);
  });
}

/**
 * Redraws the picture no larger than the Play area ever needs. That keeps memory low, drops anything hidden in the file such
 * as the place a photo was taken, and proves that it really is a picture.
 */
async function preparePicture(file: File): Promise<string> {
  if (file.size > MAX_FILE_MB * 1024 * 1024) throw new Error(`This picture is larger than ${MAX_FILE_MB} MB. Choose a smaller one.`);
  const kind = pictureKind(new Uint8Array(await file.slice(0, 16).arrayBuffer()));
  if (!kind) throw new Error("Choose a PNG, JPEG or WebP picture.");
  const image = new Image();
  image.src = await readAsDataUrl(new Blob([file], { type: kind }));
  try {
    await image.decode();
  } catch {
    throw new Error("This file is damaged. Choose another picture.");
  }
  const { naturalWidth: width, naturalHeight: height } = image;
  if (width < MIN_WIDTH || height < MIN_HEIGHT) {
    throw new Error(`This picture is ${width} x ${height}. It needs at least ${MIN_WIDTH} x ${MIN_HEIGHT} pixels to look sharp.`);
  }
  const scale = Math.min(1, MAX_SIDE / Math.max(width, height));
  const canvas = document.createElement("canvas");
  canvas.width = Math.round(width * scale);
  canvas.height = Math.round(height * scale);
  const paint = canvas.getContext("2d");
  if (!paint) throw new Error("The picture could not be prepared.");
  paint.imageSmoothingQuality = "high";
  // A picture with see-through parts stands on the dark surface of the Play area.
  paint.fillStyle = "#141416";
  paint.fillRect(0, 0, canvas.width, canvas.height);
  paint.drawImage(image, 0, 0, canvas.width, canvas.height);
  return canvas.toDataURL("image/jpeg", 0.88);
}
