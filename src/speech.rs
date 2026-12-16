use std::{
    io::{self, Write},
    os::windows::process::CommandExt,
    path::PathBuf,
    process::{Child, ChildStdin, Command, Stdio},
    sync::OnceLock,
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

const LITHUANIAN: &str = "aąbcčdeęėfghiįyjklmnoprsštuųūvzž";
const LITHUANIAN_NAMES: [&str; 32] = [
    "a", "a nosinė", "bė", "cė", "čė", "dė", "e", "e nosinė", "ė", "ef", "gė", "ha",
    "i", "i nosinė", "y ilgoji", "jot", "ka", "el", "em", "en", "o", "pė", "er", "es",
    "eš", "tė", "u", "u nosinė", "ū ilgoji", "vė", "zė", "žė",
];

pub fn letter_name(character: char, lithuanian: bool) -> Option<(&'static str, &'static str)> {
    let lower = character.to_lowercase().next()?;
    if lithuanian || !lower.is_ascii() {
        if let Some(index) = LITHUANIAN.chars().position(|letter| letter == lower) {
            return Some(("lt", LITHUANIAN_NAMES[index]));
        }
    }
    if lower.is_ascii_lowercase() {
        return Some(("en", ENGLISH_NAMES[(lower as u8 - b'a') as usize]));
    }
    let index = RUSSIAN.chars().position(|letter| letter == lower)?;
    Some(("ru", RUSSIAN_NAMES[index]))
}

static VOICES: OnceLock<[Vec<String>; 3]> = OnceLock::new();

pub fn scan_voices() {
    std::thread::spawn(|| {
        VOICES.get_or_init(|| {
            let mut voices = [Vec::new(), Vec::new(), Vec::new()];
            let Ok(command) = powershell() else {
                return voices;
            };
            let script = r#"
[Console]::OutputEncoding = New-Object Text.UTF8Encoding($false)
Add-Type -AssemblyName System.Speech
$speaker = New-Object System.Speech.Synthesis.SpeechSynthesizer
try {
    foreach ($voice in $speaker.GetInstalledVoices()) {
        if ($voice.Enabled) {
            $voice.VoiceInfo.Culture.TwoLetterISOLanguageName + '|' + $voice.VoiceInfo.Name
        }
    }
} finally { $speaker.Dispose() }
"#;
            let Ok(output) = encoded_command(command, script).output() else {
                return voices;
            };
            for line in String::from_utf8_lossy(&output.stdout).lines() {
                if let Some((language, name)) = line.split_once('|') {
                    match language {
                        "ru" => voices[0].push(name.to_owned()),
                        "en" => voices[1].push(name.to_owned()),
                        "lt" => voices[2].push(name.to_owned()),
                        _ => {}
                    }
                }
            }
            voices
        });
    });
}

pub fn voices(index: usize) -> &'static [String] {
    VOICES.get().map_or(&[], |voices| voices[index].as_slice())
}

fn powershell() -> io::Result<Command> {
    let system = std::env::var_os("SystemRoot")
        .map(PathBuf::from)
        .ok_or_else(|| io::Error::new(io::ErrorKind::NotFound, "SystemRoot missing"))?;
    Ok(Command::new(
        system.join("System32/WindowsPowerShell/v1.0/powershell.exe"),
    ))
}

fn encoded_command(mut command: Command, script: &str) -> Command {
    let script: Vec<_> = script.encode_utf16().flat_map(u16::to_le_bytes).collect();
    command
        .args(["-NoProfile", "-NonInteractive", "-EncodedCommand"])
        .arg(STANDARD.encode(script))
        .creation_flags(0x0800_0000);
    command
}

pub struct Speaker {
    process: Child,
    input: ChildStdin,
}

impl Speaker {
    pub fn start(voices: &[String; 3]) -> io::Result<Self> {
        let mut process = encoded_command(powershell()?, include_str!("speech.ps1"))
            .env("DESKTOP_CAT_RU_VOICE", &voices[0])
            .env("DESKTOP_CAT_EN_VOICE", &voices[1])
            .env("DESKTOP_CAT_LT_VOICE", &voices[2])
            .stdin(Stdio::piped())
            .stdout(Stdio::null())
            .stderr(Stdio::null())
            .spawn()?;
        let input = process.stdin.take().expect("speech stdin was piped");
        Ok(Self { process, input })
    }

    pub fn say(&mut self, language: &str, name: &str, levels: [u8; 3]) -> io::Result<()> {
        let [speed, pitch, volume] = levels;
        let line = format!(
            "{language} {speed} {pitch} {volume} {}\n",
            STANDARD.encode(name)
        );
        self.input.write_all(line.as_bytes())
    }
}

impl Drop for Speaker {
    fn drop(&mut self) {
        let _ = self.process.kill();
        let _ = self.process.wait();
    }
}
