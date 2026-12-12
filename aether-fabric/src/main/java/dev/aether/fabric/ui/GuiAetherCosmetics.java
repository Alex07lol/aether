package dev.aether.fabric.ui;

import dev.aether.fabric.cosmetic.CapeManager;
import dev.aether.fabric.cosmetic.CapeManager.Cape;
import dev.aether.module.AbstractModule;
import dev.aether.module.impl.graphics.CapeModule;
import java.util.List;
import net.minecraft.client.gui.GuiScreen;
import org.lwjgl.input.Mouse;

/** Cape library; imported PNGs appear after Rescan without restarting Minecraft. */
public final class GuiAetherCosmetics extends GuiScreen {
    private final GuiScreen parent;
    private List<Cape> capes;
    private int scroll;
    private int visible;
    private int x;
    private int y;
    private int panelWidth;

    public GuiAetherCosmetics(GuiScreen parent) { this.parent = parent; }

    @Override
    public void initGui() {
        capes = CapeManager.scan(mc);
        panelWidth = Math.min(380, Math.max(180, width - 16));
        visible = Math.max(1, Math.min(capes.size(), (height - 100) / 23));
        x = (width - panelWidth) / 2;
        y = Math.max(8, (height - 86 - visible * 23) / 2);
        scroll = Math.min(scroll, Math.max(0, capes.size() - visible));
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        drawRect(0, 0, width, height, 0xAA000916);
        int bottom = y + 68 + visible * 23;
        drawRect(x, y, x + panelWidth, bottom, 0xEE06182B);
        drawRect(x, y, x + panelWidth, y + 1, 0xFF25527B);
        fontRendererObj.drawStringWithShadow("AETHER COSMETICS", x + 12, y + 9, 0xFFEAF3FF);
        fontRendererObj.drawString("Capes  |  click to wear", x + 12, y + 26, 0xFF92A9BF);
        AbstractModule capeModule = AbstractModule.getModule(CapeModule.ID);
        String state = capeModule != null && capeModule.isEnabled() ? "ON" : "OFF";
        fontRendererObj.drawStringWithShadow(state,
            x + panelWidth - 12 - fontRendererObj.getStringWidth(state), y + 9, 0xFF3EADFF);
        String selected = CapeManager.selected();
        for (int i = scroll; i < Math.min(capes.size(), scroll + visible); i++) {
            Cape cape = capes.get(i);
            int top = y + 43 + (i - scroll) * 23;
            boolean active = cape.id.equals(selected);
            drawRect(x + 6, top, x + panelWidth - 6, top + 22,
                active ? 0x993174AA : 0x440A2947);
            fontRendererObj.drawString(cape.name, x + 13, top + 7, 0xFFEAF3FF);
            if (active) fontRendererObj.drawString("WEARING", x + panelWidth - 57,
                top + 7, 0xFF8AD4FF);
        }
        fontRendererObj.drawString("Rescan PNGs", x + 12, bottom - 15, 0xFF8AD4FF);
        fontRendererObj.drawString("Esc to return", x + panelWidth - 88, bottom - 15,
            0xFF92A9BF);
        fontRendererObj.drawString("Import PNGs: aether/capes",
            x + 6, Math.min(height - 9, bottom + 7), 0xFF92A9BF);
    }

    @Override
    protected void mouseClicked(int mouseX, int mouseY, int button) {
        if (button != 0 || mouseX < x || mouseX > x + panelWidth) return;
        if (mouseY >= y && mouseY < y + 30 && mouseX > x + panelWidth - 50) {
            AbstractModule cape = AbstractModule.getModule(CapeModule.ID);
            if (cape != null) cape.toggle();
            return;
        }
        for (int i = scroll; i < Math.min(capes.size(), scroll + visible); i++) {
            int top = y + 43 + (i - scroll) * 23;
            if (mouseY >= top && mouseY < top + 22) {
                CapeManager.select(capes.get(i).id);
                return;
            }
        }
        if (mouseY >= y + 53 + visible * 23 && mouseY < y + 68 + visible * 23) {
            capes = CapeManager.scan(mc);
        }
    }

    @Override
    public void handleMouseInput() {
        int wheel = Mouse.getEventDWheel();
        if (wheel != 0) {
            scroll = Math.max(0, Math.min(Math.max(0, capes.size() - visible),
                scroll + (wheel > 0 ? -1 : 1)));
        }
        super.handleMouseInput();
    }

    @Override
    protected void keyTyped(char character, int keyCode) {
        if (keyCode == org.lwjgl.input.Keyboard.KEY_ESCAPE) {
            mc.displayGuiScreen(parent);
            return;
        }
        super.keyTyped(character, keyCode);
    }

    @Override
    public boolean doesGuiPauseGame() { return false; }
}
