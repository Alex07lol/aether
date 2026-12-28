use crate::{ModConfig, SOUND_TWEAKS, SettingValue};

const OWN_STEP_RANGE_SQUARED: f64 = 1.5 * 1.5;
const CEILING: f32 = 4.0;

#[derive(Debug, Clone, Copy, PartialEq)]
pub struct SoundTweaks {
    pub own_steps: f32,
    pub other_steps: f32,
    pub explosions: f32,
    pub containers: f32,
    pub portals: f32,
    pub ui: f32,
    pub notes: f32,
    pub bow: f32,
    pub fire: f32,
    pub liquids: f32,
    pub anvils: f32,
    pub pickups: f32,
    pub xp: f32,
    pub fireworks: f32,
    pub minecarts: f32,
    pub allow_louder: bool,
}

impl Default for SoundTweaks {
    fn default() -> Self {
        Self {
            own_steps: 1.0,
            other_steps: 1.0,
            explosions: 1.0,
            containers: 1.0,
            portals: 1.0,
            ui: 1.0,
            notes: 1.0,
            bow: 1.0,
            fire: 1.0,
            liquids: 1.0,
            anvils: 1.0,
            pickups: 1.0,
            xp: 1.0,
            fireworks: 1.0,
            minecarts: 1.0,
            allow_louder: false,
        }
    }
}

pub fn resolve(config: &ModConfig, active: bool) -> Option<SoundTweaks> {
    if !active {
        return None;
    }
    let percent = |key: &str| {
        let value = match config.value(SOUND_TWEAKS, key) {
            Some(SettingValue::Number(value)) if value.is_finite() => value,
            _ => 100.0,
        };
        value.clamp(0.0, 200.0) / 100.0
    };
    Some(SoundTweaks {
        own_steps: percent("ownSteps"),
        other_steps: percent("otherSteps"),
        explosions: percent("explosions"),
        containers: percent("containers"),
        portals: percent("portals"),
        ui: percent("ui"),
        notes: percent("notes"),
        bow: percent("bow"),
        fire: percent("fire"),
        liquids: percent("liquids"),
        anvils: percent("anvils"),
        pickups: percent("pickups"),
        xp: percent("xp"),
        fireworks: percent("fireworks"),
        minecarts: percent("minecarts"),
        allow_louder: config.flag(SOUND_TWEAKS, "allowLouder"),
    })
}

impl SoundTweaks {
    pub fn adjust(&self, name: &str, at: Option<[f64; 3]>, own: [f64; 3], vanilla: f32) -> f32 {
        let path = name.to_ascii_lowercase().replace('/', ".");
        let factor = if path.contains("explode")
            || path.contains("explosion")
            || path.contains("tnt")
            || path == "random.fuse"
        {
            self.explosions
        } else if path.contains("step") {
            if own_step(at, own) {
                self.own_steps
            } else {
                self.other_steps
            }
        } else if path.starts_with("portal.") {
            self.portals
        } else if path.starts_with("gui.") || path == "random.click" {
            self.ui
        } else if path.starts_with("note.") || path.starts_with("block.note_block.") {
            self.notes
        } else if path.starts_with("random.bow") {
            self.bow
        } else if path.starts_with("fireworks.") {
            self.fireworks
        } else if path.starts_with("fire.") || path == "random.fizz" {
            self.fire
        } else if path.starts_with("liquid.") || path == "random.splash" || path == "random.swim" {
            self.liquids
        } else if path.starts_with("random.anvil") {
            self.anvils
        } else if path.starts_with("random.chest")
            || path.starts_with("random.door")
            || path.starts_with("random.trapdoor")
            || path.starts_with("random.enderchest")
        {
            self.containers
        } else if path.starts_with("random.orb") || path == "random.levelup" {
            self.xp
        } else if path == "random.pop" || path.contains("item.pickup") {
            self.pickups
        } else if path.starts_with("minecart.") {
            self.minecarts
        } else {
            return vanilla;
        };
        if (factor - 1.0).abs() < f32::EPSILON {
            return vanilla;
        }
        let ceiling = if self.allow_louder { CEILING } else { 1.0 };
        (vanilla * factor).clamp(0.0, ceiling)
    }
}

fn own_step(at: Option<[f64; 3]>, own: [f64; 3]) -> bool {
    let Some(at) = at else {
        return true;
    };
    let dx = at[0] - own[0];
    let dy = at[1] - own[1];
    let dz = at[2] - own[2];
    dx * dx + dy * dy + dz * dz <= OWN_STEP_RANGE_SQUARED
}

#[cfg(test)]
mod tests {
    use super::*;

    fn configured(pairs: &[(&str, SettingValue)]) -> ModConfig {
        let mut config = ModConfig::default();
        for (key, value) in pairs {
            assert!(config.set_value(SOUND_TWEAKS, key, *value), "{key}");
        }
        config
    }

    #[test]
    fn only_runs_while_the_module_is_active_and_defaults_to_vanilla() {
        let config = configured(&[("explosions", SettingValue::Number(50.0))]);
        assert_eq!(resolve(&config, false), None);
        let tweaks = resolve(&config, true).unwrap();
        assert_eq!(tweaks.adjust("random.explode", None, [0.0; 3], 1.0), 0.5);
        assert_eq!(tweaks.adjust("random.explode", None, [0.0; 3], 0.3), 0.15);
        assert_eq!(tweaks.adjust("mob.zombie.say", None, [0.0; 3], 0.8), 0.8);
    }

    #[test]
    fn steps_split_into_own_and_other_by_distance() {
        let tweaks = SoundTweaks {
            own_steps: 0.5,
            other_steps: 2.0,
            ..SoundTweaks::default()
        };
        let own = [0.0, 0.0, 0.0];
        assert_eq!(
            tweaks.adjust("step.grass", Some([1.0, 0.0, 0.0]), own, 1.0),
            0.5
        );
        assert_eq!(tweaks.adjust("step.grass", None, own, 1.0), 0.5);
        assert_eq!(
            tweaks.adjust("step.grass", Some([5.0, 0.0, 0.0]), own, 1.0),
            1.0
        );
    }

    #[test]
    fn louder_sounds_are_capped_unless_allowed() {
        let capped = SoundTweaks {
            explosions: 2.0,
            ..SoundTweaks::default()
        };
        assert_eq!(capped.adjust("random.explode", None, [0.0; 3], 0.8), 1.0);
        let free = SoundTweaks {
            allow_louder: true,
            ..capped
        };
        assert_eq!(free.adjust("random.explode", None, [0.0; 3], 0.8), 1.6);
        assert_eq!(free.adjust("random.explode", None, [0.0; 3], 3.0), 4.0);
    }

    #[test]
    fn each_group_matches_its_vanilla_sound_names() {
        let tweaks = SoundTweaks {
            ui: 0.0,
            notes: 0.0,
            bow: 0.0,
            fire: 0.0,
            liquids: 0.0,
            anvils: 0.0,
            containers: 0.0,
            pickups: 0.0,
            xp: 0.0,
            fireworks: 0.0,
            portals: 0.0,
            minecarts: 0.0,
            ..SoundTweaks::default()
        };
        for name in [
            "gui.button.press",
            "random.click",
            "note.harp",
            "block.note_block.pling",
            "random.bow",
            "random.bowhit",
            "fire.fire",
            "random.fizz",
            "liquid.water",
            "random.splash",
            "random.swim",
            "random.anvil_use",
            "random.chestopen",
            "random.door_open",
            "random.enderchestopen",
            "random.pop",
            "random.orb",
            "random.levelup",
            "fireworks.blast",
            "portal.travel",
            "minecart.base",
        ] {
            assert_eq!(tweaks.adjust(name, None, [0.0; 3], 1.0), 0.0, "{name}");
        }
        assert_eq!(tweaks.adjust("random.explode", None, [0.0; 3], 1.0), 1.0);
    }
}
