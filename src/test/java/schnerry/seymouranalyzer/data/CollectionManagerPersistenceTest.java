package schnerry.seymouranalyzer.data;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CollectionManagerPersistenceTest {
    @TempDir
    Path tempDir;

    @ParameterizedTest
    @ValueSource(strings = {"", "null", "[]", "{broken", "{\"pieces\":null}",
        "{\"good\":{\"uuid\":\"good\"},\"bad\":null}",
        "{\"good\":{\"uuid\":\"good\"},\"bad\":{\"chestLocation\":[]}}"})
    void failedOrPartialLoadBlocksAllSavesAndRebuildCompletion(String source) throws Exception {
        Path file = tempDir.resolve("collection.json");
        Files.writeString(file, source);
        CollectionManager manager = new CollectionManager(file.toFile());
        assertEquals(0, manager.size());
        manager.save();
        manager.forceSync();
        assertFalse(manager.completeColorDataRebuild());
        assertEquals(source, Files.readString(file));
    }

    @Test
    void failedReloadPreservesMemoryAndOnlySuccessfulReloadRestoresSaving() throws Exception {
        Path file = tempDir.resolve("collection.json");
        Files.writeString(file, "{\"old\":{\"uuid\":\"old\"}}");
        CollectionManager manager = new CollectionManager(file.toFile());
        Files.writeString(file, "{\"new\":{},\"broken\":null}");
        manager.load();
        assertTrue(manager.hasPiece("old"));
        assertFalse(manager.hasPiece("new"));
        manager.updatePieceLocation("old", new ArmorPiece.ChestLocation(1, 2, 3));
        manager.forceSync();
        assertEquals("{\"new\":{},\"broken\":null}", Files.readString(file));
        Files.writeString(file, "{\"new\":{\"uuid\":\"new\"}}");
        manager.load();
        assertFalse(manager.hasPiece("old"));
        assertTrue(manager.updatePieceLocation("new", new ArmorPiece.ChestLocation(4, 5, 6)));
        manager.forceSync();
        assertEquals(5, new CollectionManager(file.toFile()).getPiece("new").getChestLocation().y);
    }

    @Test
    void preservesLegacyPiecesAndWritesTheCurrentSchema() throws Exception {
        File file = tempDir.resolve("collection.json").toFile();
        Files.writeString(file.toPath(), """
            {"piece-1":{"uuid":"piece-1","pieceName":"Seymour Helmet","hexcode":"123456","profileId":"profile-a"}}
            """);

        CollectionManager manager = new CollectionManager(file);
        assertEquals("profile-a", manager.getPiece("piece-1").getProfileId());

        assertTrue(manager.updatePieceLocation("piece-1", new ArmorPiece.ChestLocation(1, 2, 3)));
        manager.forceSync();

        JsonObject saved = JsonParser.parseString(Files.readString(file.toPath())).getAsJsonObject();
        assertEquals(DataVersions.DATABASE, saved.get("databaseVersion").getAsInt());
        assertEquals("profile-a", saved.getAsJsonObject("pieces").getAsJsonObject("piece-1").get("profileId").getAsString());
        assertEquals(2, new CollectionManager(file).getPiece("piece-1").getChestLocation().y);
    }

    @Test
    void assignsObservedProfileAtUnchangedLocationAndPersistsIt() throws Exception {
        File file = tempDir.resolve("collection.json").toFile();
        Files.writeString(file.toPath(), """
            {"piece-1":{"uuid":"piece-1","hexcode":"ABCDEF","chestLocation":{"x":1,"y":2,"z":3}}}
            """);
        CollectionManager manager = new CollectionManager(file);
        ArmorPiece.ChestLocation location = new ArmorPiece.ChestLocation(1, 2, 3);

        CollectionSearch.Result before = CollectionSearch.find(manager.getCollection().values(), java.util.List.of("ABCDEF"), "profile-a");
        assertEquals(1, before.unassigned().size());
        assertNull(manager.getPiece("piece-1").getProfileId());
        assertTrue(manager.updatePieceLocation("piece-1", location, "profile-a"));
        assertFalse(manager.updatePieceLocation("piece-1", location, "profile-a"));
        manager.forceSync();

        ArmorPiece restored = new CollectionManager(file).getPiece("piece-1");
        assertEquals("profile-a", restored.getProfileId());
        assertEquals(2, restored.getChestLocation().y);
        CollectionSearch.Result after = CollectionSearch.find(java.util.List.of(restored), java.util.List.of("ABCDEF"), "profile-a");
        assertEquals(1, after.confirmed().size());
        assertTrue(after.unassigned().isEmpty());
        CollectionSearch.Result otherProfile = CollectionSearch.find(java.util.List.of(restored), java.util.List.of("ABCDEF"), "profile-b");
        assertTrue(otherProfile.confirmed().isEmpty());
        assertTrue(otherProfile.unassigned().isEmpty());
        assertEquals(1, otherProfile.otherProfiles().size());
    }

    @Test
    void preservesAssignedProfileWhileUpdatingLocation() throws Exception {
        File file = tempDir.resolve("collection.json").toFile();
        Files.writeString(file.toPath(), """
            {"piece-1":{"uuid":"piece-1","profileId":"profile-a","chestLocation":{"x":1,"y":2,"z":3}}}
            """);
        CollectionManager manager = new CollectionManager(file);

        assertTrue(manager.updatePieceLocation("piece-1", new ArmorPiece.ChestLocation(4, 5, 6), "profile-b"));
        assertEquals("profile-a", manager.getPiece("piece-1").getProfileId());
        assertEquals(5, manager.getPiece("piece-1").getChestLocation().y);
    }

    @Test
    void requiresKnownProfileAndDoesNotCreateUnknownPieces() throws Exception {
        File file = tempDir.resolve("collection.json").toFile();
        Files.writeString(file.toPath(), """
            {"piece-1":{"uuid":"piece-1"},"piece-2":{"uuid":"piece-2","profileId":"  "}}
            """);
        CollectionManager manager = new CollectionManager(file);
        ArmorPiece.ChestLocation location = new ArmorPiece.ChestLocation(1, 2, 3);

        assertTrue(manager.updatePieceLocation("piece-1", location, null));
        assertNull(manager.getPiece("piece-1").getProfileId());
        assertFalse(manager.updatePieceLocation("piece-1", location, "  "));
        assertTrue(manager.updatePieceLocation("piece-2", location, "profile-a"));
        assertEquals("profile-a", manager.getPiece("piece-2").getProfileId());
        assertFalse(manager.updatePieceLocation("missing", location, "profile-a"));
        assertEquals(2, manager.size());
    }

    @Test
    void colorVersionOnlyAdvancesAfterSuccessfulRebuildSave() throws Exception {
        File file = tempDir.resolve("collection.json").toFile();
        Files.writeString(file.toPath(), """
            {"piece-1":{"uuid":"piece-1","profileId":"profile-a","chestLocation":{"x":1,"y":2,"z":3}}}
            """);
        CollectionManager manager = new CollectionManager(file);
        assertTrue(manager.needsColorDataRebuild());

        manager.save();
        assertTrue(new CollectionManager(file).needsColorDataRebuild());
        assertTrue(manager.completeColorDataRebuild());

        CollectionManager restored = new CollectionManager(file);
        assertFalse(restored.needsColorDataRebuild());
        assertEquals(DataVersions.COLORS, restored.getColorDataVersion());
        assertEquals("profile-a", restored.getPiece("piece-1").getProfileId());
        assertEquals(2, restored.getPiece("piece-1").getChestLocation().y);
    }

    @Test
    void failedSaveKeepsTheColorUpdatePending() throws Exception {
        File file = tempDir.resolve("collection.json").toFile();
        Files.writeString(file.toPath(), """
            {"piece-1":{"uuid":"piece-1"}}
            """);
        CollectionManager manager = new CollectionManager(file);
        Files.delete(file.toPath());
        Files.createDirectory(file.toPath());

        assertFalse(manager.completeColorDataRebuild());
        assertTrue(manager.needsColorDataRebuild());
        assertEquals(0, manager.getColorDataVersion());
    }

    @Test
    void emptyCollectionsDoNotNeedAColorRebuild() {
        CollectionManager manager = new CollectionManager(tempDir.resolve("collection.json").toFile());
        assertFalse(manager.needsColorDataRebuild());
        assertEquals(DataVersions.COLORS, manager.getColorDataVersion());
    }

    @Test
    void refusesToOverwriteANewerDatabaseSchema() throws Exception {
        File file = tempDir.resolve("collection.json").toFile();
        String newerDatabase = "{\"databaseVersion\":" + (DataVersions.DATABASE + 1) + ",\"pieces\":{}}";
        Files.writeString(file.toPath(), newerDatabase);

        CollectionManager manager = new CollectionManager(file);
        manager.save();

        assertFalse(manager.hasPiece("missing"));
        assertFalse(manager.completeColorDataRebuild());
        assertEquals(newerDatabase, Files.readString(file.toPath()));
    }
}
