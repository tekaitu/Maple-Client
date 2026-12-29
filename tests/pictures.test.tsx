// @vitest-environment jsdom
import { cleanup, fireEvent, render } from "@testing-library/react";
import { afterEach, describe, expect, it } from "vitest";
import { WebPicture } from "../src/components/WebPicture";
import { cachedPicture } from "../src/core/pictures";

const ICON = "https://cdn.modrinth.com/data/AANobbMI/icon.png?v=1";
const win = window as unknown as Record<string, unknown>;

function insideLauncher() {
  win.__TAURI_INTERNALS__ = {
    convertFileSrc: (path: string, protocol: string) => `${protocol}://localhost/${encodeURIComponent(path)}`,
  };
}

afterEach(() => {
  cleanup();
  delete win.__TAURI_INTERNALS__;
});

describe("cached pictures", () => {
  it("leaves addresses alone in a plain browser", () => {
    expect(cachedPicture(ICON, 96)).toBe(ICON);
  });

  it("goes through the launcher's cache for known hosts only", () => {
    insideLauncher();
    expect(cachedPicture(ICON, 96)).toBe(`maple-picture://localhost/${encodeURIComponent(ICON)}?size=96`);
    expect(cachedPicture("http://textures.minecraft.net/texture/ab")).toContain("maple-picture://");
    for (const other of ["data:image/png;base64,AAAA", "/art/hills.webp", "https://mapleclient.net.evil.example/a.png"]) {
      expect(cachedPicture(other)).toBe(other);
    }
  });

  it("shows the fallback instead of a broken picture", () => {
    const { container, rerender } = render(<WebPicture src={ICON} fallback={<b>leaf</b>} />);
    fireEvent.error(container.querySelector("img")!);
    expect(container.textContent).toBe("leaf");
    rerender(<WebPicture src="https://mapleclient.net/new.png" fallback={<b>leaf</b>} />);
    expect(container.querySelector("img")).toBeTruthy();
  });
});
