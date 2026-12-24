package dev.aether.ui;

import dev.aether.AetherClient;
import dev.aether.TestSupport;

import java.nio.file.Paths;
import java.util.List;

/**
 * Guards Ctrl+K: the palette opens as a menu, ranks a section above a module above its own options,
 * finds settings and keybinds as well as modules, and never reports a selection it cannot show.
 */
public final class CommandPaletteTest {

    public static void main(String[] args) {
        AetherClient client = new AetherClient(Paths.get("build", "test-config", "palette.json"));
        CommandPalette palette = client.palette();

        TestSupport.assertTrue(palette.query().isEmpty(), "the palette starts with no query");
        TestSupport.assertTrue(palette.size() >= GuiSection.ordered().length,
            "it opens with the navigation sections listed");
        TestSupport.assertEquals(CommandPalette.Kind.PAGE, palette.results().get(0).kind(),
            "a page is the first thing it offers");
        TestSupport.assertTrue(palette.selection() != null, "and one is selected");

        palette.query("fullbright");
        TestSupport.assertTrue(!palette.isEmpty(), "a module can be found");
        TestSupport.assertEquals(CommandPalette.Kind.MODULE, palette.results().get(0).kind(),
            "the module itself is offered before its options");
        TestSupport.assertEquals("graphics.fullbright", palette.results().get(0).moduleId(),
            "and points at the right module");

        palette.query("brightness");
        boolean settingHit = false;
        for (CommandPalette.Entry entry : palette.results()) {
            if (entry.kind() == CommandPalette.Kind.SETTING && "brightness".equals(entry.propertyId())) {
                settingHit = true;
            }
        }
        TestSupport.assertTrue(settingHit, "an option is reachable directly");

        palette.query("Settings");
        TestSupport.assertEquals(CommandPalette.Kind.PAGE, palette.results().get(0).kind(),
            "a section name finds its page first");

        palette.query("zoom");
        boolean keybindHit = false;
        for (CommandPalette.Entry entry : palette.results()) {
            if (entry.kind() == CommandPalette.Kind.KEYBIND) {
                keybindHit = true;
            }
        }
        TestSupport.assertTrue(keybindHit, "a keybind is searchable");

        palette.query("renderer");
        boolean clientOption = false;
        for (CommandPalette.Entry entry : palette.results()) {
            if ("aether".equals(entry.moduleId()) && "renderer".equals(entry.propertyId())) {
                clientOption = true;
            }
        }
        TestSupport.assertTrue(clientOption, "a client-wide option is searchable too");

        palette.query("zzzzzzz");
        TestSupport.assertTrue(palette.isEmpty(), "a query that matches nothing is empty");
        TestSupport.assertEquals(null, palette.selection(), "with no selection");
        TestSupport.assertEquals(null, palette.move(1), "and nothing to move to");

        palette.query("fps");
        int before = palette.selectedIndex();
        CommandPalette.Entry next = palette.move(1);
        TestSupport.assertTrue(next != null, "the highlight can move");
        TestSupport.assertTrue(palette.selectedIndex() != before
            || palette.size() == 1, "and the index follows");
        palette.move(-1);
        TestSupport.assertTrue(palette.selectedIndex() >= 0, "and wraps backwards safely");

        palette.query("fps");
        List<CommandPalette.Entry> results = palette.results();
        TestSupport.assertTrue(results.size() <= CommandPalette.MAX_RESULTS,
            "the result list stays bounded");
        TestSupport.assertTrue(results.size() > 1, "but is not truncated to nothing");

        palette.reset();
        TestSupport.assertTrue(palette.query().isEmpty(), "reset clears the query");
        TestSupport.assertEquals(CommandPalette.Kind.PAGE, palette.results().get(0).kind(),
            "and returns to the landing state");
    }
}
