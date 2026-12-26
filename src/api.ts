import { invoke, convertFileSrc } from "@tauri-apps/api/core";
import { listen, type UnlistenFn } from "@tauri-apps/api/event";
import { relaunch } from "@tauri-apps/plugin-process";

export type Loader = "vanilla" | "fabric" | "quilt" | "forge" | "neoforge";

export interface PackSource { projectId: string; versionId: string; title: string; versionNumber: string }

export interface LaunchProfile {
  id: string;
  name: string;
  jvmArgs: string;
  memoryMb?: number | null;
  javaPath?: string | null;
  disableShaders: boolean;
}

export interface Instance {
  id: string;
  name: string;
  mcVersion: string;
  loader: Loader;
  loaderVersion?: string | null;
  icon?: string | null;
  memoryMb?: number | null;
  jvmArgs: string;
  javaPath?: string | null;
  width?: number | null;
  height?: number | null;
  created: number;
  lastPlayed?: number | null;
  playSeconds: number;
  group?: string | null;
  pack?: PackSource | null;
  launchVersion?: string | null;
  launchProfiles?: LaunchProfile[];
  activeLaunchProfile?: string | null;
  /** Launch Horizon (Rust client) instead of Java. Vanilla only, on the version Horizon plays. */
  useHorizon?: boolean;
  useCairn?: boolean;
}

export interface InstanceView extends Instance { path: string; iconPath?: string | null; modCount: number; cover?: string | null }

export interface Settings {
  theme: "dark" | "light" | "system";
  defaultMemoryMb: number;
  defaultJvmArgs: string;
  defaultWidth: number;
  defaultHeight: number;
  javaOverrides: Record<string, string>;
  autoInstallJava: boolean;
  concurrentDownloads: number;
  hideOnLaunch: boolean;
  reduceMotion: boolean;
  reduceEffects: boolean;
  isolateGameEnv: boolean;
  gameEnv: Record<string, string>;
  discordRpc: boolean;
  discordShowInstance: boolean;
  discordAppId?: string;
  updateChannel: UpdateChannel;
  gamepadNav: boolean;
  /** Windows and Linux: system title bar instead of Cairn's own. Applies after a restart. */
  systemTitleBar: boolean;
  telemetryEnabled: boolean;
  crashReportsEnabled: boolean;
  privacyPromptAnswered: boolean;
  curseforgeApiKey?: string;
  cosmeticsUrl?: string;
}

export interface AppUpdate { version: string; currentVersion: string; notes: string | null; channel: string }
export type UpdateChannel = "stable" | "beta";
export interface AppInfo { version: string; dataDir: string; clientId: string; clientIdSource: string; authFlow: string; os: string }

export type ContentKind = "mods" | "resourcepacks" | "shaderpacks" | "datapacks";
export interface ContentItem {
  fileName: string; kind: ContentKind; enabled: boolean; title: string; version?: string | null;
  authors?: string | null; description?: string | null; icon?: string | null; projectId?: string | null; size: number;
}
export interface HorizonModItem {
  fileName: string;
  id: string;
  name: string;
  version?: string | null;
  description?: string | null;
  authors?: string | null;
  enabled: boolean;
  size: number;
  capabilities: string[];
}
export interface BundledHorizonMod {
  id: string;
  name: string;
  description: string;
  fileName: string;
}
export interface ContentHit {
  instanceId: string; instanceName: string; kind: ContentKind; fileName: string; title: string; projectId?: string | null;
}
export interface UpdateInfo {
  kind: ContentKind; fileName: string; title: string; icon?: string | null; projectId: string;
  currentVersion: string; newVersion: string; newVersionId: string;
  source: ContentSource;
}
/** An installed mod with no version for the instance's Minecraft version and loader. */
export interface NoVersion {
  kind: ContentKind; fileName: string; title: string; icon?: string | null; projectId: string;
  currentVersion: string; source: ContentSource;
}
export interface UpdateCheck { updates: UpdateInfo[]; noVersion: NoVersion[] }
export interface UpdateResult { updated: number; problems: { title: string; message: string }[] }

export type ContentSource = "modrinth" | "curseforge";

export interface InstallRoot { projectId: string; versionId?: string | null; soft?: boolean }
export interface MemoryPreset { id: string; label: string; mb: number }
export interface JvmPreset { id: string; label: string; detail: string; args: string }
export interface PerformanceAdvice {
  memory: { totalMb: number; maxSafeMb: number; recommendedMb: number; presets: MemoryPreset[] };
  jvm: JvmPreset[];
  currentJvm: string | null;
  pack: InstallRoot[];
}
export interface PlanCandidate {
  source: ContentSource;
  project: { id: string; slug: string; title: string; projectType: string; icon?: string | null; pageUrl?: string | null };
  versionId: string;
  versionNumber: string;
  fileName: string;
  url?: string | null;
  downloadPage?: string | null;
  size?: number | null;
}
export type PlanReason = { type: "requested" } | { type: "update"; from: string } | { type: "dependencyOf"; title: string };
export interface PlanItem { candidate: PlanCandidate; reason: PlanReason; replaces: string[]; optional: boolean }
export interface PlanNote { title: string; message: string }
export interface InstallPlan { items: PlanItem[]; skipped: PlanNote[]; problems: PlanNote[] }
export interface PendingDownload {
  projectId: string; fileId: string; title: string; versionNumber: string; fileName: string; folder: string;
  downloadPage: string; size?: number | null; icon?: string | null; replaces: string[];
}
export interface InstallResult { installed: { title: string; fileName: string }[]; pending: PendingDownload[] }
export interface PendingView { items: PendingDownload[]; watching: boolean; downloadsDir?: string | null }

export type Fix =
  | { type: "installMod"; modId: string; projectId?: string | null; source?: string | null }
  | { type: "enableMod"; file: string }
  | { type: "disableMod"; file: string }
  | { type: "setMemory"; mb: number }
  | { type: "useManagedJava" }
  | { type: "searchMod"; query: string }
  | { type: "manualDownloads" };
export type FixAction = Fix & { label: string };
export interface CompatIssue { key: string; severity: "error" | "warning"; title: string; detail: string; files: string[]; fixes: FixAction[] }
export interface CompatReport { issues: CompatIssue[]; pending: PendingDownload[]; mods: number }
export interface ManualPickup { instanceId: string; titles: string[]; remaining: number }
export interface World { folder: string; icon?: string | null; lastPlayed: number; size: number }
export interface ServerEntry { name: string; ip: string; icon?: string | null; acceptTextures?: number | null }
export interface FileEntry { name: string; path: string; modified: number; size: number }
export interface GameState { instanceId: string; state: "preparing" | "running" | "exited"; pid?: number | null; started: number; exitCode?: number | null; crashed?: boolean }
export interface PlaySession { started: number; ended: number; seconds: number; exitCode?: number | null; crashed: boolean; reason?: string | null; log?: string | null }
export interface InstanceStats { totalSeconds: number; sessions: number; crashes: number; longestSeconds: number; weekSeconds: number; days: number[]; recent: PlaySession[] }
export interface SharedCode { code: string; items: number; leftOut: string[] }
export interface ShareManifest { name: string; mc: string; loader: string; lv?: string | null; items: { s: "m" | "c"; p: string; v: string }[] }
/** A share code read back; `address` is set when it was an invite code (share code plus @server). */
export interface SharePreview extends ShareManifest { address?: string | null }

export interface InviteTarget { kind: "playit" | "lan" | "server" | "lanWorld"; label: string; address: string; max: number }
export interface InviteInfo { code: string; notes: string[] }
export interface DiscordStatus { enabled: boolean; connected: boolean; user?: string | null; error?: string | null; joinable: string[] }
export type DiscordEvent =
  | { kind: "join"; secret: string }
  | { kind: "joinRequest"; userId: string; username: string; avatarUrl?: string | null };
export interface InvitePack { source: "m" | "c"; project: string; version: string }
export interface Invite { address: string; mc: string; loader: string; lv?: string | null; fp?: string | null; pack?: InvitePack | null }
export type JoinStep =
  | { kind: "launch"; instance: { id: string; name: string } }
  | { kind: "installPack"; pack: InvitePack }
  | { kind: "rebuild" }
  | { kind: "create" }
  | { kind: "needCode" };
export interface JoinPlan { invite: Invite; step: JoinStep; name?: string | null }
export interface Friend {
  id: string;
  kind: "joinedYou" | "youJoined";
  name: string;
  userId?: string | null;
  avatarUrl?: string | null;
  instanceId: string;
  instanceName: string;
  secret?: string | null;
  code?: string | null;
  at: number;
}
export interface SharedImport { instance: InstanceView; installed: number; pending: PendingDownload[]; failed: string[] }
export interface CrashAnalysis { source: string | null; issues: CompatIssue[] }
export interface LogLine { instanceId: string; line: string; stream: string }
export interface TaskEvent { id: string; title: string; stage: string; done: number; total: number; state: "running" | "done" | "error"; error?: string | null }
export interface McVersion { id: string; type: string; url: string; releaseTime: string }
export interface LoaderVersion { version: string; stable: boolean }
export interface Account {
  id: string;
  kind: "microsoft" | "offline";
  username: string;
  uuid: string;
  skinUrl?: string | null;
  capeUrl?: string | null;
  skinModel?: string;
  added: number;
  active: boolean;
  needsSignIn: boolean;
}
export interface CapeOption { id: string; alias: string; url: string; active: boolean }
export interface SkinOption { id: string; url: string; model: string; active: boolean }
export interface AccountCosmetics { account: Account; capes: CapeOption[]; skins: SkinOption[] }
export interface JavaInstall { path: string; version: string; major: number; managed: boolean }

export interface SearchHit {
  project_id: string; slug: string; title: string; description: string; author: string; icon_url?: string | null;
  downloads: number; follows: number; project_type: string; categories: string[]; display_categories?: string[];
  versions: string[]; gallery?: string[]; featured_gallery?: string | null; date_modified: string; color?: number | null;
  /** Set on CurseForge hits only. */
  source?: ContentSource; page_url?: string | null; distribution?: boolean;
}
export interface CurseForgeSearch { query: string; projectType: string; gameVersion: string; loader: string; sort: string; offset: number; limit: number }
export interface SearchResult { hits: SearchHit[]; total_hits: number; offset: number; limit: number }

export interface ModrinthAppProfile {
  key: string;
  name: string;
  mcVersion: string;
  loader: string;
  loaderVersion?: string | null;
  path: string;
  iconPath?: string | null;
  sourceApp: string;
  created: number;
  lastPlayed?: number | null;
  playSeconds: number;
  memoryMb?: number | null;
  packProjectId?: string | null;
  packVersionId?: string | null;
}

export interface DepInfo {
  projectId?: string | null;
  versionId?: string | null;
  dependencyType: string;
  title?: string | null;
}

/** Shapes from the self-hosted cosmetics server (cosmetics-server/). */
export interface CosmeticsStats { online: number; peak: number; peakAt: number; total: number }
export interface CustomCape { hash: string; status: "pending" | "approved" | "rejected"; visible: boolean; frames: number; frameMs: number; url: string }
export interface CosmeticsMe {
  uuid: string; name: string; role: "player" | "staff" | "admin" | "banned";
  equipped: { cape: string | null; badge: string | null };
  customCape: CustomCape | null;
  unlocked: { capes: string[]; badges: string[] };
  moderation: "approval" | "instant";
}
export interface CosmeticsOverview { url: string | null; stats: CosmeticsStats | null; me: CosmeticsMe | null; error: string | null }
/** Cairn Client friends; status and activity come only from players running the mod. */
export interface CairnActivity { version: string; mode: "menu" | "singleplayer" | "multiplayer"; server: string | null }
export interface CairnFriend { uuid: string; name: string; since: number; status: "online" | "dnd" | "offline"; activity: CairnActivity | null }
export interface CairnPerson { uuid: string; name: string }
export interface SocialSettings { share: "full" | "game" | "status"; appearOffline: boolean; requests: "everyone" | "none"; dnd: boolean }
export interface CairnFriendList { friends: CairnFriend[]; incoming: CairnPerson[]; outgoing: CairnPerson[]; blocked: CairnPerson[]; settings: SocialSettings; reply?: { status?: string; name?: string } }
export type CairnFriendAction = "add" | "accept" | "decline" | "cancel" | "remove" | "block" | "unblock";

export interface LaunchOpts {
  world?: string | null;
  server?: string | null;
  profileId?: string | null;
}

export const api = {
  appInfo: () => invoke<AppInfo>("app_info"),
  getSettings: () => invoke<Settings>("get_settings"),
  saveSettings: (settings: Settings) => invoke<Settings>("save_settings", { settings }),

  listInstances: () => invoke<InstanceView[]>("list_instances"),
  getInstance: (id: string) => invoke<InstanceView>("get_instance", { id }),
  createInstance: (inst: Partial<Instance>) => invoke<InstanceView>("create_instance", { inst: { jvmArgs: "", created: 0, playSeconds: 0, launchProfiles: [], ...inst } }),
  updateInstance: (inst: Instance) => invoke<InstanceView>("update_instance", { inst }),
  deleteInstance: (id: string) => invoke<void>("delete_instance", { id }),
  duplicateInstance: (id: string) => invoke<InstanceView>("duplicate_instance", { id }),
  setInstanceIcon: (id: string, path: string | null) => invoke<InstanceView>("set_instance_icon", { id, path }),
  importMrpack: (path: string) => invoke<InstanceView>("import_mrpack", { path }),
  /** Modrinth `.mrpack` or CurseForge modpack `.zip` (format sniffed). */
  importModpack: (path: string) => invoke<InstanceView>("import_modpack", { path }),
  shareCode: (id: string) => invoke<SharedCode>("share_code", { id }),
  readShareCode: (code: string) => invoke<SharePreview>("read_share_code", { code }),
  importShareCode: (code: string) => invoke<SharedImport>("import_share_code", { code }),
  exportMrpack: (id: string, dest: string, extra: string[]) => invoke<string>("export_mrpack", { id, dest, extra }),
  listModrinthAppProfiles: () => invoke<ModrinthAppProfile[]>("list_modrinth_app_profiles"),
  importModrinthAppProfile: (key: string) => invoke<InstanceView>("import_modrinth_app_profile", { key }),
  backupInstance: (id: string, dest: string) => invoke<string>("backup_instance", { id, dest }),
  restoreInstanceBackup: (path: string) => invoke<InstanceView>("restore_instance_backup", { path }),
  searchLibraryContent: (query: string) => invoke<ContentHit[]>("search_library_content", { query }),

  listContent: (id: string, kind: ContentKind) => invoke<ContentItem[]>("list_content", { id, kind }),
  toggleContent: (id: string, kind: ContentKind, file: string) => invoke<string>("toggle_content", { id, kind, file }),
  removeContent: (id: string, kind: ContentKind, file: string) => invoke<void>("remove_content", { id, kind, file }),
  addContentFiles: (id: string, kind: ContentKind, files: string[]) => invoke<string[]>("add_content_files", { id, kind, files }),

  listHorizonMods: (id: string) => invoke<HorizonModItem[]>("list_horizon_mods", { id }),
  toggleHorizonMod: (id: string, modId: string) => invoke<boolean>("toggle_horizon_mod", { id, modId }),
  removeHorizonMod: (id: string, file: string) => invoke<void>("remove_horizon_mod", { id, file }),
  addHorizonModFiles: (id: string, files: string[]) => invoke<HorizonModItem[]>("add_horizon_mod_files", { id, files }),
  listBundledHorizonMods: () => invoke<BundledHorizonMod[]>("list_bundled_horizon_mods"),
  installBundledHorizonMod: (id: string, sampleId: string) => invoke<HorizonModItem>("install_bundled_horizon_mod", { id, sampleId }),
  installedProjects: (id: string) => invoke<string[]>("installed_projects", { id }),
  checkUpdates: (id: string) => invoke<UpdateCheck>("check_updates", { id }),
  applyUpdates: (id: string, updates: UpdateInfo[]) => invoke<UpdateResult>("apply_updates", { id, updates }),
  listWorlds: (id: string) => invoke<World[]>("list_worlds", { id }),
  listServers: (id: string) => invoke<ServerEntry[]>("list_servers", { id }),
  saveServers: (id: string, serversList: ServerEntry[]) => invoke<void>("save_servers", { id, serversList }),
  listScreenshots: (id: string) => invoke<FileEntry[]>("list_screenshots", { id }),
  listLogFiles: (id: string) => invoke<FileEntry[]>("list_log_files", { id }),
  readInstanceFile: (id: string, path: string) => invoke<string>("read_instance_file", { id, path }),

  launch: (id: string, opts?: LaunchOpts | string) => {
    const o: LaunchOpts = typeof opts === "string" ? { world: opts } : (opts ?? {});
    return invoke<void>("launch_instance", {
      id,
      world: o.world ?? null,
      server: o.server ?? null,
      profileId: o.profileId ?? null,
    });
  },
  kill: (id: string) => invoke<boolean>("kill_instance", { id }),
  gameStates: () => invoke<GameState[]>("game_states"),
  instanceStats: (id: string) => invoke<InstanceStats>("instance_stats", { id }),
  /** `log` is a path inside the instance; without it the last crash is used. */
  analyzeCrash: (id: string, log?: string) => invoke<CrashAnalysis>("analyze_crash", { id, log: log ?? null }),
  gameLog: (id: string) => invoke<string[]>("game_log", { id }),
  /** Uploads to mclo.gs; returns the public link. */
  shareLog: (content: string) => invoke<string>("share_log", { content }),
  texture: (url: string) => invoke<string>("texture", { url }),
  createShortcut: (id: string) => invoke<string>("create_shortcut", { id }),
  takeLaunchRequest: () => invoke<string | null>("take_launch_request"),
  installInstance: (id: string) => invoke<void>("install_instance", { id }),

  mcVersions: () => invoke<McVersion[]>("mc_versions"),
  /** Minecraft version the installed Horizon build plays. */
  horizonMcVersion: () => invoke<string>("horizon_mc_version"),
  /** Minecraft Wiki artwork for a game version (cover when no screenshot / pack art). */
  mcVersionArt: (version: string) => invoke<string | null>("mc_version_art", { version }),
  loaderVersions: (loader: Loader, mc: string) => invoke<LoaderVersion[]>("loader_versions", { loader, mc }),

  search: (params: { query: string; facets: string[][]; index: string; offset: number; limit: number }) => invoke<SearchResult>("modrinth_search", { params }),
  project: (id: string) => invoke<any>("modrinth_project", { id }),
  versions: (id: string, loaders: string[], gameVersions: string[]) => invoke<any[]>("modrinth_versions", { id, loaders, gameVersions }),
  tags: () => invoke<{ categories: any[]; loaders: any[]; gameVersions: any[] }>("modrinth_tags"),
  versionDeps: (versionId: string) => invoke<DepInfo[]>("modrinth_version_deps", { versionId }),
  installModpack: (projectId: string, versionId?: string | null) => invoke<InstanceView>("modrinth_install_modpack", { projectId, versionId: versionId ?? null }),

  /** Resolves required dependencies and conflicts without touching the instance. */
  planInstall: (instanceId: string, source: ContentSource, roots: InstallRoot[], includeOptional = false) =>
    invoke<InstallPlan>("plan_install", { instanceId, source, roots, includeOptional }),
  installContent: (instanceId: string, source: ContentSource, roots: InstallRoot[], includeOptional = false, allowProblems = false) =>
    invoke<InstallResult>("install_content", { instanceId, source, roots, includeOptional, allowProblems }),
  performanceAdvice: (id: string) => invoke<PerformanceAdvice>("performance_advice", { id }),
  checkCompat: (id: string) => invoke<CompatReport>("check_compat", { id }),
  applyFix: (id: string, fix: Fix) => invoke<string>("apply_fix", { id, fix }),
  pendingDownloads: (id: string) => invoke<PendingView>("pending_downloads", { id }),
  openManualDownload: (id: string, fileId?: string | null) => invoke<void>("open_manual_download", { id, fileId: fileId ?? null }),
  importManualDownload: (id: string, path: string) => invoke<string>("import_manual_download", { id, path }),
  dismissManualDownload: (id: string, fileId: string) => invoke<void>("dismiss_manual_download", { id, fileId }),

  curseforgeAvailable: () => invoke<boolean>("curseforge_available"),
  curseforgeSearch: (params: CurseForgeSearch) => invoke<SearchResult>("curseforge_search", { params }),
  curseforgeProject: (id: string) => invoke<any>("curseforge_project", { id }),
  curseforgeFiles: (id: string, gameVersion?: string | null, loader?: string | null) =>
    invoke<any[]>("curseforge_files", { id, gameVersion: gameVersion ?? null, loader: loader ?? null }),
  curseforgeInstallModpack: (projectId: string, fileId?: string | null) =>
    invoke<InstanceView>("curseforge_install_modpack", { projectId, fileId: fileId ?? null }),

  listAccounts: () => invoke<Account[]>("list_accounts"),
  setActiveAccount: (id: string) => invoke<Account[]>("set_active_account", { id }),
  removeAccount: (id: string) => invoke<Account[]>("remove_account", { id }),
  addOfflineAccount: (name: string) => invoke<Account[]>("add_offline_account", { name }),
  cosmeticsOverview: (id?: string) => invoke<CosmeticsOverview>("cosmetics_overview", { id }),
  cosmeticsUpload: (id: string | undefined, png: Uint8Array, frameMs: number) => invoke<CosmeticsMe>("cosmetics_upload", { id, png: Array.from(png), frameMs }),
  cosmeticsRemoveCape: (id?: string) => invoke<CosmeticsMe>("cosmetics_remove_cape", { id }),
  cairnFriends: () => invoke<CairnFriendList>("cairn_friends", {}),
  cairnFriendAction: (action: CairnFriendAction, target: string) => invoke<CairnFriendList>("cairn_friend_action", { action, target }),
  cairnSocialSettings: (patch: Partial<SocialSettings>) => invoke<SocialSettings>("cairn_social_settings", { patch }),
  cosmeticsCapeImage: (hash: string) => invoke<string>("cosmetics_cape_image", { hash }),
  accountCosmetics: (id: string) => invoke<AccountCosmetics>("account_cosmetics", { id }),
  setAccountCape: (id: string, capeId: string | null) => invoke<AccountCosmetics>("set_account_cape", { id, capeId }),
  setAccountSkin: (id: string, path: string, model: string) => invoke<AccountCosmetics>("set_account_skin", { id, path, model }),
  setAccountSkinFromHistory: (id: string, skinId: string) => invoke<AccountCosmetics>("set_account_skin_from_history", { id, skinId }),
  msaLogin: () => invoke<Account[] | null>("msa_login"),
  msaCancel: () => invoke<void>("msa_cancel"),

  listJava: () => invoke<JavaInstall[]>("list_java"),
  installJava: (major: number) => invoke<JavaInstall>("install_java", { major }),
  openDataPath: (path: string) => invoke<void>("open_data_path", { path }),

  serverInfo: (id: string) => invoke<ServerInfo>("server_info", { id }),
  serverPrepare: (id: string) => invoke<ServerSync>("server_prepare", { id }),
  serverAcceptEula: (id: string) => invoke<void>("server_accept_eula", { id }),
  serverSaveConfig: (id: string, config: ServerConfig) => invoke<ServerConfig>("server_save_config", { id, config }),
  serverStart: (id: string) => invoke<void>("server_start", { id }),
  serverStop: (id: string, force = false) => invoke<void>("server_stop", { id, force }),
  serverCommand: (id: string, line: string) => invoke<void>("server_command", { id, line }),
  serverLog: (id: string) => invoke<string[]>("server_log", { id }),
  playitStatus: () => invoke<PlayitStatus>("playit_status"),
  playitLink: () => invoke<PlayitStatus>("playit_link"),
  playitCancelLink: () => invoke<void>("playit_cancel_link"),
  playitStart: () => invoke<PlayitStatus>("playit_start"),
  playitStop: () => invoke<PlayitStatus>("playit_stop"),
  playitUnlink: () => invoke<PlayitStatus>("playit_unlink"),
  playitTunnels: () => invoke<PlayitTunnel[]>("playit_tunnels"),

  inviteTargets: (id: string) => invoke<InviteTarget[]>("invite_targets", { id }),
  /** Builds the invite code; with `discord` on, also makes the session joinable from Discord. */
  inviteEnable: (id: string, address: string, max: number, discord: boolean) => invoke<InviteInfo>("invite_enable", { id, address, max, discord }),
  inviteDisable: (id: string) => invoke<void>("invite_disable", { id }),
  discordStatus: () => invoke<DiscordStatus>("discord_status"),
  takeDiscordJoin: () => invoke<string | null>("discord_take_join"),
  discordReply: (userId: string, accept: boolean, username: string, avatarUrl?: string | null) =>
    invoke<Friend[]>("discord_reply", { userId, accept, username, avatarUrl: avatarUrl ?? null }),
  joinPlan: (from: { secret?: string; code?: string }) => invoke<JoinPlan>("join_plan", { secret: from.secret ?? null, code: from.code ?? null }),
  joinRecord: (from: { secret?: string; code?: string }, instanceId: string) =>
    invoke<Friend[]>("join_record", { secret: from.secret ?? null, code: from.code ?? null, instanceId }),
  friendsList: () => invoke<Friend[]>("friends_list"),
  friendsForget: (id: string) => invoke<Friend[]>("friends_forget", { id }),

  /** Checks the channel chosen in Settings. Null when up to date or the check failed. */
  checkForUpdate: async (): Promise<(AppUpdate & { downloadAndInstall: () => Promise<void> }) | null> => {
    try {
      const u = await invoke<AppUpdate | null>("app_update_check");
      return u && { ...u, downloadAndInstall: () => invoke<void>("app_update_install") };
    } catch {
      return null;
    }
  },
  relaunch,
};

export interface ServerConfig { port: number; memoryMb: number; maxPlayers: number; onlineMode: boolean; motd: string; lan: boolean }
export type ServerState = "starting" | "running" | "stopping" | "stopped";
export interface ServerInfo {
  dir: string;
  config: ServerConfig;
  prepared: boolean;
  /** Set up for a different Minecraft or loader version than the instance has now. */
  outdated: boolean;
  eula: boolean;
  state: ServerState;
  lanAddress?: string | null;
  clientOnly: string[];
}
export interface ServerSync { copied: number; removed: number; clientOnly: string[] }
export interface ServerStateEvent { instanceId: string; state: ServerState; exitCode?: number | null }
export interface ServerLogEvent { instanceId: string; lines: string[] }
export interface PlayitStatus { supported: boolean; installed: boolean; linked: boolean; running: boolean; claimUrl?: string | null }
export interface PlayitTunnel { name: string; address: string; kind: string; problem?: string | null }

export function on<T>(event: string, cb: (payload: T) => void): Promise<UnlistenFn> {
  return listen<T>(event, (e) => cb(e.payload));
}

export const fileSrc = (p?: string | null) => (p ? (p.startsWith("http") ? p : convertFileSrc(p)) : undefined);
