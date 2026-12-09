import type { SkinModel } from "../api/types";

/**
 * Pixel-accurate 64 × 64 Minecraft Steve (classic 4px arms) and Alex (slim 3px arms)
 * skin textures rendered as self-contained crisp-edge SVG data URLs.
 */

interface CharacterPalette {
  skin: string;
  skinMid: string;
  skinShade: string;
  hair: string;
  hairShade: string;
  hairHighlight: string;
  sclera: string;
  iris: string;
  nose: string;
  mouth: string;
  beard?: string;
  shirt: string;
  shirtShade: string;
  shirtAccent: string;
  belt?: string;
  buckle?: string;
  trousers: string;
  trousersShade: string;
  shoes: string;
  isAlex: boolean;
}

const STEVE: CharacterPalette = {
  skin: "#c6906f",
  skinMid: "#b88261",
  skinShade: "#a76e4e",
  hair: "#2f1f14",
  hairShade: "#24170e",
  hairHighlight: "#3e2a1c",
  sclera: "#ffffff",
  iris: "#4952b3",
  nose: "#9b6346",
  mouth: "#8c563a",
  beard: "#6b3e26",
  shirt: "#1fa3ad",
  shirtShade: "#198a93",
  shirtAccent: "#15757d",
  trousers: "#35389c",
  trousersShade: "#2b2d80",
  shoes: "#595959",
  isAlex: false,
};

const ALEX: CharacterPalette = {
  skin: "#f0c4a0",
  skinMid: "#e3b38d",
  skinShade: "#cf9b76",
  hair: "#c66c26",
  hairShade: "#a3521b",
  hairHighlight: "#dc7e34",
  sclera: "#ffffff",
  iris: "#4f8f38",
  nose: "#d69d78",
  mouth: "#be7e5c",
  shirt: "#659836",
  shirtShade: "#527f2a",
  shirtAccent: "#436b21",
  belt: "#5c3f28",
  buckle: "#c49a52",
  trousers: "#4e392a",
  trousersShade: "#3e2c20",
  shoes: "#362820",
  isAlex: true,
};

function rect(x: number, y: number, w: number, h: number, fill: string): string {
  return `<rect x="${x}" y="${y}" width="${w}" height="${h}" fill="${fill}"/>`;
}

function steveOrAlexBody(p: CharacterPalette): string {
  const armW = p.isAlex ? 3 : 4;
  const parts: string[] = [
    // Head base UV (0, 0, 32, 16)
    rect(0, 0, 32, 16, p.skin),
    // Top of head (8,0,8,8) & bottom (16,0,8,8)
    rect(8, 0, 8, 8, p.hair),
    rect(9, 1, 6, 3, p.hairHighlight),
    rect(16, 0, 8, 8, p.skinShade),
    // Right side (0,8,8,8), Left side (16,8,8,8), Back (24,8,8,8)
    rect(0, 8, 8, 8, p.skinMid),
    rect(16, 8, 8, 8, p.skinMid),
    rect(24, 8, 8, 8, p.hair),
    // Side hair coverage
    rect(0, 8, 8, 3, p.hair),
    rect(16, 8, 8, 3, p.hair),
    ...(p.isAlex
      ? [
          rect(0, 11, 4, 4, p.hairShade),
          rect(16, 11, 5, 3, p.hairShade),
          rect(24, 13, 8, 3, p.hairShade),
        ]
      : [
          rect(0, 11, 2, 2, p.hair),
          rect(6, 11, 2, 1, p.hair),
          rect(16, 11, 2, 1, p.hair),
          rect(22, 11, 2, 2, p.hair),
        ]),

    // Front face (8,8,8,8) — kept exact for tests & 3D head
    rect(8, 8, 8, 8, p.skin),
    // Hairline
    rect(8, 8, 8, 2, p.hair),
    rect(9, 8, 5, 1, p.hairHighlight),
    ...(p.isAlex
      ? [
          rect(8, 10, 2, 2, p.hair),
          rect(8, 12, 1, 2, p.hairShade),
          rect(14, 10, 2, 1, p.hair),
        ]
      : [
          rect(8, 10, 1, 1, p.hair),
          rect(15, 10, 1, 1, p.hair),
        ]),
    // Eyes (row y=12 on 8..16 face)
    rect(9, 12, 1, 1, p.sclera),
    rect(10, 12, 1, 1, p.iris),
    rect(13, 12, 1, 1, p.iris),
    rect(14, 12, 1, 1, p.sclera),
    // Nose bridge
    rect(11, 13, 2, 1, p.nose),
    // Mouth / beard
    ...(p.beard
      ? [
          rect(10, 14, 4, 2, p.beard),
          rect(11, 14, 2, 1, p.mouth),
        ]
      : [rect(11, 14, 2, 1, p.mouth)]),

    // Hat outer layer (32,0,32,16) — transparent base so face details are never masked
    rect(32, 0, 32, 16, "none"),
    ...(p.isAlex
      ? [
          rect(40, 8, 2, 2, p.hairHighlight),
          rect(56, 8, 8, 4, p.hairShade),
        ]
      : []),

    // Torso base UV (16, 16, 24, 16)
    rect(16, 16, 24, 16, p.shirt),
    rect(20, 16, 8, 4, p.shirt),
    rect(28, 16, 8, 4, p.shirtShade),
    rect(16, 20, 4, 12, p.shirtShade),
    rect(28, 20, 4, 12, p.shirtShade),
    rect(32, 20, 8, 12, p.shirtShade),
    // Front torso details (20,20,8,12)
    rect(22, 20, 4, 1, p.isAlex ? p.shirtAccent : p.skin),
    rect(23, 21, 2, 1, p.isAlex ? p.shirtAccent : p.skinMid),
    rect(21, 24, 6, 1, p.shirtShade),
    ...(p.isAlex && p.belt && p.buckle
      ? [
          rect(20, 29, 8, 2, p.belt),
          rect(23, 29, 2, 2, p.buckle),
          rect(20, 31, 8, 1, p.trousers),
        ]
      : [rect(20, 30, 8, 2, p.trousers)]),
    // Outer torso jacket layer transparent
    rect(16, 32, 24, 16, "none"),

    // Right arm base UV (40,16,16,16) — front is at (44,20,armW,12)
    rect(40, 16, 16, 16, p.skin),
    rect(44, 16, armW, 4, p.shirt),
    rect(40, 20, 16, 4, p.shirt),
    rect(44, 20, armW, 4, p.shirt),
    rect(44, 23, armW, 1, p.shirtShade),
    rect(44, 24, armW, 8, p.skin),
    rect(44, 31, armW, 1, p.skinShade),
    rect(40, 24, 4, 8, p.skinMid),
    rect(44 + armW, 24, 4, 8, p.skinMid),
    rect(40, 32, 16, 16, "none"),

    // Left arm base UV (32,48,16,16) — front is at (36,52,armW,12)
    rect(32, 48, 16, 16, p.skin),
    rect(36, 48, armW, 4, p.shirt),
    rect(32, 52, 16, 4, p.shirt),
    rect(36, 52, armW, 4, p.shirt),
    rect(36, 55, armW, 1, p.shirtShade),
    rect(36, 56, armW, 8, p.skin),
    rect(36, 63, armW, 1, p.skinShade),
    rect(32, 56, 4, 8, p.skinMid),
    rect(36 + armW, 56, 4, 8, p.skinMid),
    rect(48, 48, 16, 16, "none"),

    // Right leg base UV (0,16,16,16) — front is at (4,20,4,12)
    rect(0, 16, 16, 16, p.trousers),
    rect(0, 20, 4, 12, p.trousersShade),
    rect(8, 20, 8, 12, p.trousersShade),
    rect(0, 29, 16, 3, p.shoes),
    rect(0, 32, 16, 16, "none"),

    // Left leg base UV (16,48,16,16) — front is at (20,52,4,12)
    rect(16, 48, 16, 16, p.trousers),
    rect(16, 52, 4, 12, p.trousersShade),
    rect(24, 52, 8, 12, p.trousersShade),
    rect(16, 61, 16, 3, p.shoes),
    rect(0, 48, 16, 16, "none"),
  ];

  return parts.join("");
}

export function fallbackSkin(model: SkinModel): string {
  const palette = model === "slim" ? ALEX : STEVE;
  const svg =
    `<svg xmlns="http://www.w3.org/2000/svg" width="64" height="64" viewBox="0 0 64 64" shape-rendering="crispEdges">` +
    steveOrAlexBody(palette) +
    `</svg>`;
  return `data:image/svg+xml,${encodeURIComponent(svg)}`;
}

export const FALLBACK_LABEL = "Default look";
