#[path = "../../src/art.rs"]
mod art;
#[path = "../../src/coats.rs"]
mod coats;
use coats::*;
use tiny_skia::Pixmap;

#[repr(C)]
pub struct Frame {
    pub time: f32,
    pub typed: f32,
    pub clicked: f32,
    pub scrolled: f32,
    pub cursor_x: f32,
    pub cursor_y: f32,
    pub coat: u32,
    pub scan: u16,
    pub flags: u16,
}

struct State {
    frame: Frame,
    colors: [u32; 6],
    labels: [Option<char>; 58],
    last: f32,
    typed: f32,
    clicked: f32,
    scrolled: f32,
    petted: f32,
    scan: u16,
    paw: bool,
    tree_phase: bool,
    green: bool,
}

impl State {
    fn now(&self) -> f32 { self.frame.time }
    fn eyes_closed(&self) -> bool { self.frame.flags & 1 != 0 }
    fn radio_playing(&self) -> bool { self.frame.flags & 2 != 0 }
    fn radio_active(&self) -> bool { self.radio_playing() }
}

#[no_mangle]
pub extern "C" fn cat_coat_count() -> u32 { COATS.len() as u32 }

/// The caller supplies an output buffer of at least `capacity` bytes.
#[no_mangle]
pub unsafe extern "C" fn cat_coat_name(coat: u32, language: u32, output: *mut u8, capacity: usize) -> usize {
    let Some((names, ..)) = COATS.get(coat as usize) else { return 0 };
    let Some(name) = names.get(language as usize) else { return 0 };
    if output.is_null() || capacity < name.len() { return 0; }
    std::ptr::copy_nonoverlapping(name.as_ptr(), output, name.len());
    name.len()
}

/// The caller supplies a frame and an RGBA output buffer of `capacity` bytes.
#[no_mangle]
pub unsafe extern "C" fn cat_render(frame: Frame, side: u32, output: *mut u8, capacity: usize) -> bool {
    if side == 0 || side > 1024 || output.is_null() || capacity < (side * side * 4) as usize {
        return false;
    }
    let Some(&(_, fur, mark, iris)) = COATS.get(frame.coat as usize) else { return false };
    let keys = b"\0\x601234567890-=\0\0QWERTYUIOP[]\0\0ASDFGHJKL;'\0\0\\ZXCVBNM,./";
    let labels = std::array::from_fn(|scan| {
        keys.get(scan).copied().filter(u8::is_ascii_graphic).map(char::from)
    });
    let state = State {
        colors: [fur, mark, iris, DESK[0], DESK[1], DESK[2]],
        last: frame.typed.max(frame.clicked).max(frame.scrolled).max(0.0),
        labels,
        typed: frame.typed,
        clicked: frame.clicked,
        scrolled: frame.scrolled,
        petted: frame.clicked,
        scan: frame.scan,
        paw: frame.flags & 4 != 0,
        tree_phase: frame.flags & 8 != 0,
        green: false,
        frame,
    };
    let Some(mut pixmap) = Pixmap::new(side, side) else { return false };
    art::draw(&mut pixmap, &state, state.frame.cursor_x, state.frame.cursor_y);
    std::ptr::copy_nonoverlapping(pixmap.data().as_ptr(), output, pixmap.data().len());
    true
}

#[no_mangle]
pub extern "C" fn cat_radio_button(x: f32, y: f32) -> i32 {
    art::radio_button_at(x, y).map_or(-1, i32::from)
}
