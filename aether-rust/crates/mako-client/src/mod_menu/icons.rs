// Use the same module-name rules as AetherModsScreen.icon.
pub(super) fn of(id: &str) -> Option<&'static [u8]> {
    let name = mako_mods::find(id)?.name.to_ascii_lowercase();
    macro_rules! pick {
        ($file:literal) => {
            include_bytes!(concat!("../../assets/aether/mod-", $file, ".png"))
        };
    }
    Some(if name.contains("fps") || name.contains("speed") {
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
