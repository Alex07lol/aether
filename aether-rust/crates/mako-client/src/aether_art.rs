//! Fabric MenuArt and WardrobeArt controls, rasterized by tools/fabric_art.py.
use crate::widgets::Rect;
use mako_render::{Renderer, Ui, Weight, rgb};

pub fn install(renderer: &Renderer) {
    let sheet = mako_assets::decode_png(include_bytes!("../assets/aether/controls.png"))
        .expect("Aether UI sprite sheet");
    assert!(renderer.set_gui_region(0, mako_assets::AETHER_TOP, &sheet));
}

pub fn sprite(ui: &mut Ui, r: Rect, [x, y, w, h]: [u32; 4], hover: bool) {
    let y = mako_assets::AETHER_TOP + y + if hover { h + 2 } else { 0 };
    ui.sprite(
        r.x,
        r.y,
        r.w,
        r.h,
        [x as f32, y as f32, w as f32, h as f32],
        rgb(0xffffff),
    );
}

pub fn label(ui: &mut Ui, r: Rect, text: &str, size: f32, color: u32) {
    let weight = Weight::Regular;
    let size = size.min(size * r.w / ui.text_width(text, size, weight).max(0.01));
    let w = ui.text_width(text, size, weight);
    let y = r.y + r.h / 2. - ui.cap_middle(0., size, weight);
    ui.text(r.x + (r.w - w) / 2., y, text, size, weight, rgb(color));
}
