import { api } from "../api/client";
import type { MapleCosmeticAnimation, MapleCosmeticItem, SkinModel } from "../api/types";
import { capeFrames } from "./cape";
import { kindOf } from "./kinds";
import { readModel, runtimeInterpretationToPreview } from "./model";
import { cape, cosmetic, isDrawnAsCape, player, type Actor, type CapeSheet, type ReadyModel } from "./scene";
import { readSkin, readTexture, rearranged } from "./texture";

/**
 * Keeps what was read last, so that a cosmetic shown twice is read once. Something that failed is
 * forgotten, so that the next try starts afresh.
 */
class Recent<T> {
  private readonly items = new Map<string, Promise<T>>();
  constructor(private readonly most: number) {}

  get(key: string, make: () => Promise<T>): Promise<T> {
    const known = this.items.get(key);
    if (known) {
      this.items.delete(key);
      this.items.set(key, known);
      return known;
    }
    const made = make();
    this.items.set(key, made);
    made.catch(() => {
      if (this.items.get(key) === made) this.items.delete(key);
    });
    if (this.items.size > this.most) this.items.delete(this.items.keys().next().value!);
    return made;
  }

  clear(): void {
    this.items.clear();
  }
}

const skins = new Recent<{ actor: (model: SkinModel) => Actor }>(12);
const capes = new Recent<CapeSheet>(16);
const models = new Recent<ReadyModel>(12);
const runtimePackages = new Recent<Awaited<ReturnType<typeof api.mapleCosmeticRuntimePackage>>>(48);

export function skinActor(source: string, model: SkinModel): Promise<Actor> {
  return skins
    .get(source, async () => {
      const { texture, legacy } = await readSkin(source);
      const made = new Map<SkinModel, Actor>();
      return {
        actor: (arms) => {
          let actor = made.get(arms);
          if (!actor) made.set(arms, (actor = player(texture, arms, legacy)));
          return actor;
        },
      };
    })
    .then((skin) => skin.actor(model));
}

/** A cape from a picture the launcher already has. */
export function capeActor(source: string, animation?: MapleCosmeticAnimation | null): Promise<Actor> {
  return capes.get(source, () => sheet(source, animation)).then(cape);
}

async function sheet(source: Uint8Array | string, animation?: MapleCosmeticAnimation | null): Promise<CapeSheet> {
  const read = await readTexture(source);
  const frames = capeFrames(read.width, read.height, animation);
  const { texture, columns, rows } = rearranged(read, frames);
  return { texture, frames: { ...frames, columns, rows } };
}

interface Asset {
  kind: "model" | "picture";
  animation?: MapleCosmeticAnimation | null;
  bytes: Uint8Array;
}

/** Takes apart what `cosmetic_assets.rs` packs. */
export function unpack(packed: ArrayBuffer): Asset {
  const length = new DataView(packed).getUint32(0, true);
  const about = JSON.parse(new TextDecoder().decode(new Uint8Array(packed, 4, length))) as Omit<Asset, "bytes">;
  return { ...about, bytes: new Uint8Array(packed, 4 + length) };
}

/** Whether there is anything to draw for this cosmetic. Some old ones have a name and nothing else. */
export function canDraw(item: MapleCosmeticItem): boolean {
  return Boolean(isDrawnAsCape(kindOf(item.kind)) ? item.textureUrl : item.modelUrl);
}

export function cosmeticActor(item: MapleCosmeticItem, onPlayer = true): Promise<Actor> {
  const kind = kindOf(item.kind);
  const animation = item.animation ?? item.metadata?.animation;
  if (isDrawnAsCape(kind)) {
    const url = item.textureUrl;
    if (!url) return Promise.reject(new Error("This cape has no picture yet."));
    return capes
      .get(item.textureSha256 ?? url, async () => {
        if (url.startsWith("data:")) return sheet(url, animation);
        const asset = unpack(await api.cosmeticAsset(url, item.textureSha256 ?? null));
        if (asset.kind !== "picture") throw new Error("This cape has no picture yet.");
        return sheet(asset.bytes, asset.animation ?? animation);
      })
      .then(cape);
  }
  const url = item.modelUrl;
  if (item.runtimePackageVersion) {
    const cosmeticId = item.cosmeticId ?? item.id;
    const packageKey = `${cosmeticId}:${item.runtimePackageVersion}`;
    return models
      .get(`runtime:${packageKey}`, async () => {
        const response = await runtimePackages.get(packageKey, () => api.mapleCosmeticRuntimePackage(cosmeticId));
        if (!response || response.cosmeticId !== cosmeticId || response.packageVersion !== item.runtimePackageVersion) {
          throw new Error("The published cosmetic package is unavailable or has changed.");
        }
        const pkg = response.package;
        if (!isRecord(pkg) || pkg.schema !== "maple.cosmetic-package" || pkg.schemaVersion !== 1 || pkg.cosmeticId !== cosmeticId) {
          throw new Error("The published cosmetic package is malformed.");
        }
        const assets = isRecord(pkg.assets) ? pkg.assets : null;
        const modelRef = assets && isRecord(assets.model) ? assets.model : null;
        const textureRefs = assets && Array.isArray(assets.textures) ? assets.textures : [];
        const modelUrl = modelRef && typeof modelRef.id === "string" ? response.assetUrls[modelRef.id] : null;
        const textureRef = textureRefs[0];
        const textureUrl = isRecord(textureRef) && typeof textureRef.id === "string" ? response.assetUrls[textureRef.id] : null;
        if (!modelRef || modelRef.format !== "maple-model-v1" || typeof modelRef.sha256 !== "string" || !modelUrl ||
          !isRecord(textureRef) || typeof textureRef.sha256 !== "string" || !textureUrl) {
          throw new Error("The published package is missing its compiled model or texture atlas.");
        }
        const [packedModel, packedTexture] = await Promise.all([
          api.cosmeticAsset(modelUrl, modelRef.sha256),
          api.cosmeticAsset(textureUrl, textureRef.sha256),
        ]);
        const modelAsset = unpack(packedModel);
        const textureAsset = unpack(packedTexture);
        if (modelAsset.kind !== "model" || textureAsset.kind !== "picture") throw new Error("A published runtime asset has the wrong content type.");
        const texture = await readTexture(textureAsset.bytes);
        const interpreted = await api.mapleInterpretCosmeticRuntime(
          JSON.stringify(pkg), modelAsset.bytes, textureAsset.bytes,
        );
        if (interpreted.cosmeticId !== cosmeticId || interpreted.packageVersion !== response.packageVersion) {
          throw new Error("Maple-UI parsed a different immutable cosmetic package.");
        }
        const model = runtimeInterpretationToPreview(interpreted);
        return {model, textures: [texture]};
      })
      .then((ready) => cosmetic(ready, kind, onPlayer));
  }
  if (!url) return Promise.reject(new Error("This cosmetic has no model yet."));
  return models
    .get(item.modelSha256 ?? url, async () => {
      const asset = unpack(await api.cosmeticAsset(url, item.modelSha256 ?? null));
      if (asset.kind !== "model") throw new Error("This cosmetic has no model yet.");
      const model = readModel(new TextDecoder().decode(asset.bytes));
      const used = new Set(model.parts.map((part) => part.texture));
      const textures = await Promise.all(
        model.textures.map(async ({ source }, i) => {
          if (!used.has(i)) return null;
          if (source) return readTexture(source);
          // Some models leave their picture to the website.
          if (i !== 0 || !item.textureUrl) return null;
          return readTexture(unpack(await api.cosmeticAsset(item.textureUrl, item.textureSha256 ?? null)).bytes);
        }),
      );
      if (!model.parts.some((part) => textures[part.texture])) throw new Error("The model's texture is missing.");
      return { model, textures };
    })
    .then((ready) => cosmetic(ready, kind, onPlayer));
}

export function forgetCosmetics(): void {
  skins.clear();
  capes.clear();
  models.clear();
  runtimePackages.clear();
}

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === "object" && value !== null && !Array.isArray(value);
}
