# Aether

A Minecraft 1.8.9 client with a Fabric mod, a Java launcher and a Tauri launcher.

This repository holds the source for the client and both launchers. The documentation in
`docs/` explains the architecture, the module system and the open work.

## Layout

| Path | What it is |
| --- | --- |
| `aether-fabric/` | The client mod for Fabric (Ornithe 1.8.9). Java, Gradle, one jar. |
| `launcher/` | The small Java launcher: finds a Java runtime, starts the game, keeps servers. |
| `launcher-tauri/` | The same launcher as a desktop app: HTML, CSS and JS front end, Rust back end. |
| `docs/` | Design notes, audits and the plan. Start with `docs/ARCHITECTURE.md`. |
| `THIRD_PARTY_NOTICES.md` | The licences of the code this project builds on. |

## Build the client

You need a JDK. The build asks for JDK 25 and targets Java 8 bytecode.

```
cd aether-fabric
./gradlew build
```

The jar lands in `aether-fabric/build/libs/`. A development client starts with:

```
cd aether-fabric
./gradlew runClient
```

## Build the Java launcher

```
cd launcher
javac -d out src/dev/aether/launcher/*.java
```

## Build the Tauri launcher

You need Node and Rust.

```
cd launcher-tauri
npm install
npm run tauri build
```

Launchers must not be used on servers that ban client mods. Read `docs/FAIR_PLAY.md`.

## Dependencies you must supply

The client links against two projects that are not in this repository:

- **OneConfig**, the settings and UI library. Aether needs the Polyfrost fork with the
  Ornithe 1.8.9 build.
- **Astatine**, the optional Vulkan renderer. It is opt-in and does not work with the
  OneConfig UI yet.

Both are separate projects with their own licences. See `THIRD_PARTY_NOTICES.md`.

## State of the project

`docs/progress.md` lists what works and what does not. The module core, the in-game
control centre, the HUD and its editor, themes, settings and keybinds work. The main
menu, cosmetics, performance work and the launchers are in progress.
