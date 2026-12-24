package dev.aether.fabric.ui;

import dev.aether.fabric.config.FabricModuleConfig;
import dev.aether.fabric.graphics.AtlasAnisotropy;
import dev.aether.fabric.graphics.EdgeSmoothingRenderer;
import dev.aether.module.AbstractModule;
import dev.aether.module.setting.Setting;
import dev.aether.module.impl.graphics.SkyCustomizationModule;
import dev.aether.module.impl.graphics.ParticleDetailsModule;
import dev.aether.module.impl.graphics.TextureAnimationsModule;
import dev.aether.module.impl.graphics.TextureQualityModule;
import dev.aether.module.impl.graphics.EdgeSmoothingModule;
import dev.aether.module.impl.graphics.ClearWaterModule;
import dev.aether.module.impl.graphics.ClearGlassModule;
import dev.aether.module.impl.performance.ChunkBudgetModule;
import dev.aether.module.impl.performance.EntityCullingModule;
import dev.aether.module.impl.performance.EntityTickCullModule;
import dev.aether.module.impl.performance.FpsOptimizerModule;
import dev.aether.module.impl.performance.ItemModelCacheModule;
import dev.aether.module.impl.performance.ParticleCullModule;
import dev.aether.module.impl.performance.ModelMemoryModule;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;

/** Vanilla-styled controls for existing 1.8.9 renderer settings. */
public final class GuiAetherVideoSettings extends GuiScreen {
    private final GuiScreen parent;
    private int page;

    public GuiAetherVideoSettings(GuiScreen parent) {
        this.parent = parent;
    }

    @Override
    public void initGui() {
        buttonList.clear();
        int x = width / 2 - 155;
        buttonList.add(new GuiButton(1, x, 32, 72, 20, "Perf"));
        buttonList.add(new GuiButton(2, x + 79, 32, 72, 20, "Details"));
        buttonList.add(new GuiButton(3, x + 158, 32, 72, 20, "Particles"));
        buttonList.add(new GuiButton(4, x + 237, 32, 72, 20, "Textures"));
        String[] ids = moduleIds();
        for (int i = 0; i < ids.length; i++) {
            AbstractModule module = AbstractModule.getModule(ids[i]);
            if (module != null) {
                int buttonY = page == 3 && ids[i].equals(EdgeSmoothingModule.ID)
                    ? 176 : 60 + (i / 2) * 23;
                GuiButton toggle = new GuiButton(20 + i, x + (i % 2) * 160,
                    buttonY, 150, 20, label(module));
                if (ids[i].equals(TextureQualityModule.ID)) toggle.enabled = AtlasAnisotropy.isSupported();
                if (ids[i].equals(EdgeSmoothingModule.ID)) toggle.enabled = EdgeSmoothingRenderer.isSupported();
                buttonList.add(toggle);
            }
        }
        if (page == 0) {
            addSettingButton(40, FpsOptimizerModule.ID, "entityCulling", "FPS Opt Culling", x + 160, 129);
            addSettingButton(41, EntityCullingModule.ID, "frustumCulling", "View Cone Culling", x, 154);
            addSettingButton(42, FpsOptimizerModule.ID, "unfocusedFpsCap", "Unfocused FPS Cap", x + 160, 154);
            addSettingButton(43, FpsOptimizerModule.ID, "perfDiagnostics", "Perf Diagnostics", x, 179);
        } else if (page == 1) {
            addSettingButton(40, SkyCustomizationModule.ID, "stars", "Stars", x, 110);
            addSettingButton(41, SkyCustomizationModule.ID, "sun", "Sun", x + 160, 110);
            addSettingButton(42, SkyCustomizationModule.ID, "moon", "Moon", x, 134);
            addSettingButton(43, SkyCustomizationModule.ID, "precipitation", "Rain & Snow", x + 160, 134);
            addSettingButton(44, SkyCustomizationModule.ID, "fog", "Fog", x, 158);
        } else if (page == 2) {
            String[] names = {"Smoke", "Flame", "Portal", "Redstone", "Explosions",
                "Fireworks", "Rain Splashes", "Critical Hits"};
            String[] keys = {"smoke", "flame", "portal", "redstone", "explosions",
                "fireworks", "rain", "critical"};
            for (int i = 0; i < keys.length; i++) {
                addSettingButton(40 + i, ParticleDetailsModule.ID, keys[i], names[i],
                    x + (i % 2) * 160, 92 + (i / 2) * 23);
            }
        } else {
            String[] names = {"Water", "Lava", "Fire", "Portal"};
            String[] keys = {"water", "lava", "fire", "portal"};
            for (int i = 0; i < keys.length; i++) {
                addSettingButton(40 + i, TextureAnimationsModule.ID, keys[i], names[i],
                    x + (i % 2) * 160, 92 + (i / 2) * 23);
            }
            addSettingButton(44, TextureAnimationsModule.ID, "other", "Other Sprites", x, 138);
            AbstractModule anims = AbstractModule.getModule(TextureAnimationsModule.ID);
            if (anims != null) {
                int rate = anims.intValue("tickInterval", 1);
                buttonList.add(new GuiButton(61, x, 161, 150, 20,
                    "Anim Rate: " + (rate <= 1 ? "20Hz (1x)" : (20 / rate) + "Hz (" + rate + "x)")));
            }
            AbstractModule quality = AbstractModule.getModule(TextureQualityModule.ID);
            if (quality != null) {
                boolean supported = AtlasAnisotropy.isSupported();
                int effective = Math.min(quality.intValue("anisotropy", 1), AtlasAnisotropy.maxSupported());
                GuiButton filter = new GuiButton(60, x + 160, 138, 150, 20,
                    supported ? "Atlas Anisotropy: " + effective + "x" : "Anisotropy: unavailable");
                filter.enabled = supported;
                buttonList.add(filter);
            }
        }
        buttonList.add(new GuiButton(200, width / 2 - 100, height - 28, "Done"));
    }

    private void addSettingButton(int id, String moduleId, String settingId, String name, int x, int y) {
        AbstractModule module = AbstractModule.getModule(moduleId);
        if (module == null) return;
        for (Setting<?> setting : module.settings()) {
            if (setting.id().equals(settingId) && setting.value() instanceof Boolean) {
                buttonList.add(new GuiButton(id, x, y, 150, 20,
                    name + ": " + ((Boolean) setting.value() ? "ON" : "OFF")));
                return;
            }
        }
    }

    private static String label(AbstractModule module) {
        return module.metadata().name() + ": " + (module.isEnabled() ? "ON" : "OFF");
    }

    @Override
    protected void actionPerformed(GuiButton button) {
        if (button.id == 200) { mc.displayGuiScreen(parent); return; }
        if (button.id >= 1 && button.id <= 4) { page = button.id - 1; initGui(); return; }
        if (button.id == 60 && page == 3) {
            AbstractModule quality = AbstractModule.getModule(TextureQualityModule.ID);
            if (quality != null) {
                int old = quality.intValue("anisotropy", 1);
                int maximum = AtlasAnisotropy.maxSupported();
                quality.setNumberValue("anisotropy", old >= maximum ? 1 : Math.min(maximum, old * 2));
                initGui();
            }
            return;
        }
        if (button.id == 61 && page == 3) {
            AbstractModule anims = AbstractModule.getModule(TextureAnimationsModule.ID);
            if (anims != null) {
                int old = anims.intValue("tickInterval", 1);
                anims.setNumberValue("tickInterval", old >= 4 ? 1 : old * 2);
                FabricModuleConfig.changed();
                initGui();
            }
            return;
        }
        if (button.id >= 20 && button.id < 27) {
            String[] ids = moduleIds();
            if (button.id - 20 < ids.length) {
                AbstractModule module = AbstractModule.getModule(ids[button.id - 20]);
                if (module != null) { module.toggle(); button.displayString = label(module); }
            }
            return;
        }
        if (button.id >= 40 && button.id <= (page == 2 ? 47 : page == 1 || page == 3 ? 44 : 43)) {
            String moduleId = page == 0
                ? (button.id == 41 ? EntityCullingModule.ID : FpsOptimizerModule.ID)
                : page == 1 ? SkyCustomizationModule.ID
                : page == 2 ? ParticleDetailsModule.ID : TextureAnimationsModule.ID;
            String settingId = page == 0
                ? new String[] {"entityCulling", "frustumCulling", "unfocusedFpsCap", "perfDiagnostics"}[button.id - 40]
                : page == 1 ? new String[] {"stars", "sun", "moon", "precipitation", "fog"}[button.id - 40]
                : page == 2 ? new String[] {"smoke", "flame", "portal", "redstone", "explosions",
                    "fireworks", "rain", "critical"}[button.id - 40]
                : new String[] {"water", "lava", "fire", "portal", "other"}[button.id - 40];
            AbstractModule module = AbstractModule.getModule(moduleId);
            if (module != null) for (Setting<?> setting : module.settings()) {
                if (setting.id().equals(settingId) && setting.value() instanceof Boolean) {
                    @SuppressWarnings("unchecked") Setting<Boolean> value = (Setting<Boolean>) setting;
                    value.setValue(!value.value());
                    FabricModuleConfig.changed();
                    initGui();
                    return;
                }
            }
        }
    }

    private String[] moduleIds() {
        if (page == 0) return new String[] {FpsOptimizerModule.ID, EntityCullingModule.ID,
            EntityTickCullModule.ID, ParticleCullModule.ID, ItemModelCacheModule.ID,
            ModelMemoryModule.ID, ChunkBudgetModule.ID};
        if (page == 1) return new String[] {SkyCustomizationModule.ID,
            ClearWaterModule.ID, ClearGlassModule.ID};
        if (page == 2) return new String[] {ParticleDetailsModule.ID};
        return new String[] {TextureAnimationsModule.ID, TextureQualityModule.ID,
            EdgeSmoothingModule.ID};
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        drawDefaultBackground();
        drawCenteredString(fontRendererObj, "Aether Video Settings", width / 2, 15, 0xFFFFFF);
        super.drawScreen(mouseX, mouseY, partialTicks);
    }
}
