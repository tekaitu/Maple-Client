// @vitest-environment jsdom
import { beforeEach, describe, expect, it, vi } from "vitest";
import { api } from "../src/api/client";

const start = async () => {
  vi.resetModules();
  const module = await import("../src/core/playBackground");
  const { api: fresh } = await import("../src/api/client");
  return { ...module, api: fresh as typeof api };
};
const saved = () => JSON.parse(window.localStorage.getItem("maple.playBackground.v1") ?? "null");

beforeEach(() => window.localStorage.clear());

describe("Play background", () => {
  it("knows a picture by its content, not its name", async () => {
    const { pictureKind, saveOwnPicture } = await start();
    expect(pictureKind(new Uint8Array([0x89, 0x50, 0x4e, 0x47]))).toBe("image/png");
    expect(pictureKind(new Uint8Array([0xff, 0xd8, 0xff, 0xe0]))).toBe("image/jpeg");
    expect(pictureKind(new TextEncoder().encode("RIFF1234WEBP"))).toBe("image/webp");
    expect(pictureKind(new TextEncoder().encode("GIF89a"))).toBeNull();
    await expect(saveOwnPicture(new File(["<svg onload=alert(1)>"], "nice.png", { type: "image/png" }))).rejects.toThrow("PNG, JPEG or WebP");
  });

  it("refuses files over the limit before reading them", async () => {
    const { saveOwnPicture, MAX_FILE_MB } = await start();
    const big = new File(["x"], "big.png");
    Object.defineProperty(big, "size", { value: (MAX_FILE_MB + 1) * 1024 * 1024 });
    await expect(saveOwnPicture(big)).rejects.toThrow(`${MAX_FILE_MB} MB`);
  });

  it("keeps the choice of an older version and never leaves the allowed range", async () => {
    window.localStorage.setItem("maple.heroArt.v1", "1.19");
    const background = await start();
    background.setBackgroundView({ x: 400, zoom: 99, dim: -3 });
    expect(saved()).toMatchObject({ choice: "1.19", view: { x: 100, zoom: background.MAX_ZOOM, dim: 0 } });
    background.resetBackground();
    expect(saved().choice).toBe("auto");
  });

  it("falls back to the version's picture when the player's own is gone", async () => {
    window.localStorage.setItem("maple.playBackground.v1", JSON.stringify({ choice: "custom", hasPicture: true }));
    const background = await start();
    vi.spyOn(background.api, "readPlayBackground").mockResolvedValue(null);
    await background.loadOwnPicture();
    const missing = { choice: "custom" as const, view: background.DEFAULT_VIEW, picture: null, pictureState: "missing" as const };
    expect(background.backgroundSrc(missing, "1.21.11")).toBe(background.backgroundSrc({ ...missing, choice: "auto" }, "1.21.11"));
    expect(background.backgroundSrc({ ...missing, choice: "plain" }, "1.21.11")).toBeNull();
  });
});
