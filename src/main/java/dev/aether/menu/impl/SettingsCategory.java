package dev.aether.menu.impl;

import java.util.Locale;

import dev.aether.config.ConfigSchema;
import dev.aether.config.property.Property;
import dev.aether.forge189.ForgeVideoSettings;
import dev.aether.forge189.font.AetherFontManager.Face;
import dev.aether.gui.AetherFont;
import dev.aether.gui.UiText;
import dev.aether.menu.AetherMenuScreen;
import dev.aether.menu.MenuCategory;
import dev.aether.menu.comp.Flash;
import dev.aether.menu.comp.HeaderActions;
import dev.aether.menu.comp.OptionPanel;
import dev.aether.ui.Rect;
import dev.aether.ui.UiCanvas;
import dev.aether.ui.UiIcon;
import dev.aether.ui.UiTheme;
import dev.aether.video.VideoOptions;
import dev.aether.video.VideoSettings;

/**
 * The Settings category: Aether's own client-wide options, rendered by the same {@link OptionPanel}
 * the module page uses. The rows come from the client {@link ConfigSchema} - General and Rendering
 * sections, the renderer choice, the persisted preferences and the worn theme - so a client option
 * that exists in the model appears here without a second table, and the Appearance page's swatches
 * and this page's theme choice are the same value.
 * <p>
 * Below the options sit the two actions that belong to the file rather than to a setting: write the
 * configuration now, and open the folder that holds it.
 */
public final class SettingsCategory extends MenuCategory {

    private static final Face FACE = Face.MEDIUM;
    /** The summary strip above the options: the schema's name and its change count. */
    private static final float SUMMARY_H = 34.0F;
    private static final float SUMMARY_PAD = 10.0F;
    private static final float SUMMARY_LABEL_TOP = 6.0F;
    private static final float SUMMARY_TEXT_TOP = 17.0F;
    /** How far the summary line runs short of the header buttons. */
    private static final float SUMMARY_TEXT_RIGHT = 130.0F;
    /** Room under the last row so the page can scroll clear of the clip edge. */
    private static final float PAGE_TAIL = 26.0F;
    /** The actions below the options: three rows under their own section header. */
    private static final int ACTION_ROWS = 3;
    private static final float ACTION_ICON_X = 5.0F;
    private static final float ACTION_TEXT_X = 22.0F;
    private static final float ACTION_TITLE_TOP = 5.0F;
    private static final float ACTION_DESC_TOP = 18.0F;
    private static final float ACTION_CHEVRON_RIGHT = 14.0F;
    private static final float ACTION_ICON = 10.0F;
    private static final float ACTION_ICON_TOP = 6.0F;
    private static final int ACTION_ALPHA = 200;
    private static final float ACTION_TITLE = 9.0F;
    private static final float SUMMARY_LABEL = 7.0F;
    private static final float ACTION_DESC = 6.8F;
    private static final float STATUS_BOTTOM = 16.0F;
    private static final long STATUS_MS = 6000L;

    /** The header buttons, right to left. */
    private enum Action {
        RESET(UiIcon.REFRESH),
        FOLDER(UiIcon.FOLDER),
        SAVE(UiIcon.CHECK);

        private final char icon;

        Action(char icon) {
            this.icon = icon;
        }
    }

    private final OptionPanel panel = new OptionPanel(new OptionPanel.Binding() {
        public void write(Property property, Object value) {
            client.setClientProperty(property.id(), value);
        }

        public void reset(Property property) {
            client.setClientProperty(property.id(), property.defaultValue());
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
    }, "This build has no client options.");

    /** Which page of this category is showing: the client options, or the game's video options. */
    private enum Scene {
        OPTIONS, VIDEO
    }

    private final Flash flash = new Flash(STATUS_MS);
    private final OptionPanel videoPanel = new OptionPanel(new OptionPanel.Binding() {
        public void write(Property property, Object value) {
            VideoOptions.apply(videoSettings(), client.modules(), property.id(), value);
        }

        public void reset(Property property) {
            VideoOptions.apply(videoSettings(), client.modules(), property.id(),
                property.defaultValue());
        }

        public void save() {
            videoSettings().save();
        }

        public void notice(String message) {
            flash.show(message);
        }

        public void beginKeyCapture() {
        }

        public void endKeyCapture() {
        }
    }, "No video options available.");

    private Scene scene = Scene.OPTIONS;
    private VideoSettings video;
    private ConfigSchema videoSchema;

    public SettingsCategory(AetherMenuScreen screen, dev.aether.AetherClient client) {
        super(screen, client);
    }

    @Override
    public String title() {
        return scene == Scene.VIDEO ? "Video" : "Settings";
    }

    private ConfigSchema schema() {
        return client.clientSchema();
    }

    /** The game's own options, reached through the Forge adapter. */
    private VideoSettings videoSettings() {
        if (video == null) {
            video = new ForgeVideoSettings();
        }
        return video;
    }

    /** The video rows, built once: their labels, bounds and choice lists never change at runtime. */
    private ConfigSchema videoSchema() {
        if (videoSchema == null) {
            videoSchema = VideoOptions.schema(client.modules());
        }
        return videoSchema;
    }

    private void openVideo() {
        scene = Scene.VIDEO;
        scroll = 0.0F;
        scrollTarget = 0.0F;
    }

    private void closeVideo() {
        videoSettings().save();
        scene = Scene.OPTIONS;
        scroll = 0.0F;
        scrollTarget = 0.0F;
    }

    /* ── drawing ────────────────────────────────────────────────────────── */

    @Override
    public void draw(double mx, double my) {
        if (scene == Scene.VIDEO) {
            drawVideo(mx, my);
            return;
        }
        ConfigSchema schema = schema();
        float px = innerX();
        float pw = innerW();
        float top = contentY() + 8.0F - scroll;

        OptionPanel.Layout layout = panel.layout(schema, px, top + SUMMARY_H, pw);
        float actionsTop = top + SUMMARY_H + layout.height;
        setContentHeight(layout.height + SUMMARY_H + OptionPanel.SECTION_H
            + ACTION_ROWS * OptionPanel.ROW_H + PAGE_TAIL);

        clipContent();
        try {
            drawSummary(schema, px, top, pw, mx, my);
            panel.draw(schema, layout, contentY(), contentH(), mx, my);
            drawActions(px, actionsTop, pw, mx, my);
        } finally {
            UiCanvas.clearScissor();
        }

        String status = flash.message();
        if (status != null) {
            AetherFont.draw(ACTION_TITLE, status, px, contentY() + contentH() - STATUS_BOTTOM,
                UiTheme.textSoft());
        }
    }

    /** The video page: the same panel grammar, reading the game's live values every frame. */
    private void drawVideo(double mx, double my) {
        ConfigSchema schema = videoSchema();
        VideoOptions.sync(schema, videoSettings(), client.modules());

        float px = innerX();
        float pw = innerW();
        float top = contentY() + 8.0F - scroll;
        OptionPanel.Layout layout = videoPanel.layout(schema, px, top + SUMMARY_H, pw);
        setContentHeight(layout.height + SUMMARY_H + PAGE_TAIL);

        clipContent();
        try {
            drawSummary(schema, px, top, pw, mx, my);
            videoPanel.draw(schema, layout, contentY(), contentH(), mx, my);
        } finally {
            UiCanvas.clearScissor();
        }

        String status = flash.message();
        if (status != null) {
            AetherFont.draw(ACTION_TITLE, status, px, contentY() + contentH() - STATUS_BOTTOM,
                UiTheme.textSoft());
        }
    }

    private void drawSummary(ConfigSchema schema, float px, float top, float pw, double mx, double my) {
        AetherFont.draw(SUMMARY_LABEL, FACE, schema.name().toUpperCase(Locale.ENGLISH),
            px + SUMMARY_PAD, top + SUMMARY_LABEL_TOP, UiTheme.textFaint());
        int modified = schema.modifiedCount();
        String line = schema.description() + (modified == 0 ? "" : "  ·  " + modified + " changed");
        AetherFont.draw(SUMMARY_LABEL, UiText.trim(SUMMARY_LABEL, line, pw - SUMMARY_TEXT_RIGHT),
            px + SUMMARY_PAD, top + SUMMARY_TEXT_TOP, UiTheme.textFaint());

        for (Action action : Action.values()) {
            Rect rect = actionRect(px, top, pw, action);
            boolean active = action == Action.RESET && modified > 0;
            AetherFont.drawIcon(action.icon, 11.0F, rect.x, rect.y + 4.0F,
                active ? UiTheme.accent() : rect.contains(mx, my) ? UiTheme.text() : UiTheme.textSoft());
        }
    }

    /** Header button box, right to left in {@link Action} order. */
    private static Rect actionRect(float px, float top, float pw, Action action) {
        return HeaderActions.slot(px, top, pw, action.ordinal());
    }

    private void drawActions(float px, float top, float pw, double mx, double my) {
        OptionPanel.section(px, top, pw, "Actions");

        float y = top + OptionPanel.SECTION_H;
        drawActionRow(px, y, pw, UiIcon.REFRESH, "Save configuration",
            "Write every module, theme and profile now.", mx, my);
        y += OptionPanel.ROW_H;
        drawActionRow(px, y, pw, UiIcon.OPEN_FOLDER, "Open config folder",
            "The folder holding client.json.", mx, my);
        y += OptionPanel.ROW_H;
        drawActionRow(px, y, pw, UiIcon.GEAR, "Video settings",
            "Render distance, particles, clouds and the frame cap.", mx, my);
    }

    private void drawActionRow(float px, float y, float pw, char icon, String title, String description,
                               double mx, double my) {
        Rect row = actionRow(px, y, pw);
        boolean hot = row.contains(mx, my);
        UiCanvas.roundRect(row.x, row.y, row.w, row.h, OptionPanel.ROW_RADIUS,
            UiTheme.withAlpha(UiTheme.card(), hot ? 255 : ACTION_ALPHA));
        AetherFont.drawIcon(icon, ACTION_ICON, row.x + ACTION_ICON_X, row.y + ACTION_ICON_TOP,
            UiTheme.textSoft());
        AetherFont.draw(ACTION_TITLE, FACE, title, row.x + ACTION_TEXT_X, row.y + ACTION_TITLE_TOP,
            UiTheme.text());
        AetherFont.draw(ACTION_DESC, description, row.x + ACTION_TEXT_X, row.y + ACTION_DESC_TOP,
            UiTheme.textFaint());
        AetherFont.drawIcon(UiIcon.CHEVRON_RIGHT, ACTION_ICON, row.x + row.w - ACTION_CHEVRON_RIGHT,
            row.y + ACTION_ICON_TOP, hot ? UiTheme.text() : UiTheme.textFaint());
    }

    private static Rect actionRow(float px, float y, float pw) {
        return new Rect(px + OptionPanel.ROW_INSET, y, pw - OptionPanel.ROW_INSET * 2.0F,
            OptionPanel.ROW_H - 2.0F);
    }

    /* ── input ──────────────────────────────────────────────────────────── */

    @Override
    public boolean click(double mx, double my, int button) {
        if (button != 0) {
            return true;
        }
        if (scene == Scene.VIDEO) {
            return clickVideo(mx, my, button);
        }
        ConfigSchema schema = schema();
        float px = innerX();
        float pw = innerW();
        float top = contentY() + 8.0F - scroll;

        for (Action action : Action.values()) {
            if (actionRect(px, top, pw, action).contains(mx, my)) {
                runAction(action);
                return true;
            }
        }

        OptionPanel.Layout layout = panel.layout(schema, px, top + SUMMARY_H, pw);
        if (panel.click(schema, layout, contentY(), contentH(), mx, my, button)) {
            return true;
        }

        float actionsTop = top + SUMMARY_H + layout.height + OptionPanel.SECTION_H;
        if (actionRow(px, actionsTop, pw).contains(mx, my)) {
            saveQuietly();
            flash.show("Configuration saved.");
            return true;
        }
        if (actionRow(px, actionsTop + OptionPanel.ROW_H, pw).contains(mx, my)) {
            openConfigFolder();
            return true;
        }
        if (actionRow(px, actionsTop + OptionPanel.ROW_H * 2.0F, pw).contains(mx, my)) {
            openVideo();
            return true;
        }
        return true;
    }

    private boolean clickVideo(double mx, double my, int button) {
        ConfigSchema schema = videoSchema();
        VideoOptions.sync(schema, videoSettings(), client.modules());
        float px = innerX();
        float pw = innerW();
        float top = contentY() + 8.0F - scroll;

        for (Action action : Action.values()) {
            if (actionRect(px, top, pw, action).contains(mx, my)) {
                runAction(action);
                return true;
            }
        }
        OptionPanel.Layout layout = videoPanel.layout(schema, px, top + SUMMARY_H, pw);
        videoPanel.click(schema, layout, contentY(), contentH(), mx, my, button);
        return true;
    }

    private void runAction(Action action) {
        switch (action) {
            case RESET: {
                int reset = scene == Scene.VIDEO ? resetVideo() : resetAll();
                if (scene == Scene.VIDEO) {
                    videoSettings().save();
                } else {
                    saveQuietly();
                }
                flash.show(reset == 0 ? "Nothing to reset" : "Reset " + reset + " options");
                break;
            }
            case FOLDER:
                openConfigFolder();
                break;
            case SAVE:
                if (scene == Scene.VIDEO) {
                    videoSettings().save();
                    flash.show("Video settings saved.");
                } else {
                    saveQuietly();
                    flash.show("Configuration saved.");
                }
                break;
            default:
                break;
        }
    }

    /** Puts every client option back to the value its schema declares. @return how many changed. */
    private int resetAll() {
        int reset = 0;
        for (Property property : schema().all()) {
            if (property.isDefault()) {
                continue;
            }
            try {
                client.setClientProperty(property.id(), property.defaultValue());
                reset++;
            } catch (IllegalArgumentException ignored) {
                // A value the owner cannot accept is left alone rather than forced.
            }
        }
        return reset;
    }

    /** Puts every video row back to the value its schema declares. @return how many changed. */
    private int resetVideo() {
        ConfigSchema schema = videoSchema();
        VideoOptions.sync(schema, videoSettings(), client.modules());
        int reset = 0;
        for (Property property : schema.all()) {
            if (property.isDefault()) {
                continue;
            }
            VideoOptions.apply(videoSettings(), client.modules(), property.id(),
                property.defaultValue());
            reset++;
        }
        return reset;
    }

    private void openConfigFolder() {
        try {
            java.awt.Desktop.getDesktop().open(client.configFile().getParent().toFile());
        } catch (Exception failed) {
            flash.show("Could not open the folder.");
        }
    }

    @Override
    public boolean key(char typedChar, int keyCode) {
        return scene == Scene.VIDEO
            ? videoPanel.key(videoSchema(), typedChar, keyCode)
            : panel.key(schema(), typedChar, keyCode);
    }

    @Override
    public void release(double mx, double my, int button) {
        if (scene == Scene.VIDEO) {
            videoPanel.release(mx);
            return;
        }
        panel.release(mx);
    }

    @Override
    public boolean capturesKeyboard() {
        return scene == Scene.VIDEO ? videoPanel.capturesKeyboard() : panel.capturesKeyboard();
    }

    @Override
    public boolean stepBack() {
        if (scene == Scene.VIDEO) {
            if (videoPanel.stepBack()) {
                return true;
            }
            closeVideo();
            return true;
        }
        return panel.stepBack();
    }

    @Override
    public void dispose() {
        panel.dispose();
        videoPanel.dispose();
    }
}
