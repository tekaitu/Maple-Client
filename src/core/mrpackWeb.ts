import type { MrpackInspection, UploadIssue } from "../api/types";

const MAX_MRPACK_BYTES = 64 * 1024 * 1024;
const ALLOWED_HOSTS = new Set([
  "api.modrinth.com",
  "cdn.modrinth.com",
  "api.curseforge.com",
  "edge.forgecdn.net",
  "mediafilez.forgecdn.net",
]);
const ALLOWED_FILE_ROOTS = new Set([
  "mods",
  "resourcepacks",
  "shaderpacks",
  "config",
  "datapacks",
  "options.txt",
  "servers.dat",
]);
const BLOCKED_EXTENSIONS = new Set([
  "exe",
  "bat",
  "cmd",
  "ps1",
  "vbs",
  "vbe",
  "js",
  "jse",
  "wsf",
  "wsh",
  "msi",
  "msp",
  "dll",
  "sh",
  "com",
  "scr",
  "pif",
]);

interface ZipEntryRecord {
  name: string;
  compressionMethod: number;
  compressedSize: number;
  localHeaderOffset: number;
}

export interface ParsedMrpackClientFile {
  path: string;
  fileName: string;
  fileSize: number;
}

export interface ParsedMrpackWeb {
  inspection: MrpackInspection;
  files: ParsedMrpackClientFile[];
}

export function decodeBase64Bytes(base64: string): Uint8Array {
  const clean = base64.replace(/\s+/g, "").replace(/-/g, "+").replace(/_/g, "/");
  const binary = atob(clean);
  const bytes = new Uint8Array(binary.length);
  for (let i = 0; i < binary.length; i++) {
    bytes[i] = binary.charCodeAt(i);
  }
  return bytes;
}

function readZipCentralDirectory(bytes: Uint8Array): ZipEntryRecord[] {
  const view = new DataView(bytes.buffer, bytes.byteOffset, bytes.byteLength);
  const decoder = new TextDecoder("utf-8", { fatal: false });
  const minEocd = Math.max(0, bytes.length - 65_557);
  let eocdOffset = -1;
  for (let i = bytes.length - 22; i >= minEocd; i--) {
    if (view.getUint32(i, true) === 0x06054b50) {
      eocdOffset = i;
      break;
    }
  }
  if (eocdOffset < 0) {
    throw new Error("That file could not be opened as a .mrpack archive.");
  }
  const cdCount = view.getUint16(eocdOffset + 10, true);
  const cdOffset = view.getUint32(eocdOffset + 16, true);
  let pos = cdOffset;
  const entries: ZipEntryRecord[] = [];
  for (let idx = 0; idx < cdCount; idx++) {
    if (pos + 46 > bytes.length || view.getUint32(pos, true) !== 0x02014b50) {
      throw new Error("The .mrpack central directory is malformed.");
    }
    const compressionMethod = view.getUint16(pos + 10, true);
    const compressedSize = view.getUint32(pos + 20, true);
    const nameLen = view.getUint16(pos + 28, true);
    const extraLen = view.getUint16(pos + 30, true);
    const commentLen = view.getUint16(pos + 32, true);
    const localHeaderOffset = view.getUint32(pos + 42, true);
    const nameBytes = bytes.subarray(pos + 46, pos + 46 + nameLen);
    const name = decoder.decode(nameBytes);
    entries.push({ name, compressionMethod, compressedSize, localHeaderOffset });
    pos += 46 + nameLen + extraLen + commentLen;
  }
  return entries;
}

async function readZipEntryBytes(bytes: Uint8Array, entry: ZipEntryRecord): Promise<Uint8Array> {
  const view = new DataView(bytes.buffer, bytes.byteOffset, bytes.byteLength);
  const pos = entry.localHeaderOffset;
  if (pos + 30 > bytes.length || view.getUint32(pos, true) !== 0x04034b50) {
    throw new Error("The .mrpack entry header is malformed.");
  }
  const nameLen = view.getUint16(pos + 26, true);
  const extraLen = view.getUint16(pos + 28, true);
  const dataStart = pos + 30 + nameLen + extraLen;
  const payload = bytes.subarray(dataStart, dataStart + entry.compressedSize);
  if (entry.compressionMethod === 0) return payload;
  if (entry.compressionMethod === 8) {
    if (typeof DecompressionStream === "undefined") {
      throw new Error("Browser deflate decompression is unavailable in this environment.");
    }
    const stream = new Blob([payload.slice().buffer]).stream().pipeThrough(new DecompressionStream("deflate-raw"));
    const buf = await new Response(stream).arrayBuffer();
    return new Uint8Array(buf);
  }
  throw new Error(`Unsupported ZIP compression method (${entry.compressionMethod}).`);
}

function safeRelativePath(raw: string, requireAllowedRoot: boolean): string | null {
  const clean = raw.trim();
  if (!clean || clean.length > 240 || clean.includes("\0") || clean.includes("\\") || clean.includes(":") || clean.startsWith("/")) {
    return null;
  }
  const parts = clean.split("/");
  if (parts.some((seg) => !seg || seg === "." || seg === "..")) return null;
  if (requireAllowedRoot && !ALLOWED_FILE_ROOTS.has(parts[0])) return null;
  const last = parts[parts.length - 1];
  const dot = last.lastIndexOf(".");
  if (dot >= 0 && BLOCKED_EXTENSIONS.has(last.slice(dot + 1).toLowerCase())) {
    return null;
  }
  return parts.join("/");
}

function supportedMcRelease(id: string): boolean {
  const parts = id.split(".");
  if (parts.length < 2 || parts.length > 3 || parts[0] !== "1") return false;
  const minor = Number(parts[1]);
  if (!Number.isInteger(minor) || minor < 8 || minor > 21) return false;
  if (parts[2] !== undefined && !/^\d+$/.test(parts[2])) return false;
  return true;
}

export async function parseMrpackArchive(fileName: string, dataBase64: string): Promise<ParsedMrpackWeb> {
  const problems: UploadIssue[] = [];
  let bytes: Uint8Array;
  try {
    bytes = decodeBase64Bytes(dataBase64);
  } catch {
    return {
      inspection: {
        fileName,
        size: 0,
        installable: false,
        name: null,
        summary: null,
        versionId: null,
        minecraft: null,
        loader: null,
        loaderVersion: null,
        modCount: 0,
        fileCount: 0,
        overrideCount: 0,
        downloadBytes: 0,
        unsupportedLoader: null,
        problems: [{ severity: "error", message: "The modpack file could not be read." }],
      },
      files: [],
    };
  }

  const base: MrpackInspection = {
    fileName,
    size: bytes.byteLength,
    installable: false,
    name: null,
    summary: null,
    versionId: null,
    minecraft: null,
    loader: null,
    loaderVersion: null,
    modCount: 0,
    fileCount: 0,
    overrideCount: 0,
    downloadBytes: 0,
    unsupportedLoader: null,
    problems,
  };

  if (!fileName.toLowerCase().endsWith(".mrpack")) {
    problems.push({ severity: "error", message: "Choose a .mrpack file exported from Modrinth." });
    return { inspection: base, files: [] };
  }
  if (bytes.byteLength === 0 || bytes.byteLength > MAX_MRPACK_BYTES) {
    problems.push({ severity: "error", message: "Modpack archives must be between 1 byte and 64 MB." });
    return { inspection: base, files: [] };
  }

  let entries: ZipEntryRecord[];
  try {
    entries = readZipCentralDirectory(bytes);
  } catch (e) {
    problems.push({
      severity: "error",
      message: e instanceof Error ? e.message : "That file could not be opened as a .mrpack archive.",
    });
    return { inspection: base, files: [] };
  }

  const indexEntry = entries.find((e) => e.name === "modrinth.index.json");
  if (!indexEntry) {
    problems.push({
      severity: "error",
      message: "That archive does not contain modrinth.index.json, so it is not a Modrinth modpack.",
    });
    return { inspection: base, files: [] };
  }

  let manifest: Record<string, unknown>;
  try {
    const raw = await readZipEntryBytes(bytes, indexEntry);
    manifest = JSON.parse(new TextDecoder("utf-8").decode(raw)) as Record<string, unknown>;
  } catch {
    problems.push({ severity: "error", message: "Could not read modrinth.index.json from the archive." });
    return { inspection: base, files: [] };
  }

  if (manifest.formatVersion !== 1) {
    problems.push({ severity: "error", message: "Unsupported .mrpack format version (expected formatVersion 1)." });
  }
  if (manifest.game !== "minecraft") {
    problems.push({ severity: "error", message: "This .mrpack is not for Minecraft." });
  }

  base.name = typeof manifest.name === "string" && manifest.name.trim() ? manifest.name.trim() : null;
  base.summary = typeof manifest.summary === "string" && manifest.summary.trim() ? manifest.summary.trim() : null;
  base.versionId =
    typeof manifest.versionId === "string" && manifest.versionId.trim() ? manifest.versionId.trim() : null;
  if (!base.name) {
    problems.push({ severity: "warning", message: "This modpack does not declare a name; the file name will be used." });
  }

  const deps =
    manifest.dependencies && typeof manifest.dependencies === "object"
      ? (manifest.dependencies as Record<string, unknown>)
      : null;
  if (!deps) {
    problems.push({ severity: "error", message: "The modpack is missing its dependencies section." });
  } else {
    const mc = typeof deps.minecraft === "string" ? deps.minecraft.trim() : "";
    if (!mc) {
      problems.push({ severity: "error", message: "The modpack does not declare a Minecraft version." });
    } else {
      base.minecraft = mc;
      if (!supportedMcRelease(mc)) {
        problems.push({ severity: "error", message: `Minecraft ${mc} is not supported by this launcher yet.` });
      }
    }
    const unsupported: [string, string][] = [
      ["neoforge", "NeoForge"],
      ["forge", "Forge"],
      ["quilt-loader", "Quilt"],
    ];
    const hit = unsupported.find(([key]) => key in deps);
    if (hit) {
      base.unsupportedLoader = hit[1];
      base.loader = hit[1].toLowerCase();
      problems.push({
        severity: "error",
        message: `This modpack requires ${hit[1]}, which Maple Client cannot launch yet (Vanilla and Fabric are supported).`,
      });
    } else if (typeof deps["fabric-loader"] === "string" && deps["fabric-loader"].trim()) {
      base.loader = "fabric";
      base.loaderVersion = deps["fabric-loader"].trim();
    } else {
      base.loader = "vanilla";
    }
  }

  const files: ParsedMrpackClientFile[] = [];
  if (Array.isArray(manifest.files)) {
    for (const rawItem of manifest.files) {
      if (!rawItem || typeof rawItem !== "object") continue;
      const item = rawItem as Record<string, unknown>;
      const env = item.env && typeof item.env === "object" ? (item.env as Record<string, unknown>) : null;
      if (env?.client === "unsupported") continue;
      const rawPath = typeof item.path === "string" ? item.path : "";
      const cleanPath = safeRelativePath(rawPath, true);
      if (!cleanPath) {
        problems.push({ severity: "error", message: `The modpack includes an unsafe or unsupported file path: ${rawPath}` });
        continue;
      }
      const hashes = item.hashes && typeof item.hashes === "object" ? (item.hashes as Record<string, unknown>) : {};
      const hasHash =
        (typeof hashes.sha512 === "string" && hashes.sha512.trim().length > 0) ||
        (typeof hashes.sha1 === "string" && hashes.sha1.trim().length > 0);
      if (!hasHash) {
        problems.push({ severity: "error", message: `File “${rawPath}” has no SHA-512 or SHA-1 checksum.` });
        continue;
      }
      const downloads = Array.isArray(item.downloads) ? item.downloads : [];
      const hasAllowedUrl = downloads.some((u) => {
        if (typeof u !== "string") return false;
        try {
          const parsed = new URL(u);
          return parsed.protocol === "https:" && ALLOWED_HOSTS.has(parsed.hostname);
        } catch {
          return false;
        }
      });
      if (!hasAllowedUrl) {
        problems.push({ severity: "error", message: `File “${rawPath}” has no allowed download URL.` });
        continue;
      }
      const fileSize = typeof item.fileSize === "number" && item.fileSize > 0 ? item.fileSize : 0;
      base.fileCount += 1;
      base.downloadBytes += fileSize;
      if (cleanPath.startsWith("mods/") && cleanPath.toLowerCase().endsWith(".jar")) {
        base.modCount += 1;
      }
      files.push({
        path: cleanPath,
        fileName: cleanPath.split("/").pop() ?? cleanPath,
        fileSize,
      });
    }
  } else {
    problems.push({ severity: "error", message: "The modpack manifest has no files list." });
  }

  let overrideCount = 0;
  let unsafeOverride = false;
  for (const entry of entries) {
    if (entry.name.endsWith("/")) continue;
    let rel: string | null = null;
    if (entry.name.startsWith("overrides/")) rel = entry.name.slice("overrides/".length);
    else if (entry.name.startsWith("client-overrides/")) rel = entry.name.slice("client-overrides/".length);
    if (rel !== null) {
      if (!safeRelativePath(rel, false)) unsafeOverride = true;
      else overrideCount += 1;
    }
  }
  if (unsafeOverride) {
    problems.push({
      severity: "error",
      message: "An override file inside the archive uses an unsafe path or blocked file type.",
    });
  }
  base.overrideCount = overrideCount;
  if (base.fileCount === 0 && base.overrideCount === 0) {
    problems.push({ severity: "warning", message: "This modpack does not include any mods or override files." });
  }
  base.installable = !problems.some((p) => p.severity === "error");

  return { inspection: base, files };
}
