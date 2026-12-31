package dev.aether.fabric.cosmetic;

import dev.aether.fabric.config.FabricModuleConfig;
import dev.aether.module.AbstractModule;
import dev.aether.module.impl.graphics.CapeModule;
import dev.aether.module.setting.Setting;
import java.nio.file.Files;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import javax.imageio.ImageIO;
import net.minecraft.client.Minecraft;
import net.minecraft.util.ResourceLocation;

/** Built-in capes plus PNGs in the player's Aether capes folder. */
public final class CapeManager {
    private static final List<Cape> CAPES = new ArrayList<Cape>();
    private static String loadedId;
    private static CapeTexture loadedTexture;

    private CapeManager() {}

    public static File directory(Minecraft mc) {
        return new File(mc.mcDataDir, "aether/capes");
    }

    public static List<Cape> scan(Minecraft mc) {
        CAPES.clear();
        loadedId = null;
        CAPES.add(new Cape("crimson", "Crimson", null));
        CAPES.add(new Cape("midnight", "Midnight", null));
        CAPES.add(new Cape("frost", "Frost", null));
        CAPES.add(new Cape("void", "Void", null));
        CAPES.add(new Cape("aurora", "Aurora", null));
        CAPES.add(new Cape("relic", "Relic", null));
        CAPES.add(new Cape("pixel", "Pixel", null));
        File directory = directory(mc);
        if (!directory.isDirectory() && !directory.mkdirs()) {
            System.err.println("[Aether] Could not create cape folder: " + directory);
        }
        File[] files = directory.listFiles((folder, name) -> name.toLowerCase(java.util.Locale.ROOT).endsWith(".png") || name.toLowerCase(java.util.Locale.ROOT).endsWith(".gif"));
        if (files != null) {
            java.util.Arrays.sort(files, (a, b) -> a.getName().compareToIgnoreCase(b.getName()));
            for (File file : files) {
                if (!Files.isRegularFile(file.toPath(), java.nio.file.LinkOption.NOFOLLOW_LINKS)) continue;
                CAPES.add(new Cape("local:" + file.getName(),
                    file.getName().substring(0, file.getName().length() - CapeFrames.extension(file).length()), file));
            }
        }
        return Collections.unmodifiableList(new ArrayList<Cape>(CAPES));
    }

    public static ResourceLocation currentTexture(Minecraft mc) {
        AbstractModule module = AbstractModule.getModule(CapeModule.ID);
        if (mc == null || module == null || !module.isEnabled()) return null;
        String id = selected(module);
        if (id.equals(loadedId)) return loadedTexture==null ? null : loadedTexture.current();
        if (CAPES.isEmpty()) scan(mc);
        Cape chosen = null;
        for (Cape cape : CAPES) {
            if (cape.id.equals(id)) { chosen = cape; break; }
        }
        if (loadedTexture != null) loadedTexture.release(mc);
        loadedTexture = null;
        loadedId = id;
        if (chosen == null) return null;
        CapeFrames image;
        try {
            image = chosen.frames();
        } catch (IOException error) {
            System.err.println("[Aether] Could not load cape " + chosen.id + ": " + error.getMessage());
            return null;
        }
        loadedTexture = new CapeTexture(mc,"aether-cape",image);
        return loadedTexture.current();
    }

    public static void select(String id) {
        setSelection(id, true);
    }

    public static void setSelection(String id, boolean enabled) {
        AbstractModule module = AbstractModule.getModule(CapeModule.ID);
        if (module == null) return;
        for (Setting<?> setting : module.settings()) {
            if ("selected".equals(setting.id())) {
                @SuppressWarnings("unchecked") Setting<String> selection = (Setting<String>) setting;
                selection.setValue(id);
                if (enabled) module.enable();
                else module.disable();
                FabricModuleConfig.changed();
                loadedId = null;
                SharedCapes.selectionChanged();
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

    public static String importCape(Minecraft mc, File source, String name) throws IOException {
        CapeFrames.read(source);
        File target = target(mc, name, CapeFrames.extension(source));
        Files.copy(source.toPath(), target.toPath());
        return "local:" + target.getName();
    }

    private static File target(Minecraft mc, String name, String ext) throws IOException {
        if (!name.matches("[\\p{L}0-9 _()-]{1,48}") || name.trim().isEmpty())
            throw new IOException("Use a shorter name without symbols");
        return new File(directory(mc), name.trim() + ext);
    }

    public static final class Cape {
        public final String id;
        public final String name;
        public final File file;

        public CapeFrames frames() throws IOException {
            return file == null ? new CapeFrames(CapePatterns.atlas(id)) : CapeFrames.read(file);
        }

        public String copy(Minecraft mc, String name) throws IOException {
            if (file!=null) return importCape(mc,file,name);
            File output = target(mc, name, ".png");
            BufferedImage atlas = frames().current();
            try (java.io.OutputStream out = Files.newOutputStream(output.toPath(), java.nio.file.StandardOpenOption.CREATE_NEW)) {
                ImageIO.write(atlas, "png", out);
            }
            return "local:" + output.getName();
        }

        public String rename(Minecraft mc, String name) throws IOException {
            if (file == null) throw new IOException("Built-in cape");
            File output = target(mc, name, CapeFrames.extension(file));
            Files.move(file.toPath(), output.toPath());
            return "local:" + output.getName();
        }

        public void archive(Minecraft mc) throws IOException {
            if (file == null) throw new IOException("Built-in cape");
            File trash = new File(directory(mc), "removed");
            Files.createDirectories(trash.toPath());
            Files.move(file.toPath(), new File(trash, System.currentTimeMillis() + "-" + file.getName()).toPath());
        }

        private Cape(String id, String name, File file) {
            this.id = id;
            this.name = name;
            this.file = file;
        }
    }
}
