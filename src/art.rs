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
    static FONT: Option<fontdue::Font> = {
        let root = std::env::var_os("WINDIR").unwrap_or_else(|| "C:/Windows".into());
        std::fs::read(std::path::PathBuf::from(root).join("Fonts/segoeui.ttf")).ok()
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

    for (right, x) in [(false, 78.), (true, 125.)] {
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
    if sleep {
        for (x, y, w) in [(144., 46., 5.), (154., 33., 8.)] {
            c.line(
                0xffca90,
                1.9,
                &[(x, y), (x + w, y), (x, y + w), (x + w, y + w)],
            );
        }
    }
    if pet {
        let y = head_y - 40. + (time * 5.).sin() * 3.;
        let mut heart = PathBuilder::new();
        heart.move_to(98., y);
        heart.cubic_to(84., y - 9., 94., y - 16., 98., y - 10.);
        heart.cubic_to(104., y - 17., 112., y - 8., 98., y);
        c.path(heart, 0xf2819e);
    }
}
