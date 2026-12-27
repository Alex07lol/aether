use super::*;
use crate::aether_art::{label, sprite};

pub(super) fn account_bounds((w, h): (f32, f32)) -> [Rect; 3] {
    let k = (w / 860.).min(h / 484.);
    let x = w - 222. * k;
    [
        Rect {
            x,
            y: 45. * k,
            w: 176. * k,
            h: 88. * k,
        },
        Rect {
            x: x + 8. * k,
            y: 64. * k,
            w: 160. * k,
            h: 22. * k,
        },
        Rect {
            x: x + 8. * k,
            y: 90. * k,
            w: 160. * k,
            h: 20. * k,
        },
    ]
}

impl Menu {
    pub(super) fn use_offline(&mut self) -> Option<MenuEvent> {
        let name = self.offline.as_ref()?;
        if name.is_empty() {
            return None;
        }
        self.offline.take().map(MenuEvent::Offline)
    }

    pub(super) fn aether_items(&self, (w, h): (f32, f32)) -> Vec<Item> {
        let k = (w / 860.).min(h / 484.);
        let top = (h - 484. * k) * 0.5;
        let cx = w * 0.5;
        let b = |x, y, width, height, text: &'static str, id| Item {
            rect: Rect {
                x,
                y,
                w: width * k,
                h: height * k,
            },
            label: Cow::Borrowed(text),
            enabled: true,
            id,
        };
        let width = (self.username.len() as f32 * 7. + 38.).max(94.);
        vec![
            b(
                cx - 108. * k,
                top + 244. * k,
                216.,
                30.,
                "Singleplayer",
                Action::Singleplayer,
            ),
            b(
                cx - 108. * k,
                top + 281. * k,
                216.,
                30.,
                "Multiplayer",
                Action::Multiplayer,
            ),
            b(cx - 54. * k, top + 434. * k, 30., 30., "Mods", Action::Mods),
            b(
                cx - 15. * k,
                top + 434. * k,
                30.,
                30.,
                "Resource Packs",
                Action::ResourcePacks,
            ),
            b(
                cx + 24. * k,
                top + 434. * k,
                30.,
                30.,
                "Options",
                Action::Options,
            ),
            b(13. * k, 13. * k, 26., 26., "Cosmetics", Action::Locker),
            b(w - 39. * k, 13. * k, 26., 26., "Quit Game", Action::Quit),
            b(
                w - (46. + width) * k,
                13. * k,
                width,
                26.,
                "Account",
                Action::Accounts,
            ),
        ]
    }

    pub(super) fn draw_aether_title(&self, ui: &mut Ui) {
        let (w, h) = ui.size();
        let k = (w / 860.).min(h / 484.);
        let top = (h - 484. * k) * 0.5;
        let r = |x, y, a, b| Rect {
            x,
            y,
            w: a * k,
            h: b * k,
        };
        ui.rect(0., 0., w, h, rgb(0x081931), 0.);
        if let Some((aspect, _)) = self.wallpaper {
            ui.image(0., 0., w, h, aspect, rgb(WHITE));
        }
        sprite(
            ui,
            r(w / 2. - 44. * k, top + 100. * k, 88., 251. / 3.),
            [744, 260, 264, 251],
            false,
        );
        sprite(
            ui,
            r(w / 2. - 100. * k, top + 193. * k, 200., 26.),
            [580, 128, 400, 52],
            false,
        );
        sprite(
            ui,
            r(6. * k, h - 20. * k, 117., 16.),
            [580, 184, 234, 32],
            false,
        );
        sprite(
            ui,
            r(w - 176. * k, h - 20. * k, 170., 16.),
            [580, 220, 340, 32],
            false,
        );
        for item in self.aether_items((w, h)) {
            let src = match item.id {
                Action::Singleplayer => [0, 0, 432, 60],
                Action::Multiplayer => [436, 0, 432, 60],
                Action::Mods => [0, 128, 60, 60],
                Action::ResourcePacks => [64, 128, 60, 60],
                Action::Options => [128, 128, 60, 60],
                Action::Locker => [192, 128, 52, 52],
                Action::Quit => [256, 128, 52, 52],
                Action::Accounts => [384, 128, 188, 52],
                _ => continue,
            };
            sprite(ui, item.rect, src, item.rect.contains(self.cursor));
            if item.id == Action::Accounts {
                label(ui, item.rect, &self.username, 9.8 * k, 0xf3f8ff);
            }
        }
        if let Some(name) = &self.offline {
            let [panel, input, apply] = account_bounds((w, h));
            for (a, color) in [(panel, 0x0c1e34), (input, 0x030d1c), (apply, 0x143d63)] {
                ui.rect(a.x, a.y, a.w, a.h, rgb(color), 5. * k);
            }
            label(
                ui,
                r(panel.x, 46. * k, 176., 17.),
                "Offline account",
                9. * k,
                0x83caff,
            );
            label(ui, input, &format!("{name}|"), 10. * k, WHITE);
            label(ui, apply, "Use offline", 10. * k, WHITE);
            label(
                ui,
                r(panel.x, 111. * k, 176., 20.),
                "Microsoft sign-in via launcher",
                8. * k,
                0xa4b7cc,
            );
        }
    }
}
