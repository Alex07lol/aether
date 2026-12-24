package dev.aether.hud;

import dev.aether.AetherClient;
import dev.aether.TestSupport;
import dev.aether.config.ConfigDocument;

import java.nio.file.Paths;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

/**
 * Guards the HUD framework beyond dragging: anchoring resolves against measured sizes and refuses
 * cycles, a group stacks its members in order, undo/redo restores exact geometry, and a preset
 * survives a save and load. These are the rules the editor relies on, so they are tested without a
 * game running.
 */
public final class HudFrameworkTest {

    public static void main(String[] args) {
        anchors();
        anchorCycles();
        groups();
        history();
        presets();
        registryDefaults();
        System.out.println("HudFrameworkTest passed");
    }

    private static HudSize.Source sizes(final Map<String, HudSize> known) {
        return new HudSize.Source() {
            public HudSize sizeOf(String id) {
                return known.containsKey(id) ? known.get(id) : HudSize.UNKNOWN;
            }
        };
    }

    private static void anchors() {
        HudLayout layout = new HudLayout(4);
        layout.add("keystrokes", 10, 10);
        layout.add("cps", 0, 0);
        HudAnchorGraph graph = new HudAnchorGraph();

        graph.attach("cps", "keystrokes", HudAnchorGraph.Edge.BELOW);
        TestSupport.assertTrue(graph.isAnchored("cps"), "the child reports itself anchored");
        TestSupport.assertEquals("keystrokes", graph.linkOf("cps").parent(), "with the right parent");

        Map<String, HudSize> known = new HashMap<String, HudSize>();
        known.put("keystrokes", new HudSize(60, 20));
        known.put("cps", new HudSize(40, 10));
        HudAnchorGraph.Point below = graph.resolve(layout, "cps", sizes(known));
        TestSupport.assertEquals(10, below.x(), "BELOW keeps the parent's left edge");
        TestSupport.assertEquals(30, below.y(), "and sits under the parent's measured height");

        graph.attach("cps", "keystrokes", HudAnchorGraph.Edge.RIGHT_OF, 4, 2);
        HudAnchorGraph.Point right = graph.resolve(layout, "cps", sizes(known));
        TestSupport.assertEquals(74, right.x(), "RIGHT_OF adds the parent's width and the offset");
        TestSupport.assertEquals(12, right.y(), "and applies the vertical offset");

        graph.attach("cps", "keystrokes", HudAnchorGraph.Edge.ALIGN_RIGHT);
        HudAnchorGraph.Point aligned = graph.resolve(layout, "cps", sizes(known));
        TestSupport.assertEquals(30, aligned.x(), "ALIGN_RIGHT lines the right edges up");

        graph.attach("cps", "keystrokes", HudAnchorGraph.Edge.ABOVE);
        HudAnchorGraph.Point above = graph.resolve(layout, "cps", sizes(known));
        TestSupport.assertEquals(0, above.y(), "ABOVE subtracts the child's own height");

        // An unmeasured element degrades to the offset instead of throwing.
        HudAnchorGraph.Point unknown = graph.resolve(layout, "cps", new HudSize.Source() {
            public HudSize sizeOf(String id) {
                return null;
            }
        });
        TestSupport.assertTrue(unknown.y() <= 10, "an unmeasured parent still resolves somewhere sane");

        int moved = graph.apply(layout, sizes(known));
        TestSupport.assertEquals(1, moved, "apply moves the anchored element");
        TestSupport.assertEquals(0, layout.get("cps").y(), "and it lands where resolve said");
    }

    private static void anchorCycles() {
        HudAnchorGraph graph = new HudAnchorGraph();
        graph.attach("b", "a", HudAnchorGraph.Edge.BELOW);
        graph.attach("c", "b", HudAnchorGraph.Edge.BELOW);

        boolean refused = false;
        try {
            graph.attach("a", "c", HudAnchorGraph.Edge.BELOW);
        } catch (IllegalArgumentException expected) {
            refused = true;
        }
        TestSupport.assertTrue(refused, "an edge that would close a cycle is refused");
        TestSupport.assertEquals(2, graph.size(), "and nothing was added");

        refused = false;
        try {
            graph.attach("a", "a", HudAnchorGraph.Edge.BELOW);
        } catch (IllegalArgumentException expected) {
            refused = true;
        }
        TestSupport.assertTrue(refused, "an element cannot anchor to itself");

        TestSupport.assertEquals(Arrays.asList("a", "b", "c"), graph.topologicalOrder(),
            "resolution order puts parents before children");

        graph.detach("b");
        TestSupport.assertTrue(!graph.isAnchored("b"), "detach removes the relation");
    }

    private static void groups() {
        HudLayout layout = new HudLayout(4);
        layout.add("fps", 5, 5);
        layout.add("cps", 0, 0);
        layout.add("ping", 0, 0);

        Map<String, HudSize> known = new HashMap<String, HudSize>();
        known.put("fps", new HudSize(40, 10));
        known.put("cps", new HudSize(20, 10));
        known.put("ping", new HudSize(30, 10));

        HudGroups groups = new HudGroups();
        HudGroups.Group group = groups.register("left", Arrays.asList("fps", "cps", "ping"));
        group.setSpacing(2);

        int moved = groups.layout(layout, sizes(known));
        TestSupport.assertEquals(2, moved, "two members moved under the first");
        TestSupport.assertEquals(5, layout.get("cps").x(), "the second member shares the column");
        TestSupport.assertEquals(17, layout.get("cps").y(), "stacked below the first plus spacing");
        TestSupport.assertEquals(29, layout.get("ping").y(), "and the third below the second");
        TestSupport.assertEquals("left", groups.groupOf("cps"), "membership is reported");

        group.setOrientation(HudGroups.Orientation.HORIZONTAL);
        groups.layout(layout, sizes(known));
        TestSupport.assertEquals(47, layout.get("cps").x(), "horizontal stacking advances by width");
        TestSupport.assertEquals(5, layout.get("cps").y(), "and keeps the row");

        int[] bounds = groups.bounds(layout, sizes(known), "left");
        TestSupport.assertEquals(5, bounds[0], "the group's bounds start at its first member");
        TestSupport.assertTrue(bounds[2] > 60, "and span the row");

        boolean refused = false;
        try {
            groups.register("second", Arrays.asList("cps"));
        } catch (IllegalArgumentException expected) {
            refused = true;
        }
        TestSupport.assertTrue(refused, "an element cannot belong to two groups");

        refused = false;
        try {
            groups.register("third", Collections.singletonList("fps"));
        } catch (IllegalArgumentException expected) {
            refused = true;
        }
        TestSupport.assertTrue(refused, "the same member twice is refused");
    }

    private static void history() {
        HudLayout layout = new HudLayout(4);
        layout.add("fps", 4, 4);
        HudHistory history = new HudHistory();

        TestSupport.assertTrue(!history.canUndo(), "a fresh history has nothing to undo");
        TestSupport.assertTrue(!history.undo(layout), "and undo reports that");

        history.remember(layout);
        layout.move("fps", 40, 40, false);
        layout.scale("fps", 2.0F);
        TestSupport.assertTrue(history.canUndo(), "an edit can be undone");
        TestSupport.assertTrue(history.undo(layout), "undo runs");
        TestSupport.assertEquals(4, layout.get("fps").x(), "the position came back");
        TestSupport.assertEquals(Float.valueOf(1.0F), Float.valueOf(layout.get("fps").scale()),
            "and so did the scale");
        TestSupport.assertTrue(history.canRedo(), "and it can be redone");
        TestSupport.assertTrue(history.redo(layout), "redo runs");
        TestSupport.assertEquals(40, layout.get("fps").x(), "the new position is back");

        history.remember(layout);
        TestSupport.assertTrue(!history.canRedo(), "a new edit clears the redo branch");

        HudHistory.Snapshot snapshot = HudHistory.capture(layout);
        TestSupport.assertEquals(1, snapshot.size(), "a snapshot holds every element");
        TestSupport.assertTrue(HudHistory.idsOf(snapshot).contains("fps"), "by id");

        // The editor remembers before every gesture, including clicks that change nothing;
        // a repeated snapshot must not become a Ctrl+Z that appears to do nothing.
        HudHistory deduped = new HudHistory();
        HudLayout flat = new HudLayout(4);
        flat.add("fps", 4, 4);
        flat.add("cps", 4, 20);
        deduped.remember(flat);
        deduped.remember(flat);
        TestSupport.assertEquals(1, deduped.undoDepth(),
            "an unchanged layout records no extra undo step");
        flat.move("fps", 9, 9, false);
        // The editor remembers at the start of the next gesture, i.e. after this move.
        deduped.remember(flat);
        TestSupport.assertEquals(2, deduped.undoDepth(), "a real change records exactly one step");
        TestSupport.assertTrue(deduped.undo(flat), "and that change undoes");
        TestSupport.assertEquals(4, flat.get("fps").x(), "the moved element came back");
        TestSupport.assertEquals(20, flat.get("cps").y(), "the untouched element stayed put");
        TestSupport.assertEquals(0, deduped.undoDepth(),
            "undo drops the snapshot matching the live layout rather than doing nothing");
    }

    private static void presets() {
        HudLayout layout = new HudLayout(4);
        layout.add("fps", 8, 8);
        layout.add("cps", 8, 20);
        HudPresets presets = new HudPresets();

        TestSupport.assertTrue(presets.save("Streaming", layout), "a preset can be captured");
        TestSupport.assertTrue(presets.exists("streaming"), "names are matched case-insensitively");
        TestSupport.assertEquals(2, presets.elementCount("Streaming"), "and hold every element");

        layout.move("fps", 200, 120, false);
        layout.opacity("cps", 0.5F);
        TestSupport.assertTrue(presets.apply("Streaming", layout), "a preset applies");
        TestSupport.assertEquals(8, layout.get("fps").x(), "the position came back");
        TestSupport.assertEquals(Float.valueOf(1.0F), Float.valueOf(layout.get("cps").opacity()),
            "and the opacity");

        TestSupport.assertTrue(presets.duplicate("Streaming", "Dueling"), "a preset can be duplicated");
        TestSupport.assertTrue(!presets.duplicate("Streaming", "Dueling"),
            "and a duplicate name is refused rather than overwritten");
        TestSupport.assertTrue(presets.rename("Dueling", "Duel"), "a preset can be renamed");
        TestSupport.assertTrue(!presets.rename("Duel", "Streaming"),
            "renaming onto an existing name is refused");

        ConfigDocument.Builder builder = ConfigDocument.builder();
        presets.writeConfig(builder);
        ConfigDocument document = builder.build();
        TestSupport.assertTrue(document.values().containsKey("hudpreset.Streaming.fps.x"),
            "the preset is written under its own prefix");

        HudPresets restored = new HudPresets();
        restored.applyConfig(document);
        TestSupport.assertEquals(presets.names(), restored.names(), "the preset names survive a save");
        TestSupport.assertEquals(Integer.valueOf(2), Integer.valueOf(restored.elementCount("Streaming")),
            "and so does their content");
        layout.move("fps", 50, 50, false);
        TestSupport.assertTrue(restored.apply("Streaming", layout), "the loaded preset applies");
        TestSupport.assertEquals(8, layout.get("fps").x(), "with the saved position");

        TestSupport.assertTrue(presets.delete("Duel"), "a preset can be deleted");
        TestSupport.assertTrue(!presets.delete("Duel"), "deleting twice reports nothing");
    }

    private static void registryDefaults() {
        AetherClient client = new AetherClient(Paths.get("build", "test-config", "hud.json"));
        HudRegistry registry = client.hudRegistry();
        TestSupport.assertTrue(registry.size() > 10, "every declared HUD element is described");
        TestSupport.assertTrue(registry.contains("hud.fps"), "including the FPS counter");
        HudRegistry.Descriptor fps = registry.get("hud.fps");
        TestSupport.assertTrue(!fps.name().trim().isEmpty(), "the descriptor has a display name");
        TestSupport.assertTrue(!fps.category().trim().isEmpty(), "and a category for the filter");

        int originalX = client.hudLayout().get("hud.fps").x();
        client.hudLayout().move("hud.fps", 300, 250, false);
        registry.reset(client.hudLayout(), "hud.fps");
        TestSupport.assertEquals(originalX, client.hudLayout().get("hud.fps").x(),
            "Reset restores the position the build declares");

        TestSupport.assertTrue(registry.search("fps").size() >= 1, "the editor can search elements");
        TestSupport.assertTrue(registry.categories().size() >= 2, "and filter by category");
    }
}
