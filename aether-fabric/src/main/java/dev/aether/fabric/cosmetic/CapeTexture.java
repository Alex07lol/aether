package dev.aether.fabric.cosmetic;

import java.awt.image.BufferedImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.util.ResourceLocation;

/** One GPU texture per cape; upload a changed frame only when visible. */
final class CapeTexture {
    final CapeFrames frames;
    private final DynamicTexture texture;
    private final ResourceLocation location;
    private BufferedImage last;

    CapeTexture(Minecraft mc,String name,CapeFrames frames) {
        this.frames=frames;
        last=frames.current();
        texture=new DynamicTexture(last);
        location=mc.getTextureManager().getDynamicTextureLocation(name,texture);
    }

    ResourceLocation current() {
        BufferedImage next=frames.current();
        if (next!=last) {
            next.getRGB(0,0,next.getWidth(),next.getHeight(),texture.getTextureData(),0,next.getWidth());
            texture.updateDynamicTexture();
            last=next;
        }
        return location;
    }

    void release(Minecraft mc) { mc.getTextureManager().deleteTexture(location); }
}
