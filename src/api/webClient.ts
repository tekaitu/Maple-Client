import { fallbackSkin } from "../core/fallbackSkin";
import { defaultServerResolver } from "../core/serverRecognition";
import type {
  AppInfo,
  AuthStatus,
  DeviceCodeInfo,
  Diagnosis,
  DiscordPresence,
  FabricLoaderOption,
  GameExit,
  GameFolder,
  GameInstallResult,
  GameLogChunk,
  GameProgress,
  GameStatus,
  InstallProgress,
  InstallResult,
  InstalledMod,
  InstalledPack,
  InstanceContents,
  InstanceSummary,
  InstanceView,
  JavaDetectionRaw,
  JavaInstallRaw,
  LaunchResult,
  ModHit,
  ModInspection,
  ModInstallReport,
  ModProvider,
  ModSearchResult,
  ModVersion,
  OptifineEdition,
  OwnedCape,
  PackDetails,
  PackHit,
  PackSearchResult,
  PlayerAppearance,
  Profile,
  SaveOutcome,
  ServerIdentity,
  ServerStatus,
  Settings,
  SettingsState,
  SkinEntry,
  SkinModel,
  SystemInfo,
  UpdateCheck,
  UploadOutcome,
  VersionEntry,
} from "./types";

const STORAGE_SETTINGS = "maple.web.settings";
const STORAGE_INSTANCES = "maple.web.instances";
const STORAGE_INSTALLED = "maple.web.installedVersions";
const STORAGE_MODS = "maple.web.mods";
const STORAGE_PACKS = "maple.web.packs";
const STORAGE_SKINS = "maple.web.skins";

const DEFAULT_SETTINGS: Settings = {
  version: 1,
  javaPath: "/opt/java/temurin-21/bin/java",
  memoryMb: 4096,
  gameDir: "~/.maple-client/game",
  windowWidth: 854,
  windowHeight: 480,
  jvmArgs: "",
  reduceMotion: false,
  msClientId: null,
  language: "en",
};

const DEFAULT_INSTANCES: InstanceView[] = [
  {
    id: "fabric-1.21.11",
    minecraft: "1.21.11",
    loader: "fabric",
    loaderVersion: "0.17.0",
    name: "Fabric 1.21.11",
    icon: 0,
    javaPath: null,
    memoryMb: null,
    gameDir: "~/.maple-client/instances/fabric-1.21.11",
    customGameDir: false,
    jvmArgs: "",
    lastPlayed: 0,
    modCount: 2,
    javaMajor: 21,
    clonedFrom: null,
    optifine: null,
  },
];

const DEFAULT_MODS: Record<string, InstalledMod[]> = {
  "fabric-1.21.11": [
    {
      fileName: "sodium-fabric-0.6.11+mc1.21.11.jar",
      size: 1_240_000,
      enabled: true,
      id: "sodium",
      name: "Sodium",
      version: "0.6.11+mc1.21.11",
      description: "Modern rendering engine and client-side optimization mod for Minecraft.",
      authors: ["JellySquid"],
      icon: null,
    },
    {
      fileName: "fabric-api-0.115.0+1.21.11.jar",
      size: 2_310_000,
      enabled: true,
      id: "fabric-api",
      name: "Fabric API",
      version: "0.115.0+1.21.11",
      description: "Lightweight, modular API providing common hooks and intercompatibility measures.",
      authors: ["FabricMC"],
      icon: null,
    },
  ],
};

const FALLBACK_VERSIONS: VersionEntry[] = [
  { id: "1.21.11", kind: "release", released: "2025-11-18T12:00:00+00:00", supported: true, javaMajor: 21 },
  { id: "1.21.5", kind: "release", released: "2025-03-25T12:00:00+00:00", supported: true, javaMajor: 21 },
  { id: "1.21.4", kind: "release", released: "2024-12-03T12:00:00+00:00", supported: true, javaMajor: 21 },
  { id: "1.21.1", kind: "release", released: "2024-08-08T12:00:00+00:00", supported: true, javaMajor: 21 },
  { id: "1.21", kind: "release", released: "2024-06-13T12:00:00+00:00", supported: true, javaMajor: 21 },
  { id: "1.20.6", kind: "release", released: "2024-04-29T12:00:00+00:00", supported: true, javaMajor: 21 },
  { id: "1.20.4", kind: "release", released: "2023-12-07T12:00:00+00:00", supported: true, javaMajor: 17 },
  { id: "1.20.1", kind: "release", released: "2023-06-12T12:00:00+00:00", supported: true, javaMajor: 17 },
  { id: "1.19.4", kind: "release", released: "2023-03-14T12:00:00+00:00", supported: true, javaMajor: 17 },
  { id: "1.19.2", kind: "release", released: "2022-08-05T12:00:00+00:00", supported: true, javaMajor: 17 },
  { id: "1.18.2", kind: "release", released: "2022-02-28T12:00:00+00:00", supported: true, javaMajor: 17 },
  { id: "1.17.1", kind: "release", released: "2021-07-06T12:00:00+00:00", supported: true, javaMajor: 16 },
  { id: "1.16.5", kind: "release", released: "2021-01-15T12:00:00+00:00", supported: true, javaMajor: 8 },
  { id: "1.12.2", kind: "release", released: "2017-09-18T12:00:00+00:00", supported: true, javaMajor: 8 },
  { id: "1.8.9", kind: "release", released: "2015-12-09T12:00:00+00:00", supported: true, javaMajor: 8 },
  { id: "25w14a", kind: "snapshot", released: "2025-04-02T12:00:00+00:00", supported: false, javaMajor: 21 },
];

const FALLBACK_MODS: ModHit[] = [
  {
    provider: "modrinth",
    id: "AANobbMI",
    title: "Sodium",
    description: "The fastest and most compatible rendering optimization mod for Minecraft.",
    author: "JellySquid",
    downloads: 48_500_000,
    iconUrl: null,
    pageUrl: "https://modrinth.com/mod/sodium",
  },
  {
    provider: "modrinth",
    id: "gvQqBUqZ",
    title: "Lithium",
    description: "No-compromises game logic and server optimization mod.",
    author: "JellySquid",
    downloads: 29_100_000,
    iconUrl: null,
    pageUrl: "https://modrinth.com/mod/lithium",
  },
  {
    provider: "modrinth",
    id: "P7dR8mSH",
    title: "Fabric API",
    description: "Essential hooks for Fabric mods.",
    author: "modmuss50",
    downloads: 94_000_000,
    iconUrl: null,
    pageUrl: "https://modrinth.com/mod/fabric-api",
  },
  {
    provider: "modrinth",
    id: "YL57xq9U",
    title: "Iris Shaders",
    description: "A modern shaders mod for Minecraft intended to be compatible with existing OptiFine shader packs.",
    author: "coderbot",
    downloads: 31_000_000,
    iconUrl: null,
    pageUrl: "https://modrinth.com/mod/iris",
  },
];

const FALLBACK_SHADERS: ModHit[] = [
  {
    provider: "modrinth",
    id: "R6NEzAwj",
    title: "Complementary Shaders - Unbound",
    description: "Transforming the visuals of Minecraft with exceptional quality, detail, and performance.",
    author: "EminGT",
    downloads: 18_400_000,
    iconUrl: null,
    pageUrl: "https://modrinth.com/shader/complementary-unbound",
  },
  {
    provider: "modrinth",
    id: "518225",
    title: "BSL Shaders",
    description: "Bright, warm, and customizable shader pack for Minecraft.",
    author: "Capttatsu",
    downloads: 14_200_000,
    iconUrl: null,
    pageUrl: "https://modrinth.com/shader/bsl-shaders",
  },
];

const FALLBACK_PACKS: PackHit[] = [
  {
    provider: "modrinth",
    id: "1bokaNcj",
    title: "Vanilla Tweaks Styled",
    description: "Clean vanilla-friendly visual improvements and subtle quality-of-life textures.",
    author: "MapleCommunity",
    downloads: 2_100_000,
    iconUrl: null,
    pageUrl: "https://modrinth.com/resourcepack/vanilla-tweaks",
    resolution: "16x",
  },
];

function readJson<T>(key: string, fallback: T): T {
  try {
    const raw = window.localStorage.getItem(key);
    if (!raw) return fallback;
    return JSON.parse(raw) as T;
  } catch {
    return fallback;
  }
}

function writeJson(key: string, value: unknown) {
  try {
    window.localStorage.setItem(key, JSON.stringify(value));
  } catch {
    /* localStorage unavailable */
  }
}

function makeSettingsState(settings: Settings): SettingsState {
  return {
    settings,
    status: "loaded",
    message: null,
    filePath: "~/.maple-client/settings.json",
    totalRamMb: 16384,
    minMemoryMb: 1024,
    maxMemoryMb: 12288,
  };
}

function getInstances(): InstanceView[] {
  return readJson<InstanceView[]>(STORAGE_INSTANCES, DEFAULT_INSTANCES);
}

function setInstances(list: InstanceView[]) {
  writeJson(STORAGE_INSTANCES, list);
}

function getInstalledKeys(): Record<string, boolean> {
  return readJson<Record<string, boolean>>(STORAGE_INSTALLED, {
    "1.21.11:fabric": true,
    "1.21.11:vanilla": true,
  });
}

function setInstalledKey(version: string, loader: string, value: boolean) {
  const map = getInstalledKeys();
  map[`${version}:${loader}`] = value;
  writeJson(STORAGE_INSTALLED, map);
}

function modStoreKey(version: string, profile?: string | null): string {
  return profile || `default:${version}`;
}

function getModsMap(): Record<string, InstalledMod[]> {
  return readJson<Record<string, InstalledMod[]>>(STORAGE_MODS, DEFAULT_MODS);
}

function setModsMap(map: Record<string, InstalledMod[]>) {
  writeJson(STORAGE_MODS, map);
}

function getPacksMap(): Record<string, InstalledPack[]> {
  return readJson<Record<string, InstalledPack[]>>(STORAGE_PACKS, {});
}

function setPacksMap(map: Record<string, InstalledPack[]>) {
  writeJson(STORAGE_PACKS, map);
}

function getSkins(): SkinEntry[] {
  try {
    const raw = window.localStorage.getItem(STORAGE_SKINS);
    if (raw === null) return [];
    const parsed = JSON.parse(raw);
    return Array.isArray(parsed) ? (parsed as SkinEntry[]) : [];
  } catch {
    return [];
  }
}

function setSkins(list: SkinEntry[]) {
  writeJson(STORAGE_SKINS, list);
}

const javaProgressListeners = new Set<(p: InstallProgress) => void>();
const gameProgressListeners = new Set<(p: GameProgress) => void>();
const gameExitListeners = new Set<(e: GameExit) => void>();

let gameRunning = false;
let gameLogText = "";
let gameTimer: number | null = null;
let installCancelled = false;
let javaCancelled = false;

function requiredJavaFor(version: string): number {
  const parts = version.split(".");
  const minor = Number(parts[1] ?? 21);
  if (minor >= 21 || (minor === 20 && Number(parts[2] ?? 0) >= 5)) return 21;
  if (minor >= 17) return 17;
  return 8;
}

async function fetchJsonWithTimeout<T>(url: string, timeoutMs = 4500): Promise<T> {
  const ctrl = new AbortController();
  const id = window.setTimeout(() => ctrl.abort(), timeoutMs);
  try {
    const res = await fetch(url, { signal: ctrl.signal });
    if (!res.ok) throw new Error(`HTTP ${res.status}`);
    return (await res.json()) as T;
  } finally {
    window.clearTimeout(id);
  }
}

interface ModrinthSearchResponse {
  total_hits: number;
  hits: Array<{
    project_id: string;
    slug: string;
    title: string;
    description: string;
    author: string;
    downloads: number;
    icon_url: string | null;
    project_type: string;
  }>;
}

async function searchModrinth(
  projectType: "mod" | "shader" | "resourcepack",
  query: string,
  version: string,
  offset: number,
  category?: string | null,
  sort?: string | null,
): Promise<{ hits: ModHit[]; total: number }> {
  const facets: string[][] = [[`project_type:${projectType}`]];
  if (projectType === "mod") facets.push(["categories:fabric"]);
  if (version) facets.push([`versions:${version}`]);
  if (category) facets.push([`categories:${category}`]);
  const params = new URLSearchParams({
    query,
    offset: String(offset),
    limit: "20",
    facets: JSON.stringify(facets),
  });
  if (sort) params.set("index", sort);
  const data = await fetchJsonWithTimeout<ModrinthSearchResponse>(
    `https://api.modrinth.com/v2/search?${params.toString()}`,
  );
  const pathType = projectType === "resourcepack" ? "resourcepack" : projectType;
  return {
    total: data.total_hits,
    hits: data.hits.map((h) => ({
      provider: "modrinth",
      id: h.project_id,
      title: h.title,
      description: h.description,
      author: h.author,
      downloads: h.downloads,
      iconUrl: h.icon_url || null,
      pageUrl: `https://modrinth.com/${pathType}/${h.slug}`,
    })),
  };
}

export const webApi = {
  getAppInfo: async (): Promise<AppInfo> => ({
    name: "Maple Client",
    version: "0.4.0",
    target_minecraft: "1.21.11",
    launcher_ready: true,
  }),

  getSystemInfo: async (): Promise<SystemInfo> => {
    const cores = typeof navigator !== "undefined" && navigator.hardwareConcurrency ? navigator.hardwareConcurrency : 8;
    const ua = typeof navigator !== "undefined" ? navigator.userAgent : "";
    const osName = ua.includes("Win") ? "Windows" : ua.includes("Mac") ? "macOS" : "Linux";
    return {
      osName,
      osVersion: "Web Preview",
      osLongVersion: `${osName} (Browser Runtime)`,
      kernelVersion: null,
      arch: "x86_64",
      cpuBrand: "Browser Host CPU",
      cpuLogicalCores: cores,
      cpuPhysicalCores: Math.max(1, Math.floor(cores / 2)),
      totalRamMb: 16384,
      availableRamMb: 8192,
    };
  },

  detectJava: async (configuredPath: string | null): Promise<JavaDetectionRaw> => {
    const installs: JavaInstallRaw[] = [
      {
        path: configuredPath || "/opt/java/temurin-21/bin/java",
        source: "Maple Client web runtime",
        ran: true,
        output: 'openjdk version "21.0.5" 2024-10-15 LTS\nOpenJDK Runtime Environment Temurin-21.0.5+11',
        error: null,
      },
      {
        path: "/opt/java/temurin-17/bin/java",
        source: "Common install folder",
        ran: true,
        output: 'openjdk version "17.0.13" 2024-10-15\nOpenJDK Runtime Environment Temurin-17.0.13+11',
        error: null,
      },
      {
        path: "/opt/java/temurin-8/bin/java",
        source: "Common install folder",
        ran: true,
        output: 'java version "1.8.0_432"\nJava(TM) SE Runtime Environment',
        error: null,
      },
    ];
    return {
      installs,
      candidatesChecked: 4,
      notes: ["Running in browser preview mode; simulated Java 21, 17, and 8 runtimes provided."],
    };
  },

  inspectJava: async (path: string): Promise<JavaInstallRaw> => ({
    path,
    source: "Custom path",
    ran: true,
    output: 'openjdk version "21.0.5" 2024-10-15 LTS',
    error: null,
  }),

  installJava: async (major = 21): Promise<InstallResult> => {
    javaCancelled = false;
    const steps: InstallProgress[] = [
      { stage: "checking", downloaded: 0, total: 100, message: `Checking Java ${major}` },
      { stage: "downloading", downloaded: 45_000_000, total: 90_000_000, message: `Downloading Temurin ${major}` },
      { stage: "extracting", downloaded: 90_000_000, total: 90_000_000, message: "Extracting runtime" },
      { stage: "done", downloaded: 90_000_000, total: 90_000_000, message: "Ready" },
    ];
    for (const step of steps) {
      if (javaCancelled) {
        return {
          status: "cancelled",
          message: null,
          javaPath: null,
          version: null,
          source: null,
          configured: false,
          settings: null,
        };
      }
      javaProgressListeners.forEach((fn) => fn(step));
      await new Promise((r) => setTimeout(r, 120));
    }
    const javaPath = `/opt/java/temurin-${major}/bin/java`;
    const current = readJson<Settings>(STORAGE_SETTINGS, DEFAULT_SETTINGS);
    const next = { ...current, javaPath };
    writeJson(STORAGE_SETTINGS, next);
    return {
      status: "installed",
      message: null,
      javaPath,
      version: `${major}.0.5`,
      source: "Maple Client runtime",
      configured: true,
      settings: makeSettingsState(next),
    };
  },

  cancelJavaInstall: async (): Promise<boolean> => {
    javaCancelled = true;
    return true;
  },

  onJavaInstallProgress: async (handler: (p: InstallProgress) => void): Promise<() => void> => {
    javaProgressListeners.add(handler);
    return () => javaProgressListeners.delete(handler);
  },

  authStatus: async (): Promise<AuthStatus> => ({
    state: "signedOut",
    configured: true,
    savedLogin: false,
    profile: null,
    message: null,
    accounts: [],
    activeId: null,
  }),

  authRestore: async (): Promise<AuthStatus> => ({
    state: "signedOut",
    configured: true,
    savedLogin: false,
    profile: null,
    message: null,
    accounts: [],
    activeId: null,
  }),

  authSignIn: async (): Promise<AuthStatus> => ({
    state: "failed",
    configured: true,
    savedLogin: false,
    profile: null,
    message: "Microsoft sign-in requires the Maple Client desktop app. Use Offline name in browser preview.",
    accounts: [],
    activeId: null,
  }),

  authSignInWindow: async (): Promise<AuthStatus> => ({
    state: "failed",
    configured: true,
    savedLogin: false,
    profile: null,
    message: "Microsoft sign-in requires the Maple Client desktop app. Use Offline name in browser preview.",
    accounts: [],
    activeId: null,
  }),

  authCancel: async (): Promise<boolean> => true,

  authSwitch: async (_id: string): Promise<AuthStatus> => webApi.authStatus(),

  authSignOut: async (_id?: string | null): Promise<AuthStatus> => webApi.authStatus(),

  openMicrosoftLink: async (_url: string): Promise<void> => {},

  onAuthDeviceCode: async (_handler: (info: DeviceCodeInfo) => void): Promise<() => void> => () => {},

  listInstances: async (): Promise<InstanceSummary[]> => {
    const modsMap = getModsMap();
    return getInstances().map((i) => ({
      minecraft: i.minecraft,
      loader: i.loader,
      modCount: (modsMap[i.id] ?? []).length,
    }));
  },

  listInstanceViews: async (): Promise<InstanceView[]> => {
    const modsMap = getModsMap();
    return getInstances().map((i) => ({
      ...i,
      modCount: (modsMap[i.id] ?? []).length,
    }));
  },

  instanceContents: async (id: string): Promise<InstanceContents> => {
    const modsMap = getModsMap();
    const packsMap = getPacksMap();
    return {
      worlds: 1,
      screenshots: 0,
      mods: (modsMap[id] ?? []).length,
      resourcePacks: (packsMap[id] ?? []).length,
    };
  },

  saveInstance: async (config: {
    id: string;
    minecraft: string;
    loader: "vanilla" | "fabric";
    loaderVersion: string | null;
    name: string;
    icon: number;
    javaPath: string | null;
    memoryMb: number | null;
    gameDir: string | null;
    jvmArgs: string;
    lastPlayed: number;
    clonedFrom: string | null;
  }): Promise<InstanceView> => {
    const list = getInstances();
    const modsMap = getModsMap();
    const view: InstanceView = {
      id: config.id || `${config.loader}-${config.minecraft}-${Date.now()}`,
      minecraft: config.minecraft,
      loader: config.loader,
      loaderVersion: config.loader === "fabric" ? config.loaderVersion ?? "0.17.0" : null,
      name: config.name,
      icon: config.icon,
      javaPath: config.javaPath,
      memoryMb: config.memoryMb,
      gameDir: config.gameDir ?? `~/.maple-client/instances/${config.id}`,
      customGameDir: Boolean(config.gameDir),
      jvmArgs: config.jvmArgs,
      lastPlayed: config.lastPlayed,
      modCount: (modsMap[config.id] ?? []).length,
      javaMajor: requiredJavaFor(config.minecraft),
      clonedFrom: config.clonedFrom,
      optifine: null,
    };
    const idx = list.findIndex((x) => x.id === view.id);
    if (idx >= 0) {
      view.optifine = list[idx].optifine;
      list[idx] = view;
    } else {
      list.push(view);
      setInstalledKey(view.minecraft, view.loader, true);
    }
    setInstances(list);
    return view;
  },

  listOptifineEditions: async (minecraft: string): Promise<OptifineEdition[]> => {
    if (minecraft === "1.8.9") {
      return [
        { fileName: "OptiFine_1.8.9_HD_U_M5.jar", edition: "HD U M5", minecraft, preview: false },
        { fileName: "OptiFine_1.8.9_HD_U_L5.jar", edition: "HD U L5", minecraft, preview: false },
      ];
    }
    if (minecraft.startsWith("1.12")) {
      return [{ fileName: `OptiFine_${minecraft}_HD_U_G5.jar`, edition: "HD U G5", minecraft, preview: false }];
    }
    return [{ fileName: `OptiFine_${minecraft}_HD_U_I5.jar`, edition: "HD U I5", minecraft, preview: false }];
  },

  downloadOptifine: async (id: string, fileName?: string | null): Promise<InstanceView> => {
    const list = getInstances();
    const target = list.find((x) => x.id === id);
    if (!target) throw new Error("Instance not found.");
    const picked = fileName || `OptiFine_${target.minecraft}_HD_U_M5.jar`;
    const clean = picked.replace(/^OptiFine_/i, "").replace(/\.jar$/i, "");
    target.optifine = clean;
    setInstances(list);
    return target;
  },

  installOptifine: async (id: string, fileName: string, _dataBase64: string): Promise<InstanceView> => {
    const list = getInstances();
    const target = list.find((x) => x.id === id);
    if (!target) throw new Error("Instance not found.");
    const clean = fileName.replace(/^OptiFine_/i, "").replace(/\.jar$/i, "");
    target.optifine = clean;
    setInstances(list);
    return target;
  },

  removeOptifine: async (id: string): Promise<InstanceView> => {
    const list = getInstances();
    const target = list.find((x) => x.id === id);
    if (!target) throw new Error("Instance not found.");
    target.optifine = null;
    setInstances(list);
    return target;
  },

  cloneInstance: async (id: string, name: string, _copyData: boolean): Promise<InstanceView> => {
    const list = getInstances();
    const src = list.find((x) => x.id === id);
    if (!src) throw new Error("Instance not found.");
    const clone: InstanceView = {
      ...src,
      id: `${src.id}-copy-${Date.now().toString(36)}`,
      name,
      clonedFrom: src.id,
      lastPlayed: 0,
    };
    list.push(clone);
    setInstances(list);
    return clone;
  },

  deleteInstance: async (id: string, _deleteFiles: boolean): Promise<void> => {
    setInstances(getInstances().filter((x) => x.id !== id));
  },

  repairInstance: async (id: string): Promise<GameInstallResult> => {
    const inst = getInstances().find((x) => x.id === id);
    if (inst) setInstalledKey(inst.minecraft, inst.loader, true);
    return { status: "installed", message: null, loader: inst?.loaderVersion ?? null };
  },

  switchFabricLoader: async (id: string, loaderVersion: string): Promise<GameInstallResult> => {
    const list = getInstances();
    const inst = list.find((x) => x.id === id);
    if (inst) {
      inst.loaderVersion = loaderVersion;
      setInstances(list);
    }
    return { status: "installed", message: null, loader: loaderVersion };
  },

  fabricLoaderVersions: async (version: string): Promise<FabricLoaderOption[]> => [
    { version: "0.17.0", stable: true, minecraft: version },
    { version: "0.16.10", stable: true, minecraft: version },
    { version: "0.16.9", stable: true, minecraft: version },
  ],

  gameStatus: async (version: string, loader: string): Promise<GameStatus> => {
    const installed = Boolean(getInstalledKeys()[`${version}:${loader}`]);
    return {
      installed,
      minecraft: version,
      loader: installed && loader === "fabric" ? "0.17.0" : null,
      gameDir: "~/.maple-client/game",
      running: gameRunning,
    };
  },

  listGameVersions: async (): Promise<string[]> =>
    FALLBACK_VERSIONS.filter((v) => v.kind === "release").map((v) => v.id),

  listVersionCatalog: async (): Promise<VersionEntry[]> => {
    try {
      const manifest = await fetchJsonWithTimeout<{
        versions: Array<{ id: string; type: string; releaseTime: string }>;
      }>("https://piston-meta.mojang.com/mc/game/version_manifest_v2.json", 3500);
      return manifest.versions.map((v) => ({
        id: v.id,
        kind: v.type,
        released: v.releaseTime,
        supported: v.type === "release",
        javaMajor: requiredJavaFor(v.id),
      }));
    } catch {
      return FALLBACK_VERSIONS;
    }
  },

  installGame: async (version: string, loader: string, loaderVersion: string | null = null): Promise<GameInstallResult> => {
    installCancelled = false;
    const total = 24;
    for (let done = 1; done <= total; done += 4) {
      if (installCancelled) return { status: "cancelled", message: null, loader: null };
      const progress: GameProgress = {
        stage: done === 1 ? "metadata" : done >= total - 3 ? "finishing" : "downloading",
        done: Math.min(done, total),
        total,
        bytesDone: Math.min(done, total) * 2_000_000,
        bytesTotal: total * 2_000_000,
        message: `Preparing Minecraft ${version} (${loader})`,
      };
      gameProgressListeners.forEach((fn) => fn(progress));
      await new Promise((r) => setTimeout(r, 90));
    }
    setInstalledKey(version, loader, true);
    const list = getInstances();
    if (!list.some((i) => i.minecraft === version && i.loader === loader)) {
      list.push({
        id: `${loader}-${version}`,
        minecraft: version,
        loader: loader === "vanilla" ? "vanilla" : "fabric",
        loaderVersion: loader === "fabric" ? loaderVersion ?? "0.17.0" : null,
        name: `${loader === "fabric" ? "Fabric" : "Vanilla"} ${version}`,
        icon: 0,
        javaPath: null,
        memoryMb: null,
        gameDir: `~/.maple-client/instances/${loader}-${version}`,
        customGameDir: false,
        jvmArgs: "",
        lastPlayed: 0,
        modCount: 0,
        javaMajor: requiredJavaFor(version),
        clonedFrom: null,
        optifine: null,
      });
      setInstances(list);
    }
    return { status: "installed", message: null, loader: loader === "fabric" ? loaderVersion ?? "0.17.0" : null };
  },

  cancelGameInstall: async (): Promise<boolean> => {
    installCancelled = true;
    return true;
  },

  launchGame: async (
    javaPath: string,
    mode: "offline" | "microsoft",
    username: string | null,
    version: string,
    loader: string,
    _profile?: string,
    instanceId?: string,
    server?: string,
    _theme?: string,
    _accent?: string,
  ): Promise<LaunchResult> => {
    if (gameRunning) {
      return { started: false, message: "Minecraft is already running.", logPath: null };
    }
    gameRunning = true;
    const player = username || "Player";
    const lines = [
      `[Maple Client] Web preview launch simulation`,
      `[Maple Client] Java: ${javaPath}`,
      `[Maple Client] Version: Minecraft ${version} (${loader})`,
      `[Maple Client] Account: ${mode === "offline" ? `${player} (offline)` : player}`,
      server ? `[Maple Client] Quick Play server: ${server}` : null,
      `[main/INFO]: Setting user: ${player}`,
      `[main/INFO]: LWJGL Version: 3.3.3 (simulated in browser preview)`,
      `[Render thread/INFO]: Sound engine started`,
      `[Maple Client] Note: Full native Minecraft process execution requires the Maple Client desktop app.`,
    ]
      .filter(Boolean)
      .join("\n");
    gameLogText = lines + "\n";

    if (instanceId) {
      const list = getInstances();
      const target = list.find((i) => i.id === instanceId);
      if (target) {
        target.lastPlayed = Date.now();
        setInstances(list);
      }
    }

    if (gameTimer !== null) window.clearTimeout(gameTimer);
    gameTimer = window.setTimeout(() => {
      if (!gameRunning) return;
      gameRunning = false;
      gameLogText += "[Render thread/INFO]: Stopping!\n";
      gameExitListeners.forEach((fn) =>
        fn({ code: 0, logPath: "~/.maple-client/logs/latest.log", stopped: false, crash: null }),
      );
    }, 6000);

    return { started: true, message: null, logPath: "~/.maple-client/logs/latest.log" };
  },

  serverStatus: async (address: string): Promise<ServerStatus> => {
    try {
      const data = await fetchJsonWithTimeout<{
        online: boolean;
        version?: string;
        players?: { online?: number; max?: number };
        motd?: { clean?: string[]; raw?: string[] };
        icon?: string;
      }>(`https://api.mcsrvstat.us/3/${encodeURIComponent(address)}`, 4000);
      return {
        address,
        online: Boolean(data.online),
        latencyMs: data.online ? 42 : null,
        version: data.version ?? null,
        playersOnline: data.players?.online ?? null,
        playersMax: data.players?.max ?? null,
        motd: data.motd?.clean?.join(" ") ?? null,
        motdFormatted: data.motd?.raw?.join(" ") ?? data.motd?.clean?.join(" ") ?? null,
        icon: data.icon ?? null,
        error: data.online ? null : "The server did not answer.",
      };
    } catch {
      return {
        address,
        online: false,
        latencyMs: null,
        version: null,
        playersOnline: null,
        playersMax: null,
        motd: null,
        icon: null,
        error: "Server ping unavailable in browser preview.",
      };
    }
  },

  listProfiles: async (): Promise<Profile[]> => [],
  createProfile: async (name: string, version: string, loader: string): Promise<Profile> => ({
    id: `prof-${Date.now()}`,
    name,
    minecraft: version,
    fabric: loader === "fabric",
    color: 0,
  }),
  deleteProfile: async (_id: string): Promise<void> => {},

  openCommunity: async (): Promise<void> => {},
  openGithub: async (): Promise<void> => {},
  openWebsite: async (): Promise<void> => {},

  listSkins: async (): Promise<SkinEntry[]> => getSkins(),

  addSkinFile: async (name: string, model: SkinModel, dataBase64: string): Promise<SkinEntry> => {
    const list = getSkins();
    const entry: SkinEntry = {
      id: `skin-${Date.now().toString(36)}`,
      name,
      model,
      source: "file",
      dataUrl: `data:image/png;base64,${dataBase64}`,
    };
    list.unshift(entry);
    setSkins(list);
    return entry;
  },

  addSkinPlayer: async (player: string): Promise<SkinEntry> => {
    const list = getSkins();
    const entry: SkinEntry = {
      id: `skin-${Date.now().toString(36)}`,
      name: player,
      model: "classic",
      source: `player:${player}`,
      dataUrl: fallbackSkin("classic"),
    };
    list.unshift(entry);
    setSkins(list);
    return entry;
  },

  addSkinUrl: async (url: string, name: string, model: SkinModel): Promise<SkinEntry> => {
    const list = getSkins();
    const entry: SkinEntry = {
      id: `skin-${Date.now().toString(36)}`,
      name,
      model,
      source: "url",
      dataUrl: url.startsWith("data:") ? url : fallbackSkin(model),
    };
    list.unshift(entry);
    setSkins(list);
    return entry;
  },

  setSkinModel: async (id: string, model: SkinModel): Promise<SkinEntry> => {
    const list = getSkins();
    const target = list.find((s) => s.id === id);
    if (!target) throw new Error("Skin not found.");
    target.model = model;
    setSkins(list);
    return target;
  },

  removeSkin: async (id: string): Promise<void> => {
    setSkins(getSkins().filter((s) => s.id !== id));
  },

  applySkin: async (id: string): Promise<void> => {
    try {
      window.localStorage.setItem("maple.web.appliedSkin", id);
    } catch {
      /* ignore */
    }
  },

  playerSkin: async (_player: string): Promise<string | null> => {
    const appliedId = typeof window !== "undefined" ? window.localStorage.getItem("maple.web.appliedSkin") : null;
    const match = getSkins().find((s) => s.id === appliedId) ?? getSkins()[0];
    return match?.dataUrl ?? fallbackSkin("classic");
  },

  playerAppearance: async (player: string): Promise<PlayerAppearance> => {
    const appliedId = typeof window !== "undefined" ? window.localStorage.getItem("maple.web.appliedSkin") : null;
    const match = getSkins().find((s) => s.id === appliedId) ?? getSkins()[0];
    return {
      id: player,
      name: player,
      model: match?.model ?? "classic",
      skin: match?.dataUrl ?? fallbackSkin("classic"),
      cape: null,
    };
  },

  accountCapes: async (): Promise<OwnedCape[]> => [],

  quitApp: async (): Promise<void> => {},

  curseforgeAvailable: async (): Promise<boolean> => false,

  searchMods: async (
    _provider: ModProvider,
    query: string,
    version: string,
    offset: number,
    category?: string,
    sort?: string,
  ): Promise<ModSearchResult> => {
    try {
      return await searchModrinth("mod", query, version, offset, category, sort);
    } catch {
      const q = query.trim().toLowerCase();
      const filtered = q
        ? FALLBACK_MODS.filter((m) => m.title.toLowerCase().includes(q) || m.description.toLowerCase().includes(q))
        : FALLBACK_MODS;
      return { hits: filtered, total: filtered.length };
    }
  },

  installMod: async (_provider: ModProvider, id: string, version: string, profile?: string): Promise<ModInstallReport> => {
    const map = getModsMap();
    const key = modStoreKey(version, profile);
    const existing = map[key] ?? [];
    const hit = FALLBACK_MODS.find((m) => m.id === id || m.pageUrl?.endsWith(`/${id}`));
    const slug = hit?.title.toLowerCase().replace(/[^a-z0-9]+/g, "-") ?? id.toLowerCase();
    const fileName = `${slug}-${version}.jar`;
    if (existing.some((m) => m.fileName === fileName || m.id === slug)) {
      return { installed: [], present: [fileName] };
    }
    existing.push({
      fileName,
      size: 640_000,
      enabled: true,
      id: slug,
      name: hit?.title ?? id,
      version: `1.0.0+mc${version}`,
      description: hit?.description ?? "Installed via Maple Client.",
      authors: hit ? [hit.author] : [],
      icon: hit?.iconUrl ?? null,
    });
    map[key] = existing;
    setModsMap(map);
    return { installed: [fileName], present: [] };
  },

  listMods: async (version: string, profile?: string): Promise<InstalledMod[]> => {
    const map = getModsMap();
    return map[modStoreKey(version, profile)] ?? [];
  },

  modVersions: async (project: string, version: string, _kind: "mod" | "shader" = "mod"): Promise<ModVersion[]> => {
    try {
      const params = new URLSearchParams({
        game_versions: JSON.stringify([version]),
      });
      const list = await fetchJsonWithTimeout<
        Array<{ id: string; version_number: string; version_type: string; downloads: number; date_published: string }>
      >(`https://api.modrinth.com/v2/project/${encodeURIComponent(project)}/version?${params.toString()}`);
      return list.slice(0, 15).map((v) => ({
        id: v.id,
        name: v.version_number,
        versionType: v.version_type,
        downloads: v.downloads,
        published: v.date_published,
      }));
    } catch {
      return [
        {
          id: `${project}-latest`,
          name: `1.0.0+mc${version}`,
          versionType: "release",
          downloads: 12000,
          published: new Date().toISOString(),
        },
      ];
    }
  },

  installModVersion: async (
    id: string,
    versionId: string,
    version: string,
    profile?: string,
    replace: string[] = [],
  ): Promise<ModInstallReport> => {
    const map = getModsMap();
    const key = modStoreKey(version, profile);
    const list = (map[key] ?? []).filter((m) => !replace.includes(m.fileName));
    const fileName = `${id}-${versionId}.jar`;
    list.push({
      fileName,
      size: 512_000,
      enabled: true,
      id,
      name: id,
      version: versionId,
      description: null,
      authors: [],
      icon: null,
    });
    map[key] = list;
    setModsMap(map);
    return { installed: [fileName], present: [], removed: replace };
  },

  searchShaders: async (query: string, version: string, offset: number, sort?: string): Promise<ModSearchResult> => {
    try {
      return await searchModrinth("shader", query, version, offset, null, sort);
    } catch {
      const q = query.trim().toLowerCase();
      const filtered = q
        ? FALLBACK_SHADERS.filter((s) => s.title.toLowerCase().includes(q) || s.description.toLowerCase().includes(q))
        : FALLBACK_SHADERS;
      return { hits: filtered, total: filtered.length };
    }
  },

  installShader: async (id: string, _version: string, _profile?: string): Promise<string> => `${id}.zip`,

  setModEnabled: async (version: string, fileName: string, enabled: boolean, profile?: string): Promise<string> => {
    const map = getModsMap();
    const key = modStoreKey(version, profile);
    const list = map[key] ?? [];
    const target = list.find((m) => m.fileName === fileName);
    const nextName = enabled ? fileName.replace(/\.disabled$/i, "") : fileName.endsWith(".disabled") ? fileName : `${fileName}.disabled`;
    if (target) {
      target.enabled = enabled;
      target.fileName = nextName;
      setModsMap(map);
    }
    return nextName;
  },

  removeMod: async (version: string, fileName: string, profile?: string): Promise<void> => {
    const map = getModsMap();
    const key = modStoreKey(version, profile);
    map[key] = (map[key] ?? []).filter((m) => m.fileName !== fileName);
    setModsMap(map);
  },

  inspectModFile: async (fileName: string, dataBase64: string, version: string, profile?: string): Promise<ModInspection> => {
    const map = getModsMap();
    const existing = map[modStoreKey(version, profile)] ?? [];
    const duplicate = existing.find((m) => m.fileName === fileName);
    return {
      fileName,
      size: Math.round((dataBase64.length * 3) / 4),
      installable: true,
      modId: fileName.replace(/\.jar$/i, "").toLowerCase(),
      name: fileName.replace(/\.jar$/i, ""),
      version: "1.0.0",
      description: "Uploaded mod file",
      authors: [],
      icon: null,
      minecraft: version,
      fabricLoader: ">=0.16.0",
      java: ">=21",
      dependencies: [],
      duplicateOf: duplicate?.fileName ?? null,
      sameFile: Boolean(duplicate),
      problems: [],
    };
  },

  installUploadedMod: async (
    fileName: string,
    dataBase64: string,
    version: string,
    profile: string | undefined,
    overwrite: boolean,
  ): Promise<UploadOutcome> => {
    const map = getModsMap();
    const key = modStoreKey(version, profile);
    const list = map[key] ?? [];
    const exists = list.some((m) => m.fileName === fileName);
    if (exists && !overwrite) {
      return { fileName, status: "conflict", message: "A mod with this filename is already installed." };
    }
    const filtered = list.filter((m) => m.fileName !== fileName);
    filtered.push({
      fileName,
      size: Math.round((dataBase64.length * 3) / 4),
      enabled: true,
      id: fileName.replace(/\.jar$/i, "").toLowerCase(),
      name: fileName.replace(/\.jar$/i, ""),
      version: "1.0.0",
      description: null,
      authors: [],
      icon: null,
    });
    map[key] = filtered;
    setModsMap(map);
    return { fileName, status: "installed", message: null };
  },

  searchResourcePacks: async (
    _provider: ModProvider,
    query: string,
    version: string,
    offset: number,
    resolution?: string,
    sort?: string,
  ): Promise<PackSearchResult> => {
    try {
      const res = await searchModrinth("resourcepack", query, version, offset, resolution || null, sort);
      return {
        total: res.total,
        hits: res.hits.map((h) => ({ ...h, resolution: resolution || null })),
      };
    } catch {
      return { hits: FALLBACK_PACKS, total: FALLBACK_PACKS.length };
    }
  },

  resourcePackDetails: async (provider: ModProvider, id: string, version: string): Promise<PackDetails> => {
    try {
      const proj = await fetchJsonWithTimeout<{
        id: string;
        slug: string;
        title: string;
        description: string;
        body: string;
        downloads: number;
        icon_url: string | null;
        gallery: Array<{ url: string }>;
        game_versions: string[];
      }>(`https://api.modrinth.com/v2/project/${encodeURIComponent(id)}`);
      return {
        provider,
        id: proj.id,
        title: proj.title,
        description: proj.description,
        longDescription: proj.body,
        author: "Modrinth Creator",
        downloads: proj.downloads,
        iconUrl: proj.icon_url,
        pageUrl: `https://modrinth.com/resourcepack/${proj.slug}`,
        gallery: (proj.gallery ?? []).map((g) => g.url),
        versions: proj.game_versions ?? [version],
        resolution: null,
        fileName: `${proj.slug}.zip`,
        fileSize: 4_200_000,
      };
    } catch {
      const hit = FALLBACK_PACKS[0];
      return {
        provider,
        id,
        title: hit.title,
        description: hit.description,
        longDescription: hit.description,
        author: hit.author,
        downloads: hit.downloads,
        iconUrl: hit.iconUrl,
        pageUrl: hit.pageUrl,
        gallery: [],
        versions: [version],
        resolution: hit.resolution,
        fileName: `${id}.zip`,
        fileSize: 2_048_000,
      };
    }
  },

  installResourcePack: async (_provider: ModProvider, id: string, version: string, profile?: string): Promise<InstalledPack> => {
    const map = getPacksMap();
    const key = modStoreKey(version, profile);
    const list = map[key] ?? [];
    const pack: InstalledPack = {
      fileName: `${id}.zip`,
      size: 2_048_000,
      description: `Resource pack ${id}`,
      packFormat: 34,
      enabled: true,
      icon: null,
    };
    if (!list.some((p) => p.fileName === pack.fileName)) {
      list.push(pack);
      map[key] = list;
      setPacksMap(map);
    }
    return pack;
  },

  listResourcePacks: async (version: string, profile?: string): Promise<InstalledPack[]> => {
    const map = getPacksMap();
    return map[modStoreKey(version, profile)] ?? [];
  },

  setResourcePackEnabled: async (version: string, fileName: string, enabled: boolean, profile?: string): Promise<boolean> => {
    const map = getPacksMap();
    const key = modStoreKey(version, profile);
    const list = map[key] ?? [];
    const target = list.find((p) => p.fileName === fileName);
    if (target) {
      target.enabled = enabled;
      setPacksMap(map);
    }
    return enabled;
  },

  removeResourcePack: async (version: string, fileName: string, profile?: string): Promise<void> => {
    const map = getPacksMap();
    const key = modStoreKey(version, profile);
    map[key] = (map[key] ?? []).filter((p) => p.fileName !== fileName);
    setPacksMap(map);
  },

  stopGame: async (): Promise<boolean> => {
    if (!gameRunning) return false;
    gameRunning = false;
    if (gameTimer !== null) {
      window.clearTimeout(gameTimer);
      gameTimer = null;
    }
    gameLogText += "[Maple Client] Stopped by user.\n";
    gameExitListeners.forEach((fn) =>
      fn({ code: 0, logPath: "~/.maple-client/logs/latest.log", stopped: true, crash: null }),
    );
    return true;
  },

  readGameLog: async (offset: number): Promise<GameLogChunk> => ({
    text: gameLogText.slice(offset),
    offset: gameLogText.length,
  }),

  openGameFolder: async (_kind: GameFolder): Promise<void> => {},

  openInstanceFolder: async (_id: string): Promise<void> => {},

  diagnoseCrash: async (input: {
    logTail: string;
    report: string | null;
    version: string;
    loader: string;
    javaMajor: number | null;
    instanceId: string | null;
  }): Promise<Diagnosis> => ({
    cause: "No crash detected in browser preview.",
    confidence: "low",
    evidence: input.logTail ? [input.logTail.slice(0, 120)] : [],
    fixes: [],
    excerpt: input.report,
    unknown: true,
  }),

  checkForUpdates: async (): Promise<UpdateCheck> => ({
    current: "0.4.0",
    latest: "0.4.0",
    available: false,
    notes: "",
    pageUrl: null,
    downloadUrl: null,
    publishedAt: null,
    installReady: false,
    installMessage: "You are running the latest preview build.",
  }),

  openUpdatePage: async (_url: string): Promise<void> => {},

  onGameProgress: async (handler: (p: GameProgress) => void): Promise<() => void> => {
    gameProgressListeners.add(handler);
    return () => gameProgressListeners.delete(handler);
  },

  onGameExited: async (handler: (e: GameExit) => void): Promise<() => void> => {
    gameExitListeners.add(handler);
    return () => gameExitListeners.delete(handler);
  },

  onGameServerChanged: async (_handler: (serverAddress: string | null) => void): Promise<() => void> => {
    return () => {};
  },

  resolveServerIdentity: async (address: string): Promise<ServerIdentity | null> =>
    defaultServerResolver.resolve(address),

  discordSetPresence: async (_presence: DiscordPresence): Promise<string> => "notConfigured",
  discordClearPresence: async (): Promise<void> => {},
  discordAvailable: async (): Promise<boolean> => false,

  loadSettings: async (): Promise<SettingsState> => {
    const saved = readJson<Settings>(STORAGE_SETTINGS, DEFAULT_SETTINGS);
    return makeSettingsState(saved);
  },

  saveSettings: async (settings: Settings): Promise<SaveOutcome> => {
    writeJson(STORAGE_SETTINGS, settings);
    return {
      ok: true,
      errors: [],
      state: makeSettingsState(settings),
    };
  },

  resetSettings: async (): Promise<SettingsState> => {
    writeJson(STORAGE_SETTINGS, DEFAULT_SETTINGS);
    return makeSettingsState(DEFAULT_SETTINGS);
  },
};
