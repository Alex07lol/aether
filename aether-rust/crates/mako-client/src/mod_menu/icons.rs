// Use the same module-name rules as AetherModsScreen.icon.
pub(super) fn of(id: &str) -> Option<&'static [u8]> {
    let name = mako_mods::find(id)?.name.to_ascii_lowercase();
    macro_rules! pick {
        ($file:literal) => {
            include_bytes!(concat!("../../assets/aether/mod-", $file, ".png"))
        };
    }
    Some(if name.contains("keystrokes") {
        pick!("keystrokes")
    } else if name.contains("cps") {
        pick!("cps")
    } else if name.contains("armor") {
        pick!("armor")
    } else if name.contains("potion") {
        pick!("potion")
    } else if name.contains("coordinates") {
        pick!("coordinates")
    } else if name.contains("sprint") {
        pick!("sprint")
    } else if name.contains("freelook") {
        pick!("freelook")
    } else if name.contains("fps") || name.contains("speed") {
        pick!("fps")
    } else if name.contains("crosshair") || name.contains("hit") {
        pick!("hit")
    } else if name.contains("clock") || name.contains("time") {
        pick!("clock")
    } else if name.contains("sky") || name.contains("bright") || name.contains("day") {
        pick!("sky")
    } else if name.contains("fire") {
        pick!("fire")
    } else if name.contains("zoom") {
        pick!("zoom")
    } else if name.contains("sound") {
        pick!("sound")
    } else if name.contains("block") || name.contains("item") || name.contains("chunk") {
        pick!("block")
    } else {
        pick!("default")
    })
}
