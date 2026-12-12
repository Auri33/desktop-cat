use std::{
    io::{self, Write},
    os::windows::process::CommandExt,
    path::PathBuf,
    process::{Child, ChildStdin, Command, Stdio},
};

use base64::{engine::general_purpose::STANDARD, Engine};

const RUSSIAN: &str = "абвгдеёжзийклмнопрстуфхцчшщъыьэюя";
const RUSSIAN_NAMES: [&str; 33] = [
    "а",
    "бэ",
    "вэ",
    "гэ",
    "дэ",
    "е",
    "ё",
    "жэ",
    "зэ",
    "и",
    "и краткое",
    "ка",
    "эль",
    "эм",
    "эн",
    "о",
    "пэ",
    "эр",
    "эс",
    "тэ",
    "у",
    "эф",
    "ха",
    "цэ",
    "чэ",
    "ша",
    "ща",
    "твёрдый знак",
    "ы",
    "мягкий знак",
    "э",
    "ю",
    "я",
];
const ENGLISH_NAMES: [&str; 26] = [
    "ay",
    "bee",
    "cee",
    "dee",
    "ee",
    "eff",
    "gee",
    "aitch",
    "eye",
    "jay",
    "kay",
    "ell",
    "em",
    "en",
    "oh",
    "pee",
    "queue",
    "ar",
    "ess",
    "tee",
    "you",
    "vee",
    "double you",
    "ex",
    "why",
    "zee",
];

pub fn letter_name(character: char) -> Option<(&'static str, &'static str)> {
    let lower = character.to_lowercase().next()?;
    if lower.is_ascii_lowercase() {
        return Some(("en", ENGLISH_NAMES[(lower as u8 - b'a') as usize]));
    }
    let index = RUSSIAN.chars().position(|letter| letter == lower)?;
    Some(("ru", RUSSIAN_NAMES[index]))
}

pub struct Speaker {
    process: Child,
    input: ChildStdin,
}

impl Speaker {
    pub fn start() -> io::Result<Self> {
        let system = std::env::var_os("SystemRoot")
            .map(PathBuf::from)
            .ok_or_else(|| io::Error::new(io::ErrorKind::NotFound, "SystemRoot missing"))?;
        let script: Vec<_> = include_str!("speech.ps1")
            .encode_utf16()
            .flat_map(u16::to_le_bytes)
            .collect();
        let mut process =
            Command::new(system.join("System32/WindowsPowerShell/v1.0/powershell.exe"))
                .args(["-NoProfile", "-NonInteractive", "-EncodedCommand"])
                .arg(STANDARD.encode(script))
                .creation_flags(0x0800_0000)
                .stdin(Stdio::piped())
                .stdout(Stdio::null())
                .stderr(Stdio::null())
                .spawn()?;
        let input = process.stdin.take().expect("speech stdin was piped");
        Ok(Self { process, input })
    }

    pub fn say(&mut self, language: &str, name: &str) -> io::Result<()> {
        let line = format!("{} {}\n", language, STANDARD.encode(name));
        self.input.write_all(line.as_bytes())
    }
}

impl Drop for Speaker {
    fn drop(&mut self) {
        let _ = self.process.kill();
        let _ = self.process.wait();
    }
}
