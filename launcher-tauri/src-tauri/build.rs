fn main() {
    println!("cargo:rerun-if-env-changed=AETHER_RUST_SHA256");
    tauri_build::build()
}
