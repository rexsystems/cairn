use crate::paths::Paths;
use crate::util;
use anyhow::{bail, Result};
use serde::{Deserialize, Serialize};
use std::path::PathBuf;

#[derive(Serialize, Deserialize, Clone, Debug, Default)]
#[serde(rename_all = "camelCase")]
pub struct PackSource {
    pub project_id: String,
    pub version_id: String,
    pub title: String,
    pub version_number: String,
}

/// Named JVM / launch variant (e.g. "Shaders off").
#[derive(Serialize, Deserialize, Clone, Debug, Default)]
#[serde(default, rename_all = "camelCase")]
pub struct LaunchProfile {
    pub id: String,
    pub name: String,
    pub jvm_args: String,
    pub memory_mb: Option<u32>,
    pub java_path: Option<String>,
    pub disable_shaders: bool,
}

#[derive(Serialize, Deserialize, Clone, Debug, Default)]
#[serde(default, rename_all = "camelCase")]
pub struct Instance {
    pub id: String,
    pub name: String,
    pub mc_version: String,
    pub loader: String,
    pub loader_version: Option<String>,
    pub icon: Option<String>,
    pub memory_mb: Option<u32>,
    pub jvm_args: String,
    pub java_path: Option<String>,
    pub width: Option<u32>,
    pub height: Option<u32>,
    pub created: i64,
    pub last_played: Option<i64>,
    pub play_seconds: u64,
    pub group: Option<String>,
    pub pack: Option<PackSource>,
    /// Version id the game launches with once the loader is installed (e.g. fabric-loader-0.16.9-1.21.1).
    pub launch_version: Option<String>,
    pub launch_profiles: Vec<LaunchProfile>,
    pub active_launch_profile: Option<String>,
    /// Launch Horizon (Rust client) instead of the Java game. Vanilla only, on the Minecraft
    /// version Horizon plays ([`horizon_mc_version`]).
    pub use_horizon: bool,
    pub use_cairn: bool,
}

pub const LOADERS: [&str; 5] = ["vanilla", "fabric", "quilt", "forge", "neoforge"];
/// Minecraft version Horizon plays when no installed Horizon build has said otherwise yet.
pub const HORIZON_MC_DEFAULT: &str = "26.4.1";

static HORIZON_MC: std::sync::RwLock<Option<String>> = std::sync::RwLock::new(None);

/// Minecraft version the installed Horizon build plays. Horizon follows new Minecraft releases on
/// its Nightly channel, so this comes from the build itself (its `research-lock.json` pins).
pub fn horizon_mc_version() -> String {
    HORIZON_MC
        .read()
        .ok()
        .and_then(|v| v.clone())
        .unwrap_or_else(|| HORIZON_MC_DEFAULT.to_string())
}

pub fn set_horizon_mc_version(version: &str) {
    if let Ok(mut v) = HORIZON_MC.write() {
        *v = Some(version.to_string());
    }
}

impl Instance {
    pub fn dir(&self, paths: &Paths) -> PathBuf {
        paths.instance_dir(&self.id)
    }
    pub fn icon_path(&self, paths: &Paths) -> Option<String> {
        self.icon.as_ref().map(|i| self.dir(paths).join(i)).filter(|p| p.exists()).map(|p| p.to_string_lossy().to_string())
    }
    pub fn horizon_allowed(&self) -> bool {
        self.loader == "vanilla" && self.mc_version == horizon_mc_version()
    }
}

#[derive(Serialize, Clone, Debug)]
#[serde(rename_all = "camelCase")]
pub struct InstanceView {
    #[serde(flatten)]
    pub inst: Instance,
    pub path: String,
    pub icon_path: Option<String>,
    pub mod_count: usize,
    /// Newest in-game screenshot, used as card and hero art.
    pub cover: Option<String>,
}

fn newest_screenshot(dir: &std::path::Path) -> Option<String> {
    std::fs::read_dir(dir.join("screenshots")).ok()?
        .flatten()
        .filter(|e| e.file_name().to_string_lossy().to_lowercase().ends_with(".png"))
        .max_by_key(|e| e.metadata().and_then(|m| m.modified()).ok())
        .map(|e| e.path().to_string_lossy().to_string())
}

pub fn view(paths: &Paths, inst: Instance) -> InstanceView {
    let dir = inst.dir(paths);
    let mod_count = std::fs::read_dir(dir.join("mods"))
        .map(|rd| rd.flatten().filter(|e| {
            let n = e.file_name().to_string_lossy().to_string();
            n.ends_with(".jar") || n.ends_with(".jar.disabled")
        }).count())
        .unwrap_or(0);
    InstanceView { icon_path: inst.icon_path(paths), cover: newest_screenshot(&dir), path: dir.to_string_lossy().to_string(), mod_count, inst }
}

pub fn list(paths: &Paths) -> Vec<Instance> {
    let mut out = vec![];
    if let Ok(rd) = std::fs::read_dir(&paths.instances) {
        for e in rd.flatten() {
            if let Ok(i) = util::read_json::<Instance>(&e.path().join("instance.json")) {
                out.push(i);
            }
        }
    }
    out.sort_by_key(|a| std::cmp::Reverse(a.last_played.unwrap_or(a.created)));
    out
}

pub fn get(paths: &Paths, id: &str) -> Result<Instance> {
    if id.contains('/') || id.contains('\\') || id.contains("..") {
        bail!("invalid instance id");
    }
    util::read_json(&paths.instance_dir(id).join("instance.json"))
}

pub fn save(paths: &Paths, inst: &Instance) -> Result<()> {
    let dir = inst.dir(paths);
    std::fs::create_dir_all(&dir)?;
    util::write_json_atomic(&dir.join("instance.json"), inst)
}

pub fn unique_id(paths: &Paths, name: &str) -> String {
    let base = util::slugify(name);
    let mut id = base.clone();
    let mut n = 2;
    while paths.instance_dir(&id).exists() {
        id = format!("{base}-{n}");
        n += 1;
    }
    id
}

pub fn create(paths: &Paths, mut inst: Instance) -> Result<Instance> {
    crate::cairn_client::validate(&inst)?;
    if inst.name.trim().is_empty() {
        bail!("Give the instance a name");
    }
    if inst.mc_version.trim().is_empty() {
        bail!("Pick a Minecraft version");
    }
    if !LOADERS.contains(&inst.loader.as_str()) {
        bail!("Unknown loader {}", inst.loader);
    }
    if inst.use_horizon && !inst.horizon_allowed() {
        bail!("Horizon only works with vanilla Minecraft {}.", horizon_mc_version());
    }
    if !inst.horizon_allowed() {
        inst.use_horizon = false;
    }
    inst.name = inst.name.trim().to_string();
    inst.id = unique_id(paths, &inst.name);
    inst.created = util::now_ms();
    let dir = inst.dir(paths);
    for sub in ["mods", "resourcepacks", "shaderpacks", "datapacks", "saves", "screenshots", "config"] {
        std::fs::create_dir_all(dir.join(sub))?;
    }
    if inst.use_horizon {
        std::fs::create_dir_all(dir.join(crate::horizon_mods::DIR))?;
    }
    save(paths, &inst)?;
    Ok(inst)
}

pub fn duplicate(paths: &Paths, id: &str) -> Result<Instance> {
    let src = get(paths, id)?;
    let mut copy = src.clone();
    copy.name = format!("{} (copy)", src.name);
    copy.id = unique_id(paths, &copy.name);
    copy.created = util::now_ms();
    copy.last_played = None;
    copy.play_seconds = 0;
    util::copy_dir(&src.dir(paths), &copy.dir(paths))?;
    save(paths, &copy)?;
    Ok(copy)
}

pub fn delete(paths: &Paths, id: &str) -> Result<()> {
    let inst = get(paths, id)?;
    std::fs::remove_dir_all(inst.dir(paths))?;
    Ok(())
}
