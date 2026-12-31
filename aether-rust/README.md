# Aether Rust

This client is derived from [MakoClient](https://github.com/makoclient/makoclient). See [Aether build and usage notes](AETHER.md) for this fork.

## What is in this repository

| Path | What |
| --- | --- |
| `crates/mako-client` | The game client |
| `crates/mako-protocol`, `mako-physics`, `mako-world`, `mako-render`, ... | Protocol 47, vanilla physics, world, renderer and the other engine parts |
| `crates/mako-integrated-server` | The singleplayer world inside the client |
| `crates/mako-difftest` | Differential tests against the real 1.8.9 client |
| `tools/` | Oracle mods that record the real game, the Grim test harness, packaging scripts |
| `web/` | The website |
| `docs/` | Architecture, decisions and the vanilla checklist |

## Build from source

Run `cargo build --locked --release -p mako-client --features dev` from this directory. The [Aether Launcher](https://github.com/Alex07lol/aether-launcher) has its own repository and release process.

## Contributing

Bug reports, ideas and pull requests are welcome. Read [CONTRIBUTING.md](CONTRIBUTING.md) first. Using AI tools is fine, as long as you say so in the pull request, review what they wrote and run the checks yourself.

## Contributors

Everyone who helped is in the [contributors list](https://github.com/makoclient/makoclient/graphs/contributors). Mako is built by one developer with a lot of help from AI coding tools. Every movement and combat change is checked against the real 1.8.9 client with automated tests before it lands.

## License

[GPL-3.0](LICENSE). Third-party notices: [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).

Mako Client is not an official Minecraft product and is not approved by or associated with Mojang or Microsoft.
