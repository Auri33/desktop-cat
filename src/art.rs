use super::State;
use tiny_skia::*;

struct Canvas<'a> {
    pix: &'a mut Pixmap,
    transform: Transform,
}
impl Canvas<'_> {
    fn path(&mut self, builder: PathBuilder, color: u32) {
        if let Some(path) = builder.finish() {
            self.pix.fill_path(
                &path,
                &paint(color),
                FillRule::Winding,
                self.transform,
                None,
            );
        }
    }
    fn oval(&mut self, x: f32, y: f32, w: f32, h: f32, color: u32) {
        let mut path = PathBuilder::new();
        path.push_oval(Rect::from_xywh(x - w / 2., y - h / 2., w, h).unwrap());
        self.path(path, color);
    }
    fn line(&mut self, color: u32, width: f32, points: &[(f32, f32)]) {
        let mut p = PathBuilder::new();
        p.move_to(points[0].0, points[0].1);
        for &(x, y) in &points[1..] {
            p.line_to(x, y);
        }
        self.stroke(p, color, width);
    }
    fn stroke(&mut self, p: PathBuilder, color: u32, width: f32) {
        let stroke = Stroke {
            width,
            line_cap: LineCap::Round,
            line_join: LineJoin::Round,
            ..Stroke::default()
        };
        self.pix.stroke_path(
            &p.finish().unwrap(),
            &paint(color),
            &stroke,
            self.transform,
            None,
        );
    }
    fn label(&mut self, ch: char, x: f32, y: f32, color: u32, scale: f32) {
        FONT.with(|font| {
            let Some(font) = font else { return };
            let (metrics, mask) = font.rasterize(ch, (6. * scale).max(4.));
            if metrics.width == 0 {
                return;
            }
            let left = (x * scale).round() as i32 - metrics.width as i32 / 2;
            let top = (y * scale).round() as i32 - metrics.height as i32 / 2;
            let side = self.pix.width() as i32;
            for (i, &alpha) in mask.iter().enumerate() {
                let px = left + (i % metrics.width) as i32;
                let py = top + (i / metrics.width) as i32;
                if alpha == 0 || !(0..side).contains(&px) || !(0..side).contains(&py) {
                    continue;
                }
                let index = ((py * side + px) * 4) as usize;
                let pixel = &mut self.pix.data_mut()[index..index + 4];
                for (offset, shift) in [16, 8, 0].into_iter().enumerate() {
                    let value = (color >> shift) & 255;
                    pixel[offset] = ((value * alpha as u32
                        + pixel[offset] as u32 * (255 - alpha as u32))
                        / 255) as u8;
                }
            }
        });
    }
}
thread_local! {
    static WALL_E: Pixmap = Pixmap::decode_png(include_bytes!("../assets/wall-e/portrait.png"))
        .expect("bundled WALL-E portrait is valid");
    static CHIP: Pixmap = Pixmap::decode_png(include_bytes!("../assets/chip/portrait.png"))
        .expect("bundled Chip portrait is valid");
    static PIKACHU: Pixmap = Pixmap::decode_png(include_bytes!("../assets/pikachu/portrait.png"))
        .expect("bundled Pikachu portrait is valid");
    static FROG_CAT: Pixmap = Pixmap::decode_png(include_bytes!("../assets/frog-cat/portrait.png"))
        .expect("bundled Frog Cat portrait is valid");
    static DALE: Pixmap = Pixmap::decode_png(include_bytes!("../assets/dale/portrait.png"))
        .expect("bundled Chip and Dale portrait is valid");
    static EVE: Pixmap = Pixmap::decode_png(include_bytes!("../assets/eve/portrait.png"))
        .expect("bundled EVE portrait is valid");
    static GIZMO: Pixmap = Pixmap::decode_png(include_bytes!("../assets/gizmo/portrait.png"))
        .expect("bundled Gizmo portrait is valid");
    static GRIFFIN: Pixmap = griffin_sprite();
    static FONT: Option<fontdue::Font> = {
        #[cfg(target_os = "macos")]
        let path = std::path::PathBuf::from("/System/Library/Fonts/Supplemental/Arial.ttf");
        #[cfg(not(target_os = "macos"))]
        let path = {
        let root = std::env::var_os("WINDIR").unwrap_or_else(|| "C:/Windows".into());
            std::path::PathBuf::from(root).join("Fonts/segoeui.ttf")
        };
        std::fs::read(path).ok()
            .and_then(|bytes| fontdue::Font::from_bytes(bytes, fontdue::FontSettings::default()).ok())
    };
}
fn paint(rgb: u32) -> Paint<'static> {
    let mut p = Paint {
        anti_alias: true,
        ..Paint::default()
    };
    p.set_color_rgba8((rgb >> 16) as u8, (rgb >> 8) as u8, rgb as u8, 255);
    p
}
fn mix(from: u32, to: u32, amount: f32) -> u32 {
    [16, 8, 0].into_iter().fold(0, |result, shift| {
        let a = ((from >> shift) & 255) as f32;
        let b = ((to >> shift) & 255) as f32;
        result | (((a + (b - a) * amount) as u32) << shift)
    })
}

pub const ROWS: [(&[u16], f32, f32); 4] = [
    (&[41, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14], 49., 154.),
    (
        &[16, 17, 18, 19, 20, 21, 22, 23, 24, 25, 26, 27, 43],
        58.,
        164.,
    ),
    (&[30, 31, 32, 33, 34, 35, 36, 37, 38, 39, 40, 28], 61., 174.),
    (&[44, 45, 46, 47, 48, 49, 50, 51, 52, 53, 57], 65., 184.),
];

const RADIO_BUTTONS: [(f32, bool); 2] = [(61., true), (111., false)];
const RADIO_BUTTON_Y: f32 = 190.;
const RADIO_BUTTON_WIDTH: f32 = 46.;
const RADIO_BUTTON_HEIGHT: f32 = 17.;

pub fn radio_button_at(x: f32, y: f32) -> Option<bool> {
    if !(RADIO_BUTTON_Y..RADIO_BUTTON_Y + RADIO_BUTTON_HEIGHT).contains(&y) {
        return None;
    }
    RADIO_BUTTONS.into_iter().find_map(|(left, play)| {
        (left..left + RADIO_BUTTON_WIDTH).contains(&x).then_some(play)
    })
}

pub fn draw(pix: &mut Pixmap, s: &State, cursor_x: f32, cursor_y: f32) {
    let side = pix.width() as f32;
    if s.green {
        pix.fill(Color::from_rgba8(0, 255, 0, 255));
    }
    let mut c = Canvas {
        pix,
        transform: Transform::from_scale(side / 208., side / 208.),
    };
    let [fur, mark, iris, base, key, mouse] = s.colors;
    static IMAGES: [std::sync::OnceLock<Option<Pixmap>>; super::COATS.len()] =
        [const { std::sync::OnceLock::new() }; super::COATS.len()];
    let custom = super::coat_index(&s.colors).and_then(|index| {
        IMAGES[index].get_or_init(|| {
            let path = super::custom_dir().join(format!("{index}.png"));
            if path.metadata().ok()?.len() > 4_000_000 { return None; }
            let bytes = std::fs::read(path).ok()?;
            let dimensions = bytes.get(16..24)?;
            if dimensions.chunks_exact(4).any(|v| u32::from_be_bytes(v.try_into().unwrap()) > 1024) {
                return None;
            }
            Pixmap::decode_png(&bytes).ok()
        }).as_ref()
    });
    let radio = s.colors[..3] == super::RADIO_COAT;
    let wall_e = s.colors[..3] == super::WALL_E_COAT;
    let gizmo = s.colors[..3] == super::GIZMO_COAT;
    let chip = s.colors[..3] == super::CHIP_COAT;
    let pikachu = s.colors[..3] == super::PIKACHU_COAT;
    let frog_cat = s.colors[..3] == super::FROG_CAT_COAT;
    let dale = s.colors[..3] == super::DALE_COAT;
    let eve = s.colors[..3] == super::EVE_COAT;
    let portrait = pikachu || frog_cat || dale || chip || eve || gizmo || s.colors[..3] == super::GRIFFIN_COAT;
    let tree = s.colors[..3] == super::TREE_COAT;
    let rose = s.colors[..3] == super::ROSE_COAT;
    let reader = s.colors[..3] == super::READER_COAT;
    let trim = if reader {
        0xcc8305
    } else {
        mix(fur, 0x17121c, 0.42)
    };
    let time = s.now();
    let sleep = time - s.last > 35.;
    let pet = time - s.petted < 0.32;
    let click = time - s.clicked < 0.21;
    let scroll = time - s.scrolled < 0.27;
    let type_age = time - s.typed;
    let key_target = ROWS.iter().find_map(|&(row, x, y)| {
        row.iter()
            .position(|&scan| scan == s.scan)
            .map(|column| (x + column as f32 * 10., y))
    });
    let typing = type_age < 0.22 && !s.eyes_closed();
    let breath = (time * if sleep { 2. } else { 3. }).sin() * if sleep { 1.8 } else { 0.9 };
    let sway = (time * 2.3).sin() * if sleep { 1. } else { 5. };
    let head_y = 68.
        + breath
        + if pet {
            -2.
        } else if sleep {
            5.
        } else {
            0.
        };

    if radio && custom.is_none() {
        draw_spotiphone(
            &mut c,
            s.radio_playing(),
            time,
        );
        draw_radio_buttons(&mut c, s);
        return;
    }
    if let Some(bitmap) = custom {
        draw_portrait(&mut c, side, breath, typing || click, s.paw, bitmap);
    } else if tree {
        draw_tree(&mut c, typing || click, s.tree_phase);
    } else if wall_e {
        let gaze = [
            ((cursor_x - 104.) / 85.).clamp(-1., 1.) * 6.,
            ((cursor_y - 40.) / 95.).clamp(-1., 1.) * 4.,
        ];
        let bounce = breath - if typing || click || pet { 3. } else { 0. };
        draw_wall_e(&mut c, bounce, gaze, sleep || s.eyes_closed(), typing || click || pet);
    } else if portrait {
        let sprite = if pikachu { &PIKACHU } else if frog_cat { &FROG_CAT } else if dale { &DALE } else if chip { &CHIP } else if eve { &EVE } else if gizmo { &GIZMO } else { &GRIFFIN };
        let lift = if eve { (time * 2.8).sin() * 3. - 4. } else { breath };
        sprite.with(|bitmap| draw_portrait(&mut c, side, lift, typing || ((eve || frog_cat || pikachu) && click), s.paw, bitmap));
    } else {
        let mut tail = PathBuilder::new();
        tail.move_to(132., 124.);
        tail.cubic_to(169., 143., 158., 94. + sway, 182., 102. + sway);
        c.stroke(tail, trim, 16.);
        let mut tail_tip = PathBuilder::new();
        tail_tip.move_to(166., 112. + sway * 0.65);
        tail_tip.quad_to(173., 98. + sway, 182., 102. + sway);
        c.stroke(tail_tip, mark, 11.);
        c.oval(103., 112., 83., 76. + breath, fur);
        c.oval(104., 121., 52., 49., mix(fur, mark, 0.5));
        c.oval(76., 138., 31., 18., trim);
        c.oval(128., 138., 31., 18., trim);

        for (x, tip, dir) in [(76., 60., 1.), (124., 140., -1.)] {
            let mut ear = PathBuilder::new();
            ear.move_to(x + dir * 11., head_y - 20.);
            ear.quad_to(tip, head_y - 56., tip - 5. * dir, head_y - 38.);
            ear.quad_to(tip - 9. * dir, head_y - 24., x - dir * 13., head_y - 6.);
            ear.close();
            c.path(ear, fur);
            let mut inside = PathBuilder::new();
            inside.move_to(tip, head_y - 28.);
            inside.quad_to(tip + dir * 2., head_y - 46., tip + dir * 13., head_y - 27.);
            inside.close();
            c.path(inside, mix(fur, 0xf0a0a9, 0.75));
        }
        c.oval(100., head_y, 83., 63., fur);
        for (x, width, length) in [(89., 8., 12.), (100., 9., 17.), (111., 8., 12.)] {
            c.oval(x, head_y - 26., width, length, mark);
        }
        for (x, dir) in [(81., -1.), (119., 1.)] {
            c.oval(
                x + 5. * dir,
                head_y + 13.,
                15.,
                7.,
                mix(mark, 0xefadc0, 0.45),
            );
            for offset in [-1., 1.] {
                c.line(
                    mix(fur, 0xd7b8bd, 0.58),
                    1.2,
                    &[
                        (x + 14. * dir, head_y + 9. + offset * 2.),
                        (x + 26. * dir, head_y + 10. + offset * 5.),
                    ],
                );
            }
            if sleep || pet || s.eyes_closed() || time % 5.4 > 5.27 {
                c.line(
                    trim,
                    2.5,
                    &[
                        (x - 8., head_y + 1.),
                        (x - 3., head_y + 4.),
                        (x + 3., head_y + 4.),
                        (x + 8., head_y + 1.),
                    ],
                );
            } else {
                let dx = ((cursor_x - 100.) / 85.).clamp(-1., 1.) * 3.8;
                let dy = ((cursor_y - head_y) / 95.).clamp(-1., 1.) * 3.;
                c.oval(x, head_y, 23., 19., trim);
                c.oval(x, head_y, 19., 16., iris);
                c.oval(x + dx, head_y + dy, 8., 13., 0x201c2b);
                c.oval(x + dx - 1.6, head_y + dy - 3., 3.4, 3.4, 0xfff6e8);
            }
        }
        if reader {
            let frame = 0x30292b;
            for x in [81., 119.] {
                let mut lens = PathBuilder::new();
                lens.push_oval(Rect::from_xywh(x - 15., head_y - 11., 30., 25.).unwrap());
                c.stroke(lens, frame, 2.8);
            }
            let mut bridge = PathBuilder::new();
            bridge.move_to(96., head_y);
            bridge.quad_to(100., head_y - 5., 104., head_y);
            c.stroke(bridge, frame, 2.6);
            c.line(frame, 2.6, &[(66., head_y), (61., head_y - 3.)]);
            c.line(frame, 2.6, &[(134., head_y), (139., head_y - 3.)]);
        }
        c.oval(100., head_y + 13., 7., 4., 0xe699a5);
        c.line(
            trim,
            1.3,
            &[
                (100., head_y + 15.),
                (100., head_y + 18.),
                (96., head_y + 20.),
                (93., head_y + 18.),
            ],
        );
        c.line(
            trim,
            1.3,
            &[
                (100., head_y + 18.),
                (104., head_y + 20.),
                (107., head_y + 18.),
            ],
        );

        if rose {
            draw_rose(&mut c, head_y + 17.);
        }
    }

    let mut board = PathBuilder::new();
    board.move_to(48., 146.);
    board.line_to(181., 146.);
    board.quad_to(187., 146., 188., 153.);
    board.line_to(198., 190.);
    board.quad_to(201., 200., 192., 200.);
    board.line_to(43., 200.);
    board.quad_to(35., 200., 37., 192.);
    board.line_to(40., 154.);
    board.quad_to(41., 146., 48., 146.);
    board.close();
    c.path(board, base);
    let ink = if (key >> 16) + ((key >> 8) & 255) + (key & 255) > 400 {
        0x332c42
    } else {
        0xffffff
    };
    for (row, x, y) in ROWS {
        for (i, &scan) in row.iter().enumerate() {
            let x = x + i as f32 * 10.;
            let active = typing && scan == s.scan;
            let width = if scan == 57 { 18. } else { 8. };
            let mut cap = PathBuilder::new();
            cap.push_rect(Rect::from_xywh(x - 3.8, y - 3.5, width, 7.).unwrap());
            c.path(cap, if active { 0xffaa67 } else { key });
            if let Some(ch) = s.labels[scan as usize] {
                c.label(ch, x, y, ink, side / 208.);
            }
        }
    }
    c.oval(22., 168., 26., 37., mix(mouse, 0x252031, 0.46));
    c.oval(
        22.,
        166.,
        23.,
        33.,
        if click {
            mix(mouse, 0xffffff, 0.38)
        } else {
            mouse
        },
    );
    c.line(0x443347, 1.2, &[(22., 153.), (22., 166.)]);
    c.oval(
        22.,
        if scroll {
            157. + (time * 75.).sin() * 4.
        } else {
            157.
        },
        3.5,
        7.,
        if scroll { 0xfff0cc } else { 0x443347 },
    );

    for (right, x) in [(false, 78.), (true, 125.)]
        .into_iter()
        .filter(|_| custom.is_none() && !tree && !portrait && !wall_e)
    {
        let (mut end_x, mut end_y) = (x, 135.);
        if (click || scroll) && !right {
            (end_x, end_y) = (23., 155.);
        } else if typing && s.paw == right {
            let (key_x, key_y) = key_target.unwrap_or((x, 160.));
            let reach = (1. - type_age / 0.22).clamp(0., 1.).sqrt();
            end_x += (key_x - x) * reach;
            end_y += (key_y - 135.) * reach;
        }
        let mut arm = PathBuilder::new();
        arm.move_to(x, 110.);
        arm.quad_to(x + (end_x - x) * 0.25, 131., end_x, end_y);
        c.stroke(arm, trim, 17.);
        c.oval(end_x, end_y, 14., 13., mark);
    }
    if sleep && !tree {
        for (x, y, w) in [(144., 46., 5.), (154., 33., 8.)] {
            c.line(
                0xffca90,
                1.9,
                &[(x, y), (x + w, y), (x, y + w), (x + w, y + w)],
            );
        }
    }
    if pet && !tree {
        let y = head_y - 40. + (time * 5.).sin() * 3.;
        let mut heart = PathBuilder::new();
        heart.move_to(98., y);
        heart.cubic_to(84., y - 9., 94., y - 16., 98., y - 10.);
        heart.cubic_to(104., y - 17., 112., y - 8., 98., y);
        c.path(heart, 0xf2819e);
    }
    draw_radio_buttons(&mut c, s);
}

fn draw_radio_buttons(c: &mut Canvas<'_>, s: &State) {
    let active = s.radio_active();
    for (x, play) in RADIO_BUTTONS {
        let mut button = PathBuilder::new();
        button.push_rect(Rect::from_xywh(x, RADIO_BUTTON_Y, RADIO_BUTTON_WIDTH, RADIO_BUTTON_HEIGHT).unwrap());
        c.path(button, if play == active { 0x426b54 } else { 0x363049 });
        let center = x + RADIO_BUTTON_WIDTH / 2.;
        let mut icon = PathBuilder::new();
        if play {
            icon.move_to(center - 4., 194.);
            icon.line_to(center + 5., 198.5);
            icon.line_to(center - 4., 203.);
            icon.close();
        } else {
            icon.push_rect(Rect::from_xywh(center - 4., 194.5, 8., 8.).unwrap());
        }
        c.path(icon, 0xffecd4);
    }
}

fn draw_rose(c: &mut Canvas<'_>, mouth: f32) {
    c.line(
        0x61915a,
        2.4,
        &[(73., mouth + 7.), (104., mouth), (153., mouth + 7.)],
    );
    c.oval(136., mouth + 11., 13., 5., 0x5c8953);
    c.oval(146., mouth + 4., 12., 5., 0x427849);
    for (x, y, w, h, color) in [
        (156., 7., 21., 19., 0x8e2639),
        (151., 4., 12., 13., 0xdb475a),
        (160., 2., 12., 12., 0xc5354b),
        (162., 9., 12., 12., 0xe94e67),
        (155., 7., 10., 9., 0xaf2646),
        (156., 5., 5., 4., 0xf9768a),
    ] {
        c.oval(x, mouth + y, w, h, color);
    }
}

fn draw_tree(c: &mut Canvas<'_>, flashing: bool, phase: bool) {
    c.oval(108., 140., 105., 12., 0x1d4838);
    c.line(0x966347, 14., &[(108., 125.), (108., 139.)]);
    for (tip, edge, bottom, width, color) in [
        (57., 123., 137., 53., 0x226349),
        (37., 96., 111., 43., 0x347e55),
        (21., 70., 79., 32., 0x51a76d),
    ] {
        let mut branch = PathBuilder::new();
        branch.move_to(108., tip);
        branch.quad_to(108. - width * 0.35, edge - 12., 108. - width, edge);
        branch.quad_to(84., bottom, 108., bottom);
        branch.quad_to(132., bottom, 108. + width, edge);
        branch.quad_to(108. + width * 0.35, edge - 12., 108., tip);
        branch.close();
        c.path(branch, color);
    }
    let mut star = PathBuilder::new();
    for i in 0..10 {
        let angle = -std::f32::consts::FRAC_PI_2 + i as f32 * std::f32::consts::PI / 5.;
        let radius = if i % 2 == 0 { 13. } else { 6. };
        let (x, y) = (108. + angle.cos() * radius, 21. + angle.sin() * radius);
        if i == 0 {
            star.move_to(x, y);
        } else {
            star.line_to(x, y);
        }
    }
    star.close();
    c.path(star, 0xffcf70);
    let bulbs = [
        &[(88., 61.), (101., 65.), (114., 65.), (127., 60.)][..],
        &[
            (76., 88.),
            (91., 93.),
            (108., 96.),
            (125., 93.),
            (139., 88.),
        ][..],
        &[
            (63., 114.),
            (82., 121.),
            (100., 125.),
            (118., 125.),
            (136., 121.),
            (151., 115.),
        ][..],
    ];
    let colors = [0xffc85d, 0xff768c, 0x83dcff, 0xdbadff];
    let mut index = 0;
    for row in bulbs {
        c.line(0x193e36, 1.6, row);
        for &(x, y) in row {
            let color = colors[index % colors.len()];
            let lit = flashing && (index % 2 == usize::from(phase));
            if lit {
                c.oval(x, y, 13., 13., mix(0x347e55, color, 0.40));
            }
            c.oval(
                x,
                y,
                5.7,
                5.7,
                if lit {
                    color
                } else {
                    mix(0x294a3d, color, 0.38)
                },
            );
            if lit {
                c.oval(x - 0.6, y - 0.6, 2.5, 2.5, 0xfff8db);
            }
            index += 1;
        }
    }
}

fn griffin_sprite() -> Pixmap {
    let mut sprite = Pixmap::decode_png(include_bytes!("../assets/griffin/portrait.png"))
        .expect("embedded Griffin PNG");
    let (width, height) = (sprite.width() as usize, sprite.height() as usize);
    let mut open = Vec::from_iter((0..width).flat_map(|x| [x, (height - 1) * width + x]));
    open.extend((1..height - 1).flat_map(|y| [y * width, y * width + width - 1]));
    let data = sprite.data_mut();
    while let Some(index) = open.pop() {
        let pixel = &mut data[index * 4..index * 4 + 4];
        if pixel[3] == 0 || pixel[..3].iter().any(|&value| value < 238) {
            continue;
        }
        pixel.fill(0);
        let x = index % width;
        if x > 0 {
            open.push(index - 1);
        }
        if x + 1 < width {
            open.push(index + 1);
        }
        if index >= width {
            open.push(index - width);
        }
        if index + width < width * height {
            open.push(index + width);
        }
    }
    sprite
}

fn draw_wall_e(c: &mut Canvas<'_>, y: f32, [dx, dy]: [f32; 2], closed: bool, active: bool) {
    WALL_E.with(|sprite| {
        let transform = c.transform.pre_translate(0., y).pre_scale(
            208. / sprite.width() as f32,
            150. / sprite.height() as f32,
        );
        let paint = PixmapPaint { quality: FilterQuality::Bicubic, ..PixmapPaint::default() };
        c.pix.draw_pixmap(0, 0, sprite.as_ref(), &paint, transform, None);
    });
    for x in [74., 134.] {
        if closed {
            c.line(0x151d27, 3., &[(x - 8., 41. + y), (x + 8., 41. + y)]);
        } else {
            c.oval(x + dx, 41. + y + dy, 16., 16., 0x111921);
            c.oval(x + dx - 3., 37. + y + dy, 5., 5., 0xc5e5e9);
        }
    }
    c.oval(123., 98. + y, 7., 4., if active { 0xb7f288 } else { 0x75814e });
}

fn draw_portrait(c: &mut Canvas<'_>, side: f32, breath: f32, typing: bool, right: bool, sprite: &Pixmap) {
        let unit = side / 208.;
        let scale = 151. * unit / sprite.height() as f32;
        let x = (side - sprite.width() as f32 * scale) / 2.;
        let lean = if typing {
            if right {
                3.
            } else {
                -3.
            }
        } else {
            0.
        };
        let transform = Transform::from_row(scale, 0., 0., scale, x, breath * unit)
            .post_concat(Transform::from_rotate_at(lean, side / 2., 125. * unit));
        let paint = PixmapPaint {
            quality: FilterQuality::Bicubic,
            ..PixmapPaint::default()
        };
        c.pix
            .draw_pixmap(0, 0, sprite.as_ref(), &paint, transform, None);
}

fn draw_spotiphone(c: &mut Canvas<'_>, playing: bool, time: f32) {
    let mut lid = PathBuilder::new();
    lid.move_to(41., 87.);
    lid.line_to(50., 33.);
    lid.line_to(158., 33.);
    lid.line_to(171., 87.);
    lid.close();
    c.path(lid, 0x814322);
    c.line(0xe4a45a, 6., &[(48., 34.), (160., 34.)]);
    c.oval(104., 79., 90., 19., 0x282530);
    c.oval(104., 79., 30., 8., 0xae5242);

    for (x, y, w, h, color) in [
        (31., 80., 146., 103., 0x9b5631),
        (39., 88., 130., 86., 0xf0cd91),
        (43., 92., 122., 49., 0xe9c487),
        (44., 144., 120., 20., 0x37323b),
    ] {
        let mut layer = PathBuilder::new();
        layer.push_rect(Rect::from_xywh(x, y, w, h).unwrap());
        c.path(layer, color);
    }
    for y in [98., 104., 110., 116., 122., 128., 134.] {
        c.line(0xc39561, 1., &[(47., y), (161., y)]);
    }
    for x in [57., 151.] {
        c.oval(x, 153., 14., 14., 0x603e36);
        c.oval(x, 153., 10., 10., 0xffe6ad);
    }
    c.line(
        if playing { 0xffcf70 } else { 0x806854 },
        2.,
        &[(71., 153.), (137., 153.)],
    );
    for i in 0..5 {
        let x = 88. + i as f32 * 8.;
        let height = if playing {
            5. + (time * 8. + i as f32).sin().abs() * 14.
        } else {
            4.
        };
        c.line(0xffcb72, 2., &[(x, 154.), (x, 154. - height)]);
    }
}
