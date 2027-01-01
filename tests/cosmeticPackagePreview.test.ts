import { readFileSync } from "node:fs";
import { createHash } from "node:crypto";
import { afterEach, describe, expect, it, vi } from "vitest";
import { api } from "../src/api/client";
import type { MapleCosmeticItem, MapleCosmeticRuntimePackageResponse, MapleRuntimeCosmeticInterpretation } from "../src/api/types";
import { cosmeticActor, forgetCosmetics } from "../src/cosmetics/assets";
import type { Texture } from "../src/cosmetics/texture";

vi.mock("../src/cosmetics/texture", () => ({
  readSkin: vi.fn(),
  readTexture: vi.fn(),
  rearranged: vi.fn(),
}));
import { readTexture } from "../src/cosmetics/texture";

const fixture = (name: string) => readFileSync(new URL(`./fixtures/cosmetics/${name}`, import.meta.url));

function pack(kind: "model" | "picture", bytes: Uint8Array): ArrayBuffer {
  const metadata = new TextEncoder().encode(JSON.stringify({kind}));
  const packed = new Uint8Array(4 + metadata.length + bytes.length);
  new DataView(packed.buffer).setUint32(0, metadata.length, true);
  packed.set(metadata, 4);
  packed.set(bytes, 4 + metadata.length);
  return packed.buffer;
}

const canonicalJson = (value: unknown): string => Array.isArray(value)
  ? `[${value.map(canonicalJson).join(",")}]`
  : value && typeof value === "object"
    ? `{${Object.entries(value).sort(([left], [right]) => left.localeCompare(right)).map(([key, item]) => `${JSON.stringify(key)}:${canonicalJson(item)}`).join(",")}}`
    : JSON.stringify(value) ?? "null";

describe("published cosmetic preview", () => {
  afterEach(() => {
    forgetCosmetics();
    vi.restoreAllMocks();
  });

  it("fetches and previews Maple-UI's compiled hat package without reading the legacy model URL", async () => {
    const modelBytes = fixture("hat.maple-model-v1.json");
    const textureBytes = fixture("hat-runtime.png");
    const packageBody = JSON.parse(fixture("hat.package.json").toString("utf8")) as Record<string, unknown>;
    const packageVersion = String(packageBody.packageVersion);
    const packageSha256 = createHash("sha256").update(canonicalJson(packageBody)).digest("hex");
    const response: MapleCosmeticRuntimePackageResponse = {
      cosmeticId: "fixture-hat",
      packageVersion,
      packageSha256,
      package: packageBody,
      assetUrls: {
        r2obj_model: "https://mapleclient.net/api/runtime/model",
        r2obj_texture: "https://mapleclient.net/api/runtime/texture",
      },
    };
    const packageRequest = vi.spyOn(api, "mapleCosmeticRuntimePackage").mockResolvedValue(response);
    const interpreted = JSON.parse(fixture("hat.maple-ui-interpretation.json").toString("utf8")) as MapleRuntimeCosmeticInterpretation;
    const nativeInterpret = vi.spyOn(api, "mapleInterpretCosmeticRuntime").mockResolvedValue(interpreted);
    const assetRequest = vi.spyOn(api, "cosmeticAsset").mockImplementation(async (url) => {
      if (url === response.assetUrls.r2obj_model) return pack("model", modelBytes);
      if (url === response.assetUrls.r2obj_texture) return pack("picture", textureBytes);
      throw new Error(`unexpected cosmetic asset URL: ${url}`);
    });
    vi.mocked(readTexture).mockResolvedValue({width: 32, height: 32, image: null, blends: false} as unknown as Texture);

    const item: MapleCosmeticItem = {
      id: "fixture-hat",
      cosmeticId: "fixture-hat",
      kind: "hats",
      name: "Fixture Hat",
      equipped: true,
      textureUrl: null,
      modelUrl: "https://legacy.example.test/hat.bbmodel",
      modelSha256: "c".repeat(64),
      runtimePackageVersion: packageVersion,
    };
    const [first, second] = await Promise.all([cosmeticActor(item), cosmeticActor(item)]);

    expect(packageRequest).toHaveBeenCalledTimes(1);
    expect(packageRequest).toHaveBeenCalledWith("fixture-hat");
    expect(assetRequest).toHaveBeenCalledTimes(2);
    expect(assetRequest.mock.calls.map(([url]) => url).sort()).toEqual(Object.values(response.assetUrls).sort());
    expect(nativeInterpret).toHaveBeenCalledTimes(1);
    expect(nativeInterpret.mock.calls[0][0]).toBe(JSON.stringify(response.package));
    expect(Buffer.from(nativeInterpret.mock.calls[0][1])).toEqual(modelBytes);
    expect(Buffer.from(nativeInterpret.mock.calls[0][2])).toEqual(textureBytes);
    expect(readTexture).toHaveBeenCalledTimes(1);
    expect(first.at(0)).toHaveLength(1);
    expect(second.at(0)).toHaveLength(1);
  });
});
