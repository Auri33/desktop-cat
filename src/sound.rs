use std::{collections::hash_map::RandomState, hash::BuildHasher, ptr::null_mut, sync::OnceLock};

use winapi::um::playsoundapi::{PlaySoundW, SND_ASYNC, SND_MEMORY, SND_NODEFAULT, SND_NOSTOP};

const MEOWS: [&[u8]; 4] = [
    include_bytes!("../assets/meow/meow-1.wav"),
    include_bytes!("../assets/meow/meow-2.wav"),
    include_bytes!("../assets/meow/meow-3.wav"),
    include_bytes!("../assets/meow/meow-4.wav"),
];

const BELLS: [&[u8]; 4] = [
    include_bytes!("../assets/holiday/bells-1.wav"),
    include_bytes!("../assets/holiday/bells-2.wav"),
    include_bytes!("../assets/holiday/bells-3.wav"),
    include_bytes!("../assets/holiday/bells-4.wav"),
];

const GRIFFIN: [&[u8]; 11] = [
    include_bytes!("../assets/griffin/voice-1.wav"),
    include_bytes!("../assets/griffin/voice-2.wav"),
    include_bytes!("../assets/griffin/voice-3.wav"),
    include_bytes!("../assets/griffin/voice-4.wav"),
    include_bytes!("../assets/griffin/voice-5.wav"),
    include_bytes!("../assets/griffin/voice-6.wav"),
    include_bytes!("../assets/griffin/voice-7.wav"),
    include_bytes!("../assets/griffin/voice-8.wav"),
    include_bytes!("../assets/griffin/voice-9.wav"),
    include_bytes!("../assets/griffin/voice-10.wav"),
    include_bytes!("../assets/griffin/voice-11.wav"),
];

const WALL_E: [&[u8]; 4] = [
    include_bytes!("../assets/wall-e/robot-1.wav"),
    include_bytes!("../assets/wall-e/robot-2.wav"),
    include_bytes!("../assets/wall-e/robot-3.wav"),
    include_bytes!("../assets/wall-e/robot-4.wav"),
];

const GIZMO: [&[u8]; 7] = [
    include_bytes!("../assets/gizmo/sound-1.wav"),
    include_bytes!("../assets/gizmo/sound-2.wav"),
    include_bytes!("../assets/gizmo/sound-3.wav"),
    include_bytes!("../assets/gizmo/sound-4.wav"),
    include_bytes!("../assets/gizmo/sound-5.wav"),
    include_bytes!("../assets/gizmo/sound-6.wav"),
    include_bytes!("../assets/gizmo/sound-7.wav"),
];
const EVE: [&[u8]; 4] = [
    include_bytes!("../assets/eve/tone-1.wav"),
    include_bytes!("../assets/eve/tone-2.wav"),
    include_bytes!("../assets/eve/tone-3.wav"),
    include_bytes!("../assets/eve/tone-4.wav"),
];
const CHIP: [&[u8]; 4] = [
    include_bytes!("../assets/chip/tone-1.wav"),
    include_bytes!("../assets/chip/tone-2.wav"),
    include_bytes!("../assets/chip/tone-3.wav"),
    include_bytes!("../assets/chip/tone-4.wav"),
];
const DALE: [&[u8]; 3] = [
    include_bytes!("../assets/dale/tone-1.wav"),
    include_bytes!("../assets/dale/tone-2.wav"),
    include_bytes!("../assets/dale/tone-3.wav"),
];
const FROG_CAT: [&[u8]; 6] = [
    include_bytes!("../assets/frog-cat/croak-1.wav"),
    include_bytes!("../assets/frog-cat/croak-2.wav"),
    include_bytes!("../assets/frog-cat/croak-3.wav"),
    MEOWS[0],
    MEOWS[1],
    MEOWS[2],
];
const PIKACHU: [&[u8]; 9] = [
    include_bytes!("../assets/pikachu/sound-1.wav"),
    include_bytes!("../assets/pikachu/sound-2.wav"),
    include_bytes!("../assets/pikachu/sound-3.wav"),
    include_bytes!("../assets/pikachu/sound-4.wav"),
    include_bytes!("../assets/pikachu/sound-5.wav"),
    include_bytes!("../assets/pikachu/sound-6.wav"),
    include_bytes!("../assets/pikachu/sound-7.wav"),
    include_bytes!("../assets/pikachu/sound-8.wav"),
    include_bytes!("../assets/pikachu/sound-9.wav"),
];
const PACKS: [&[&[u8]]; 10] = [&MEOWS, &BELLS, &GRIFFIN, &WALL_E, &GIZMO, &EVE, &CHIP, &DALE, &FROG_CAT, &PIKACHU];

pub const VOLUMES: [u8; 5] = [0, 25, 50, 75, 100];
const TOTAL: usize = PACKS.len() + super::COATS.len();
static QUIETER_CLIPS: [[OnceLock<Vec<Vec<u8>>>; 3]; TOTAL] =
    [const { [const { OnceLock::new() }; 3] }; TOTAL];
static CUSTOM: [OnceLock<Vec<Vec<u8>>>; super::COATS.len()] =
    [const { OnceLock::new() }; super::COATS.len()];

pub fn custom_pack(coat: usize) -> Option<usize> {
    let clips = CUSTOM[coat].get_or_init(|| {
        let dir = super::custom_dir();
        (0..16).filter_map(|slot| {
            let path = dir.join(format!("{coat}-{slot}.wav"));
            if path.metadata().ok()?.len() > 1_000_000 { return None; }
            let data = std::fs::read(path).ok()?;
            if data.len() < 46 || !data.starts_with(b"RIFF") || &data[8..16] != b"WAVEfmt "
                || &data[36..40] != b"data"
                || u32::from_le_bytes(data[40..44].try_into().ok()?) as usize != data.len()-44
                || u32::from_le_bytes(data[4..8].try_into().ok()?) as usize != data.len()-8 {
                return None;
            }
            Some(data)
        }).collect()
    });
    (!clips.is_empty()).then_some(PACKS.len() + coat)
}

fn quieter_wav(source: &[u8], percent: u8) -> Vec<u8> {
    let mut wav = source.to_vec();
    let mut offset = 12;
    while let Some(header) = source.get(offset..offset + 8) {
        let length = u32::from_le_bytes(header[4..8].try_into().unwrap()) as usize;
        let start = offset + 8;
        let Some(chunk) = wav.get_mut(start..start + length) else {
            break;
        };
        if &header[..4] == b"data" {
            // The bundled files are signed 16-bit PCM.
            for sample in chunk.chunks_exact_mut(2) {
                let value = i16::from_le_bytes([sample[0], sample[1]]) as i32;
                sample.copy_from_slice(&((value * percent as i32 / 100) as i16).to_le_bytes());
            }
            break;
        }
        offset = start + length + (length & 1);
    }
    wav
}

pub fn play(previous: &mut Option<usize>, interrupt: bool, volume: usize, pack: usize) {
    if volume == 0 {
        return;
    }

    let custom;
    let clips = if pack < PACKS.len() {
        PACKS[pack]
    } else {
        let Some(samples) = CUSTOM[pack - PACKS.len()].get() else { return };
        custom = samples.iter().map(Vec::as_slice).collect::<Vec<_>>();
        &custom[..]
    };
    let start = pack * 16;
    let last = previous
        .and_then(|id| id.checked_sub(start))
        .filter(|&id| id < clips.len());
    let count = clips.len() - usize::from(last.is_some());
    let pick = (RandomState::new().hash_one(last) % count as u64) as usize;
    let index = pick + usize::from(last.is_some_and(|id| pick >= id));
    let flags = SND_ASYNC | SND_MEMORY | SND_NODEFAULT | if interrupt { 0 } else { SND_NOSTOP };
    let sample = if volume == VOLUMES.len() - 1 {
        clips[index]
    } else {
        &QUIETER_CLIPS[pack][volume - 1].get_or_init(|| {
            clips
                .iter()
                .map(|wav| quieter_wav(wav, VOLUMES[volume]))
                .collect()
        })[index]
    };
    // The sample buffers remain valid for the duration of async playback.
    if unsafe { PlaySoundW(sample.as_ptr().cast(), null_mut(), flags) } != 0 {
        *previous = Some(start + index);
    }
}
