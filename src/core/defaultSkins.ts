import type { SkinModel } from "../api/types";
import stevePng from "../assets/skins/steve.png";
import alexPng from "../assets/skins/alex.png";
import noorPng from "../assets/skins/noor.png";
import sunnyPng from "../assets/skins/sunny.png";
import ariPng from "../assets/skins/ari.png";
import zuriPng from "../assets/skins/zuri.png";
import makenaPng from "../assets/skins/makena.png";
import kaiPng from "../assets/skins/kai.png";
import efePng from "../assets/skins/efe.png";

export type DefaultSkinId =
  | "steve"
  | "alex"
  | "noor"
  | "sunny"
  | "ari"
  | "zuri"
  | "makena"
  | "kai"
  | "efe";

export interface DefaultSkin {
  id: DefaultSkinId;
  name: string;
  model: SkinModel;
  texture: string;
  tagline: string;
}

/**
 * The nine official Minecraft: Java Edition default player skins extracted
 * from official game assets (64x64 textures with native Classic/Slim arm models).
 */
export const OFFICIAL_DEFAULT_SKINS: ReadonlyArray<DefaultSkin> = [
  { id: "steve", name: "Steve", model: "classic", texture: stevePng, tagline: "Classic arms" },
  { id: "alex", name: "Alex", model: "slim", texture: alexPng, tagline: "Slim arms" },
  { id: "noor", name: "Noor", model: "slim", texture: noorPng, tagline: "Slim arms" },
  { id: "sunny", name: "Sunny", model: "classic", texture: sunnyPng, tagline: "Classic arms" },
  { id: "ari", name: "Ari", model: "slim", texture: ariPng, tagline: "Slim arms" },
  { id: "zuri", name: "Zuri", model: "classic", texture: zuriPng, tagline: "Classic arms" },
  { id: "makena", name: "Makena", model: "slim", texture: makenaPng, tagline: "Slim arms" },
  { id: "kai", name: "Kai", model: "classic", texture: kaiPng, tagline: "Classic arms" },
  { id: "efe", name: "Efe", model: "slim", texture: efePng, tagline: "Slim arms" },
];

export const DEFAULT_SKIN_STORAGE_KEY = "maple.defaultSkinId";

export function defaultSkinById(id: string | null | undefined): DefaultSkin {
  const match = OFFICIAL_DEFAULT_SKINS.find((skin) => skin.id === id);
  return match ?? OFFICIAL_DEFAULT_SKINS[0];
}

export function defaultSkinForModel(model: SkinModel): DefaultSkin {
  return model === "slim" ? OFFICIAL_DEFAULT_SKINS[1] : OFFICIAL_DEFAULT_SKINS[0];
}

export function readSelectedDefaultSkinId(): DefaultSkinId {
  try {
    const saved = window.localStorage.getItem(DEFAULT_SKIN_STORAGE_KEY);
    if (saved && OFFICIAL_DEFAULT_SKINS.some((skin) => skin.id === saved)) {
      return saved as DefaultSkinId;
    }
    const legacyModel = window.localStorage.getItem("maple.playerModel");
    return legacyModel === "Steve" ? "steve" : "alex";
  } catch {
    return "alex";
  }
}

export function writeSelectedDefaultSkinId(id: DefaultSkinId): void {
  try {
    window.localStorage.setItem(DEFAULT_SKIN_STORAGE_KEY, id);
    const chosen = defaultSkinById(id);
    window.localStorage.setItem("maple.playerModel", chosen.model === "classic" ? "Steve" : "Alex");
  } catch {
    /* local convenience only */
  }
}

/**
 * Extracts raw base64 PNG data from either an inlined data URI or a Vite asset URL,
 * allowing official default skins to be saved directly into the skin library.
 */
export async function textureToBase64(textureUrl: string): Promise<string> {
  if (textureUrl.startsWith("data:")) {
    const idx = textureUrl.indexOf(",");
    return idx >= 0 ? textureUrl.slice(idx + 1) : textureUrl;
  }
  const res = await fetch(textureUrl);
  if (!res.ok) throw new Error("Could not load default skin texture.");
  const blob = await res.blob();
  return new Promise((resolve, reject) => {
    const reader = new FileReader();
    reader.onerror = () => reject(new Error("Could not encode skin texture."));
    reader.onload = () => {
      const text = String(reader.result ?? "");
      resolve(text.slice(text.indexOf(",") + 1));
    };
    reader.readAsDataURL(blob);
  });
}
