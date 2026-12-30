import { solidAreas } from "./player";

/** A picture that the renderers can draw from. Its pixels never change once it is made. */
export interface Texture {
  width: number;
  height: number;
  /** For WebGL. */
  image: HTMLCanvasElement;
  /** Whether any pixel is half see-through. Those need a second, slower pass. */
  blends: boolean;
}

function canvas(width: number, height: number): [HTMLCanvasElement, CanvasRenderingContext2D] {
  const element = document.createElement("canvas");
  element.width = width;
  element.height = height;
  const context = element.getContext("2d", { willReadFrequently: true });
  if (!context) throw new Error("This window can't draw pictures.");
  return [element, context];
}

function finish(element: HTMLCanvasElement, context: CanvasRenderingContext2D): Texture {
  const { data } = context.getImageData(0, 0, element.width, element.height);
  let blends = false;
  for (let i = 3; i < data.length && !blends; i += 4) blends = data[i] > 8 && data[i] < 247;
  return { width: element.width, height: element.height, image: element, blends };
}

function open(url: string): Promise<HTMLImageElement> {
  return new Promise((resolve, reject) => {
    const image = new Image();
    image.onload = () => resolve(image);
    image.onerror = () => reject(new Error("The picture could not be read."));
    image.src = url;
  });
}

/** The window's security policy lets pictures in as data addresses, but not as `blob:` ones. */
function dataUrl(bytes: Uint8Array): Promise<string> {
  return new Promise((resolve, reject) => {
    const reader = new FileReader();
    reader.onload = () => resolve(reader.result as string);
    reader.onerror = () => reject(new Error("The picture could not be read."));
    reader.readAsDataURL(new Blob([bytes as BlobPart], { type: "image/png" }));
  });
}

/** A picture from bytes, a data address or one of the launcher's own files. */
export async function readTexture(source: Uint8Array | string): Promise<Texture> {
  const image = await open(typeof source === "string" ? source : await dataUrl(source));
  if (image.naturalWidth < 1 || image.naturalWidth * image.naturalHeight > 33_554_432) throw new Error("The picture is too large.");
  const [element, context] = canvas(image.naturalWidth, image.naturalHeight);
  context.drawImage(image, 0, 0);
  return finish(element, context);
}

/**
 * A skin as Minecraft reads it: the first layer is always solid, and the hat of an old skin without
 * any see-through pixel is left out, because such skins have a black box there.
 */
export async function readSkin(source: string): Promise<{ texture: Texture; legacy: boolean }> {
  const { image, width, height } = await readTexture(source);
  const legacy = height * 2 === width;
  if (width < 64 || width % 64 !== 0 || (width !== height && !legacy)) throw new Error(`A skin can't be ${width} by ${height} pixels.`);
  const context = image.getContext("2d", { willReadFrequently: true })!;
  const by = width / 64;
  const pixels = context.getImageData(0, 0, width, height);
  if (legacy) {
    let hidden = false;
    for (let y = 0; y < 16 * by && !hidden; y += 1) {
      for (let x = 32 * by; x < width && !hidden; x += 1) hidden = pixels.data[(y * width + x) * 4 + 3] < 128;
    }
    if (!hidden) {
      for (let y = 0; y < 16 * by; y += 1) for (let x = 32 * by; x < width; x += 1) pixels.data[(y * width + x) * 4 + 3] = 0;
    }
  }
  for (const [x0, y0, x1, y1] of solidAreas(legacy)) {
    for (let y = y0 * by; y < y1 * by; y += 1) for (let x = x0 * by; x < x1 * by; x += 1) pixels.data[(y * width + x) * 4 + 3] = 255;
  }
  context.putImageData(pixels, 0, 0);
  return { texture: finish(image, context), legacy };
}

/** Some graphics cards can't hold a picture larger than this. */
const LONGEST = 4096;

/** Lays the frames of a tall sheet out in several columns, so that every graphics card can hold it. */
export function rearranged(sheet: Texture, frame: { width: number; height: number; columns: number; rows: number }) {
  if (Math.max(sheet.width, sheet.height) <= LONGEST) return { texture: sheet, columns: frame.columns, rows: frame.rows };
  const count = frame.columns * frame.rows;
  const columns = Math.max(1, Math.floor(LONGEST / frame.width));
  const rows = Math.ceil(count / columns);
  const [element, context] = canvas(columns * frame.width, rows * frame.height);
  for (let i = 0; i < count; i += 1) {
    const from = [(i % frame.columns) * frame.width, Math.floor(i / frame.columns) * frame.height];
    const to = [(i % columns) * frame.width, Math.floor(i / columns) * frame.height];
    context.drawImage(sheet.image, from[0], from[1], frame.width, frame.height, to[0], to[1], frame.width, frame.height);
  }
  return { texture: { width: element.width, height: element.height, image: element, blends: sheet.blends }, columns, rows };
}
