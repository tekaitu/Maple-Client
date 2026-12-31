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
  MapleCosmeticCatalogResponse,
  MapleCosmeticRuntimePackageResponse,
  MapleRuntimeCosmeticInterpretation,
  MapleClientSessionInfo,
  MapleShardTransaction,
  MapleDashboard,
  PartnerServer,
  ModHit,
  ModInspection,
  LibraryFile,
  LibraryState,
  ModDetails,
  ModInstallPlan,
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
  AccountPlaytime,
  LocalPlayActivity,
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
  SocialPlayerCard,
  SocialRelationship,
  FriendsListResponse,
  FriendRequestsResponse,
  SendFriendRequestResponse,
  RespondFriendRequestResponse,
  CancelFriendRequestResponse,
  RemoveFriendResponse,
  BlocksListResponse,
  BlockPlayerResponse,
  UnblockPlayerResponse,
  PresenceHeartbeatResponse,
  BatchPresenceResponse,
  ConversationsListResponse,
  OpenConversationResponse,
  DmMessagesPage,
  SendDmResponse,
  MarkReadResponse,
  SocialEventsPollResponse,
  SocialPrivacySettings,
  SocialReport,
  SocialPresenceStatus,
  SocialClientSurface,
  FriendRequestsPolicy,
  PresencePolicy,
  DmPolicy,
  SocialReportCategory,
} from "./types";

function socialDesktopRequired(): never {
  throw new Error("Sign in with Microsoft in the desktop app to use Friends and Chat.");
}
import { defaultSkinForModel } from "../core/defaultSkins";
import { PAGE_SIZE, rankModHitsByQuery } from "../core/mods";
import { parseMrpackArchive } from "../core/mrpackWeb";
import { defaultServerResolver } from "../core/serverRecognition";

const STORAGE_SETTINGS = "maple.web.settings";
const STORAGE_INSTANCES = "maple.web.instances";
const STORAGE_INSTALLED_GAMES = "maple.web.installedGames";
const STORAGE_MODS = "maple.web.mods";
const STORAGE_PACKS = "maple.web.packs";
const STORAGE_SKINS = "maple.web.skins";
const STORAGE_PROFILES = "maple.web.profiles";
const STORAGE_PERF_PACK = "maple.web.perfPack";
const STORAGE_PLAYTIME_ARCHIVE = "maple.web.playtimeArchive";
const STORAGE_PLAY_ACTIVITY = "maple.web.playActivity";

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
  language: "en",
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

const NO_PLAY_ACTIVITY: LocalPlayActivity = { share: true, waiting: 0, sessions: [] };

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
    display_categories?: string[];
    follows?: number;
    date_modified?: string;
    client_side?: ModHit["clientSide"];
    server_side?: ModHit["serverSide"];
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
    limit: String(projectType === "resourcepack" ? 20 : PAGE_SIZE),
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
    followers: h.follows ?? 0,
    updated: h.date_modified ?? null,
    categories: h.display_categories ?? [],
    clientSide: h.client_side ?? null,
    serverSide: h.server_side ?? null,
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

  readPlayBackground: async (): Promise<string | null> => {
    try {
      return window.localStorage.getItem("maple.preview.playBackground");
    } catch {
      return null;
    }
  },
  savePlayBackground: async (picture: string | null): Promise<void> => {
    if (picture) window.localStorage.setItem("maple.preview.playBackground", picture);
    else window.localStorage.removeItem("maple.preview.playBackground");
  },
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
      recoveredCrashMs: 0,
      trackedSessions: totalSessions,
      scopedMinecraftUuid: null,
    };
  },

  playActivity: async (): Promise<LocalPlayActivity> => readJson(STORAGE_PLAY_ACTIVITY, NO_PLAY_ACTIVITY),

  setPlaytimeSharing: async (share: boolean): Promise<LocalPlayActivity> => {
    const next = { ...readJson<LocalPlayActivity>(STORAGE_PLAY_ACTIVITY, NO_PLAY_ACTIVITY), share };
    writeJson(STORAGE_PLAY_ACTIVITY, next);
    return next;
  },

  accountPlaytime: async (): Promise<AccountPlaytime | null> => null,

  deleteAccountPlaytime: async (): Promise<void> => undefined,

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
    _theme?: string,
    _accent?: string,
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
    if (elapsedMs > 0) {
      const played = loadInstances().find((i) => i.id === playedId);
      const activity = readJson<LocalPlayActivity>(STORAGE_PLAY_ACTIVITY, NO_PLAY_ACTIVITY);
      const session = {
        sessionId: `web-${runningGame.startedAt}`,
        minecraftVersion: played?.minecraft ?? "",
        loader: played?.loader ?? "vanilla",
        startedAtMs: runningGame.startedAt,
        playedMs: elapsedMs,
        ended: true,
        serverAddress: null,
      };
      writeJson(STORAGE_PLAY_ACTIVITY, { ...activity, sessions: [session, ...activity.sessions].slice(0, 10) });
    }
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
  showCape: async (_capeId: string | null): Promise<OwnedCape[]> => {
    throw new Error("Changing your cape needs the Maple Client desktop app.");
  },
  cosmeticAsset: async (_url: string): Promise<ArrayBuffer> => {
    throw new Error("Cosmetics need the Maple Client desktop app.");
  },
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
    const extra = (category ?? "")
      .split(",")
      .filter(Boolean)
      .map((id) =>
        id === "any-server" ? ["server_side:optional", "server_side:unsupported"] : [`categories:${id}`],
      );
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

  modLibraryState: async (version: string, profile?: string): Promise<LibraryState> => ({
    online: true,
    message: null,
    checked: false,
    mods: (loadModsMap()[modScopeKey(version, profile)] ?? []).map((m) => ({
      fileName: m.fileName,
      projectId: m.id ?? null,
      versionId: null,
      versionName: m.version ?? null,
      update: null,
      neededBy: [],
      problems: [],
    })),
  }),

  modDetails: async (id: string, version: string, kind: "mod" | "shader"): Promise<ModDetails> => {
    const project = await fetchJsonWithTimeout<ModrinthProjectResponse & Record<string, unknown>>(
      `https://api.modrinth.com/v2/project/${encodeURIComponent(id)}`,
    );
    const versions = await webFallback.modVersions(id, version, kind);
    const word = (key: string) => (typeof project[key] === "string" ? (project[key] as string) : null);
    const words = (key: string) => (Array.isArray(project[key]) ? (project[key] as string[]) : []);
    return {
      id,
      title: project.title,
      description: project.description ?? "",
      body: word("body") ?? "",
      author: "",
      downloads: Number(project.downloads ?? 0),
      followers: Number(project.followers ?? 0),
      iconUrl: project.icon_url ?? null,
      pageUrl: `https://modrinth.com/${kind}/${word("slug") ?? id}`,
      updated: word("updated"),
      published: word("published"),
      license: (project.license as { name?: string } | undefined)?.name ?? null,
      categories: words("categories"),
      clientSide: word("client_side") as ModDetails["clientSide"],
      serverSide: word("server_side") as ModDetails["serverSide"],
      gallery: ((project.gallery as ModDetails["gallery"] | undefined) ?? []).slice(0, 8),
      gameVersions: words("game_versions"),
      loaders: words("loaders"),
      latest: versions.find((v) => v.versionType === "release") ?? versions[0] ?? null,
      fileName: null,
      fileSize: null,
      dependencies: [],
    };
  },

  modInstallPlan: async (id: string): Promise<ModInstallPlan> => ({
    items: [{ projectId: id, title: id, versionName: "", size: null, required: false, replaces: [] }],
    present: [],
    enable: [],
    conflicts: [],
  }),
  libraryFiles: async (): Promise<LibraryFile[]> => [],
  removeShader: async (): Promise<void> => {},
  openModPage: async (kind: string, id: string): Promise<void> => {
    window.open(`https://modrinth.com/${kind}/${encodeURIComponent(id)}`, "_blank", "noopener");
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
      throw new Error("Built-in Maple Client features are always enabled.");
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
      throw new Error("Built-in Maple Client features cannot be removed.");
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
    message: "In-game Maple Client features are ready.",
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
    message: "In-game Maple Client features verified and restored.",
  }),

  checkCoreUpdate: async (): Promise<CoreUpdateOutcome> => ({
    checked: false,
    updated: false,
    currentVersion: APP_VERSION,
    latestVersion: null,
    message: "Feature update checks run in the Maple Client desktop app.",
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
      message: "Optional performance mods removed. Built-in Maple features remain active.",
      status,
    };
  },

  mapleAccountStatus: async (): Promise<MapleAccountSnapshot> => ({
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
  }),

  mapleRestoreAccount: async (): Promise<MapleAccountSnapshot> => webFallback.mapleAccountStatus(),

  mapleSignInWithMinecraft: async (): Promise<MapleAccountSnapshot> => {
    throw new Error("Maple session sync requires the Maple Client desktop app.");
  },

  maplePkceSignIn: async (): Promise<MapleAccountSnapshot> => {
    throw new Error("Maple website sign-in requires the Maple Client desktop app.");
  },

  maplePkceCancel: async (): Promise<boolean> => false,

  mapleSignIn: async (_code: string): Promise<MapleAccountSnapshot> => {
    throw new Error("Maple website sign-in requires the Maple Client desktop app.");
  },

  mapleSignOut: async (): Promise<MapleAccountSnapshot> => webFallback.mapleAccountStatus(),
  mapleSyncAccount: async (): Promise<MapleAccountSnapshot> => webFallback.mapleAccountStatus(),
  mapleVerifyMinecraft: async (): Promise<MapleAccountSnapshot> => webFallback.mapleAccountStatus(),
  mapleStartDiscordLink: async (): Promise<string> => {
    throw new Error("Sign in with Microsoft in Maple Client first before linking Discord.");
  },
  mapleDashboard: async (): Promise<MapleDashboard> => ({ storeUrl: "https://store.mapleclient.net/", news: [] }),
  openMaplePage: async (url: string): Promise<void> => {
    window.open(url, "_blank", "noopener,noreferrer");
  },
  maplePartnerServers: async (): Promise<PartnerServer[]> => [],
  checkConnection: async (): Promise<number> => {
    throw new Error("Connections are only checked in the desktop app.");
  },
  mapleTransactions: async (): Promise<MapleShardTransaction[]> => [],
  mapleSessions: async (): Promise<MapleClientSessionInfo[]> => [],
  mapleRevokeSession: async (_sessionId: string): Promise<number> => 0,
  mapleRefreshCosmetics: async (): Promise<MapleAccountSnapshot> => webFallback.mapleAccountStatus(),
  mapleCosmeticCatalog: async (): Promise<MapleCosmeticCatalogResponse> => {
    const snapshot = await webFallback.mapleAccountStatus();
    return {catalog: snapshot.cosmetics, ownedCosmetics: snapshot.cosmetics};
  },
  mapleCosmeticRuntimePackage: async (
    _cosmeticId: string,
  ): Promise<MapleCosmeticRuntimePackageResponse | null> => null,
  mapleInterpretCosmeticRuntime: async (): Promise<MapleRuntimeCosmeticInterpretation> => {
    throw new Error("The shared Maple-UI cosmetics parser is only available in the desktop client.");
  },
  mapleEquipCosmetic: async (): Promise<MapleAccountSnapshot> => webFallback.mapleAccountStatus(),
  mapleWearCosmetics: async (): Promise<MapleAccountSnapshot> => webFallback.mapleAccountStatus(),
  mapleSyncSettings: async (): Promise<MapleAccountSnapshot> => webFallback.mapleAccountStatus(),

  mapleSocialSearchPlayers: async (_query: string, _limit?: number): Promise<SocialPlayerCard[]> =>
    socialDesktopRequired(),
  mapleSocialRelationship: async (_targetUuid: string): Promise<SocialRelationship> =>
    socialDesktopRequired(),
  mapleSocialListFriends: async (): Promise<FriendsListResponse> => socialDesktopRequired(),
  mapleSocialListRequests: async (): Promise<FriendRequestsResponse> => socialDesktopRequired(),
  mapleSocialSendRequest: async (_target: string): Promise<SendFriendRequestResponse> =>
    socialDesktopRequired(),
  mapleSocialAcceptRequest: async (_requestId: string): Promise<RespondFriendRequestResponse> =>
    socialDesktopRequired(),
  mapleSocialRejectRequest: async (_requestId: string): Promise<RespondFriendRequestResponse> =>
    socialDesktopRequired(),
  mapleSocialCancelRequest: async (_requestId: string): Promise<CancelFriendRequestResponse> =>
    socialDesktopRequired(),
  mapleSocialRemoveFriend: async (_targetUuid: string): Promise<RemoveFriendResponse> =>
    socialDesktopRequired(),
  mapleSocialListBlocks: async (): Promise<BlocksListResponse> => socialDesktopRequired(),
  mapleSocialBlockPlayer: async (_target: string, _reason?: string | null): Promise<BlockPlayerResponse> =>
    socialDesktopRequired(),
  mapleSocialUnblockPlayer: async (_targetUuid: string): Promise<UnblockPlayerResponse> =>
    socialDesktopRequired(),
  mapleSocialPresenceHeartbeat: async (_options?: {
    status?: SocialPresenceStatus;
    clientSurface?: SocialClientSurface;
    serverAddress?: string | null;
  }): Promise<PresenceHeartbeatResponse> => socialDesktopRequired(),
  mapleSocialBatchPresence: async (_uuids: string[]): Promise<BatchPresenceResponse> =>
    socialDesktopRequired(),
  mapleSocialListConversations: async (_limit?: number): Promise<ConversationsListResponse> =>
    socialDesktopRequired(),
  mapleSocialOpenConversation: async (_target: string): Promise<OpenConversationResponse> =>
    socialDesktopRequired(),
  mapleSocialFetchMessages: async (
    _conversationId: string,
    _options?: { before?: string | null; after?: string | null; limit?: number },
  ): Promise<DmMessagesPage> => socialDesktopRequired(),
  mapleSocialSendMessage: async (
    _conversationId: string,
    _body: string,
    _clientNonce?: string | null,
  ): Promise<SendDmResponse> => socialDesktopRequired(),
  mapleSocialMarkRead: async (
    _conversationId: string,
    _lastReadMessageId?: string | null,
  ): Promise<MarkReadResponse> => socialDesktopRequired(),
  mapleSocialPollEvents: async (_afterIso?: string | null, _limit?: number): Promise<SocialEventsPollResponse> =>
    socialDesktopRequired(),
  mapleSocialGetPrivacy: async (): Promise<SocialPrivacySettings> => socialDesktopRequired(),
  mapleSocialUpdatePrivacy: async (_patch: {
    friendRequestsPolicy?: FriendRequestsPolicy;
    presencePolicy?: PresencePolicy;
    dmPolicy?: DmPolicy;
  }): Promise<SocialPrivacySettings> => socialDesktopRequired(),
  mapleSocialSubmitReport: async (_input: {
    reportedTarget: string;
    category: SocialReportCategory | string;
    reason: string;
    conversationId?: string | null;
    messageId?: string | null;
  }): Promise<SocialReport> => socialDesktopRequired(),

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
