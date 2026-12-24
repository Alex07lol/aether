package dev.aether.menu.impl;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

import dev.aether.config.ProfileStore;
import dev.aether.config.ProfileTransfer;
import dev.aether.forge189.font.AetherFontManager.Face;
import dev.aether.gui.AetherFont;
import dev.aether.gui.UiText;
import dev.aether.menu.AetherMenuScreen;
import dev.aether.menu.MenuCategory;
import dev.aether.menu.comp.ChipRow;
import dev.aether.menu.comp.Flash;
import dev.aether.menu.comp.UiTextBox;
import dev.aether.ui.Rect;
import dev.aether.ui.UiCanvas;
import dev.aether.ui.UiIcon;
import dev.aether.ui.UiTheme;

/**
 * The Profiles category: one card per saved profile in the same grid the module browser uses,
 * with filter chips, a sort switch, and the favourite, duplicate, delete and apply actions on the
 * card itself.
 * <p>
 * A profile is a snapshot rather than a set of options, so the page reads it from {@link
 * ProfileStore} through the client's full-profile path ({@code saveProfile}/{@code applyProfile},
 * which carry module state, HUD geometry, the theme and the preferences) instead of inventing a
 * private settings table. The creation scene collects just a name; the snapshot is captured from
 * the live model.
 */
public final class ProfilesCategory extends MenuCategory {

    private static final Face FACE = Face.MEDIUM;

    /** The two chip rows, measured from the content top. */
    private static final float CHIP_TOP = 9.0F;
    /** Distance from the content top to the first card row (both chip rows). */
    private static final float LIST_TOP = 64.0F;
    private static final float LIST_FADE = 6.0F;

    private static final float CARD_H = 78.0F;
    private static final float CARD_GAP = 8.0F;
    private static final float CARD_RADIUS = 9.0F;
    private static final float CARD_PAD = 12.0F;
    /** The outline thickness of the add card. */
    private static final float RING = 1.2F;
    private static final int CARD_ALPHA = 235;
    /** Below this content width the grid drops to a single column. */
    private static final float TWO_COLUMN_MIN_W = 300.0F;

    /** The leading tile carrying the profile's initial. */
    private static final float TILE = 30.0F;
    private static final float TILE_RADIUS = 8.0F;
    private static final float TILE_GAP = 10.0F;
    private static final float TITLE_SIZE = 11.0F;
    private static final float TITLE_TOP = 11.0F;
    private static final float META_SIZE = 7.5F;
    private static final float META_TOP = 25.0F;
    private static final float FOOTER_SIZE = 6.5F;
    private static final float FOOTER_INSET = 18.0F;
    private static final float TEXT_RIGHT_PAD = CARD_PAD;

    /** The card actions, right to left: favourite, duplicate, delete. */
    private static final float ACTION_SIZE = 20.0F;
    private static final float ACTION_PITCH = 24.0F;
    private static final float ACTION_INSET = 7.0F;
    private static final float ACTION_GLYPH = 10.0F;
    private static final float ACTION_PAD = 8.0F;

    /** The creation scene. */
    private static final float CREATE_INSET = 6.0F;
    private static final float CREATE_RADIUS = 10.0F;
    private static final int CREATE_ALPHA = 250;
    private static final float CREATE_BACK = 18.0F;
    private static final float CREATE_BACK_INSET = 8.0F;
    private static final float CREATE_TITLE_X = 28.0F;
    private static final float CREATE_TITLE_TOP = 7.0F;
    private static final float CREATE_LABEL_TOP = 60.0F;
    private static final float CREATE_FIELD_X = 26.0F;
    private static final float CREATE_FIELD_TOP = 76.0F;
    private static final float CREATE_BUTTON_X = 180.0F;
    private static final float CREATE_BUTTON_W = 75.0F;
    private static final float CREATE_BUTTON_H = 16.0F;
    private static final float CREATE_HINT_TOP = 104.0F;
    private static final float CREATE_SLIDE = 80.0F;
    private static final float FIELD_W = 140.0F;
    private static final float FIELD_H = 16.0F;

    private static final float STATUS_BOTTOM = 14.0F;
    private static final long NOTICE_MS = 2200L;

    /** The import scene's file rows. */
    private static final float ROW_TOP = 56.0F;
    private static final float ROW_H = 22.0F;
    private static final float ROW_GAP = 3.0F;
    private static final float ROW_RADIUS = 5.0F;
    private static final float ROW_TEXT = 8.0F;
    private static final int ROW_ALPHA = 200;

    /** Which profiles the grid shows. */
    private enum Filter {
        ALL("All profiles"),
        STARRED("Starred");

        private final String label;

        Filter(String label) {
            this.label = label;
        }
    }

    /** How the grid is ordered. */
    private enum Sort {
        NAME("A to Z"),
        STARRED_FIRST("Starred first");

        private final String label;

        Sort(String label) {
            this.label = label;
        }
    }

    private final List<String> visible = new ArrayList<String>();
    private final Comparator<String> byName = new Comparator<String>() {
        public int compare(String left, String right) {
            return left.compareToIgnoreCase(right);
        }
    };
    private final Comparator<String> byStarThenName = new Comparator<String>() {
        public int compare(String left, String right) {
            boolean leftStar = client.profiles().isFavorite(left);
            boolean rightStar = client.profiles().isFavorite(right);
            if (leftStar != rightStar) {
                return leftStar ? -1 : 1;
            }
            return byName.compare(left, right);
        }
    };

    private Filter filter = Filter.ALL;
    private Sort sort = Sort.NAME;

    private final Flash flash = new Flash(NOTICE_MS);
    private final UiTextBox nameField = new UiTextBox(FIELD_W, FIELD_H, "Profile name", new Runnable() {
        public void run() {
            createProfile();
        }
    });

    /** The overlay scenes slide over the grid, like the module page's detail views. */
    private enum Scene {
        GRID, CREATE, IMPORT
    }

    private Scene scene = Scene.GRID;
    private float sceneSlide;
    private final List<Path> importFiles = new ArrayList<Path>();
    private float importScroll;

    public ProfilesCategory(AetherMenuScreen screen, dev.aether.AetherClient client) {
        super(screen, client);
        refresh();
    }

    @Override
    public String title() {
        if (scene == Scene.CREATE) {
            return "New Profile";
        }
        return scene == Scene.IMPORT ? "Import Profile" : "Profiles";
    }

    @Override
    public void onShow() {
        super.onShow();
        scene = Scene.GRID;
        sceneSlide = 0.0F;
        importFiles.clear();
        nameField.reset();
        refresh();
    }

    @Override
    public void update() {
        super.update();
        sceneSlide += ((scene == Scene.GRID ? 0.0F : 1.0F) - sceneSlide) * 0.22F;
    }

    /* ── model ──────────────────────────────────────────────────────────── */

    /** Rebuilds the visible list from the store, the filter and the sort. */
    private void refresh() {
        visible.clear();
        for (String name : client.profiles().names()) {
            if (filter == Filter.STARRED && !client.profiles().isFavorite(name)) {
                continue;
            }
            visible.add(name);
        }
        Collections.sort(visible, sort == Sort.STARRED_FIRST ? byStarThenName : byName);
        clampScroll();
    }

    private List<String> filterLabels() {
        List<String> labels = new ArrayList<String>(Filter.values().length);
        for (Filter value : Filter.values()) {
            labels.add(value == Filter.STARRED
                ? value.label + " " + starredCount() : value.label);
        }
        return labels;
    }

    private int starredCount() {
        int count = 0;
        for (String name : client.profiles().names()) {
            if (client.profiles().isFavorite(name)) {
                count++;
            }
        }
        return count;
    }

    private void apply(String name) {
        if (client.applyProfile(name)) {
            flash.show("Applied \"" + name + "\"");
            saveQuietly();
        } else {
            flash.show("Could not apply \"" + name + "\"");
        }
    }

    private void duplicate(String name) {
        String copy = client.profiles().uniqueName(name + " copy");
        if (client.profiles().duplicate(name, copy)) {
            flash.show("Copied to \"" + copy + "\"");
            saveQuietly();
            refresh();
        }
    }

    private void delete(String name) {
        if (client.profiles().delete(name)) {
            flash.show("Deleted \"" + name + "\"");
            saveQuietly();
            refresh();
        }
    }

    private void toggleFavorite(String name) {
        client.profiles().setFavorite(name, !client.profiles().isFavorite(name));
        saveQuietly();
        refresh();
    }

    private void createProfile() {
        String name = ProfileStore.sanitize(nameField.text());
        if (name.isEmpty()) {
            return;
        }
        if (client.saveProfile(name)) {
            flash.show("Saved \"" + name + "\"");
            saveQuietly();
            refresh();
        } else {
            flash.show("Could not save that profile");
        }
        nameField.reset();
        scene = Scene.GRID;
    }

    /* ── geometry ───────────────────────────────────────────────────────── */

    private int columns() {
        return innerW() >= TWO_COLUMN_MIN_W ? 2 : 1;
    }

    private float cardW() {
        int columns = columns();
        return (innerW() - CARD_GAP * (columns - 1)) / columns;
    }

    /** Slots 0 and 1 are the New and Import cards; profile {@code index} sits in slot {@code index + 2}. */
    private Rect cardRect(int slot) {
        int columns = columns();
        float w = cardW();
        return new Rect(innerX() + (slot % columns) * (w + CARD_GAP),
            contentY() + LIST_TOP - scroll + (slot / columns) * (CARD_H + CARD_GAP), w, CARD_H);
    }

    private void updateListHeight() {
        int columns = Math.max(1, columns());
        // Two utility slots (New, Import) ahead of the profiles themselves.
        int rows = (visible.size() + 2 + columns - 1) / columns;
        setContentHeight(LIST_TOP + rows * (CARD_H + CARD_GAP) + LIST_FADE);
    }

    private Rect actionRect(Rect card, int index) {
        return new Rect(card.x + card.w - CARD_PAD - ACTION_SIZE - index * ACTION_PITCH,
            card.y + card.h - ACTION_INSET - ACTION_SIZE, ACTION_SIZE, ACTION_SIZE);
    }

    private List<ChipRow.Chip> filterChips() {
        return ChipRow.layout(innerX(), contentY() + CHIP_TOP - scroll, filterLabels());
    }

    private Rect sortRect() {
        return ChipRow.switchRect(innerX(), innerW(), contentY() + CHIP_TOP - scroll, sort.label);
    }

    /** The back button on the creation scene, shared by its drawing and its click path. */
    private static Rect backRect(float px, float py) {
        return new Rect(px + CREATE_BACK_INSET, py + CREATE_BACK_INSET, CREATE_BACK, CREATE_BACK);
    }

    /* ── drawing ────────────────────────────────────────────────────────── */

    @Override
    public void draw(double mx, double my) {
        if (scene != Scene.GRID && sceneSlide > 0.001F) {
            float slide = sceneSlide * sceneSlide * (3.0F - 2.0F * sceneSlide);
            if (scene == Scene.CREATE) {
                drawCreateScene(mx, my, slide);
            } else {
                drawImportScene(mx, my, slide);
            }
        }
        if (scene == Scene.GRID || sceneSlide < 0.999F) {
            drawGrid(mx, my);
        }
    }

    private void drawGrid(double mx, double my) {
        updateListHeight();

        for (ChipRow.Chip chip : filterChips()) {
            ChipRow.draw(chip, chip.index == filter.ordinal(), mx, my);
        }
        ChipRow.drawSwitch(sortRect(), sort.label, mx, my);

        UiCanvas.scissor(contentX(), contentY() + LIST_TOP - LIST_FADE, contentW(),
            contentH() - LIST_TOP + LIST_FADE);
        try {
            drawUtilityCard(cardRect(0), UiIcon.ADD, "New profile", mx, my);
            drawUtilityCard(cardRect(1), UiIcon.FOLDER, "Import profile", mx, my);
            for (int i = 0; i < visible.size(); i++) {
                Rect card = cardRect(i + 2);
                if (card.y > contentY() + contentH() || card.bottom() < contentY() + LIST_TOP - LIST_FADE) {
                    continue;
                }
                drawProfileCard(visible.get(i), card, mx, my);
            }
        } finally {
            UiCanvas.clearScissor();
        }

        if (visible.isEmpty()) {
            String line = filter == Filter.STARRED
                ? "No starred profiles yet - press the star on a card."
                : "No saved profiles yet - use New profile.";
            AetherFont.drawCentered(9.0F, line, innerX(),
                contentY() + LIST_TOP + CARD_H + 18.0F, innerW(), UiTheme.textFaint());
        }

        drawEdgeFades();

        String status = flash.message();
        if (status != null) {
            AetherFont.draw(7.0F, status, innerX(), contentY() + contentH() - STATUS_BOTTOM,
                UiTheme.textSoft());
        }
    }

    /** The New and Import cards: an accent ring, a centred glyph and a caption. */
    private void drawUtilityCard(Rect card, char icon, String label, double mx, double my) {
        boolean hot = card.contains(mx, my);
        int fill = hot ? UiTheme.cardHover() : UiTheme.withAlpha(UiTheme.card(), CARD_ALPHA);
        // A one-pixel ring drawn as two fills: the stroke path leaves seams at this size.
        UiCanvas.roundRect(card.x, card.y, card.w, card.h, CARD_RADIUS,
            UiTheme.withAlpha(UiTheme.accent(), hot ? 200 : 130));
        UiCanvas.roundRect(card.x + RING, card.y + RING, card.w - RING * 2.0F,
            card.h - RING * 2.0F, CARD_RADIUS - RING, fill);
        AetherFont.drawIcon(icon, 16.0F,
            card.x + (card.w - AetherFont.iconWidth(icon, 16.0F)) / 2.0F,
            card.y + (card.h - AetherFont.height(16.0F)) / 2.0F - 6.0F, UiTheme.accent());
        AetherFont.drawCentered(7.5F, label, card.x, card.y + card.h - 18.0F, card.w,
            UiTheme.textSoft());
    }

    private void drawProfileCard(String name, Rect card, double mx, double my) {
        boolean hot = card.contains(mx, my);
        boolean starred = client.profiles().isFavorite(name);

        UiCanvas.roundRect(card.x, card.y, card.w, card.h, CARD_RADIUS,
            hot ? UiTheme.cardHover() : UiTheme.withAlpha(UiTheme.card(), CARD_ALPHA));

        float tileX = card.x + CARD_PAD;
        float tileY = card.y + CARD_PAD;
        if (starred) {
            UiCanvas.gradientRoundRect(tileX, tileY, TILE, TILE, TILE_RADIUS,
                UiTheme.accent(), UiTheme.accentDeep());
        } else {
            UiCanvas.roundRect(tileX, tileY, TILE, TILE, TILE_RADIUS, UiTheme.cardHover());
        }
        String initial = name.substring(0, 1).toUpperCase(java.util.Locale.ENGLISH);
        AetherFont.drawCentered(TITLE_SIZE, FACE, initial, tileX,
            tileY + (TILE - AetherFont.height(TITLE_SIZE)) / 2.0F, TILE,
            starred ? UiTheme.readableOn(UiTheme.accent()) : UiTheme.textSoft());

        float textX = tileX + TILE + TILE_GAP;
        float textW = card.x + card.w - textX - TEXT_RIGHT_PAD;
        AetherFont.draw(TITLE_SIZE, FACE, UiText.trim(TITLE_SIZE, FACE, name, textW),
            textX, card.y + TITLE_TOP, UiTheme.text());
        AetherFont.draw(META_SIZE,
            UiText.trim(META_SIZE, FACE, client.profiles().enabledCount(name) + " modules", textW),
            textX, card.y + META_TOP, UiTheme.textFaint());
        AetherFont.draw(FOOTER_SIZE, "CLICK TO APPLY", textX,
            card.y + card.h - FOOTER_INSET, UiTheme.withAlpha(UiTheme.textFaint(), 200));

        drawAction(card, 0, UiIcon.STAR, starred ? UiTheme.accent() : null, mx, my);
        drawAction(card, 1, UiIcon.ADD, null, mx, my);
        drawAction(card, 2, UiIcon.TRASH, null, mx, my);
        drawAction(card, 3, UiIcon.FOLDER, null, mx, my);
    }

    /** One card action; a null colour means the resting tone. */
    private void drawAction(Rect card, int index, char icon, Integer accent, double mx, double my) {
        Rect zone = actionRect(card, index);
        int colour = accent != null ? accent.intValue()
            : zone.contains(mx, my) ? UiTheme.text() : UiTheme.textSoft();
        AetherFont.drawIcon(icon, ACTION_GLYPH, zone.x + ACTION_PAD, zone.y + ACTION_PAD, colour);
    }

    private void drawEdgeFades() {
        int sheet = UiTheme.sheet();
        for (int i = 0; i < 6; i++) {
            int alpha = Math.round(255 * (1.0F - (i + 0.5F) / 6.0F));
            int band = UiTheme.withAlpha(sheet, alpha);
            UiCanvas.roundRect(contentX(), contentY() + LIST_TOP - LIST_FADE + i * 2.0F,
                contentW(), 2.0F, 0.0F, band);
            UiCanvas.roundRect(contentX(), contentY() + contentH() - (i + 1) * 2.0F,
                contentW(), 2.0F, 0.0F, band);
        }
    }

    /** The shared overlay panel's resting geometry; a scene slides in from its left edge. */
    private Rect scenePanel() {
        return new Rect(innerX(), contentY() + CREATE_INSET,
            innerW(), contentH() - CREATE_INSET * 2.0F);
    }

    private void drawCreateScene(double mx, double my, float slide) {
        float panelX = innerX() + (1.0F - slide) * CREATE_SLIDE;
        float panelY = contentY() + CREATE_INSET;
        float panelW = innerW();
        float panelH = contentH() - CREATE_INSET * 2.0F;

        UiCanvas.roundRect(panelX, panelY, panelW, panelH, CREATE_RADIUS,
            UiTheme.withAlpha(UiTheme.card(), CREATE_ALPHA));

        Rect back = backRect(panelX, panelY);
        AetherFont.drawIcon(UiIcon.CHEVRON_LEFT, 13.0F, back.x + 2.0F, back.y + 2.0F,
            back.contains(mx, my) ? UiTheme.text() : UiTheme.textSoft());
        AetherFont.draw(13.0F, FACE, "New profile", panelX + CREATE_TITLE_X,
            panelY + CREATE_TITLE_TOP, UiTheme.text());

        AetherFont.draw(10.0F, FACE, "Name", panelX + CREATE_FIELD_X,
            panelY + CREATE_LABEL_TOP, UiTheme.textSoft());
        nameField.draw(panelX + CREATE_FIELD_X, panelY + CREATE_FIELD_TOP, mx, my);

        float buttonX = panelX + CREATE_BUTTON_X;
        float buttonY = panelY + CREATE_FIELD_TOP;
        boolean hot = mx >= buttonX && mx < buttonX + CREATE_BUTTON_W
            && my >= buttonY && my < buttonY + CREATE_BUTTON_H;
        UiCanvas.gradientRoundRect(buttonX, buttonY, CREATE_BUTTON_W, CREATE_BUTTON_H, 4.0F,
            UiTheme.withAlpha(UiTheme.accent(), hot ? 255 : 230),
            UiTheme.withAlpha(UiTheme.accentDeep(), hot ? 255 : 230));
        AetherFont.drawCentered(8.0F, FACE, "Create", buttonX,
            buttonY + (CREATE_BUTTON_H - AetherFont.height(8.0F)) / 2.0F, CREATE_BUTTON_W,
            UiTheme.readableOn(UiTheme.accent()));

        AetherFont.draw(7.5F, "A profile snapshots module state, HUD geometry, the theme and preferences.",
            panelX + CREATE_FIELD_X, panelY + CREATE_HINT_TOP, UiTheme.textFaint());
    }

    /* ── input ──────────────────────────────────────────────────────────── */

    @Override
    public boolean click(double mx, double my, int button) {
        if (button != 0) {
            return true;
        }
        if (scene != Scene.GRID && sceneSlide > 0.5F) {
            return scene == Scene.CREATE ? clickCreateScene(mx, my, button) : clickImportScene(mx, my);
        }

        int chip = ChipRow.hit(filterChips(), mx, my);
        if (chip >= 0) {
            filter = Filter.values()[chip];
            refresh();
            return true;
        }
        if (sortRect().contains(mx, my)) {
            sort = sort == Sort.NAME ? Sort.STARRED_FIRST : Sort.NAME;
            refresh();
            return true;
        }

        if (cardRect(0).contains(mx, my)) {
            scene = Scene.CREATE;
            nameField.reset();
            return true;
        }
        if (cardRect(1).contains(mx, my)) {
            openImportScene();
            return true;
        }
        for (int i = 0; i < visible.size(); i++) {
            Rect card = cardRect(i + 2);
            if (!card.contains(mx, my)) {
                continue;
            }
            String name = visible.get(i);
            if (actionRect(card, 0).contains(mx, my)) {
                toggleFavorite(name);
            } else if (actionRect(card, 1).contains(mx, my)) {
                duplicate(name);
            } else if (actionRect(card, 2).contains(mx, my)) {
                delete(name);
            } else if (actionRect(card, 3).contains(mx, my)) {
                exportProfile(name);
            } else {
                apply(name);
            }
            return true;
        }
        return true;
    }

    /** The creation scene's click path, extracted so the scene switch above stays one line. */
    private boolean clickCreateScene(double mx, double my, int button) {
        Rect panel = scenePanel();
        if (backRect(panel.x, panel.y).contains(mx, my)) {
            scene = Scene.GRID;
            return true;
        }
        if (nameField.click(panel.x + CREATE_FIELD_X, panel.y + CREATE_FIELD_TOP, mx, my, button)) {
            return true;
        }
        if (mx >= panel.x + CREATE_BUTTON_X && mx < panel.x + CREATE_BUTTON_X + CREATE_BUTTON_W
            && my >= panel.y + CREATE_FIELD_TOP && my < panel.y + CREATE_FIELD_TOP + CREATE_BUTTON_H) {
            createProfile();
            return true;
        }
        nameField.clickOutside();
        return true;
    }

    /* ── import and export ──────────────────────────────────────────────── */

    /** Reads the folder's profile files, so the scene lists what is actually there. */
    private void openImportScene() {
        importFiles.clear();
        importFiles.addAll(ProfileTransfer.folderProfiles(client.profileFolder()));
        importScroll = 0.0F;
        scene = Scene.IMPORT;
    }

    private Rect importRowRect(int index, float panelX) {
        Rect panel = scenePanel();
        return new Rect(panelX + CREATE_FIELD_X,
            panel.y + ROW_TOP - importScroll + index * (ROW_H + ROW_GAP),
            panel.w - CREATE_FIELD_X * 2.0F, ROW_H);
    }

    private void exportProfile(String name) {
        Path file = ProfileTransfer.exportToFolder(client.profiles(), name, client.profileFolder());
        flash.show(file == null ? "Could not export \"" + name + "\""
            : "Exported " + file.getFileName());
    }

    private void importFrom(Path file) {
        ProfileTransfer.ImportResult result = ProfileTransfer.importFile(client.profiles(), file, null);
        flash.show(result.summary());
        if (!result.isImported()) {
            return;
        }
        saveQuietly();
        refresh();
        openImportScene();
        scene = Scene.GRID;
        importFiles.clear();
    }

    @Override
    public void onWheel(double mx, double my, int delta) {
        if (scene == Scene.IMPORT) {
            Rect panel = scenePanel();
            float content = importFiles.size() * (ROW_H + ROW_GAP);
            float visible = panel.h - ROW_TOP - CREATE_INSET;
            float max = Math.max(0.0F, content - Math.max(0.0F, visible));
            importScroll = Math.max(0.0F, Math.min(max, importScroll - delta * 18.0F));
            return;
        }
        super.onWheel(mx, my, delta);
    }

    private void drawImportScene(double mx, double my, float slide) {
        Rect panel = scenePanel();
        float x = panel.x + (1.0F - slide) * CREATE_SLIDE;

        UiCanvas.roundRect(x, panel.y, panel.w, panel.h, CREATE_RADIUS,
            UiTheme.withAlpha(UiTheme.card(), CREATE_ALPHA));

        Rect back = backRect(x, panel.y);
        AetherFont.drawIcon(UiIcon.CHEVRON_LEFT, 13.0F, back.x + 2.0F, back.y + 2.0F,
            back.contains(mx, my) ? UiTheme.text() : UiTheme.textSoft());
        AetherFont.draw(13.0F, FACE, "Import a profile", x + CREATE_TITLE_X,
            panel.y + CREATE_TITLE_TOP, UiTheme.text());
        AetherFont.draw(7.5F, UiText.trim(7.5F, FACE,
            client.profileFolder().toString(), panel.w - CREATE_FIELD_X * 2.0F),
            x + CREATE_FIELD_X, panel.y + CREATE_LABEL_TOP, UiTheme.textFaint());

        if (importFiles.isEmpty()) {
            AetherFont.draw(8.0F, "No " + ProfileTransfer.FILE_SUFFIX + " files here yet.",
                x + CREATE_FIELD_X, panel.y + ROW_TOP, UiTheme.textSoft());
            return;
        }

        UiCanvas.scissor(x, panel.y + ROW_TOP - 4.0F, panel.w, panel.h - ROW_TOP);
        try {
            for (int i = 0; i < importFiles.size(); i++) {
                Rect row = importRowRect(i, x);
                if (row.y < panel.y + ROW_TOP - 6.0F || row.bottom() > panel.y + panel.h) {
                    continue;
                }
                boolean hot = row.contains(mx, my);
                UiCanvas.roundRect(row.x, row.y, row.w, row.h, ROW_RADIUS,
                    hot ? UiTheme.cardHover() : UiTheme.withAlpha(UiTheme.card(), ROW_ALPHA));
                AetherFont.draw(ROW_TEXT, FACE,
                    UiText.trim(ROW_TEXT, FACE, importFiles.get(i).getFileName().toString(),
                        row.w - 16.0F),
                    row.x + 8.0F, row.y + (row.h - AetherFont.height(ROW_TEXT)) / 2.0F,
                    hot ? UiTheme.text() : UiTheme.textSoft());
            }
        } finally {
            UiCanvas.clearScissor();
        }
    }

    private boolean clickImportScene(double mx, double my) {
        Rect panel = scenePanel();
        if (backRect(panel.x, panel.y).contains(mx, my)) {
            scene = Scene.GRID;
            return true;
        }
        for (int i = 0; i < importFiles.size(); i++) {
            if (importRowRect(i, panel.x).contains(mx, my)) {
                importFrom(importFiles.get(i));
                return true;
            }
        }
        return true;
    }

    @Override
    public boolean key(char typedChar, int keyCode) {
        return scene == Scene.CREATE && nameField.key(typedChar, keyCode);
    }

    @Override
    public boolean capturesKeyboard() {
        return scene == Scene.CREATE && nameField.focused();
    }

    @Override
    public boolean stepBack() {
        if (nameField.focused()) {
            nameField.setFocused(false);
            return true;
        }
        if (scene != Scene.GRID) {
            scene = Scene.GRID;
            return true;
        }
        return false;
    }

    /* ── headless test / visual-debug hooks ─────────────────────────────── */

    public void debugOpenCreate() {
        scene = Scene.CREATE;
        nameField.reset();
    }

    public void debugOpenImport() {
        openImportScene();
    }

    public void debugTypeProfile(String name) {
        nameField.setText(name);
    }

    public void debugCreate() {
        createProfile();
    }

    public void debugBack() {
        stepBack();
    }

    @Override
    public void dispose() {
        nameField.setFocused(false);
    }
}
