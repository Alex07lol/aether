package dev.aether.fabric.cosmetic;

import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.Session;
import org.lwjgl.opengl.GL11;

/** Local, per-profile overrides. Only capes use the public registry. */
public enum LocalLooks {
    SKIN("skins",64,64), WINGS("wings",128,64);

    private final String folder;
    public final int width, height;
    private Session owner;
    private ResourceLocation location;
    private String selected = "";

    LocalLooks(String folder, int width, int height) {
        this.folder = folder;
        this.width = width;
        this.height = height;
    }

    private Path directory(Minecraft mc) {
        return mc.mcDataDir.toPath().resolve("aether").resolve(folder);
    }

    private Path config(Minecraft mc) {
        return directory(mc).resolve(OfflineCapeKey.uuid(mc.getSession().getUsername()) + ".txt");
    }

    public List<String> library(Minecraft mc) {
        List<String> names = new ArrayList<>();
        names.add("");
        File[] files = directory(mc).toFile().listFiles();
        if (files != null) for (File file : files) {
            if (valid(file.getName()) && Files.isRegularFile(file.toPath(), LinkOption.NOFOLLOW_LINKS))
                names.add(file.getName());
        }
        names.sort(String.CASE_INSENSITIVE_ORDER);
        return names;
    }

    private boolean valid(String name) {
        return name.matches("(?i)[\\p{L}0-9 _()-]{1,48}\\.png");
    }

    public BufferedImage read(Minecraft mc, String name) throws IOException {
        if (name.isEmpty()) return null;
        if (!valid(name)) throw new IOException("Invalid cosmetic name");
        return decode(directory(mc).resolve(name));
    }

    private BufferedImage decode(Path path) throws IOException {
        if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS) || Files.size(path) > 1048576)
            throw new IOException("Invalid file");
        try (ImageInputStream in = ImageIO.createImageInputStream(path.toFile())) {
            if (in == null) throw new IOException("Cannot read image");
            ImageReader reader = ImageIO.getImageReadersByFormatName("png").next();
            try {
                reader.setInput(in);
                if (reader.getWidth(0) != width || reader.getHeight(0) != height)
                    throw new IOException("Unexpected image dimensions");
                return reader.read(0);
            } finally { reader.dispose(); }
        }
    }

    public String add(Minecraft mc, File source, String base) throws IOException {
        String name = base.trim() + ".png";
        if (!valid(name)) throw new IOException("Invalid name");
        BufferedImage image = decode(source.toPath());
        Files.createDirectories(directory(mc));
        try (OutputStream out = Files.newOutputStream(directory(mc).resolve(name), StandardOpenOption.CREATE_NEW)) {
            ImageIO.write(image, "png", out);
        }
        return name;
    }

    public void equip(Minecraft mc, String name) throws IOException {
        BufferedImage next = read(mc, name);
        Files.createDirectories(directory(mc));
        Files.write(config(mc), Collections.singletonList(name));
        apply(mc, name, next);
    }

    private void apply(Minecraft mc, String name, BufferedImage next) {
        if (location != null) mc.getTextureManager().deleteTexture(location);
        location = next == null ? null : mc.getTextureManager().getDynamicTextureLocation(
                "aether-" + folder, new DynamicTexture(next));
        selected = name;
        owner = mc.getSession();
    }

    public String selected(Minecraft mc) {
        texture(mc);
        return selected;
    }

    public ResourceLocation texture(Minecraft mc) {
        if (owner != mc.getSession()) {
            Path path = config(mc);
            try {
                if (Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS) && Files.size(path) <= 256) {
                    String name = new String(Files.readAllBytes(path), java.nio.charset.StandardCharsets.UTF_8).trim();
                    apply(mc, name, read(mc, name));
                } else apply(mc, "", null);
            } catch (IOException | RuntimeException invalid) { apply(mc, "", null); }
        }
        return location;
    }

    /** Each half of the PNG is one wing. Leave room for the cape down the centre. */
    public static void drawWings(Minecraft mc, float unit) {
        ResourceLocation wings = WINGS.texture(mc);
        if (wings == null) return;
        mc.getTextureManager().bindTexture(wings);
        boolean cull = GL11.glIsEnabled(GL11.GL_CULL_FACE);
        GlStateManager.disableCull();
        try {
            Tessellator tess = Tessellator.getInstance();
            WorldRenderer wr = tess.getWorldRenderer();
            wr.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_TEX);
            for (int side = -1; side <= 1; side += 2) {
                double a = side * 4 * unit, b = side * 20 * unit, u = side < 0 ? 1 : 0;
                wr.pos(a,-3*unit,2*unit).tex(.5,0).endVertex();
                wr.pos(b,-3*unit,7*unit).tex(u,0).endVertex();
                wr.pos(b,13*unit,7*unit).tex(u,1).endVertex();
                wr.pos(a,13*unit,2*unit).tex(.5,1).endVertex();
            }
            tess.draw();
        } finally { if (cull) GlStateManager.enableCull(); }
    }
}
