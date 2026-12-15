use std::{
    os::windows::process::CommandExt,
    path::PathBuf,
    process::{Command, Stdio},
};

use base64::{engine::general_purpose::STANDARD, Engine};

pub fn start() {
    let Some(repository) = option_env!("DESKTOP_CAT_GITHUB_REPO").filter(|s| !s.is_empty()) else {
        return;
    };
    let Some(system) = std::env::var_os("SystemRoot").map(PathBuf::from) else {
        return;
    };
    let Ok(exe) = std::env::current_exe() else {
        return;
    };
    let version = option_env!("DESKTOP_CAT_VERSION").unwrap_or(env!("CARGO_PKG_VERSION"));
    let script: Vec<_> = include_str!("update.ps1")
        .encode_utf16()
        .flat_map(u16::to_le_bytes)
        .collect();
    let log_path = super::settings().with_file_name("update.log");
    if let Some(dir) = log_path.parent() {
        let _ = std::fs::create_dir_all(dir);
    }
    let errors = std::fs::File::create(&log_path).map_or_else(|_| Stdio::null(), Stdio::from);
    let result = Command::new(system.join("System32/WindowsPowerShell/v1.0/powershell.exe"))
        .args(["-NoProfile", "-NonInteractive", "-EncodedCommand"])
        .arg(STANDARD.encode(script))
        .env("DESKTOP_CAT_UPDATE_REPO", repository)
        .env("DESKTOP_CAT_UPDATE_VERSION", version)
        .env("DESKTOP_CAT_UPDATE_EXE", exe)
        .env("DESKTOP_CAT_UPDATE_PID", std::process::id().to_string())
        .env_remove("PSModulePath")
        .stdin(Stdio::null())
        .stdout(Stdio::null())
        .stderr(errors)
        .creation_flags(0x0800_0000)
        .spawn();
    if let Err(error) = result {
        let path = super::settings().with_file_name("update.log");
        if let Some(dir) = path.parent() {
            let _ = std::fs::create_dir_all(dir);
        }
        let _ = std::fs::write(path, format!("Could not start Windows updater: {error}\n"));
    }
}
