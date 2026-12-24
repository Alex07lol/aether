# Third-Party Attribution

This document records all external reference repositories consulted during the Aether HUD editor, module, rendering, and testing integration.

## 1. Cloud Client
- **Repository**: https://github.com/cloudclientdev/cloudclient.git
- **Branch / Commit**: `develop` @ `4e2752fdcb45f6f45468aee1eb247c1da41bcd8b`
- **License**: GNU Lesser General Public License v3.0 (`LESSER.LICENSE`) / GNU General Public License v3.0 (`LICENSE`)
- **Copyright**: Copyright (c) 2022 DupliCAT
- **Consulted Files**:
  - `1.8.9/cloudclient/src/main/java/dev/cloudmc/gui/hudeditor/HudEditor.java`
  - `1.8.9/cloudclient/src/main/java/dev/cloudmc/gui/hudeditor/SnapPosition.java`
  - `1.8.9/cloudclient/src/main/java/dev/cloudmc/gui/hudeditor/impl/HudMod.java`
- **Use in Aether**: Consulted for HUD editor canvas layout, `Open Mods` central button, magnetic snapping guides, mouse-wheel scaling (`0.5x–2.0x`), and tooltip scrolling UX. No Cloud Client source files were copied verbatim; equivalent behaviour is implemented independently in Aether's Java 8 / Fabric codebase.

## 2. Luka Client
- **Repository**: https://github.com/lukalul/luka-client.git
- **Branch / Commit**: `main` @ `25a80f0bd048faaad6ecdabcfeec53f94404f93d`
- **License**: GNU General Public License v3.0 (`LICENSE`)
- **Consulted Files**:
  - `cbui-ornithe/src/main/java/dev/cbui/hud/LayoutMath.java`
  - `cbui-ornithe/src/main/java/dev/cbui/hud/GlobalStyle.java`
  - `cbui-ornithe/src/main/java/dev/cbui/hud/HudCache.java`
  - `cbui-ornithe/src/main/java/dev/cbui/hud/Sample.java`
  - `cbui-ornithe/src/main/java/dev/cbui/hud/module/MouseMovementModule.java`
  - `cbui-ornithe/src/main/java/dev/cbui/hud/module/AlertsModule.java`
  - `cbui-ornithe/src/main/java/dev/cbui/hud/module/TeamHudModule.java`
- **Use in Aether**: Consulted for independent-axis edge/center/flush snapping math, global HUD style inheritance design, deterministic editor sample previews, and module feature designs. Implemented independently against Aether's own module and rendering systems.

## 3. Mako Client
- **Repository**: https://github.com/makoclient/makoclient.git
- **Branch / Commit**: `main` @ `313a5392524007bb99c7245ddef10945cfdd6e6d`
- **License**: GNU General Public License v3.0 (`LICENSE`)
- **Consulted Files**:
  - `crates/mako-client-base/src/hud_mods.rs`
  - `crates/mako-difftest/`
- **Use in Aether**: Consulted for allocation-free HUD formatting caches (e.g. cached clock H:M:S), theme token organization, server restriction policy design, and differential/visual regression testing concepts. Implemented independently in Java.
