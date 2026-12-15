#![windows_subsystem = "windows"]

mod art;
mod radio;
mod sound;
mod speech;
mod update;
use std::{
    cell::RefCell,
    collections::HashSet,
    fs,
    mem::{size_of, zeroed},
    os::windows::io::{FromRawHandle, OwnedHandle},
    path::PathBuf,
    ptr::{null, null_mut},
    time::Instant,
};
use tiny_skia::Pixmap;
use winapi::{
    shared::{minwindef::*, windef::*, winerror::ERROR_ALREADY_EXISTS},
    um::{
        commdlg::*, errhandlingapi::GetLastError, libloaderapi::GetModuleHandleW,
        synchapi::CreateMutexW, wingdi::*, winuser::*,
    },
};

const HORIZONTAL_WHEEL: u16 = 0x0800;
const SIZES: [i32; 3] = [112, 208, 320];
const VOICE_LEVELS: [&[u8]; 3] = [
    &[75, 100, 135, 165],
    &[75, 100, 130],
    &[25, 50, 75, 100, 150, 200],
];
const VOICE_MENU_START: [usize; 3] = [13, 17, 20];
const VOICE_DEFAULTS: [usize; 3] = [2, 1, 4];
const TRANSPARENCIES: [u8; 5] = [0, 20, 40, 60, 75];
type Palette = [u32; 6];
const DESK: [u32; 3] = [0x363049, 0xffecd4, 0xf9aa77];
const READER_COAT: [u32; 3] = [0xffd600, 0xffb400, 0xfff9df];
const ROSE_COAT: [u32; 3] = [0x252731, 0x4c4853, 0xfff4e3];
const TREE_COAT: [u32; 3] = [0x246442, 0x55a567, 0xffd26a];
const GRIFFIN_COAT: [u32; 3] = [0xe8a68f, 0xf3cbad, 0xfffefd];
const RADIO_COAT: [u32; 3] = [0x9e5e37, 0xf3ddad, 0xffc971];
const COATS: [(&str, u32, u32, u32); 20] = [
    ("Уголёк", 0x323049, 0x4c4563, 0xceea89),
    ("Янтарь", 0x29232c, 0x514150, 0xffbd66),
    ("Рыжик", 0xd88745, 0xffd294, 0x769c63),
    ("Калико", 0xf9ead5, 0xd98650, 0xb5ca63),
    ("Серый с белым", 0x798398, 0xf5eddc, 0xffc674),
    ("Серебро", 0xc3cbd6, 0xebf1f3, 0x74c9a8),
    ("Мокко", 0x9d816e, 0xe9c9ae, 0x8cceee),
    ("Луна", 0x7886a6, 0xa9b8d5, 0x8ddde8),
    ("Персик", 0xe6a692, 0xffdcbd, 0xa0c679),
    ("Сиамский", 0xe6c6a9, 0x69505c, 0x83c6fa),
    ("Белоснежка", 0xf5eee9, 0xd6c6d9, 0x9dbdfc),
    ("Шоколад", 0x65443e, 0xa17467, 0xffcf78),
    ("Лаванда", 0x9284b1, 0xc7b5d6, 0xeed080),
    ("Лисёнок", 0xbf624c, 0xffdfb8, 0xc7e186),
    ("Мята", 0x54867e, 0xa8d4b8, 0xffdb94),
    (
        "Жёлтый кот в очках",
        READER_COAT[0],
        READER_COAT[1],
        READER_COAT[2],
    ),
    (
        "Чёрный кот с розой",
        ROSE_COAT[0],
        ROSE_COAT[1],
        ROSE_COAT[2],
    ),
    ("Ёлка с гирляндой", TREE_COAT[0], TREE_COAT[1], TREE_COAT[2]),
    ("Гриффин", GRIFFIN_COAT[0], GRIFFIN_COAT[1], GRIFFIN_COAT[2]),
    ("Спотифон", RADIO_COAT[0], RADIO_COAT[1], RADIO_COAT[2]),
];

struct State {
    start: Instant,
    last: f32,
    typed: f32,
    clicked: f32,
    scrolled: f32,
    petted: f32,
    paw: bool,
    tree_phase: bool,
    scan: u16,
    labels: [Option<char>; 58],
    layout: usize,
    size: usize,
    transparency: usize,
    colors: Palette,
    profiles: Vec<Palette>,
    green: bool,
    private: bool,
    password_field: bool,
    speech_enabled: bool,
    voice_levels: [usize; 3],
    voice_names: [String; 2],
    meow_on_click: bool,
    meow_on_key: bool,
    meow_volume: usize,
    radio_volume: usize,
    radio_eq: [usize; 3],
    station_index: usize,
    stations: Vec<radio::Station>,
    radio_player: Option<radio::Player>,
    held_keys: HashSet<(usize, u16, u16)>,
    last_meow: Option<usize>,
    speaker: Option<speech::Speaker>,
    position: Option<(i32, i32)>,
}
impl State {
    fn new() -> Self {
        let mut s = Self {
            start: Instant::now(),
            last: 0.,
            typed: -10.,
            clicked: -10.,
            scrolled: -10.,
            petted: -10.,
            paw: false,
            tree_phase: false,
            scan: 0,
            labels: [None; 58],
            layout: 0,
            size: 1,
            transparency: 0,
            colors: [
                COATS[0].1, COATS[0].2, COATS[0].3, DESK[0], DESK[1], DESK[2],
            ],
            profiles: Vec::new(),
            green: false,
            private: false,
            password_field: false,
            speech_enabled: false,
            voice_levels: VOICE_DEFAULTS,
            voice_names: [String::new(), String::new()],
            meow_on_click: true,
            meow_on_key: false,
            meow_volume: sound::VOLUMES.len() - 1,
            radio_volume: 2,
            radio_eq: [2; 3],
            station_index: 0,
            stations: radio::defaults(),
            radio_player: None,
            held_keys: HashSet::new(),
            last_meow: None,
            speaker: None,
            position: None,
        };
        if let Ok(imported) = radio::load(&settings().with_file_name("stations.m3u")) {
            s.stations.extend(imported);
        }
        if let Ok(data) = fs::read_to_string(settings()) {
            for (i, line) in data.lines().enumerate() {
                for (index, key) in ["voice-ru ", "voice-en "].into_iter().enumerate() {
                    if let Some(name) = line.strip_prefix(key) {
                        s.voice_names[index] = name.to_owned();
                    }
                }
                if let Some(value) = line.strip_prefix("voice ") {
                    for (field, part) in value.split_whitespace().take(3).enumerate() {
                        if let Ok(index) = part.parse::<usize>() {
                            if index < VOICE_LEVELS[field].len() {
                                s.voice_levels[field] = index;
                            }
                        }
                    }
                    continue;
                }
                if let Some(value) = line.strip_prefix("radio-eq ") {
                    for (band, part) in value.split_whitespace().take(3).enumerate() {
                        if let Ok(index) = part.parse::<usize>() {
                            if index < radio::EQ_LEVELS.len() {
                                s.radio_eq[band] = index;
                            }
                        }
                    }
                    continue;
                }
                if let Some(value) = line.strip_prefix("radio ") {
                    let mut values = value
                        .split_whitespace()
                        .filter_map(|value| value.parse::<usize>().ok());
                    if let Some(index) = values.next().filter(|&index| index < s.stations.len()) {
                        s.station_index = index;
                    }
                    if let Some(volume) = values
                        .next()
                        .filter(|&volume| volume < radio::VOLUMES.len())
                    {
                        s.radio_volume = volume;
                    }
                    continue;
                }
                if let Some(value) = line.strip_prefix("meow-volume ") {
                    if let Ok(index) = value.parse::<usize>() {
                        if index < sound::VOLUMES.len() {
                            s.meow_volume = index;
                        }
                    }
                    continue;
                }
                if let Some(value) = line.strip_prefix("transparency ") {
                    if let Ok(index) = value.parse::<usize>() {
                        if index < TRANSPARENCIES.len() {
                            s.transparency = index;
                        }
                    }
                    continue;
                }
                match line {
                    "speech 1" => {
                        s.speech_enabled = true;
                        continue;
                    }
                    "meow click off" => {
                        s.meow_on_click = false;
                        continue;
                    }
                    "meow key on" => {
                        s.meow_on_key = true;
                        continue;
                    }
                    _ => {}
                }
                let v: Vec<_> = line
                    .split_whitespace()
                    .map(str::parse::<i32>)
                    .collect::<Result<_, _>>()
                    .unwrap_or_default();
                if let [a, b, c, d, e, f] = v[..] {
                    if [a, b, c, d, e, f]
                        .iter()
                        .all(|n| (0..=0xffffff).contains(n))
                    {
                        let p = [a, b, c, d, e, f].map(|n| n as u32);
                        if i == 1 {
                            s.colors = p;
                        } else if i > 1 {
                            s.profiles.push(p);
                        }
                    }
                }
                if i == 0 {
                    if let [size, green, private, x, y] = v[..] {
                        s.size = size.clamp(0, 2) as usize;
                        s.green = green != 0;
                        s.private = private != 0;
                        s.position = Some((x, y));
                    }
                }
            }
        }
        s
    }
    fn eyes_closed(&self) -> bool {
        self.private || self.password_field
    }
    fn speak(&mut self, character: char) {
        let Some((language, name)) = speech::letter_name(character) else {
            return;
        };
        if self.speaker.is_none() {
            self.speaker = speech::Speaker::start(&self.voice_names).ok();
        }
        let levels = std::array::from_fn(|field| VOICE_LEVELS[field][self.voice_levels[field]]);
        if let Some(speaker) = self.speaker.as_mut() {
            if speaker.say(language, name, levels).is_err() {
                self.speaker = None;
            }
        }
    }

    fn press_key(&mut self, device: usize, scan: u16, flags: u16) -> bool {
        let key = (device, scan, flags & (RI_KEY_E0 | RI_KEY_E1) as u16);
        if flags & RI_KEY_BREAK as u16 != 0 {
            self.held_keys.remove(&key);
            false
        } else {
            self.held_keys.insert(key)
        }
    }

    fn sound_pack(&self) -> usize {
        match &self.colors[..3] {
            color if color == TREE_COAT => 1,
            color if color == GRIFFIN_COAT => 2,
            _ => 0,
        }
    }

    fn start_radio(&mut self, index: usize) {
        self.radio_player = None;
        self.station_index = index;
        self.radio_player = radio::Player::start(
            &self.stations[index],
            radio::VOLUMES[self.radio_volume],
            self.radio_gains(),
        )
        .ok();
    }

    fn radio_gains(&self) -> [i8; 3] {
        self.radio_eq.map(|level| radio::EQ_LEVELS[level])
    }

    fn set_radio_eq(&mut self, equalizer: [usize; 3]) {
        self.radio_eq = equalizer;
        if let Some(player) = &self.radio_player {
            player.equalize(self.radio_gains());
        }
    }

    fn import_radio(&mut self, path: &std::path::Path) -> bool {
        let Ok(incoming) = radio::load(path) else {
            return false;
        };
        if incoming.is_empty() {
            return false;
        }
        let mut stations = self.stations.clone();
        let defaults = radio::defaults().len();
        for station in incoming {
            if stations.len() >= defaults + radio::MAX_STATIONS {
                break;
            }
            if !stations.iter().any(|existing| existing.url == station.url) {
                stations.push(station);
            }
        }
        if radio::save(
            &settings().with_file_name("stations.m3u"),
            &stations[defaults..],
        )
        .is_err()
        {
            return false;
        }
        self.stations = stations;
        true
    }

    fn now(&self) -> f32 {
        self.start.elapsed().as_secs_f32()
    }
    fn save(&self) {
        let path = settings();
        let (x, y) = self.position.unwrap_or_default();
        let mut data = format!(
            "{} {} {} {x} {y}\n",
            self.size,
            u8::from(self.green),
            u8::from(self.private)
        );
        for p in std::iter::once(&self.colors).chain(&self.profiles) {
            data.push_str(&p.map(|n| n.to_string()).join(" "));
            data.push('\n');
        }
        if self.transparency != 0 {
            data.push_str(&format!("transparency {}\n", self.transparency));
        }
        for (key, name) in ["voice-ru", "voice-en"].iter().zip(&self.voice_names) {
            if !name.is_empty() {
                data.push_str(&format!("{key} {name}\n"));
            }
        }
        if self.voice_levels != VOICE_DEFAULTS {
            let [speed, pitch, volume] = self.voice_levels;
            data.push_str(&format!("voice {speed} {pitch} {volume}\n"));
        }
        if self.speech_enabled {
            data.push_str("speech 1\n");
        }
        if !self.meow_on_click {
            data.push_str("meow click off\n");
        }
        data.push_str(&format!(
            "radio {} {}\n",
            self.station_index, self.radio_volume
        ));
        if self.radio_eq != [2; 3] {
            let [low, mid, high] = self.radio_eq;
            data.push_str(&format!("radio-eq {low} {mid} {high}\n"));
        }
        if self.meow_volume != sound::VOLUMES.len() - 1 {
            data.push_str(&format!("meow-volume {}\n", self.meow_volume));
        }
        if self.meow_on_key {
            data.push_str("meow key on\n");
        }
        if let Some(dir) = path.parent() {
            let _ = fs::create_dir_all(dir);
        }
        let _ = fs::write(path, data);
    }
}

fn settings() -> PathBuf {
    std::env::var_os("LOCALAPPDATA")
        .map(PathBuf::from)
        .unwrap_or_else(std::env::temp_dir)
        .join("DesktopCat")
        .join("settings.txt")
}
fn wide(s: &str) -> Vec<u16> {
    s.encode_utf16().chain([0]).collect()
}
thread_local! { static STATE: RefCell<State> = RefCell::new(State::new()); }

unsafe fn paint(hwnd: HWND) {
    let mut origin: RECT = zeroed();
    GetWindowRect(hwnd, &mut origin);
    let mut cursor: POINT = zeroed();
    GetCursorPos(&mut cursor);
    let (frame, alpha) = STATE.with(|cell| {
        let mut s = cell.borrow_mut();
        let layout = GetKeyboardLayout(GetWindowThreadProcessId(GetForegroundWindow(), null_mut()));
        if layout as usize != s.layout {
            for (row, _, _) in art::ROWS {
                for &scan in row {
                    let vk = MapVirtualKeyExW(scan as u32, MAPVK_VSC_TO_VK, layout);
                    let mut output = [0u16; 8];
                    let count = ToUnicodeEx(
                        vk,
                        scan as u32,
                        [0u8; 256].as_ptr(),
                        output.as_mut_ptr(),
                        output.len() as i32,
                        4,
                        layout,
                    );
                    s.labels[scan as usize] = if count > 0 {
                        char::decode_utf16(output[..count as usize].iter().copied())
                            .next()
                            .and_then(Result::ok)
                            .filter(|ch| !ch.is_control() && !ch.is_whitespace())
                            .map(|ch| ch.to_uppercase().next().unwrap_or(ch))
                    } else {
                        None
                    };
                }
            }
            s.layout = layout as usize;
        }
        let size = SIZES[s.size];
        let x = (cursor.x - origin.left) as f32 * 208. / size as f32;
        let y = (cursor.y - origin.top) as f32 * 208. / size as f32;
        let now = s.now();
        s.password_field = password_field();
        if s.eyes_closed() || now - s.typed >= 0.22 {
            s.scan = 0;
        }
        if (x - 99.).powi(2) / 42_f32.powi(2) + (y - 66.).powi(2) / 37_f32.powi(2) < 1. {
            s.petted = now;
            s.last = now;
        }
        let mut pix = Pixmap::new(size as u32, size as u32).unwrap();
        art::draw(&mut pix, &s, x, y);
        let alpha = (255 * (100 - TRANSPARENCIES[s.transparency] as u16) / 100) as u8;
        (pix, alpha)
    });
    let side = frame.width() as i32;
    let screen = GetDC(null_mut());
    if screen.is_null() {
        return;
    }
    let dc = CreateCompatibleDC(screen);
    if !dc.is_null() {
        let mut bitmap: BITMAPINFO = zeroed();
        bitmap.bmiHeader.biSize = size_of::<BITMAPINFOHEADER>() as u32;
        bitmap.bmiHeader.biWidth = side;
        bitmap.bmiHeader.biHeight = -side;
        bitmap.bmiHeader.biPlanes = 1;
        bitmap.bmiHeader.biBitCount = 32;
        let mut pixels = null_mut();
        let dib = CreateDIBSection(dc, &bitmap, DIB_RGB_COLORS, &mut pixels, null_mut(), 0);
        if !dib.is_null() {
            let bgra = std::slice::from_raw_parts_mut(pixels.cast::<u8>(), frame.data().len());
            for (dst, src) in bgra.chunks_exact_mut(4).zip(frame.data().chunks_exact(4)) {
                dst.copy_from_slice(&[src[2], src[1], src[0], src[3]]);
            }
            let previous = SelectObject(dc, dib.cast());
            let mut blend = BLENDFUNCTION {
                BlendOp: AC_SRC_OVER as u8,
                BlendFlags: 0,
                SourceConstantAlpha: alpha,
                AlphaFormat: AC_SRC_ALPHA as u8,
            };
            UpdateLayeredWindow(
                hwnd,
                screen,
                null_mut(),
                &mut SIZE { cx: side, cy: side },
                dc,
                &mut POINT { x: 0, y: 0 },
                0,
                &mut blend,
                ULW_ALPHA,
            );
            SelectObject(dc, previous);
            DeleteObject(dib.cast());
        }
        DeleteDC(dc);
    }
    ReleaseDC(null_mut(), screen);
}

unsafe fn add(menu: HMENU, id: usize, label: &str, checked: bool) {
    AppendMenuW(
        menu,
        MF_STRING | if checked { MF_CHECKED } else { 0 },
        id,
        wide(label).as_ptr(),
    );
}
unsafe fn submenu(menu: HMENU, child: HMENU, label: &str) {
    AppendMenuW(menu, MF_POPUP, child as usize, wide(label).as_ptr());
}
unsafe fn menu(hwnd: HWND) {
    let root = CreatePopupMenu();
    if root.is_null() {
        return;
    }
    STATE.with(|cell| {
        let s = cell.borrow();
        let sizes = CreatePopupMenu();
        for (i, name) in ["Мини", "Маленький", "Большой"].iter().enumerate() {
            add(sizes, 10 + i, name, s.size == i);
        }
        submenu(root, sizes, "Размер");
        let coats = CreatePopupMenu();
        for (i, &(name, fur, mark, eye)) in COATS.iter().enumerate() {
            add(coats, 30 + i, name, s.colors[..3] == [fur, mark, eye]);
        }
        submenu(root, coats, "Окрасы");
        let colors = CreatePopupMenu();
        for (i, name) in [
            "Шерсть",
            "Отметины",
            "Глаза",
            "Корпус клавиатуры",
            "Клавиши",
            "Мышь",
        ]
        .iter()
        .enumerate()
        {
            add(colors, 60 + i, name, false);
        }
        add(colors, 70, "Сохранить текущие цвета", false);
        submenu(root, colors, "Настроить цвета");
        if !s.profiles.is_empty() {
            let profiles = CreatePopupMenu();
            for (i, p) in s.profiles.iter().enumerate() {
                add(
                    profiles,
                    100 + i,
                    &format!("Палитра {}", i + 1),
                    *p == s.colors,
                );
            }
            submenu(root, profiles, "Сохранённые палитры");
        }
        let transparency = CreatePopupMenu();
        for (index, percent) in TRANSPARENCIES.iter().enumerate() {
            let label = if *percent == 0 {
                "0 % (непрозрачно)".to_owned()
            } else {
                format!("{percent} %")
            };
            add(transparency, 80 + index, &label, s.transparency == index);
        }
        submenu(root, transparency, "Прозрачность");
        add(root, 1, "Зелёный фон", s.green);
        add(root, 4, "Озвучивать буквы (RU / EN)", s.speech_enabled);
        let voice = CreatePopupMenu();
        for (field, label) in ["Скорость", "Высота", "Громкость"].into_iter().enumerate()
        {
            let levels = CreatePopupMenu();
            for (index, percent) in VOICE_LEVELS[field].iter().enumerate() {
                add(
                    levels,
                    if field == 2 && index >= 4 {
                        22 + index
                    } else {
                        VOICE_MENU_START[field] + index
                    },
                    &format!("{percent} %"),
                    s.voice_levels[field] == index,
                );
            }
            submenu(voice, levels, label);
        }
        for (language, label) in ["Русский голос", "Английский голос"]
            .into_iter()
            .enumerate()
        {
            let list = CreatePopupMenu();
            let first = 40000 + language * 1000;
            add(
                list,
                first,
                "Автоматически",
                s.voice_names[language].is_empty(),
            );
            for (index, name) in speech::voices(language).iter().take(999).enumerate() {
                add(
                    list,
                    first + 1 + index,
                    name,
                    *name == s.voice_names[language],
                );
            }
            submenu(voice, list, label);
        }
        add(voice, 24, "Проверить русский голос", false);
        add(voice, 25, "Проверить английский голос", false);
        submenu(root, voice, "Настройки голоса");
        add(root, 5, "Мяукать при щелчке по коту", s.meow_on_click);
        add(root, 6, "Мяукать при наборе букв", s.meow_on_key);
        let meow = CreatePopupMenu();
        for (index, percent) in sound::VOLUMES.iter().enumerate() {
            add(
                meow,
                90 + index,
                &format!("{percent} %"),
                s.meow_volume == index,
            );
        }
        submenu(root, meow, "Громкость мяуканья");
        let radio_menu = CreatePopupMenu();
        add(
            radio_menu,
            43000,
            if s.radio_player.as_ref().is_some_and(radio::Player::active) {
                "Остановить радио"
            } else {
                "Включить выбранную станцию"
            },
            false,
        );
        add(radio_menu, 43001, "Импорт M3U…", false);
        let stations = CreatePopupMenu();
        for (index, station) in s.stations.iter().enumerate() {
            add(
                stations,
                43100 + index,
                &station.name.replace('&', "&&"),
                s.station_index == index,
            );
        }
        submenu(radio_menu, stations, "Станции");
        let volumes = CreatePopupMenu();
        for (index, percent) in radio::VOLUMES.iter().enumerate() {
            add(
                volumes,
                43010 + index,
                &format!("{percent} %"),
                s.radio_volume == index,
            );
        }
        submenu(radio_menu, volumes, "Громкость радио");
        let equalizer = CreatePopupMenu();
        for (band, label) in ["Низкие", "Средние", "Высокие"].into_iter().enumerate()
        {
            let levels = CreatePopupMenu();
            for (index, db) in radio::EQ_LEVELS.iter().enumerate() {
                let label = if *db == 0 {
                    "0 дБ".to_owned()
                } else {
                    format!("{db:+} дБ")
                };
                add(
                    levels,
                    43020 + band * 5 + index,
                    &label,
                    s.radio_eq[band] == index,
                );
            }
            submenu(equalizer, levels, label);
        }
        add(equalizer, 43035, "Сбросить", false);
        submenu(radio_menu, equalizer, "Эквалайзер");
        submenu(root, radio_menu, "Спотифон — радио");
        add(root, 2, "Закрыть глаза", s.private);
        AppendMenuW(root, MF_SEPARATOR, 0, null());
        add(root, 3, "Выход", false);
    });
    let mut pt: POINT = zeroed();
    GetCursorPos(&mut pt);
    SetForegroundWindow(hwnd);
    let id = TrackPopupMenu(
        root,
        TPM_RETURNCMD | TPM_RIGHTBUTTON,
        pt.x,
        pt.y,
        0,
        hwnd,
        null(),
    );
    PostMessageW(hwnd, WM_NULL, 0, 0);
    DestroyMenu(root);
    if id == 3 {
        DestroyWindow(hwnd);
        return;
    }
    if id == 43001 {
        let mut filename = [0u16; 1024];
        let filter = wide("M3U / M3U8\0*.m3u;*.m3u8\0");
        let mut dialog: OPENFILENAMEW = zeroed();
        dialog.lStructSize = size_of::<OPENFILENAMEW>() as u32;
        dialog.hwndOwner = hwnd;
        dialog.lpstrFilter = filter.as_ptr();
        dialog.lpstrFile = filename.as_mut_ptr();
        dialog.nMaxFile = filename.len() as u32;
        dialog.Flags = OFN_FILEMUSTEXIST | OFN_PATHMUSTEXIST | OFN_NOCHANGEDIR | OFN_EXPLORER;
        if GetOpenFileNameW(&mut dialog) != 0 {
            use std::os::windows::ffi::OsStringExt;
            let end = filename
                .iter()
                .position(|&unit| unit == 0)
                .unwrap_or(filename.len());
            let path = PathBuf::from(std::ffi::OsString::from_wide(&filename[..end]));
            if !STATE.with(|cell| cell.borrow_mut().import_radio(&path)) {
                MessageBoxW(
                    hwnd,
                    wide("Не удалось импортировать. Нужен плейлист с прямыми ссылками HTTP(S).")
                        .as_ptr(),
                    wide("Спотифон").as_ptr(),
                    MB_OK | MB_ICONWARNING,
                );
            }
        }
        return;
    }
    if (60..66).contains(&id) {
        let i = (id - 60) as usize;
        let color = STATE.with(|s| s.borrow().colors[i]);
        let mut custom = [0u32; 16];
        let mut dialog: CHOOSECOLORW = zeroed();
        dialog.lStructSize = size_of::<CHOOSECOLORW>() as u32;
        dialog.hwndOwner = hwnd;
        dialog.rgbResult = swap_rgb(color);
        dialog.lpCustColors = custom.as_mut_ptr();
        dialog.Flags = CC_RGBINIT | CC_FULLOPEN;
        if ChooseColorW(&mut dialog) != 0 {
            STATE.with(|s| s.borrow_mut().colors[i] = swap_rgb(dialog.rgbResult));
        }
    }
    STATE.with(|cell| {
        let mut s = cell.borrow_mut();
        match id {
            1 => s.green = !s.green,
            2 => {
                s.private = !s.private;
                if s.private {
                    s.speaker = None;
                }
                s.scan = 0;
                s.typed = -10.;
            }
            4 => {
                s.speech_enabled = !s.speech_enabled;
                s.speaker = if s.speech_enabled {
                    speech::Speaker::start(&s.voice_names).ok()
                } else {
                    None
                };
            }
            5 => s.meow_on_click = !s.meow_on_click,
            6 => s.meow_on_key = !s.meow_on_key,
            10..=12 => s.size = (id - 10) as usize,
            13..=16 => s.voice_levels[0] = (id - 13) as usize,
            17..=19 => s.voice_levels[1] = (id - 17) as usize,
            20..=23 => s.voice_levels[2] = (id - 20) as usize,
            26..=27 => s.voice_levels[2] = (id - 22) as usize,
            24 => s.speak('Ф'),
            25 => s.speak('A'),
            choice if (30..30 + COATS.len() as i32).contains(&choice) => {
                let (_, a, b, c) = COATS[(id - 30) as usize];
                s.colors[..3].copy_from_slice(&[a, b, c]);
            }
            70 => {
                let colors = s.colors;
                if !s.profiles.contains(&colors) {
                    s.profiles.push(colors);
                }
            }
            80..=84 => s.transparency = (id - 80) as usize,
            90..=94 => s.meow_volume = (id - 90) as usize,
            40000..=41999 => {
                let language = (id as usize - 40000) / 1000;
                let choice = (id as usize - 40000) % 1000;
                let name = choice
                    .checked_sub(1)
                    .and_then(|index| speech::voices(language).get(index));
                s.voice_names[language] = name.cloned().unwrap_or_default();
                s.speaker = None;
            }
            43000 => {
                if s.radio_player.as_ref().is_some_and(radio::Player::active) {
                    s.radio_player = None;
                } else {
                    let index = s.station_index;
                    s.start_radio(index);
                }
            }
            43010..=43014 => {
                s.radio_volume = (id - 43010) as usize;
                let volume = radio::VOLUMES[s.radio_volume];
                if let Some(player) = &mut s.radio_player {
                    player.volume(volume);
                }
            }
            43020..=43034 => {
                let index = (id - 43020) as usize;
                let mut equalizer = s.radio_eq;
                equalizer[index / 5] = index % 5;
                s.set_radio_eq(equalizer);
            }
            43035 => s.set_radio_eq([2; 3]),
            43100..=43201 => {
                let index = (id - 43100) as usize;
                if index < s.stations.len() {
                    s.colors[..3].copy_from_slice(&RADIO_COAT);
                    s.start_radio(index);
                }
            }
            100.. => {
                if let Some(&profile) = s.profiles.get((id - 100) as usize) {
                    s.colors = profile;
                }
            }
            _ => {}
        }
    });
    if (10..=12).contains(&id) {
        let side = STATE.with(|cell| SIZES[cell.borrow().size]);
        fit_window(hwnd, side);
    }
    if id != 0 {
        STATE.with(|cell| cell.borrow().save());
    }
    paint(hwnd);
}
unsafe fn fit_window(hwnd: HWND, side: i32) {
    let mut rect: RECT = zeroed();
    GetWindowRect(hwnd, &mut rect);
    let monitor = MonitorFromWindow(hwnd, MONITOR_DEFAULTTONEAREST);
    let mut info: MONITORINFO = zeroed();
    info.cbSize = size_of::<MONITORINFO>() as u32;
    if GetMonitorInfoW(monitor, &mut info) == 0 {
        return;
    }
    let area = info.rcWork;
    let x = rect
        .left
        .clamp(area.left, (area.right - side).max(area.left));
    let y = rect.top.clamp(area.top, (area.bottom - side).max(area.top));
    SetWindowPos(
        hwnd,
        null_mut(),
        x,
        y,
        side,
        side,
        SWP_NOZORDER | SWP_NOACTIVATE,
    );
    STATE.with(|cell| cell.borrow_mut().position = Some((x, y)));
}

fn swap_rgb(c: u32) -> u32 {
    ((c & 255) << 16) | (c & 0xff00) | ((c >> 16) & 255)
}

unsafe fn password_field() -> bool {
    let mut info: GUITHREADINFO = zeroed();
    info.cbSize = size_of::<GUITHREADINFO>() as u32;
    if GetGUIThreadInfo(0, &mut info) == 0
        || info.hwndFocus.is_null()
        || GetWindowLongW(info.hwndFocus, GWL_STYLE) & ES_PASSWORD as i32 == 0
    {
        return false;
    }
    let mut class = [0u16; 32];
    let len = GetClassNameW(info.hwndFocus, class.as_mut_ptr(), class.len() as i32);
    let name = String::from_utf16_lossy(&class[..len as usize]).to_ascii_lowercase();
    name == "edit" || name.starts_with("richedit")
}

unsafe fn speech_character(scan: u16) -> Option<char> {
    if scan == 0
        || [VK_CONTROL, VK_MENU, VK_LWIN, VK_RWIN]
            .into_iter()
            .any(|key| GetAsyncKeyState(key) < 0)
    {
        return None;
    }
    let foreground = GetForegroundWindow();
    if foreground.is_null() || GetDesktopWindow() == foreground {
        return None;
    }
    let layout = GetKeyboardLayout(GetWindowThreadProcessId(foreground, null_mut()));
    let mut keys = [0u8; 256];
    if GetAsyncKeyState(VK_SHIFT) < 0 {
        keys[VK_SHIFT as usize] = 0x80;
    }
    let mut output = [0u16; 8];
    let vk = MapVirtualKeyExW(scan as u32, MAPVK_VSC_TO_VK, layout);
    let count = ToUnicodeEx(
        vk,
        scan as u32,
        keys.as_ptr(),
        output.as_mut_ptr(),
        output.len() as i32,
        4,
        layout,
    );
    if count == 1 {
        char::from_u32(output[0] as u32)
    } else {
        None
    }
}

unsafe fn input(l: LPARAM) {
    let mut raw: RAWINPUT = zeroed();
    let mut bytes = size_of::<RAWINPUT>() as u32;
    if GetRawInputData(
        l as HRAWINPUT,
        RID_INPUT,
        (&mut raw as *mut RAWINPUT).cast(),
        &mut bytes,
        size_of::<RAWINPUTHEADER>() as u32,
    ) == u32::MAX
    {
        return;
    }
    STATE.with(|cell| {
        let mut s = cell.borrow_mut();
        let now = s.now();
        if raw.header.dwType == RIM_TYPEKEYBOARD {
            let keyboard = raw.data.keyboard();
            let first_press = s.press_key(
                raw.header.hDevice as usize,
                keyboard.MakeCode,
                keyboard.Flags,
            );
            if keyboard.Flags & RI_KEY_BREAK as u16 != 0 {
                return;
            }
            s.last = now;
            s.typed = now;
            s.password_field = password_field();
            s.scan = if s.eyes_closed()
                || raw.data.keyboard().Flags & (RI_KEY_E0 | RI_KEY_E1) as u16 != 0
            {
                0
            } else {
                raw.data.keyboard().MakeCode
            };
            s.paw = !s.paw;
            if !s.eyes_closed() {
                s.tree_phase = !s.tree_phase;
            }
            if s.eyes_closed() {
                s.speaker = None;
            } else if first_press && (s.speech_enabled || s.meow_on_key) {
                if let Some(character) = speech_character(s.scan) {
                    if s.speech_enabled {
                        s.speak(character);
                    }
                    if s.meow_on_key
                        && s.colors[..3] != RADIO_COAT
                        && speech::letter_name(character).is_some()
                    {
                        let volume = s.meow_volume;
                        let pack = s.sound_pack();
                        sound::play(&mut s.last_meow, false, volume, pack);
                    }
                }
            }
        } else if raw.header.dwType == RIM_TYPEMOUSE {
            let flags = raw.data.mouse().usButtonFlags;
            if flags
                & (RI_MOUSE_LEFT_BUTTON_DOWN
                    | RI_MOUSE_RIGHT_BUTTON_DOWN
                    | RI_MOUSE_MIDDLE_BUTTON_DOWN) as u16
                != 0
            {
                s.clicked = now;
                s.tree_phase = !s.tree_phase;
                s.last = now;
            }
            if flags & (RI_MOUSE_WHEEL | HORIZONTAL_WHEEL) != 0 {
                s.scrolled = now;
                s.last = now;
            }
        }
    });
}

unsafe extern "system" fn window(hwnd: HWND, msg: UINT, w: WPARAM, l: LPARAM) -> LRESULT {
    match msg {
        WM_MOUSEACTIVATE => return MA_NOACTIVATE as LRESULT,
        WM_TIMER => paint(hwnd),
        WM_INPUT => input(l),
        WM_INPUT_DEVICE_CHANGE if w == GIDC_REMOVAL as WPARAM => {
            STATE.with(|cell| {
                cell.borrow_mut()
                    .held_keys
                    .retain(|key| key.0 != l as usize)
            });
        }
        WM_CONTEXTMENU => menu(hwnd),
        WM_LBUTTONDOWN => {
            ReleaseCapture();
            let mut pt = zeroed();
            GetCursorPos(&mut pt);
            let position = (pt.x as u16 as u32) | ((pt.y as u16 as u32) << 16);
            SendMessageW(
                hwnd,
                WM_NCLBUTTONDOWN,
                HTCAPTION as WPARAM,
                position as LPARAM,
            );
            let mut end: POINT = zeroed();
            if GetCursorPos(&mut end) != 0
                && (pt.x - end.x).abs() <= GetSystemMetrics(SM_CXDRAG)
                && (pt.y - end.y).abs() <= GetSystemMetrics(SM_CYDRAG)
            {
                STATE.with(|cell| {
                    let mut state = cell.borrow_mut();
                    if state.colors[..3] == RADIO_COAT {
                        if state
                            .radio_player
                            .as_ref()
                            .is_some_and(radio::Player::active)
                        {
                            state.radio_player = None;
                        } else {
                            let index = state.station_index;
                            state.start_radio(index);
                        }
                    } else if state.meow_on_click {
                        let volume = state.meow_volume;
                        let pack = state.sound_pack();
                        sound::play(&mut state.last_meow, true, volume, pack);
                    }
                });
            }
        }
        WM_EXITSIZEMOVE => {
            let mut r = zeroed();
            GetWindowRect(hwnd, &mut r);
            STATE.with(|cell| {
                let mut s = cell.borrow_mut();
                s.position = Some((r.left, r.top));
                s.save();
            });
        }
        WM_DESTROY => {
            KillTimer(hwnd, 1);
            PostQuitMessage(0);
        }
        _ => {}
    }
    DefWindowProcW(hwnd, msg, w, l)
}

fn main() {
    unsafe {
        SetProcessDPIAware();
        let name = wide("DesktopCatWindow");
        if !FindWindowW(name.as_ptr(), null()).is_null() {
            return;
        }
        let lock = wide("Local\\DesktopCatSingleInstance");
        let mutex = CreateMutexW(null_mut(), 0, lock.as_ptr());
        let already_running = GetLastError() == ERROR_ALREADY_EXISTS;
        if mutex.is_null() {
            return;
        }
        let _instance_lock = OwnedHandle::from_raw_handle(mutex.cast());
        if already_running {
            return;
        }
        let instance = GetModuleHandleW(null());
        let class = WNDCLASSW {
            lpfnWndProc: Some(window),
            hInstance: instance,
            lpszClassName: name.as_ptr(),
            hCursor: LoadCursorW(null_mut(), IDC_ARROW),
            ..zeroed()
        };
        if RegisterClassW(&class) == 0 {
            return;
        }
        let mut work: RECT = zeroed();
        SystemParametersInfoW(SPI_GETWORKAREA, 0, (&mut work as *mut RECT).cast(), 0);
        let (x, y, side) = STATE.with(|cell| {
            let mut s = cell.borrow_mut();
            let side = SIZES[s.size];
            let default = (work.right - side - 16, work.bottom - side - 16);
            let mut point = s.position.unwrap_or(default);
            let center = POINT {
                x: point.0 + side / 2,
                y: point.1 + side / 2,
            };
            if MonitorFromPoint(center, MONITOR_DEFAULTTONULL).is_null() {
                point = default;
            }
            s.position = Some(point);
            (point.0, point.1, side)
        });
        let hwnd = CreateWindowExW(
            WS_EX_LAYERED | WS_EX_TOPMOST | WS_EX_TOOLWINDOW | WS_EX_NOACTIVATE,
            name.as_ptr(),
            wide("Кот на рабочем столе").as_ptr(),
            WS_POPUP,
            x,
            y,
            side,
            side,
            null_mut(),
            null_mut(),
            instance,
            null_mut(),
        );
        if hwnd.is_null() {
            return;
        }
        let devices = [2, 6].map(|usage| RAWINPUTDEVICE {
            usUsagePage: 1,
            usUsage: usage,
            dwFlags: RIDEV_INPUTSINK | if usage == 6 { RIDEV_DEVNOTIFY } else { 0 },
            hwndTarget: hwnd,
        });
        RegisterRawInputDevices(
            devices.as_ptr(),
            devices.len() as u32,
            size_of::<RAWINPUTDEVICE>() as u32,
        );
        paint(hwnd);
        ShowWindow(hwnd, SW_SHOWNOACTIVATE);
        update::start();
        speech::scan_voices();
        SetTimer(hwnd, 1, 33, None);
        let mut msg: MSG = zeroed();
        while GetMessageW(&mut msg, null_mut(), 0, 0) > 0 {
            TranslateMessage(&msg);
            DispatchMessageW(&msg);
        }
    }
}
