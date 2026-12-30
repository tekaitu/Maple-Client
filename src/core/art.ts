/**
 * Official Minecraft website artwork per version family (sourced from minecraft.net),
 * falling back to an authentic bundled Minecraft texture if a key art asset fails to load.
 */
export const FALLBACK_SVG_ART = "/assets/minecraft/grass_block.png";

/** Key art Maple uses from official Minecraft updates. `full` is for banners, `card` is for version cards. */
export const ART = {
  summer: { full: "/assets/versions/1-20.jpg", card: "/assets/versions/1-20.jpg" },
  trials: { full: "/assets/versions/1-21.jpg", card: "/assets/versions/1-21.jpg" },
  wilderness: { full: "/assets/versions/1-19.jpg", card: "/assets/versions/1-19.jpg" },
} as const;

export type ArtId = keyof typeof ART;
const ART_IDS: ArtId[] = ["summer", "trials", "wilderness"];

export function seedFrom(text: string): number {
  let h = 2166136261;
  for (let i = 0; i < text.length; i++) {
    h ^= text.charCodeAt(i);
    h = Math.imul(h, 16777619);
  }
  return h >>> 0;
}

/**
 * Official Minecraft website artwork mapped to each Java Edition release family:
 * - 1.21: Tricky Trials key art
 * - 1.20: Trails & Tales key art
 * - 1.19: The Wild Update key art
 * - 1.18: Caves & Cliffs Part II key art
 * - 1.17: Caves & Cliffs Part I key art
 * - 1.16: Nether Update key art
 * - 1.12: World of Color key art
 * - 1.8:  Bountiful Update (Guardian / Ocean Monument) key art
 */
const FAMILY_ART_LIST: ReadonlyArray<{ minor: number; src: string }> = [
  { minor: 21, src: "/assets/versions/1-21.jpg" },
  { minor: 20, src: "/assets/versions/1-20.jpg" },
  { minor: 19, src: "/assets/versions/1-19.jpg" },
  { minor: 18, src: "/assets/versions/1-18.jpg" },
  { minor: 17, src: "/assets/versions/1-17.jpg" },
  { minor: 16, src: "/assets/versions/1-16.jpg" },
  { minor: 12, src: "/assets/versions/1-12.jpg" },
  { minor: 8, src: "/assets/versions/1-8.jpg" },
];

/** Official Update Aquatic artwork from minecraft.net for 1.9 - 1.15 releases. */
export const LEGACY_ART = "/assets/versions/other.jpg";

/** The official Minecraft picture that belongs to a version, or null for snapshots and unusual numbers. */
export function versionArt(version: string): string | null {
  const parts = version.split(".");
  const minor = Number(parts[1]);
  if (!Number.isFinite(minor)) return null;
  // Releases numbered by year have no picture of their own here yet; they follow 1.21.
  if (Number(parts[0]) >= 26) return FAMILY_ART_LIST[0].src;
  if (parts[0] !== "1") return null;
  return FAMILY_ART_LIST.find((entry) => entry.minor === minor)?.src ?? LEGACY_ART;
}

export function cardArt(version: string, extra = ""): { src: string; position: string; zoom: number } {
  const art = versionArt(version);
  if (art) return { src: art, position: "50% 44%", zoom: 1.18 };
  const h2 = seedFrom(`${version}${extra}`);
  const id = ART_IDS[(h2 >>> 4) % ART_IDS.length];
  const x = 15 + (h2 % 71);
  const y = 25 + ((h2 >>> 8) % 51);
  const zoom = 1.15 + ((h2 >>> 16) % 30) / 100;
  return { src: ART[id].card, position: `${x}% ${y}%`, zoom };
}
