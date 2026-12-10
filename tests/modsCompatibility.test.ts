import { describe, expect, it } from "vitest";
import type { ModVersion } from "../src/api/types";
import { evaluateModVersionCompatibility, sortModVersionsForTarget } from "../src/core/mods";

function makeVersion(partial: Partial<ModVersion> = {}): ModVersion {
  return {
    id: "v1",
    name: "0.6.0",
    versionType: "release",
    downloads: 1200,
    published: "2026-01-15T00:00:00Z",
    gameVersions: ["1.21.11"],
    loaders: ["fabric"],
    ...partial,
  };
}

describe("evaluateModVersionCompatibility", () => {
  it("marks Fabric releases matching the instance version as compatible", () => {
    const res = evaluateModVersionCompatibility(makeVersion(), {
      instanceName: "PvP Pack",
      minecraft: "1.21.11",
      loader: "fabric",
    });
    expect(res.compatible).toBe(true);
    expect(res.status).toBe("compatible");
    expect(res.reason).toContain("PvP Pack");
  });

  it("flags wrong loader such as NeoForge or Forge", () => {
    const res = evaluateModVersionCompatibility(
      makeVersion({ loaders: ["neoforge", "forge"] }),
      { instanceName: "PvP Pack", minecraft: "1.21.11", loader: "fabric" },
    );
    expect(res.compatible).toBe(false);
    expect(res.status).toBe("wrong-loader");
    expect(res.reason).toContain("NeoForge, Forge");
  });

  it("flags mismatched Minecraft versions", () => {
    const res = evaluateModVersionCompatibility(
      makeVersion({ gameVersions: ["1.20.4", "1.20.1"] }),
      { instanceName: "PvP Pack", minecraft: "1.21.11", loader: "fabric" },
    );
    expect(res.compatible).toBe(false);
    expect(res.status).toBe("wrong-version");
    expect(res.reason).toContain("incompatible with 1.21.11");
  });

  it("flags Vanilla instances because mods require Fabric", () => {
    const res = evaluateModVersionCompatibility(makeVersion(), {
      instanceName: "Pure Survival",
      minecraft: "1.21.11",
      loader: "vanilla",
    });
    expect(res.compatible).toBe(false);
    expect(res.status).toBe("vanilla-instance");
    expect(res.reason).toContain("uses Vanilla");
  });

  it("sorts compatible versions ahead of incompatible ones while keeping provider order", () => {
    const oldWrong = makeVersion({ id: "old", name: "0.5.0", gameVersions: ["1.20.4"], loaders: ["fabric"] });
    const neoforge = makeVersion({ id: "nf", name: "0.6.1-nf", gameVersions: ["1.21.11"], loaders: ["neoforge"] });
    const matchA = makeVersion({ id: "a", name: "0.6.1", gameVersions: ["1.21.11"], loaders: ["fabric"] });
    const matchB = makeVersion({ id: "b", name: "0.6.0", gameVersions: ["1.21.11"], loaders: ["fabric"] });

    const ordered = sortModVersionsForTarget([oldWrong, matchA, neoforge, matchB], {
      instanceName: "PvP",
      minecraft: "1.21.11",
      loader: "fabric",
    });
    expect(ordered.map((v) => v.id)).toEqual(["a", "b", "old", "nf"]);
  });
});
