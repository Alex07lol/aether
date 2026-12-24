package dev.aether.forge189;

import dev.aether.AetherClient;
import dev.aether.menu.AetherMenuScreen;
import dev.aether.ui.GuiSection;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiIngameMenu;
import net.minecraft.client.gui.GuiMainMenu;
import net.minecraftforge.client.event.GuiOpenEvent;
import net.minecraftforge.client.event.GuiScreenEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;

final class ForgeGuiEventBridge {
    private static final int PAUSE_MODS_BUTTON_ID = 9101;
    private static final String PAUSE_MODS_LABEL = "Aether Mods";

    private final AetherClient client;

    ForgeGuiEventBridge(AetherClient client) {
        this.client = client;
    }

    @SubscribeEvent
    public void onGuiOpen(GuiOpenEvent event) {
        if (event.gui instanceof GuiMainMenu && !(event.gui instanceof AetherMainMenuScreen)) {
            event.gui = new AetherMainMenuScreen(client);
        }
    }

    @SubscribeEvent
    public void onInitGui(GuiScreenEvent.InitGuiEvent.Post event) {
        if (!(event.gui instanceof GuiIngameMenu) || event.buttonList == null) {
            return;
        }
        int x = event.gui.width / 2 - 100;
        int preferredY = event.gui.height / 4 + 72 - 16;
        boolean slotOccupied = false;
        for (GuiButton button : event.buttonList) {
            if (button.id == PAUSE_MODS_BUTTON_ID || PAUSE_MODS_LABEL.equals(button.displayString)) {
                return;
            }
            if (button.yPosition == preferredY) {
                slotOccupied = true;
            }
        }
        int y = slotOccupied ? event.gui.height / 4 + 144 - 16 : preferredY;
        event.buttonList.add(new GuiButton(PAUSE_MODS_BUTTON_ID, x, y, 200, 20, PAUSE_MODS_LABEL));
    }

    @SubscribeEvent
    public void onActionPerformed(GuiScreenEvent.ActionPerformedEvent.Pre event) {
        if (event.gui instanceof GuiIngameMenu && event.button != null
            && event.button.id == PAUSE_MODS_BUTTON_ID) {
            Mc189Compat.displayGuiScreen(new AetherMenuScreen(client, event.gui, GuiSection.MODULES));
            event.setCanceled(true);
        }
    }
}
