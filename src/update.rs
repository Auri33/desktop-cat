use std::{
    os::windows::process::CommandExt,
    path::PathBuf,
    process::{Child, Command, Stdio},
    sync::Mutex,
};

use base64::{engine::general_purpose::STANDARD, Engine};

pub const VERSION: &str = match option_env!("DESKTOP_CAT_VERSION") {
    Some(version) => version,
    None => env!("CARGO_PKG_VERSION"),
};

pub fn start() {
    if configured() {
        let _ = launch(None);
    }
}

pub fn configured() -> bool {
    option_env!("DESKTOP_CAT_GITHUB_REPO").is_some_and(|repo| !repo.is_empty())
}

static MANUAL_CHECK: Mutex<Option<Child>> = Mutex::new(None);

pub fn check(messages: [&str; 4]) -> std::io::Result<()> {
    let mut running = MANUAL_CHECK.lock().unwrap();
    if let Some(child) = running.as_mut() {
        if child.try_wait()?.is_none() {
            return Ok(());
        }
    }
    *running = Some(launch(Some(messages))?);
    Ok(())
}

fn launch(messages: Option<[&str; 4]>) -> std::io::Result<Child> {
    let repository = option_env!("DESKTOP_CAT_GITHUB_REPO").unwrap_or_default();
    let system = std::env::var_os("SystemRoot").map(PathBuf::from)
        .ok_or_else(|| std::io::Error::new(std::io::ErrorKind::NotFound, "SystemRoot missing"))?;
    let exe = std::env::current_exe()?;
    let script: Vec<_> = include_str!("update.ps1")
        .encode_utf16()
        .flat_map(u16::to_le_bytes)
        .collect();
    let log_path = super::settings().with_file_name("update.log");
    if let Some(dir) = log_path.parent() {
        let _ = std::fs::create_dir_all(dir);
    }
    let mut command = Command::new(system.join("System32/WindowsPowerShell/v1.0/powershell.exe"));
    let errors = if let Some([title, latest, available, failed]) = messages {
        command.env("DESKTOP_CAT_UPDATE_TITLE", title)
            .env("DESKTOP_CAT_UPDATE_LATEST", latest)
            .env("DESKTOP_CAT_UPDATE_AVAILABLE", available)
            .env("DESKTOP_CAT_UPDATE_FAILED", failed);
        Stdio::null()
    } else {
        std::fs::File::create(&log_path).map_or_else(|_| Stdio::null(), Stdio::from)
    };
    let result = command
        .args(["-NoProfile", "-NonInteractive", "-EncodedCommand"])
        .arg(STANDARD.encode(script))
        .env("DESKTOP_CAT_UPDATE_REPO", repository)
        .env("DESKTOP_CAT_UPDATE_VERSION", VERSION)
        .env("DESKTOP_CAT_UPDATE_EXE", exe)
        .env("DESKTOP_CAT_UPDATE_PID", std::process::id().to_string())
        .env_remove("PSModulePath")
        .stdin(Stdio::null())
        .stdout(Stdio::null())
        .stderr(errors)
        .creation_flags(0x0800_0000)
        .spawn();
    if let Err(error) = &result {
        if messages.is_none() {
            let _ = std::fs::write(log_path, format!("Could not start Windows updater: {error}\n"));
        }
    }
    result
}
