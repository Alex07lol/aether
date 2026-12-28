use crate::{DYNAMIC_LIGHTS, ModConfig};

pub const MAX_DYNAMIC_LIGHTS: usize = 4;

/// Dynamic light mode: 0 off, 1 fast, 2 fancy. Fancy adds burning entities.
pub fn mode(config: &ModConfig, active: bool) -> u8 {
    if !active {
        return 0;
    }
    config.choice(DYNAMIC_LIGHTS, "mode").clamp(0, 2) as u8
}

/// Light level a held or dropped 1.8.9 item emits, from its vanilla block.
pub fn item_emission(item: u16) -> u8 {
    match item {
        50 => 14,  // torch
        76 => 7,   // redstone torch
        89 => 15,  // glowstone
        91 => 15,  // jack o'lantern
        138 => 15, // beacon
        169 => 15, // sea lantern
        327 => 15, // lava bucket
        348 => 15, // glowstone dust
        _ => 0,
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::SettingValue;

    #[test]
    fn mode_is_off_while_inactive_and_reads_the_choice() {
        let mut config = ModConfig::default();
        assert_eq!(mode(&config, false), 0);
        assert_eq!(mode(&config, true), 1);
        config.set_value(DYNAMIC_LIGHTS, "mode", SettingValue::Choice(2));
        assert_eq!(mode(&config, true), 2);
        config.set_value(DYNAMIC_LIGHTS, "mode", SettingValue::Choice(0));
        assert_eq!(mode(&config, true), 0);
    }

    #[test]
    fn light_items_emit_their_block_light_and_other_items_none() {
        assert_eq!(item_emission(50), 14);
        assert_eq!(item_emission(89), 15);
        assert_eq!(item_emission(348), 15);
        assert_eq!(item_emission(327), 15);
        assert_eq!(item_emission(1), 0);
        assert_eq!(item_emission(276), 0);
    }
}
