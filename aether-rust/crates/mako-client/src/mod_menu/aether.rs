use super::*;
use crate::aether_art::{label, sprite};
use crate::cosmetics::CapeChoice as Cape;

const CATEGORIES: [&str; 9] = [
    "All modules",
    "Graphics",
    "Render",
    "Interface",
    "Audio",
    "HUD",
    "PvP",
    "Movement",
    "Player",
];
pub(super) fn category(id: &str) -> usize {
    match id {
        "motion_blur" | "particle_changer" | "fullbright" | "environment" | "custom_sky"
        | "glint_color" | "menu_blur" | "clear_glass" | "clear_water" | "dynamic_lights"
        | "better_grass" | "edge_smoothing" => 1,
        "block_outline" | "fov_changer" | "nametag" | "low_fire" | "view_model" | "items_2d"
        | "item_physics" | "chunk_borders" | "old_animations" | "smooth_swap" | "paper_doll" => 2,
        "chat"
        | "scoreboard"
        | "tab_list"
        | "titles"
        | "boss_bar"
        | "action_bar"
        | "scroll_tooltips"
        | "reconnect"
        | "nick_hider"
        | "qol_confirm_disconnect" => 3,
        "kill_sounds" | "sound_tweaks" => 4,
        "combo_counter" | "hit_colour" | "custom_crosshair" | "hitbox" | "hurt_cam"
        | "cooldowns" | "low_health" | "tnt_countdown" | "snaplook" => 6,
        "toggle_sprint" | "toggle_sneak" | "fly_boost" | "freelook" => 7,
        "zoom" | "waypoints" => 8,
        _ => 5,
    }
}
fn caption(ui: &mut Ui, r: Rect, text: &str, size: f32, color: u32) {
    let t = fit(ui, text, size, Weight::Regular, r.w);
    let y = r.y + r.h / 2. - ui.cap_middle(0., size, Weight::Regular);
    ui.text(r.x, y, &t, size, Weight::Regular, rgb(color));
}
fn box_at(ui: &mut Ui, r: Rect, color: u32, rad: f32) {
    ui.rect(r.x, r.y, r.w, r.h, rgb(color), rad);
}
impl ModMenu {
    pub(super) fn draw_quick(&mut self, ui: &mut Ui) {
        let (w, h) = ui.size();
        let k = (w / 860.).min(h / 484.);
        let rect = |x: f32, y: f32, a: f32, b: f32| Rect {
            x: w / 2. + x * k,
            y: h / 2. + y * k,
            w: a * k,
            h: b * k,
        };
        sprite(ui, rect(-79., -29., 158., 58.), [0, 258, 316, 116], false);
        for (i, hit) in [Hit::TabLocker, Hit::TabMods, Hit::Studio]
            .into_iter()
            .enumerate()
        {
            let x = i as f32 * 50. - 50.;
            let r = rect(x - 21., -21., 42., 42.);
            let hover = self.is_hovered(hit);
            sprite(ui, r, [320 + 88 * i as u32, 258, 84, 84], hover);
            if hover {
                let width = if i == 0 { 68 } else { 52 };
                sprite(
                    ui,
                    rect(x - width as f32 / 2., 33., width as f32, 16.),
                    [150 * i as u32, 842, width * 2, 32],
                    false,
                );
            }
            self.push(r, hit);
        }
    }

    pub(super) fn draw_capes(&mut self, ui: &mut Ui) {
        let (w, h) = ui.size();
        let k = (w / 420.)
            .min(h / 252.)
            .min((w / 1200.).min(h / 700.).max(1. / ui.scale()));
        let rect = |x: f32, y: f32, a: f32, b: f32| Rect {
            x: (w - 356. * k) / 2. + x * k,
            y: (h - 194. * k) / 2. + y * k,
            w: a * k,
            h: b * k,
        };
        sprite(ui, rect(0., 0., 356., 194.), [0, 448, 712, 388], false);
        let current = crate::cosmetics::current();
        let mut text = if current == Cape::NONE {
            "Select a cape".to_string()
        } else {
            current.label().to_string()
        };
        let capes = Cape::listed();
        self.cape_page = self.cape_page.min(capes.len().saturating_sub(2) / 14);
        if self.cape_page != 0 {
            box_at(ui, rect(8., 7., 340., 80.), 0x0b2035, 5. * k);
        }
        for (i, &choice) in capes
            .iter()
            .skip(1 + 14 * self.cape_page)
            .take(14)
            .enumerate()
        {
            let col = (i % 7) as f32;
            let row = (i / 7) as f32;
            let r = rect(14. + 48. * col, 13. + 72. * row, 40., 64.);
            if self.cape_page != 0 || i >= 7 {
                locker::cape_art(ui, choice, (r.x + r.w / 2., r.y + r.h / 2.), r.h, 1.);
            }
            let hit = Hit::Cape(choice);
            self.push(r, hit);
            if self.is_hovered(hit) {
                text = choice.label().to_string();
            }
            if choice == current || self.is_hovered(hit) {
                ui.stroke(
                    r.x,
                    r.y,
                    r.w,
                    r.h,
                    rgb(0x53caff),
                    5.5 * k,
                    if current == choice { 2. * k } else { k },
                );
            }
            if choice == current {
                box_at(
                    ui,
                    rect(38. + 48. * col, 15. + 72. * row, 14., 14.),
                    0x008ee4,
                    7. * k,
                );
                let a = r.x + 31. * k;
                let b = r.y + 9. * k;
                ui.line((a - 3. * k, b), (a - k, b + 2. * k), 1.5 * k, rgb(0xffffff));
                ui.line(
                    (a - k, b + 2. * k),
                    (a + 3. * k, b - 2. * k),
                    1.5 * k,
                    rgb(0xffffff),
                );
            }
        }
        for (x, hit, icon) in [
            (10., Hit::CapePage(false), "<"),
            (39., Hit::CapePage(true), ">"),
            (260., Hit::CapeFolder, "+"),
        ] {
            if (x == 10. && self.cape_page == 0)
                || (x == 39. && capes.len() <= 1 + (self.cape_page + 1) * 14)
            {
                continue;
            }
            let r = rect(x, 158., 24., 24.);
            if self.is_hovered(hit) {
                box_at(ui, r, 0x143d63, 5. * k);
                if x == 260. {
                    text = "Open cape folder".into();
                }
            }
            self.push(r, hit);
            label(ui, r, icon, 16. * k, 0xffffff);
        }
        label(ui, rect(67., 158., 183., 24.), &text, 11. * k, 0xb8cde2);
        self.push(rect(318., 158., 24., 24.), Hit::Close);
    }

    pub(super) fn draw_aether_grid(
        &mut self,
        ui: &mut Ui,
        mods: &Mods,
        frame: &HudFrame,
        base: f32,
    ) -> Option<HealthPreview> {
        let (w, h) = ui.size();
        let k = 0.76 * (w / 1040.).min(h / 600.);
        let rect = |x: f32, y: f32, a: f32, b: f32| Rect {
            x: (w - 1040. * k) / 2. + x * k,
            y: (h - 600. * k) / 2. + y * k,
            w: a * k,
            h: b * k,
        };
        let p = rect(0., 0., 1040., 600.);
        self.frame_rect = p;
        self.push(p, Hit::Card(usize::MAX));
        self.covered.push(scaled_rect(p, ui.scale() / base));
        let fg = 0xf0f2f5;
        let muted = 0x929cac;
        let sub = 0xb0bac8;
        let blue = 0x6495ed;
        ui.rect(p.x, p.y, p.w, p.h, rgba(0x101216, 0.96), 12. * k);
        box_at(ui, rect(0., 48., 192., 518.), 0x15171c, 0.);
        for r in [
            rect(0., 48., 1040., 1.),
            rect(192., 48., 1., 518.),
            rect(0., 566., 1040., 1.),
        ] {
            box_at(ui, r, 0x2c3039, 0.);
        }
        box_at(ui, rect(20., 17., 4., 14.), blue, k);
        caption(ui, rect(32., 10., 180., 28.), "A E T H E R", 16. * k, fg);
        let close = rect(954., 11., 68., 26.);
        box_at(ui, close, 0x1c1f26, 4. * k);
        label(ui, close, "Close", 13. * k, sub);
        self.push(close, Hit::Close);
        caption(ui, rect(22., 56., 145., 20.), "WORKSPACE", 11. * k, muted);
        for (i, (name, hit)) in [
            ("Modules", Hit::CategoryTab(0)),
            ("HUD Editor", Hit::EditHud),
            ("Cosmetics", Hit::TabLocker),
            ("Video Settings", Hit::Video),
        ]
        .into_iter()
        .enumerate()
        {
            if self.only.is_some() && i >= 2 {
                continue;
            }
            let y = 82. + i as f32 * 32.;
            let row = rect(14., y, 164., 28.);
            if (i == 0 && self.aether_category == 0) || self.is_hovered(hit) {
                box_at(ui, row, 0x252932, 4. * k);
            }
            caption(ui, rect(26., y, 148., 28.), name, 14. * k, sub);
            self.push(row, hit);
        }
        if let Some(files) = &self.studio {
            caption(
                ui,
                rect(216., 58., 700., 40.),
                "Studio  /  Library",
                23. * k,
                fg,
            );
            let grid = rect(216., 112., 800., 440.);
            self.list_scroll
                .set_max(files.len() as f32 * 36. * k - grid.h);
            ui.set_clip(Some((grid.x, grid.y, grid.w, grid.h)));
            if files.is_empty() {
                caption(
                    ui,
                    rect(216., 114., 700., 32.),
                    "No recordings found",
                    15. * k,
                    sub,
                );
            }
            for (i, file) in files.iter().enumerate() {
                let mut r = rect(216., 112. + i as f32 * 36., 800., 32.);
                r.y -= self.list_scroll.offset();
                if r.y + r.h >= grid.y && r.y < grid.y + grid.h {
                    caption(ui, r, file, 14. * k, sub);
                }
            }
            ui.set_clip(None);
            return None;
        }
        let cat = self.aether_category;
        let mut counts = [0; CATEGORIES.len()];
        self.visible.clear();
        for (i, info) in BUILTIN.iter().enumerate() {
            if !self.offers(info.id) || matches!(info.id, "health_indicator" | "cosmetics") {
                continue;
            }
            let group = category(info.id);
            counts[0] += 1;
            counts[group] += 1;
            if (cat == 0 || cat == group)
                && matches(info, Filter::All, &self.query, mods)
                && (self.aether_filter == 0
                    || mods.config.enabled(info.id) == (self.aether_filter == 1))
            {
                self.visible.push(i);
            }
        }
        caption(ui, rect(22., 228., 148., 20.), "CATEGORIES", 11. * k, muted);
        for (i, name) in CATEGORIES.iter().enumerate() {
            let y = 254. + i as f32 * 32.;
            let hit = Hit::CategoryTab(i);
            let row = rect(14., y, 164., 28.);
            if i == cat || self.is_hovered(hit) {
                box_at(ui, row, 0x252932, 4. * k);
            }
            if i == cat {
                box_at(ui, rect(14., y + 6., 3., 16.), blue, k);
            }
            caption(
                ui,
                rect(26., y, 115., 28.),
                name,
                14. * k,
                if i == cat { fg } else { sub },
            );
            label(
                ui,
                rect(140., y, 34., 28.),
                &counts[i].to_string(),
                12. * k,
                sub,
            );
            self.push(row, hit);
        }
        let heading = if cat == 0 { "Modules" } else { CATEGORIES[cat] };
        caption(ui, rect(216., 56., 510., 34.), heading, 23. * k, fg);
        caption(
            ui,
            rect(216., 87., 510., 20.),
            "Customize your experience",
            13. * k,
            sub,
        );
        caption(
            ui,
            rect(216., 109., 480., 20.),
            &format!("{} · {}", CATEGORIES[cat], self.visible.len()),
            13. * k,
            sub,
        );
        let search = rect(786., 64., 230., 30.);
        box_at(ui, search, 0x1c1f26, 4. * k);
        caption(
            ui,
            rect(798., 64., 188., 30.),
            if self.search_text.is_empty() {
                "Search modules..."
            } else {
                &self.search_text
            },
            14. * k,
            sub,
        );
        self.push(search, Hit::Search);
        if !self.search_text.is_empty() {
            let x = rect(985., 64., 30., 30.);
            label(ui, x, "×", 14. * k, fg);
            self.push(x, Hit::SearchClear);
        }
        let sort = self.aether_sort;
        for (r, name, hit) in [
            (
                rect(804., 106., 92., 22.),
                ["Filter: All", "Filter: Enabled", "Filter: Disabled"][self.aether_filter],
                Hit::AetherFilter,
            ),
            (
                rect(904., 106., 112., 22.),
                ["Sort: A-Z", "Sort: Z-A", "Sort: Enabled", "Sort: Disabled"][sort],
                Hit::AetherSort,
            ),
        ] {
            box_at(ui, r, 0x1c1f26, 3. * k);
            label(ui, r, name, 12. * k, sub);
            self.push(r, hit);
        }
        self.visible.sort_by_key(|&i| BUILTIN[i].name);
        if sort == 1 {
            self.visible.reverse();
        }
        if sort >= 2 {
            self.visible
                .sort_by_key(|&i| mods.config.enabled(BUILTIN[i].id) == (sort == 3));
        }
        let selected = if let Page::Mod(i) = self.page {
            Some(i)
        } else {
            None
        };
        self.columns = if selected.is_some() { 2 } else { 4 };
        let width = if selected.is_some() { 472. } else { 800. };
        let cw = (width + 12.) / self.columns as f32 - 12.;
        let grid = rect(216., 134., width, 422.);
        self.grid_view = grid.h;
        self.grid_scroll
            .set_max((self.visible.len().div_ceil(self.columns) as f32 * 120. - 12.) * k - grid.h);
        self.set_clip(ui, Some(grid));
        for n in 0..self.visible.len() {
            let i = self.visible[n];
            let info = &BUILTIN[i];
            let x = 216. + (n % self.columns) as f32 * (cw + 12.);
            let y = 134. + (n / self.columns) as f32 * 120. - self.grid_scroll.offset() / k;
            if !(26.0..556.).contains(&y) {
                continue;
            }
            let on = mods.active(info.id);
            let card = rect(x, y, cw, 108.);
            let hit = if info.settings.is_empty() {
                Hit::Toggle(i)
            } else {
                Hit::Card(i)
            };
            box_at(
                ui,
                card,
                if self.is_hovered(hit) {
                    0x252932
                } else {
                    0x1c1f26
                },
                8. * k,
            );
            let edge = if selected == Some(i) {
                rgb(blue)
            } else if on {
                rgba(blue, 0.41)
            } else {
                rgb(0x2c3039)
            };
            ui.stroke(card.x, card.y, card.w, card.h, edge, 6. * k, k);
            self.push(card, hit);
            let color = if on { blue } else { muted };
            mod_icon(
                ui,
                info.id,
                (card.x + 22. * k, card.y + 23. * k),
                10. * k,
                rgb(color),
            );
            caption(
                ui,
                rect(x + cw - 72., y + 10., 28., 23.),
                if on { "ON" } else { "OFF" },
                11. * k,
                color,
            );
            let toggle = rect(x + cw - 44., y + 14., 32., 16.);
            box_at(ui, toggle, if on { blue } else { 0x383d46 }, 8. * k);
            box_at(
                ui,
                rect(x + cw - if on { 30. } else { 42. }, y + 16., 12., 12.),
                fg,
                6. * k,
            );
            self.push(rect(x + cw - 74., y + 4., 72., 36.), Hit::Toggle(i));
            caption(
                ui,
                rect(x + 12., y + 40., cw - 24., 22.),
                info.name,
                16. * k,
                fg,
            );
            caption(
                ui,
                rect(x + 12., y + 63., cw - 36., 18.),
                mods.reason(info.id).unwrap_or(info.description),
                12. * k,
                sub,
            );
            caption(
                ui,
                rect(x + 12., y + 84., cw - 38., 16.),
                CATEGORIES[category(info.id)],
                11. * k,
                muted,
            );
            if !info.settings.is_empty() {
                glyph_icon(
                    ui,
                    Glyph::Gear,
                    (card.x + card.w - 20. * k, card.y + 90. * k),
                    7. * k,
                    rgb(sub),
                );
            }
        }
        self.set_clip(ui, None);
        caption(
            ui,
            rect(20., 566., 900., 34.),
            "Aether Client",
            12. * k,
            muted,
        );

        if let Some(i) = selected {
            let body = rect(704., 134., 312., 422.);
            box_at(ui, body, 0x15171c, 6. * k);
            self.aether_settings(ui, body, i, mods, frame, base);
            self.set_clip(ui, None);
            if let Some(picker) = self.picker {
                self.draw_picker(ui, picker, (w, h));
            }
        }
        None
    }
}
impl ModMenu {
    fn aether_settings(
        &mut self,
        ui: &mut Ui,
        p: Rect,
        i: usize,
        mods: &Mods,
        frame: &HudFrame,
        base: f32,
    ) {
        let k = p.w / 312.;
        let r = |x: f32, y: f32, w: f32, h: f32| Rect {
            x: p.x + x * k,
            y: p.y + y * k,
            w: w * k,
            h: h * k,
        };
        let info = &BUILTIN[i];
        let white = 0xf0f2f5;
        let muted = 0xb0bac8;
        let back = r(4., 4., 30., 30.);
        label(ui, back, "×", 22. * k, muted);
        self.push(back, Hit::Back);
        caption(ui, r(34., 4., 216., 28.), info.name, 16. * k, white);
        caption(
            ui,
            r(14., 30., 284., 18.),
            mods.reason(info.id).unwrap_or(info.description),
            12. * k,
            muted,
        );
        let toggle = |ui: &mut Ui, rect: Rect, on: bool| {
            box_at(ui, rect, if on { 0x6495ed } else { 0x383d46 }, 8. * k);
            box_at(
                ui,
                Rect {
                    x: rect.x + if on { 18. * k } else { 2. * k },
                    y: rect.y + 2. * k,
                    w: 12. * k,
                    h: 12. * k,
                },
                white,
                6. * k,
            );
        };
        toggle(ui, r(266., 12., 32., 16.), mods.active(info.id));
        self.push(r(258., 5., 50., 28.), Hit::Toggle(i));
        for (x, text, hit) in [
            (14., "Reset defaults", Hit::ResetMod(i)),
            (122., "Edit position", Hit::EditHud),
            (122., "Draw your own", Hit::CrosshairTab(true)),
        ] {
            if hit == Hit::EditHud && (!info.movable_hud() || info.id == CUSTOM_CROSSHAIR) {
                continue;
            }
            if hit == Hit::CrosshairTab(true) && info.id != CUSTOM_CROSSHAIR {
                continue;
            }
            let b = r(x, 52., 96., 22.);
            box_at(ui, b, 0x252932, 3. * k);
            label(ui, b, text, 11. * k, muted);
            self.push(b, hit);
        }
        let mut top = 84.;
        if info.movable_hud() {
            let well = r(14., 84., 284., 62.);
            box_at(ui, well, 0x101216, 4. * k);
            self.set_clip(ui, Some(well));
            if let Some(spot) = preview(ui, well, info, mods, frame, rgb(muted), base) {
                self.dolls.push(spot);
                ui.split_for_models();
            }
            self.set_clip(ui, None);
            top += 70.;
        }
        let list = r(10., top, 292., 412. - top);
        let items = Self::mod_items(info);
        let rows = items
            .iter()
            .filter(|item| !matches!(item, Item::Section(_)))
            .count();
        let content = rows as f32 * 48. * k;
        self.list_scroll.set_max(content - list.h);
        self.set_clip(ui, Some(list));
        let mut y = top - self.list_scroll.offset() / k;
        for item in items {
            if matches!(item, Item::Section(_)) {
                continue;
            }
            let ry = y;
            y += 48.;
            if y < top || ry >= 412. {
                continue;
            }
            let row = r(12., ry, 288., 42.);
            box_at(ui, row, 0x1c1f26, 4. * k);
            let control = r(180., ry + 8., 114., 26.);
            let range = |menu: &mut Self, ui: &mut Ui, target: SliderTarget, text: &str| {
                let t = menu.slider_value(target, mods).clamp(0., 1.);
                let track = r(180., ry + 20., 80., 4.);
                box_at(ui, track, 0x383d46, 2. * k);
                box_at(ui, r(180., ry + 20., 80. * t, 4.), 0x6495ed, 2. * k);
                box_at(ui, r(175. + 80. * t, ry + 17., 10., 10.), white, 5. * k);
                label(ui, r(262., ry + 6., 35., 30.), text, 11. * k, muted);
                menu.push(r(180., ry + 7., 80., 28.), Hit::Slider(target));
            };
            match item {
                Item::Setting(slot) => {
                    let def = &info.settings[slot];
                    caption(ui, r(22., ry + 5., 150., 17.), def.label, 13. * k, white);
                    caption(ui, r(22., ry + 22., 150., 14.), def.help, 11. * k, 0x929cac);
                    match def.kind {
                        SettingKind::Toggle { .. } => {
                            toggle(
                                ui,
                                r(260., ry + 13., 32., 16.),
                                mods.config.flag(info.id, def.key),
                            );
                            self.push(control, Hit::Setting(i, slot, 1));
                        }
                        SettingKind::Range { .. } => range(
                            self,
                            ui,
                            SliderTarget::Range(i, slot),
                            &setting_text(info, slot, mods),
                        ),
                        SettingKind::Choice { .. } => {
                            box_at(ui, control, 0x252932, 4. * k);
                            label(ui, control, &setting_text(info, slot, mods), 12. * k, white);
                            self.push(control, Hit::Setting(i, slot, 1));
                        }
                        SettingKind::Key { .. } => self.key_chip(ui, control, i, slot, mods),
                        SettingKind::Color { .. } => self.swatch(
                            ui,
                            r(247., ry + 10., 44., 22.),
                            ColorTarget::Mod(i, slot),
                            mods.config.color(info.id, def.key),
                        ),
                    }
                }
                Item::Scale => {
                    caption(ui, r(22., ry, 142., 42.), "Scale", 13. * k, white);
                    let scale = mods.config.placement(info.id).map_or(1., |p| p.scale);
                    range(
                        self,
                        ui,
                        SliderTarget::Scale(i),
                        &format!("{:.0}%", 100. * scale),
                    );
                }
                Item::NickText => self.nick_row(ui, row, mods),
                Item::Section(_) => {}
            }
        }
        self.set_clip(ui, None);
        self.scrollbar(ui, r(302., top, 3., 412. - top), self.list_scroll, content);
    }
}
