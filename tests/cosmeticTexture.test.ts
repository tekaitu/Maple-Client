// @vitest-environment jsdom
import { readFileSync } from "node:fs";
import { afterEach, describe, expect, it, vi } from "vitest";
import { readTexture } from "../src/cosmetics/texture";

const config = JSON.parse(readFileSync("src-tauri/tauri.conf.json", "utf8"));

afterEach(() => vi.unstubAllGlobals());

describe("pictures from the website", () => {
  it("are opened from an address that the window's security policy allows", async () => {
    const opened: string[] = [];
    vi.stubGlobal("Image", class {
      onerror: (() => void) | null = null;
      set src(address: string) {
        opened.push(address);
        queueMicrotask(() => this.onerror?.());
      }
    });
    await expect(readTexture(new Uint8Array([1, 2, 3]))).rejects.toThrow("could not be read");
    expect(opened).toEqual(["data:image/png;base64,AQID"]);
    const allowed = config.app.security.csp.split(";").find((rule: string) => rule.trim().startsWith("img-src")).split(" ");
    expect(allowed).toContain(`${opened[0].split(":")[0]}:`);
  });
});
