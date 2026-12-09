/**
 * Crisp voxel/biome SVG artwork generated inline as data URLs so every version
 * family and key-art surface stays lightweight, crisp at any DPI, and matched
 * to Maple's botanical + ember palette without legacy photo assets.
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

const KEY_ART = {
  summer: makeBiomeSvg(
    {
      skyTop: "#2b4235",
      skyBottom: "#46684b",
      sun: "#efa044",
      farHill: "#3a5a44",
      midHill: "#2c4936",
      nearHill: "#1f3728",
      accent: "#e55416",
    },
    1,
  ),
  trials: makeBiomeSvg(
    {
      skyTop: "#252f33",
      skyBottom: "#3c5452",
      sun: "#e57b39",
      farHill: "#304444",
      midHill: "#253636",
      nearHill: "#192626",
      accent: "#d98b3a",
    },
    2,
  ),
  wilderness: makeBiomeSvg(
    {
      skyTop: "#1f2e28",
      skyBottom: "#334d3d",
      sun: "#e69447",
      farHill: "#2a4234",
      midHill: "#21362a",
      nearHill: "#17271e",
      accent: "#5e8f67",
    },
    3,
  ),
} as const;

/** Key art Maple uses. `full` is for banners, `card` is for version cards. */
export const ART = {
  summer: { full: KEY_ART.summer, card: KEY_ART.summer },
  trials: { full: KEY_ART.trials, card: KEY_ART.trials },
  wilderness: { full: KEY_ART.wilderness, card: KEY_ART.wilderness },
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

const FAMILY_ART_LIST: ReadonlyArray<{ minor: number; src: string }> = [
  {
    minor: 21,
    src: makeBiomeSvg(
      { skyTop: "#22362d", skyBottom: "#3c5e4a", sun: "#f0a448", farHill: "#2e4b3c", midHill: "#233c2f", nearHill: "#192d23", accent: "#e55416" },
      21,
    ),
  },
  {
    minor: 20,
    src: makeBiomeSvg(
      { skyTop: "#362b33", skyBottom: "#5c4652", sun: "#f4b178", farHill: "#493744", midHill: "#3a2b36", nearHill: "#291e26", accent: "#d97894" },
      20,
    ),
  },
  {
    minor: 19,
    src: makeBiomeSvg(
      { skyTop: "#182426", skyBottom: "#284140", sun: "#52a99c", farHill: "#213638", midHill: "#1a2b2d", nearHill: "#121f21", accent: "#3f8d84" },
      19,
    ),
  },
  {
    minor: 18,
    src: makeBiomeSvg(
      { skyTop: "#25313b", skyBottom: "#3e5361", sun: "#f1b76b", farHill: "#314450", midHill: "#273742", nearHill: "#1c2831", accent: "#6d9c76" },
      18,
    ),
  },
  {
    minor: 17,
    src: makeBiomeSvg(
      { skyTop: "#2d2838", skyBottom: "#4c3f59", sun: "#e58f4e", farHill: "#3d3348", midHill: "#30273a", nearHill: "#211b29", accent: "#c96f3b" },
      17,
    ),
  },
  {
    minor: 16,
    src: makeBiomeSvg(
      { skyTop: "#361e1d", skyBottom: "#5c2f28", sun: "#ff7d3b", farHill: "#472522", midHill: "#381c1a", nearHill: "#271312", accent: "#e55416" },
      16,
    ),
  },
  {
    minor: 12,
    src: makeBiomeSvg(
      { skyTop: "#273428", skyBottom: "#445c40", sun: "#e8b458", farHill: "#354a34", midHill: "#293a28", nearHill: "#1e2b1d", accent: "#81a55e" },
      12,
    ),
  },
  {
    minor: 8,
    src: makeBiomeSvg(
      { skyTop: "#2b2924", skyBottom: "#4b453a", sun: "#ef9d42", farHill: "#3b362e", midHill: "#2d2923", nearHill: "#201d19", accent: "#d76128" },
      8,
    ),
  },
];

export const LEGACY_ART = makeBiomeSvg(
  { skyTop: "#252926", skyBottom: "#3d443d", sun: "#d99b52", farHill: "#313731", midHill: "#262b26", nearHill: "#1b1f1b", accent: "#71927c" },
  9,
);

/** The picture that belongs to a version, or null for snapshots and unusual numbers. */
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
