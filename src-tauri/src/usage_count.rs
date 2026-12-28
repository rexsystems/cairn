//! Counts how many people use Cairn: one anonymous ping a day to
//! stats.rexsystems.me with a random install ID (made on this computer, not
//! tied to any Minecraft or Microsoft account), the version, OS and CPU.
//! No account names, worlds or files, and the IP address is not stored.
//! Always on, unlike the optional usage events in telemetry.rs; development
//! builds don't count.

use std::path::{Path, PathBuf};
use std::time::Duration;

const URL: &str = "https://stats.rexsystems.me/v1/ping";
const ID_FILE: &str = "usage-id";
const DAY_FILE: &str = "usage-day";
/// Cairn can stay open for days, so the day is checked again now and then.
const RECHECK: Duration = Duration::from_secs(3 * 60 * 60);

fn read(path: &Path) -> Option<String> {
    let s = std::fs::read_to_string(path).ok()?;
    let s = s.trim().to_string();
    (!s.is_empty()).then_some(s)
}

/// The random ID of this install, made the first time it's needed.
fn install_id(dir: &Path) -> String {
    let path = dir.join(ID_FILE);
    if let Some(id) = read(&path) {
        if id.len() == 32 && id.bytes().all(|b| b.is_ascii_hexdigit()) {
            return id;
        }
    }
    let id = uuid::Uuid::new_v4().simple().to_string();
    let _ = std::fs::create_dir_all(dir);
    let _ = std::fs::write(&path, &id);
    id
}

fn body(install_id: &str) -> serde_json::Value {
    serde_json::json!({
        "app": "cairn",
        "install_id": install_id,
        "version": env!("CARGO_PKG_VERSION"),
        "os": std::env::consts::OS,
        "arch": std::env::consts::ARCH,
        "platform": "desktop",
    })
}

async fn ping_once(dir: &Path) {
    let day = chrono::Utc::now().format("%Y-%m-%d").to_string();
    let day_path = dir.join(DAY_FILE);
    if read(&day_path).as_deref() == Some(day.as_str()) {
        return;
    }
    let sent = crate::net::CLIENT
        .post(URL)
        .timeout(Duration::from_secs(15))
        .json(&body(&install_id(dir)))
        .send()
        .await;
    // Offline or blocked: try again at the next check.
    if sent.is_ok_and(|res| res.status().is_success()) {
        let _ = std::fs::write(&day_path, &day);
    }
}

/// Called once at start with Cairn's data folder: pings today, then checks
/// again every few hours.
pub fn start(data_dir: PathBuf) {
    if cfg!(debug_assertions) {
        return;
    }
    tauri::async_runtime::spawn(async move {
        loop {
            ping_once(&data_dir).await;
            tokio::time::sleep(RECHECK).await;
        }
    });
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn only_the_counted_fields_are_sent() {
        let b = body("0123456789abcdef0123456789abcdef");
        let mut keys: Vec<_> = b.as_object().unwrap().keys().cloned().collect();
        keys.sort();
        assert_eq!(
            keys,
            ["app", "arch", "install_id", "os", "platform", "version"]
        );
        assert_eq!(b["app"], "cairn");
    }

    #[test]
    fn the_install_id_is_kept() {
        let dir = std::env::temp_dir().join(format!("cairn-usage-test-{}", std::process::id()));
        let _ = std::fs::remove_dir_all(&dir);
        let a = install_id(&dir);
        assert_eq!(a.len(), 32);
        assert_eq!(a, install_id(&dir));
        let _ = std::fs::remove_dir_all(&dir);
    }
}
