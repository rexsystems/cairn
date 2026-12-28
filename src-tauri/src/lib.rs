pub mod accounts;
pub mod app_update;
pub mod backup;
pub mod cairn_client;
pub mod compat;
pub mod content;
pub mod cosmetics;
pub mod crash;
pub mod crashlog;
pub mod msa_client;
pub mod curseforge;
pub mod deps;
pub mod discord;
pub mod discord_ipc;
pub mod discord_register;
pub mod fixes;
pub mod friends;
pub mod game;
pub mod horizon;
pub mod horizon_mods;
pub mod hosting;
pub mod instance;
pub mod invite;
pub mod java;
pub mod loaders;
pub mod logparse;
pub mod manual;
pub mod mc;
pub mod mclogs;
pub mod modmeta;
pub mod modrinth;
pub mod modrinth_app;
pub mod net;
pub mod party;
pub mod paths;
pub mod textures;
pub mod perf;
pub mod playit;
pub mod prism;
pub mod servers;
pub mod settings;
pub mod share;
pub mod stats;
pub mod shortcuts;
pub mod tasks;
pub mod telemetry;
pub mod usage_count;
pub mod util;
pub mod versioning;
pub mod version_art;

use accounts::AccountsFile;
use instance::Instance;
use paths::Paths;
use serde::Serialize;
use serde_json::{json, Value};
use settings::Settings;
use util::LockExt;
use std::collections::HashMap;
use std::path::{Path, PathBuf};
use std::sync::atomic::{AtomicBool, Ordering};
use std::sync::{Arc, Mutex};
use tasks::Task;
use tauri::{AppHandle, Emitter, Manager, State};

pub struct AppState {
    paths: Paths,
    games: Arc<game::Games>,
    sign_ins: Mutex<HashMap<String, Arc<AtomicBool>>>,
    accounts_lock: tokio::sync::Mutex<()>,
    pending_update: app_update::Pending,
    /// Instance from `--launch <id>` on a cold start, until the UI picks it up.
    launch_request: Mutex<Option<String>>,
}

type R<T> = Result<T, String>;
fn e<E: std::fmt::Display>(err: E) -> String {
    format!("{err:#}")
}
fn ea(err: anyhow::Error) -> String {
    format!("{err:#}")
}

#[tauri::command]
async fn mc_version_art(version: String) -> Option<String> {
    version_art::image_url(&version).await
}

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
struct AppInfo {
    version: String,
    data_dir: String,
    client_id: String,
    client_id_source: String,
    auth_flow: String,
    os: String,
}

#[tauri::command]
fn app_info(state: State<AppState>) -> AppInfo {
    let client = accounts::MsaClient::resolve();
    AppInfo {
        version: env!("CARGO_PKG_VERSION").into(),
        data_dir: state.paths.root.to_string_lossy().into(),
        auth_flow: client.flow.into(),
        client_id: client.id,
        client_id_source: client.source.into(),
        os: mc::rules::os_name().into(),
    }
}

/// The system draws the title bar on macOS (traffic lights), or when the user asks for it.
/// Otherwise Cairn draws its own bar (WindowBar.tsx) and the window has no system frame.
fn wants_system_title_bar(os: &str, settings: &Settings) -> bool {
    os == "osx" || settings.system_title_bar
}

/// Creates the main window with its decorations decided up front. Turning decorations off
/// after the window is shown does not work on Wayland: KDE and other compositors keep their
/// own title bar, so Linux ended up with two. GTK only asks for client-side decorations
/// when the window is created without them.
fn create_main_window(app: &tauri::App, settings: &Settings) -> tauri::Result<()> {
    let Some(mut config) = app.config().app.windows.iter().find(|w| w.label == "main").cloned() else {
        return Err(tauri::Error::WindowNotFound);
    };
    config.decorations = wants_system_title_bar(mc::rules::os_name(), settings);
    tauri::WebviewWindowBuilder::from_config(app.handle(), &config)?.build()?;
    Ok(())
}

#[tauri::command(async)]
fn get_settings(state: State<AppState>) -> Settings {
    Settings::load(&state.paths.settings_file())
}

#[tauri::command(async)]
fn save_settings(state: State<AppState>, settings: Settings) -> R<Settings> {
    let mut s = settings;
    s.concurrent_downloads = s.concurrent_downloads.clamp(1, 64);
    s.default_memory_mb = s.default_memory_mb.clamp(512, 65536);
    s.cosmetics_url = s.cosmetics_url.trim().to_owned();
    if !s.cosmetics_url.is_empty() {
        s.cosmetics_url = cosmetics::normalize_url(&s.cosmetics_url).ok_or("The cosmetics server must be an https:// address (http only for localhost).")?;
    }
    s.save(&state.paths.settings_file()).map_err(ea)?;
    crash::set_allowed(s.crash_reports_allowed());
    discord::configure(discord::Options::from_settings(&s));
    Ok(s)
}

// Instances

#[tauri::command(async)]
fn list_instances(state: State<AppState>) -> Vec<instance::InstanceView> {
    instance::list(&state.paths).into_iter().map(|i| instance::view(&state.paths, i)).collect()
}

#[tauri::command(async)]
fn get_instance(state: State<AppState>, id: String) -> R<instance::InstanceView> {
    Ok(instance::view(&state.paths, instance::get(&state.paths, &id).map_err(ea)?))
}

#[tauri::command(async)]
fn create_instance(state: State<AppState>, inst: Instance) -> R<instance::InstanceView> {
    let created = instance::create(&state.paths, inst).map_err(ea)?;
    telemetry::spawn(
        state.paths.settings_file(),
        "instance_create",
        serde_json::json!({
            "loader": created.loader,
            "mc_version": created.mc_version,
        }),
    );
    Ok(instance::view(&state.paths, created))
}

/// Minecraft version the installed Horizon build plays (Horizon instances must use it).
#[tauri::command]
fn horizon_mc_version() -> String {
    instance::horizon_mc_version()
}

#[tauri::command(async)]
fn update_instance(state: State<AppState>, inst: Instance) -> R<instance::InstanceView> {
    let mut cur = instance::get(&state.paths, &inst.id).map_err(ea)?;
    // A Horizon instance still on the version an earlier Horizon played keeps Horizon on: its next
    // Horizon launch moves it to the version Horizon plays now.
    let horizon_kept = cur.use_horizon && cur.loader == "vanilla" && inst.loader == "vanilla" && cur.mc_version == inst.mc_version;
    if cur.mc_version != inst.mc_version || cur.loader != inst.loader || cur.loader_version != inst.loader_version {
        cur.launch_version = None;
    }
    if inst.name.trim().is_empty() {
        return Err("Give the instance a name".into());
    }
    cur.name = inst.name.trim().into();
    cur.mc_version = inst.mc_version;
    cur.loader = inst.loader;
    cur.loader_version = inst.loader_version;
    cur.memory_mb = inst.memory_mb;
    cur.jvm_args = inst.jvm_args;
    cur.java_path = inst.java_path.filter(|p| !p.trim().is_empty());
    cur.width = inst.width;
    cur.height = inst.height;
    cur.group = inst.group.filter(|g| !g.trim().is_empty());
    let horizon_ok = cur.horizon_allowed() || horizon_kept;
    if inst.use_horizon && !horizon_ok {
        return Err(format!(
            "Horizon only works with vanilla Minecraft {}.",
            instance::horizon_mc_version()
        ));
    }
    cur.use_horizon = inst.use_horizon && horizon_ok;
    cur.use_cairn = inst.use_cairn;
    cairn_client::validate(&cur).map_err(ea)?;
    instance::save(&state.paths, &cur).map_err(ea)?;
    Ok(instance::view(&state.paths, cur))
}

#[tauri::command(async)]
fn delete_instance(state: State<AppState>, id: String) -> R<()> {
    instance::delete(&state.paths, &id).map_err(ea)
}

#[tauri::command(async)]
fn duplicate_instance(state: State<AppState>, id: String) -> R<instance::InstanceView> {
    Ok(instance::view(&state.paths, instance::duplicate(&state.paths, &id).map_err(ea)?))
}

#[tauri::command(async)]
fn set_instance_icon(state: State<AppState>, id: String, path: Option<String>) -> R<instance::InstanceView> {
    let mut inst = instance::get(&state.paths, &id).map_err(ea)?;
    let dir = inst.dir(&state.paths);
    if let Some(old) = &inst.icon {
        let _ = std::fs::remove_file(dir.join(old));
    }
    inst.icon = match path {
        Some(p) => {
            let ext = PathBuf::from(&p).extension().map(|x| x.to_string_lossy().to_lowercase()).unwrap_or_else(|| "png".into());
            if !["png", "jpg", "jpeg", "webp", "gif"].contains(&ext.as_str()) {
                return Err("Pick a PNG, JPG, WebP or GIF image".into());
            }
            let name = format!("icon-{}.{ext}", util::now_ms());
            std::fs::copy(&p, dir.join(&name)).map_err(e)?;
            Some(name)
        }
        None => None,
    };
    instance::save(&state.paths, &inst).map_err(ea)?;
    Ok(instance::view(&state.paths, inst))
}

#[tauri::command]
async fn import_mrpack(app: AppHandle, state: State<'_, AppState>, path: String) -> R<instance::InstanceView> {
    let s = Settings::load(&state.paths.settings_file());
    let task = Task::new(&app, "Importing modpack");
    let t2 = task.clone();
    let inst = task.run(modrinth::install_mrpack(&state.paths, &PathBuf::from(path), None, None, s.concurrent_downloads, &t2)).await.map_err(ea)?;
    Ok(instance::view(&state.paths, inst))
}

/// Import a Modrinth `.mrpack` or CurseForge modpack `.zip` (sniffs format).
#[tauri::command]
async fn import_modpack(app: AppHandle, state: State<'_, AppState>, path: String) -> R<instance::InstanceView> {
    let s = Settings::load(&state.paths.settings_file());
    let paths = state.paths.clone();
    let p = PathBuf::from(&path);
    let task = Task::new(&app, "Importing modpack");
    let t2 = task.clone();
    let conc = s.concurrent_downloads;
    let inst = task
        .run(async move {
            if curseforge::is_curseforge_zip(&p) {
                curseforge::install_curseforge_zip(&paths, &p, conc, &t2).await
            } else {
                modrinth::install_mrpack(&paths, &p, None, None, conc, &t2).await
            }
        })
        .await
        .map_err(ea)?;
    Ok(instance::view(&state.paths, inst))
}

/// Share code for an instance: its version, loader and the exact content versions.
#[tauri::command(async)]
fn share_code(state: State<AppState>, id: String) -> R<share::Shared> {
    let inst = instance::get(&state.paths, &id).map_err(ea)?;
    let (m, left_out) = share::manifest(&inst.dir(&state.paths), &inst);
    Ok(share::Shared { code: share::encode(&m).map_err(ea)?, items: m.items.len(), left_out })
}

#[derive(serde::Serialize)]
#[serde(rename_all = "camelCase")]
struct SharePreview {
    #[serde(flatten)]
    manifest: share::Manifest,
    /// Present when the code is an invite: the server to join after setting up.
    address: Option<String>,
}

/// Reads a share code, or an invite code (a share code followed by @address).
#[tauri::command(async)]
fn read_share_code(code: String) -> R<SharePreview> {
    let (manifest, address) = invite::parse_code(&code).map_err(ea)?;
    Ok(SharePreview { manifest, address })
}

#[derive(serde::Serialize)]
#[serde(rename_all = "camelCase")]
struct SharedImport {
    instance: instance::InstanceView,
    installed: usize,
    pending: Vec<deps::PendingDownload>,
    /// One line per source that could not be installed; the instance is kept either way.
    failed: Vec<String>,
}

/// Builds a new instance from a share code and downloads the listed versions.
#[tauri::command]
async fn import_share_code(app: AppHandle, state: State<'_, AppState>, code: String) -> R<SharedImport> {
    let (m, _) = invite::parse_code(&code).map_err(ea)?;
    let inst = instance::create(
        &state.paths,
        Instance { name: m.name.clone(), mc_version: m.mc.clone(), loader: m.loader.clone(), loader_version: m.lv.clone(), ..Default::default() },
    )
    .map_err(ea)?;
    let task = Task::new(&app, format!("Setting up {}", inst.name));
    let t2 = task.clone();
    let mut out = SharedImport { instance: instance::view(&state.paths, inst.clone()), installed: 0, pending: vec![], failed: vec![] };
    let work = async {
        for (tag, source) in [("m", deps::Source::Modrinth), ("c", deps::Source::Curseforge)] {
            let roots: Vec<deps::Root> =
                m.items.iter().filter(|i| i.s == tag).map(|i| deps::Root { project_id: i.p.clone(), version_id: Some(i.v.clone()), soft: true }).collect();
            if roots.is_empty() {
                continue;
            }
            match deps::install(&state.paths, &inst, source, &roots, false, true, &t2).await {
                Ok(a) => {
                    out.installed += a.installed.len();
                    out.pending.extend(a.pending);
                }
                Err(e) => out.failed.push(format!("{} files from {}: {e:#}", roots.len(), if tag == "m" { "Modrinth" } else { "CurseForge" })),
            }
        }
        anyhow::Ok(())
    };
    task.run(work).await.map_err(ea)?;
    if !out.pending.is_empty() {
        let _ = manual::watch(app.clone(), state.paths.clone(), inst.id.clone());
    }
    Ok(out)
}

#[tauri::command(async)]
fn list_modrinth_app_profiles() -> R<Vec<modrinth_app::ModrinthAppProfile>> {
    modrinth_app::list_profiles().map_err(ea)
}

#[tauri::command]
async fn import_modrinth_app_profile(app: AppHandle, state: State<'_, AppState>, key: String) -> R<instance::InstanceView> {
    let task = Task::new(&app, "Importing an instance");
    let t2 = task.clone();
    let paths = state.paths.clone();
    let paths2 = paths.clone();
    let key2 = key.clone();
    let inst = task
        .run(async move {
            let inst = tokio::task::spawn_blocking(move || modrinth_app::import_profile(&paths2, &key2, &t2))
                .await
                .map_err(|e| anyhow::anyhow!("{e}"))??;
            let _ = modrinth::identify(&inst.dir(&paths)).await;
            Ok(inst)
        })
        .await
        .map_err(ea)?;
    Ok(instance::view(&state.paths, inst))
}

#[tauri::command(async)]
fn export_mrpack(state: State<AppState>, id: String, dest: String, extra: Vec<String>) -> R<String> {
    let inst = instance::get(&state.paths, &id).map_err(ea)?;
    let p = modrinth::export_mrpack(&state.paths, &inst, &PathBuf::from(dest), &extra).map_err(ea)?;
    Ok(p.to_string_lossy().into())
}

// Content

#[tauri::command(async)]
fn list_content(state: State<AppState>, id: String, kind: String) -> R<Vec<content::ContentItem>> {
    let inst = instance::get(&state.paths, &id).map_err(ea)?;
    content::list(&state.paths, &inst.dir(&state.paths), &kind).map_err(ea)
}

#[tauri::command(async)]
fn toggle_content(state: State<AppState>, id: String, kind: String, file: String) -> R<String> {
    let inst = instance::get(&state.paths, &id).map_err(ea)?;
    content::toggle(&inst.dir(&state.paths), &kind, &file).map_err(ea)
}

#[tauri::command(async)]
fn remove_content(state: State<AppState>, id: String, kind: String, file: String) -> R<()> {
    let inst = instance::get(&state.paths, &id).map_err(ea)?;
    content::remove(&inst.dir(&state.paths), &kind, &file).map_err(ea)
}

#[tauri::command(async)]
fn add_content_files(state: State<AppState>, id: String, kind: String, files: Vec<String>) -> R<Vec<String>> {
    let inst = instance::get(&state.paths, &id).map_err(ea)?;
    let dir = inst.dir(&state.paths);
    files.iter().map(|f| content::add_local(&dir, &kind, &PathBuf::from(f)).map_err(ea)).collect()
}

// Horizon mods (.hmod)

fn horizon_game_dir(state: &AppState, id: &str) -> Result<PathBuf, String> {
    let inst = instance::get(&state.paths, id).map_err(ea)?;
    if !inst.use_horizon {
        return Err("This instance is not set to play with Horizon.".into());
    }
    Ok(inst.dir(&state.paths))
}

#[tauri::command(async)]
fn list_horizon_mods(state: State<AppState>, id: String) -> R<Vec<horizon_mods::HorizonModItem>> {
    let dir = horizon_game_dir(&state, &id)?;
    horizon_mods::list(&dir).map_err(ea)
}

#[tauri::command(async)]
fn toggle_horizon_mod(state: State<AppState>, id: String, mod_id: String) -> R<bool> {
    let dir = horizon_game_dir(&state, &id)?;
    horizon_mods::toggle(&dir, &mod_id).map_err(ea)
}

#[tauri::command(async)]
fn remove_horizon_mod(state: State<AppState>, id: String, file: String) -> R<()> {
    let dir = horizon_game_dir(&state, &id)?;
    horizon_mods::remove(&dir, &file).map_err(ea)
}

#[tauri::command(async)]
fn add_horizon_mod_files(state: State<AppState>, id: String, files: Vec<String>) -> R<Vec<horizon_mods::HorizonModItem>> {
    let dir = horizon_game_dir(&state, &id)?;
    files
        .iter()
        .map(|f| horizon_mods::add_local(&dir, &PathBuf::from(f)).map_err(ea))
        .collect()
}

#[tauri::command(async)]
fn list_bundled_horizon_mods() -> Vec<horizon_mods::BundledHorizonMod> {
    horizon_mods::bundled_catalog()
}

#[tauri::command(async)]
fn install_bundled_horizon_mod(state: State<AppState>, id: String, sample_id: String) -> R<horizon_mods::HorizonModItem> {
    let dir = horizon_game_dir(&state, &id)?;
    let sample = horizon_mods::bundled_catalog()
        .into_iter()
        .find(|s| s.id == sample_id)
        .ok_or_else(|| format!("Unknown sample mod {sample_id}"))?;
    let bytes = horizon_mods::bundled_bytes(&sample.file_name).ok_or_else(|| format!("Missing bundled file {}", sample.file_name))?;
    let tmp = state.paths.cache.join(&sample.file_name);
    std::fs::create_dir_all(tmp.parent().unwrap()).map_err(e)?;
    std::fs::write(&tmp, bytes).map_err(e)?;
    horizon_mods::install_bundled(&dir, &tmp, true).map_err(ea)
}

#[tauri::command]
async fn installed_projects(state: State<'_, AppState>, id: String) -> R<Vec<String>> {
    let inst = instance::get(&state.paths, &id).map_err(ea)?;
    let dir = inst.dir(&state.paths);
    // Files dropped in by hand get matched to Modrinth by hash; offline is fine, we just know less.
    let _ = modrinth::identify(&dir).await;
    Ok(content::installed_projects(&dir))
}

#[tauri::command]
async fn check_updates(state: State<'_, AppState>, id: String) -> R<modrinth::UpdateCheck> {
    let inst = instance::get(&state.paths, &id).map_err(ea)?;
    let (mr, cf) = tokio::join!(modrinth::check_updates(&state.paths, &inst), curseforge::check_updates(&state.paths, &inst));
    let mut out = mr.map_err(ea)?;
    // No CurseForge key or CurseForge down: still show Modrinth updates.
    out.extend(cf.unwrap_or_default());
    out.sort();
    Ok(out)
}

#[derive(Serialize, Default)]
#[serde(rename_all = "camelCase")]
struct UpdateResult {
    /// Files written or waiting in Manual downloads.
    updated: u32,
    /// Dependencies that could not come along (no version for this Minecraft, etc.).
    problems: Vec<deps::Note>,
}

/// Updates go through the resolver, so new required dependencies come along and
/// disabled files stay disabled. One mod's missing dependency no longer stops the
/// rest: it is applied and reported, so a version change can move every mod that has
/// a build and say which ones still need attention.
#[tauri::command]
async fn apply_updates(app: AppHandle, state: State<'_, AppState>, id: String, updates: Vec<Value>) -> R<UpdateResult> {
    let inst = instance::get(&state.paths, &id).map_err(ea)?;
    let task = Task::new(&app, format!("Updating content in {}", inst.name));
    let paths = state.paths.clone();
    let t2 = task.clone();
    task.run(async move {
        let mut out = UpdateResult::default();
        for src in [deps::Source::Modrinth, deps::Source::Curseforge] {
            let roots: Vec<deps::Root> = updates
                .iter()
                .filter(|u| deps::Source::parse(u["source"].as_str()) == src)
                .filter_map(|u| Some(deps::Root { project_id: u["projectId"].as_str()?.into(), version_id: u["newVersionId"].as_str().map(String::from), soft: false }))
                .collect();
            if roots.is_empty() {
                continue;
            }
            t2.stage("Resolving dependencies", 0, 0);
            let plan = deps::preview(&paths, &inst, src, &roots, false).await?;
            let concurrency = Settings::load(&paths.settings_file()).concurrent_downloads.max(1);
            let applied = deps::apply(&inst.dir(&paths), &plan, concurrency, &t2).await?;
            out.updated += (applied.installed.len() + applied.pending.len()) as u32;
            out.problems.extend(plan.problems);
        }
        Ok(out)
    })
    .await
    .map_err(ea)
}

#[tauri::command(async)]
fn list_worlds(state: State<AppState>, id: String) -> R<Vec<content::World>> {
    let inst = instance::get(&state.paths, &id).map_err(ea)?;
    Ok(content::worlds(&inst.dir(&state.paths)))
}

#[tauri::command(async)]
fn list_screenshots(state: State<AppState>, id: String) -> R<Vec<content::FileEntry>> {
    let inst = instance::get(&state.paths, &id).map_err(ea)?;
    Ok(content::files_in(&inst.dir(&state.paths).join("screenshots"), &[".png", ".jpg"]))
}

#[tauri::command(async)]
fn list_log_files(state: State<AppState>, id: String) -> R<Vec<content::FileEntry>> {
    let inst = instance::get(&state.paths, &id).map_err(ea)?;
    let dir = inst.dir(&state.paths);
    let label = |mut v: Vec<content::FileEntry>, prefix: &str| {
        for f in v.iter_mut() {
            f.name = format!("{prefix}{}", f.name);
        }
        v
    };
    let mut v = label(content::files_in(&dir.join(".cairn").join("logs"), &[".log"]), "Cairn session: ");
    v.extend(label(content::files_in(&dir.join("logs"), &[".log", ".log.gz"]), "Game log: "));
    v.extend(label(content::files_in(&dir.join("crash-reports"), &[".txt"]), "Crash report: "));
    v.sort_by_key(|a| std::cmp::Reverse(a.modified));
    Ok(v)
}

#[tauri::command(async)]
fn read_instance_file(state: State<AppState>, id: String, path: String) -> R<String> {
    let inst = instance::get(&state.paths, &id).map_err(ea)?;
    let dir = std::fs::canonicalize(inst.dir(&state.paths)).map_err(e)?;
    let p = std::fs::canonicalize(&path).map_err(e)?;
    if !p.starts_with(&dir) {
        return Err("That file is outside the instance folder".into());
    }
    let mut bytes = std::fs::read(&p).map_err(e)?;
    if p.extension().map(|x| x == "gz").unwrap_or(false) {
        use std::io::Read;
        let mut out = vec![];
        flate2::read::GzDecoder::new(&bytes[..]).read_to_end(&mut out).map_err(e)?;
        bytes = out;
    }
    let start = bytes.len().saturating_sub(2_000_000);
    Ok(String::from_utf8_lossy(&bytes[start..]).into())
}

// Game

#[tauri::command]
async fn launch_instance(
    app: AppHandle,
    state: State<'_, AppState>,
    id: String,
    world: Option<String>,
    server: Option<String>,
    profile_id: Option<String>,
) -> R<()> {
    let breadcrumb_inst = instance::get(&state.paths, &id).ok();
    if let Some(ref inst) = breadcrumb_inst {
        sentry::configure_scope(|scope| {
            scope.set_tag("mc_version", &inst.mc_version);
            scope.set_tag("loader", &inst.loader);
            scope.set_tag("instance_id", &inst.id);
        });
        sentry::add_breadcrumb(sentry::Breadcrumb {
            category: Some("launch".into()),
            message: Some(format!(
                "launch {} ({} {})",
                inst.name, inst.loader, inst.mc_version
            )),
            level: sentry::Level::Info,
            data: {
                let mut m = std::collections::BTreeMap::new();
                m.insert("world".into(), json!(world));
                m.insert("server".into(), json!(server));
                m.insert("profile_id".into(), json!(profile_id));
                m
            },
            ..Default::default()
        });
    }

    match game::launch(
        app,
        state.paths.clone(),
        state.games.clone(),
        id,
        game::LaunchArgs { world, server, profile_id },
    )
    .await
    {
        Ok(()) => Ok(()),
        Err(err) => {
            sentry::add_breadcrumb(sentry::Breadcrumb {
                category: Some("launch".into()),
                message: Some(format!("launch failed: {err:#}")),
                level: sentry::Level::Error,
                ..Default::default()
            });
            sentry::capture_message(&format!("Launch failed: {err:#}"), sentry::Level::Error);
            Err(ea(err))
        }
    }
}

#[tauri::command(async)]
fn list_servers(state: State<AppState>, id: String) -> R<Vec<servers::ServerEntry>> {
    let inst = instance::get(&state.paths, &id).map_err(ea)?;
    servers::list(&inst.dir(&state.paths)).map_err(ea)
}

#[tauri::command(async)]
fn save_servers(state: State<AppState>, id: String, servers_list: Vec<servers::ServerEntry>) -> R<()> {
    let inst = instance::get(&state.paths, &id).map_err(ea)?;
    servers::save(&inst.dir(&state.paths), &servers_list).map_err(ea)
}

#[tauri::command]
async fn backup_instance(app: AppHandle, state: State<'_, AppState>, id: String, dest: String) -> R<String> {
    let task = Task::new(&app, "Backing up instance");
    let t2 = task.clone();
    let paths = state.paths.clone();
    let dest = PathBuf::from(dest);
    let p = task
        .run(async move {
            tokio::task::spawn_blocking(move || backup::backup(&paths, &id, &dest, &t2))
                .await
                .map_err(|e| anyhow::anyhow!("{e}"))?
        })
        .await
        .map_err(ea)?;
    Ok(p.to_string_lossy().into())
}

#[tauri::command]
async fn restore_instance_backup(app: AppHandle, state: State<'_, AppState>, path: String) -> R<instance::InstanceView> {
    let task = Task::new(&app, "Restoring backup");
    let t2 = task.clone();
    let paths = state.paths.clone();
    let zip = PathBuf::from(path);
    let inst = task
        .run(async move {
            tokio::task::spawn_blocking(move || backup::restore(&paths, &zip, &t2))
                .await
                .map_err(|e| anyhow::anyhow!("{e}"))?
        })
        .await
        .map_err(ea)?;
    Ok(instance::view(&state.paths, inst))
}

#[tauri::command(async)]
fn search_library_content(state: State<AppState>, query: String) -> R<Vec<content::ContentHit>> {
    content::search_all(&state.paths, &query).map_err(ea)
}

#[tauri::command]
async fn modrinth_version_deps(version_id: String) -> R<Vec<modrinth::DepInfo>> {
    modrinth::version_dependencies(&version_id).await.map_err(ea)
}

#[tauri::command]
fn kill_instance(state: State<AppState>, id: String) -> bool {
    game::kill(&state.games, &id)
}

#[tauri::command]
fn game_states(state: State<AppState>) -> Vec<game::GameState> {
    state.games.states.locked().values().cloned().collect()
}

#[tauri::command]
fn game_log(state: State<AppState>, id: String) -> Vec<String> {
    state.games.logs.locked().get(&id).map(|q| q.iter().cloned().collect()).unwrap_or_default()
}

/// A skin or cape image as a data URL, so the CSP and WebGL never see Mojang's http host.
#[tauri::command]
async fn texture(state: State<'_, AppState>, url: String) -> R<String> {
    textures::data_url(&state.paths, &url).await.map_err(ea)
}

/// Uploads a log to mclo.gs and returns the share link.
#[tauri::command]
async fn share_log(content: String) -> R<String> {
    mclogs::upload(&content).await.map_err(ea)
}

#[tauri::command]
async fn install_instance(app: AppHandle, state: State<'_, AppState>, id: String) -> R<()> {
    let settings = Settings::load(&state.paths.settings_file());
    let mut inst = instance::get(&state.paths, &id).map_err(ea)?;
    let task = Task::new(&app, format!("Installing {}", inst.name));
    let t2 = task.clone();
    task.run(async { game::prepare(&state.paths, &settings, &mut inst, &t2).await.map(|_| ()) }).await.map_err(ea)
}

// Versions

#[tauri::command]
async fn mc_versions(state: State<'_, AppState>) -> R<Vec<mc::version::ManifestVersion>> {
    Ok(mc::version::manifest(&state.paths).await.map_err(ea)?.versions)
}

#[tauri::command]
async fn loader_versions(loader: String, mc: String) -> R<Vec<loaders::LoaderVersion>> {
    loaders::versions(&loader, &mc).await.map_err(ea)
}

// Modrinth

#[tauri::command]
async fn modrinth_search(params: Value) -> R<Value> {
    let p: modrinth::SearchParams = serde_json::from_value(params).map_err(e)?;
    modrinth::search(&p).await.map_err(ea)
}

#[tauri::command]
async fn modrinth_project(id: String) -> R<Value> {
    modrinth::project(&id).await.map_err(ea)
}

#[tauri::command]
async fn modrinth_versions(id: String, loaders: Vec<String>, game_versions: Vec<String>) -> R<Vec<Value>> {
    modrinth::versions(&id, &loaders, &game_versions).await.map_err(ea)
}

#[tauri::command]
async fn modrinth_tags(state: State<'_, AppState>) -> R<Value> {
    let cache = state.paths.cache.join("modrinth-tags.json");
    if util::mtime_ms(&cache) > util::now_ms() - 24 * 3600 * 1000 {
        if let Ok(v) = util::read_json::<Value>(&cache) {
            return Ok(v);
        }
    }
    let (cu, lu, gu) = (
        format!("{}/tag/category", modrinth::API),
        format!("{}/tag/loader", modrinth::API),
        format!("{}/tag/game_version", modrinth::API),
    );
    let (c, l, g) = tokio::join!(net::get_json::<Value>(&cu), net::get_json::<Value>(&lu), net::get_json::<Value>(&gu));
    let v = json!({"categories": c.map_err(ea)?, "loaders": l.map_err(ea)?, "gameVersions": g.map_err(ea)?});
    let _ = util::write_json_atomic(&cache, &v);
    Ok(v)
}

#[tauri::command]
async fn plan_install(state: State<'_, AppState>, instance_id: String, source: Option<String>, roots: Vec<deps::Root>, include_optional: Option<bool>) -> R<deps::Plan> {
    let inst = instance::get(&state.paths, &instance_id).map_err(ea)?;
    deps::preview(&state.paths, &inst, deps::Source::parse(source.as_deref()), &roots, include_optional.unwrap_or(false)).await.map_err(ea)
}

#[tauri::command]
async fn install_content(
    app: AppHandle,
    state: State<'_, AppState>,
    instance_id: String,
    source: Option<String>,
    roots: Vec<deps::Root>,
    include_optional: Option<bool>,
    allow_problems: Option<bool>,
) -> R<deps::Applied> {
    let inst = instance::get(&state.paths, &instance_id).map_err(ea)?;
    let task = Task::new(&app, format!("Installing into {}", inst.name));
    let t2 = task.clone();
    let settings_file = state.paths.settings_file();
    let src = deps::Source::parse(source.as_deref());
    let applied = task
        .run(deps::install(&state.paths, &inst, src, &roots, include_optional.unwrap_or(false), allow_problems.unwrap_or(false), &t2))
        .await
        .map_err(ea)?;
    if !applied.pending.is_empty() {
        let _ = manual::watch(app.clone(), state.paths.clone(), instance_id.clone());
    }
    telemetry::spawn(
        settings_file,
        "mod_install",
        json!({
            "loader": inst.loader,
            "mc_version": inst.mc_version,
            "count": applied.installed.len(),
            "source": src.as_str(),
        }),
    );
    Ok(applied)
}

#[tauri::command]
async fn check_compat(state: State<'_, AppState>, id: String) -> R<fixes::Report> {
    let inst = instance::get(&state.paths, &id).map_err(ea)?;
    let paths = state.paths.clone();
    tokio::task::spawn_blocking(move || fixes::check(&paths, &inst)).await.map_err(e)
}

#[tauri::command(async)]
fn instance_stats(state: State<AppState>, id: String) -> R<stats::Stats> {
    let inst = instance::get(&state.paths, &id).map_err(ea)?;
    let midnight = chrono::Local::now()
        .date_naive()
        .and_hms_opt(0, 0, 0)
        .and_then(|t| t.and_local_timezone(chrono::Local).earliest())
        .map(|t| t.timestamp_millis())
        .unwrap_or_else(util::now_ms);
    Ok(stats::summarize(&stats::load(&inst.dir(&state.paths)), inst.play_seconds, util::now_ms(), midnight))
}

#[derive(serde::Serialize)]
#[serde(rename_all = "camelCase")]
struct CrashAnalysis {
    /// The log or crash report that was read, relative to the instance folder.
    source: Option<String>,
    issues: Vec<compat::Issue>,
}

/// Explains a crash from `log` (a path inside the instance), or from the last crashed
/// session, the newest crash report, or the newest session log.
#[tauri::command(async)]
fn analyze_crash(state: State<AppState>, id: String, log: Option<String>) -> R<CrashAnalysis> {
    let inst = instance::get(&state.paths, &id).map_err(ea)?;
    let dir = inst.dir(&state.paths);
    let rel = |p: &std::path::Path| p.strip_prefix(&dir).ok().map(|r| r.to_string_lossy().replace('\\', "/"));
    let source = match log {
        Some(l) if std::path::Path::new(&l).is_absolute() => Some(rel(std::path::Path::new(&l)).ok_or("That log isn't in this instance.")?),
        Some(l) => Some(l),
        None => stats::load(&dir)
            .iter()
            .rev()
            .find(|s| s.crashed)
            .and_then(|s| s.log.clone())
            .or_else(|| stats::crash_report_since(&dir, 0))
            .or_else(|| {
                let logs = content::files_in(&dir.join(".cairn").join("logs"), &[".log"]);
                logs.into_iter().max_by_key(|f| f.modified).and_then(|f| rel(std::path::Path::new(&f.path)))
            }),
    };
    let Some(source) = source else { return Ok(CrashAnalysis { source: None, issues: vec![] }) };
    let mut issues = game::diagnose_file(&state.paths, &inst, &source);
    if crashlog::about_mods(&issues) {
        // The log names the problem; the live check knows which jars to fix.
        let live = fixes::check(&state.paths, &inst);
        let known: std::collections::HashSet<String> = issues.iter().map(|i| i.key.clone()).collect();
        issues.extend(live.issues.into_iter().filter(|i| i.severity == compat::Severity::Error && !known.contains(&i.key)));
    }
    Ok(CrashAnalysis { source: Some(source), issues })
}

#[derive(serde::Serialize)]
#[serde(rename_all = "camelCase")]
struct PerformanceAdvice {
    memory: perf::MemoryAdvice,
    jvm: Vec<perf::JvmPreset>,
    current_jvm: Option<&'static str>,
    pack: Vec<deps::Root>,
}

#[tauri::command]
async fn performance_advice(state: State<'_, AppState>, id: String) -> R<PerformanceAdvice> {
    let inst = instance::get(&state.paths, &id).map_err(ea)?;
    let dir = inst.dir(&state.paths).join("mods");
    tokio::task::spawn_blocking(move || {
        let mods = std::fs::read_dir(&dir).map(|rd| rd.flatten().filter(|e| e.file_name().to_string_lossy().ends_with(".jar")).count()).unwrap_or(0);
        let modded = inst.loader != "vanilla" && !inst.use_horizon;
        PerformanceAdvice {
            memory: perf::advise(perf::system_memory_mb(), modded, mods),
            jvm: perf::jvm_presets(),
            current_jvm: perf::jvm_preset_of(&inst.jvm_args),
            pack: perf::pack(&inst.loader, &inst.mc_version),
        }
    })
    .await
    .map_err(e)
}

#[tauri::command]
async fn apply_fix(app: AppHandle, state: State<'_, AppState>, id: String, fix: compat::Fix) -> R<String> {
    let inst = instance::get(&state.paths, &id).map_err(ea)?;
    let task = Task::new(&app, format!("Fixing {}", inst.name));
    let t2 = task.clone();
    let msg = task.run(fixes::apply(&state.paths, &inst, &fix, &t2)).await.map_err(ea)?;
    if !deps::load_pending(&inst.dir(&state.paths)).is_empty() {
        let _ = manual::watch(app.clone(), state.paths.clone(), id);
    }
    Ok(msg)
}

#[derive(serde::Serialize)]
#[serde(rename_all = "camelCase")]
struct PendingView {
    items: Vec<deps::PendingDownload>,
    watching: bool,
    downloads_dir: Option<String>,
}

#[tauri::command(async)]
fn pending_downloads(state: State<AppState>, id: String) -> R<PendingView> {
    let inst = instance::get(&state.paths, &id).map_err(ea)?;
    Ok(PendingView {
        items: deps::load_pending(&inst.dir(&state.paths)),
        watching: manual::is_watching(&id),
        downloads_dir: manual::downloads_dir().map(|d| d.to_string_lossy().into()),
    })
}

/// Opens the CurseForge page for one pending file (or all of them) and starts watching Downloads.
#[tauri::command(async)]
fn open_manual_download(app: AppHandle, state: State<AppState>, id: String, file_id: Option<String>) -> R<()> {
    use tauri_plugin_opener::OpenerExt;
    let inst = instance::get(&state.paths, &id).map_err(ea)?;
    let list = deps::load_pending(&inst.dir(&state.paths));
    for p in list.iter().filter(|p| file_id.as_ref().map(|f| f == &p.file_id).unwrap_or(true)) {
        if manual::safe_page(&p.download_page) {
            app.opener().open_url(&p.download_page, None::<&str>).map_err(e)?;
        }
    }
    manual::watch(app.clone(), state.paths.clone(), id).map_err(ea)
}

#[tauri::command]
async fn import_manual_download(state: State<'_, AppState>, id: String, path: String) -> R<String> {
    let inst = instance::get(&state.paths, &id).map_err(ea)?;
    let dir = inst.dir(&state.paths);
    tokio::task::spawn_blocking(move || manual::import_file(&dir, Path::new(&path))).await.map_err(e)?.map_err(ea)
}

#[tauri::command(async)]
fn dismiss_manual_download(state: State<AppState>, id: String, file_id: String) -> R<()> {
    let inst = instance::get(&state.paths, &id).map_err(ea)?;
    let dir = inst.dir(&state.paths);
    let mut list = deps::load_pending(&dir);
    list.retain(|p| p.file_id != file_id);
    deps::save_pending(&dir, &list).map_err(ea)
}

// CurseForge

#[tauri::command]
fn curseforge_available() -> bool {
    curseforge::api_key().is_ok()
}

#[tauri::command]
async fn curseforge_search(params: curseforge::SearchParams) -> R<Value> {
    curseforge::search(&params).await.map_err(ea)
}

#[tauri::command]
async fn curseforge_project(id: String) -> R<Value> {
    curseforge::project(&id).await.map_err(ea)
}

#[tauri::command]
async fn curseforge_files(id: String, game_version: Option<String>, loader: Option<String>) -> R<Vec<Value>> {
    curseforge::files(&id, game_version.as_deref().unwrap_or(""), loader.as_deref().unwrap_or("")).await.map_err(ea)
}

#[tauri::command]
async fn curseforge_install_modpack(app: AppHandle, state: State<'_, AppState>, project_id: String, file_id: Option<String>) -> R<instance::InstanceView> {
    let s = Settings::load(&state.paths.settings_file());
    let task = Task::new(&app, "Installing modpack");
    let t2 = task.clone();
    let inst = task
        .run(curseforge::install_modpack_project(&state.paths, &project_id, file_id.as_deref(), s.concurrent_downloads.max(1), &t2))
        .await
        .map_err(ea)?;
    if !deps::load_pending(&inst.dir(&state.paths)).is_empty() {
        let _ = manual::watch(app.clone(), state.paths.clone(), inst.id.clone());
    }
    telemetry::spawn(state.paths.settings_file(), "instance_create", json!({ "loader": inst.loader, "mc_version": inst.mc_version, "source": "curseforge-modpack" }));
    Ok(instance::view(&state.paths, inst))
}

#[tauri::command]
async fn modrinth_install_modpack(app: AppHandle, state: State<'_, AppState>, project_id: String, version_id: Option<String>) -> R<instance::InstanceView> {
    let s = Settings::load(&state.paths.settings_file());
    let task = Task::new(&app, "Installing modpack");
    let t2 = task.clone();
    let settings_file = state.paths.settings_file();
    let inst = task
        .run(modrinth::install_modpack_project(
            &state.paths,
            &project_id,
            version_id.as_deref(),
            s.concurrent_downloads,
            &t2,
        ))
        .await
        .map_err(ea)?;
    telemetry::spawn(
        settings_file,
        "instance_create",
        json!({
            "loader": inst.loader,
            "mc_version": inst.mc_version,
            "source": "modpack",
        }),
    );
    Ok(instance::view(&state.paths, inst))
}

// Accounts

#[tauri::command(async)]
fn list_accounts(state: State<AppState>) -> Vec<accounts::AccountView> {
    AccountsFile::load(&state.paths).views()
}

#[tauri::command]
async fn set_active_account(state: State<'_, AppState>, id: String) -> R<Vec<accounts::AccountView>> {
    let _g = state.accounts_lock.lock().await;
    let mut f = AccountsFile::load(&state.paths);
    if !f.accounts.iter().any(|a| a.id == id) {
        return Err("Account not found".into());
    }
    f.active = Some(id);
    f.save(&state.paths).map_err(ea)?;
    Ok(f.views())
}

#[tauri::command]
async fn remove_account(state: State<'_, AppState>, id: String) -> R<Vec<accounts::AccountView>> {
    let _g = state.accounts_lock.lock().await;
    let mut f = AccountsFile::load(&state.paths);
    f.remove(&id);
    f.save(&state.paths).map_err(ea)?;
    Ok(f.views())
}

#[tauri::command]
async fn account_cosmetics(state: State<'_, AppState>, id: String) -> R<accounts::AccountCosmetics> {
    let _lock = state.accounts_lock.lock().await;
    let mut f = AccountsFile::load(&state.paths);
    accounts::load_cosmetics(&mut f, &state.paths, &id).await.map_err(ea)
}

#[tauri::command]
async fn set_account_cape(state: State<'_, AppState>, id: String, cape_id: Option<String>) -> R<accounts::AccountCosmetics> {
    let _lock = state.accounts_lock.lock().await;
    let mut f = AccountsFile::load(&state.paths);
    accounts::set_active_cape(&mut f, &state.paths, &id, cape_id.as_deref()).await.map_err(ea)
}

/// The chosen (or active) account with a usable Minecraft token, for signing in to the cosmetics server.
async fn cosmetics_account(state: &AppState, id: Option<&str>) -> anyhow::Result<accounts::Account> {
    let _lock = state.accounts_lock.lock().await;
    let mut f = AccountsFile::load(&state.paths);
    let id = id.map(str::to_owned).or_else(|| f.active.clone()).ok_or_else(|| anyhow::anyhow!("Add an account first."))?;
    let idx = f.accounts.iter().position(|a| a.id == id).ok_or_else(|| anyhow::anyhow!("Account not found"))?;
    let before = f.accounts[idx].mc_token.clone();
    accounts::fresh_token(&mut f.accounts[idx]).await?;
    if f.accounts[idx].mc_token != before {
        f.save(&state.paths)?;
    }
    Ok(f.accounts[idx].clone())
}

fn cosmetics_base(state: &AppState) -> R<String> {
    cosmetics::server_url(&Settings::load(&state.paths.settings_file())).ok_or_else(|| "Set a cosmetics server in Settings first.".to_owned())
}

#[tauri::command]
async fn cosmetics_overview(state: State<'_, AppState>, id: Option<String>) -> R<cosmetics::Overview> {
    let Ok(base) = cosmetics_base(&state) else { return Ok(cosmetics::Overview::default()) };
    let mut out = cosmetics::Overview { url: Some(base.clone()), ..Default::default() };
    match cosmetics::stats(&base).await {
        Ok(stats) => out.stats = Some(stats),
        Err(err) => {
            out.error = Some(ea(err));
            return Ok(out);
        }
    }
    let me = match cosmetics_account(&state, id.as_deref()).await {
        Ok(acc) => cosmetics::me(&base, &acc).await,
        Err(err) => Err(err),
    };
    match me {
        Ok(me) => out.me = Some(me),
        Err(err) => out.error = Some(ea(err)),
    }
    Ok(out)
}

#[tauri::command]
async fn cosmetics_upload(state: State<'_, AppState>, id: Option<String>, png: Vec<u8>, frame_ms: u32) -> R<Value> {
    let base = cosmetics_base(&state)?;
    let acc = cosmetics_account(&state, id.as_deref()).await.map_err(ea)?;
    cosmetics::upload(&base, &acc, png, frame_ms).await.map_err(ea)
}

#[tauri::command]
async fn cosmetics_cape_image(state: State<'_, AppState>, hash: String) -> R<String> {
    cosmetics::cape_data_url(&cosmetics_base(&state)?, &hash).await.map_err(ea)
}

#[tauri::command]
async fn cosmetics_remove_cape(state: State<'_, AppState>, id: Option<String>) -> R<Value> {
    let base = cosmetics_base(&state)?;
    let acc = cosmetics_account(&state, id.as_deref()).await.map_err(ea)?;
    cosmetics::remove_custom(&base, &acc).await.map_err(ea)
}

#[tauri::command]
async fn cairn_friends(state: State<'_, AppState>, id: Option<String>) -> R<Value> {
    let base = cosmetics_base(&state)?;
    let acc = cosmetics_account(&state, id.as_deref()).await.map_err(ea)?;
    cosmetics::friends(&base, &acc).await.map_err(ea)
}

#[tauri::command]
async fn cairn_friend_action(state: State<'_, AppState>, id: Option<String>, action: String, target: String) -> R<Value> {
    let base = cosmetics_base(&state)?;
    let acc = cosmetics_account(&state, id.as_deref()).await.map_err(ea)?;
    cosmetics::friend_action(&base, &acc, &action, &target).await.map_err(ea)
}

#[derive(serde::Deserialize, serde::Serialize)]
#[serde(rename_all = "camelCase", deny_unknown_fields)]
struct SocialPatch {
    #[serde(skip_serializing_if = "Option::is_none")]
    share: Option<String>,
    #[serde(skip_serializing_if = "Option::is_none")]
    appear_offline: Option<bool>,
    #[serde(skip_serializing_if = "Option::is_none")]
    requests: Option<String>,
    #[serde(skip_serializing_if = "Option::is_none")]
    dnd: Option<bool>,
}

#[tauri::command]
async fn cairn_social_settings(state: State<'_, AppState>, id: Option<String>, patch: SocialPatch) -> R<Value> {
    let base = cosmetics_base(&state)?;
    let acc = cosmetics_account(&state, id.as_deref()).await.map_err(ea)?;
    let patch = serde_json::to_value(&patch).map_err(|e| e.to_string())?;
    cosmetics::social_settings(&base, &acc, &patch).await.map_err(ea)
}

#[tauri::command]
async fn set_account_skin(state: State<'_, AppState>, id: String, path: String, model: String) -> R<accounts::AccountCosmetics> {
    let _lock = state.accounts_lock.lock().await;
    let mut f = AccountsFile::load(&state.paths);
    accounts::set_account_skin(&mut f, &state.paths, &id, &path, &model).await.map_err(ea)
}

#[tauri::command]
async fn set_account_skin_from_history(state: State<'_, AppState>, id: String, skin_id: String) -> R<accounts::AccountCosmetics> {
    let _lock = state.accounts_lock.lock().await;
    let mut f = AccountsFile::load(&state.paths);
    accounts::set_account_skin_from_history(&mut f, &state.paths, &id, &skin_id).await.map_err(ea)
}

#[tauri::command]
async fn add_offline_account(state: State<'_, AppState>, name: String) -> R<Vec<accounts::AccountView>> {
    let _g = state.accounts_lock.lock().await;
    let mut f = AccountsFile::load(&state.paths);
    accounts::add_offline(&mut f, &name).map_err(ea)?;
    f.save(&state.paths).map_err(ea)?;
    Ok(f.views())
}

/// Open a Microsoft sign-in window (authorization code), like Modrinth App / RexLauncher.
/// Returns the updated account list, or null if the user closed/cancelled the window.
#[tauri::command]
async fn msa_login(app: AppHandle, state: State<'_, AppState>) -> R<Option<Vec<accounts::AccountView>>> {
    use tauri::{UserAttentionType, WebviewUrl, WebviewWindowBuilder};

    let client = accounts::MsaClient::resolve();
    let auth_url = client.authorize_url();

    if let Some(w) = app.get_webview_window("signin") {
        let _ = w.close();
        tokio::time::sleep(std::time::Duration::from_millis(100)).await;
    }

    let cancel = Arc::new(AtomicBool::new(false));
    state.sign_ins.locked().insert("signin".into(), cancel.clone());

    let window = WebviewWindowBuilder::new(&app, "signin", WebviewUrl::External(auth_url.parse().map_err(e)?))
        .title("Sign in with Microsoft")
        .inner_size(520.0, 720.0)
        .resizable(true)
        .center()
        .build()
        .map_err(e)?;
    let _ = window.request_user_attention(Some(UserAttentionType::Critical));

    let deadline = util::now_ms() + 10 * 60 * 1000;
    let code = loop {
        if cancel.load(Ordering::SeqCst) || util::now_ms() > deadline {
            let _ = window.close();
            state.sign_ins.locked().remove("signin");
            return Ok(None);
        }
        if window.title().is_err() {
            state.sign_ins.locked().remove("signin");
            return Ok(None);
        }
        if let Ok(url) = window.url() {
            let s = url.as_str();
            if s.starts_with(client.redirect()) {
                let pairs: Vec<_> = url.query_pairs().map(|(k, v)| (k.to_string(), v.to_string())).collect();
                if let Some((_, err)) = pairs.iter().find(|(k, _)| k == "error") {
                    let _ = window.close();
                    state.sign_ins.locked().remove("signin");
                    let desc = pairs.iter().find(|(k, _)| k == "error_description").map(|(_, v)| v.as_str()).unwrap_or(err.as_str());
                    return Err(format!("Microsoft sign-in failed: {desc}"));
                }
                if let Some((_, code)) = pairs.iter().find(|(k, _)| k == "code") {
                    let _ = window.close();
                    break code.clone();
                }
            }
        }
        tokio::time::sleep(std::time::Duration::from_millis(50)).await;
    };

    state.sign_ins.locked().remove("signin");
    let (access, refresh) = accounts::exchange_auth_code(&client, &code).await.map_err(ea)?;
    let (token, expires, profile) = accounts::minecraft_login(&access, client.flow).await.map_err(ea)?;
    let acc = accounts::account_from_login(client.flow, &client.id, refresh, token, expires, &profile);
    let _lock = state.accounts_lock.lock().await;
    let mut f = AccountsFile::load(&state.paths);
    f.upsert(acc);
    f.save(&state.paths).map_err(ea)?;
    Ok(Some(f.views()))
}

// Shortcuts

#[tauri::command(async)]
async fn create_shortcut(state: State<'_, AppState>, id: String) -> R<String> {
    let inst = instance::get(&state.paths, &id).map_err(ea)?;
    let icon = inst.icon_path(&state.paths);
    let path = shortcuts::create(&inst.id, &inst.name, icon.as_deref()).await.map_err(ea)?;
    Ok(shortcuts::placed_message(path.as_deref()))
}

#[tauri::command]
fn take_launch_request(state: State<AppState>) -> Option<String> {
    state.launch_request.locked().take()
}

// Launcher updates

#[tauri::command]
async fn app_update_check(app: AppHandle, state: State<'_, AppState>) -> R<Option<app_update::AppUpdate>> {
    let channel = Settings::load(&state.paths.settings_file()).update_channel;
    app_update::check(&app, &state.pending_update, &channel).await.map_err(ea)
}

#[tauri::command]
async fn app_update_install(state: State<'_, AppState>) -> R<()> {
    app_update::install(&state.pending_update).await.map_err(ea)
}

#[tauri::command]
fn msa_cancel(app: AppHandle, state: State<AppState>) {
    if let Some(c) = state.sign_ins.locked().remove("signin") {
        c.store(true, Ordering::SeqCst);
    }
    if let Some(w) = app.get_webview_window("signin") {
        let _ = w.close();
    }
}

// Java

#[tauri::command]
async fn list_java(state: State<'_, AppState>) -> R<Vec<java::JavaInstall>> {
    let p = state.paths.clone();
    tokio::task::spawn_blocking(move || java::detect(&p)).await.map_err(e)
}

#[tauri::command]
async fn install_java(app: AppHandle, state: State<'_, AppState>, major: u32) -> R<java::JavaInstall> {
    let task = Task::new(&app, format!("Installing Java {major}"));
    let t2 = task.clone();
    task.run(java::install(&state.paths, major, &t2)).await.map_err(ea)
}

/// Open a folder/file in the OS file manager. Only paths inside Cairn's data dir are allowed.
#[tauri::command(async)]
fn open_data_path(app: AppHandle, state: State<AppState>, path: String) -> R<()> {
    use tauri_plugin_opener::OpenerExt;
    let requested = PathBuf::from(&path);
    let target = if requested.exists() {
        std::fs::canonicalize(&requested).map_err(e)?
    } else {
        return Err(format!("That path does not exist: {path}"));
    };
    let root = std::fs::canonicalize(&state.paths.root).map_err(e)?;
    if !target.starts_with(&root) {
        return Err("Can only open folders inside Cairn's data directory.".into());
    }
    app.opener().open_path(target.to_string_lossy(), None::<&str>).map_err(e)
}

#[tauri::command(async)]
fn server_info(state: State<AppState>, id: String) -> R<hosting::ServerInfo> {
    Ok(hosting::info(
        &state.paths,
        &instance::get(&state.paths, &id).map_err(ea)?,
    ))
}

#[tauri::command]
async fn server_prepare(
    app: AppHandle,
    state: State<'_, AppState>,
    id: String,
) -> R<hosting::SyncReport> {
    let inst = instance::get(&state.paths, &id).map_err(ea)?;
    let settings = Settings::load(&state.paths.settings_file());
    let task = Task::new(&app, format!("Setting up the {} server", inst.name));
    let t2 = task.clone();
    task.run(async { hosting::prepare(&state.paths, &settings, &inst, &t2).await })
        .await
        .map_err(ea)
}

/// Writes eula.txt. Only the EULA checkbox in the Host tab calls this.
#[tauri::command(async)]
fn server_accept_eula(state: State<AppState>, id: String) -> R<()> {
    hosting::accept_eula(&hosting::server_dir(&state.paths, &id)).map_err(ea)
}

#[tauri::command(async)]
fn server_save_config(
    state: State<AppState>,
    id: String,
    config: hosting::ServerConfig,
) -> R<hosting::ServerConfig> {
    hosting::save_config(&state.paths, &id, config).map_err(ea)
}

#[tauri::command]
async fn server_start(app: AppHandle, state: State<'_, AppState>, id: String) -> R<()> {
    let inst = instance::get(&state.paths, &id).map_err(ea)?;
    hosting::start(&app, &state.paths, &inst).await.map_err(ea)
}

#[tauri::command]
async fn server_stop(app: AppHandle, id: String, force: Option<bool>) -> R<()> {
    hosting::stop(&app, &id, force.unwrap_or(false))
        .await
        .map_err(ea)
}

#[tauri::command]
async fn server_command(id: String, line: String) -> R<()> {
    hosting::command(&id, &line).await.map_err(ea)
}

#[tauri::command(async)]
fn server_log(id: String) -> Vec<String> {
    hosting::log(&id)
}

#[tauri::command(async)]
fn playit_status(state: State<AppState>) -> playit::Status {
    playit::status(&state.paths)
}

/// Downloads the agent if needed, opens playit.gg's approval page and waits for the player to approve.
#[tauri::command]
async fn playit_link(app: AppHandle, state: State<'_, AppState>) -> R<playit::Status> {
    use tauri_plugin_opener::OpenerExt;
    let task = Task::new(&app, "Setting up playit.gg");
    let t2 = task.clone();
    task.run(async { playit::install(&state.paths, &t2).await })
        .await
        .map_err(ea)?;
    let url = playit::begin_claim();
    let _ = app.emit("playit-claim", &url);
    app.opener().open_url(&url, None::<&str>).map_err(e)?;
    playit::finish_claim(&state.paths).await.map_err(ea)?;
    Ok(playit::status(&state.paths))
}

#[tauri::command(async)]
fn playit_cancel_link() {
    playit::cancel_claim();
}

#[tauri::command(async)]
fn playit_start(app: AppHandle, state: State<AppState>) -> R<playit::Status> {
    playit::start(&app, &state.paths).map_err(ea)?;
    Ok(playit::status(&state.paths))
}

#[tauri::command(async)]
fn playit_stop(state: State<AppState>) -> playit::Status {
    playit::stop();
    playit::status(&state.paths)
}

#[tauri::command(async)]
fn playit_unlink(state: State<AppState>) -> R<playit::Status> {
    playit::unlink(&state.paths).map_err(ea)?;
    Ok(playit::status(&state.paths))
}

#[tauri::command]
async fn playit_tunnels(state: State<'_, AppState>) -> R<Vec<playit::Tunnel>> {
    playit::tunnels(&state.paths).await.map_err(ea)
}

// Invites and friends

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
struct InviteTarget {
    kind: &'static str,
    label: String,
    address: String,
    /// Party size Discord shows; 0 when unknown.
    max: u32,
}

/// Addresses friends could use to reach this instance's session right now.
#[tauri::command]
async fn invite_targets(state: State<'_, AppState>, id: String) -> R<Vec<InviteTarget>> {
    let inst = instance::get(&state.paths, &id).map_err(ea)?;
    let mut out = vec![];
    if hosting::is_running(&id) {
        let info = hosting::info(&state.paths, &inst);
        let max = info.config.max_players;
        if playit::status(&state.paths).running {
            for t in playit::tunnels(&state.paths).await.unwrap_or_default() {
                if t.problem.is_none() && invite::valid_address(&t.address) {
                    out.push(InviteTarget { kind: "playit", label: format!("playit.gg tunnel \"{}\"", t.name), address: t.address, max });
                }
            }
        }
        if let (true, Some(ip)) = (info.config.lan, info.lan_address) {
            out.push(InviteTarget { kind: "lan", label: "Your local network".into(), address: format!("{ip}:{}", info.config.port), max });
        }
    }
    let seen = party::seen(&id);
    if let Some(addr) = seen.server.filter(|a| invite::valid_address(a)) {
        // The real cap isn't visible from the client; 20 is the vanilla default.
        out.push(InviteTarget { kind: "server", label: "The server you're playing on".into(), address: addr, max: 20 });
    }
    if let (Some(port), Some(ip)) = (seen.lan_port, hosting::lan_address()) {
        out.push(InviteTarget { kind: "lanWorld", label: "Your world, opened to LAN".into(), address: format!("{ip}:{port}"), max: 8 });
    }
    let mut seen_addr = std::collections::HashSet::new();
    out.retain(|t| seen_addr.insert(t.address.clone()));
    Ok(out)
}

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
struct InviteInfo {
    /// Copyable invite for people without Discord: share code plus address.
    code: String,
    notes: Vec<String>,
}

/// Builds the invite code and, when `discord` is set, makes the session joinable on Discord.
#[tauri::command(async)]
fn invite_enable(state: State<AppState>, id: String, address: String, max: u32, discord: bool) -> R<InviteInfo> {
    let inst = instance::get(&state.paths, &id).map_err(ea)?;
    let (m, left_out) = share::manifest(&inst.dir(&state.paths), &inst);
    let inv = invite::for_instance(&address, &m, inst.pack.as_ref()).map_err(ea)?;
    let code = invite::code(&share::encode(&m).map_err(ea)?, &address).map_err(ea)?;
    let mut notes = vec![];
    if !left_out.is_empty() {
        notes.push(format!("{} files have no Modrinth or CurseForge source, so friends won't get them.", left_out.len()));
    }
    if discord {
        let secret = invite::encode(&inv).map_err(ea)?;
        let sent = invite::parse(&secret).map_err(ea)?;
        if sent.fp.is_some() && sent.pack.is_none() {
            notes.push("Friends who don't have this exact instance will need the invite code; Discord's invite is too small to list your mods.".into());
        }
        discord::set_join(&id, Some(discord::Join { party_id: uuid::Uuid::new_v4().to_string(), secret, max: max.min(1000) }));
    }
    Ok(InviteInfo { code, notes })
}

#[tauri::command(async)]
fn invite_disable(id: String) {
    discord::set_join(&id, None);
}

#[tauri::command(async)]
fn discord_status() -> discord::Status {
    discord::status()
}

/// A Join click that arrived before the window was ready to hear about it.
#[tauri::command(async)]
fn discord_take_join() -> Option<String> {
    discord::take_pending_join()
}

/// Accepts or declines an ask-to-join request. Accepted people go on the Friends list.
#[tauri::command(async)]
fn discord_reply(state: State<AppState>, user_id: String, accept: bool, username: String, avatar_url: Option<String>) -> R<Vec<friends::Friend>> {
    discord::reply(&user_id, accept)?;
    if !accept {
        return Ok(friends::list(&state.paths));
    }
    let instance_id = discord::status().joinable.into_iter().next().unwrap_or_default();
    let instance_name = instance::get(&state.paths, &instance_id).map(|i| i.name).unwrap_or_default();
    let avatar_url = avatar_url.filter(|u| u.starts_with("https://cdn.discordapp.com/avatars/") && u.len() < 200);
    let name: String = username.chars().filter(|c| !c.is_control()).take(64).collect();
    friends::record(&state.paths, friends::Friend { kind: "joinedYou".into(), name, user_id: Some(user_id), avatar_url, instance_id, instance_name, ..Default::default() })
        .map_err(ea)
}

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
struct JoinPlan {
    invite: invite::Invite,
    step: invite::Step,
    /// Instance name from an invite code; Discord secrets don't carry one.
    name: Option<String>,
}

/// Works out how to join from a Discord secret or a pasted invite code.
#[tauri::command(async)]
fn join_plan(state: State<AppState>, secret: Option<String>, code: Option<String>) -> R<JoinPlan> {
    let (inv, name, have_manifest) = match (secret, code) {
        (Some(s), _) => (invite::parse(&s).map_err(ea)?, None, false),
        (None, Some(c)) => {
            let (m, address) = invite::parse_code(&c).map_err(ea)?;
            let address = address.ok_or("This share code has no server address. Use Paste share code to copy the instance.")?;
            (invite::for_instance(&address, &m, None).map_err(ea)?, Some(m.name), true)
        }
        (None, None) => return Err("Nothing to join".into()),
    };
    let locals: Vec<invite::Local> = instance::list(&state.paths)
        .into_iter()
        .filter(|i| !i.use_horizon)
        .map(|i| {
            let (m, _) = share::manifest(&i.dir(&state.paths), &i);
            invite::Local { fp: invite::fingerprint(&m.items), id: i.id, name: i.name, mc: i.mc_version, loader: i.loader, lv: i.loader_version, last_played: i.last_played.unwrap_or(i.created) }
        })
        .collect();
    Ok(JoinPlan { step: invite::plan(&inv, &locals, have_manifest), invite: inv, name })
}

/// Remembers a session you joined so it shows under Friends with "Join again".
#[tauri::command(async)]
fn join_record(state: State<AppState>, secret: Option<String>, code: Option<String>, instance_id: String) -> R<Vec<friends::Friend>> {
    let inst = instance::get(&state.paths, &instance_id).map_err(ea)?;
    let secret = secret.filter(|s| invite::parse(s).is_ok());
    let code = code.filter(|c| invite::parse_code(c).is_ok_and(|(_, a)| a.is_some()));
    if secret.is_none() && code.is_none() {
        return Err("Nothing to remember".into());
    }
    let how = if secret.is_some() { "Discord" } else { "invite code" };
    friends::record(
        &state.paths,
        friends::Friend { kind: "youJoined".into(), name: format!("{} (via {how})", inst.name), instance_id, instance_name: inst.name, secret, code, ..Default::default() },
    )
    .map_err(ea)
}

#[tauri::command(async)]
fn friends_list(state: State<AppState>) -> Vec<friends::Friend> {
    friends::list(&state.paths)
}

#[tauri::command(async)]
fn friends_forget(state: State<AppState>, id: String) -> R<Vec<friends::Friend>> {
    friends::forget(&state.paths, &id).map_err(ea)
}

static SHUTTING_DOWN: AtomicBool = AtomicBool::new(false);

/// Lets running servers save their worlds before Cairn exits instead of killing them mid-write.
fn shut_down_servers(app: &AppHandle) -> bool {
    let ids = hosting::running_ids();
    if SHUTTING_DOWN.swap(true, Ordering::SeqCst) {
        return false;
    }
    playit::stop();
    if ids.is_empty() {
        return false;
    }
    let app = app.clone();
    tauri::async_runtime::spawn(async move {
        for id in &ids {
            let _ = hosting::stop(&app, id, false).await;
        }
        for _ in 0..100 {
            if hosting::running_ids().is_empty() {
                break;
            }
            tokio::time::sleep(std::time::Duration::from_millis(500)).await;
        }
        hosting::kill_all();
        tokio::time::sleep(std::time::Duration::from_millis(300)).await;
        app.exit(0);
    });
    true
}

#[cfg_attr(mobile, tauri::mobile_entry_point)]
pub fn run() {
    let paths = Paths::new();
    horizon::init_target(&paths);
    let data_root = paths.root.clone();
    let settings_file = paths.settings_file();
    let state = AppState {
        paths,
        games: Arc::new(game::Games::default()),
        sign_ins: Mutex::new(HashMap::new()),
        accounts_lock: tokio::sync::Mutex::new(()),
        pending_update: app_update::Pending::default(),
        launch_request: Mutex::new(shortcuts::launch_arg(std::env::args())),
    };
    tauri::Builder::default()
        // Must be first: a second launch hands its arguments to this one and exits.
        .plugin(tauri_plugin_single_instance::init(|app, argv, _cwd| {
            if let Some(w) = app.get_webview_window("main") {
                let _ = w.unminimize();
                let _ = w.show();
                let _ = w.set_focus();
            }
            if let Some(id) = shortcuts::launch_arg(argv) {
                let _ = app.emit("launch-request", id);
            }
        }))
        .plugin(tauri_plugin_dialog::init())
        .plugin(tauri_plugin_opener::init())
        .plugin(tauri_plugin_updater::Builder::new().build())
        .plugin(tauri_plugin_process::init())
        .manage(state)
        .setup(move |app| {
            // Only Cairn's own data folder (screenshots, icons, world thumbnails) is readable by the webview.
            app.asset_protocol_scope().allow_directory(&data_root, true)?;
            let handle = app.handle().clone();
            discord::on_event(move |ev| {
                let _ = handle.emit("discord-event", ev);
            });
            let settings = Settings::load(&settings_file);
            create_main_window(app, &settings)?;
            let discord_opts = discord::Options::from_settings(&settings);
            if discord_opts.enabled {
                let app_id = discord_opts.app_id.clone();
                std::thread::spawn(move || {
                    if let Err(e) = discord_register::register(&app_id) {
                        eprintln!("[cairn] couldn't register with Discord: {e:#}");
                    }
                });
            }
            discord::configure(discord_opts);
            tauri::async_runtime::spawn(async move {
                telemetry::track_app_open(&settings_file).await;
            });
            usage_count::start(data_root.clone());
            Ok(())
        })
        .invoke_handler(tauri::generate_handler![
            app_info, get_settings, save_settings,
            cosmetics_overview, cosmetics_upload, cosmetics_remove_cape, cosmetics_cape_image,
            cairn_friends, cairn_friend_action, cairn_social_settings,
            list_instances, get_instance, create_instance, update_instance, delete_instance, duplicate_instance, set_instance_icon,
            import_mrpack, import_modpack, export_mrpack,
            share_code, read_share_code, import_share_code,
            list_modrinth_app_profiles, import_modrinth_app_profile,
            list_content, toggle_content, remove_content, add_content_files, installed_projects, check_updates, apply_updates,
            list_horizon_mods, toggle_horizon_mod, remove_horizon_mod, add_horizon_mod_files, list_bundled_horizon_mods, install_bundled_horizon_mod,
            list_worlds, list_screenshots, list_log_files, read_instance_file,
            list_servers, save_servers,
            backup_instance, restore_instance_backup, search_library_content,
            launch_instance, kill_instance, game_states, game_log, install_instance,
            mc_versions, mc_version_art, loader_versions, horizon_mc_version,
            modrinth_search, modrinth_project, modrinth_versions, modrinth_tags, modrinth_install_modpack, modrinth_version_deps,
            plan_install, install_content, check_compat, performance_advice, apply_fix, instance_stats, analyze_crash, pending_downloads, open_manual_download, import_manual_download,
            dismiss_manual_download, curseforge_available, curseforge_search, curseforge_project, curseforge_files, curseforge_install_modpack,
            list_accounts, set_active_account, remove_account, add_offline_account, account_cosmetics, set_account_cape, set_account_skin, set_account_skin_from_history, msa_login, msa_cancel,
            app_update_check, app_update_install, share_log,
            texture, create_shortcut, take_launch_request,
            list_java, install_java, open_data_path,
            server_info, server_prepare, server_accept_eula, server_save_config, server_start, server_stop, server_command, server_log,
            playit_status, playit_link, playit_cancel_link, playit_start, playit_stop, playit_unlink, playit_tunnels,
            invite_targets, invite_enable, invite_disable, discord_status, discord_take_join, discord_reply, join_plan, join_record, friends_list, friends_forget
        ])
        .build(tauri::generate_context!())
        .expect("error while building Cairn")
        .run(|app, event| {
            if let tauri::RunEvent::ExitRequested { api, .. } = event {
                if shut_down_servers(app) {
                    api.prevent_exit();
                }
            }
        });
}

#[cfg(test)]
mod window_chrome_tests {
    use super::*;

    #[test]
    fn cairn_draws_the_title_bar_on_windows_and_linux_by_default() {
        let s = Settings::default();
        assert!(!wants_system_title_bar("linux", &s));
        assert!(!wants_system_title_bar("windows", &s));
        assert!(wants_system_title_bar("osx", &s));
    }

    #[test]
    fn system_title_bar_setting_restores_native_decorations() {
        let s = Settings { system_title_bar: true, ..Settings::default() };
        assert!(wants_system_title_bar("linux", &s));
        assert!(wants_system_title_bar("windows", &s));
    }

    #[test]
    fn main_window_is_created_by_setup() {
        let conf: Value = serde_json::from_str(include_str!("../tauri.conf.json")).unwrap();
        let main = &conf["app"]["windows"][0];
        assert_eq!(main["label"], "main");
        // Created in create_main_window so decorations are set before the window is mapped.
        assert_eq!(main["create"], false);
    }
}
