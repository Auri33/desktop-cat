use std::{collections::hash_map::RandomState, hash::BuildHasher, ptr::null_mut};

use winapi::um::playsoundapi::{PlaySoundW, SND_ASYNC, SND_MEMORY, SND_NODEFAULT, SND_NOSTOP};

const MEOWS: [&[u8]; 4] = [
    include_bytes!("../assets/meow/meow-1.wav"),
    include_bytes!("../assets/meow/meow-2.wav"),
    include_bytes!("../assets/meow/meow-3.wav"),
    include_bytes!("../assets/meow/meow-4.wav"),
];

pub fn meow(previous: &mut Option<usize>, interrupt: bool) {
    let count = MEOWS.len() - usize::from(previous.is_some());
    let pick = (RandomState::new().hash_one(*previous) % count as u64) as usize;
    let index = pick + usize::from(previous.is_some_and(|last| pick >= last));
    let flags = SND_ASYNC | SND_MEMORY | SND_NODEFAULT | if interrupt { 0 } else { SND_NOSTOP };
    // These embedded WAV buffers remain valid for the duration of async playback.
    if unsafe { PlaySoundW(MEOWS[index].as_ptr().cast(), null_mut(), flags) } != 0 {
        *previous = Some(index);
    }
}
