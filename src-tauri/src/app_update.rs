//! Launcher updates with a stable and a beta channel.
//!
//! Stable is the original `latest.json` that every installed build already reads, so
//! older builds keep updating. Beta lives next to it under `beta/latest.json`.

use anyhow::{Context, Result};
use serde::Serialize;
use tauri::AppHandle;
use tauri_plugin_updater::{Update, UpdaterExt};

const STABLE_ENDPOINT: &str = "https://pub-f68c946cc3b343619b3faea90c762d28.r2.dev/latest.json";
const BETA_ENDPOINT: &str = "https://pub-f68c946cc3b343619b3faea90c762d28.r2.dev/beta/latest.json";

pub fn endpoint(channel: &str) -> &'static str {
    if channel == "beta" { BETA_ENDPOINT } else { STABLE_ENDPOINT }
}

/// The update found by the last check, waiting for the user to install it.
#[derive(Default)]
pub struct Pending(tokio::sync::Mutex<Option<Update>>);

#[derive(Serialize, Debug)]
#[serde(rename_all = "camelCase")]
pub struct AppUpdate {
    pub version: String,
    pub current_version: String,
    pub notes: Option<String>,
    pub channel: String,
}

pub async fn check(app: &AppHandle, pending: &Pending, channel: &str) -> Result<Option<AppUpdate>> {
    // Flatpak installs update through `flatpak update`; the bundled files can't be replaced.
    if std::env::var_os("FLATPAK_ID").is_some() {
        return Ok(None);
    }
    let url = endpoint(channel).parse().context("update endpoint")?;
    let found = app.updater_builder().endpoints(vec![url])?.build()?.check().await?;
    let view = found.as_ref().map(|u| AppUpdate {
        version: u.version.clone(),
        current_version: u.current_version.clone(),
        notes: u.body.clone(),
        channel: channel.to_string(),
    });
    *pending.0.lock().await = found;
    Ok(view)
}

pub async fn install(pending: &Pending) -> Result<()> {
    // Cloned, not taken: after a cancelled password prompt "Update now" must still work.
    let update = pending.0.lock().await.clone().context("No update is waiting. Check for updates again.")?;
    #[cfg(target_os = "linux")]
    if let Some(package) = linux::Package::current() {
        // download() checks the minisign signature against the pubkey in tauri.conf.json.
        let bytes = update.download(|_, _| {}, || {}).await?;
        return tokio::task::spawn_blocking(move || linux::install(package, &update, &bytes)).await?;
    }
    update.download_and_install(|_, _| {}, || {}).await?;
    Ok(())
}

/// The updater plugin installs a .deb or .rpm with `pkexec`, and when that fails it asks for the
/// password again through zenity/kdialog and then plain `sudo`. RPM 6 (Fedora 43 and later) refuses
/// packages without a GPG signature, and ours have none, so every update asked for the password
/// twice and still failed. Here the package is installed with a single prompt, and rpm checks its
/// digests but not the GPG signature: the minisign check in `download()` already covers that.
#[cfg(target_os = "linux")]
mod linux {
    use anyhow::{bail, Context, Result};
    use std::process::Command;
    use tauri::utils::config::BundleType;
    use tauri_plugin_updater::Update;

    #[derive(Clone, Copy)]
    pub enum Package {
        Deb,
        Rpm,
    }

    impl Package {
        pub fn current() -> Option<Self> {
            match tauri::utils::platform::bundle_type()? {
                BundleType::Deb => Some(Package::Deb),
                BundleType::Rpm => Some(Package::Rpm),
                _ => None,
            }
        }

        pub(super) fn command(self, file: &std::path::Path) -> Vec<std::ffi::OsString> {
            match self {
                Package::Deb => vec!["dpkg".into(), "-i".into(), file.into()],
                Package::Rpm => vec![
                    "rpm".into(),
                    "-U".into(),
                    "--define".into(),
                    "_pkgverify_level digest".into(),
                    file.into(),
                ],
            }
        }

        fn extension(self) -> &'static str {
            match self {
                Package::Deb => "deb",
                Package::Rpm => "rpm",
            }
        }
    }

    pub fn install(package: Package, update: &Update, bytes: &[u8]) -> Result<()> {
        let dir = std::env::temp_dir().join(format!("cairn-update-{}", std::process::id()));
        std::fs::create_dir_all(&dir).context("creating a folder for the update")?;
        let file = dir.join(format!("cairn-{}.{}", update.version, package.extension()));
        std::fs::write(&file, bytes).context("saving the update package")?;
        let result = run_pkexec(package, &file, update, bytes);
        let _ = std::fs::remove_dir_all(&dir);
        result
    }

    fn run_pkexec(package: Package, file: &std::path::Path, update: &Update, bytes: &[u8]) -> Result<()> {
        let out = match Command::new("pkexec").args(package.command(file)).output() {
            Ok(out) => out,
            // No polkit agent binary: let the plugin try its zenity/sudo route instead.
            Err(e) if e.kind() == std::io::ErrorKind::NotFound => {
                update.install(bytes)?;
                return Ok(());
            }
            Err(e) => return Err(e).context("starting pkexec"),
        };
        match out.status.code() {
            Some(0) => Ok(()),
            // pkexec: 126 when the password dialog is dismissed, 127 when authorization fails.
            Some(126) => bail!("Update cancelled. Cairn needs your password to install it."),
            Some(127) => bail!("Update not installed: authorization failed."),
            _ => {
                let log = String::from_utf8_lossy(&out.stderr);
                let log = log.trim();
                if log.is_empty() {
                    bail!("Update not installed: the package manager exited with {}.", out.status);
                }
                bail!("Update not installed: {log}");
            }
        }
    }
}

#[cfg(test)]
mod tests {
    #[test]
    fn stable_is_the_original_manifest() {
        // Builds already in users' hands read this URL from tauri.conf.json; it must not move.
        let conf: serde_json::Value = serde_json::from_str(include_str!("../tauri.conf.json")).unwrap();
        assert_eq!(conf["plugins"]["updater"]["endpoints"][0], super::endpoint("stable"));
        assert_eq!(super::endpoint("anything-else"), super::endpoint("stable"));
        assert!(super::endpoint("beta").ends_with("/beta/latest.json"));
    }

    #[cfg(target_os = "linux")]
    #[test]
    fn rpm_updates_check_digests_but_not_the_missing_gpg_signature() {
        // release.yml's verify-rpm-update job installs the package with this same command.
        let args = super::linux::Package::Rpm.command(std::path::Path::new("/tmp/cairn.rpm"));
        let args: Vec<_> = args.iter().map(|a| a.to_str().unwrap()).collect();
        assert_eq!(args, ["rpm", "-U", "--define", "_pkgverify_level digest", "/tmp/cairn.rpm"]);
    }
}
