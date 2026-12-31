fn release_version() -> &'static str {
    println!("cargo:rerun-if-changed=../../RELEASE_VERSION");
    include_str!("../../RELEASE_VERSION").trim()
}

fn main() {
    println!("cargo:rustc-env=MAKO_RELEASE_VERSION={}", release_version());
    println!("cargo:rerun-if-changed=build.rs");
}
