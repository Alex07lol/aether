package dev.aether.fabric.mixin;

import dev.aether.module.AbstractModule;
import dev.aether.module.impl.interface_.ChatCustomizerModule;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiNewChat;
import net.minecraft.util.ChatComponentText;
import net.minecraft.util.EnumChatFormatting;
import net.minecraft.util.IChatComponent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Applies {@link ChatCustomizerModule} timestamps and local mention highlighting
 * while preserving original chat component siblings, click events, and hover events.
 */
@Mixin(GuiNewChat.class)
public abstract class GuiNewChatMixin {

    @Unique
    private static final SimpleDateFormat AETHER_TIME_FMT = new SimpleDateFormat("HH:mm", Locale.ROOT);

    @ModifyVariable(
        method = "printChatMessageWithOptionalDeletion",
        at = @At("HEAD"),
        argsOnly = true,
        require = 0
    )
    private IChatComponent aether$customizeChat(IChatComponent component) {
        if (component == null) return null;
        AbstractModule mod = AbstractModule.getModule(ChatCustomizerModule.ID);
        if (mod == null || !mod.isEnabled()) return component;

        IChatComponent out = component;
        if (mod.boolValue("mentionHighlight", true)) {
            Minecraft mc = Minecraft.getMinecraft();
            if (mc != null && mc.thePlayer != null) {
                String name = mc.thePlayer.getName();
                if (name != null && !name.isEmpty()) {
                    String unformatted = component.getUnformattedText();
                    if (unformatted != null && unformatted.toLowerCase(Locale.ROOT).contains(name.toLowerCase(Locale.ROOT))) {
                        IChatComponent badge = new ChatComponentText(EnumChatFormatting.GOLD + "\u25B6 " + EnumChatFormatting.RESET);
                        badge.appendSibling(out);
                        out = badge;
                    }
                }
            }
        }
        if (mod.boolValue("timestamps", true)) {
            String ts = EnumChatFormatting.DARK_GRAY + "[" + AETHER_TIME_FMT.format(new Date()) + "] " + EnumChatFormatting.RESET;
            IChatComponent prefix = new ChatComponentText(ts);
            prefix.appendSibling(out);
            out = prefix;
        }
        return out;
    }
}
