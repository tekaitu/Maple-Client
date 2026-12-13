import { invoke } from "@tauri-apps/api/core";
import { listen } from "@tauri-apps/api/event";
import { webFallback } from "./webFallback";
import type {
  OwnedCape,
  SkinEntry,
  SkinModel,
  AppInfo,
  AuthStatus,
  PlayerAppearance,
  DiscordPresence,
  DeviceCodeInfo,
  GameExit,
  GameFolder,
  GameLogChunk,
  GameInstallResult,
  GameProgress,
  GameStatus,
  InstanceSummary,
  InstanceView,
  InstanceContents,
  FabricLoaderOption,
  Profile,
  Diagnosis,
  UpdateCheck,
  InstallProgress,
  InstallResult,
  InstalledMod,
  InstalledPack,
  ModInspection,
  ModInstallReport,
  MrpackInspection,
  MrpackInstallResult,
  PackDetails,
  PackSearchResult,
  UploadOutcome,
  ModProvider,
  ModSearchResult,
  ModVersion,
  JavaDetectionRaw,
  JavaInstallRaw,
  LaunchResult,
  OptifineEdition,
  SaveOutcome,
  Settings,
  SettingsState,
  ServerIdentity,
  SystemInfo,
  VersionEntry,
  ServerStatus,
  CoreStatus,
  CoreUpdateOutcome,
  PerfPackStatus,
  PerfPackResult,
  MapleAccountSnapshot,
  MapleBackendBadge,
  MapleClientSessionInfo,
  MapleShardTransaction,
  MapleSyncedSettings,
  CosmeticsCatalogPayload,
  DmConversation,
  DmPolicy,
  FriendRequestsPolicy,
  PartnerServer,
  PlaytimeStats,
  PresencePolicy,
  PresenceStatus,
  SocialBlockEntry,
  SocialBlockedPlayerResult,
  SocialCancelledRequestResult,
  SocialClientSurface,
  SocialEventsPage,
  SocialFriendEntry,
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
  SocialReportCategory,
  SocialReportSubmitResult,
  SocialSendMessageResult,
  SocialUnblockedPlayerResult,
  DirectoryValidation,
  InstallerInspection,
  InstallerOptions,
  InstallerProgress,
  InstallerOutcome,
} from "./types";
import { SocialApiError, parseSocialError } from "../core/social";

export function errorMessage(e: unknown): string {
  return parseSocialError(e).message;
}

function insideTauri(): boolean {
  return typeof window !== "undefined" && "__TAURI_INTERNALS__" in window;
}

async function call<T>(command: string, args?: Record<string, unknown>, fallback?: () => Promise<T>): Promise<T> {
  if (!insideTauri()) {
    if (fallback) return fallback();
    throw new Error(
      "This page is not running inside the Maple Client desktop app, so system features are unavailable.",
    );
  }
  try {
    return await invoke<T>(command, args);
  } catch (e) {
    const parsed = parseSocialError(e);
    if (parsed.code || parsed.status || parsed.retryAfterSeconds) {
      throw new SocialApiError(parsed);
    }
    throw new Error(parsed.message);
  }
}

export const AUTH_CODE_EVENT = "auth-device-code";
export const GAME_PROGRESS_EVENT = "game-install-progress";
export const GAME_EXITED_EVENT = "game-exited";
export const GAME_SERVER_EVENT = "game-server-changed";
export const JAVA_INSTALL_PROGRESS_EVENT = "java-install-progress";
export const INSTALLER_PROGRESS_EVENT = "installer-progress";

export const api = {
  getAppInfo: () => call<AppInfo>("get_app_info", undefined, webFallback.getAppInfo),
  getSystemInfo: () => call<SystemInfo>("get_system_info", undefined, webFallback.getSystemInfo),
  detectJava: (configuredPath: string | null) =>
    call<JavaDetectionRaw>("detect_java", { configuredPath }, () => webFallback.detectJava(configuredPath)),
  inspectJava: (path: string) => call<JavaInstallRaw>("inspect_java", { path }, () => webFallback.inspectJava(path)),
  /** Installs a portable runtime; 8, 17 and 21 are supported. */
  installJava: (major = 21) => call<InstallResult>("install_java", { major }, () => webFallback.installJava(major)),
  cancelJavaInstall: () => call<boolean>("cancel_java_install", undefined, webFallback.cancelJavaInstall),
  /** Subscribe to installer progress. Resolves to an unsubscribe function. */
  onJavaInstallProgress: async (handler: (p: InstallProgress) => void): Promise<() => void> => {
    if (!insideTauri()) return webFallback.onJavaInstallProgress(handler);
    return listen<InstallProgress>(JAVA_INSTALL_PROGRESS_EVENT, (event) => handler(event.payload));
  },
  authStatus: () => call<AuthStatus>("auth_status", undefined, webFallback.authStatus),
  authRestore: () => call<AuthStatus>("auth_restore", undefined, webFallback.authRestore),
  authSignIn: () => call<AuthStatus>("auth_sign_in", undefined, webFallback.authSignIn),
  authSignInWindow: () => call<AuthStatus>("auth_sign_in_window", undefined, webFallback.authSignInWindow),
  authCancel: () => call<boolean>("auth_cancel", undefined, webFallback.authCancel),
  /** Makes another saved account active and renews its session. */
  authSwitch: (id: string) => call<AuthStatus>("auth_switch", { id }, () => webFallback.authSwitch(id)),
  /** Signs out one account, or the active one when no id is given. */
  authSignOut: (id?: string | null) =>
    call<AuthStatus>("auth_sign_out", { id: id ?? null }, () => webFallback.authSignOut()),
  openMicrosoftLink: (url: string) =>
    call<void>("open_microsoft_link", { url }, () => webFallback.openMicrosoftLink(url)),
  onAuthDeviceCode: async (handler: (info: DeviceCodeInfo) => void): Promise<() => void> => {
    if (!insideTauri()) return webFallback.onAuthDeviceCode(handler);
    return listen<DeviceCodeInfo>(AUTH_CODE_EVENT, (event) => handler(event.payload));
  },
  listInstances: () => call<InstanceSummary[]>("list_instances", undefined, webFallback.listInstances),
  /** Installed games with their own names, icons, Java, memory and folders. */
  listInstanceViews: () => call<InstanceView[]>("list_instance_views", undefined, webFallback.listInstanceViews),
  /** Overall playtime aggregated across all active and previously played instances. */
  getPlaytimeStats: () => call<PlaytimeStats>("get_playtime_stats", undefined, webFallback.getPlaytimeStats),
  instanceContents: (id: string) =>
    call<InstanceContents>("instance_contents", { id }, () => webFallback.instanceContents(id)),
  /** Saves one instance's settings; the previous file is kept as a backup. */
  saveInstance: (config: {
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
  }) => call<InstanceView>("save_instance", { config }, () => webFallback.saveInstance(config)),
  /** Lists official OptiFine downloads available for a classic Minecraft version (1.8-1.12). */
  listOptifineEditions: (minecraft: string) =>
    call<OptifineEdition[]>("list_optifine_editions", { minecraft }, () =>
      webFallback.listOptifineEditions(minecraft),
    ),
  /** Downloads and installs an OptiFine jar directly from optifine.net into one Vanilla instance. */
  downloadOptifine: (id: string, fileName?: string | null) =>
    call<InstanceView>("download_optifine", { id, fileName: fileName ?? null }, () =>
      webFallback.downloadOptifine(id, fileName),
    ),
  /**
   * Installs an OptiFine jar the person downloaded from optifine.net into one
   * Vanilla instance. The jar is checked on the Rust side before anything is
   * written, so a wrong file is refused with a message.
   */
  installOptifine: (id: string, fileName: string, dataBase64: string) =>
    call<InstanceView>("install_optifine", { id, fileName, dataBase64 }, () =>
      webFallback.installOptifine(id, fileName, dataBase64),
    ),
  /** Stops starting an instance through OptiFine; its jar is kept. */
  removeOptifine: (id: string) =>
    call<InstanceView>("remove_optifine", { id }, () => webFallback.removeOptifine(id)),
  cloneInstance: (id: string, name: string, copyData: boolean) =>
    call<InstanceView>("clone_instance", { id, name, copyData }, () =>
      webFallback.cloneInstance(id, name, copyData),
    ),
  deleteInstance: (id: string, deleteFiles: boolean) =>
    call<void>("delete_instance", { id, deleteFiles }, () => webFallback.deleteInstance(id, deleteFiles)),
  repairInstance: (id: string) =>
    call<GameInstallResult>("repair_instance", { id }, () => webFallback.repairInstance(id)),
  switchFabricLoader: (id: string, loaderVersion: string) =>
    call<GameInstallResult>("switch_fabric_loader", { id, loaderVersion }, () =>
      webFallback.switchFabricLoader(id, loaderVersion),
    ),
  fabricLoaderVersions: (version: string) =>
    call<FabricLoaderOption[]>("fabric_loader_versions", { version }, () =>
      webFallback.fabricLoaderVersions(version),
    ),
  gameStatus: (version: string, loader: string) =>
    call<GameStatus>("game_status", { version, loader }, () => webFallback.gameStatus(version, loader)),
  listGameVersions: () => call<string[]>("list_game_versions", undefined, webFallback.listGameVersions),
  /** Mojang's full list, including snapshots and releases this build cannot install. */
  listVersionCatalog: () =>
    call<VersionEntry[]>("list_game_version_catalog", undefined, webFallback.listVersionCatalog),
  installGame: (version: string, loader: string, loaderVersion: string | null = null) =>
    call<GameInstallResult>("install_game", { version, loader, loaderVersion }, () =>
      webFallback.installGame(version, loader, loaderVersion),
    ),
  cancelGameInstall: () => call<boolean>("cancel_game_install", undefined, webFallback.cancelGameInstall),
  launchGame: (
    javaPath: string,
    mode: "offline" | "microsoft",
    username: string | null,
    version: string,
    loader: string,
    profile?: string,
    instanceId?: string,
    /** Opens this server on start; the Servers page's Join uses it. */
    server?: string,
  ) =>
    call<LaunchResult>(
      "launch_game",
      {
        javaPath,
        mode,
        username,
        version,
        loader,
        profile: profile ?? null,
        instanceId: instanceId ?? null,
        server: server ?? null,
      },
      () => webFallback.launchGame(javaPath, mode, username, version, loader, profile, instanceId, server),
    ),
  /** The game's own Server List Ping, run by the launcher. */
  serverStatus: (address: string) =>
    call<ServerStatus>("server_status", { address }, () => webFallback.serverStatus(address)),
  /** Resolves dynamic server identity, directory recognition, and safe Discord branding metadata. */
  resolveServerIdentity: (address: string) =>
    call<ServerIdentity | null>("resolve_server_identity", { address }, () =>
      webFallback.resolveServerIdentity(address),
    ),
  listProfiles: () => call<Profile[]>("list_profiles", undefined, webFallback.listProfiles),
  createProfile: (name: string, version: string, loader: string) =>
    call<Profile>("create_profile", { name, version, loader }, () =>
      webFallback.createProfile(name, version, loader),
    ),
  deleteProfile: (id: string) => call<void>("delete_profile", { id }, () => webFallback.deleteProfile(id)),
  openCommunity: () => call<void>("open_community", undefined, webFallback.openCommunity),
  openGithub: () => call<void>("open_github", undefined, webFallback.openGithub),
  /** The Maple Client website, opened by the header's Subscribe button. */
  openWebsite: () => call<void>("open_website", undefined, webFallback.openWebsite),
  listSkins: () => call<SkinEntry[]>("list_skins", undefined, webFallback.listSkins),
  addSkinFile: (name: string, model: SkinModel, dataBase64: string) =>
    call<SkinEntry>("add_skin_file", { name, model, dataBase64 }, () =>
      webFallback.addSkinFile(name, model, dataBase64),
    ),
  addSkinPlayer: (player: string) =>
    call<SkinEntry>("add_skin_player", { player }, () => webFallback.addSkinPlayer(player)),
  addSkinUrl: (url: string, name: string, model: SkinModel) =>
    call<SkinEntry>("add_skin_url", { url, name, model }, () => webFallback.addSkinUrl(url, name, model)),
  setSkinModel: (id: string, model: SkinModel) =>
    call<SkinEntry>("set_skin_model", { id, model }, () => webFallback.setSkinModel(id, model)),
  removeSkin: (id: string) => call<void>("remove_skin", { id }, () => webFallback.removeSkin(id)),
  applySkin: (id: string) => call<void>("apply_skin", { id }, () => webFallback.applySkin(id)),
  playerSkin: (player: string) => call<string | null>("player_skin", { player }, () => webFallback.playerSkin(player)),
  /** Full skin, arm model and own cape of a player, as data addresses. */
  /** `force` bypasses the five-minute skin cache so Refresh really asks Mojang again. */
  playerAppearance: (player: string, force = false) =>
    call<PlayerAppearance>("player_appearance", { player, force }, () => webFallback.playerAppearance(player)),
  /** Every cape the signed-in account owns, read from Minecraft's own profile. */
  accountCapes: () => call<OwnedCape[]>("account_capes", undefined, webFallback.accountCapes),
  quitApp: () => call<void>("quit_app", undefined, webFallback.quitApp),
  curseforgeAvailable: () => call<boolean>("curseforge_available", undefined, webFallback.curseforgeAvailable),
  searchMods: (
    provider: ModProvider,
    query: string,
    version: string,
    offset: number,
    category?: string,
    sort?: string,
  ) =>
    call<ModSearchResult>(
      "search_mods",
      { provider, query, version, offset, category: category ?? null, sort: sort ?? null },
      () => webFallback.searchMods(provider, query, version, offset, category, sort),
    ),
  installMod: (provider: ModProvider, id: string, version: string, profile?: string) =>
    call<ModInstallReport>(
      "install_mod",
      { provider, id, version, profile: profile ?? null },
      () => webFallback.installMod(provider, id, version, profile),
    ),
  listMods: (version: string, profile?: string) =>
    call<InstalledMod[]>("list_mods", { version, profile: profile ?? null }, () =>
      webFallback.listMods(version, profile),
    ),
  /** Every published version of one mod for a Minecraft version (`kind` is "shader" for shaders). */
  modVersions: (project: string, version: string, kind: "mod" | "shader" = "mod") =>
    call<ModVersion[]>("mod_versions", { project, version, kind }, () =>
      webFallback.modVersions(project, version, kind),
    ),
  /** Every published version of one project across all Minecraft versions and loaders. */
  allModVersions: (project: string) =>
    call<ModVersion[]>("all_mod_versions", { project }, () => webFallback.allModVersions(project)),
  /** Installs one chosen version, replacing `replace` (the older copy of the same mod). */
  installModVersion: (id: string, versionId: string, version: string, profile?: string, replace: string[] = []) =>
    call<ModInstallReport>(
      "install_mod_version",
      { id, versionId, version, profile: profile ?? null, replace },
      () => webFallback.installModVersion(id, versionId, version, profile, replace),
    ),
  /** Modrinth's shader projects (Iris/OptiFine draws them; they are not Fabric mods). */
  searchShaders: (query: string, version: string, offset: number, sort?: string) =>
    call<ModSearchResult>("search_shaders", { query, version, offset, sort: sort ?? null }, () =>
      webFallback.searchShaders(query, version, offset, sort),
    ),
  installShader: (id: string, version: string, profile?: string) =>
    call<string>("install_shader", { id, version, profile: profile ?? null }, () =>
      webFallback.installShader(id, version, profile),
    ),
  setModEnabled: (version: string, fileName: string, enabled: boolean, profile?: string) =>
    call<string>(
      "set_mod_enabled",
      { version, fileName, enabled, profile: profile ?? null },
      () => webFallback.setModEnabled(version, fileName, enabled, profile),
    ),
  removeMod: (version: string, fileName: string, profile?: string) =>
    call<void>("remove_mod", { version, fileName, profile: profile ?? null }, () =>
      webFallback.removeMod(version, fileName, profile),
    ),
  /** Reads a chosen mod jar without writing anything. */
  inspectModFile: (fileName: string, dataBase64: string, version: string, profile?: string) =>
    call<ModInspection>(
      "inspect_mod_file",
      { fileName, dataBase64, version, profile: profile ?? null },
      () => webFallback.inspectModFile(fileName, dataBase64, version),
    ),
  /** Installs one chosen mod jar; `overwrite` must be a confirmed choice. */
  installUploadedMod: (
    fileName: string,
    dataBase64: string,
    version: string,
    profile: string | undefined,
    overwrite: boolean,
  ) =>
    call<UploadOutcome>(
      "install_uploaded_mod",
      {
        fileName,
        dataBase64,
        version,
        profile: profile ?? null,
        overwrite,
      },
      () => webFallback.installUploadedMod(fileName, dataBase64, version, profile, overwrite),
    ),
  /** Inspects a chosen `.mrpack` modpack archive without installing or writing files. */
  inspectMrpack: (fileName: string, dataBase64: string) =>
    call<MrpackInspection>(
      "inspect_mrpack",
      { fileName, dataBase64 },
      () => webFallback.inspectMrpack(fileName, dataBase64),
    ),
  /** Installs a `.mrpack` modpack archive into a new dedicated instance. */
  installMrpack: (fileName: string, dataBase64: string, name?: string | null, icon?: number | null) =>
    call<MrpackInstallResult>(
      "install_mrpack",
      { fileName, dataBase64, name: name ?? null, icon: icon ?? null },
      () => webFallback.installMrpack(fileName, dataBase64, name ?? null, icon ?? null),
    ),
  searchResourcePacks: (
    provider: ModProvider,
    query: string,
    version: string,
    offset: number,
    resolution?: string,
    sort?: string,
  ) =>
    call<PackSearchResult>(
      "search_resource_packs",
      {
        provider,
        query,
        version,
        offset,
        resolution: resolution ?? null,
        sort: sort ?? null,
      },
      () => webFallback.searchResourcePacks(provider, query, version, offset, resolution, sort),
    ),
  resourcePackDetails: (provider: ModProvider, id: string, version: string) =>
    call<PackDetails>("resource_pack_details", { provider, id, version }, () =>
      webFallback.resourcePackDetails(provider, id, version),
    ),
  installResourcePack: (provider: ModProvider, id: string, version: string, profile?: string) =>
    call<InstalledPack>(
      "install_resource_pack",
      { provider, id, version, profile: profile ?? null },
      () => webFallback.installResourcePack(provider, id, version, profile),
    ),
  listResourcePacks: (version: string, profile?: string) =>
    call<InstalledPack[]>("list_resource_packs", { version, profile: profile ?? null }, () =>
      webFallback.listResourcePacks(version, profile),
    ),
  setResourcePackEnabled: (version: string, fileName: string, enabled: boolean, profile?: string) =>
    call<boolean>(
      "set_resource_pack_enabled",
      { version, fileName, enabled, profile: profile ?? null },
      () => webFallback.setResourcePackEnabled(version, fileName, enabled, profile),
    ),
  removeResourcePack: (version: string, fileName: string, profile?: string) =>
    call<void>(
      "remove_resource_pack",
      { version, fileName, profile: profile ?? null },
      () => webFallback.removeResourcePack(version, fileName, profile),
    ),
  stopGame: () => call<boolean>("stop_game", undefined, webFallback.stopGame),
  readGameLog: (offset: number) =>
    call<GameLogChunk>("read_game_log", { offset }, () => webFallback.readGameLog(offset)),
  openGameFolder: (kind: GameFolder) =>
    call<void>("open_game_folder", { kind }, () => webFallback.openGameFolder(kind)),
  /** Opens one instance's own game folder. */
  openInstanceFolder: (id: string) =>
    call<void>("open_instance_folder", { id }, () => webFallback.openInstanceFolder(id)),
  /** Reads the log end and crash report and explains the most likely cause. */
  diagnoseCrash: (input: {
    logTail: string;
    report: string | null;
    version: string;
    loader: string;
    javaMajor: number | null;
    instanceId: string | null;
  }) => call<Diagnosis>("diagnose_crash", input, webFallback.diagnoseCrash),
  /** The newest official launcher release, compared with this build. */
  checkForUpdates: () => call<UpdateCheck>("check_for_updates", undefined, webFallback.checkForUpdates),
  openUpdatePage: (url: string) =>
    call<void>("open_update_page", { url }, () => webFallback.openUpdatePage(url)),
  onGameProgress: async (handler: (p: GameProgress) => void): Promise<() => void> => {
    if (!insideTauri()) return webFallback.onGameProgress(handler);
    return listen<GameProgress>(GAME_PROGRESS_EVENT, (event) => handler(event.payload));
  },
  onGameExited: async (handler: (e: GameExit) => void): Promise<() => void> => {
    if (!insideTauri()) return webFallback.onGameExited(handler);
    return listen<GameExit>(GAME_EXITED_EVENT, (event) => handler(event.payload));
  },
  onGameServerChanged: async (handler: (serverAddress: string | null) => void): Promise<() => void> => {
    if (!insideTauri()) return webFallback.onGameServerChanged(handler);
    return listen<string | null>(GAME_SERVER_EVENT, (event) => handler(event.payload));
  },
  /** Resolves to "shown", "notConfigured" or "discordClosed". */
  discordSetPresence: (presence: DiscordPresence) =>
    call<string>("discord_set_presence", { presence }, webFallback.discordSetPresence),
  discordClearPresence: () => call<void>("discord_clear_presence", undefined, webFallback.discordClearPresence),
  discordAvailable: () => call<boolean>("discord_available", undefined, webFallback.discordAvailable),
  loadSettings: () => call<SettingsState>("load_settings", undefined, webFallback.loadSettings),
  saveSettings: (settings: Settings) =>
    call<SaveOutcome>("save_settings", { settings }, () => webFallback.saveSettings(settings)),
  resetSettings: () => call<SettingsState>("reset_settings", undefined, webFallback.resetSettings),

  mapleCoreStatus: (version: string, profile?: string) =>
    call<CoreStatus>("maple_core_status", { version, profile: profile ?? null }, () =>
      webFallback.mapleCoreStatus(version),
    ),
  repairMapleCore: (version: string, profile?: string) =>
    call<CoreStatus>("repair_maple_core", { version, profile: profile ?? null }, () =>
      webFallback.repairMapleCore(version),
    ),
  checkCoreUpdate: (version: string) =>
    call<CoreUpdateOutcome>("check_core_update", { version }, () => webFallback.checkCoreUpdate()),

  perfPackStatus: (version: string, loader: string, profile?: string, javaMajor?: number | null) =>
    call<PerfPackStatus>(
      "perf_pack_status",
      { version, loader, profile: profile ?? null, javaMajor: javaMajor ?? null },
      () => webFallback.perfPackStatus(version, loader, profile, javaMajor),
    ),
  installPerfPack: (version: string, loader: string, profile?: string, javaMajor?: number | null) =>
    call<PerfPackResult>(
      "install_perf_pack",
      { version, loader, profile: profile ?? null, javaMajor: javaMajor ?? null },
      () => webFallback.installPerfPack(version, loader, profile, javaMajor),
    ),
  removePerfPack: (version: string, loader: string, profile?: string, javaMajor?: number | null) =>
    call<PerfPackResult>(
      "remove_perf_pack",
      { version, loader, profile: profile ?? null, javaMajor: javaMajor ?? null },
      () => webFallback.removePerfPack(version, loader, profile, javaMajor),
    ),

  mapleAccountStatus: () =>
    call<MapleAccountSnapshot>("maple_account_status", undefined, webFallback.mapleAccountStatus),
  mapleRestoreAccount: () =>
    call<MapleAccountSnapshot>("maple_restore_account", undefined, webFallback.mapleRestoreAccount),
  mapleSignInWithMinecraft: () =>
    call<MapleAccountSnapshot>("maple_sign_in_with_minecraft", undefined, webFallback.mapleSignInWithMinecraft),
  maplePkceSignIn: () =>
    call<MapleAccountSnapshot>("maple_pkce_sign_in", undefined, webFallback.maplePkceSignIn),
  maplePkceCancel: () =>
    call<boolean>("maple_pkce_cancel", undefined, webFallback.maplePkceCancel),
  mapleSignIn: (code: string) =>
    call<MapleAccountSnapshot>("maple_sign_in", { code }, () => webFallback.mapleSignIn(code)),
  mapleSignOut: () =>
    call<MapleAccountSnapshot>("maple_sign_out", undefined, webFallback.mapleSignOut),
  mapleSyncAccount: () =>
    call<MapleAccountSnapshot>("maple_sync_account", undefined, webFallback.mapleSyncAccount),
  mapleVerifyMinecraft: () =>
    call<MapleAccountSnapshot>("maple_verify_minecraft", undefined, webFallback.mapleVerifyMinecraft),
  mapleStartDiscordLink: () =>
    call<string>("maple_start_discord_link", undefined, webFallback.mapleStartDiscordLink),
  mapleTransactions: () =>
    call<MapleShardTransaction[]>("maple_transactions", undefined, webFallback.mapleTransactions),
  mapleSessions: () =>
    call<MapleClientSessionInfo[]>("maple_sessions", undefined, webFallback.mapleSessions),
  mapleRevokeSession: (sessionId: string) =>
    call<number>("maple_revoke_session", { sessionId }, () => webFallback.mapleRevokeSession(sessionId)),
  mapleRefreshCosmetics: () =>
    call<MapleAccountSnapshot>("maple_refresh_cosmetics", undefined, webFallback.mapleRefreshCosmetics),
  mapleCosmeticsCatalog: () =>
    call<CosmeticsCatalogPayload>("maple_cosmetics_catalog", undefined, webFallback.mapleCosmeticsCatalog),
  mapleEquipCosmetic: (cosmeticId: string, equipped: boolean) =>
    call<MapleAccountSnapshot>(
      "maple_equip_cosmetic",
      { cosmeticId, equipped },
      () => webFallback.mapleEquipCosmetic(cosmeticId, equipped),
    ),
  mapleEquippedBadge: () =>
    call<MapleBackendBadge | null>("maple_equipped_badge", undefined, webFallback.mapleEquippedBadge),
  mapleEquipBadge: (badgeId: string | null) =>
    call<MapleAccountSnapshot>(
      "maple_equip_badge",
      { badgeId },
      () => webFallback.mapleEquipBadge(badgeId),
    ),
  mapleReportPartnerParticipation: (partnerIdOrAddress: string) =>
    call<MapleAccountSnapshot>(
      "maple_report_partner_participation",
      { partnerIdOrAddress },
      () => webFallback.mapleReportPartnerParticipation(partnerIdOrAddress),
    ),
  fetchPartnerServers: () =>
    call<PartnerServer[]>("fetch_partner_servers", undefined, webFallback.fetchPartnerServers),
  mapleLauncherSettings: () =>
    call<MapleSyncedSettings>("maple_launcher_settings", undefined, webFallback.mapleLauncherSettings),
  mapleSyncSettings: () =>
    call<MapleAccountSnapshot>("maple_sync_settings", undefined, webFallback.mapleSyncSettings),
  mapleFetchVerifiedCosmeticAsset: (
    assetUrl: string,
    expectedSha256?: string | null,
    kind?: "bbmodel" | "png" | null,
  ) =>
    call<string>(
      "maple_fetch_verified_cosmetic_asset",
      { assetUrl, expectedSha256: expectedSha256 ?? null, kind: kind ?? null },
      () => webFallback.mapleFetchVerifiedCosmeticAsset(assetUrl, expectedSha256, kind),
    ),

  mapleSocialSearchPlayers: (query: string, limit?: number) =>
    call<SocialPlayerCard[]>(
      "maple_social_search_players",
      { query, limit: limit ?? null },
      () => webFallback.mapleSocialSearchPlayers(query, limit),
    ),
  mapleSocialRelationship: (targetUuid: string) =>
    call<SocialRelationship>(
      "maple_social_relationship",
      { targetUuid },
      () => webFallback.mapleSocialRelationship(targetUuid),
    ),
  mapleSocialFriends: () =>
    call<SocialFriendEntry[]>("maple_social_friends", undefined, webFallback.mapleSocialFriends),
  mapleSocialFriendRequests: () =>
    call<SocialFriendRequestsList>(
      "maple_social_friend_requests",
      undefined,
      webFallback.mapleSocialFriendRequests,
    ),
  mapleSocialSendFriendRequest: (input: { targetUuid?: string | null; targetUsername?: string | null }) =>
    call<SocialFriendRequestMutationResult>(
      "maple_social_send_friend_request",
      { targetUuid: input.targetUuid ?? null, targetUsername: input.targetUsername ?? null },
      () => webFallback.mapleSocialSendFriendRequest(input),
    ),
  mapleSocialAcceptFriendRequest: (requestId: string) =>
    call<SocialFriendRequestMutationResult>(
      "maple_social_accept_friend_request",
      { requestId },
      () => webFallback.mapleSocialAcceptFriendRequest(requestId),
    ),
  mapleSocialRejectFriendRequest: (requestId: string) =>
    call<SocialFriendRequestMutationResult>(
      "maple_social_reject_friend_request",
      { requestId },
      () => webFallback.mapleSocialRejectFriendRequest(requestId),
    ),
  mapleSocialCancelFriendRequest: (requestId: string) =>
    call<SocialCancelledRequestResult>(
      "maple_social_cancel_friend_request",
      { requestId },
      () => webFallback.mapleSocialCancelFriendRequest(requestId),
    ),
  mapleSocialRemoveFriend: (targetUuid: string) =>
    call<SocialRemovedFriendResult>(
      "maple_social_remove_friend",
      { targetUuid },
      () => webFallback.mapleSocialRemoveFriend(targetUuid),
    ),
  mapleSocialBlocks: () =>
    call<SocialBlockEntry[]>("maple_social_blocks", undefined, webFallback.mapleSocialBlocks),
  mapleSocialBlockPlayer: (input: {
    targetUuid?: string | null;
    targetUsername?: string | null;
    reason?: string | null;
  }) =>
    call<SocialBlockedPlayerResult>(
      "maple_social_block_player",
      {
        targetUuid: input.targetUuid ?? null,
        targetUsername: input.targetUsername ?? null,
        reason: input.reason ?? null,
      },
      () => webFallback.mapleSocialBlockPlayer(input),
    ),
  mapleSocialUnblockPlayer: (targetUuid: string) =>
    call<SocialUnblockedPlayerResult>(
      "maple_social_unblock_player",
      { targetUuid },
      () => webFallback.mapleSocialUnblockPlayer(targetUuid),
    ),
  mapleSocialHeartbeat: (input?: {
    status?: PresenceStatus | null;
    clientSurface?: SocialClientSurface | null;
    serverAddress?: string | null;
  }) =>
    call<SocialPresence>(
      "maple_social_heartbeat",
      {
        status: input?.status ?? null,
        clientSurface: input?.clientSurface ?? null,
        serverAddress: input?.serverAddress ?? null,
      },
      () => webFallback.mapleSocialHeartbeat(input),
    ),
  mapleSocialPresence: (uuids: string[]) =>
    call<SocialPresenceBatch>("maple_social_presence", { uuids }, () =>
      webFallback.mapleSocialPresence(uuids),
    ),
  mapleSocialConversations: (limit?: number) =>
    call<DmConversation[]>(
      "maple_social_conversations",
      { limit: limit ?? null },
      () => webFallback.mapleSocialConversations(limit),
    ),
  mapleSocialOpenConversation: (input: { peerUuid?: string | null; peerUsername?: string | null }) =>
    call<SocialOpenConversationResult>(
      "maple_social_open_conversation",
      { peerUuid: input.peerUuid ?? null, peerUsername: input.peerUsername ?? null },
      () => webFallback.mapleSocialOpenConversation(input),
    ),
  mapleSocialMessages: (
    conversationId: string,
    opts?: { before?: string | null; after?: string | null; limit?: number },
  ) =>
    call<SocialMessagesPage>(
      "maple_social_messages",
      {
        conversationId,
        before: opts?.before ?? null,
        after: opts?.after ?? null,
        limit: opts?.limit ?? null,
      },
      () => webFallback.mapleSocialMessages(conversationId, opts),
    ),
  mapleSocialSendMessage: (conversationId: string, body: string, clientNonce?: string | null) =>
    call<SocialSendMessageResult>(
      "maple_social_send_message",
      { conversationId, body, clientNonce: clientNonce ?? null },
      () => webFallback.mapleSocialSendMessage(conversationId, body, clientNonce),
    ),
  mapleSocialMarkRead: (conversationId: string, lastReadMessageId?: string | null) =>
    call<SocialReadResult>(
      "maple_social_mark_read",
      { conversationId, lastReadMessageId: lastReadMessageId ?? null },
      () => webFallback.mapleSocialMarkRead(conversationId, lastReadMessageId),
    ),
  mapleSocialEvents: (afterIso?: string | null, limit?: number) =>
    call<SocialEventsPage>(
      "maple_social_events",
      { afterIso: afterIso ?? null, limit: limit ?? null },
      () => webFallback.mapleSocialEvents(afterIso, limit),
    ),
  mapleSocialGetPrivacy: () =>
    call<SocialPrivacySettings>(
      "maple_social_get_privacy",
      undefined,
      webFallback.mapleSocialGetPrivacy,
    ),
  mapleSocialUpdatePrivacy: (input: {
    friendRequestsPolicy?: FriendRequestsPolicy | null;
    presencePolicy?: PresencePolicy | null;
    dmPolicy?: DmPolicy | null;
  }) =>
    call<SocialPrivacySettings>(
      "maple_social_update_privacy",
      {
        friendRequestsPolicy: input.friendRequestsPolicy ?? null,
        presencePolicy: input.presencePolicy ?? null,
        dmPolicy: input.dmPolicy ?? null,
      },
      () => webFallback.mapleSocialUpdatePrivacy(input),
    ),
  mapleSocialSubmitReport: (input: {
    reportedUuid?: string | null;
    reportedUsername?: string | null;
    category: SocialReportCategory;
    reason: string;
    conversationId?: string | null;
    messageId?: string | null;
  }) =>
    call<SocialReportSubmitResult>(
      "maple_social_submit_report",
      {
        reportedUuid: input.reportedUuid ?? null,
        reportedUsername: input.reportedUsername ?? null,
        category: input.category,
        reason: input.reason,
        conversationId: input.conversationId ?? null,
        messageId: input.messageId ?? null,
      },
      () => webFallback.mapleSocialSubmitReport(input),
    ),

  validateDirectory: (path: string) =>
    call<DirectoryValidation>("validate_directory", { path }, () => webFallback.validateDirectory(path)),
  installerInspect: (targetDir?: string | null) =>
    call<InstallerInspection>("installer_inspect", { targetDir: targetDir ?? null }, () =>
      webFallback.installerInspect(targetDir ?? null),
    ),
  installerRun: (options: InstallerOptions) =>
    call<InstallerOutcome>("installer_run", { options }, () => webFallback.installerRun(options)),
  installerCancel: () => call<boolean>("installer_cancel", undefined, webFallback.installerCancel),
  installerLaunch: (executablePath: string) =>
    call<void>("installer_launch", { executablePath }, () => webFallback.installerLaunch(executablePath)),
  onInstallerProgress: async (handler: (p: InstallerProgress) => void): Promise<() => void> => {
    if (!insideTauri()) return webFallback.onInstallerProgress(handler);
    return listen<InstallerProgress>(INSTALLER_PROGRESS_EVENT, (event) => handler(event.payload));
  },
};
