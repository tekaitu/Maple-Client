/**
 * Official Minecraft website artwork per version family (sourced from minecraft.net),
 * paired with lightweight inline SVG biome fallbacks if an asset fails to load.
 */

interface BiomePalette {
  skyTop: string;
  skyBottom: string;
  sun: string;
  farHill: string;
  midHill: string;
  nearHill: string;
  accent: string;
}

function makeBiomeSvg(p: BiomePalette, seed: number): string {
  const shift = (seed % 5) * 14;
  const svg =
    `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 640 360" preserveAspectRatio="xMidYMid slice">` +
    `<defs><linearGradient id="g" x1="0" y1="0" x2="0.2" y2="1">` +
    `<stop offset="0%" stop-color="${p.skyTop}"/><stop offset="100%" stop-color="${p.skyBottom}"/></linearGradient></defs>` +
    `<rect width="640" height="360" fill="url(#g)"/>` +
    `<rect x="${470 - shift}" y="54" width="52" height="52" rx="4" fill="${p.sun}" opacity="0.92"/>` +
    `<rect x="${90 + shift}" y="68" width="96" height="22" fill="#ffffff" opacity="0.14"/>` +
    `<rect x="${112 + shift}" y="52" width="52" height="16" fill="#ffffff" opacity="0.14"/>` +
    `<rect x="${280 - shift}" y="96" width="84" height="18" fill="#ffffff" opacity="0.1"/>` +
    `<polygon points="0,360 0,210 ${160 + shift},142 ${350 + shift},230 520,156 640,206 640,360" fill="${p.farHill}"/>` +
    `<polygon points="0,360 0,262 ${195 - shift},204 ${390},272 ${545 + shift},216 640,254 640,360" fill="${p.midHill}"/>` +
    `<polygon points="0,360 0,302 180,264 380,308 560,266 640,294 640,360" fill="${p.nearHill}"/>` +
    `<rect x="${440 - shift}" y="198" width="12" height="58" fill="#4f3322"/>` +
    `<polygon points="${446 - shift},138 ${406 - shift},210 ${486 - shift},210" fill="${p.accent}"/>` +
    `<rect x="${126 + shift}" y="228" width="10" height="44" fill="#4f3322"/>` +
    `<polygon points="${131 + shift},180 ${98 + shift},238 ${164 + shift},238" fill="${p.accent}" opacity="0.9"/>` +
    `</svg>`;
  return `data:image/svg+xml,${encodeURIComponent(svg)}`;
}

export const FALLBACK_SVG_ART = makeBiomeSvg(
  { skyTop: "#252926", skyBottom: "#3d443d", sun: "#d99b52", farHill: "#313731", midHill: "#262b26", nearHill: "#1b1f1b", accent: "#71927c" },
  9,
);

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
  if (parts[0] !== "1" || !Number.isFinite(minor)) return null;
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
