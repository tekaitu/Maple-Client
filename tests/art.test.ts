import { describe, expect, it } from "vitest";
import { cardArt, seedFrom, versionArt } from "../src/core/art";

describe("cardArt", () => {
  it("gives the same version the same picture and crop every time", () => {
    expect(cardArt("1.21.11")).toEqual(cardArt("1.21.11"));
    expect(seedFrom("a")).toBe(seedFrom("a"));
  });

  it("keeps the crop and zoom in a sensible range", () => {
    for (const v of ["1.21.11", "1.21.1", "1.20.6", "1.8.9", "26.1"]) {
      const a = cardArt(v);
      expect(a.zoom).toBeGreaterThanOrEqual(1.15);
      expect(a.zoom).toBeLessThan(1.45);
      expect(a.src).toBeTruthy();
    }
  });

  it("maps each Minecraft version family to its dedicated official artwork and ignores snapshots", () => {
    expect(versionArt("1.21.11")).toBe("/assets/versions/1-21.jpg");
    expect(versionArt("1.20.4")).toBe("/assets/versions/1-20.jpg");
    expect(versionArt("1.19.2")).toBe("/assets/versions/1-19.jpg");
    expect(versionArt("1.18.2")).toBe("/assets/versions/1-18.jpg");
    expect(versionArt("1.17.1")).toBe("/assets/versions/1-17.jpg");
    expect(versionArt("1.16.5")).toBe("/assets/versions/1-16.jpg");
    expect(versionArt("1.12.2")).toBe("/assets/versions/1-12.jpg");
    expect(versionArt("1.8.9")).toBe("/assets/versions/1-8.jpg");
    expect(versionArt("1.14.4")).toBe("/assets/versions/other.jpg");
    expect(versionArt("26.4.1")).toBe("/assets/versions/1-21.jpg");
    expect(versionArt("24w14a")).toBeNull();
  });
});
