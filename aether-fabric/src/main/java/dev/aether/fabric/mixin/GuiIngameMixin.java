package dev.aether.fabric.mixin;

import static dev.aether.fabric.graphics.VideoProfile.Option.*;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import dev.aether.fabric.effect.OldAnimations;
import dev.aether.fabric.ui.AetherHud;
import dev.aether.module.AbstractModule;
import dev.aether.module.impl.graphics.CustomCrosshairModule;
import dev.aether.module.impl.interface_.BossBarCustomizerModule;
import dev.aether.module.impl.interface_.InterfaceVisibilityModule;
import dev.aether.module.impl.interface_.ScoreboardCustomizerModule;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiIngame;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.entity.boss.BossStatus;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.scoreboard.Score;
import net.minecraft.scoreboard.ScoreObjective;
import net.minecraft.scoreboard.ScorePlayerTeam;
import net.minecraft.scoreboard.Scoreboard;
import net.minecraft.util.EnumChatFormatting;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/** Draws Aether's HUD after the vanilla overlay (hotbar, chat, scoreboard) has been drawn. */
@Mixin(GuiIngame.class)
public abstract class GuiIngameMixin {

    @Inject(method = "renderScoreboard", at = @At("HEAD"), cancellable = true, require = 1)
    private void aether$hideOrCustomizeScoreboard(ScoreObjective objective, ScaledResolution res, CallbackInfo ci) {
        AbstractModule hideMod = AbstractModule.getModule(InterfaceVisibilityModule.SCOREBOARD_ID);
        if (hideMod != null && hideMod.isEnabled()) {
            ci.cancel();
            return;
        }
        AbstractModule custom = AbstractModule.getModule(ScoreboardCustomizerModule.ID);
        if (custom == null || !custom.isEnabled() || objective == null || res == null) {
            return;
        }
        Minecraft mc = Minecraft.getMinecraft();
        FontRenderer font = mc != null ? mc.fontRendererObj : null;
        if (font == null) return;

        Scoreboard sb = objective.getScoreboard();
        Collection<Score> rawScores = sb.getSortedScores(objective);
        List<Score> visible = new ArrayList<Score>();
        for (Score s : rawScores) {
            if (s.getPlayerName() != null && !s.getPlayerName().startsWith("#")) {
                visible.add(s);
            }
        }
        int maxLines = Math.max(1, custom.intValue("maxLines", 15));
        if (visible.size() > maxLines) {
            visible = visible.subList(visible.size() - maxLines, visible.size());
        }
        boolean hideNumbers = custom.boolValue("hideNumbers", true);
        boolean showBg = custom.boolValue("background", true);
        int bgColor = custom.intValue("backgroundColor", 0x66000000);
        boolean shadow = custom.boolValue("textShadow", false);
        float scale = Math.max(50, Math.min(150, custom.intValue("scalePercent", 100))) / 100.0F;

        int maxW = font.getStringWidth(objective.getDisplayName());
        List<String> labels = new ArrayList<String>(visible.size());
        List<String> nums = new ArrayList<String>(visible.size());
        for (Score s : visible) {
            ScorePlayerTeam team = sb.getPlayersTeam(s.getPlayerName());
            String line = ScorePlayerTeam.formatPlayerName(team, s.getPlayerName());
            String num = hideNumbers ? "" : (EnumChatFormatting.RED + "" + s.getScorePoints());
            labels.add(line);
            nums.add(num);
            int w = font.getStringWidth(line) + (hideNumbers ? 0 : font.getStringWidth(": " + num));
            if (w > maxW) maxW = w;
        }

        int totalH = (visible.size() + 1) * font.FONT_HEIGHT;
        int right = res.getScaledWidth() - 3 + custom.intValue("offsetX", 0);
        int bottom = res.getScaledHeight() / 2 + totalH / 3 + custom.intValue("offsetY", 0);
        int left = right - maxW - 4;
        int top = bottom - totalH;

        GlStateManager.pushMatrix();
        GlStateManager.translate(right, bottom, 0.0F);
        GlStateManager.scale(scale, scale, 1.0F);
        GlStateManager.translate(-right, -bottom, 0.0F);

        if (showBg) {
            Gui.drawRect(left - 2, top, right, top + font.FONT_HEIGHT, bgColor);
            Gui.drawRect(left - 2, top + font.FONT_HEIGHT, right, bottom, bgColor);
        }
        String title = objective.getDisplayName();
        int titleX = left + (maxW + 4 - font.getStringWidth(title)) / 2;
        if (shadow) font.drawStringWithShadow(title, titleX, top + 1, 0xFFFFFFFF);
        else font.drawString(title, titleX, top + 1, 0xFFFFFFFF);

        for (int i = 0; i < visible.size(); i++) {
            int rowY = bottom - (i + 1) * font.FONT_HEIGHT;
            String line = labels.get(i);
            if (shadow) font.drawStringWithShadow(line, left, rowY, 0xFFFFFFFF);
            else font.drawString(line, left, rowY, 0xFFFFFFFF);
            if (!hideNumbers) {
                String num = nums.get(i);
                int nx = right - font.getStringWidth(num) - 1;
                if (shadow) font.drawStringWithShadow(num, nx, rowY, 0xFFFFFFFF);
                else font.drawString(num, nx, rowY, 0xFFFFFFFF);
            }
        }
        GlStateManager.popMatrix();
        ci.cancel();
    }

    @Inject(method = "renderBossHealth", at = @At("HEAD"), cancellable = true, require = 1)
    private void aether$hideOrCustomizeBossbar(CallbackInfo ci) {
        AbstractModule hideMod = AbstractModule.getModule(InterfaceVisibilityModule.BOSSBAR_ID);
        if (hideMod != null && hideMod.isEnabled()) {
            ci.cancel();
            return;
        }
        AbstractModule custom = AbstractModule.getModule(BossBarCustomizerModule.ID);
        if (custom == null || !custom.isEnabled()) return;
        if (BossStatus.bossName == null || BossStatus.statusBarTime <= 0) return;

        BossStatus.statusBarTime--;
        Minecraft mc = Minecraft.getMinecraft();
        FontRenderer font = mc != null ? mc.fontRendererObj : null;
        if (font == null) return;
        ScaledResolution res = new ScaledResolution(mc);
        float scale = Math.max(50, Math.min(150, custom.intValue("scalePercent", 100))) / 100.0F;
        int w = custom.intValue("width", 182);
        int h = custom.intValue("height", 5);
        int offsetY = custom.intValue("offsetY", 12);
        int barColor = custom.intValue("barColor", 0xFF6495ED);
        int bgColor = custom.intValue("bgColor", 0xAA101216);
        boolean showPct = custom.boolValue("showPercent", true);

        int cx = res.getScaledWidth() / 2;
        GlStateManager.pushMatrix();
        GlStateManager.translate(cx, offsetY, 0.0F);
        GlStateManager.scale(scale, scale, 1.0F);
        int left = -w / 2;
        Gui.drawRect(left - 1, -1, left + w + 1, h + 1, bgColor);
        int filled = Math.max(0, Math.min(w, Math.round(BossStatus.healthScale * w)));
        if (filled > 0) Gui.drawRect(left, 0, left + filled, h, barColor);
        String label = BossStatus.bossName + (showPct ? (" (" + Math.round(BossStatus.healthScale * 100.0F) + "%)") : "");
        font.drawStringWithShadow(label, -font.getStringWidth(label) / 2.0F, -10.0F, 0xFFF0F2F5);
        GlStateManager.popMatrix();
        ci.cancel();
    }

    @Inject(method = "showCrosshair", at = @At("HEAD"), cancellable = true, require = 1)
    private void aether$replaceCrosshair(CallbackInfoReturnable<Boolean> info) {
        if (Minecraft.getMinecraft().currentScreen instanceof dev.aether.fabric.ui.QuickMenu
            || Minecraft.getMinecraft().currentScreen instanceof dev.aether.fabric.ui.GuiAetherCosmetics) {
            info.setReturnValue(false);
            return;
        }
        AbstractModule module = AbstractModule.getModule(CustomCrosshairModule.ID);
        if (module != null && module.isEnabled()) {
            info.setReturnValue(false);
        }
    }

    /** Old Animations: hide the hearts during the 1.7 flash part of the damage cooldown. */
    @Redirect(
        method = "renderPlayerStats",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/entity/player/EntityPlayer;getHealth()F"),
        require = 1
    )
    private float aether$healthFlash(EntityPlayer player) {
        return OldAnimations.shouldBlink(player) ? 0.0F : player.getHealth();
    }

    @Inject(method = "renderGameOverlay", at = @At("RETURN"), require = 0)
    private void aether$hud(float partialTicks, CallbackInfo ci) {
        Minecraft mc = Minecraft.getMinecraft();
        AetherHud.render(mc);
        if (dev.aether.fabric.performance.PerfDiagnostics.isEnabled()
            && mc != null && mc.theWorld != null && mc.fontRendererObj != null
            && mc.currentScreen == null && !mc.gameSettings.showDebugInfo) {
            String line = dev.aether.fabric.performance.PerfDiagnostics.summaryLine();
            String[] parts = line.split(" \\| ");
            if (parts.length == 4) {
                String l1 = parts[0];
                String l2 = parts[1] + " | " + parts[2];
                String l3 = parts[3];
                int w = Math.max(mc.fontRendererObj.getStringWidth(l1),
                    Math.max(mc.fontRendererObj.getStringWidth(l2),
                        mc.fontRendererObj.getStringWidth(l3)));
                net.minecraft.client.gui.Gui.drawRect(3, 3, 9 + w, 35, 0x90101216);
                mc.fontRendererObj.drawStringWithShadow(l1, 6, 5, 0xFFF0F2F5);
                mc.fontRendererObj.drawStringWithShadow(l2, 6, 15, 0xFF9298A5);
                mc.fontRendererObj.drawStringWithShadow(l3, 6, 25, 0xFF9298A5);
            } else {
                int w = mc.fontRendererObj.getStringWidth(line);
                net.minecraft.client.gui.Gui.drawRect(3, 3, 9 + w, 15, 0x90101216);
                mc.fontRendererObj.drawStringWithShadow(line, 6, 5, 0xFFF0F2F5);
            }
        }
    }

    @Redirect(method="renderGameOverlay", at=@At(value="INVOKE",
        target="Lnet/minecraft/client/Minecraft;isFancyGraphicsEnabled()Z"),require=1)
    private boolean aether$vignette() {
        return VIGNETTE.get()==0 ? net.minecraft.client.Minecraft.isFancyGraphicsEnabled() : VIGNETTE.get()>=2;
    }

    @ModifyVariable(method="renderVignette", at=@At("HEAD"), argsOnly=true,require=1)
    private float aether$lightVignette(float brightness) {
        return VIGNETTE.get()==2 ? 0.8f : brightness;
    }
}
