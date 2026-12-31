use super::*;
use crate::aether_art::{label, sprite};
use crate::cosmetics::CapeChoice as Cape;

pub(super) const CATEGORIES: [&str; 9] = [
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
    let t = fit(ui, text, size, Weight::SemiBold, r.w);
    let y = r.y + r.h / 2. - ui.cap_middle(0., size, Weight::SemiBold);
    ui.text(r.x, y, &t, size, Weight::SemiBold, rgb(color));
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
        let blue = 0x56d5ff;
        ui.rect(p.x, p.y, p.w, p.h, rgba(0x101c2b, 0.94), 18. * k);
        ui.stroke(p.x, p.y, p.w, p.h, rgba(0xbad6ee, 0.28), 18. * k, k);
        let side = rect(16., 84., 184., 472.);
        ui.rect(
            side.x,
            side.y,
            side.w,
            side.h,
            rgba(0xcddfff, 0.06),
            12. * k,
        );
        let line = rect(0., 64., 1040., 1.);
        ui.rect(line.x, line.y, line.w, line.h, rgba(0xffffff, 0.15), 0.);
        sprite(ui, rect(85., 10., 46., 44.), [744, 260, 264, 251], false);
        for (i, (name, hit)) in [
            ("Mods", Hit::CategoryTab(0)),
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
            let row = rect(216. + i as f32 * 144., 15., 136., 34.);
            ui.rect(
                row.x,
                row.y,
                row.w,
                row.h,
                rgba(
                    0xcddfff,
                    if i == 0 || self.is_hovered(hit) {
                        0.16
                    } else {
                        0.04
                    },
                ),
                7. * k,
            );
            label(ui, row, name, 15. * k, if i == 0 { fg } else { sub });
            self.push(row, hit);
        }
        let close = rect(980., 14., 36., 36.);
        label(ui, close, "\u{d7}", 26. * k, fg);
        self.push(close, Hit::Close);
        if let Some(files) = &self.studio {
            caption(
                ui,
                rect(216., 71., 700., 40.),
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
        let favorites = CATEGORIES.len();
        let mut counts = [0; CATEGORIES.len() + 1];
        self.visible.clear();
        for (i, info) in BUILTIN.iter().enumerate() {
            if !self.offers(info.id) || matches!(info.id, "health_indicator" | "cosmetics") {
                continue;
            }
            let group = category(info.id);
            counts[0] += 1;
            counts[group] += 1;
            let favorite = mods.config.favorite(info.id);
            counts[favorites] += usize::from(favorite);
            if (cat == 0 || cat == group || (cat == favorites && favorite))
                && matches(info, Filter::All, &self.query, mods)
                && (self.aether_filter == 0
                    || mods.config.enabled(info.id) == (self.aether_filter == 1))
            {
                self.visible.push(i);
            }
        }
        for (pos, i) in [0, favorites].into_iter().chain(1..favorites).enumerate() {
            let name = CATEGORIES.get(i).copied().unwrap_or("Favorites");
            let y = 94. + pos as f32 * 44.;
            let hit = Hit::CategoryTab(i);
            let row = rect(24., y, 168., 36.);
            if i == cat || self.is_hovered(hit) {
                ui.rect(row.x, row.y, row.w, row.h, rgba(0xffffff, 0.1), 8. * k);
            }
            if i == cat {
                box_at(ui, rect(24., y + 8., 4., 20.), blue, k);
            }
            caption(
                ui,
                rect(38., y, 115., 36.),
                name,
                14. * k,
                if i == cat { fg } else { sub },
            );
            label(
                ui,
                rect(152., y, 34., 36.),
                &counts[i].to_string(),
                12. * k,
                sub,
            );
            self.push(row, hit);
        }
        let search = rect(216., 84., 548., 38.);
        ui.rect(
            search.x,
            search.y,
            search.w,
            search.h,
            rgba(0x000510, 0.48),
            8. * k,
        );
        caption(
            ui,
            rect(232., 84., 492., 38.),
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
            let x = rect(726., 84., 38., 38.);
            label(ui, x, "×", 14. * k, fg);
            self.push(x, Hit::SearchClear);
        }
        let sort = self.aether_sort;
        for (r, name, hit) in [
            (
                rect(776., 84., 114., 38.),
                ["Filter: All", "Filter: Enabled", "Filter: Disabled"][self.aether_filter],
                Hit::AetherFilter,
            ),
            (
                rect(902., 84., 114., 38.),
                [
                    "Sort: A-Z",
                    "Sort: Z-A",
                    "Sort: Enabled",
                    "Sort: Disabled",
                    "Sort: Featured",
                ][sort],
                Hit::AetherSort,
            ),
        ] {
            ui.rect(r.x, r.y, r.w, r.h, rgba(0xffffff, 0.08), 8. * k);
            label(ui, r, name, 12. * k, sub);
            self.push(r, hit);
        }
        self.visible.sort_by_key(|&i| BUILTIN[i].name);
        if sort == 1 {
            self.visible.reverse();
        }
        if sort == 4 {
            let featured = [
                "keystrokes",
                "cps",
                "fps",
                "armor_status",
                "potion_status",
                "coordinates",
                "toggle_sprint",
                "freelook",
            ];
            self.visible.sort_by_key(|&i| {
                featured
                    .iter()
                    .position(|&id| id == BUILTIN[i].id)
                    .unwrap_or(featured.len())
            });
        } else if sort >= 2 {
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
            .set_max((self.visible.len().div_ceil(self.columns) as f32 * 217. - 12.) * k - grid.h);
        self.set_clip(ui, Some(grid));
        for n in 0..self.visible.len() {
            let i = self.visible[n];
            let info = &BUILTIN[i];
            let x = 216. + (n % self.columns) as f32 * (cw + 12.);
            let y = 134. + (n / self.columns) as f32 * 217. - self.grid_scroll.offset() / k;
            if !(-71.0..556.).contains(&y) {
                continue;
            }
            let on = mods.active(info.id);
            let card = rect(x, y, cw, 205.);
            let hot = matches!(self.hovered,Some(Hit::Card(j)|Hit::Gear(j)|Hit::Favorite(j)|Hit::Toggle(j)) if j==i);
            ui.rect(
                card.x,
                card.y,
                card.w,
                card.h,
                rgba(0xe3efff, if hot { 0.12 } else { 0.035 }),
                13. * k,
            );
            ui.stroke(
                card.x,
                card.y,
                card.w,
                card.h,
                if selected == Some(i) {
                    rgb(blue)
                } else {
                    rgba(0xffffff, 0.14)
                },
                13. * k,
                k,
            );
            let settings = !info.settings.is_empty();
            self.push(
                card,
                if settings {
                    Hit::Card(i)
                } else {
                    Hit::Toggle(i)
                },
            );
            caption(
                ui,
                rect(x + 14., y + 8., cw - 54., 32.),
                info.name,
                15. * k,
                fg,
            );
            mod_icon(
                ui,
                info.id,
                (card.x + card.w / 2., card.y + 96. * k),
                33. * k,
                rgb(fg),
            );
            let heart = rect(x + cw - 40., y + 5., 36., 36.);
            let favorite = mods.config.favorite(info.id);
            heart_icon(
                ui,
                (heart.x + 18. * k, heart.y + 18. * k),
                9. * k,
                rgb(if favorite { 0xff7496 } else { fg }),
                favorite,
            );
            let state = rect(
                x + 13.,
                y + 159.,
                cw - if settings { 63. } else { 26. },
                33.,
            );
            ui.rect(
                state.x,
                state.y,
                state.w,
                state.h,
                if on {
                    rgba(0x38c4ff, 0.23)
                } else {
                    rgba(0x030911, 0.52)
                },
                7. * k,
            );
            label(
                ui,
                state,
                if mods.reason(info.id).is_some() {
                    "LOCKED"
                } else if on {
                    "ENABLED"
                } else {
                    "DISABLED"
                },
                12. * k,
                if on { blue } else { sub },
            );
            self.push(state, Hit::Toggle(i));
            self.push(heart, Hit::Favorite(i));
            if settings {
                glyph_icon(
                    ui,
                    Glyph::Gear,
                    (card.x + card.w - 26. * k, card.y + 175. * k),
                    10. * k,
                    rgb(fg),
                );
                self.push(rect(x + cw - 46., y + 155., 40., 40.), Hit::Gear(i));
            }
        }
        self.set_clip(ui, None);
        let max = self.grid_scroll.max();
        if max > 0. {
            let thumb = grid.h * grid.h / (grid.h + max);
            ui.rect(
                grid.x + grid.w + 7. * k,
                grid.y + (grid.h - thumb) * self.grid_scroll.offset() / max,
                4. * k,
                thumb,
                rgb(blue),
                2. * k,
            );
        }
        let help = match self.hovered {
            Some(Hit::Card(i) | Hit::Gear(i) | Hit::Favorite(i) | Hit::Toggle(i))
                if i < BUILTIN.len() =>
            {
                mods.reason(BUILTIN[i].id).unwrap_or(BUILTIN[i].description)
            }
            _ if self.visible.is_empty() => "No matching mods",
            _ => "Select a mod to configure it or use the heart to save it to Favorites.",
        };
        caption(ui, rect(216., 566., 800., 34.), help, 13. * k, muted);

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
