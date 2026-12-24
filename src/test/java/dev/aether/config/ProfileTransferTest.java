package dev.aether.config;

import dev.aether.AetherClient;
import dev.aether.TestSupport;
import dev.aether.module.ClientModule.ModuleState;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * Guards the profile system's two dangerous paths: an export that must not lose data, and an import
 * that must not trust its input. It also checks the profile management the page offers - favourites,
 * rename, duplicate and the free-name rule - and that a full profile really carries the HUD, theme
 * and preference state rather than only the module switches.
 */
public final class ProfileTransferTest {

    public static void main(String[] args) throws Exception {
        AetherClient client = new AetherClient(Paths.get("build", "test-config", "transfer.json"));

        fullProfileRoundTrip(client);
        exportAndImport(client);
        importsAreValidated(client);
        favouritesAndNames(client);
        filesAreWrittenSafely(client);
        folderTransfer(client);
        System.out.println("ProfileTransferTest passed");
    }

    private static void fullProfileRoundTrip(AetherClient client) {
        client.modules().setEnabled("graphics.fullbright", true);
        client.hudLayout().move("hud.fps", 260, 200, false);
        client.preferences().setInvertScroll(true);
        TestSupport.assertTrue(client.saveProfile("Full"), "a full profile can be captured");

        client.modules().setEnabled("graphics.fullbright", false);
        client.hudLayout().move("hud.fps", 8, 8, false);
        client.preferences().setInvertScroll(false);

        TestSupport.assertTrue(client.applyProfile("Full"), "a full profile can be applied");
        TestSupport.assertEquals(ModuleState.ENABLED, client.modules().get("graphics.fullbright").state(),
            "the module state came back");
        TestSupport.assertEquals(260, client.hudLayout().get("hud.fps").x(),
            "the HUD geometry came back");
        TestSupport.assertTrue(client.preferences().invertScroll(), "and the preference");
        TestSupport.assertTrue(!client.applyProfile("Missing"), "an unknown profile applies nothing");

        client.modules().setEnabled("graphics.fullbright", false);
        client.hudLayout().move("hud.fps", 8, 8, false);
        client.preferences().setInvertScroll(false);
    }

    private static void exportAndImport(AetherClient client) {
        client.saveProfile("PvP");
        String exported = ProfileTransfer.export(client.profiles(), "PvP");
        TestSupport.assertTrue(exported.contains("aether.profile.v1"), "the export carries its schema");
        TestSupport.assertTrue(exported.contains("profile"), "and is a readable document");
        TestSupport.assertEquals("", ProfileTransfer.export(client.profiles(), "Nope"),
            "exporting an unknown profile yields nothing");

        ProfileStore target = new ProfileStore();
        ProfileTransfer.ImportResult first = ProfileTransfer.importText(target, exported, "PvP");
        TestSupport.assertTrue(first.isImported(), "the export imports: " + first.summary());
        TestSupport.assertEquals("PvP", first.name(), "under the requested name");
        TestSupport.assertTrue(first.entries() > 10, "with every value");

        ProfileTransfer.ImportResult second = ProfileTransfer.importText(target, exported, "PvP");
        TestSupport.assertTrue(second.isImported(), "importing again works");
        TestSupport.assertEquals("PvP 2", second.name(),
            "and a taken name gets a free one instead of destroying the first");

        TestSupport.assertTrue(target.exists("PvP 2"), "both profiles exist");
    }

    private static void importsAreValidated(AetherClient client) {
        TestSupport.assertTrue(ProfileTransfer.isAllowedKey("module.hud.fps.enabled"),
            "module state is allowed");
        TestSupport.assertTrue(ProfileTransfer.isAllowedKey("hud.fps.x"), "HUD geometry is allowed");
        TestSupport.assertTrue(ProfileTransfer.isAllowedKey("preference.renderer"),
            "preferences are allowed");
        TestSupport.assertTrue(!ProfileTransfer.isAllowedKey("credentials.password"),
            "anything outside the allow-list is refused");
        TestSupport.assertTrue(!ProfileTransfer.isAllowedKey("module.../../escape"),
            "a path-like key is refused");
        TestSupport.assertTrue(!ProfileTransfer.isAllowedKey("module.name.with/slash"),
            "and so is one containing a separator");
        TestSupport.assertTrue(!ProfileTransfer.isAllowedKey("profile.nested.state"),
            "a profile cannot contain profiles");

        String hostile = "{\n"
            + "  \"schema\": \"aether.profile.v1\",\n"
            + "  \"name\": \"Hostile\",\n"
            + "  \"values\": {\n"
            + "    \"credentials.password\": \"hunter2\"\n"
            + "  }\n"
            + "}\n";
        ProfileTransfer.ImportResult rejected = ProfileTransfer.importText(new ProfileStore(), hostile, "Hostile");
        TestSupport.assertTrue(!rejected.isImported(), "a document of disallowed keys is refused");
        TestSupport.assertTrue(rejected.error().contains("no Aether settings"),
            "with an explanation: " + rejected.error());

        ProfileTransfer.ImportResult malformed = ProfileTransfer.importText(new ProfileStore(),
            "{ not json", "Broken");
        TestSupport.assertTrue(!malformed.isImported(), "malformed JSON is refused");

        String wrongSchema = "{\n  \"schema\": \"aether.config.v1\",\n  \"values\": {\n"
            + "    \"module.hud.fps.enabled\": \"true\"\n  }\n}\n";
        TestSupport.assertTrue(!ProfileTransfer.importText(new ProfileStore(), wrongSchema, "Wrong").isImported(),
            "a config document is not accepted as a profile");

        String mixed = "{\n  \"schema\": \"aether.profile.v1\",\n  \"name\": \"Mixed\",\n  \"values\": {\n"
            + "    \"module.hud.fps.enabled\": \"true\",\n"
            + "    \"something.else\": \"1\"\n  }\n}\n";
        ProfileTransfer.ImportResult partial = ProfileTransfer.importText(new ProfileStore(), mixed, "Mixed");
        TestSupport.assertTrue(partial.isImported(), "a mixed document imports its valid part");
        TestSupport.assertEquals(1, partial.rejectedKeys().size(), "and names what it skipped");
        TestSupport.assertTrue(client.profiles().exists("PvP"), "the real store is unaffected");
    }

    private static void favouritesAndNames(AetherClient client) {
        ProfileStore store = new ProfileStore();
        store.saveSnapshot("Base", ConfigDocument.builder()
            .put("module.hud.fps.enabled", "true").build().values());
        TestSupport.assertTrue(store.setFavorite("Base", true), "a saved profile can be favourited");
        TestSupport.assertTrue(store.isFavorite("base"), "case-insensitively");
        TestSupport.assertEquals(1, store.favorites().size(), "and is listed once");
        TestSupport.assertTrue(!store.setFavorite("Nope", true),
            "an unknown profile cannot be favourited");

        TestSupport.assertTrue(store.duplicate("Base", "Copy"), "a profile can be duplicated");
        TestSupport.assertTrue(store.isFavorite("Copy"), "the copy keeps the favourite marker");
        TestSupport.assertTrue(!store.duplicate("Base", "Copy"), "onto a taken name is refused");

        TestSupport.assertTrue(store.rename("Copy", "Renamed"), "a profile can be renamed");
        TestSupport.assertTrue(store.isFavorite("Renamed"), "keeping its favourite");
        TestSupport.assertTrue(!store.rename("Renamed", "Base"), "onto a taken name is refused");
        TestSupport.assertTrue(store.exists("Base"), "and the original is untouched");

        TestSupport.assertEquals("Fresh", store.uniqueName("Fresh"), "a free name is returned as is");
        TestSupport.assertEquals("Base 2", store.uniqueName("Base"),
            "a taken name gets the next free suffix");

        ConfigDocument.Builder builder = ConfigDocument.builder();
        store.writeConfig(builder);
        ConfigDocument document = builder.build();
        TestSupport.assertTrue(document.getBoolean("profilefav.Base", false),
            "favourites are written under their own prefix, not as a profile named favourite");

        ProfileStore restored = new ProfileStore();
        restored.applyConfig(document);
        TestSupport.assertTrue(restored.isFavorite("Base"), "and come back");
        TestSupport.assertTrue(restored.exists("Base"), "with the profiles themselves");
    }

    /**
     * The Profiles page exports into a folder and imports from what it finds there, so the two
     * halves have to agree on the file name and on what counts as a profile file.
     */
    private static void folderTransfer(AetherClient client) throws Exception {
        Path folder = Paths.get("build", "test-config", "profile-folder");
        Files.createDirectories(folder);
        Files.deleteIfExists(folder.resolve(ProfileTransfer.fileNameFor("Folder Test")));

        String safe = ProfileTransfer.fileNameFor("Ranked / PvP");
        TestSupport.assertTrue(!safe.contains("/") && !safe.contains("\\"),
            "a profile name cannot add a path separator: " + safe);
        TestSupport.assertTrue(safe.endsWith(ProfileTransfer.FILE_SUFFIX),
            "and gets the profile suffix: " + safe);

        TestSupport.assertTrue(client.saveProfile("Folder Test"), "a profile to export");
        Path exported = ProfileTransfer.exportToFolder(client.profiles(), "Folder Test", folder);
        TestSupport.assertTrue(exported != null && folder.equals(exported.getParent()),
            "the export lands in the given folder");
        TestSupport.assertTrue(ProfileTransfer.folderProfiles(folder).contains(exported),
            "and the page lists it as importable");

        ProfileTransfer.ImportResult imported = ProfileTransfer.importFile(new ProfileStore(),
            exported, null);
        TestSupport.assertTrue(imported.isImported(), "the listed file imports: " + imported.summary());
        TestSupport.assertTrue(ProfileTransfer.folderProfiles(folder.resolve("missing")).isEmpty(),
            "a folder that does not exist lists nothing instead of failing");
        TestSupport.assertTrue(ProfileTransfer.exportToFolder(client.profiles(), "Nobody", folder) == null,
            "exporting a profile that does not exist writes no file");
    }

    private static void filesAreWrittenSafely(AetherClient client) throws Exception {
        Path folder = Paths.get("build", "test-config", "profiles");
        Files.createDirectories(folder);
        Path file = folder.resolve("pvp.aetherprofile");
        Files.deleteIfExists(file);
        Files.deleteIfExists(ProfileTransfer.backupOf(file));

        TestSupport.assertTrue(ProfileTransfer.exportToFile(client.profiles(), "PvP", file),
            "a profile can be exported to a file");
        TestSupport.assertTrue(Files.isRegularFile(file), "the file exists");
        String first = new String(Files.readAllBytes(file), "UTF-8");
        TestSupport.assertTrue(first.contains("aether.profile.v1"), "and holds the document");

        TestSupport.assertTrue(ProfileTransfer.exportToFile(client.profiles(), "PvP", file),
            "exporting again replaces it");
        TestSupport.assertTrue(Files.isRegularFile(ProfileTransfer.backupOf(file)),
            "and keeps the previous copy as a backup");

        ProfileTransfer.ImportResult imported = ProfileTransfer.importFile(new ProfileStore(), file, "From file");
        TestSupport.assertTrue(imported.isImported(), "and the file imports: " + imported.summary());
        TestSupport.assertTrue(!ProfileTransfer.importFile(new ProfileStore(),
            folder.resolve("missing.aetherprofile"), "Nope").isImported(),
            "a missing file is reported, not crashed on");
    }
}
