use mako_render::{Color, Ui, Weight, rgb};

const WHITE: u32 = 0xeef4fa;
const BLUE: u32 = 0x139bff;
const LIGHT_BLUE: u32 = 0x40b6ff;
pub const MARK_ASPECT: f32 = 1.12;
const MARK_HEIGHT: f32 = 1.45;
const GAP: f32 = 0.5;
const TRACKING: f32 = 0.16;

#[derive(Clone, Copy)]
pub struct Colors {
    pub body: Color,
    pub shade: Color,
    pub word: Color,
}

impl Colors {
    pub fn flat(color: Color) -> Self {
        Self {
            body: color,
            shade: color,
            word: color,
        }
    }
}

impl Default for Colors {
    fn default() -> Self {
        Self {
            body: rgb(WHITE),
            shade: rgb(BLUE),
            word: rgb(LIGHT_BLUE),
        }
    }
}

// Aether's angular silhouette, in units of mark height.
const BODY: &[(f32, f32)] = &[(0.0, 1.0), (0.60, 0.0), (1.12, 0.84), (0.61, 0.40)];
const SHADE: &[(f32, f32)] = &[(0.0, 1.0), (0.60, 0.25), (1.12, 0.84), (0.60, 0.40)];
const RIDGE: &[(f32, f32)] = &[(0.36, 0.80), (0.75, 0.57), (1.12, 0.84), (0.75, 0.67)];
pub fn mark_lockup_height(size: f32) -> f32 {
    (size * MARK_HEIGHT).max(size * mako_render::ui::LINE_HEIGHT)
}

pub fn lockup_size(ui: &mut Ui, size: f32, name: bool) -> (f32, f32) {
    let mark_h = size * MARK_HEIGHT;
    let mut width = mark_h * MARK_ASPECT;
    if name {
        width += size * GAP + wordmark_width(ui, size);
    }
    (width, mark_h.max(ui.line_height(size)))
}

pub fn lockup(ui: &mut Ui, (x, y): (f32, f32), size: f32, name: bool, colors: Colors) -> f32 {
    let mark_h = size * MARK_HEIGHT;
    let line = ui.line_height(size);
    let middle = y + mark_h.max(line) / 2.0;
    let mark_w = mark(ui, (x, middle - mark_h / 2.0), mark_h, colors);
    if !name {
        return mark_w;
    }
    let text_x = x + mark_w + size * GAP;
    let at = Some((text_x, middle - line / 2.0));
    mark_w + size * GAP + wordmark(ui, at, size, colors, "RUST")
}

pub fn lockup_store(ui: &mut Ui, (x, y): (f32, f32), size: f32, colors: Colors) -> f32 {
    let mark_h = size * MARK_HEIGHT;
    let line = ui.line_height(size);
    let middle = y + mark_h.max(line) / 2.0;
    let mark_w = mark(ui, (x, middle - mark_h / 2.0), mark_h, colors);
    let text_x = x + mark_w + size * GAP;
    let at = Some((text_x, middle - line / 2.0));
    mark_w + size * GAP + wordmark(ui, at, size, colors, "STORE")
}

fn wordmark_width(ui: &mut Ui, size: f32) -> f32 {
    wordmark(ui, None, size, Colors::default(), "RUST")
}

fn wordmark(ui: &mut Ui, at: Option<(f32, f32)>, size: f32, colors: Colors, second: &str) -> f32 {
    let tracking = size * TRACKING;
    let space = ui.text_width(" ", size, Weight::Brand);
    let mut buf = [0u8; 4];
    let mut width = 0.0;
    for (index, (word, color)) in [("AETHER", colors.body), (second, colors.word)]
        .into_iter()
        .enumerate()
    {
        if index > 0 {
            width += space + tracking;
        }
        for (i, c) in word.chars().enumerate() {
            if i > 0 {
                width += tracking;
            }
            let glyph = c.encode_utf8(&mut buf);
            if let Some((x, y)) = at {
                ui.text(x + width, y, glyph, size, Weight::Brand, color);
            }
            width += ui.text_width(glyph, size, Weight::Brand);
        }
    }
    width
}

pub fn mark(ui: &mut Ui, (x, y): (f32, f32), height: f32, colors: Colors) -> f32 {
    let scale = ui.scale().max(1.0);
    let step = 1.0 / scale;
    let y = (y * scale).round() / scale;
    for (shape, color) in [
        (BODY, colors.body),
        (SHADE, colors.shade),
        (RIDGE, colors.body),
    ] {
        fill(ui, shape, (x, y), height, step, color);
    }
    height * MARK_ASPECT
}

fn fill(
    ui: &mut Ui,
    shape: &[(f32, f32)],
    (x, y): (f32, f32),
    height: f32,
    step: f32,
    color: Color,
) {
    let rows = (height / step).ceil() as usize;
    let mut crossings = [0.0f32; 32];
    for row in 0..rows {
        let top = row as f32 * step;
        let level = (top + step / 2.0) / height;
        let mut count = 0;
        for (i, &(ax, ay)) in shape.iter().enumerate() {
            let (bx, by) = shape[(i + 1) % shape.len()];
            if (ay <= level) != (by <= level) && count < crossings.len() {
                crossings[count] = ax + (level - ay) / (by - ay) * (bx - ax);
                count += 1;
            }
        }
        let hits = &mut crossings[..count];
        hits.sort_by(f32::total_cmp);
        for &[left, right] in hits.as_chunks::<2>().0 {
            ui.rect(
                x + left * height,
                y + top,
                (right - left) * height,
                step,
                color,
                0.0,
            );
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn lockup_width_matches_what_is_drawn() {
        let mut ui = Ui::new();
        ui.begin(1280, 720, 2.0);
        let (width, height) = lockup_size(&mut ui, 7.0, true);
        let drawn = lockup(&mut ui, (10.0, 10.0), 7.0, true, Colors::default());
        assert!((width - drawn).abs() < 0.01);
        assert!(height >= 7.0 * MARK_HEIGHT);
        let (mark_only, _) = lockup_size(&mut ui, 7.0, false);
        assert!(mark_only < width);
    }

    #[test]
    fn mark_shapes_are_closed_and_inside_the_box() {
        for shape in [BODY, SHADE, RIDGE] {
            assert!(shape.len() >= 3);
            assert!(
                shape
                    .iter()
                    .all(|&(x, y)| (0.0..=MARK_ASPECT).contains(&x) && (0.0..=1.0).contains(&y))
            );
        }
    }
}
