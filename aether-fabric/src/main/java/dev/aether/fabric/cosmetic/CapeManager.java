package dev.aether.fabric.cosmetic;

import dev.aether.fabric.config.FabricModuleConfig;
import dev.aether.module.AbstractModule;
import dev.aether.module.impl.graphics.CapeModule;
import dev.aether.module.setting.Setting;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import javax.imageio.ImageIO;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.util.ResourceLocation;

/** Built-in capes plus PNGs in the player's Aether capes folder. */
public final class CapeManager {
    private static final List<Cape> CAPES = new ArrayList<Cape>();
    private static String loadedId;
    private static ResourceLocation loadedTexture;

    private CapeManager() {}

    public static File directory(Minecraft mc) {
        return new File(mc.mcDataDir, "aether/capes");
    }

    public static List<Cape> scan(Minecraft mc) {
        CAPES.clear();
        CAPES.add(new Cape("midnight", "Midnight", null));
        CAPES.add(new Cape("frost", "Frost", null));
        CAPES.add(new Cape("aurora", "Aurora", null));
        File directory = directory(mc);
        if (!directory.isDirectory() && !directory.mkdirs()) {
            System.err.println("[Aether] Could not create cape folder: " + directory);
        }
        File[] files = directory.listFiles((folder, name) -> name.toLowerCase(java.util.Locale.ROOT).endsWith(".png"));
        if (files != null) {
            java.util.Arrays.sort(files, (a, b) -> a.getName().compareToIgnoreCase(b.getName()));
            for (File file : files) {
                CAPES.add(new Cape("local:" + file.getName(),
                    file.getName().substring(0, file.getName().length() - 4), file));
            }
        }
        return Collections.unmodifiableList(new ArrayList<Cape>(CAPES));
    }

    public static ResourceLocation currentTexture(Minecraft mc) {
        AbstractModule module = AbstractModule.getModule(CapeModule.ID);
        if (mc == null || module == null || !module.isEnabled()) return null;
        String id = selected(module);
        if (id.equals(loadedId)) return loadedTexture;
        if (CAPES.isEmpty()) scan(mc);
        Cape chosen = null;
        for (Cape cape : CAPES) {
            if (cape.id.equals(id)) { chosen = cape; break; }
        }
        if (chosen == null) chosen = CAPES.get(0);
        BufferedImage image;
        try {
            image = chosen.file == null ? builtIn(chosen.id) : readCape(chosen.file);
        } catch (IOException error) {
            System.err.println("[Aether] Could not load cape " + chosen.id + ": " + error.getMessage());
            image = builtIn("midnight");
        }
        if (loadedTexture != null) mc.getTextureManager().deleteTexture(loadedTexture);
        loadedTexture = mc.getTextureManager().getDynamicTextureLocation("aether-cape",
            new DynamicTexture(image));
        loadedId = id;
        return loadedTexture;
    }

    public static void select(String id) {
        AbstractModule module = AbstractModule.getModule(CapeModule.ID);
        if (module == null) return;
        for (Setting<?> setting : module.settings()) {
            if ("selected".equals(setting.id())) {
                @SuppressWarnings("unchecked") Setting<String> selection = (Setting<String>) setting;
                selection.setValue(id);
                module.enable();
                FabricModuleConfig.changed();
                loadedId = null;
                return;
            }
        }
    }

    public static String selected() {
        AbstractModule module = AbstractModule.getModule(CapeModule.ID);
        return module == null ? "midnight" : selected(module);
    }

    private static String selected(AbstractModule module) {
        for (Setting<?> setting : module.settings()) {
            if ("selected".equals(setting.id())) return String.valueOf(setting.value());
        }
        return "midnight";
    }

    private static BufferedImage readCape(File file) throws IOException {
        BufferedImage source = ImageIO.read(file);
        if (source == null || source.getWidth() < 16 || source.getHeight() < 8
            || source.getWidth() > 1024 || source.getHeight() > 1024) {
            throw new IOException("PNG must be between 16x8 and 1024x1024");
        }
        BufferedImage cape = new BufferedImage(64, 32, BufferedImage.TYPE_INT_ARGB);
        Graphics2D graphics = cape.createGraphics();
        graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION,
            RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        graphics.drawImage(source, 0, 0, 64, 32, null);
        graphics.dispose();
        return cape;
    }

    private static BufferedImage builtIn(String id) {
        BufferedImage image = new BufferedImage(64, 32, BufferedImage.TYPE_INT_ARGB);
        Color top = "frost".equals(id) ? new Color(27, 83, 137)
            : "aurora".equals(id) ? new Color(15, 87, 103) : new Color(7, 24, 63);
        Color bottom = "frost".equals(id) ? new Color(140, 211, 249)
            : "aurora".equals(id) ? new Color(59, 168, 174) : new Color(21, 83, 156);
        Graphics2D graphics = image.createGraphics();
        graphics.setPaint(new java.awt.GradientPaint(0, 0, top, 0, 32, bottom));
        graphics.fillRect(0, 0, 64, 32);
        graphics.setColor(new Color(230, 245, 255, 220));
        graphics.fillPolygon(new int[] {31, 23, 28, 32, 36},
            new int[] {5, 26, 22, 13, 26}, 5);
        graphics.setColor(new Color(3, 22, 51, 210));
        graphics.fillPolygon(new int[] {31, 29, 35}, new int[] {13, 22, 20}, 3);
        graphics.dispose();
        return image;
    }

    public static final class Cape {
        public final String id;
        public final String name;
        public final File file;

        private Cape(String id, String name, File file) {
            this.id = id;
            this.name = name;
            this.file = file;
        }
    }
}
