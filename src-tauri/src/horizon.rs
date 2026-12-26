//! Horizon (Rust Minecraft client) install + launch helpers.
//! https://github.com/horizon-rust/horizon

use crate::instance::{horizon_mc_version, set_horizon_mc_version};
use crate::net::{self, Download, CLIENT};
use crate::paths::Paths;
use crate::settings::Settings;
use crate::tasks::Task;
use anyhow::{anyhow, bail, Context, Result};
use flate2::read::GzDecoder;
use serde_json::Value;
use std::fs::File;
use std::path::{Path, PathBuf};

const RELEASES_API: &str = "https://api.github.com/repos/horizon-rust/horizon/releases";

fn platform_asset_name() -> Result<&'static str> {
    if cfg!(target_os = "linux") && cfg!(target_arch = "x86_64") {
        Ok("horizon-linux-x86_64.tar.gz")
    } else if cfg!(target_os = "macos") && cfg!(target_arch = "aarch64") {
        Ok("horizon-macos-arm64.zip")
    } else if cfg!(target_os = "macos") && cfg!(target_arch = "x86_64") {
        Ok("horizon-macos-x64.zip")
    } else if cfg!(target_os = "windows") && cfg!(target_arch = "x86_64") {
        Ok("horizon-windows-x64.zip")
    } else if cfg!(target_os = "windows") && cfg!(target_arch = "aarch64") {
        Ok("horizon-windows-arm64.zip")
    } else {
        bail!("Horizon has no build for this OS/CPU yet.");
    }
}

/// One folder per installed version: `horizon/client/<version>/`.
fn client_root(paths: &Paths) -> PathBuf {
    paths.root.join("horizon").join("client")
}

fn bin_names() -> &'static [&'static str] {
    if cfg!(windows) {
        &["horizon-client.exe", "horizon_client.exe", "horizon.exe"]
    } else {
        &["horizon-client", "horizon_client", "horizon"]
    }
}

fn find_bin(dir: &Path, names: &[&str]) -> Option<PathBuf> {
    for name in names {
        let p = dir.join(name);
        if p.is_file() {
            return Some(p);
        }
    }
    if let Ok(rd) = std::fs::read_dir(dir) {
        for e in rd.flatten() {
            let p = e.path();
            // `.local` holds the prepared resources: tens of thousands of files, no binaries.
            if p.file_name().is_some_and(|n| n == ".local") {
                continue;
            }
            if p.is_dir() {
                if let Some(found) = find_bin(&p, names) {
                    return Some(found);
                }
            } else if let Some(n) = p.file_name().and_then(|s| s.to_str()) {
                if names.iter().any(|want| n.eq_ignore_ascii_case(want)) {
                    return Some(p);
                }
            }
        }
    }
    None
}

/// What a Horizon build prepares for: the Minecraft version and Java its `horizon-prepare` pins.
#[derive(Debug, Clone, PartialEq, Eq)]
pub struct Target {
    pub minecraft: String,
    pub java_major: u32,
    /// SHA-1 of the Minecraft server jar the build pins, when its `research-lock.json` says.
    pub server_sha1: Option<String>,
}

/// A Minecraft version id that is safe in file names (`26.4.1`, `26.5-pre1`).
fn is_mc_version(v: &str) -> bool {
    !v.is_empty()
        && v.len() <= 32
        && v.starts_with(|c: char| c.is_ascii_digit())
        && v.chars()
            .all(|c| c.is_ascii_alphanumeric() || matches!(c, '.' | '-' | '_'))
}

fn target_from(v: &Value) -> Option<Target> {
    let mc = v.get("minecraft")?;
    // `research-lock.json` nests the pins under `minecraft`; `--launch-api` names them flat.
    let (minecraft, java, sha1) = match mc {
        Value::String(s) => (s.as_str(), v.get("java_major"), None),
        Value::Object(_) => (
            mc["version"].as_str()?,
            mc.get("java_major"),
            mc["server_sha1"].as_str(),
        ),
        _ => return None,
    };
    if !is_mc_version(minecraft) {
        return None;
    }
    Some(Target {
        minecraft: minecraft.to_string(),
        java_major: java
            .and_then(Value::as_u64)
            .and_then(|j| u32::try_from(j).ok())
            .unwrap_or(25),
        server_sha1: sha1.and_then(|s| net::parse_checksum(s, 40)),
    })
}

/// The pins in `research-lock.json` beside `horizon-prepare`.
fn lock_target(release: &Path) -> Option<Target> {
    let text = std::fs::read_to_string(release.join("research-lock.json")).ok()?;
    target_from(&serde_json::from_str(&text).ok()?)
}

/// Ask `horizon-prepare --launch-api` what it prepares for (Horizon's Launch API), falling back to
/// the `research-lock.json` beside it for builds that predate the Launch API.
async fn prepare_target(prep: &Path) -> Result<Target> {
    let release = prep.parent().unwrap_or(Path::new("."));
    let lock = lock_target(release);
    let mut cmd = tokio::process::Command::new(prep);
    cmd.arg("--launch-api")
        .current_dir(release)
        .stdout(std::process::Stdio::piped())
        .stderr(std::process::Stdio::null());
    crate::util::hide_console(&mut cmd);
    let asked = match cmd.output().await {
        Ok(out) if out.status.success() => serde_json::from_slice::<Value>(&out.stdout)
            .ok()
            .and_then(|v| target_from(&v)),
        _ => None,
    };
    let target = match (asked, lock) {
        (Some(mut t), Some(l)) if l.minecraft == t.minecraft => {
            t.server_sha1 = l.server_sha1;
            Some(t)
        }
        (Some(t), _) => Some(t),
        (None, l) => l,
    };
    let target = target.ok_or_else(|| {
        anyhow!("This Horizon build does not say which Minecraft version it plays. Reinstall Horizon from Play.")
    })?;
    set_horizon_mc_version(&target.minecraft);
    Ok(target)
}

/// At startup: the Minecraft version of the newest installed Horizon build, so instance checks and
/// the UI agree with the build that will play before anything is downloaded.
pub fn init_target(paths: &Paths) {
    for dir in installed_versions(&client_root(paths)) {
        let Some(prep) = find_bin(&dir, &["horizon-prepare", "horizon-prepare.exe"]) else {
            continue;
        };
        if let Some(t) = prep.parent().and_then(lock_target) {
            set_horizon_mc_version(&t.minecraft);
            return;
        }
    }
}

/// A version as published on GitHub, under the name Cairn installs it as.
struct ClientRelease {
    version: String,
    url: String,
    size: u64,
    sha256: Option<String>,
}

async fn fetch_release(which: &str) -> Result<Value> {
    Ok(CLIENT
        .get(format!("{RELEASES_API}/{which}"))
        .header("Accept", "application/vnd.github+json")
        .header("X-GitHub-Api-Version", "2022-11-28")
        .send()
        .await
        .context("looking up Horizon releases")?
        .error_for_status()
        .context("GitHub releases API")?
        .json()
        .await?)
}

/// Safe as a folder name: GitHub tags may contain `/`.
fn is_version_name(v: &str) -> bool {
    !v.is_empty()
        && !v.starts_with('.')
        && v.len() <= 64
        && v.chars().all(|c| c.is_ascii_alphanumeric() || matches!(c, '.' | '-' | '_'))
}

/// `nightly-<date>-<commit>`, the name Horizon's own launcher gives the rolling `nightly` release.
/// GitHub names it "Nightly 2026-12-20 · c666da0"; the commit it was built from is the fallback.
fn nightly_version(rel: &Value) -> Option<String> {
    let from_name = rel["name"].as_str().and_then(|name| {
        let (date, commit) = name.strip_prefix("Nightly ")?.split_once('·')?;
        Some(format!("nightly-{}-{}", date.trim(), commit.trim()))
    });
    let from_commit = || {
        let commit = rel["target_commitish"].as_str()?;
        let date = rel["published_at"].as_str()?.get(..10)?;
        (commit.len() >= 7 && commit.bytes().all(|b| b.is_ascii_hexdigit()))
            .then(|| format!("nightly-{date}-{}", &commit[..7]))
    };
    from_name.filter(|v| is_version_name(v)).or_else(from_commit).filter(|v| is_version_name(v))
}

fn release_asset(rel: &Value, version: String, want: &str) -> Option<ClientRelease> {
    let assets = rel["assets"].as_array()?;
    let a = assets.iter().find(|a| a["name"].as_str() == Some(want))?;
    Some(ClientRelease {
        version,
        url: a["browser_download_url"].as_str()?.to_string(),
        size: a["size"].as_u64().unwrap_or(0),
        sha256: a["digest"].as_str().and_then(|d| net::parse_checksum(d, 64)),
    })
}

/// Since 2026-10-28 Horizon publishes only the Nightly, under the moving `nightly` tag; no new
/// `vX.Y.Z` release is made, and v0.2.97 stays GitHub's "latest" for launchers that predate that.
async fn latest_release() -> Result<ClientRelease> {
    let want = platform_asset_name()?;
    let nightly = fetch_release("tags/nightly").await;
    if let Ok(rel) = &nightly {
        if let Some(found) = nightly_version(rel).and_then(|v| release_asset(rel, v, want)) {
            return Ok(found);
        }
    }
    let rel = fetch_release("latest").await.map_err(|e| nightly.err().unwrap_or(e))?;
    rel["tag_name"]
        .as_str()
        .filter(|t| is_version_name(t))
        .and_then(|tag| release_asset(&rel, tag.to_string(), want))
        .ok_or_else(|| anyhow!("Horizon has no {want} build on GitHub right now."))
}

/// Installed version folders, most recently installed first.
fn installed_versions(root: &Path) -> Vec<PathBuf> {
    let mut found: Vec<(std::time::SystemTime, PathBuf)> = std::fs::read_dir(root)
        .into_iter()
        .flatten()
        .flatten()
        .filter(|e| e.file_name().to_str().is_some_and(is_version_name))
        .filter(|e| e.path().is_dir())
        .map(|e| {
            let when = e.metadata().and_then(|m| m.modified()).unwrap_or(std::time::UNIX_EPOCH);
            (when, e.path())
        })
        .collect();
    found.sort_by_key(|(when, _)| std::cmp::Reverse(*when));
    found.into_iter().map(|(_, p)| p).collect()
}

fn extract_archive(archive: &Path, dest: &Path) -> Result<()> {
    std::fs::create_dir_all(dest)?;
    let name = archive.file_name().and_then(|s| s.to_str()).unwrap_or("");
    if name.ends_with(".zip") {
        let mut z = zip::ZipArchive::new(File::open(archive)?)?;
        z.extract(dest)?;
    } else {
        let gz = GzDecoder::new(File::open(archive)?);
        let mut t = tar::Archive::new(gz);
        t.unpack(dest)?;
    }
    Ok(())
}

/// Install the current Horizon Nightly if it is not installed yet, and return its `horizon-client`.
/// Offline, or when GitHub refuses (60 unauthenticated calls an hour), the newest installed version plays.
pub async fn ensure_client(paths: &Paths, task: &Task) -> Result<PathBuf> {
    let names = bin_names();
    let root = client_root(paths);

    task.stage("Checking for Horizon updates", 0, 0);
    let release = match latest_release().await {
        Ok(r) => r,
        Err(e) => {
            if let Some(bin) = installed_versions(&root).iter().find_map(|d| find_bin(d, names)) {
                return Ok(bin);
            }
            return Err(e);
        }
    };
    let dest_dir = root.join(&release.version);
    if let Some(bin) = find_bin(&dest_dir, names) {
        return Ok(bin);
    }

    let archive_name = release.url.rsplit('/').next().unwrap_or("horizon.bin");
    // Every Nightly's archive has the same name, so the cache keeps one folder per version.
    let archive = paths.cache.join("horizon").join(&release.version).join(archive_name);
    task.stage(&format!("Downloading Horizon {}", release.version), 0, 1);
    net::download(&Download {
        url: release.url.clone(),
        dest: archive.clone(),
        sha1: None,
        sha256: release.sha256.clone(),
        size: (release.size > 0).then_some(release.size),
    })
    .await
    .context("downloading Horizon")?;

    task.stage(&format!("Installing Horizon {}", release.version), 1, 1);
    // Unpacked beside its final place and renamed when complete, so a failed or interrupted
    // install never looks like an installed version.
    let staging = root.join(format!(".{}.partial", release.version));
    let _ = std::fs::remove_dir_all(&staging);
    std::fs::create_dir_all(&staging)?;
    if let Err(e) = extract_archive(&archive, &staging) {
        let _ = std::fs::remove_dir_all(&staging);
        return Err(e).context("extracting Horizon");
    }
    let bin = find_bin(&staging, names).ok_or_else(|| anyhow!("horizon-client missing after extract"))?;
    #[cfg(unix)]
    {
        use std::os::unix::fs::PermissionsExt;
        if let Some(parent) = bin.parent() {
            for tool in ["horizon-client", "horizon-prepare", "horizon-ctl", "horizon-server"] {
                let p = parent.join(tool);
                if p.is_file() {
                    let mut perms = std::fs::metadata(&p)?.permissions();
                    perms.set_mode(0o755);
                    std::fs::set_permissions(&p, perms)?;
                }
            }
        }
        let mut perms = std::fs::metadata(&bin)?.permissions();
        perms.set_mode(0o755);
        std::fs::set_permissions(&bin, perms)?;
    }
    let _ = std::fs::remove_dir_all(&dest_dir);
    std::fs::rename(&staging, &dest_dir).context("installing Horizon")?;
    let _ = std::fs::remove_dir_all(archive.parent().unwrap_or(&archive));

    find_bin(&dest_dir, names).ok_or_else(|| anyhow!("horizon-client missing after install"))
}

/// Remove installed versions other than `keep`, once a launch no longer needs them.
fn remove_old_versions(paths: &Paths, keep: &[&Path]) {
    for dir in installed_versions(&client_root(paths)) {
        if !keep.iter().any(|k| k.starts_with(&dir)) {
            let _ = std::fs::remove_dir_all(&dir);
        }
    }
}

fn sibling_tool(client_bin: &Path, stem: &str) -> Option<PathBuf> {
    let parent = client_bin.parent()?;
    let name = if cfg!(windows) {
        format!("{stem}.exe")
    } else {
        stem.to_string()
    };
    let p = parent.join(name);
    p.is_file().then_some(p)
}

fn with_java_env(cmd: &mut tokio::process::Command, java_bin: &Path) -> Result<()> {
    let bin_dir = java_bin
        .parent()
        .ok_or_else(|| anyhow!("Java path has no bin folder"))?;
    let home = bin_dir
        .parent()
        .ok_or_else(|| anyhow!("Java path has no JAVA_HOME"))?;
    cmd.env("JAVA_HOME", home);
    let mut entries = vec![bin_dir.to_path_buf()];
    if let Some(path) = std::env::var_os("PATH") {
        entries.extend(std::env::split_paths(&path));
    }
    let joined = std::env::join_paths(entries).context("building PATH for horizon-prepare")?;
    cmd.env("PATH", joined);
    Ok(())
}

fn server_jar_name(version: &str) -> String {
    format!("horizon-{version}-server.jar")
}

/// The server jar `horizon-prepare` checks against its pins. Mojang's version JSON gives its URL and
/// SHA-1; a cached jar that doesn't match is downloaded again, and jars kept for other Minecraft
/// versions (an earlier Horizon target) are removed.
async fn ensure_server_jar(
    paths: &Paths,
    vjson: &Value,
    target: &Target,
    task: &Task,
) -> Result<PathBuf> {
    let v = &target.minecraft;
    let s = vjson
        .pointer("/downloads/server")
        .ok_or_else(|| anyhow!("Mojang has no server jar for Minecraft {v}"))?;
    let url = s["url"]
        .as_str()
        .ok_or_else(|| anyhow!("Minecraft {v} server download URL is missing"))?;
    let mojang_sha1 = s["sha1"].as_str().and_then(|h| net::parse_checksum(h, 40));
    if let (Some(pinned), Some(mojang)) = (&target.server_sha1, &mojang_sha1) {
        if !pinned.eq_ignore_ascii_case(mojang) {
            bail!(
                "Horizon pins a different Minecraft {v} server jar ({pinned}) than Mojang publishes now ({mojang}). \
                 A newer Horizon Nightly should follow Mojang; try again later."
            );
        }
    }
    let name = server_jar_name(v);
    if let Ok(rd) = std::fs::read_dir(&paths.cache) {
        for e in rd.flatten() {
            let n = e.file_name();
            let n = n.to_string_lossy();
            if n.starts_with("horizon-") && n.ends_with("-server.jar") && n != name {
                let _ = std::fs::remove_file(e.path());
            }
        }
    }
    let dest = paths.cache.join(name);
    task.stage(&format!("Downloading the Minecraft {v} server jar"), 0, 1);
    net::download(&Download {
        url: url.to_string(),
        dest: dest.clone(),
        sha1: mojang_sha1.or_else(|| target.server_sha1.clone()),
        sha256: None,
        size: s["size"].as_u64(),
    })
    .await
    .context("downloading the Minecraft server jar for Horizon")?;
    Ok(dest)
}

async fn run_horizon_prepare(
    prep: &Path,
    root: &Path,
    server_jar: &Path,
    minecraft_dir: &Path,
    java_bin: &Path,
    task: &Task,
) -> Result<()> {
    task.stage("Preparing Horizon resources (first launch only)", 0, 0);
    let mut cmd = tokio::process::Command::new(prep);
    cmd.arg("--prepare")
        .arg("--server-jar")
        .arg(server_jar)
        .arg("--minecraft-dir")
        .arg(minecraft_dir)
        .arg("--root")
        .arg(root)
        .current_dir(root)
        .stdout(std::process::Stdio::piped())
        .stderr(std::process::Stdio::piped());
    with_java_env(&mut cmd, java_bin)?;
    crate::util::hide_console(&mut cmd);
    let out = cmd.output().await.context("starting horizon-prepare")?;
    let log = String::from_utf8_lossy(&out.stdout).to_string() + &String::from_utf8_lossy(&out.stderr);
    let _ = std::fs::write(root.join("cairn-prepare.log"), &log);
    if !out.status.success() {
        let tail: Vec<&str> = log.lines().rev().take(8).collect();
        bail!(
            "horizon-prepare failed. Last output: {}",
            tail.into_iter().rev().collect::<Vec<_>>().join(" | ")
        );
    }

    // Sounds are optional (~380 MB); silence is better than failing the launch.
    task.stage("Importing Horizon sounds", 0, 0);
    let mut sounds = tokio::process::Command::new(prep);
    sounds
        .arg("sounds")
        .arg("--minecraft-dir")
        .arg(minecraft_dir)
        .arg("--root")
        .arg(root)
        .current_dir(root)
        .stdout(std::process::Stdio::piped())
        .stderr(std::process::Stdio::piped());
    with_java_env(&mut sounds, java_bin)?;
    crate::util::hide_console(&mut sounds);
    let s_out = sounds.output().await.context("starting horizon-prepare sounds")?;
    let s_log = String::from_utf8_lossy(&s_out.stdout).to_string() + &String::from_utf8_lossy(&s_out.stderr);
    let _ = std::fs::write(root.join("cairn-prepare-sounds.log"), &s_log);
    Ok(())
}

/// Where `horizon-prepare --root <release>` writes its resources for Minecraft `version`.
fn resources_of(release: &Path, version: &str) -> PathBuf {
    release.join(".local").join("horizon-client").join(version)
}

/// `horizon-prepare --check`: true when `resources` are complete and current for this preparer.
/// It runs no Java and reads no game files, so it is cheap to ask before every launch.
async fn resources_current(prep: &Path, release: &Path, resources: &Path) -> bool {
    if !resources.join("horizon-resources.json").is_file() {
        return false;
    }
    let mut cmd = tokio::process::Command::new(prep);
    cmd.arg("--check")
        .arg("--root")
        .arg(release)
        .arg("--output")
        .arg(resources)
        .current_dir(release)
        .stdout(std::process::Stdio::null())
        .stderr(std::process::Stdio::null());
    crate::util::hide_console(&mut cmd);
    cmd.status().await.is_ok_and(|s| s.success())
}

/// Resources another Horizon version prepared: Cairn's older versions, then the official launcher's.
fn prepared_elsewhere(paths: &Paths, release: &Path, version: &str) -> Vec<(PathBuf, bool)> {
    let mut found = Vec::new();
    for dir in installed_versions(&client_root(paths)) {
        if let Some(other) = find_bin(&dir, &["horizon-prepare", "horizon-prepare.exe"]).and_then(|p| p.parent().map(Path::to_path_buf)) {
            if other != release {
                found.push((resources_of(&other, version), true));
            }
        }
    }
    if let Some(data) = dirs::data_dir() {
        for dir in installed_versions(&data.join("horizon-launcher").join("versions")) {
            found.push((resources_of(&dir, version), false));
        }
    }
    found
}

/// Prepared resources for the Horizon version of `client_bin`. A new Nightly reuses the resources an
/// earlier version prepared when its preparer accepts them (the same output version and pinned
/// jars); otherwise `horizon-prepare` runs once for it. Returns the resources and the pins of the
/// build (the Minecraft version it plays).
pub async fn ensure_resources(
    paths: &Paths,
    settings: &Settings,
    client_bin: &Path,
    task: &Task,
) -> Result<(PathBuf, Target)> {
    let prep = sibling_tool(client_bin, "horizon-prepare").ok_or_else(|| {
        anyhow!("horizon-prepare is missing next to the Horizon client. Reinstall Horizon from Play.")
    })?;
    let release = prep
        .parent()
        .ok_or_else(|| anyhow!("horizon-prepare has no parent folder"))?
        .to_path_buf();
    let pins = prepare_target(&prep).await?;
    let version = pins.minecraft.clone();
    let target = resources_of(&release, &version);

    task.stage("Checking Horizon resources", 0, 0);
    if resources_current(&prep, &release, &target).await {
        return Ok((target, pins));
    }
    for (other, owned) in prepared_elsewhere(paths, &release, &version) {
        if !resources_current(&prep, &release, &other).await {
            continue;
        }
        // An older Cairn version is removed after this launch: move its `.local` (resources and the
        // exporters' scratch files) into the new version. The official launcher's stays where it is.
        let (from, to) = (other.ancestors().nth(2), release.join(".local"));
        if owned && !to.exists() {
            if let Some(from) = from {
                if std::fs::rename(from, &to).is_ok() {
                    return Ok((target, pins));
                }
            }
        }
        return Ok((other, pins));
    }

    task.stage(&format!("Installing Minecraft {version} for Horizon"), 0, 0);
    // Scratch dir only matters for virtual/map_to_resources asset layouts; 26.x uses the object store.
    let scratch = paths.cache.join("horizon-prepare-scratch");
    std::fs::create_dir_all(&scratch)?;
    let installed = crate::mc::install::install_version(
        paths,
        &version,
        &scratch,
        task,
        settings.concurrent_downloads,
    )
    .await
    .context("installing Minecraft for Horizon prepare")?;
    let server_jar = ensure_server_jar(paths, &installed.json, &pins, task).await?;
    let java_bin = crate::java::ensure(paths, settings, pins.java_major, task)
        .await
        .with_context(|| format!("Java {} is required to prepare Horizon resources", pins.java_major))?;

    run_horizon_prepare(
        &prep,
        &release,
        &server_jar,
        &paths.meta,
        Path::new(&java_bin),
        task,
    )
    .await?;

    if !resources_current(&prep, &release, &target).await {
        bail!(
            "horizon-prepare finished but {} is still incomplete. Its log is in {}.",
            target.display(),
            release.join("cairn-prepare.log").display()
        );
    }
    Ok((target, pins))
}

/// Before a Horizon launch: Horizon plays vanilla only. The Minecraft version is settled once the
/// build is known ([`prepare_launch`]), since a new Nightly can move Horizon to a newer one.
pub fn validate_instance(inst: &crate::instance::Instance) -> Result<()> {
    if inst.use_horizon && inst.loader != "vanilla" {
        bail!("Horizon only works with vanilla Minecraft {}.", horizon_mc_version());
    }
    Ok(())
}

/// Persist offline display name so Horizon does not invent `Player#####`.
pub fn write_offline_player_name(game_home: &Path, name: &str) -> Result<()> {
    let name = name.trim();
    if name.is_empty() || name.chars().count() > 16 {
        bail!("Player name must be 1–16 characters");
    }
    std::fs::write(game_home.join("horizon-player.txt"), format!("name:{name}\n"))?;
    Ok(())
}

/// One-shot Microsoft session file for Horizon (`--session-file`). Mode 0600; Horizon deletes it after read.
pub fn write_ms_session_file(game_home: &Path, acc: &crate::accounts::Account) -> Result<PathBuf> {
    if acc.kind != "microsoft" {
        bail!("not a Microsoft account");
    }
    if acc.mc_token.is_empty() {
        bail!("Sign in to {} again from Accounts.", acc.username);
    }
    let dir = game_home.join(".cairn");
    std::fs::create_dir_all(&dir)?;
    let path = dir.join("horizon-session.json");
    let body = serde_json::json!({
        "name": acc.username,
        "uuid": acc.uuid,
        "access_token": acc.mc_token,
        "user_type": "msa",
    });
    std::fs::write(&path, serde_json::to_vec(&body)?)?;
    #[cfg(unix)]
    {
        use std::os::unix::fs::PermissionsExt;
        let mut perms = std::fs::metadata(&path)?.permissions();
        perms.set_mode(0o600);
        std::fs::set_permissions(&path, perms)?;
    }
    Ok(path)
}

/// Binary, args, and game home (`HORIZON_HOME`) for spawning the client.
#[allow(clippy::too_many_arguments)]
pub async fn prepare_launch(
    paths: &Paths,
    settings: &Settings,
    inst: &mut crate::instance::Instance,
    task: &Task,
    world: Option<&str>,
    server: Option<&str>,
    width: u32,
    height: u32,
) -> Result<(PathBuf, Vec<String>, PathBuf)> {
    validate_instance(inst)?;
    let bin = ensure_client(paths, task).await?;
    let (resources, pins) = ensure_resources(paths, settings, &bin, task).await?;
    remove_old_versions(paths, &[&bin, &resources]);
    // Horizon plays one Minecraft version, and moves to new ones on its Nightly. A Horizon instance
    // follows it, so its Java launches (Horizon off) and mods match the worlds Horizon writes.
    if inst.mc_version != pins.minecraft {
        task.stage(&format!("Moving this instance to Minecraft {} for Horizon", pins.minecraft), 0, 0);
        inst.mc_version = pins.minecraft.clone();
        inst.launch_version = None;
        crate::instance::save(paths, inst).context("saving the instance's new Minecraft version")?;
    }

    let game_home = inst.dir(paths);
    std::fs::create_dir_all(game_home.join("saves"))?;

    let mut args = vec![
        "--resources".into(),
        resources.display().to_string(),
        "--width".into(),
        width.to_string(),
        "--height".into(),
        height.to_string(),
    ];
    if let Some(w) = world {
        args.push("--world".into());
        args.push(w.to_string());
    }
    if let Some(s) = server {
        args.push("--server".into());
        args.push(s.to_string());
    }
    Ok((bin, args, game_home))
}

#[cfg(test)]
mod tests {
    use super::*;
    use serde_json::json;

    #[test]
    fn reads_the_pins_from_the_lock_and_from_the_launch_api() {
        let lock = json!({"minecraft": {"version": "26.4.1", "server_sha1": "20079A472E74225DC17F924AE69EB7710B372F58", "java_major": 25}});
        assert_eq!(
            target_from(&lock),
            Some(Target {
                minecraft: "26.4.1".into(),
                java_major: 25,
                server_sha1: Some("20079a472e74225dc17f924ae69eb7710b372f58".into())
            })
        );
        let api = json!({"launch_api": "0.1.1", "horizon": "nightly-2026-12-25", "minecraft": "26.4.1", "java_major": 26});
        assert_eq!(
            target_from(&api),
            Some(Target {
                minecraft: "26.4.1".into(),
                java_major: 26,
                server_sha1: None
            })
        );
        // A version that is not a plain id never becomes a file or folder name.
        assert_eq!(target_from(&json!({"minecraft": "../../x"})), None);
        assert_eq!(
            target_from(&json!({"minecraft": {"version": "26.4/1"}})),
            None
        );
        assert_eq!(target_from(&json!({})), None);
        assert!(is_mc_version("26.5-pre1") && !is_mc_version(".26") && !is_mc_version(""));
    }

    #[cfg(unix)]
    #[tokio::test]
    async fn asks_the_preparer_and_falls_back_to_its_lock() {
        use std::os::unix::fs::PermissionsExt;
        let dir = std::env::temp_dir().join(format!("cairn-horizon-target-{}", std::process::id()));
        let _ = std::fs::remove_dir_all(&dir);
        std::fs::create_dir_all(&dir).unwrap();
        let prep = dir.join("horizon-prepare");
        let write_prep = |body: &str| {
            std::fs::write(&prep, format!("#!/bin/sh\n{body}\n")).unwrap();
            std::fs::set_permissions(&prep, std::fs::Permissions::from_mode(0o755)).unwrap();
        };
        std::fs::write(
            dir.join("research-lock.json"),
            r#"{"minecraft": {"version": "26.4.1", "server_sha1": "20079a472e74225dc17f924ae69eb7710b372f58", "java_major": 25}}"#,
        )
        .unwrap();
        write_prep(
            r#"[ "$1" = --launch-api ] && echo '{"launch_api": "0.1.1", "minecraft": "26.4.1", "java_major": 25}'"#,
        );
        let t = prepare_target(&prep).await.unwrap();
        assert_eq!((t.minecraft.as_str(), t.java_major), ("26.4.1", 25));
        assert_eq!(
            t.server_sha1.as_deref(),
            Some("20079a472e74225dc17f924ae69eb7710b372f58")
        );
        // An older preparer without the Launch API: the lock beside it still says.
        write_prep("echo 'unrecognized argument' >&2; exit 2");
        assert_eq!(prepare_target(&prep).await.unwrap().minecraft, "26.4.1");
        std::fs::remove_file(dir.join("research-lock.json")).unwrap();
        assert!(prepare_target(&prep).await.is_err());
        let _ = std::fs::remove_dir_all(&dir);
    }

    /// Against a real Horizon build: `CAIRN_TEST_HORIZON_PREPARE=/path/to/horizon-prepare cargo test`.
    #[tokio::test]
    async fn a_real_horizon_build_names_its_minecraft_version() {
        let Ok(prep) = std::env::var("CAIRN_TEST_HORIZON_PREPARE") else {
            return;
        };
        let t = prepare_target(Path::new(&prep)).await.unwrap();
        eprintln!("{t:?}");
        assert!(is_mc_version(&t.minecraft));
        assert!(t.server_sha1.is_some());
    }

    #[test]
    fn nightly_installs_under_its_date_and_commit() {
        let rel = json!({"name": "Nightly 2026-12-20 · c666da0", "target_commitish": "c666da0ce8ba97d5542e9d321d40f9df10455e29"});
        assert_eq!(nightly_version(&rel).as_deref(), Some("nightly-2026-12-20-c666da0"));
    }

    #[test]
    fn nightly_without_the_usual_name_falls_back_to_its_commit() {
        let rel = json!({"name": "Nightly", "target_commitish": "7ec3f5b46c2cd06bff377e8080bffef3e7edff19", "published_at": "2026-12-14T01:08:56Z"});
        assert_eq!(nightly_version(&rel).as_deref(), Some("nightly-2026-12-14-7ec3f5b"));
        assert_eq!(nightly_version(&json!({"name": "Nightly ../x · y/z"})), None);
    }

    #[test]
    fn version_names_stay_inside_the_client_folder() {
        assert!(is_version_name("v0.2.97"));
        assert!(is_version_name("nightly-2026-12-20-c666da0"));
        for bad in ["", "..", ".v1.partial", "launcher@0.2.111", "a/b", "a\\b"] {
            assert!(!is_version_name(bad), "{bad}");
        }
    }

    #[test]
    fn picks_this_platforms_asset_with_its_checksum() {
        let rel = json!({"assets": [
            {"name": "horizon-source.tar.gz", "browser_download_url": "https://x/src", "size": 1},
            {"name": "horizon-linux-x86_64.tar.gz", "browser_download_url": "https://x/linux", "size": 95467765,
             "digest": "sha256:8c3bbbec807e5b5c3685436afee7d4112fdf83657eb3982ca9b8c0fe3a0d02bc"}
        ]});
        let a = release_asset(&rel, "nightly-2026-12-20-c666da0".into(), "horizon-linux-x86_64.tar.gz").unwrap();
        assert_eq!(a.url, "https://x/linux");
        assert_eq!(a.size, 95467765);
        assert_eq!(a.sha256.as_deref(), Some("8c3bbbec807e5b5c3685436afee7d4112fdf83657eb3982ca9b8c0fe3a0d02bc"));
        assert!(release_asset(&rel, "x".into(), "horizon-windows-x64.zip").is_none());
    }
}
