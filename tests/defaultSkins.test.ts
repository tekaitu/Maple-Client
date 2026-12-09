// @vitest-environment jsdom
import { describe, expect, it, beforeEach } from "vitest";
import {
  DEFAULT_SKIN_STORAGE_KEY,
  OFFICIAL_DEFAULT_SKINS,
  defaultSkinById,
  defaultSkinForModel,
  readSelectedDefaultSkinId,
  writeSelectedDefaultSkinId,
} from "../src/core/defaultSkins";

describe("official Minecraft default skins", () => {
  beforeEach(() => {
    window.localStorage.clear();
  });

  it("includes all nine official Mojang default skins with valid models and textures", () => {
    expect(OFFICIAL_DEFAULT_SKINS).toHaveLength(9);
    expect(OFFICIAL_DEFAULT_SKINS.map((s) => s.name)).toEqual([
      "Steve",
      "Alex",
      "Noor",
      "Sunny",
      "Ari",
      "Zuri",
      "Makena",
      "Kai",
      "Efe",
    ]);
    for (const skin of OFFICIAL_DEFAULT_SKINS) {
      expect(skin.texture.length).toBeGreaterThan(0);
      expect(["classic", "slim"]).toContain(skin.model);
    }
    expect(defaultSkinById("steve").model).toBe("classic");
    expect(defaultSkinById("alex").model).toBe("slim");
  });

  it("maps classic to Steve and slim to Alex for model fallbacks", () => {
    expect(defaultSkinForModel("classic").id).toBe("steve");
    expect(defaultSkinForModel("slim").id).toBe("alex");
  });

  it("persists and restores the selected default skin id", () => {
    expect(readSelectedDefaultSkinId()).toBe("alex");
    writeSelectedDefaultSkinId("makena");
    expect(window.localStorage.getItem(DEFAULT_SKIN_STORAGE_KEY)).toBe("makena");
    expect(readSelectedDefaultSkinId()).toBe("makena");
    writeSelectedDefaultSkinId("steve");
    expect(window.localStorage.getItem("maple.playerModel")).toBe("Steve");
  });
});
