package dev.aether.menu;

import java.awt.Dimension;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.lwjgl.opengl.GL11;

import dev.aether.config.ConfigSchema;
import dev.aether.config.property.Property;
import dev.aether.forge189.ForgeHudRenderer;
import dev.aether.forge189.font.AetherFontManager.Face;
import dev.aether.gui.AetherFont;
import dev.aether.gui.UiText;
import dev.aether.gui.core.AetherUiScreen;
import dev.aether.hud.HudElement;
import dev.aether.hud.HudRegistry;
import dev.aether.menu.comp.Flash;
import dev.aether.menu.comp.HeaderActions;
import dev.aether.menu.comp.OptionPanel;
import dev.aether.ui.Rect;
import dev.aether.ui.UiCanvas;
import dev.aether.ui.UiIcon;
import dev.aether.ui.UiTheme;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;

/**
 * The HUD editor, the menu's Edit HUD destination: every element renders in place with a bounding
 * box, drags move with magnetic snapping, and a side inspector edits the selected element.
 * <p>
 * The inspector is the menu's own grammar: a list of the registry's elements, then the selected
 * element's typed options - position, scale, opacity and visibility - rendered by {@link
 * OptionPanel} over a {@link ConfigSchema} whose binding writes straight to {@link HudElement} and
 * to the module that owns it. Widths, defaults and the modified markers therefore come from the
 * same model the module and Settings pages use, not from a private set of widgets.
 * <p>
 * The canvas keeps the editor's direct manipulation: drag, wheel scale, Shift+wheel opacity, R to
 * reset, ESC to save and leave.
 */
public final class AetherHudEditorScreen extends GuiScreen implements AetherUiScreen {

    private static final Face FACE = Face.MEDIUM;
    private static final int KEY_R = 19;
    private static final int KEY_Y = 21;
    private static final int KEY_Z = 44;
    private static final int KEY_MINUS = 12;
    private static final int KEY_EQUALS = 13;
    private static final int KEY_LBRACKET = 26;
    private static final int SNAP_THRESHOLD = 6;

    /** The inspector: a right-hand sheet over the canvas. */
    private static final float PANEL_W = 250.0F;
    private static final float PANEL_MARGIN = 8.0F;
    private static final float PANEL_PAD = 6.0F;
    private static final float PANEL_RADIUS = 10.0F;
    private static final int PANEL_ALPHA = 245;
    private static final float HEADER_H = 30.0F;
    private static final float TITLE_SIZE = 11.0F;
    private static final float TITLE_TOP = 8.0F;
    private static final float SUBTITLE_SIZE = 7.0F;
    private static final float SUBTITLE_TOP = 21.0F;
    private static final float ACTION_SIZE = 18.0F;
    private static final float ACTION_GLYPH = 11.0F;
    private static final float HEADER_ACTION_X = 6.0F;
    private static final float HEADER_ACTION_TOP = 7.0F;
    private static final float HEADER_TEXT_X = 26.0F;
    private static final float ACTION_GLYPH_TOP = 4.0F;
    /** Element list rows. */
    private static final float LIST_ROW_H = 24.0F;
    private static final float LIST_ROW_GAP = 2.0F;
    private static final float LIST_PAD = 8.0F;
    private static final float LIST_TEXT = 8.5F;
    private static final float LIST_DOT = 2.5F;
    private static final int LIST_ALPHA = 200;
    private static final int LIST_SELECTED_ALPHA = 40;
    private static final float LIST_SCROLL_STEP = 12.0F;
    private static final float MIN_LIST_H = 48.0F;
    private static final float STATUS_BOTTOM = 8.0F;
    private static final long NOTICE_MS = 2200L;

    private final dev.aether.AetherClient client;
    private ForgeHudRenderer renderer;
    private final Map<String, Dimension> elementDimensions = new HashMap<String, Dimension>();
    private final Map<String, ConfigSchema> schemas = new HashMap<String, ConfigSchema>();
    private final Flash flash = new Flash(NOTICE_MS);
    private boolean dimensionsCalculated;

    private HudElement selectedElement;
    private final Set<String> selectedIds = new LinkedHashSet<String>();
    private HudElement draggingElement;
    /** Where every dragged element started, so a multi-selected drag keeps its shape. */
    private final Map<String, int[]> dragOrigins = new LinkedHashMap<String, int[]>();
    private int dragOffsetX;
    private int dragOffsetY;
    private float listScroll;

    private final List<Integer> snapLinesVertical = new ArrayList<Integer>();
    private final List<Integer> snapLinesHorizontal = new ArrayList<Integer>();
    private HudElement lastSnappedElement;
    private int lastSnapMouseX = Integer.MIN_VALUE;
    private int lastSnapMouseY = Integer.MIN_VALUE;

    private final OptionPanel panel = new OptionPanel(new OptionPanel.Binding() {
        public void write(Property property, Object value) {
            HudElement element = selectedElement;
            if (element == null) {
                return;
            }
            String id = property.id();
            if ("x".equals(id)) {
                element.moveTo(((Number) value).intValue(), element.y());
            } else if ("y".equals(id)) {
                element.moveTo(element.x(), ((Number) value).intValue());
            } else if ("scale".equals(id)) {
                element.setScale(((Number) value).floatValue());
                calculateDimensions();
            } else if ("opacity".equals(id)) {
                element.setOpacity(((Number) value).floatValue());
            } else if ("enabled".equals(id)) {
                client.modules().setEnabled(element.id(), Boolean.TRUE.equals(value));
            }
        }

        public void reset(Property property) {
            HudElement element = selectedElement;
            HudRegistry.Descriptor descriptor = element == null ? null
                : client.hudRegistry().find(element.id());
            if (element == null || descriptor == null) {
                return;
            }
            String id = property.id();
            if ("x".equals(id)) {
                element.moveTo(descriptor.defaultX(), element.y());
            } else if ("y".equals(id)) {
                element.moveTo(element.x(), descriptor.defaultY());
            } else if ("scale".equals(id)) {
                element.setScale(descriptor.defaultScale());
                calculateDimensions();
            } else if ("opacity".equals(id)) {
                element.setOpacity(descriptor.defaultOpacity());
            } else if ("enabled".equals(id)) {
                client.modules().setEnabled(element.id(), descriptor.defaultEnabled());
            }
        }

        public void save() {
            saveQuietly();
        }

        public void notice(String message) {
            flash.show(message);
        }

        public void beginKeyCapture() {
        }

        public void endKeyCapture() {
        }
    }, "Select an element to edit it.");

    public AetherHudEditorScreen(dev.aether.AetherClient client) {
        this.client = client;
    }

    @Override
    public boolean doesGuiPauseGame() {
        return false;
    }

    private ForgeHudRenderer renderer() {
        if (renderer == null) {
            renderer = new ForgeHudRenderer(client);
        }
        return renderer;
    }

    private void calculateDimensions() {
        elementDimensions.clear();
        Object font = dev.aether.forge189.Mc189Compat.screenFontRenderer(this);
        Object minecraft = dev.aether.forge189.Mc189Compat.minecraft();
        for (HudElement element : client.hudLayout().elements()) {
            Dimension dim = renderer().getDimensions(element.id(), font, minecraft);
            int scaledWidth = Math.round(dim.width * element.scale());
            int scaledHeight = Math.round(dim.height * element.scale());
            elementDimensions.put(element.id(),
                new Dimension(Math.max(16, scaledWidth), Math.max(10, scaledHeight)));
        }
    }

    /* ── the inspector's model ──────────────────────────────────────────── */

    /** The typed options for one element, built once from the registry's defaults. */
    private ConfigSchema schemaFor(HudElement element) {
        ConfigSchema cached = schemas.get(element.id());
        if (cached != null) {
            return cached;
        }
        HudRegistry.Descriptor descriptor = client.hudRegistry().find(element.id());
        int defaultX = descriptor == null ? 0 : descriptor.defaultX();
        int defaultY = descriptor == null ? 0 : descriptor.defaultY();
        float defaultScale = descriptor == null ? 1.0F : descriptor.defaultScale();
        float defaultOpacity = descriptor == null ? 1.0F : descriptor.defaultOpacity();
        boolean defaultEnabled = descriptor == null || descriptor.defaultEnabled();
        ConfigSchema schema = ConfigSchema
            .builder("hud." + element.id(), descriptor == null ? element.id() : descriptor.name())
            .description(descriptor == null ? "" : descriptor.description())
            .add(Property.integer("x", "X", defaultX).section("Position").order(0))
            .add(Property.integer("y", "Y", defaultY).section("Position").order(1))
            .add(Property.range("scale", "Scale", defaultScale, 0.25D, 4.0D, 0.05D)
                .section("Appearance").order(2))
            .add(Property.range("opacity", "Opacity", defaultOpacity, 0.0D, 1.0D, 0.01D)
                .section("Appearance").order(3))
            .add(Property.bool("enabled", "Shown", defaultEnabled)
                .section("Appearance").order(4))
            .build();
        schemas.put(element.id(), schema);
        return schema;
    }

    /** Pulls the element's live values into the schema, so rows and markers follow the canvas. */
    private void sync(ConfigSchema schema, HudElement element) {
        set(schema, "x", Integer.valueOf(element.x()));
        set(schema, "y", Integer.valueOf(element.y()));
        set(schema, "scale", Double.valueOf(element.scale()));
        set(schema, "opacity", Double.valueOf(element.opacity()));
        set(schema, "enabled", Boolean.valueOf(renderer().enabled(element.id())));
    }

    private static void set(ConfigSchema schema, String id, Object value) {
        Property property = schema.find(id);
        if (property != null) {
            property.set(value);
        }
    }

    private void select(HudElement element) {
        if (element == selectedElement && (element == null || selectedIds.contains(element.id()))) {
            return;
        }
        selectedIds.clear();
        selectedElement = element;
        if (element != null) {
            selectedIds.add(element.id());
        }
        panel.dispose();
    }

    /** Shift+click: adds or drops one element without losing the rest of the selection. */
    private void toggleSelection(HudElement element) {
        if (selectedIds.contains(element.id())) {
            selectedIds.remove(element.id());
            if (element == selectedElement) {
                selectedElement = selectedIds.isEmpty() ? null
                    : client.hudLayout().get(firstSelected());
                panel.dispose();
            }
        } else {
            selectedIds.add(element.id());
            selectedElement = element;
            panel.dispose();
        }
    }

    private String firstSelected() {
        for (String id : selectedIds) {
            return id;
        }
        return null;
    }

    /** @return every selected element, in layout order. */
    private List<HudElement> selection() {
        List<HudElement> elements = new ArrayList<HudElement>();
        for (HudElement element : client.hudLayout().elements()) {
            if (selectedIds.contains(element.id())) {
                elements.add(element);
            }
        }
        return elements;
    }

    /**
     * Starts a drag. Dragging a selected element moves the whole selection by the same snapped
     * delta; dragging an unselected one selects it first, so a plain drag is always single.
     */
    private void beginDrag(HudElement element, int mouseX, int mouseY) {
        client.hudHistory().remember(client.hudLayout());
        draggingElement = element;
        dragOrigins.clear();
        for (HudElement dragged : selection()) {
            dragOrigins.put(dragged.id(), new int[] {dragged.x(), dragged.y()});
        }
        if (!dragOrigins.containsKey(element.id())) {
            dragOrigins.put(element.id(), new int[] {element.x(), element.y()});
        }
        dragOffsetX = mouseX - element.x();
        dragOffsetY = mouseY - element.y();
    }

    private void undoEdit() {
        if (client.hudHistory().undo(client.hudLayout())) {
            afterHistoryJump("Undo");
        } else {
            flash.show("Nothing to undo");
        }
    }

    private void redoEdit() {
        if (client.hudHistory().redo(client.hudLayout())) {
            afterHistoryJump("Redo");
        } else {
            flash.show("Nothing to redo");
        }
    }

    private void afterHistoryJump(String label) {
        calculateDimensions();
        saveQuietly();
        flash.show(label);
    }

    private void adjustScale(float amount) {
        client.hudHistory().remember(client.hudLayout());
        for (HudElement element : selection()) {
            element.setScale(Math.max(0.50F, Math.min(2.50F, element.scale() + amount)));
        }
        calculateDimensions();
    }

    private void adjustOpacity(float amount) {
        client.hudHistory().remember(client.hudLayout());
        for (HudElement element : selection()) {
            element.setOpacity(Math.max(0.10F, Math.min(1.0F, element.opacity() + amount)));
        }
    }

    /** Headless test / visual-debug hook: opens the first element's options page. */
    public void debugSelectFirst() {
        List<HudRegistry.Descriptor> descriptors = client.hudRegistry().all();
        if (!descriptors.isEmpty()) {
            select(client.hudLayout().get(descriptors.get(0).id()));
        }
    }

    /* ── the inspector's geometry ───────────────────────────────────────── */

    private float panelW() {
        return Math.min(PANEL_W, Math.max(180.0F, this.width * 0.42F));
    }

    private float panelX() {
        return Math.max(PANEL_MARGIN, this.width - panelW() - PANEL_MARGIN);
    }

    private float panelY() {
        return PANEL_MARGIN;
    }

    private float panelH() {
        return this.height - PANEL_MARGIN * 2.0F;
    }

    /** The exact height of the selected element's options, from the schema's own rows. */
    /** The page under the header: the element list, or the selected element's options. */
    private boolean propertiesPage() {
        return selectedElement != null;
    }

    /** The properties page's back button. */
    private Rect backRect() {
        return new Rect(panelX() + HEADER_ACTION_X, panelY() + HEADER_ACTION_TOP,
            ACTION_SIZE, ACTION_SIZE);
    }

    private float listHeight() {
        return Math.max(0.0F, panelH() - HEADER_H - PANEL_PAD);
    }

    private Rect listRect() {
        return new Rect(panelX() + PANEL_PAD, panelY() + HEADER_H,
            panelW() - PANEL_PAD * 2.0F, listHeight());
    }

    private float propertiesTop() {
        return panelY() + HEADER_H;
    }

    private float propertiesBodyHeight() {
        return Math.max(0.0F, panelH() - HEADER_H - PANEL_PAD);
    }

    private boolean insidePanel(double mx, double my) {
        return mx >= panelX() && mx < panelX() + panelW()
            && my >= panelY() && my < panelY() + panelH();
    }

    private float maxListScroll() {
        float content = client.hudRegistry().size() * LIST_ROW_H;
        return Math.max(0.0F, content - listRect().h);
    }

    private void scrollList(int wheel) {
        listScroll = Math.max(0.0F, Math.min(maxListScroll(), listScroll - wheel * LIST_SCROLL_STEP));
    }

    /** @return the index of the list row under the cursor, or -1. */
    private int listIndexAt(double mx, double my) {
        Rect list = listRect();
        if (!list.contains(mx, my)) {
            return -1;
        }
        int index = (int) ((my - list.y + listScroll) / LIST_ROW_H);
        return index >= 0 && index < client.hudRegistry().size() ? index : -1;
    }

    /* ── rendering ──────────────────────────────────────────────────────── */

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        if (!dimensionsCalculated) {
            dimensionsCalculated = true;
            calculateDimensions();
        }
        panel.update(mouseX, org.lwjgl.input.Mouse.isButtonDown(0));
        UiTheme.apply(client.theme().palette());
        int w = this.width;
        int h = this.height;

        // Dim backdrop so the grid and guides read over any world.
        net.minecraft.client.renderer.Tessellator tessellator = net.minecraft.client.renderer.Tessellator.getInstance();
        net.minecraft.client.renderer.WorldRenderer wr = tessellator.getWorldRenderer();
        GL11.glPushAttrib(GL11.GL_ALL_ATTRIB_BITS);
        net.minecraft.client.renderer.GlStateManager.enableBlend();
        net.minecraft.client.renderer.GlStateManager.disableTexture2D();
        net.minecraft.client.renderer.GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
        wr.begin(7, net.minecraft.client.renderer.vertex.DefaultVertexFormats.POSITION_COLOR);
        wr.pos(0, h, 0).color(0, 0, 0, 110).endVertex();
        wr.pos(w, h, 0).color(0, 0, 0, 110).endVertex();
        wr.pos(w, 0, 0).color(0, 0, 0, 110).endVertex();
        wr.pos(0, 0, 0).color(0, 0, 0, 110).endVertex();
        tessellator.draw();
        GL11.glPopAttrib();

        UiCanvas.beginRaw();
        try {
            drawGrid(w, h);
            renderer().renderForEditor();

            if (draggingElement != null) {
                updateDraggingPosition(mouseX, mouseY);
            } else {
                snapLinesVertical.clear();
                snapLinesHorizontal.clear();
                lastSnappedElement = null;
            }

            int guide = UiTheme.withAlpha(UiTheme.accent(), 200);
            int guideFade = UiTheme.withAlpha(UiTheme.accent(), 0);
            for (int xLine : snapLinesVertical) {
                UiCanvas.gradientRoundRect(xLine, 0, 1, h, 0, guide, guideFade);
            }
            for (int yLine : snapLinesHorizontal) {
                UiCanvas.roundRect(0, yLine, w, 1, 0, guide);
            }

            for (HudElement element : client.hudLayout().elements()) {
                drawElementBox(element, mouseX, mouseY);
            }

            drawInspector(mouseX, mouseY);
            drawHelpBar(w, h);
        } finally {
            UiCanvas.end();
        }
    }

    private void drawElementBox(HudElement element, int mouseX, int mouseY) {
        Dimension dim = elementDimensions.get(element.id());
        if (dim == null) {
            return;
        }
        boolean enabled = renderer().enabled(element.id());
        int x1 = element.x() - 2;
        int y1 = element.y() - 2;
        int x2 = element.x() + dim.width + 2;
        int y2 = element.y() + dim.height + 2;

        int boxColor = enabled
            ? UiTheme.withAlpha(UiTheme.text(), 70)
            : UiTheme.withAlpha(UiTheme.textFaint(), 90);
        if (selectedIds.contains(element.id()) || element == draggingElement) {
            boxColor = UiTheme.accent();
        } else if (mouseX >= x1 && mouseX <= x2 && mouseY >= y1 && mouseY <= y2) {
            boxColor = enabled
                ? UiTheme.withAlpha(UiTheme.text(), 150) : UiTheme.withAlpha(UiTheme.textFaint(), 170);
        }
        UiCanvas.roundRect(x1, y1, x2 - x1, y2 - y1, 3.0F, UiTheme.withAlpha(boxColor, 40));
        UiCanvas.outline(x1, y1, x2 - x1, y2 - y1, 3.0F, boxColor, 1.0F);
        if (element == selectedElement) {
            drawHandle(x1, y1);
            drawHandle(x2 - 3, y1);
            drawHandle(x1, y2 - 3);
            drawHandle(x2 - 3, y2 - 3);
        }
    }

    private void drawHandle(int x, int y) {
        UiCanvas.roundRect(x - 1, y - 1, 5, 5, 1.5F, UiTheme.accent());
    }

    private void drawGrid(int w, int h) {
        int snap = 16;
        for (int x = 0; x < w; x += snap) {
            UiCanvas.roundRect(x, 0, 1, h, 0, UiTheme.withAlpha(UiTheme.text(), 10));
        }
        for (int y = 0; y < h; y += snap) {
            UiCanvas.roundRect(0, y, w, 1, 0, UiTheme.withAlpha(UiTheme.text(), 10));
        }
    }

    private void drawInspector(int mouseX, int mouseY) {
        float px = panelX();
        float py = panelY();
        float pw = panelW();
        float ph = panelH();

        UiCanvas.roundRect(px, py, pw, ph, PANEL_RADIUS,
            UiTheme.withAlpha(UiTheme.sheet(), PANEL_ALPHA));
        UiCanvas.gradientRoundRect(px + 2.0F, py, pw - 4.0F, 2.0F, 1.0F,
            UiTheme.accent(), UiTheme.accentDeep());

        if (propertiesPage()) {
            drawPropertiesPage(mouseX, mouseY);
        } else {
            drawListPage(mouseX, mouseY);
        }

        String status = flash.message();
        if (status != null) {
            AetherFont.drawRight(6.8F, Face.MEDIUM, status, px + pw - PANEL_PAD,
                py + ph - STATUS_BOTTOM, UiTheme.textFaint());
        }
    }

    /** The header shared by both pages: an optional back chevron, a title, and one action. */
    private void drawHeader(String title, String subtitle, boolean back, char action, double mx, double my) {
        float px = panelX();
        float py = panelY();
        if (back) {
            Rect rect = backRect();
            AetherFont.drawIcon(UiIcon.CHEVRON_LEFT, ACTION_GLYPH, rect.x + 1.0F,
                rect.y + ACTION_GLYPH_TOP + 1.0F,
                rect.contains(mx, my) ? UiTheme.text() : UiTheme.textSoft());
            AetherFont.draw(TITLE_SIZE, FACE,
                UiText.trim(TITLE_SIZE, FACE, title, panelW() - 90.0F),
                px + HEADER_TEXT_X, py + TITLE_TOP, UiTheme.text());
        } else {
            AetherFont.draw(TITLE_SIZE, FACE, title, px + PANEL_PAD, py + TITLE_TOP, UiTheme.text());
        }
        AetherFont.draw(SUBTITLE_SIZE, subtitle, px + (back ? HEADER_TEXT_X : PANEL_PAD),
            py + SUBTITLE_TOP, UiTheme.textFaint());

        Rect action2 = HeaderActions.slot(px, py, panelW(), 0);
        AetherFont.drawIcon(action, ACTION_GLYPH, action2.x, action2.y + ACTION_GLYPH_TOP,
            action2.contains(mx, my) ? UiTheme.text() : UiTheme.textSoft());
    }

    private void drawListPage(int mouseX, int mouseY) {
        int count = client.hudRegistry().size();
        drawHeader("HUD", count + (count == 1 ? " element" : " elements"), false, UiIcon.REFRESH,
            mouseX, mouseY);

        Rect list = listRect();
        UiCanvas.scissor(list.x, list.y, list.w, list.h);
        try {
            List<HudRegistry.Descriptor> descriptors = client.hudRegistry().all();
            for (int i = 0; i < descriptors.size(); i++) {
                HudRegistry.Descriptor descriptor = descriptors.get(i);
                Rect row = new Rect(list.x, list.y + i * LIST_ROW_H - listScroll,
                    list.w, LIST_ROW_H - LIST_ROW_GAP);
                // Only whole rows draw: the scissor clips shapes but not every text path.
                if (row.y < list.y - 0.5F || row.bottom() > list.y + list.h + 0.5F) {
                    continue;
                }
                boolean hot = row.contains(mouseX, mouseY);
                if (hot) {
                    UiCanvas.roundRect(row.x, row.y, row.w, row.h, 4.0F,
                        UiTheme.withAlpha(UiTheme.card(), LIST_ALPHA));
                }
                AetherFont.draw(LIST_TEXT, FACE,
                    UiText.trim(LIST_TEXT, FACE, descriptor.name(), row.w - LIST_PAD * 3.0F),
                    row.x + LIST_PAD, row.y + (row.h - AetherFont.height(LIST_TEXT)) / 2.0F,
                    hot ? UiTheme.text() : UiTheme.textSoft());
                boolean enabled = renderer().enabled(descriptor.id());
                UiCanvas.circle(row.x + row.w - LIST_PAD, row.y + row.h / 2.0F, LIST_DOT,
                    enabled ? UiTheme.accent() : UiTheme.withAlpha(UiTheme.textFaint(), 140));
            }
        } finally {
            UiCanvas.clearScissor();
        }
    }

    private void drawPropertiesPage(int mouseX, int mouseY) {
        HudElement element = selectedElement;
        ConfigSchema schema = schemaFor(element);
        String subtitle = selectedIds.size() > 1
            ? selectedIds.size() + " elements selected"
            : "Drag it on the canvas, or edit it here.";
        drawHeader(schema.name(), subtitle, true, UiIcon.REFRESH, mouseX, mouseY);

        float bodyTop = propertiesTop();
        float bodyH = propertiesBodyHeight();
        sync(schema, element);
        OptionPanel.Layout layout = panel.layout(schema, panelX(), bodyTop, panelW());
        UiCanvas.scissor(panelX() + 1.0F, bodyTop, panelW() - 2.0F, bodyH);
        try {
            panel.draw(schema, layout, bodyTop, bodyH, mouseX, mouseY);
        } finally {
            UiCanvas.clearScissor();
        }
    }

    private void drawHelpBar(int w, int h) {
        String help = "[Drag] Move  |  [Shift+Click] Multi-select  |  [Scroll] Scale  |  "
            + "[Shift+Scroll] Opacity  |  [Ctrl+Z] Undo  |  [R] Reset  |  [ESC] Save & Exit";
        int textW = AetherFont.width(8.0F, help);
        float barX = Math.max(8.0F, (w - textW - 16) / 2.0F);
        UiCanvas.roundRect(barX, h - 28, textW + 16, 20, 6.0F, UiTheme.withAlpha(0x101116, 235));
        AetherFont.draw(8.0F, help, barX + 8.0F, h - 24, UiTheme.accent());
    }

    /* ── dragging and snapping ──────────────────────────────────────────── */

    private void updateDraggingPosition(int mouseX, int mouseY) {
        if (draggingElement == lastSnappedElement && mouseX == lastSnapMouseX && mouseY == lastSnapMouseY) {
            return;
        }
        lastSnappedElement = draggingElement;
        lastSnapMouseX = mouseX;
        lastSnapMouseY = mouseY;
        snapLinesVertical.clear();
        snapLinesHorizontal.clear();

        int targetX = mouseX - dragOffsetX;
        int targetY = mouseY - dragOffsetY;
        Dimension targetDim = elementDimensions.get(draggingElement.id());
        int targetW = targetDim != null ? targetDim.width : 50;
        int targetH = targetDim != null ? targetDim.height : 12;
        int snappedX = targetX;
        int snappedY = targetY;
        int w = this.width;
        int h = this.height;
        int centerX = w / 2;
        int centerY = h / 2;

        if (Math.abs(targetX) < SNAP_THRESHOLD) {
            snappedX = 0;
            snapLinesVertical.add(0);
        } else if (Math.abs((targetX + targetW) - w) < SNAP_THRESHOLD) {
            snappedX = w - targetW;
            snapLinesVertical.add(w - 1);
        } else if (Math.abs((targetX + targetW / 2) - centerX) < SNAP_THRESHOLD) {
            snappedX = centerX - targetW / 2;
            snapLinesVertical.add(centerX);
        }
        if (Math.abs(targetY) < SNAP_THRESHOLD) {
            snappedY = 0;
            snapLinesHorizontal.add(0);
        } else if (Math.abs((targetY + targetH) - h) < SNAP_THRESHOLD) {
            snappedY = h - targetH;
            snapLinesHorizontal.add(h - 1);
        } else if (Math.abs((targetY + targetH / 2) - centerY) < SNAP_THRESHOLD) {
            snappedY = centerY - targetH / 2;
            snapLinesHorizontal.add(centerY);
        }

        for (HudElement other : client.hudLayout().elements()) {
            if (other == draggingElement || !renderer().enabled(other.id())) {
                continue;
            }
            Dimension otherDim = elementDimensions.get(other.id());
            if (otherDim == null) {
                continue;
            }
            int ox = other.x();
            int oy = other.y();
            int ow = otherDim.width;
            int oh = otherDim.height;
            if (Math.abs(targetX - ox) < SNAP_THRESHOLD) {
                snappedX = ox;
                snapLinesVertical.add(ox);
            } else if (Math.abs((targetX + targetW) - (ox + ow)) < SNAP_THRESHOLD) {
                snappedX = ox + ow - targetW;
                snapLinesVertical.add(ox + ow);
            } else if (Math.abs(targetX - (ox + ow)) < SNAP_THRESHOLD) {
                snappedX = ox + ow;
                snapLinesVertical.add(ox + ow);
            }
            if (Math.abs(targetY - oy) < SNAP_THRESHOLD) {
                snappedY = oy;
                snapLinesHorizontal.add(oy);
            } else if (Math.abs((targetY + targetH) - (oy + oh)) < SNAP_THRESHOLD) {
                snappedY = oy + oh - targetH;
                snapLinesHorizontal.add(oy + oh);
            } else if (Math.abs(targetY - (oy + oh)) < SNAP_THRESHOLD) {
                snappedY = oy + oh;
                snapLinesHorizontal.add(oy + oh);
            }
        }
        int[] primary = dragOrigins.get(draggingElement.id());
        int deltaX = primary == null ? 0 : snappedX - primary[0];
        int deltaY = primary == null ? 0 : snappedY - primary[1];
        for (Map.Entry<String, int[]> origin : dragOrigins.entrySet()) {
            HudElement moved = client.hudLayout().find(origin.getKey());
            if (moved != null) {
                moved.moveTo(origin.getValue()[0] + deltaX, origin.getValue()[1] + deltaY);
            }
        }
    }

    /* ── input ──────────────────────────────────────────────────────────── */

    @Override
    protected void mouseClicked(int mouseX, int mouseY, int button) throws IOException {
        if (insidePanel(mouseX, mouseY)) {
            clickInspector(mouseX, mouseY);
            return;
        }
        if (button != 0) {
            return;
        }
        for (HudElement element : client.hudLayout().elements()) {
            Dimension dim = elementDimensions.get(element.id());
            if (dim == null) {
                continue;
            }
            if (mouseX >= element.x() - 2 && mouseX <= element.x() + dim.width + 2
                && mouseY >= element.y() - 2 && mouseY <= element.y() + dim.height + 2) {
                if (isShiftKeyDown()) {
                    toggleSelection(element);
                    return;
                }
                if (!selectedIds.contains(element.id())) {
                    select(element);
                }
                beginDrag(element, mouseX, mouseY);
                return;
            }
        }
        select(null);
    }

    private void clickInspector(int mouseX, int mouseY) {
        Rect action = HeaderActions.slot(panelX(), panelY(), panelW(), 0);
        if (action.contains(mouseX, mouseY)) {
            if (propertiesPage()) {
                resetSelected();
            } else {
                resetAll();
            }
            return;
        }
        if (!propertiesPage()) {
            int index = listIndexAt(mouseX, mouseY);
            if (index >= 0) {
                select(client.hudLayout().get(client.hudRegistry().all().get(index).id()));
            }
            return;
        }
        if (backRect().contains(mouseX, mouseY)) {
            select(null);
            return;
        }
        HudElement element = selectedElement;
        ConfigSchema schema = schemaFor(element);
        sync(schema, element);
        float bodyTop = propertiesTop();
        OptionPanel.Layout layout = panel.layout(schema, panelX(), bodyTop, panelW());
        client.hudHistory().remember(client.hudLayout());
        panel.click(schema, layout, bodyTop, propertiesBodyHeight(), mouseX, mouseY, 0);
    }

    private void resetSelected() {
        HudElement element = selectedElement;
        if (element == null) {
            return;
        }
        client.hudHistory().remember(client.hudLayout());
        client.hudRegistry().reset(client.hudLayout(), element.id());
        calculateDimensions();
        saveQuietly();
        flash.show("Reset " + schemaFor(element).name());
    }

    private void resetAll() {
        client.hudHistory().remember(client.hudLayout());
        int count = client.hudRegistry().resetAll(client.hudLayout());
        calculateDimensions();
        saveQuietly();
        flash.show(count + (count == 1 ? " element reset" : " elements reset"));
    }

    @Override
    protected void mouseClickMove(int mouseX, int mouseY, int button, long timeSinceLastClick) {
        if (draggingElement != null) {
            updateDraggingPosition(mouseX, mouseY);
        }
    }

    @Override
    public void handleMouseInput() throws IOException {
        super.handleMouseInput();
        int wheel = org.lwjgl.input.Mouse.getEventDWheel();
        if (wheel == 0) {
            return;
        }
        int mouseX = org.lwjgl.input.Mouse.getX() * this.width / Math.max(1, Minecraft.getMinecraft().displayWidth);
        int mouseY = this.height - org.lwjgl.input.Mouse.getY() * this.height / Math.max(1, Minecraft.getMinecraft().displayHeight) - 1;
        if (insidePanel(mouseX, mouseY)) {
            if (!propertiesPage()) {
                scrollList(wheel);
            }
            return;
        }
        HudElement target = selectedElement;
        if (target == null) {
            for (HudElement element : client.hudLayout().elements()) {
                if (!renderer().enabled(element.id())) {
                    continue;
                }
                Dimension dim = elementDimensions.get(element.id());
                if (dim != null && mouseX >= element.x() && mouseX <= element.x() + dim.width
                    && mouseY >= element.y() && mouseY <= element.y() + dim.height) {
                    target = element;
                    break;
                }
            }
        }
        if (target == null) {
            return;
        }
        client.hudHistory().remember(client.hudLayout());
        List<HudElement> affected;
        if (selectedIds.contains(target.id())) {
            affected = selection();
        } else {
            affected = new ArrayList<HudElement>();
            affected.add(target);
        }
        float amount = wheel > 0 ? 0.05F : -0.05F;
        if (isShiftKeyDown()) {
            for (HudElement element : affected) {
                element.setOpacity(Math.max(0.10F, Math.min(1.0F, element.opacity() + amount)));
            }
        } else {
            for (HudElement element : affected) {
                element.setScale(Math.max(0.50F, Math.min(2.50F, element.scale() + amount)));
            }
            calculateDimensions();
        }
    }

    @Override
    protected void mouseReleased(int mouseX, int mouseY, int state) {
        panel.release(mouseX);
        if (draggingElement != null) {
            draggingElement = null;
            dragOrigins.clear();
            saveQuietly();
        }
    }

    @Override
    protected void keyTyped(char typedChar, int keyCode) throws IOException {
        if (keyCode == 1) { // ESC saves and exits
            saveQuietly();
            Minecraft.getMinecraft().displayGuiScreen(null);
            return;
        }
        if (isCtrlKeyDown() && keyCode == KEY_Z) {
            if (isShiftKeyDown()) {
                redoEdit();
            } else {
                undoEdit();
            }
            return;
        }
        if (isCtrlKeyDown() && keyCode == KEY_Y) {
            redoEdit();
            return;
        }
        HudElement element = selectedElement;
        if (element != null && panel.key(schemaFor(element), typedChar, keyCode)) {
            return;
        }
        if (element == null) {
            return;
        }
        if (keyCode == KEY_R) {
            resetSelected();
        } else if (keyCode == KEY_EQUALS) {
            adjustScale(0.05F);
        } else if (keyCode == KEY_MINUS) {
            adjustScale(-0.05F);
        } else if (keyCode == KEY_LBRACKET) {
            adjustOpacity(-0.05F);
        }
    }

    @Override
    public void onGuiClosed() {
        saveQuietly();
    }

    private void saveQuietly() {
        try {
            client.save();
        } catch (Exception ignored) {
        }
    }
}
