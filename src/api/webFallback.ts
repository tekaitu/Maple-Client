import type {
  AppInfo,
  AuthStatus,
  CoreStatus,
  CoreUpdateOutcome,
  DeviceCodeInfo,
  Diagnosis,
  FabricLoaderOption,
  GameExit,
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
  ManagedPerfMod,
  MapleAccountSnapshot,
  MapleBackendBadge,
  MapleClientSessionInfo,
  MapleCosmeticItem,
  MapleShardTransaction,
  MapleSyncedSettings,
  CosmeticsCatalogPayload,
  DmConversation,
  DmMessage,
  DmPolicy,
  FriendRequestsPolicy,
  PresencePolicy,
  PresenceStatus,
  SocialBlockEntry,
  SocialBlockedPlayerResult,
  SocialCancelledRequestResult,
  SocialClientSurface,
  SocialEvent,
  SocialEventsPage,
  SocialFriendEntry,
  SocialFriendRequest,
  SocialFriendRequestMutationResult,
  SocialFriendRequestsList,
  SocialMessagesPage,
  SocialOpenConversationResult,
  SocialPlayerCard,
  SocialPresence,
  SocialPresenceBatch,
  SocialPrivacySettings,
  SocialReadResult,
  SocialRelationship,
  SocialRemovedFriendResult,
  SocialReport,
  SocialReportCategory,
  SocialReportSubmitResult,
  SocialSendMessageResult,
  SocialUnblockedPlayerResult,
  ModHit,
  ModInspection,
  ModInstallReport,
  ModProvider,
  ModSearchResult,
  ModVersion,
  MrpackInspection,
  MrpackInstallResult,
  OptifineEdition,
  OwnedCape,
  PackDetails,
  PackHit,
  PackSearchResult,
  PerfPackResult,
  PerfPackStatus,
  PlayerAppearance,
  PlaytimeStats,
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
  DirectoryValidation,
  InstallerInspection,
  InstallerOptions,
  InstallerProgress,
  InstallerOutcome,
} from "./types";
import { defaultSkinForModel } from "../core/defaultSkins";
import { rankModHitsByQuery } from "../core/mods";
import { parseMrpackArchive } from "../core/mrpackWeb";
import { defaultServerResolver } from "../core/serverRecognition";
import { normalizeUuidHex, validateDmBody, validateServerAddressInput } from "../core/social";

const STORAGE_SETTINGS = "maple.web.settings";
const STORAGE_INSTANCES = "maple.web.instances";
const STORAGE_INSTALLED_GAMES = "maple.web.installedGames";
const STORAGE_MODS = "maple.web.mods";
const STORAGE_PACKS = "maple.web.packs";
const STORAGE_SKINS = "maple.web.skins";
const STORAGE_PROFILES = "maple.web.profiles";
const STORAGE_PERF_PACK = "maple.web.perfPack";
const STORAGE_PLAYTIME_ARCHIVE = "maple.web.playtimeArchive";
const STORAGE_MAPLE_DEMO = "maple.web.mapleAccount";
const STORAGE_SOCIAL_STATE = "maple.web.social";

const APP_VERSION = "0.4.0";
const TARGET_MC = "1.21.11";
const DEFAULT_GAME_DIR = "/maple-client";

const DEFAULT_SETTINGS: Settings = {
  version: 2,
  javaPath: null,
  memoryMb: 4096,
  gameDir: DEFAULT_GAME_DIR,
  windowWidth: 1280,
  windowHeight: 720,
  jvmArgs: "",
  reduceMotion: false,
  msClientId: null,
  performancePackChoice: "unset",
};

const BUILTIN_VERSIONS: VersionEntry[] = [
  { id: "1.21.11", kind: "release", released: "2025-12-09T00:00:00Z", supported: true, javaMajor: 21 },
  { id: "1.21.4", kind: "release", released: "2024-12-03T00:00:00Z", supported: true, javaMajor: 21 },
  { id: "1.21.1", kind: "release", released: "2024-08-08T00:00:00Z", supported: true, javaMajor: 21 },
  { id: "1.20.6", kind: "release", released: "2024-04-29T00:00:00Z", supported: true, javaMajor: 21 },
  { id: "1.20.4", kind: "release", released: "2023-12-07T00:00:00Z", supported: true, javaMajor: 17 },
  { id: "1.20.1", kind: "release", released: "2023-06-12T00:00:00Z", supported: true, javaMajor: 17 },
  { id: "1.19.4", kind: "release", released: "2023-03-14T00:00:00Z", supported: true, javaMajor: 17 },
  { id: "1.18.2", kind: "release", released: "2022-02-28T00:00:00Z", supported: true, javaMajor: 17 },
  { id: "1.17.1", kind: "release", released: "2021-07-06T00:00:00Z", supported: true, javaMajor: 16 },
  { id: "1.16.5", kind: "release", released: "2021-01-15T00:00:00Z", supported: true, javaMajor: 8 },
  { id: "1.12.2", kind: "release", released: "2017-09-18T00:00:00Z", supported: true, javaMajor: 8 },
  { id: "1.8.9", kind: "release", released: "2015-12-09T00:00:00Z", supported: true, javaMajor: 8 },
];

const DEFAULT_INSTANCES: InstanceView[] = [
  {
    id: "fabric-1.21.11",
    minecraft: "1.21.11",
    loader: "fabric",
    loaderVersion: "0.17.0",
    name: "Maple Fabric 1.21.11",
    icon: 0,
    javaPath: null,
    memoryMb: null,
    gameDir: `${DEFAULT_GAME_DIR}/instances/fabric-1.21.11`,
    customGameDir: false,
    jvmArgs: "",
    lastPlayed: 0,
    modCount: 0,
    javaMajor: 21,
    clonedFrom: null,
    optifine: null,
    playTimeMs: 0,
    launchCount: 0,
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

function writeJson(key: string, value: unknown): void {
  try {
    window.localStorage.setItem(key, JSON.stringify(value));
  } catch {
    /* ignore storage quota errors */
  }
}

function gameKey(version: string, loader: string): string {
  return `${version}::${loader || "vanilla"}`;
}

function modScopeKey(version: string, profile?: string | null): string {
  return profile ? `inst:${profile}` : `ver:${version}`;
}

function loadInstalledGames(): Record<string, { loaderVersion: string | null }> {
  return readJson<Record<string, { loaderVersion: string | null }>>(STORAGE_INSTALLED_GAMES, {
    "1.21.11::fabric": { loaderVersion: "0.17.0" },
  });
}

function saveInstalledGames(map: Record<string, { loaderVersion: string | null }>): void {
  writeJson(STORAGE_INSTALLED_GAMES, map);
}

function loadInstances(): InstanceView[] {
  return readJson<InstanceView[]>(STORAGE_INSTANCES, DEFAULT_INSTANCES);
}

function saveInstances(list: InstanceView[]): void {
  writeJson(STORAGE_INSTANCES, list);
}

function loadModsMap(): Record<string, InstalledMod[]> {
  return readJson<Record<string, InstalledMod[]>>(STORAGE_MODS, {});
}

function saveModsMap(map: Record<string, InstalledMod[]>): void {
  writeJson(STORAGE_MODS, map);
}

function loadPacksMap(): Record<string, InstalledPack[]> {
  return readJson<Record<string, InstalledPack[]>>(STORAGE_PACKS, {});
}

function savePacksMap(map: Record<string, InstalledPack[]>): void {
  writeJson(STORAGE_PACKS, map);
}

function syncInstanceModCount(version: string, profile: string | undefined, count: number): void {
  const list = loadInstances();
  let changed = false;
  const next = list.map((inst) => {
    if ((profile && inst.id === profile) || (!profile && inst.minecraft === version && inst.loader === "fabric")) {
      changed = true;
      return { ...inst, modCount: count };
    }
    return inst;
  });
  if (changed) saveInstances(next);
}

const javaProgressListeners = new Set<(p: InstallProgress) => void>();
const gameProgressListeners = new Set<(p: GameProgress) => void>();
const gameExitListeners = new Set<(e: GameExit) => void>();
const gameServerListeners = new Set<(server: string | null) => void>();
const authCodeListeners = new Set<(info: DeviceCodeInfo) => void>();
const installerProgressListeners = new Set<(p: InstallerProgress) => void>();
let installerCancelled = false;

let javaInstallCancelled = false;
let gameInstallCancelled = false;
let runningGame: { running: boolean; log: string; timer: number | null; startedAt: number; instanceId: string | null } = {
  running: false,
  log: "",
  timer: null,
  startedAt: 0,
  instanceId: null,
};

interface PlaytimeArchive {
  totalMs: number;
  sessions: number;
}

function loadPlaytimeArchive(): PlaytimeArchive {
  return readJson<PlaytimeArchive>(STORAGE_PLAYTIME_ARCHIVE, { totalMs: 0, sessions: 0 });
}

function savePlaytimeArchive(archive: PlaytimeArchive): void {
  writeJson(STORAGE_PLAYTIME_ARCHIVE, archive);
}

function recordWebPlaytime(instanceId: string | null, elapsedMs: number): void {
  if (elapsedMs <= 0) return;
  const list = loadInstances();
  if (instanceId && list.some((i) => i.id === instanceId)) {
    saveInstances(
      list.map((i) =>
        i.id === instanceId ? { ...i, playTimeMs: (i.playTimeMs ?? 0) + elapsedMs } : i,
      ),
    );
  } else {
    const archive = loadPlaytimeArchive();
    savePlaytimeArchive({
      totalMs: archive.totalMs + elapsedMs,
      sessions: archive.sessions,
    });
  }
}

function settingsStateOf(settings: Settings, status: SettingsState["status"] = "loaded"): SettingsState {
  const nav = typeof navigator !== "undefined" ? (navigator as Navigator & { deviceMemory?: number }) : null;
  const totalRamMb = nav?.deviceMemory ? Math.max(4096, Math.round(nav.deviceMemory * 1024)) : 16384;
  return {
    settings,
    status,
    message: null,
    filePath: `${DEFAULT_GAME_DIR}/settings.json`,
    totalRamMb,
    minMemoryMb: 1024,
    maxMemoryMb: Math.max(4096, totalRamMb - 2048),
  };
}

function javaRawForMajor(major: number): JavaInstallRaw {
  const ver = major === 8 ? "1.8.0_432" : major === 17 ? "17.0.13" : "21.0.5";
  return {
    path: `maple-runtime://temurin-${major}`,
    source: "Maple Managed Runtime",
    ran: true,
    output: `openjdk version "${ver}" LTS\nMaple Browser Preview Runtime`,
    error: null,
  };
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
  hits: Array<{
    project_id: string;
    slug: string;
    title: string;
    description: string;
    author: string;
    downloads: number;
    icon_url: string | null;
    categories?: string[];
  }>;
  total_hits: number;
}

interface ModrinthVersionResponse {
  id: string;
  name: string;
  version_number: string;
  version_type: string;
  downloads: number;
  date_published: string;
  game_versions?: string[];
  loaders?: string[];
  files: Array<{ filename: string; size: number; primary?: boolean }>;
}

interface ModrinthProjectResponse {
  id: string;
  slug: string;
  title: string;
  description: string;
  body?: string;
  downloads: number;
  icon_url: string | null;
  gallery?: Array<{ url: string }>;
  game_versions?: string[];
  categories?: string[];
}

function modrinthIndex(sort: string | null | undefined, hasQuery: boolean): string {
  if (sort === "newest") return "newest";
  if (sort === "updated") return "updated";
  if (sort === "downloads") return "downloads";
  if (sort === "relevance") return "relevance";
  return hasQuery ? "relevance" : "downloads";
}

async function searchModrinth(
  projectType: "mod" | "resourcepack" | "shader",
  query: string,
  version: string,
  offset: number,
  extraFacets: string[][],
  sort?: string | null,
): Promise<ModSearchResult> {
  const cleanQuery = query.trim();
  const facets: string[][] = [[`project_type:${projectType}`], [`versions:${version}`], ...extraFacets];
  if (projectType === "mod") facets.push(["categories:fabric"]);
  const params = new URLSearchParams({
    query: cleanQuery,
    offset: String(offset),
    limit: "20",
    index: modrinthIndex(sort, cleanQuery.length > 0),
    facets: JSON.stringify(facets),
  });
  const data = await fetchJsonWithTimeout<ModrinthSearchResponse>(`https://api.modrinth.com/v2/search?${params}`);
  const typePath = projectType === "resourcepack" ? "resourcepack" : projectType;
  const rawHits: ModHit[] = data.hits.map((h) => ({
    provider: "modrinth",
    id: h.project_id,
    title: h.title,
    description: h.description,
    author: h.author,
    downloads: h.downloads,
    iconUrl: h.icon_url ?? null,
    pageUrl: `https://modrinth.com/${typePath}/${h.slug}`,
  }));
  const hits =
    cleanQuery.length > 0 && (!sort || sort === "relevance")
      ? rankModHitsByQuery(rawHits, cleanQuery)
      : rawHits;
  return { hits, total: data.total_hits };
}

function requiredJavaMajor(version: string): number {
  const parts = version.split(".");
  const minor = Number(parts[1] ?? 0);
  const patch = Number(parts[2] ?? 0);
  if (minor >= 21 || (minor === 20 && patch >= 5)) return 21;
  if (minor >= 17) return 17;
  return 8;
}

export const webFallback = {
  getAppInfo: async (): Promise<AppInfo> => ({
    name: "Maple Client",
    version: APP_VERSION,
    target_minecraft: TARGET_MC,
    launcher_ready: true,
  }),

  getSystemInfo: async (): Promise<SystemInfo> => {
    const nav = typeof navigator !== "undefined" ? (navigator as Navigator & { deviceMemory?: number }) : null;
    const totalRamMb = nav?.deviceMemory ? Math.max(4096, Math.round(nav.deviceMemory * 1024)) : 8192;
    const ua = nav?.userAgent ?? "";
    const osName = ua.includes("Win")
      ? "Windows"
      : ua.includes("Mac")
        ? "macOS"
        : ua.includes("Linux")
          ? "Linux"
          : "Web Browser";
    return {
      osName,
      osVersion: "Web Preview",
      osLongVersion: `${osName} (Web Preview)`,
      kernelVersion: null,
      arch: "Browser",
      cpuBrand: "Web Browser Runtime",
      cpuLogicalCores: nav?.hardwareConcurrency ?? 4,
      cpuPhysicalCores: null,
      totalRamMb,
      availableRamMb: Math.round(totalRamMb * 0.6),
    };
  },

  detectJava: async (configuredPath: string | null): Promise<JavaDetectionRaw> => {
    const installs: JavaInstallRaw[] = [javaRawForMajor(21), javaRawForMajor(17), javaRawForMajor(8)];
    if (configuredPath && !installs.some((j) => j.path === configuredPath)) {
      installs.unshift({
        path: configuredPath,
        source: "Settings",
        ran: true,
        output: javaRawForMajor(21).output,
        error: null,
      });
    }
    return {
      installs,
      candidatesChecked: installs.length,
      notes: [
        "Browser preview mode: local JVM scanning is available in the desktop app.",
      ],
    };
  },

  inspectJava: async (path: string): Promise<JavaInstallRaw> => {
    const major = path.includes("17") ? 17 : path.includes("8") ? 8 : 21;
    return { ...javaRawForMajor(major), path, source: "Manual path" };
  },

  installJava: async (major = 21): Promise<InstallResult> => {
    javaInstallCancelled = false;
    const total = 44_000_000;
    const steps: InstallProgress[] = [
      { stage: "checking", downloaded: 0, total: null, message: `Checking Temurin ${major}…` },
      { stage: "downloading", downloaded: total * 0.35, total, message: `Downloading Java ${major}` },
      { stage: "downloading", downloaded: total * 0.8, total, message: `Downloading Java ${major}` },
      { stage: "extracting", downloaded: total, total, message: `Extracting Java ${major}` },
      { stage: "done", downloaded: total, total, message: `Java ${major} ready` },
    ];
    for (const step of steps) {
      if (javaInstallCancelled) {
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
      javaProgressListeners.forEach((cb) => cb(step));
      await new Promise((r) => setTimeout(r, 140));
    }
    const raw = javaRawForMajor(major);
    const current = readJson<Settings>(STORAGE_SETTINGS, DEFAULT_SETTINGS);
    const updated = { ...current, javaPath: raw.path };
    writeJson(STORAGE_SETTINGS, updated);
    return {
      status: "installed",
      message: null,
      javaPath: raw.path,
      version: major === 8 ? "1.8.0_432" : major === 17 ? "17.0.13" : "21.0.5",
      source: "Maple Client runtime",
      configured: true,
      settings: settingsStateOf(updated),
    };
  },

  cancelJavaInstall: async (): Promise<boolean> => {
    javaInstallCancelled = true;
    return true;
  },

  onJavaInstallProgress: async (handler: (p: InstallProgress) => void): Promise<() => void> => {
    javaProgressListeners.add(handler);
    return () => {
      javaProgressListeners.delete(handler);
    };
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
    message: "Microsoft sign-in requires the Maple Client desktop app. Use Offline name (Continue as guest) in the browser preview.",
    accounts: [],
    activeId: null,
  }),

  authSignInWindow: async (): Promise<AuthStatus> => ({
    state: "failed",
    configured: true,
    savedLogin: false,
    profile: null,
    message: "Microsoft sign-in requires the Maple Client desktop app. Use Offline name (Continue as guest) in the browser preview.",
    accounts: [],
    activeId: null,
  }),

  authCancel: async (): Promise<boolean> => true,

  authSwitch: async (_id: string): Promise<AuthStatus> => ({
    state: "signedOut",
    configured: true,
    savedLogin: false,
    profile: null,
    message: null,
    accounts: [],
    activeId: null,
  }),

  authSignOut: async (): Promise<AuthStatus> => ({
    state: "signedOut",
    configured: true,
    savedLogin: false,
    profile: null,
    message: null,
    accounts: [],
    activeId: null,
  }),

  openMicrosoftLink: async (_url: string): Promise<void> => {},

  onAuthDeviceCode: async (handler: (info: DeviceCodeInfo) => void): Promise<() => void> => {
    authCodeListeners.add(handler);
    return () => {
      authCodeListeners.delete(handler);
    };
  },

  listInstances: async (): Promise<InstanceSummary[]> =>
    loadInstances().map((inst) => ({
      minecraft: inst.minecraft,
      loader: inst.loader === "fabric" ? inst.loaderVersion : null,
      modCount: inst.modCount,
    })),

  listInstanceViews: async (): Promise<InstanceView[]> => loadInstances(),

  instanceContents: async (id: string): Promise<InstanceContents> => {
    const mods = loadModsMap()[`inst:${id}`]?.length ?? 0;
    const packs = loadPacksMap()[`inst:${id}`]?.length ?? 0;
    return { worlds: 0, screenshots: 0, mods, resourcePacks: packs };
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
    const list = loadInstances();
    const existing = list.find((i) => i.id === config.id);
    const view: InstanceView = {
      id: config.id || `${config.loader}-${config.minecraft}-${Date.now().toString(36)}`,
      minecraft: config.minecraft,
      loader: config.loader,
      loaderVersion: config.loader === "fabric" ? (config.loaderVersion ?? "0.17.0") : null,
      name: config.name.trim() || `${config.loader === "fabric" ? "Fabric" : "Vanilla"} ${config.minecraft}`,
      icon: config.icon,
      javaPath: config.javaPath,
      memoryMb: config.memoryMb,
      gameDir: config.gameDir ?? `${DEFAULT_GAME_DIR}/instances/${config.id}`,
      customGameDir: Boolean(config.gameDir),
      jvmArgs: config.jvmArgs,
      lastPlayed: config.lastPlayed,
      modCount: existing?.modCount ?? 0,
      javaMajor: requiredJavaMajor(config.minecraft),
      clonedFrom: config.clonedFrom,
      optifine: existing?.optifine ?? null,
      playTimeMs: existing?.playTimeMs ?? 0,
      launchCount: existing?.launchCount ?? 0,
    };
    const next = existing ? list.map((i) => (i.id === view.id ? view : i)) : [...list, view];
    saveInstances(next);
    const installed = loadInstalledGames();
    installed[gameKey(view.minecraft, view.loader)] = { loaderVersion: view.loaderVersion };
    saveInstalledGames(installed);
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
    const list = loadInstances();
    const target = list.find((i) => i.id === id);
    if (!target) throw new Error("Instance not found.");
    const picked = fileName || `OptiFine_${target.minecraft}_HD_U_M5.jar`;
    const edition = picked.replace(/\.jar$/i, "").replace(/^OptiFine_/i, "");
    const updated = { ...target, optifine: edition || picked };
    saveInstances(list.map((i) => (i.id === id ? updated : i)));
    return updated;
  },

  installOptifine: async (id: string, fileName: string, _dataBase64: string): Promise<InstanceView> => {
    const list = loadInstances();
    const target = list.find((i) => i.id === id);
    if (!target) throw new Error("Instance not found.");
    const edition = fileName.replace(/\.jar$/i, "").replace(/^OptiFine_/i, "");
    const updated = { ...target, optifine: edition || fileName };
    saveInstances(list.map((i) => (i.id === id ? updated : i)));
    return updated;
  },

  removeOptifine: async (id: string): Promise<InstanceView> => {
    const list = loadInstances();
    const target = list.find((i) => i.id === id);
    if (!target) throw new Error("Instance not found.");
    const updated = { ...target, optifine: null };
    saveInstances(list.map((i) => (i.id === id ? updated : i)));
    return updated;
  },

  cloneInstance: async (id: string, name: string, _copyData: boolean): Promise<InstanceView> => {
    const list = loadInstances();
    const source = list.find((i) => i.id === id);
    if (!source) throw new Error("Instance not found.");
    const newId = `${source.id}-copy-${Date.now().toString(36)}`;
    const clone: InstanceView = {
      ...source,
      id: newId,
      name: name.trim() || `${source.name} (copy)`,
      gameDir: `${DEFAULT_GAME_DIR}/instances/${newId}`,
      clonedFrom: source.id,
      lastPlayed: 0,
      playTimeMs: 0,
      launchCount: 0,
    };
    saveInstances([...list, clone]);
    return clone;
  },

  deleteInstance: async (id: string, _deleteFiles: boolean): Promise<void> => {
    const list = loadInstances();
    const target = list.find((i) => i.id === id);
    if (target && ((target.playTimeMs ?? 0) > 0 || (target.launchCount ?? 0) > 0)) {
      const archive = loadPlaytimeArchive();
      savePlaytimeArchive({
        totalMs: archive.totalMs + (target.playTimeMs ?? 0),
        sessions: archive.sessions + (target.launchCount ?? 0),
      });
    }
    saveInstances(list.filter((i) => i.id !== id));
  },

  getPlaytimeStats: async (): Promise<PlaytimeStats> => {
    const instances = loadInstances();
    const archive = loadPlaytimeArchive();
    let totalMs = archive.totalMs;
    let totalSessions = archive.sessions;
    let playedInstances = 0;
    for (const inst of instances) {
      const ms = inst.playTimeMs ?? 0;
      const sessions = inst.launchCount ?? 0;
      totalMs += ms;
      totalSessions += sessions;
      if (ms > 0 || sessions > 0 || inst.lastPlayed > 0) playedInstances += 1;
    }
    return {
      totalMs,
      totalSessions,
      activeInstances: instances.length,
      playedInstances,
      archivedMs: archive.totalMs,
    };
  },

  repairInstance: async (id: string): Promise<GameInstallResult> => {
    const inst = loadInstances().find((i) => i.id === id);
    return { status: "installed", message: null, loader: inst?.loaderVersion ?? null };
  },

  switchFabricLoader: async (id: string, loaderVersion: string): Promise<GameInstallResult> => {
    const list = loadInstances();
    saveInstances(list.map((i) => (i.id === id ? { ...i, loader: "fabric", loaderVersion } : i)));
    return { status: "installed", message: null, loader: loaderVersion };
  },

  fabricLoaderVersions: async (version: string): Promise<FabricLoaderOption[]> => {
    try {
      const data = await fetchJsonWithTimeout<Array<{ loader: { version: string; stable: boolean } }>>(
        `https://meta.fabricmc.net/v2/versions/loader/${encodeURIComponent(version)}`,
      );
      return data.slice(0, 12).map((d) => ({
        version: d.loader.version,
        stable: d.loader.stable,
        minecraft: version,
      }));
    } catch {
      return [
        { version: "0.17.0", stable: true, minecraft: version },
        { version: "0.16.10", stable: true, minecraft: version },
        { version: "0.16.9", stable: true, minecraft: version },
      ];
    }
  },

  gameStatus: async (version: string, loader: string): Promise<GameStatus> => {
    const installed = loadInstalledGames();
    const entry = installed[gameKey(version, loader)];
    return {
      installed: Boolean(entry),
      minecraft: version,
      loader: entry?.loaderVersion ?? null,
      gameDir: DEFAULT_GAME_DIR,
      running: runningGame.running,
    };
  },

  listGameVersions: async (): Promise<string[]> => BUILTIN_VERSIONS.map((v) => v.id),

  listVersionCatalog: async (): Promise<VersionEntry[]> => {
    try {
      const manifest = await fetchJsonWithTimeout<{
        versions: Array<{ id: string; type: string; releaseTime: string }>;
      }>("https://piston-meta.mojang.com/mc/game/version_manifest_v2.json");
      const entries: VersionEntry[] = manifest.versions.slice(0, 120).map((v) => ({
        id: v.id,
        kind: v.type,
        released: v.releaseTime,
        supported: v.type === "release",
        javaMajor: requiredJavaMajor(v.id),
      }));
      if (entries.length > 0) return entries;
    } catch {
      /* fall back to built-in catalog when CORS or network blocks Mojang manifest */
    }
    return BUILTIN_VERSIONS;
  },

  installGame: async (version: string, loader: string, loaderVersion: string | null = null): Promise<GameInstallResult> => {
    gameInstallCancelled = false;
    const resolvedLoader = loader === "fabric" ? (loaderVersion ?? "0.17.0") : null;
    const stages: GameProgress[] = [
      { stage: "metadata", done: 0, total: 100, message: `Reading Minecraft ${version} manifest…` },
      { stage: "downloading", done: 35, total: 100, bytesDone: 14_000_000, bytesTotal: 40_000_000, message: `Downloading Minecraft ${version}` },
      { stage: "downloading", done: 85, total: 100, bytesDone: 34_000_000, bytesTotal: 40_000_000, message: loader === "fabric" ? `Setting up Fabric ${resolvedLoader}` : "Verifying assets" },
      { stage: "finishing", done: 100, total: 100, message: "Finishing setup…" },
    ];
    for (const s of stages) {
      if (gameInstallCancelled) return { status: "cancelled", message: null, loader: null };
      gameProgressListeners.forEach((cb) => cb(s));
      await new Promise((r) => setTimeout(r, 150));
    }
    const installed = loadInstalledGames();
    installed[gameKey(version, loader)] = { loaderVersion: resolvedLoader };
    saveInstalledGames(installed);

    const instances = loadInstances();
    if (!instances.some((i) => i.minecraft === version && i.loader === (loader === "fabric" ? "fabric" : "vanilla"))) {
      const id = `${loader}-${version}`;
      instances.push({
        id,
        minecraft: version,
        loader: loader === "fabric" ? "fabric" : "vanilla",
        loaderVersion: resolvedLoader,
        name: `${loader === "fabric" ? "Fabric" : "Vanilla"} ${version}`,
        icon: 0,
        javaPath: null,
        memoryMb: null,
        gameDir: `${DEFAULT_GAME_DIR}/instances/${id}`,
        customGameDir: false,
        jvmArgs: "",
        lastPlayed: 0,
        modCount: 0,
        javaMajor: requiredJavaMajor(version),
        clonedFrom: null,
        optifine: null,
      });
      saveInstances(instances);
    }
    return { status: "installed", message: null, loader: resolvedLoader };
  },

  cancelGameInstall: async (): Promise<boolean> => {
    gameInstallCancelled = true;
    return true;
  },

  launchGame: async (
    _javaPath: string,
    mode: "offline" | "microsoft",
    username: string | null,
    version: string,
    loader: string,
    _profile?: string,
    instanceId?: string,
    server?: string,
  ): Promise<LaunchResult> => {
    const who = mode === "offline" ? username || "Player" : "Microsoft Player";
    const lines = [
      `[Maple Client] Preparing Minecraft ${version} (${loader})`,
      `[Maple Client] Player: ${who} (${mode})`,
      server ? `[Maple Client] Quick play server: ${server}` : `[Maple Client] Launch target: Main Menu`,
      `[Maple Client] Browser preview mode active — local JVM execution requires the Maple Client desktop app.`,
      `[Maple Client] Simulated session running. Press "Stop Minecraft" to end the preview session.`,
    ];
    runningGame = {
      running: true,
      log: lines.join("\n") + "\n",
      timer: null,
      startedAt: Date.now(),
      instanceId: instanceId ?? null,
    };
    if (instanceId) {
      saveInstances(
        loadInstances().map((i) =>
          i.id === instanceId
            ? { ...i, lastPlayed: Date.now(), launchCount: (i.launchCount ?? 0) + 1 }
            : i,
        ),
      );
    }
    if (server?.trim()) {
      gameServerListeners.forEach((cb) => cb(server.trim()));
    }
    return { started: true, message: null, logPath: `${DEFAULT_GAME_DIR}/logs/latest.log` };
  },

  stopGame: async (): Promise<boolean> => {
    const elapsedMs = runningGame.startedAt > 0 ? Math.max(1000, Date.now() - runningGame.startedAt) : 0;
    const playedId = runningGame.instanceId;
    runningGame.running = false;
    runningGame.startedAt = 0;
    runningGame.instanceId = null;
    recordWebPlaytime(playedId, elapsedMs);
    runningGame.log += "[Maple Client] Session stopped.\n";
    gameServerListeners.forEach((cb) => cb(null));
    gameExitListeners.forEach((cb) =>
      cb({
        code: 0,
        logPath: `${DEFAULT_GAME_DIR}/logs/latest.log`,
        stopped: true,
        crash: null,
      }),
    );
    return true;
  },

  readGameLog: async (offset: number): Promise<GameLogChunk> => {
    const text = runningGame.log.slice(offset);
    return { text, offset: runningGame.log.length };
  },

  openGameFolder: async (_kind: string): Promise<void> => {},
  openInstanceFolder: async (_id: string): Promise<void> => {},

  diagnoseCrash: async (): Promise<Diagnosis> => ({
    cause: "No crash detected in browser preview.",
    confidence: "low",
    evidence: [],
    fixes: [],
    excerpt: null,
    unknown: true,
  }),

  checkForUpdates: async (): Promise<UpdateCheck> => ({
    current: APP_VERSION,
    latest: APP_VERSION,
    available: false,
    notes: "",
    pageUrl: null,
    downloadUrl: null,
    publishedAt: null,
    installReady: false,
    installMessage: "You are on the newest version.",
  }),

  openUpdatePage: async (_url: string): Promise<void> => {},

  onGameProgress: async (handler: (p: GameProgress) => void): Promise<() => void> => {
    gameProgressListeners.add(handler);
    return () => {
      gameProgressListeners.delete(handler);
    };
  },

  onGameExited: async (handler: (e: GameExit) => void): Promise<() => void> => {
    gameExitListeners.add(handler);
    return () => {
      gameExitListeners.delete(handler);
    };
  },

  onGameServerChanged: async (handler: (server: string | null) => void): Promise<() => void> => {
    gameServerListeners.add(handler);
    return () => {
      gameServerListeners.delete(handler);
    };
  },

  serverStatus: async (address: string): Promise<ServerStatus> => {
    const identity = await defaultServerResolver.resolve(address).catch(() => null);
    if (identity && (identity.online || identity.motd || identity.faviconDataUrl || identity.iconUrl)) {
      return {
        address,
        online: identity.online,
        latencyMs: null,
        version: identity.version,
        playersOnline: identity.playersOnline,
        playersMax: identity.playersMax,
        motd: identity.motd,
        motdFormatted: identity.motdFormatted ?? identity.motd,
        icon: identity.faviconDataUrl ?? identity.iconUrl,
        error: identity.online ? null : "The server did not answer.",
      };
    }
    return {
      address,
      online: false,
      latencyMs: null,
      version: null,
      playersOnline: null,
      playersMax: null,
      motd: null,
      icon: null,
      error: "The server did not answer.",
    };
  },

  listProfiles: async (): Promise<Profile[]> => readJson<Profile[]>(STORAGE_PROFILES, []),

  createProfile: async (name: string, version: string, loader: string): Promise<Profile> => {
    const list = readJson<Profile[]>(STORAGE_PROFILES, []);
    const created: Profile = {
      id: `profile-${Date.now().toString(36)}`,
      name,
      minecraft: version,
      fabric: loader === "fabric",
      color: list.length % 6,
    };
    writeJson(STORAGE_PROFILES, [...list, created]);
    return created;
  },

  deleteProfile: async (id: string): Promise<void> => {
    const list = readJson<Profile[]>(STORAGE_PROFILES, []);
    writeJson(
      STORAGE_PROFILES,
      list.filter((p) => p.id !== id),
    );
  },

  openCommunity: async (): Promise<void> => {},
  openGithub: async (): Promise<void> => {},
  openWebsite: async (): Promise<void> => {},

  listSkins: async (): Promise<SkinEntry[]> => readJson<SkinEntry[]>(STORAGE_SKINS, []),

  addSkinFile: async (name: string, model: SkinModel, dataBase64: string): Promise<SkinEntry> => {
    const list = readJson<SkinEntry[]>(STORAGE_SKINS, []);
    const entry: SkinEntry = {
      id: `skin-${Date.now().toString(36)}`,
      name,
      model,
      source: "file",
      dataUrl: `data:image/png;base64,${dataBase64}`,
    };
    writeJson(STORAGE_SKINS, [entry, ...list]);
    return entry;
  },

  addSkinPlayer: async (player: string): Promise<SkinEntry> => {
    const list = readJson<SkinEntry[]>(STORAGE_SKINS, []);
    const entry: SkinEntry = {
      id: `skin-${Date.now().toString(36)}`,
      name: player,
      model: "classic",
      source: `player:${player}`,
      dataUrl: defaultSkinForModel("classic").texture,
    };
    writeJson(STORAGE_SKINS, [entry, ...list]);
    return entry;
  },

  addSkinUrl: async (url: string, name: string, model: SkinModel): Promise<SkinEntry> => {
    const list = readJson<SkinEntry[]>(STORAGE_SKINS, []);
    const entry: SkinEntry = {
      id: `skin-${Date.now().toString(36)}`,
      name,
      model,
      source: "url",
      dataUrl: url.startsWith("data:") ? url : defaultSkinForModel(model).texture,
    };
    writeJson(STORAGE_SKINS, [entry, ...list]);
    return entry;
  },

  setSkinModel: async (id: string, model: SkinModel): Promise<SkinEntry> => {
    const list = readJson<SkinEntry[]>(STORAGE_SKINS, []);
    let updated: SkinEntry | null = null;
    const next = list.map((s) => {
      if (s.id === id) {
        updated = { ...s, model };
        return updated;
      }
      return s;
    });
    if (!updated) throw new Error("Skin not found.");
    writeJson(STORAGE_SKINS, next);
    return updated;
  },

  removeSkin: async (id: string): Promise<void> => {
    const list = readJson<SkinEntry[]>(STORAGE_SKINS, []);
    writeJson(
      STORAGE_SKINS,
      list.filter((s) => s.id !== id),
    );
  },

  applySkin: async (_id: string): Promise<void> => {},
  playerSkin: async (_player: string): Promise<string | null> => null,

  playerAppearance: async (player: string): Promise<PlayerAppearance> => ({
    id: player,
    name: player,
    model: "classic",
    skin: defaultSkinForModel("classic").texture,
    cape: null,
  }),

  accountCapes: async (): Promise<OwnedCape[]> => [],
  quitApp: async (): Promise<void> => {},
  curseforgeAvailable: async (): Promise<boolean> => false,

  searchMods: async (
    provider: ModProvider,
    query: string,
    version: string,
    offset: number,
    category?: string,
    sort?: string,
  ): Promise<ModSearchResult> => {
    if (provider === "curseforge") return { hits: [], total: 0 };
    const extra = category ? [[`categories:${category}`]] : [];
    return searchModrinth("mod", query, version, offset, extra, sort);
  },

  installMod: async (
    _provider: ModProvider,
    id: string,
    version: string,
    profile?: string,
  ): Promise<ModInstallReport> => {
    const key = modScopeKey(version, profile);
    const map = loadModsMap();
    const current = map[key] ?? [];

    let title = id;
    let description: string | null = null;
    let icon: string | null = null;
    let resolvedVersion = version;
    let fileName = `${id}-${version}.jar`;
    let fileSize = 128_000;

    try {
      const params = new URLSearchParams({
        game_versions: JSON.stringify([version]),
        loaders: `["fabric"]`,
      });
      const [project, vers] = await Promise.all([
        fetchJsonWithTimeout<ModrinthProjectResponse>(
          `https://api.modrinth.com/v2/project/${encodeURIComponent(id)}`,
        ),
        fetchJsonWithTimeout<ModrinthVersionResponse[]>(
          `https://api.modrinth.com/v2/project/${encodeURIComponent(id)}/version?${params}`,
        ).catch(() => [] as ModrinthVersionResponse[]),
      ]);
      title = project.title || title;
      description = project.description || null;
      icon = project.icon_url ?? null;
      const latest = vers.find((v) => v.version_type === "release") ?? vers[0];
      if (latest) {
        resolvedVersion = latest.version_number || latest.name || resolvedVersion;
        const primary = latest.files.find((f) => f.primary) ?? latest.files[0];
        if (primary) {
          fileName = primary.filename || fileName;
          fileSize = primary.size || fileSize;
        }
      }
    } catch {
      /* fallback when Modrinth API is offline or unreachable */
    }

    if (current.some((m) => m.id === id || m.fileName === fileName)) {
      return { installed: [], present: [fileName] };
    }
    const next: InstalledMod[] = [
      ...current,
      {
        fileName,
        size: fileSize,
        enabled: true,
        id,
        name: title,
        version: resolvedVersion,
        description,
        icon,
      },
    ];
    map[key] = next;
    saveModsMap(map);
    syncInstanceModCount(version, profile, next.length);
    return { installed: [fileName], present: [] };
  },

  listMods: async (version: string, profile?: string): Promise<InstalledMod[]> => {
    const map = loadModsMap();
    return map[modScopeKey(version, profile)] ?? [];
  },

  modVersions: async (
    project: string,
    version: string,
    kind: "mod" | "shader" = "mod",
  ): Promise<ModVersion[]> => {
    const loaders = kind === "mod" ? `["fabric"]` : `["iris","optifine","minecraft"]`;
    const params = new URLSearchParams({
      game_versions: JSON.stringify([version]),
      loaders,
    });
    const list = await fetchJsonWithTimeout<ModrinthVersionResponse[]>(
      `https://api.modrinth.com/v2/project/${encodeURIComponent(project)}/version?${params}`,
    );
    return list.map((v) => ({
      id: v.id,
      name: v.version_number || v.name,
      versionType: v.version_type,
      downloads: v.downloads,
      published: v.date_published,
      gameVersions: v.game_versions ?? [],
      loaders: v.loaders ?? [],
    }));
  },

  allModVersions: async (project: string): Promise<ModVersion[]> => {
    const list = await fetchJsonWithTimeout<ModrinthVersionResponse[]>(
      `https://api.modrinth.com/v2/project/${encodeURIComponent(project)}/version`,
    );
    return list.map((v) => ({
      id: v.id,
      name: v.version_number || v.name,
      versionType: v.version_type,
      downloads: v.downloads,
      published: v.date_published,
      gameVersions: v.game_versions ?? [],
      loaders: v.loaders ?? [],
    }));
  },

  installModVersion: async (
    id: string,
    versionId: string,
    version: string,
    profile?: string,
    replace: string[] = [],
  ): Promise<ModInstallReport> => {
    const key = modScopeKey(version, profile);
    const map = loadModsMap();
    const existingList = map[key] ?? [];
    const oldEntry = existingList.find((m) => replace.includes(m.fileName));
    const filtered = existingList.filter((m) => !replace.includes(m.fileName));

    let title = oldEntry?.name ?? id;
    let description = oldEntry?.description ?? null;
    let icon = oldEntry?.icon ?? null;
    let resolvedVersion = versionId;
    let fileName = `${id}-${versionId}.jar`;
    let fileSize = oldEntry?.size ?? 128_000;

    try {
      const [project, modVer] = await Promise.all([
        oldEntry?.name && oldEntry?.icon
          ? Promise.resolve(null)
          : fetchJsonWithTimeout<ModrinthProjectResponse>(
              `https://api.modrinth.com/v2/project/${encodeURIComponent(id)}`,
            ).catch(() => null),
        fetchJsonWithTimeout<ModrinthVersionResponse>(
          `https://api.modrinth.com/v2/version/${encodeURIComponent(versionId)}`,
        ),
      ]);
      if (project) {
        title = project.title || title;
        description = project.description || description;
        icon = project.icon_url ?? icon;
      }
      resolvedVersion = modVer.version_number || modVer.name || resolvedVersion;
      const primary = modVer.files.find((f) => f.primary) ?? modVer.files[0];
      if (primary) {
        fileName = primary.filename || fileName;
        fileSize = primary.size || fileSize;
      }
    } catch {
      /* fallback when Modrinth API is offline or unreachable */
    }

    const next: InstalledMod[] = [
      ...filtered,
      {
        fileName,
        size: fileSize,
        enabled: true,
        id,
        name: title,
        version: resolvedVersion,
        description,
        icon,
      },
    ];
    map[key] = next;
    saveModsMap(map);
    syncInstanceModCount(version, profile, next.length);
    return { installed: [fileName], present: [], removed: replace };
  },

  searchShaders: async (
    query: string,
    version: string,
    offset: number,
    sort?: string,
  ): Promise<ModSearchResult> => searchModrinth("shader", query, version, offset, [], sort),

  installShader: async (id: string, version: string, _profile?: string): Promise<string> =>
    `${id}-${version}.zip`,

  setModEnabled: async (
    version: string,
    fileName: string,
    enabled: boolean,
    profile?: string,
  ): Promise<string> => {
    if (fileName.toLowerCase().startsWith("maple-core")) {
      throw new Error("Maple Core is a built-in component and is always enabled.");
    }
    const key = modScopeKey(version, profile);
    const map = loadModsMap();
    const next = (map[key] ?? []).map((m) => (m.fileName === fileName ? { ...m, enabled } : m));
    map[key] = next;
    saveModsMap(map);
    return fileName;
  },

  removeMod: async (version: string, fileName: string, profile?: string): Promise<void> => {
    if (fileName.toLowerCase().startsWith("maple-core")) {
      throw new Error("Maple Core is a built-in component and cannot be removed.");
    }
    const key = modScopeKey(version, profile);
    const map = loadModsMap();
    const next = (map[key] ?? []).filter((m) => m.fileName !== fileName);
    map[key] = next;
    saveModsMap(map);
    syncInstanceModCount(version, profile, next.length);
  },

  inspectModFile: async (
    fileName: string,
    dataBase64: string,
    version: string,
  ): Promise<ModInspection> => ({
    fileName,
    size: Math.round((dataBase64.length * 3) / 4),
    installable: fileName.toLowerCase().endsWith(".jar"),
    modId: fileName.replace(/\.jar$/i, "").toLowerCase(),
    name: fileName.replace(/\.jar$/i, ""),
    version: "1.0.0",
    description: "Uploaded mod archive",
    authors: [],
    icon: null,
    minecraft: version,
    fabricLoader: ">=0.16.0",
    java: "21",
    dependencies: [],
    duplicateOf: null,
    sameFile: false,
    problems: fileName.toLowerCase().endsWith(".jar")
      ? []
      : [{ severity: "error", message: "Choose a .jar mod file." }],
  }),

  installUploadedMod: async (
    fileName: string,
    dataBase64: string,
    version: string,
    profile: string | undefined,
    overwrite: boolean,
  ): Promise<UploadOutcome> => {
    const key = modScopeKey(version, profile);
    const map = loadModsMap();
    const list = map[key] ?? [];
    if (!overwrite && list.some((m) => m.fileName === fileName)) {
      return { fileName, status: "conflict", message: "A file with that name is already installed." };
    }
    const next = [
      ...list.filter((m) => m.fileName !== fileName),
      {
        fileName,
        size: Math.round((dataBase64.length * 3) / 4),
        enabled: true,
        id: fileName.replace(/\.jar$/i, "").toLowerCase(),
        name: fileName.replace(/\.jar$/i, ""),
        version: "local",
      },
    ];
    map[key] = next;
    saveModsMap(map);
    syncInstanceModCount(version, profile, next.length);
    return { fileName, status: "installed", message: null };
  },

  inspectMrpack: async (fileName: string, dataBase64: string): Promise<MrpackInspection> => {
    const parsed = await parseMrpackArchive(fileName, dataBase64);
    return parsed.inspection;
  },

  installMrpack: async (
    fileName: string,
    dataBase64: string,
    name?: string | null,
    icon?: number | null,
  ): Promise<MrpackInstallResult> => {
    const parsed = await parseMrpackArchive(fileName, dataBase64);
    const info = parsed.inspection;
    if (!info.installable || !info.minecraft) {
      const err = info.problems.find((p) => p.severity === "error")?.message ?? "That .mrpack cannot be installed.";
      throw new Error(err);
    }
    const loader = info.loader === "vanilla" ? "vanilla" : "fabric";
    const baseName = (name?.trim() || info.name || fileName.replace(/\.mrpack$/i, "") || "Modpack").slice(0, 40);
    const slug = baseName
      .toLowerCase()
      .replace(/[^a-z0-9]+/g, "-")
      .replace(/^-+|-+$/g, "")
      .slice(0, 20);
    const id = `i-${slug || "modpack"}-${Date.now().toString(36)}`;
    const modEntries: InstalledMod[] = parsed.files
      .filter((f) => f.path.startsWith("mods/") && f.fileName.toLowerCase().endsWith(".jar"))
      .map((f) => ({
        fileName: f.fileName,
        size: f.fileSize || 64_000,
        enabled: true,
        id: f.fileName.replace(/\.jar$/i, "").toLowerCase(),
        name: f.fileName.replace(/\.jar$/i, ""),
        version: info.versionId ?? "pack",
      }));

    const created: InstanceView = {
      id,
      minecraft: info.minecraft,
      loader,
      loaderVersion: loader === "fabric" ? info.loaderVersion : null,
      name: baseName,
      icon: typeof icon === "number" ? Math.abs(icon) % 8 : 0,
      javaPath: null,
      memoryMb: null,
      gameDir: `${DEFAULT_GAME_DIR}/instances/${id}`,
      customGameDir: false,
      jvmArgs: "",
      lastPlayed: 0,
      modCount: modEntries.length,
      javaMajor: requiredJavaMajor(info.minecraft),
      clonedFrom: null,
      optifine: null,
      playTimeMs: 0,
      launchCount: 0,
    };

    const existing = loadInstances();
    saveInstances([created, ...existing]);
    const installedGames = loadInstalledGames();
    installedGames[gameKey(info.minecraft, loader)] = { loaderVersion: created.loaderVersion };
    saveInstalledGames(installedGames);

    const modsMap = loadModsMap();
    modsMap[modScopeKey(info.minecraft, id)] = modEntries;
    saveModsMap(modsMap);

    return {
      instance: created,
      installedFiles: parsed.files.length,
      overrideFiles: info.overrideCount,
    };
  },

  searchResourcePacks: async (
    provider: ModProvider,
    query: string,
    version: string,
    offset: number,
    resolution?: string,
    sort?: string,
  ): Promise<PackSearchResult> => {
    if (provider === "curseforge") return { hits: [], total: 0 };
    const extra = resolution ? [[`categories:${resolution}`]] : [];
    const res = await searchModrinth("resourcepack", query, version, offset, extra, sort);
    const hits: PackHit[] = res.hits.map((h) => ({ ...h, resolution: resolution || null }));
    return { hits, total: res.total };
  },

  resourcePackDetails: async (
    _provider: ModProvider,
    id: string,
    version: string,
  ): Promise<PackDetails> => {
    const project = await fetchJsonWithTimeout<ModrinthProjectResponse>(
      `https://api.modrinth.com/v2/project/${encodeURIComponent(id)}`,
    );
    const versions = await fetchJsonWithTimeout<ModrinthVersionResponse[]>(
      `https://api.modrinth.com/v2/project/${encodeURIComponent(id)}/version?game_versions=${encodeURIComponent(JSON.stringify([version]))}`,
    ).catch(() => [] as ModrinthVersionResponse[]);
    const file = versions[0]?.files.find((f) => f.primary) ?? versions[0]?.files[0] ?? null;
    return {
      provider: "modrinth",
      id: project.id,
      title: project.title,
      description: project.description,
      longDescription: project.body ?? null,
      author: "",
      downloads: project.downloads,
      iconUrl: project.icon_url ?? null,
      pageUrl: `https://modrinth.com/resourcepack/${project.slug}`,
      gallery: (project.gallery ?? []).map((g) => g.url),
      versions: project.game_versions ?? [],
      resolution: project.categories?.find((c) => /^\d+x$/.test(c)) ?? null,
      fileName: file?.filename ?? `${project.slug}.zip`,
      fileSize: file?.size ?? null,
    };
  },

  installResourcePack: async (
    _provider: ModProvider,
    id: string,
    version: string,
    profile?: string,
  ): Promise<InstalledPack> => {
    const key = modScopeKey(version, profile);
    const map = loadPacksMap();
    const list = map[key] ?? [];
    const pack: InstalledPack = {
      fileName: `${id}.zip`,
      size: 2_400_000,
      description: "Installed from Modrinth",
      packFormat: 34,
      enabled: false,
      icon: null,
    };
    if (!list.some((p) => p.fileName === pack.fileName)) {
      map[key] = [...list, pack];
      savePacksMap(map);
    }
    return pack;
  },

  listResourcePacks: async (version: string, profile?: string): Promise<InstalledPack[]> => {
    const map = loadPacksMap();
    return map[modScopeKey(version, profile)] ?? [];
  },

  setResourcePackEnabled: async (
    version: string,
    fileName: string,
    enabled: boolean,
    profile?: string,
  ): Promise<boolean> => {
    const key = modScopeKey(version, profile);
    const map = loadPacksMap();
    map[key] = (map[key] ?? []).map((p) => (p.fileName === fileName ? { ...p, enabled } : p));
    savePacksMap(map);
    return enabled;
  },

  removeResourcePack: async (version: string, fileName: string, profile?: string): Promise<void> => {
    const key = modScopeKey(version, profile);
    const map = loadPacksMap();
    map[key] = (map[key] ?? []).filter((p) => p.fileName !== fileName);
    savePacksMap(map);
  },

  resolveServerIdentity: async (address: string): Promise<ServerIdentity | null> =>
    defaultServerResolver.resolve(address),

  discordSetPresence: async (): Promise<string> => "notConfigured",
  discordClearPresence: async (): Promise<void> => {},
  discordAvailable: async (): Promise<boolean> => false,

  loadSettings: async (): Promise<SettingsState> => {
    const stored = readJson<Partial<Settings> | null>(STORAGE_SETTINGS, null);
    if (!stored) {
      writeJson(STORAGE_SETTINGS, DEFAULT_SETTINGS);
      return settingsStateOf(DEFAULT_SETTINGS, "createdDefaults");
    }
    const merged: Settings = { ...DEFAULT_SETTINGS, ...stored };
    return settingsStateOf(merged, "loaded");
  },

  saveSettings: async (settings: Settings): Promise<SaveOutcome> => {
    const merged: Settings = { ...DEFAULT_SETTINGS, ...settings };
    writeJson(STORAGE_SETTINGS, merged);
    return { ok: true, errors: [], state: settingsStateOf(merged, "loaded") };
  },

  resetSettings: async (): Promise<SettingsState> => {
    writeJson(STORAGE_SETTINGS, DEFAULT_SETTINGS);
    return settingsStateOf(DEFAULT_SETTINGS, "createdDefaults");
  },

  mapleCoreStatus: async (version: string): Promise<CoreStatus> => ({
    bundled: true,
    installed: true,
    verified: true,
    compatible: true,
    fabricApiPresent: true,
    modId: "maple_core",
    version: APP_VERSION,
    minecraftRange: `~${version}`,
    sha256: null,
    status: "ready",
    message: "Maple Core is verified and active as a built-in component.",
  }),

  repairMapleCore: async (version: string): Promise<CoreStatus> => ({
    bundled: true,
    installed: true,
    verified: true,
    compatible: true,
    fabricApiPresent: true,
    modId: "maple_core",
    version: APP_VERSION,
    minecraftRange: `~${version}`,
    sha256: null,
    status: "ready",
    message: "Maple Core verified and restored.",
  }),

  checkCoreUpdate: async (): Promise<CoreUpdateOutcome> => ({
    checked: false,
    updated: false,
    currentVersion: APP_VERSION,
    latestVersion: null,
    message: "Remote Core manifest is not configured in browser preview mode.",
  }),

  perfPackStatus: async (
    version: string,
    loader: string,
    profile?: string,
    javaMajor?: number | null,
  ): Promise<PerfPackStatus> => {
    const fabric = loader === "fabric";
    const key = modScopeKey(version, profile);
    const managed = readJson<Record<string, ManagedPerfMod[]>>(STORAGE_PERF_PACK, {})[key] ?? [];
    const minor = Number(version.split(".")[1] ?? 0);
    const supported = fabric && minor >= 16;
    return {
      minecraft: version,
      fabric,
      loaderVersion: fabric ? "0.17.0" : null,
      javaMajor: javaMajor ?? requiredJavaMajor(version),
      supported,
      installedCount: managed.length,
      managedMods: managed,
      message: !supported
        ? fabric
          ? `Optional Sodium performance pack requires Minecraft 1.16+ (this instance is ${version}).`
          : "Performance modpack only applies to Fabric instances."
        : managed.length > 0
          ? `${managed.length} performance mod(s) installed.`
          : "Optional performance modpack is not installed yet.",
    };
  },

  installPerfPack: async (
    version: string,
    loader: string,
    profile?: string,
    javaMajor?: number | null,
  ): Promise<PerfPackResult> => {
    const fabric = loader === "fabric";
    const resolvedJava = javaMajor ?? requiredJavaMajor(version);
    const minor = Number(version.split(".")[1] ?? 0);
    if (!fabric || minor < 16) {
      const status = await webFallback.perfPackStatus(version, loader, profile, resolvedJava);
      return {
        ok: true,
        minecraft: version,
        loaderVersion: fabric ? "0.17.0" : null,
        javaMajor: resolvedJava,
        installed: [],
        updated: [],
        alreadyPresent: [],
        skipped: [],
        removed: [],
        failed: [],
        message: status.message,
        status,
      };
    }
    const key = modScopeKey(version, profile);
    const perfMap = readJson<Record<string, ManagedPerfMod[]>>(STORAGE_PERF_PACK, {});
    const existing = perfMap[key] ?? [];
    const presets: Array<{ slug: string; modId: string; name: string }> = [
      { slug: "sodium", modId: "sodium", name: "Sodium" },
      { slug: "lithium", modId: "lithium", name: "Lithium" },
      { slug: "ferrite-core", modId: "ferritecore", name: "FerriteCore" },
    ];
    const installedNames: string[] = [];
    const presentNames: string[] = [];
    const modsMap = loadModsMap();
    const scopeMods = modsMap[key] ?? [];
    const nextManaged = [...existing];
    for (const item of presets) {
      if (nextManaged.some((m) => m.modId === item.modId)) {
        presentNames.push(item.name);
        continue;
      }
      const fileName = `${item.slug}-${version}.jar`;
      nextManaged.push({
        slug: item.slug,
        projectId: item.slug,
        modId: item.modId,
        name: item.name,
        versionId: `${item.slug}-${version}`,
        versionNumber: version,
        fileName,
        sha512: null,
      });
      if (!scopeMods.some((m) => m.id === item.modId || m.fileName === fileName)) {
        scopeMods.push({ fileName, size: 128_000, enabled: true, id: item.modId, name: item.name, version });
      }
      installedNames.push(item.name);
    }
    perfMap[key] = nextManaged;
    writeJson(STORAGE_PERF_PACK, perfMap);
    modsMap[key] = scopeMods;
    saveModsMap(modsMap);
    syncInstanceModCount(version, profile, scopeMods.length);
    const status = await webFallback.perfPackStatus(version, loader, profile, resolvedJava);
    return {
      ok: true,
      minecraft: version,
      loaderVersion: "0.17.0",
      javaMajor: resolvedJava,
      installed: installedNames,
      updated: [],
      alreadyPresent: presentNames,
      skipped: [],
      removed: [],
      failed: [],
      message: installedNames.length > 0 ? `Installed ${installedNames.join(", ")}.` : "Performance mods already installed.",
      status,
    };
  },

  removePerfPack: async (
    version: string,
    loader: string,
    profile?: string,
    javaMajor?: number | null,
  ): Promise<PerfPackResult> => {
    const key = modScopeKey(version, profile);
    const perfMap = readJson<Record<string, ManagedPerfMod[]>>(STORAGE_PERF_PACK, {});
    const prev = perfMap[key] ?? [];
    const removedNames = prev.map((m) => m.fileName);
    perfMap[key] = [];
    writeJson(STORAGE_PERF_PACK, perfMap);
    const modsMap = loadModsMap();
    const filtered = (modsMap[key] ?? []).filter((m) => !removedNames.includes(m.fileName));
    modsMap[key] = filtered;
    saveModsMap(modsMap);
    syncInstanceModCount(version, profile, filtered.length);
    const status = await webFallback.perfPackStatus(version, loader, profile, javaMajor);
    return {
      ok: true,
      minecraft: version,
      loaderVersion: loader === "fabric" ? "0.17.0" : null,
      javaMajor: javaMajor ?? requiredJavaMajor(version),
      installed: [],
      updated: [],
      alreadyPresent: [],
      skipped: [],
      removed: removedNames,
      failed: [],
      message: "Optional performance mods removed. Maple Core remains active.",
      status,
    };
  },

  mapleAccountStatus: async (): Promise<MapleAccountSnapshot> => {
    const saved = readJson<MapleAccountSnapshot | null>(STORAGE_MAPLE_DEMO, null);
    if (saved && saved.signedIn) return saved;
    return createSignedOutMapleSnapshot();
  },

  mapleRestoreAccount: async (): Promise<MapleAccountSnapshot> => webFallback.mapleAccountStatus(),

  mapleSignInWithMinecraft: async (): Promise<MapleAccountSnapshot> => {
    throw new Error("Maple Account sign-in requires the Maple Client desktop app.");
  },

  maplePkceSignIn: async (): Promise<MapleAccountSnapshot> => {
    throw new Error("Maple browser PKCE sign-in requires the Maple Client desktop app.");
  },

  maplePkceCancel: async (): Promise<boolean> => false,

  mapleSignIn: async (code: string): Promise<MapleAccountSnapshot> => {
    if (code.trim().toLowerCase() === "demo") {
      const snap = createDemoSignedInMapleSnapshot();
      writeJson(STORAGE_MAPLE_DEMO, snap);
      return snap;
    }
    throw new Error("Maple Account sign-in requires the Maple Client desktop app.");
  },

  mapleSignOut: async (): Promise<MapleAccountSnapshot> => {
    try {
      window.localStorage.removeItem(STORAGE_MAPLE_DEMO);
    } catch {
      /* ignore */
    }
    return createSignedOutMapleSnapshot();
  },
  mapleSyncAccount: async (): Promise<MapleAccountSnapshot> => webFallback.mapleAccountStatus(),
  mapleVerifyMinecraft: async (): Promise<MapleAccountSnapshot> => webFallback.mapleAccountStatus(),
  mapleStartDiscordLink: async (): Promise<string> => {
    throw new Error("Discord account linking requires signing in to your Maple Account first.");
  },
  mapleTransactions: async (): Promise<MapleShardTransaction[]> => [],
  mapleSessions: async (): Promise<MapleClientSessionInfo[]> => [],
  mapleRevokeSession: async (_sessionId: string): Promise<number> => 0,
  mapleRefreshCosmetics: async (): Promise<MapleAccountSnapshot> => webFallback.mapleAccountStatus(),
  mapleCosmeticsCatalog: async (): Promise<CosmeticsCatalogPayload> => {
    const snap = await webFallback.mapleAccountStatus();
    const owned = snap.cosmetics ?? [];
    return {
      assetDelivery: {
        supportedModelFormats: ["bbmodel"],
        approvedCdnHosts: snap.approvedCdnHosts ?? ["mapleclient.net", "cdn.mapleclient.net"],
        assetBaseUrl: "https://cdn.mapleclient.net",
      },
      ownedCosmetics: owned,
      equippedCosmetics: owned.filter((c) => c.equipped),
      catalogCosmetics: snap.catalogCosmetics ?? owned,
      etag: null,
    };
  },
  mapleEquipCosmetic: async (cosmeticId: string, equipped: boolean): Promise<MapleAccountSnapshot> => {
    const snap = await webFallback.mapleAccountStatus();
    if (!snap.signedIn) return snap;
    const nextCosmetics = snap.cosmetics.map((c) =>
      c.id === cosmeticId || c.cosmeticId === cosmeticId ? { ...c, equipped } : c,
    );
    const next: MapleAccountSnapshot = { ...snap, cosmetics: nextCosmetics };
    writeJson(STORAGE_MAPLE_DEMO, next);
    return next;
  },
  mapleEquippedBadge: async (): Promise<MapleBackendBadge | null> => {
    const snap = await webFallback.mapleAccountStatus();
    return (snap.badgeDetails ?? []).find((b) => b.equipped) ?? null;
  },
  mapleEquipBadge: async (badgeId: string | null): Promise<MapleAccountSnapshot> => {
    const snap = await webFallback.mapleAccountStatus();
    if (!snap.signedIn) return snap;
    const nextDetails = (snap.badgeDetails ?? []).map((b) => ({
      ...b,
      equipped: badgeId !== null && b.id === badgeId,
    }));
    const next: MapleAccountSnapshot = {
      ...snap,
      equippedBadgeId: badgeId,
      badgeDetails: nextDetails,
    };
    writeJson(STORAGE_MAPLE_DEMO, next);
    return next;
  },
  mapleReportPartnerParticipation: async (_partnerIdOrAddress: string): Promise<MapleAccountSnapshot> =>
    webFallback.mapleAccountStatus(),
  fetchPartnerServers: async () => [],
  mapleLauncherSettings: async (): Promise<MapleSyncedSettings> => {
    const settings = await webFallback.loadSettings();
    return {
      reduceMotion: settings.settings.reduceMotion,
      performancePackChoice: settings.settings.performancePackChoice ?? null,
      updatedAt: new Date().toISOString(),
    };
  },
  mapleSyncSettings: async (): Promise<MapleAccountSnapshot> => webFallback.mapleAccountStatus(),
  mapleFetchVerifiedCosmeticAsset: async (
    assetUrl: string,
    _expectedSha256?: string | null,
    kind?: "bbmodel" | "png" | null,
  ): Promise<string> => {
    const trimmed = assetUrl.trim();
    if (trimmed.startsWith("data:image/png;base64,") && kind !== "bbmodel") {
      return trimmed;
    }
    const resp = await fetch(trimmed);
    if (!resp.ok) {
      throw new Error(`Could not fetch cosmetic asset (${resp.status})`);
    }
    if (kind === "bbmodel") {
      return await resp.text();
    }
    const buf = new Uint8Array(await resp.arrayBuffer());
    const sig = [0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a];
    if (buf.length < 24 || sig.some((b, i) => buf[i] !== b)) {
      throw new Error("Cosmetic asset did not start with a valid PNG header.");
    }
    let bin = "";
    for (let i = 0; i < buf.length; i += 1) bin += String.fromCharCode(buf[i]!);
    return `data:image/png;base64,${btoa(bin)}`;
  },

  mapleSocialSearchPlayers: async (query: string, limit = 12): Promise<SocialPlayerCard[]> => {
    const state = loadWebSocialState();
    const q = query.trim().toLowerCase();
    const blockedSet = new Set(state.blocks.map((b) => normalizeUuidHex(b.blockedUuid)));
    return state.directory
      .filter((p) => {
        if (normalizeUuidHex(p.minecraftUuid) === normalizeUuidHex(state.selfUuid)) return false;
        if (blockedSet.has(normalizeUuidHex(p.minecraftUuid))) return false;
        return !q || (p.username ?? "").toLowerCase().includes(q);
      })
      .slice(0, Math.max(1, Math.min(25, limit)));
  },
  mapleSocialRelationship: async (targetUuid: string): Promise<SocialRelationship> => {
    const state = loadWebSocialState();
    const target = normalizeUuidHex(targetUuid);
    if (target === normalizeUuidHex(state.selfUuid)) {
      return { targetUuid: target, status: "self", requestId: null, canSendFriendRequest: false, canSendDirectMessage: false };
    }
    if (state.blocks.some((b) => normalizeUuidHex(b.blockedUuid) === target)) {
      return { targetUuid: target, status: "blocked_by_you", requestId: null, canSendFriendRequest: false, canSendDirectMessage: false };
    }
    if (state.friends.some((f) => normalizeUuidHex(f.player.minecraftUuid) === target)) {
      return { targetUuid: target, status: "friends", requestId: null, canSendFriendRequest: false, canSendDirectMessage: true };
    }
    const inc = state.requests.incoming.find((r) => normalizeUuidHex(r.senderUuid) === target);
    if (inc) {
      return { targetUuid: target, status: "incoming_request", requestId: inc.id, canSendFriendRequest: true, canSendDirectMessage: true };
    }
    const out = state.requests.outgoing.find((r) => normalizeUuidHex(r.recipientUuid) === target);
    if (out) {
      return { targetUuid: target, status: "outgoing_request", requestId: out.id, canSendFriendRequest: false, canSendDirectMessage: true };
    }
    return { targetUuid: target, status: "none", requestId: null, canSendFriendRequest: true, canSendDirectMessage: true };
  },
  mapleSocialFriends: async (): Promise<SocialFriendEntry[]> => loadWebSocialState().friends,
  mapleSocialFriendRequests: async (): Promise<SocialFriendRequestsList> => loadWebSocialState().requests,
  mapleSocialSendFriendRequest: async (input: {
    targetUuid?: string | null;
    targetUsername?: string | null;
  }): Promise<SocialFriendRequestMutationResult> => {
    const state = loadWebSocialState();
    const match = state.directory.find(
      (p) =>
        (input.targetUuid && normalizeUuidHex(p.minecraftUuid) === normalizeUuidHex(input.targetUuid)) ||
        (input.targetUsername && (p.username ?? "").toLowerCase() === input.targetUsername.trim().toLowerCase()),
    );
    if (!match) throw new Error("Player not found on Maple.");
    const target = normalizeUuidHex(match.minecraftUuid);
    if (target === normalizeUuidHex(state.selfUuid)) {
      throw new Error("You cannot add yourself as a friend.");
    }
    if (state.friends.some((f) => normalizeUuidHex(f.player.minecraftUuid) === target)) {
      throw new Error("You are already friends with that player.");
    }
    const incIdx = state.requests.incoming.findIndex((r) => normalizeUuidHex(r.senderUuid) === target);
    const now = new Date().toISOString();
    if (incIdx >= 0) {
      const [req] = state.requests.incoming.splice(incIdx, 1);
      const friend: SocialFriendEntry = {
        friendshipId: `fr-${target.slice(0, 8)}`,
        sinceIso: now,
        player: match,
        presence: state.presences[target] ?? defaultOfflinePresence(target),
      };
      state.friends.push(friend);
      pushWebSocialEvent(state, {
        type: "friendship_created",
        occurredAtIso: now,
        friendshipId: friend.friendshipId,
        friendUuid: target,
      });
      saveWebSocialState(state);
      return { ok: true, action: "accepted_mutual", requestId: req?.id ?? null, friendship: friend };
    }
    if (!state.requests.outgoing.some((r) => normalizeUuidHex(r.recipientUuid) === target)) {
      const req: SocialFriendRequest = {
        id: `req-${Date.now().toString(36)}`,
        direction: "outgoing",
        status: "pending",
        senderUuid: state.selfUuid,
        recipientUuid: target,
        createdAtIso: now,
        updatedAtIso: now,
        respondedAtIso: null,
        player: match,
      };
      state.requests.outgoing.unshift(req);
      pushWebSocialEvent(state, {
        type: "friend_request",
        occurredAtIso: now,
        requestId: req.id,
        status: "pending",
        senderUuid: state.selfUuid,
        recipientUuid: target,
      });
      saveWebSocialState(state);
      return { ok: true, action: "request_sent", request: req, requestId: req.id, friendship: null };
    }
    throw new Error("A friend request to this player is already pending.");
  },
  mapleSocialAcceptFriendRequest: async (requestId: string): Promise<SocialFriendRequestMutationResult> => {
    const state = loadWebSocialState();
    const idx = state.requests.incoming.findIndex((r) => r.id === requestId);
    if (idx < 0) throw new Error("Friend request not found.");
    const [req] = state.requests.incoming.splice(idx, 1);
    const now = new Date().toISOString();
    const target = normalizeUuidHex(req!.senderUuid);
    const friend: SocialFriendEntry = {
      friendshipId: `fr-${target.slice(0, 8)}`,
      sinceIso: now,
      player:
        req!.player ?? {
          minecraftUuid: target,
          username: null,
          skinUrl: null,
          skinVariant: "classic",
          mapleVerified: true,
          rank: "player",
          maplePlusActive: false,
          equippedBadgeId: null,
          equippedBadge: null,
        },
      presence: state.presences[target] ?? defaultOfflinePresence(target),
    };
    state.friends.push(friend);
    pushWebSocialEvent(state, {
      type: "friendship_created",
      occurredAtIso: now,
      friendshipId: friend.friendshipId,
      friendUuid: target,
    });
    saveWebSocialState(state);
    return { ok: true, action: "accept", requestId, request: { ...req!, status: "accepted", respondedAtIso: now }, friendship: friend };
  },
  mapleSocialRejectFriendRequest: async (requestId: string): Promise<SocialFriendRequestMutationResult> => {
    const state = loadWebSocialState();
    const idx = state.requests.incoming.findIndex((r) => r.id === requestId);
    if (idx < 0) throw new Error("Friend request not found.");
    const [req] = state.requests.incoming.splice(idx, 1);
    const now = new Date().toISOString();
    saveWebSocialState(state);
    return { ok: true, action: "reject", requestId, request: { ...req!, status: "rejected", respondedAtIso: now }, friendship: null };
  },
  mapleSocialCancelFriendRequest: async (requestId: string): Promise<SocialCancelledRequestResult> => {
    const state = loadWebSocialState();
    const before = state.requests.outgoing.length;
    state.requests.outgoing = state.requests.outgoing.filter((r) => r.id !== requestId);
    if (state.requests.outgoing.length === before) throw new Error("Outgoing request not found.");
    saveWebSocialState(state);
    return { ok: true, cancelled: true, requestId };
  },
  mapleSocialRemoveFriend: async (targetUuid: string): Promise<SocialRemovedFriendResult> => {
    const state = loadWebSocialState();
    const target = normalizeUuidHex(targetUuid);
    state.friends = state.friends.filter((f) => normalizeUuidHex(f.player.minecraftUuid) !== target);
    saveWebSocialState(state);
    return { ok: true, removed: true, targetUuid: target };
  },
  mapleSocialBlocks: async (): Promise<SocialBlockEntry[]> => loadWebSocialState().blocks,
  mapleSocialBlockPlayer: async (input: {
    targetUuid?: string | null;
    targetUsername?: string | null;
    reason?: string | null;
  }): Promise<SocialBlockedPlayerResult> => {
    const state = loadWebSocialState();
    const match = state.directory.find(
      (p) =>
        (input.targetUuid && normalizeUuidHex(p.minecraftUuid) === normalizeUuidHex(input.targetUuid)) ||
        (input.targetUsername && (p.username ?? "").toLowerCase() === input.targetUsername.trim().toLowerCase()),
    );
    const target = normalizeUuidHex(match?.minecraftUuid ?? input.targetUuid ?? "");
    if (!target) throw new Error("Player not found.");
    const now = new Date().toISOString();
    state.friends = state.friends.filter((f) => normalizeUuidHex(f.player.minecraftUuid) !== target);
    state.requests.incoming = state.requests.incoming.filter((r) => normalizeUuidHex(r.senderUuid) !== target);
    state.requests.outgoing = state.requests.outgoing.filter((r) => normalizeUuidHex(r.recipientUuid) !== target);
    if (!state.blocks.some((b) => normalizeUuidHex(b.blockedUuid) === target)) {
      state.blocks.unshift({
        blockedUuid: target,
        reason: input.reason ?? null,
        createdAtIso: now,
        player: match ?? null,
      });
    }
    state.conversations = state.conversations.map((c) =>
      normalizeUuidHex(c.peerUuid) === target
        ? { ...c, canSendDirectMessage: false, dmDisabledReason: "You have blocked this player." }
        : c,
    );
    saveWebSocialState(state);
    return { ok: true, blockedUuid: target, createdAtIso: now };
  },
  mapleSocialUnblockPlayer: async (targetUuid: string): Promise<SocialUnblockedPlayerResult> => {
    const state = loadWebSocialState();
    const target = normalizeUuidHex(targetUuid);
    state.blocks = state.blocks.filter((b) => normalizeUuidHex(b.blockedUuid) !== target);
    state.conversations = state.conversations.map((c) =>
      normalizeUuidHex(c.peerUuid) === target
        ? { ...c, canSendDirectMessage: true, dmDisabledReason: null }
        : c,
    );
    saveWebSocialState(state);
    return { ok: true, unblocked: true, targetUuid: target };
  },
  mapleSocialHeartbeat: async (input?: {
    status?: PresenceStatus | null;
    clientSurface?: SocialClientSurface | null;
    serverAddress?: string | null;
  }): Promise<SocialPresence> => {
    const state = loadWebSocialState();
    const now = new Date();
    const status: PresenceStatus = input?.status ?? "online";
    const srv = status === "offline" ? null : validateServerAddressInput(input?.serverAddress);
    const pres: SocialPresence = {
      minecraftUuid: state.selfUuid,
      status,
      clientSurface: input?.clientSurface ?? "launcher",
      serverAddress: srv,
      lastSeenAtIso: now.toISOString(),
      expiresAtIso: new Date(now.getTime() + 120_000).toISOString(),
    };
    state.presences[state.selfUuid] = pres;
    saveWebSocialState(state);
    return pres;
  },
  mapleSocialPresence: async (uuids: string[]): Promise<SocialPresenceBatch> => {
    const state = loadWebSocialState();
    const presences: Record<string, SocialPresence> = {};
    const items: SocialPresence[] = [];
    for (const raw of uuids.slice(0, 50)) {
      const hex = normalizeUuidHex(raw);
      const pres = state.presences[hex] ?? defaultOfflinePresence(hex);
      presences[hex] = pres;
      items.push(pres);
    }
    return { presences, items };
  },
  mapleSocialConversations: async (limit = 40): Promise<DmConversation[]> => {
    const state = loadWebSocialState();
    return state.conversations.slice(0, Math.max(1, limit));
  },
  mapleSocialOpenConversation: async (input: {
    peerUuid?: string | null;
    peerUsername?: string | null;
  }): Promise<SocialOpenConversationResult> => {
    const state = loadWebSocialState();
    const match = state.directory.find(
      (p) =>
        (input.peerUuid && normalizeUuidHex(p.minecraftUuid) === normalizeUuidHex(input.peerUuid)) ||
        (input.peerUsername && (p.username ?? "").toLowerCase() === input.peerUsername.trim().toLowerCase()),
    );
    if (!match) throw new Error("Player not found.");
    const target = normalizeUuidHex(match.minecraftUuid);
    const existing = state.conversations.find((c) => normalizeUuidHex(c.peerUuid) === target);
    if (existing) {
      return { ok: true, created: false, conversation: existing };
    }
    const now = new Date().toISOString();
    const conv: DmConversation = {
      id: `conv-${target.slice(0, 8)}`,
      peerUuid: target,
      peer: match,
      peerPresence: state.presences[target] ?? defaultOfflinePresence(target),
      lastMessageId: null,
      lastMessagePreview: null,
      lastMessageAtIso: null,
      unreadCount: 0,
      lastReadMessageId: null,
      lastReadAtIso: null,
      canSendDirectMessage: !state.blocks.some((b) => normalizeUuidHex(b.blockedUuid) === target),
      dmDisabledReason: null,
      createdAtIso: now,
      updatedAtIso: now,
    };
    state.conversations.unshift(conv);
    state.messages[conv.id] = state.messages[conv.id] ?? [];
    saveWebSocialState(state);
    return { ok: true, created: true, conversation: conv };
  },
  mapleSocialMessages: async (
    conversationId: string,
    opts?: { before?: string | null; after?: string | null; limit?: number },
  ): Promise<SocialMessagesPage> => {
    const state = loadWebSocialState();
    const all = state.messages[conversationId] ?? [];
    const lim = Math.max(1, Math.min(100, opts?.limit ?? 40));
    let slice = [...all];
    if (opts?.before) {
      const idx = slice.findIndex((m) => m.id === opts.before || m.createdAtIso >= opts.before!);
      if (idx >= 0) slice = slice.slice(0, idx);
    }
    const hasMore = slice.length > lim;
    if (hasMore) slice = slice.slice(slice.length - lim);
    return {
      ok: true,
      conversationId,
      messages: slice,
      hasMore,
      prevCursor: slice[0]?.id ?? null,
      nextCursor: slice[slice.length - 1]?.id ?? null,
    };
  },
  mapleSocialSendMessage: async (
    conversationId: string,
    body: string,
    clientNonce?: string | null,
  ): Promise<SocialSendMessageResult> => {
    const validated = validateDmBody(body);
    if (!validated.ok) throw new Error(validated.error);
    const state = loadWebSocialState();
    const conv = state.conversations.find((c) => c.id === conversationId);
    if (!conv) throw new Error("Conversation not found.");
    if (!conv.canSendDirectMessage) {
      throw new Error(conv.dmDisabledReason ?? "Direct messages are disabled for this player.");
    }
    const existingList = state.messages[conversationId] ?? [];
    if (clientNonce) {
      const dup = existingList.find((m) => m.clientNonce === clientNonce);
      if (dup) return { ok: true, deduplicated: true, message: dup };
    }
    const now = new Date().toISOString();
    const msg: DmMessage = {
      id: `msg-${Date.now().toString(36)}-${Math.random().toString(36).slice(2, 6)}`,
      conversationId,
      senderUuid: state.selfUuid,
      recipientUuid: conv.peerUuid,
      body: validated.body,
      clientNonce: clientNonce ?? null,
      createdAtIso: now,
      editedAtIso: null,
      deletedAtIso: null,
    };
    state.messages[conversationId] = [...existingList, msg];
    conv.lastMessageId = msg.id;
    conv.lastMessagePreview = msg.body.slice(0, 120);
    conv.lastMessageAtIso = now;
    conv.updatedAtIso = now;
    pushWebSocialEvent(state, {
      type: "dm_message",
      occurredAtIso: now,
      conversationId,
      message: msg,
    });
    saveWebSocialState(state);
    return { ok: true, deduplicated: false, message: msg };
  },
  mapleSocialMarkRead: async (conversationId: string, lastReadMessageId?: string | null): Promise<SocialReadResult> => {
    const state = loadWebSocialState();
    const conv = state.conversations.find((c) => c.id === conversationId);
    const now = new Date().toISOString();
    if (conv) {
      conv.unreadCount = 0;
      conv.lastReadMessageId = lastReadMessageId ?? conv.lastMessageId;
      conv.lastReadAtIso = now;
      saveWebSocialState(state);
    }
    return {
      ok: true,
      conversationId,
      lastReadMessageId: conv?.lastReadMessageId ?? lastReadMessageId ?? null,
      lastReadAtIso: now,
      unreadCount: 0,
    };
  },
  mapleSocialEvents: async (afterIso?: string | null, limit = 100): Promise<SocialEventsPage> => {
    const state = loadWebSocialState();
    const after = afterIso?.trim() || "1970-01-01T00:00:00.000Z";
    const filtered = state.events.filter((e) => e.occurredAtIso > after);
    const slice = filtered.slice(0, Math.max(1, Math.min(200, limit)));
    const now = new Date().toISOString();
    return {
      ok: true,
      afterIso: after,
      cursorIso: slice.length > 0 ? slice[slice.length - 1]!.occurredAtIso : now,
      serverTimeIso: now,
      hasMore: filtered.length > slice.length,
      events: slice,
    };
  },
  mapleSocialGetPrivacy: async (): Promise<SocialPrivacySettings> => loadWebSocialState().privacy,
  mapleSocialUpdatePrivacy: async (input: {
    friendRequestsPolicy?: FriendRequestsPolicy | null;
    presencePolicy?: PresencePolicy | null;
    dmPolicy?: DmPolicy | null;
  }): Promise<SocialPrivacySettings> => {
    const state = loadWebSocialState();
    const now = new Date().toISOString();
    state.privacy = {
      ...state.privacy,
      friendRequestsPolicy: input.friendRequestsPolicy ?? state.privacy.friendRequestsPolicy,
      presencePolicy: input.presencePolicy ?? state.privacy.presencePolicy,
      dmPolicy: input.dmPolicy ?? state.privacy.dmPolicy,
      updatedAtIso: now,
    };
    saveWebSocialState(state);
    return state.privacy;
  },
  mapleSocialSubmitReport: async (input: {
    reportedUuid?: string | null;
    reportedUsername?: string | null;
    category: SocialReportCategory;
    reason: string;
    conversationId?: string | null;
    messageId?: string | null;
  }): Promise<SocialReportSubmitResult> => {
    const state = loadWebSocialState();
    const now = new Date().toISOString();
    const report: SocialReport = {
      id: `rep-${Date.now().toString(36)}`,
      reporterUuid: state.selfUuid,
      reporterUsername: "MapleDemo",
      reportedUuid: normalizeUuidHex(input.reportedUuid ?? "069a79f444e94726a5befca90e38aaf5"),
      reportedUsername: input.reportedUsername ?? null,
      category: input.category,
      reason: input.reason.trim(),
      conversationId: input.conversationId ?? null,
      messageId: input.messageId ?? null,
      messageExcerpt: null,
      status: "open",
      reviewedByUserId: null,
      reviewNote: null,
      createdAtIso: now,
      updatedAtIso: now,
      resolvedAtIso: null,
    };
    state.reports.unshift(report);
    saveWebSocialState(state);
    return { ok: true, report };
  },

  validateDirectory: async (path: string): Promise<DirectoryValidation> => {
    const trimmed = path.trim();
    if (!trimmed) {
      return {
        valid: false,
        normalizedPath: "",
        exists: false,
        writable: false,
        availableBytes: null,
        message: "Choose a folder path.",
      };
    }
    const lower = trimmed.toLowerCase();
    const isAbs = /^[a-z]:[\\/]/i.test(trimmed) || trimmed.startsWith("/");
    if (!isAbs) {
      return {
        valid: false,
        normalizedPath: trimmed,
        exists: false,
        writable: false,
        availableBytes: null,
        message: "Enter a full folder path (for example, C:\\Users\\You\\AppData\\Local\\Maple Client).",
      };
    }
    if (lower === "c:\\windows" || lower.startsWith("c:\\windows\\") || lower === "/usr" || lower === "/bin") {
      return {
        valid: false,
        normalizedPath: trimmed,
        exists: true,
        writable: false,
        availableBytes: null,
        message: "System folders cannot be selected. Choose a user or custom folder instead.",
      };
    }
    return {
      valid: true,
      normalizedPath: trimmed,
      exists: trimmed === DEFAULT_GAME_DIR,
      writable: true,
      availableBytes: 96 * 1024 * 1024 * 1024,
      message: null,
    };
  },

  installerInspect: async (targetDir?: string | null): Promise<InstallerInspection> => {
    const defaultDir = "C:\\Users\\Player\\AppData\\Local\\Maple Client";
    const chosen = targetDir?.trim() || defaultDir;
    const validation = await webFallback.validateDirectory(chosen);
    return {
      appName: "Maple Client",
      version: "0.4.0",
      defaultDir,
      targetDir: validation.normalizedPath || chosen,
      requiredBytes: 64 * 1024 * 1024,
      availableBytes: validation.availableBytes,
      existingInstall: false,
      existingVersion: null,
      executableName: "Maple Client.exe",
      payloadSource: "embedded",
      validation,
    };
  },

  installerRun: async (options: InstallerOptions): Promise<InstallerOutcome> => {
    installerCancelled = false;
    const validation = await webFallback.validateDirectory(options.installDir);
    if (!validation.valid) {
      return {
        status: "failed",
        message: validation.message ?? "Selected installation folder is not valid.",
        installDir: null,
        executablePath: null,
        sha256: null,
        upgraded: false,
        desktopShortcut: false,
        startMenuShortcut: false,
      };
    }
    const total = 64 * 1024 * 1024;
    const steps: InstallerProgress[] = [
      { stage: "validating", message: "Checking installation folder and disk space...", bytesWritten: 0, totalBytes: total, percent: 8 },
      { stage: "copying", message: "Writing Maple Client application files...", bytesWritten: total * 0.45, totalBytes: total, percent: 45 },
      { stage: "verifying", message: "Verifying checksum and finalizing executable...", bytesWritten: total, totalBytes: total, percent: 86 },
      { stage: "shortcuts", message: "Creating requested shortcuts...", bytesWritten: total, totalBytes: total, percent: 95 },
      { stage: "complete", message: "Maple Client installed and verified.", bytesWritten: total, totalBytes: total, percent: 100 },
    ];
    for (const step of steps) {
      if (installerCancelled) {
        return {
          status: "cancelled",
          message: "Installation was cancelled. No partial files were left behind.",
          installDir: null,
          executablePath: null,
          sha256: null,
          upgraded: false,
          desktopShortcut: false,
          startMenuShortcut: false,
        };
      }
      installerProgressListeners.forEach((cb) => cb(step));
      await new Promise((r) => setTimeout(r, 110));
    }
    return {
      status: "installed",
      message: null,
      installDir: validation.normalizedPath,
      executablePath: `${validation.normalizedPath}\\Maple Client.exe`,
      sha256: "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
      upgraded: false,
      desktopShortcut: options.createDesktopShortcut,
      startMenuShortcut: options.createStartMenuShortcut,
    };
  },

  installerCancel: async (): Promise<boolean> => {
    installerCancelled = true;
    return true;
  },

  installerLaunch: async (_executablePath: string): Promise<void> => {},

  onInstallerProgress: async (handler: (p: InstallerProgress) => void): Promise<() => void> => {
    installerProgressListeners.add(handler);
    return () => {
      installerProgressListeners.delete(handler);
    };
  },
};

function createSignedOutMapleSnapshot(): MapleAccountSnapshot {
  return {
    signedIn: false,
    websiteUrl: "https://mapleclient.net",
    accountId: null,
    username: null,
    minecraftUuid: null,
    minecraftVerified: false,
    verifiedBadge: false,
    role: null,
    badges: [],
    discord: { linked: false, discordId: null, username: null, linkedAt: null },
    entitlement: { maplePlus: false, tier: "free", expiresAt: null, badge: "none" },
    shardsBalance: 0,
    cosmetics: [],
    syncedSettings: null,
    syncedAt: null,
    message: null,
  };
}

function createDemoSignedInMapleSnapshot(): MapleAccountSnapshot {
  const demoCosmetics: MapleCosmeticItem[] = [
    {
      id: "cos_maple_halo",
      cosmeticId: "cos_maple_halo",
      kind: "hat",
      name: "Autumn Leaf Halo",
      description: "Golden floating crown anchored to your head bone.",
      owned: true,
      equipped: true,
      textureUrl: null,
      modelFormat: "bbmodel",
    },
    {
      id: "cos_amber_wings",
      cosmeticId: "cos_amber_wings",
      kind: "wings",
      name: "Ember Maple Wings",
      description: "Articulated back wings with gentle flap animation.",
      owned: true,
      equipped: false,
      textureUrl: null,
      modelFormat: "bbmodel",
    },
    {
      id: "cos_founder_cape",
      cosmeticId: "cos_founder_cape",
      kind: "cape",
      name: "Maple Horizon Cape",
      description: "Crisp 64x32 Maple Client showcase cape.",
      owned: true,
      equipped: false,
      textureUrl: null,
      modelFormat: "cape",
    },
  ];
  return {
    signedIn: true,
    websiteUrl: "https://mapleclient.net",
    accountId: "demo-account-1",
    username: "MapleDemo",
    minecraftUuid: "8667ba71b85a4004af54457a9734eed7",
    minecraftVerified: true,
    verifiedBadge: true,
    role: "maple_plus",
    primaryRole: {
      id: "maple_plus",
      slug: "maple_plus",
      name: "+Maple",
      iconColorHex: "#EAB308",
      iconAssetPath: "/assets/ranks/maple_plus.png",
      isStaffRole: false,
    },
    mapleIcon: {
      permanent: true,
      colorHex: "#EAB308",
      iconAssetPath: "/assets/ranks/maple_plus.png",
      source: "subscription",
      roleId: "maple_plus",
      roleName: "+Maple",
    },
    badges: ["founder"],
    badgeDetails: [
      {
        id: "founder",
        name: "Founder",
        label: "Founder",
        category: "earned",
        colorHex: "#F59E0B",
        equipped: true,
      },
    ],
    equippedBadgeId: "founder",
    discord: { linked: true, discordId: "1234567890", username: "MapleDemo", linkedAt: new Date().toISOString() },
    entitlement: {
      maplePlus: true,
      tier: "maple_plus",
      expiresAt: "2028-01-01T00:00:00Z",
      badge: "maple_plus",
    },
    shardsBalance: 1250,
    pendingShardsBalance: 0,
    cosmetics: demoCosmetics,
    catalogCosmetics: demoCosmetics,
    approvedCdnHosts: ["mapleclient.net", "cdn.mapleclient.net"],
    syncedSettings: {
      reduceMotion: false,
      performancePackChoice: "install",
      updatedAt: new Date().toISOString(),
    },
    syncedAt: new Date().toISOString(),
    message: null,
  };
}

interface WebSocialState {
  selfUuid: string;
  directory: SocialPlayerCard[];
  presences: Record<string, SocialPresence>;
  friends: SocialFriendEntry[];
  requests: SocialFriendRequestsList;
  blocks: SocialBlockEntry[];
  conversations: DmConversation[];
  messages: Record<string, DmMessage[]>;
  privacy: SocialPrivacySettings;
  events: SocialEvent[];
  reports: SocialReport[];
}

function defaultOfflinePresence(uuid: string): SocialPresence {
  return {
    minecraftUuid: uuid,
    status: "offline",
    clientSurface: null,
    serverAddress: null,
    lastSeenAtIso: null,
    expiresAtIso: null,
  };
}

function makePlayerCard(
  uuid: string,
  username: string,
  rank: string,
  colorHex: string,
  iconAssetPath: string,
  badge?: { id: string; label: string; colorHex: string } | null,
): SocialPlayerCard {
  return {
    minecraftUuid: uuid,
    username,
    skinUrl: null,
    skinVariant: "classic",
    mapleVerified: true,
    rank,
    primaryRole: {
      id: rank,
      slug: rank,
      name: rank,
      iconColorHex: colorHex,
      iconAssetPath,
      isStaffRole: ["developer", "admin", "moderation", "production", "head"].includes(rank),
    },
    mapleIcon: {
      permanent: true,
      colorHex,
      iconAssetPath,
      source: "role",
      roleId: rank,
      roleName: rank,
    },
    maplePlusActive: rank === "maple_plus",
    equippedBadgeId: badge?.id ?? null,
    equippedBadge: badge
      ? {
          id: badge.id,
          label: badge.label,
          name: badge.label,
          colorHex: badge.colorHex,
          equipped: true,
        }
      : null,
  };
}

function createInitialWebSocialState(): WebSocialState {
  const selfUuid = "8667ba71b85a4004af54457a9734eed7";
  const bobUuid = "069a79f444e94726a5befca90e38aaf5";
  const alexUuid = "ec561538f3fd461daff5086b22154bce";
  const lunaUuid = "c06f89064c8a49119c29ea1dbd1aab82";
  const samUuid = "712bb4f8c30d4026992c5412b490c11a";

  const bob = makePlayerCard(bobUuid, "MapleBob", "developer", "#3B82F6", "/assets/ranks/developer.png", {
    id: "dev_contributor",
    label: "Core Dev",
    colorHex: "#3B82F6",
  });
  const alex = makePlayerCard(alexUuid, "MapleAlex", "creator_partner", "#A855F7", "/assets/ranks/creator.png");
  const luna = makePlayerCard(lunaUuid, "MapleLuna", "server_partner", "#D946EF", "/assets/ranks/partner.png");
  const sam = makePlayerCard(samUuid, "CreeperSam", "regular", "#F4F4F5", "/assets/ranks/regular.png");

  const nowMs = Date.now();
  const t1 = new Date(nowMs - 420_000).toISOString();
  const t2 = new Date(nowMs - 120_000).toISOString();
  const exp = new Date(nowMs + 120_000).toISOString();

  const bobPresence: SocialPresence = {
    minecraftUuid: bobUuid,
    status: "online",
    clientSurface: "mod",
    serverAddress: "play.mapleclient.net",
    lastSeenAtIso: t2,
    expiresAtIso: exp,
  };
  const alexPresence: SocialPresence = {
    minecraftUuid: alexUuid,
    status: "away",
    clientSurface: "launcher",
    serverAddress: null,
    lastSeenAtIso: t1,
    expiresAtIso: exp,
  };

  const convBob: DmConversation = {
    id: "conv-bob",
    peerUuid: bobUuid,
    peer: bob,
    peerPresence: bobPresence,
    lastMessageId: "msg-bob-2",
    lastMessagePreview: "Hop on play.mapleclient.net when you finish tweaking your cosmetics!",
    lastMessageAtIso: t2,
    unreadCount: 1,
    lastReadMessageId: "msg-bob-1",
    lastReadAtIso: t1,
    canSendDirectMessage: true,
    dmDisabledReason: null,
    createdAtIso: t1,
    updatedAtIso: t2,
  };

  return {
    selfUuid,
    directory: [bob, alex, luna, sam],
    presences: {
      [selfUuid]: {
        minecraftUuid: selfUuid,
        status: "online",
        clientSurface: "launcher",
        serverAddress: null,
        lastSeenAtIso: t2,
        expiresAtIso: exp,
      },
      [bobUuid]: bobPresence,
      [alexUuid]: alexPresence,
      [lunaUuid]: defaultOfflinePresence(lunaUuid),
      [samUuid]: defaultOfflinePresence(samUuid),
    },
    friends: [
      { friendshipId: "fr-bob", sinceIso: t1, player: bob, presence: bobPresence },
      { friendshipId: "fr-alex", sinceIso: t1, player: alex, presence: alexPresence },
    ],
    requests: {
      incoming: [
        {
          id: "req-luna-1",
          direction: "incoming",
          status: "pending",
          senderUuid: lunaUuid,
          recipientUuid: selfUuid,
          createdAtIso: t1,
          updatedAtIso: t1,
          respondedAtIso: null,
          player: luna,
        },
      ],
      outgoing: [],
    },
    blocks: [],
    conversations: [convBob],
    messages: {
      "conv-bob": [
        {
          id: "msg-bob-1",
          conversationId: "conv-bob",
          senderUuid: bobUuid,
          recipientUuid: selfUuid,
          body: "Hey! Testing the Maple 1.21.11 Fabric cosmetics build right now.",
          clientNonce: null,
          createdAtIso: t1,
          editedAtIso: null,
          deletedAtIso: null,
        },
        {
          id: "msg-bob-2",
          conversationId: "conv-bob",
          senderUuid: bobUuid,
          recipientUuid: selfUuid,
          body: "Hop on play.mapleclient.net when you finish tweaking your cosmetics!",
          clientNonce: null,
          createdAtIso: t2,
          editedAtIso: null,
          deletedAtIso: null,
        },
      ],
    },
    privacy: {
      minecraftUuid: selfUuid,
      friendRequestsPolicy: "everyone",
      presencePolicy: "friends",
      dmPolicy: "friends",
      updatedAtIso: t1,
    },
    events: [],
    reports: [],
  };
}

function loadWebSocialState(): WebSocialState {
  const existing = readJson<WebSocialState | null>(STORAGE_SOCIAL_STATE, null);
  if (existing && existing.selfUuid && Array.isArray(existing.friends)) {
    return existing;
  }
  const initial = createInitialWebSocialState();
  saveWebSocialState(initial);
  return initial;
}

function saveWebSocialState(state: WebSocialState) {
  writeJson(STORAGE_SOCIAL_STATE, state);
}

function pushWebSocialEvent(state: WebSocialState, event: SocialEvent) {
  state.events.push(event);
  if (state.events.length > 100) {
    state.events = state.events.slice(state.events.length - 100);
  }
}
