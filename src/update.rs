use std::{os::windows::process::CommandExt, path::PathBuf, process::Command};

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
    let _ = Command::new(system.join("System32/WindowsPowerShell/v1.0/powershell.exe"))
        .args(["-NoProfile", "-NonInteractive", "-EncodedCommand"])
        .arg(STANDARD.encode(script))
        .env("DESKTOP_CAT_UPDATE_REPO", repository)
        .env("DESKTOP_CAT_UPDATE_VERSION", version)
        .env("DESKTOP_CAT_UPDATE_EXE", exe)
        .env("DESKTOP_CAT_UPDATE_PID", std::process::id().to_string())
        .creation_flags(0x0800_0000)
        .spawn();
}
