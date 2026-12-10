// @vitest-environment jsdom
import { cleanup, render } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it } from "vitest";
import { parseMrpackArchive } from "../src/core/mrpackWeb";
import { webFallback } from "../src/api/webFallback";
import { PARTNER_SERVERS, visibleServers } from "../src/core/servers";
import { ChristmasFrost, SEASONAL_CHRISTMAS_FROST } from "../src/components/ChristmasFrost";
import { Sidebar } from "../src/components/Navigation";

function buildStoreZipBase64(files: Array<{ name: string; content: string }>): string {
  const enc = new TextEncoder();
  const localParts: Uint8Array[] = [];
  const cdParts: Uint8Array[] = [];
  let offset = 0;

  for (const file of files) {
    const nameBytes = enc.encode(file.name);
    const dataBytes = enc.encode(file.content);

    const local = new Uint8Array(30 + nameBytes.length + dataBytes.length);
    const lv = new DataView(local.buffer);
    lv.setUint32(0, 0x04034b50, true);
    lv.setUint16(4, 20, true);
    lv.setUint16(8, 0, true);
    lv.setUint32(18, dataBytes.length, true);
    lv.setUint32(22, dataBytes.length, true);
    lv.setUint16(26, nameBytes.length, true);
    local.set(nameBytes, 30);
    local.set(dataBytes, 30 + nameBytes.length);
    localParts.push(local);

    const cd = new Uint8Array(46 + nameBytes.length);
    const cv = new DataView(cd.buffer);
    cv.setUint32(0, 0x02014b50, true);
    cv.setUint16(4, 20, true);
    cv.setUint16(6, 20, true);
    cv.setUint16(10, 0, true);
    cv.setUint32(20, dataBytes.length, true);
    cv.setUint32(24, dataBytes.length, true);
    cv.setUint16(28, nameBytes.length, true);
    cv.setUint32(42, offset, true);
    cd.set(nameBytes, 46);
    cdParts.push(cd);

    offset += local.length;
  }

  const cdSize = cdParts.reduce((sum, part) => sum + part.length, 0);
  const eocd = new Uint8Array(22);
  const ev = new DataView(eocd.buffer);
  ev.setUint32(0, 0x06054b50, true);
  ev.setUint16(8, files.length, true);
  ev.setUint16(10, files.length, true);
  ev.setUint32(12, cdSize, true);
  ev.setUint32(16, offset, true);

  const total = offset + cdSize + eocd.length;
  const out = new Uint8Array(total);
  let cursor = 0;
  for (const part of localParts) {
    out.set(part, cursor);
    cursor += part.length;
  }
  for (const part of cdParts) {
    out.set(part, cursor);
    cursor += part.length;
  }
  out.set(eocd, cursor);

  let binary = "";
  for (let i = 0; i < out.length; i++) binary += String.fromCharCode(out[i]!);
  return btoa(binary);
}

afterEach(cleanup);
beforeEach(() => {
  window.localStorage.clear();
});

describe("mrpack archive inspection & installation", () => {
  it("parses valid Modrinth modpacks and counts mods + overrides", async () => {
    const manifest = {
      formatVersion: 1,
      game: "minecraft",
      name: "Sodium Boost",
      versionId: "1.2.0",
      summary: "Lightweight performance pack",
      dependencies: {
        minecraft: "1.21.11",
        "fabric-loader": "0.17.0",
      },
      files: [
        {
          path: "mods/sodium-fabric-mc1.21.11.jar",
          hashes: { sha512: "abc123" },
          downloads: ["https://cdn.modrinth.com/data/AANobbMI/versions/1/sodium.jar"],
          fileSize: 980_000,
        },
      ],
    };
    const b64 = buildStoreZipBase64([
      { name: "modrinth.index.json", content: JSON.stringify(manifest) },
      { name: "overrides/config/sodium-options.json", content: "{}" },
    ]);

    const parsed = await parseMrpackArchive("sodium-boost.mrpack", b64);
    expect(parsed.inspection.installable).toBe(true);
    expect(parsed.inspection.name).toBe("Sodium Boost");
    expect(parsed.inspection.minecraft).toBe("1.21.11");
    expect(parsed.inspection.loader).toBe("fabric");
    expect(parsed.inspection.loaderVersion).toBe("0.17.0");
    expect(parsed.inspection.modCount).toBe(1);
    expect(parsed.inspection.overrideCount).toBe(1);
    expect(parsed.inspection.problems).toEqual([]);

    const installed = await webFallback.installMrpack("sodium-boost.mrpack", b64, null, null);
    expect(installed.instance.name).toBe("Sodium Boost");
    expect(installed.installedFiles).toBe(1);
    expect(installed.overrideFiles).toBe(1);
  });

  it("blocks path traversal and untrusted download hosts", async () => {
    const manifest = {
      formatVersion: 1,
      game: "minecraft",
      name: "Unsafe Pack",
      dependencies: { minecraft: "1.21.11", "fabric-loader": "0.17.0" },
      files: [
        {
          path: "../escape.jar",
          hashes: { sha1: "deadbeef" },
          downloads: ["https://evil.example.com/payload.jar"],
          fileSize: 1024,
        },
      ],
    };
    const b64 = buildStoreZipBase64([{ name: "modrinth.index.json", content: JSON.stringify(manifest) }]);
    const parsed = await parseMrpackArchive("unsafe.mrpack", b64);
    expect(parsed.inspection.installable).toBe(false);
    expect(parsed.inspection.problems.some((p) => p.severity === "error")).toBe(true);
  });
});

describe("partnered servers, Maple+ icon, and Christmas frost", () => {
  it("keeps PARTNER_SERVERS empty until linked to backend feed", () => {
    expect(PARTNER_SERVERS).toEqual([]);
    expect(visibleServers()).toEqual([]);
  });

  it("renders the uploaded Maple+ icon inside Sidebar", () => {
    const { container } = render(
      <Sidebar page="home" collapsed={false} onToggleCollapse={() => {}} onNavigate={() => {}} />,
    );
    const leaf = container.querySelector(".sidebar-maple-btn .maple-plus-leaf") as HTMLImageElement | null;
    expect(leaf).toBeTruthy();
    expect(leaf?.getAttribute("src")).toBe("/assets/aistudio/image_7_592b277a.png");
  });

  it("renders non-interactive Minecraft pixel-textured frost sides and corners", () => {
    expect(SEASONAL_CHRISTMAS_FROST).toBe(true);
    const { container } = render(<ChristmasFrost />);
    const frost = container.querySelector(".christmas-frost");
    expect(frost?.getAttribute("aria-hidden")).toBe("true");
    expect(container.querySelectorAll(".christmas-frost-strip").length).toBe(4);
    expect(container.querySelectorAll(".christmas-frost-corner").length).toBe(4);
    expect(container.querySelectorAll("svg[shape-rendering='crispEdges']").length).toBe(8);
    expect(container.querySelectorAll("radialGradient").length).toBe(0);
    expect(container.querySelectorAll("path").length).toBe(0);
    expect(container.querySelectorAll(".christmas-frost-px").length).toBeGreaterThan(200);
  });
});
