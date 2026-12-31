// Shapes returned by the Rust commands in src-tauri/src/lib.rs.

export interface AppInfo {
  name: string;
  version: string;
  target_minecraft: string;
  launcher_ready: boolean;
}

export interface SystemInfo {
  osName: string | null;
  osVersion: string | null;
  osLongVersion: string | null;
  kernelVersion: string | null;
  arch: string;
  cpuBrand: string | null;
  cpuLogicalCores: number;
  cpuPhysicalCores: number | null;
  totalRamMb: number;
  availableRamMb: number;
}

export interface JavaInstallRaw {
  path: string;
  source: string;
  ran: boolean;
  output: string;
  error: string | null;
}

export interface JavaDetectionRaw {
  installs: JavaInstallRaw[];
  candidatesChecked: number;
  /** Plain-language record of every place that was searched. */
  notes?: string[];
}

export type PerfPackChoice = "unset" | "accepted" | "declined";

export type AppLanguage = "en" | "es" | "ar" | "pt" | "fr";

export interface Settings {
  version: number;
  javaPath: string | null;
  memoryMb: number;
  gameDir: string;
  /** Window size Minecraft opens with. */
  windowWidth: number;
  windowHeight: number;
  /** Extra JVM options, separated by spaces. */
  jvmArgs: string;
  reduceMotion: boolean;
  /** Azure Application (client) ID for Microsoft sign-in; public, not a secret. */
  msClientId: string | null;
  /** First-launch performance modpack prompt preference (defaults to "unset" when omitted). */
  performancePackChoice?: PerfPackChoice;
  /** Persisted launcher UI language (`en`, `es`, `ar`, `pt`, `fr`). */
  language?: AppLanguage;
}

export type LoadStatus = "loaded" | "createdDefaults" | "recoveredFromCorruption";

export interface SettingsState {
  settings: Settings;
  status: LoadStatus;
  message: string | null;
  filePath: string;
  totalRamMb: number;
  minMemoryMb: number;
  maxMemoryMb: number;
}

export interface FieldError {
  field: "memoryMb" | "javaPath" | "gameDir" | "msClientId" | "windowWidth" | "windowHeight" | "jvmArgs";
  message: string;
}

export interface SaveOutcome {
  ok: boolean;
  errors: FieldError[];
  state: SettingsState | null;
}

export type InstallStage =
  | "checking"
  | "metadata"
  | "downloading"
  | "verifying"
  | "extracting"
  | "testing"
  | "done";

/** Sent by the backend while Java is being installed. */
export interface InstallProgress {
  stage: InstallStage;
  downloaded: number;
  total: number | null;
  message: string;
}

export type InstallStatus = "installed" | "alreadyInstalled" | "cancelled" | "failed";

export interface InstallResult {
  status: InstallStatus;
  message: string | null;
  javaPath: string | null;
  version: string | null;
  source: string | null;
  /** True when Settings now points at the installed runtime. */
  configured: boolean;
  settings: SettingsState | null;
}

export type AuthState = "notConfigured" | "signedOut" | "signedIn" | "cancelled" | "failed";

export interface AuthProfile {
  id: string;
  name: string;
  /** True when Minecraft services returned a profile for this account, which only happens when it owns Java Edition. */
  ownsMinecraft?: boolean;
}

/** An account signed in on this PC, as the account menu lists it. */
export interface AccountRef {
  id: string;
  name: string;
}

/** Account state from the backend. Tokens never cross into the interface. */
export interface AuthStatus {
  state: AuthState;
  configured: boolean;
  /** A login is saved in Windows Credential Manager. */
  savedLogin: boolean;
  profile: AuthProfile | null;
  message: string | null;
  /** Every account signed in on this PC (older backends may leave this out). */
  accounts: AccountRef[];
  /** The account the live session belongs to. */
  activeId: string | null;
}

/** What the person must do on the Microsoft page to finish signing in. */
export interface DeviceCodeInfo {
  userCode: string;
  verificationUri: string;
  expiresIn: number;
}

export interface GameStatus {
  installed: boolean;
  minecraft: string;
  loader: string | null;
  gameDir: string;
  running: boolean;
}

export interface InstanceSummary {
  minecraft: string;
  loader: string | null;
  modCount: number;
}

export interface Profile {
  id: string;
  name: string;
  minecraft: string;
  fabric: boolean;
  /** 0..5, picks the icon colour. */
  color: number;
}

export interface GameProgress {
  stage: "metadata" | "downloading" | "finishing";
  /** Files finished and the number of files to fetch. */
  done: number;
  total: number;
  /** Bytes finished and the size of the whole download, when every size is known. */
  bytesDone?: number;
  bytesTotal?: number;
  message: string;
}

/** One entry of Mojang's version list, as the launcher's catalog reports it. */
export interface VersionEntry {
  id: string;
  /** "release", "snapshot", "old_beta" or "old_alpha". */
  kind: string;
  released: string | null;
  /** True only when this launcher can download and start it. */
  supported: boolean;
  /** The Java major version Mojang's manifest asks for, when it says. */
  javaMajor?: number | null;
}

export interface GameInstallResult {
  status: "installed" | "cancelled" | "failed";
  message: string | null;
  loader: string | null;
}

export interface LaunchResult {
  started: boolean;
  message: string | null;
  logPath: string | null;
}

/** What the game left behind when it closed unexpectedly. */
export interface CrashInfo {
  /** A short, plain explanation of the most likely cause, when one is recognised. */
  hint: string | null;
  /** The newest crash report of that run (Minecraft's own, or Java's hs_err file). */
  report: string | null;
  reportPath: string | null;
  /** The last lines of the launch log. */
  logTail: string;
}

export interface GameExit {
  code: number | null;
  logPath: string;
  /** The person pressed Stop, so this is not a crash. */
  stopped: boolean;
  crash: CrashInfo | null;
}

/** New text of the launch log and where to continue reading. */
export interface GameLogChunk {
  text: string;
  offset: number;
}

export type GameFolder = "logs" | "crash-reports" | "game" | "resourcepacks";

export type ModProvider = "modrinth" | "curseforge";

/** One thing that is wrong or worth knowing about a chosen mod file. */
export interface UploadIssue {
  severity: "error" | "warning";
  message: string;
}

export interface ModDependency {
  id: string;
  version: string | null;
}

/** What a chosen mod jar is, read before it is installed. */
export interface ModInspection {
  fileName: string;
  size: number;
  /** False when an error blocks installation; warnings do not. */
  installable: boolean;
  modId: string | null;
  name: string | null;
  version: string | null;
  description: string | null;
  authors: string[];
  icon: string | null;
  minecraft: string | null;
  fabricLoader: string | null;
  java: string | null;
  dependencies: ModDependency[];
  /** An installed file that already provides this mod. */
  duplicateOf: string | null;
  sameFile: boolean;
  problems: UploadIssue[];
}

export interface UploadOutcome {
  fileName: string;
  status: "installed" | "conflict" | "invalid" | "failed";
  message: string | null;
}

export interface MrpackInspection {
  fileName: string;
  size: number;
  installable: boolean;
  name: string | null;
  summary: string | null;
  versionId: string | null;
  minecraft: string | null;
  loader: string | null;
  loaderVersion: string | null;
  modCount: number;
  fileCount: number;
  overrideCount: number;
  downloadBytes: number;
  unsupportedLoader: string | null;
  problems: UploadIssue[];
}

export interface MrpackInstallResult {
  instance: InstanceView;
  installedFiles: number;
  overrideFiles: number;
}

export interface PackHit {
  provider: ModProvider;
  id: string;
  title: string;
  description: string;
  author: string;
  downloads: number;
  iconUrl: string | null;
  pageUrl: string | null;
  /** "64x" and so on, when the site lists it. */
  resolution: string | null;
}

export interface PackSearchResult {
  hits: PackHit[];
  total: number;
}

export interface PackDetails {
  provider: ModProvider;
  id: string;
  title: string;
  description: string;
  longDescription: string | null;
  author: string;
  downloads: number;
  iconUrl: string | null;
  pageUrl: string | null;
  gallery: string[];
  versions: string[];
  resolution: string | null;
  fileName: string | null;
  fileSize: number | null;
}

export interface InstalledPack {
  fileName: string;
  size: number;
  description: string | null;
  packFormat: number | null;
  /** Whether Minecraft's options list this pack as active. */
  enabled: boolean;
  icon: string | null;
}

export interface ModHit {
  provider: ModProvider;
  id: string;
  title: string;
  description: string;
  author: string;
  downloads: number;
  iconUrl: string | null;
  pageUrl: string | null;
  followers?: number;
  /** When the project last changed (ISO 8601). */
  updated?: string | null;
  categories?: string[];
  clientSide?: ModSide | null;
  serverSide?: ModSide | null;
}

export type ModSide = "required" | "optional" | "unsupported";

export interface ModSearchResult {
  hits: ModHit[];
  total: number;
}

export interface ModInstallReport {
  installed: string[];
  present: string[];
  /** Older files of the same mod that a version change replaced. */
  removed?: string[];
  /** Installed mods that had to be switched on because something needs them. */
  enabled?: string[];
  warnings?: string[];
}

export interface ModDependencyInfo {
  projectId: string;
  title: string;
  iconUrl: string | null;
  kind: "required" | "optional" | "incompatible" | "embedded";
}

/** Everything the details view of a mod or shader shows, for one Minecraft version. */
export interface ModDetails {
  id: string;
  title: string;
  description: string;
  /** The project's own page text, in Markdown. */
  body: string;
  author: string;
  downloads: number;
  followers: number;
  iconUrl: string | null;
  pageUrl: string | null;
  updated: string | null;
  published: string | null;
  license: string | null;
  categories: string[];
  clientSide: ModSide | null;
  serverSide: ModSide | null;
  gallery: Array<{ url: string; title: string | null }>;
  gameVersions: string[];
  loaders: string[];
  /** The version an install would take; null when there is none for this Minecraft version. */
  latest: ModVersion | null;
  fileName: string | null;
  fileSize: number | null;
  dependencies: ModDependencyInfo[];
}

/** What an install would do, worked out without changing anything. */
export interface ModInstallPlan {
  items: Array<{
    projectId: string;
    title: string;
    versionName: string;
    size: number | null;
    required: boolean;
    replaces: string[];
  }>;
  present: string[];
  enable: string[];
  conflicts: string[];
}

/** What the library knows about one installed mod file. */
export interface LibraryEntry {
  fileName: string;
  projectId: string | null;
  versionId: string | null;
  versionName: string | null;
  update: ModVersion | null;
  neededBy: string[];
  problems: string[];
}

export interface LibraryState {
  /** False when Modrinth could not be asked, so projects and updates are unknown. */
  online: boolean;
  message: string | null;
  checked: boolean;
  mods: LibraryEntry[];
}

/** An installed shader or resource pack file and the project it came from, if known. */
export interface LibraryFile {
  fileName: string;
  size: number;
  projectId: string | null;
  versionName: string | null;
}

/** One published version of a mod (or shader), as the version picker lists it. */
export interface ModVersion {
  id: string;
  /** The site's own version name, e.g. `0.6.11+mc1.21.11`. */
  name: string;
  /** `release`, `beta` or `alpha`. */
  versionType: string;
  downloads: number;
  published: string;
  /** Supported Minecraft versions published for this file, when reported by the provider. */
  gameVersions?: string[];
  /** Supported mod loaders published for this file (e.g. `fabric`, `forge`, `neoforge`). */
  loaders?: string[];
}

export interface InstalledMod {
  fileName: string;
  size: number;
  /** `false` for a `.jar.disabled` file: installed but switched off. Treated as on when missing. */
  enabled?: boolean;
  /** The mod's own id from its fabric.mod.json. */
  id?: string | null;
  /** What the mod says about itself (fabric.mod.json); missing for jars without it. */
  name?: string | null;
  version?: string | null;
  description?: string | null;
  authors?: string[];
  /** The mod's own icon as a PNG data address. */
  icon?: string | null;
}

export type SkinModel = "classic" | "slim";

/** A player's real Minecraft look: skin, arm model and their own cape. */
export interface PlayerAppearance {
  id: string;
  name: string;
  model: SkinModel;
  /** The skin PNG as a data address. */
  skin: string;
  /** The account's own cape as a data address, when it has one equipped. */
  cape: string | null;
  /** Public Mojang texture hash for the active skin, used for avatar cache-busting. */
  skinHash?: string | null;
  /** True for a 64 x 32 skin, which uses the pre-1.8 body layout. */
  legacy?: boolean;
}

/** One cape the signed-in account owns, as Minecraft's profile lists it. */
export interface OwnedCape {
  id: string;
  alias: string;
  /** The cape Minecraft shows on the account right now. */
  active: boolean;
  /** The cape PNG as a data address, when it could be downloaded. */
  cape: string | null;
}

export interface SkinEntry {
  id: string;
  name: string;
  model: SkinModel;
  /** "file", "player:<name>" or "url". */
  source: string;
  /** The skin PNG as a data address, ready to draw. */
  dataUrl: string;
}

/** One installed game with the settings that belong only to it. */
export interface InstanceView {
  id: string;
  minecraft: string;
  loader: "vanilla" | "fabric";
  loaderVersion: string | null;
  name: string;
  /** 0..7, picks the card icon. */
  icon: number;
  javaPath: string | null;
  memoryMb: number | null;
  gameDir: string;
  customGameDir: boolean;
  jvmArgs: string;
  /** Milliseconds since 1970; 0 when never played. */
  lastPlayed: number;
  modCount: number;
  /** The Java major this Minecraft version needs, when known. */
  javaMajor: number | null;
  clonedFrom: string | null;
  /** The OptiFine edition this instance starts with, e.g. `1.8.9_HD_U_M5`. */
  optifine: string | null;
  /** Accumulated play duration across sessions in milliseconds. */
  playTimeMs?: number;
  /** Number of launches recorded for this instance. */
  launchCount?: number;
}

/** Overall playtime summary across all instances (including deleted ones). */
export interface PlaytimeStats {
  totalMs: number;
  totalSessions: number;
  activeInstances: number;
  playedInstances: number;
  archivedMs: number;
  /** Crash-recovered unrecorded milliseconds detected on startup/query, if any. */
  recoveredCrashMs?: number;
  /** Number of unique completed sessions tracked locally with session-ID deduplication. */
  trackedSessions?: number;
  /** Verified Microsoft/Minecraft UUID this local playtime summary is scoped to when known. */
  scopedMinecraftUuid?: string | null;
}

/** One start of the game, as this PC recorded it. */
export interface LocalPlaySession {
  sessionId: string;
  minecraftVersion: string;
  loader: string;
  startedAtMs: number;
  playedMs: number;
  ended: boolean;
  serverAddress: string | null;
}

export interface LocalPlayActivity {
  /** Whether sessions are sent to the player's Maple profile. */
  share: boolean;
  /** Finished sessions the website doesn't have yet. */
  waiting: number;
  /** Newest first. */
  sessions: LocalPlaySession[];
}

/** Playtime on all PCs of the signed-in player, counted by the website. */
export interface AccountPlaytime {
  playtime: {
    totalSeconds: number;
    last7DaysSeconds: number;
    sessionCount: number;
    lastPlayedAtIso: string | null;
    lastPlayedVersion: string | null;
    lastServerAddress: string | null;
    playingNow: boolean;
    versions: { minecraftVersion: string; seconds: number }[];
    recentSessions: {
      sessionId: string;
      minecraftVersion: string;
      loader: string;
      startedAtIso: string;
      seconds: number;
      playing: boolean;
      serverAddress: string | null;
    }[];
  };
  fetchedAtMs: number;
  /** The website could not be reached, and this is its last answer. */
  offline: boolean;
}

/** What a delete would remove, so the confirmation can say it honestly. */
export interface InstanceContents {
  worlds: number;
  screenshots: number;
  mods: number;
  resourcePacks: number;
}

/** One Fabric Loader release Fabric lists for a Minecraft version. */
export interface FabricLoaderOption {
  version: string;
  stable: boolean;
  minecraft: string | null;
}

/** A safe change the crash screen can offer. */
export interface DiagnosedFix {
  kind: "memory" | "java" | "repair" | "loader" | "mods" | "driver" | string;
  label: string;
  detail: string;
  value: string | null;
  changesSettings: boolean;
}

/** What the launcher thinks went wrong, with the lines it is based on. */
export interface Diagnosis {
  cause: string;
  confidence: "high" | "medium" | "low" | string;
  evidence: string[];
  fixes: DiagnosedFix[];
  excerpt: string | null;
  unknown: boolean;
}

/** The newest official launcher release, as GitHub reports it. */
export interface UpdateCheck {
  current: string;
  latest: string;
  available: boolean;
  notes: string;
  pageUrl: string | null;
  downloadUrl: string | null;
  publishedAt: string | null;
  /** False in this build: installing needs a signed release. */
  installReady: boolean;
  installMessage: string;
}

/** What the launcher shows on the person's Discord profile. */
export interface DiscordPresence {
  details: string;
  state?: string | null;
  /** Unix time in seconds; Discord shows elapsed time from it. */
  startedAt?: number | null;
  /** Discord Art Asset key or safe HTTPS image URL for the large image. */
  largeImage?: string | null;
  /** Hover tooltip for the large image. */
  largeText?: string | null;
  /** Discord Art Asset key or safe HTTPS image URL for the small overlapping image. */
  smallImage?: string | null;
  /** Hover tooltip for the small image. */
  smallText?: string | null;
  /** Active multiplayer server IP/host when connected. */
  serverAddress?: string | null;
  /** True while Minecraft is running. */
  inGame?: boolean;
}

/** Normalized & verified multiplayer server identity resolved for UI and Discord Rich Presence. */
export interface ServerIdentity {
  address: string;
  host: string;
  port: number | null;
  resolvedAddress: string | null;
  recognized: boolean;
  serverName: string | null;
  canonicalHost: string | null;
  /** Verified HTTPS icon URL safe for Discord Rich Presence (null if unavailable or unverified). */
  iconUrl: string | null;
  /** Data URI favicon from live server status ping (only for launcher UI, never sent to Discord). */
  faviconDataUrl: string | null;
  hasUsableIcon: boolean;
  motd: string | null;
  /** Raw Minecraft §/hex formatted MOTD when available from live ping. */
  motdFormatted?: string | null;
  version: string | null;
  playersOnline: number | null;
  playersMax: number | null;
  online: boolean;
  source: string;
  /** Final Discord large_image key/URL (server icon if recognized + usable, else MAPLE_MULTIPLAYER_ASSET). */
  discordLargeImage: string;
}

/** One OptiFine release listed on optifine.net for direct installation. */
export interface OptifineEdition {
  fileName: string;
  edition: string;
  minecraft: string;
  preview: boolean;
}

/**
 * One Minecraft server's answer to the game's own Server List Ping. Fields the
 * server did not send stay null, and `online` is only true when it answered.
 */
export interface ServerStatus {
  address: string;
  online: boolean;
  latencyMs: number | null;
  version: string | null;
  playersOnline: number | null;
  playersMax: number | null;
  motd: string | null;
  /** Raw Minecraft §/hex formatted MOTD when available. */
  motdFormatted?: string | null;
  icon: string | null;
  /** Set only when `online` is false: the reason the check failed. */
  error: string | null;
}

/** Built-in Maple Core integrity and compatibility status. */
export interface CoreStatus {
  bundled: boolean;
  installed: boolean;
  verified: boolean;
  compatible: boolean;
  fabricApiPresent: boolean;
  modId: string | null;
  version: string | null;
  minecraftRange: string | null;
  sha256: string | null;
  status: "ready" | "needsRepair" | "incompatible" | "notBundled";
  message: string;
}

export interface CoreUpdateOutcome {
  checked: boolean;
  updated: boolean;
  currentVersion: string | null;
  latestVersion: string | null;
  message: string;
}

export interface ManagedPerfMod {
  slug: string;
  projectId: string;
  modId: string;
  name: string;
  versionId: string;
  versionNumber: string;
  fileName: string;
  sha512: string | null;
}

export interface PerfPackStatus {
  minecraft: string;
  fabric: boolean;
  loaderVersion: string | null;
  javaMajor: number | null;
  supported: boolean;
  installedCount: number;
  managedMods: ManagedPerfMod[];
  message: string;
}

export interface PerfPackResult {
  ok: boolean;
  minecraft: string;
  loaderVersion: string | null;
  javaMajor: number | null;
  installed: string[];
  updated: string[];
  alreadyPresent: string[];
  skipped: string[];
  removed: string[];
  failed: string[];
  message: string;
  status: PerfPackStatus;
}

export interface MapleDiscordLink {
  linked: boolean;
  discordId: string | null;
  username: string | null;
  linkedAt: string | null;
}

export interface MapleEntitlement {
  maplePlus: boolean;
  tier: string;
  planId?: string | null;
  expiresAt: string | null;
  badge: string;
}

export interface MapleCosmeticAnimation {
  format?: string | null;
  layout?: "vertical" | "horizontal" | "grid" | string | null;
  frameWidth?: number | null;
  frameHeight?: number | null;
  frameCount?: number | null;
  columns?: number | null;
  rows?: number | null;
  fps?: number | null;
  frameTimeMs?: number | null;
  /** How long each frame stays, where the frames of the original GIF differ. */
  frameDelaysMs?: number[] | null;
  playbackOrder?: "forward" | "reverse" | "ping_pong" | string | null;
  frames?: number[] | null;
  loop?: boolean | null;
  animated?: boolean | null;
}

export interface MapleCosmeticItem {
  id: string;
  cosmeticId?: string | null;
  kind: string;
  name: string;
  cosmeticName?: string | null;
  equipped: boolean;
  /** Present on the shared catalog response, where unowned products can also be previewed. */
  owned?: boolean;
  textureUrl: string | null;
  modelFormat?: string | null;
  assetVersion?: string | null;
  modelUrl?: string | null;
  modelSha256?: string | null;
  runtimePackageVersion?: string | null;
  textureSha256?: string | null;
  grantedAtIso?: string | null;
  animation?: MapleCosmeticAnimation | null;
  metadata?: { animation?: MapleCosmeticAnimation | null; [key: string]: unknown } | null;
  thumbnailUrl?: string | null;
  previewUrl?: string | null;
}

export interface MapleCosmeticCatalogResponse {
  catalog: MapleCosmeticItem[];
  ownedCosmetics: MapleCosmeticItem[];
}

/** Wire envelope returned by Maple-Website for one immutable package revision. */
export interface MapleCosmeticRuntimePackageResponse {
  cosmeticId: string;
  packageVersion: string;
  packageSha256: string;
  package: unknown;
  /** Authenticated, version-pinned URLs for package assets served from Maple's tracked R2 objects. */
  assetUrls: Record<string, string>;
}

/** Geometry and package metadata interpreted by Maple-UI's native runtime parser. */
export interface MapleRuntimeCosmeticInterpretation {
  ok: true;
  packageVersion: string;
  cosmeticId: string;
  texture: { width: number; height: number; seeThrough: boolean };
  parts: Array<{
    bone: "head" | "body" | "right_arm" | "left_arm" | "right_leg" | "left_leg";
    motion: "still" | "cape" | "pet" | "right_wing" | "left_wing";
    hinge: [number, number, number];
    corners: number[];
  }>;
  attachment: {
    anchor: string;
    pivot: [number, number, number];
    position: [number, number, number];
    rotationDegrees: [number, number, number];
    scale: [number, number, number];
    layer: string;
    firstPerson: boolean;
    thirdPerson: boolean;
    multiplayer: boolean;
    armorPolicy: string;
    priority: number;
    behavior: string;
  };
  preserved: unknown;
}

export interface ModBootstrapPayload {
  minecraftUuid: string;
  username: string | null;
  mapleVerified: boolean;
  tokenScope?: string | null;
  scopes: string[];
  maplePlus: boolean | { active: boolean; expiresAtIso?: string | null };
  maplePlusExpiresAt?: string | null;
  badge?: string | null;
  role?: string | null;
  badges: MapleBackendBadge[];
  equippedCosmetics: MapleCosmeticItem[];
  features: Record<string, boolean> | string[];
  syncedAtIso: string | null;
}

export interface MapleErrorEnvelope {
  error: string;
  code?: string;
  status?: number;
  retryAfterSeconds?: number;
}

/** A partner server as the Maple team published it on the website. Live numbers come from `server_status`, never from here. */
export interface PartnerServer {
  id: string;
  name: string;
  /** What players type, with a port when it isn't the usual one. */
  address: string;
  description: string;
  banner: string | null;
  icon: string | null;
  tags: string[];
  featured: boolean;
}

/** An announcement the Maple team published on the website. */
export interface MapleAnnouncement {
  id: string;
  title: string;
  body: string;
  /** A page on Maple's website, when the announcement has one. */
  url: string | null;
  date: string | null;
}

export interface MapleDashboard {
  storeUrl: string | null;
  news: MapleAnnouncement[];
}

/** What the connection check on the Diagnostics page can reach. */
export type ConnectionService = "mojang" | "modrinth" | "maple";

export interface MapleShardTransaction {
  id: string;
  amount: number;
  reason: string;
  createdAt: string;
  entryType?: string | null;
  balanceAfter?: number | null;
  referenceId?: string | null;
}

export interface MapleSyncedSettings {
  reduceMotion: boolean | null;
  performancePackChoice: string | null;
  language?: AppLanguage | string | null;
  updatedAt: string | null;
}

export interface MapleBackendBadge {
  id: string;
  label?: string;
  name?: string;
  category?: string;
  color?: string;
  colorHex?: string;
  colorToken?: string;
  iconKey?: string;
  priority?: number;
  source?: string | null;
  equipped?: boolean;
  expiresAtIso?: string | null;
}

export interface MapleClientSessionInfo {
  id: string;
  familyId: string;
  tokenScope: string;
  deviceLabel: string;
  createdAtIso: string;
  lastSeenAtIso: string;
  accessExpiresAtIso: string;
  refreshExpiresAtIso: string;
  current?: boolean;
}

export interface OptionalMapleAccount {
  linked: boolean;
  userId: string | null;
  handle: string | null;
  mapleAccountCompleted?: boolean;
  discordLinked?: boolean;
  discordUsername?: string | null;
  pendingLegacyClaimsCount?: number;
}

export interface MapleAccountSnapshot {
  signedIn: boolean;
  websiteUrl: string;
  accountId: string | null;
  username: string | null;
  minecraftUuid: string | null;
  skinUrl?: string | null;
  skinVariant?: string | null;
  minecraftVerified: boolean;
  verifiedBadge: boolean;
  role: string | null;
  badges?: Array<string | MapleBackendBadge>;
  badgeDetails?: MapleBackendBadge[];
  discord: MapleDiscordLink;
  entitlement: MapleEntitlement;
  maplePlusPlanId?: string | null;
  maplePlusExpiresAtIso?: string | null;
  betaAccess?: boolean;
  shardsBalance: number;
  pendingShardsBalance?: number;
  cosmetics: MapleCosmeticItem[];
  syncedSettings: MapleSyncedSettings | null;
  optionalMapleAccount?: OptionalMapleAccount | null;
  syncedAt: string | null;
  message: string | null;
}

export interface DirectoryValidation {
  valid: boolean;
  normalizedPath: string;
  exists: boolean;
  writable: boolean;
  availableBytes: number | null;
  message: string | null;
}

export interface InstallerInspection {
  appName: string;
  version: string;
  defaultDir: string;
  targetDir: string;
  requiredBytes: number;
  availableBytes: number | null;
  existingInstall: boolean;
  existingVersion: string | null;
  executableName: string;
  payloadSource: string;
  validation: DirectoryValidation;
}

export interface InstallerOptions {
  installDir: string;
  createDesktopShortcut: boolean;
  createStartMenuShortcut: boolean;
}

export interface InstallerProgress {
  stage: string;
  message: string;
  bytesWritten: number;
  totalBytes: number;
  percent: number;
}

export interface InstallerOutcome {
  status: "installed" | "cancelled" | "failed" | string;
  message: string | null;
  installDir: string | null;
  executablePath: string | null;
  sha256: string | null;
  upgraded: boolean;
  desktopShortcut: boolean;
  startMenuShortcut: boolean;
}

export type SocialPresenceStatus = "online" | "away" | "idle" | "dnd" | "offline";
export type SocialClientSurface = "launcher" | "mod" | "web";
export type FriendRequestsPolicy = "everyone" | "friends_of_friends" | "nobody";
export type PresencePolicy = "everyone" | "friends" | "nobody";
export type DmPolicy = "friends" | "everyone" | "nobody";
export type SocialReportCategory =
  | "harassment"
  | "spam"
  | "scam"
  | "impersonation"
  | "inappropriate_content"
  | "other";

export interface SocialPlayerBadge {
  id: string;
  name: string;
  label?: string | null;
  category: string;
  colorHex: string;
  colorToken: string;
  iconKey: string;
  iconAssetUrl?: string | null;
  iconUrl?: string | null;
  previewImageUrl?: string | null;
  previewUrl?: string | null;
  associationType?: string | null;
  eventName?: string | null;
  associatedPartnerId?: string | null;
  partnerId?: string | null;
  priority: number;
  source?: string | null;
  equipped: boolean;
  expiresAtIso?: string | null;
}

export interface SocialPrimaryRole {
  id: string;
  slug: string;
  name: string;
  iconColorHex: string;
  iconColorName: string;
  iconAssetPath?: string | null;
  iconAssetUrl?: string | null;
  displayOrder: number;
  isStaffRole: boolean;
  staffPanelRole?: string | null;
  description?: string | null;
}

export interface SocialMapleIcon {
  permanent: boolean;
  unequippable: boolean;
  colorHex: string;
  colorName: string;
  iconAssetPath?: string | null;
  iconAssetUrl?: string | null;
  source: string;
  roleId?: string | null;
  roleName?: string | null;
}

export interface SocialPlayerCard {
  minecraftUuid: string;
  username: string;
  skinUrl?: string | null;
  skinVariant: string;
  mapleVerified: boolean;
  rank?: string | null;
  primaryRole: SocialPrimaryRole;
  mapleIcon: SocialMapleIcon;
  maplePlusActive: boolean;
  equippedBadgeId?: string | null;
  equippedBadge?: SocialPlayerBadge | null;
}

export interface SocialPresence {
  minecraftUuid: string;
  status: SocialPresenceStatus | string;
  clientSurface?: SocialClientSurface | string | null;
  serverAddress?: string | null;
  lastSeenAtIso?: string | null;
  expiresAtIso?: string | null;
  hidden: boolean;
}

export interface SocialPrivacySettings {
  minecraftUuid: string;
  friendRequestsPolicy: FriendRequestsPolicy | string;
  presencePolicy: PresencePolicy | string;
  dmPolicy: DmPolicy | string;
  updatedAtIso?: string | null;
}

export interface SocialRelationship {
  targetUuid: string;
  status:
    | "self"
    | "none"
    | "friends"
    | "incoming_request"
    | "outgoing_request"
    | "blocked_by_viewer"
    | "blocked_by_target"
    | string;
  requestId?: string | null;
  canSendFriendRequest: boolean;
  canSendDirectMessage: boolean;
}

export interface SocialFriend {
  friendshipId: string;
  sinceIso: string;
  player: SocialPlayerCard;
  presence: SocialPresence;
}

export interface SocialFriendRequest {
  id: string;
  direction: "incoming" | "outgoing" | string;
  status: "pending" | "accepted" | "rejected" | "cancelled" | string;
  senderUuid: string;
  recipientUuid: string;
  createdAtIso: string;
  updatedAtIso: string;
  respondedAtIso?: string | null;
  player: SocialPlayerCard;
}

export interface SocialBlockEntry {
  blockedUuid: string;
  reason?: string | null;
  createdAtIso: string;
  player?: SocialPlayerCard | null;
}

export interface DmConversation {
  id: string;
  peerUuid: string;
  peer: SocialPlayerCard;
  peerPresence: SocialPresence;
  lastMessageId?: string | null;
  lastMessagePreview?: string | null;
  lastMessageAtIso?: string | null;
  unreadCount: number;
  lastReadMessageId?: string | null;
  lastReadAtIso?: string | null;
  canSendDirectMessage: boolean;
  dmDisabledReason?: string | null;
  createdAtIso: string;
  updatedAtIso: string;
}

export interface DmMessage {
  id: string;
  conversationId: string;
  senderUuid: string;
  recipientUuid: string;
  body: string;
  clientNonce?: string | null;
  createdAtIso: string;
  editedAtIso?: string | null;
  deletedAtIso?: string | null;
}

export interface DmMessagesPage {
  ok: boolean;
  conversationId: string;
  messages: DmMessage[];
  hasMore: boolean;
  prevCursor?: string | null;
  nextCursor?: string | null;
}

export type SocialEvent =
  | {
      type: "dm_message";
      occurredAtIso: string;
      conversationId: string;
      message: DmMessage;
    }
  | {
      type: "friend_request";
      occurredAtIso: string;
      requestId: string;
      status: string;
      senderUuid: string;
      recipientUuid: string;
    }
  | {
      type: "friendship_created";
      occurredAtIso: string;
      friendshipId: string;
      friendUuid: string;
    }
  | {
      type: "presence_update";
      occurredAtIso: string;
      presence: SocialPresence;
    };

export interface SocialEventsPollResponse {
  ok: boolean;
  afterIso?: string | null;
  cursorIso: string;
  serverTimeIso: string;
  hasMore: boolean;
  events: SocialEvent[];
}

export interface SocialReport {
  id: string;
  reporterUuid: string;
  reporterUsername?: string | null;
  reportedUuid: string;
  reportedUsername?: string | null;
  category: string;
  reason: string;
  conversationId?: string | null;
  messageId?: string | null;
  messageExcerpt?: string | null;
  status: string;
  reviewedByUserId?: string | null;
  reviewNote?: string | null;
  createdAtIso: string;
  updatedAtIso: string;
  resolvedAtIso?: string | null;
}

export interface FriendsListResponse {
  friends: SocialFriend[];
  count: number;
  /** Authoritative limit returned by Maple Website when provided (typically 100 for free accounts, null/omitted when unlimited). */
  limit?: number | null;
  maxFriends?: number | null;
  remaining?: number | null;
  isUnlimited?: boolean | null;
  maplePlusActive?: boolean | null;
}

export interface FriendRequestsResponse {
  incoming: SocialFriendRequest[];
  outgoing: SocialFriendRequest[];
}

export interface SendFriendRequestResponse {
  ok: boolean;
  action: "created" | "auto_accepted" | "already_pending" | string;
  request: SocialFriendRequest;
  friendship?: SocialFriend | null;
}

export interface RespondFriendRequestResponse {
  ok: boolean;
  action: "accepted" | "rejected" | string;
  requestId: string;
  friendship?: SocialFriend | null;
}

export interface CancelFriendRequestResponse {
  ok: boolean;
  cancelled: boolean;
  requestId: string;
}

export interface RemoveFriendResponse {
  ok: boolean;
  removed: boolean;
  targetUuid: string;
}

export interface BlocksListResponse {
  blocks: SocialBlockEntry[];
  count: number;
}

export interface BlockPlayerResponse {
  ok: boolean;
  blockedUuid: string;
  createdAtIso: string;
}

export interface UnblockPlayerResponse {
  ok: boolean;
  unblocked: boolean;
  targetUuid: string;
}

export interface PresenceHeartbeatResponse {
  ok: boolean;
  presence: SocialPresence;
}

export interface BatchPresenceResponse {
  presences: Record<string, SocialPresence>;
  items: SocialPresence[];
}

export interface ConversationsListResponse {
  conversations: DmConversation[];
}

export interface OpenConversationResponse {
  ok: boolean;
  created: boolean;
  conversation: DmConversation;
}

export interface SendDmResponse {
  ok: boolean;
  deduplicated: boolean;
  message: DmMessage;
}

export interface MarkReadResponse {
  ok: boolean;
  conversationId: string;
  lastReadMessageId?: string | null;
  lastReadAtIso?: string | null;
  unreadCount: number;
}


