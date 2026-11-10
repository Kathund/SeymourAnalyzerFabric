package schnerry.seymouranalyzer.data;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import schnerry.seymouranalyzer.config.ClothConfig;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

class CollectionRescanPersistenceTest {
    private static final Gson GSON = new Gson();
    private static final int EXISTING_PIECES = 2_000;
    private static final int NEW_PIECES = 250;
    private static final int SCAN_PASSES = 3;

    @TempDir
    Path directory;

    @Test
    void repeatedRescansAndInterleavedSettingsSurvivePendingSavesAndRestart() throws Exception {
        Path collectionFile = directory.resolve("collection.json");
        JsonObject pieces = new JsonObject();
        for (int i = 0; i < EXISTING_PIECES; i++) pieces.add(uuid(i), GSON.toJsonTree(piece(i)));
        JsonObject root = new JsonObject();
        root.addProperty("databaseVersion", DataVersions.DATABASE);
        root.addProperty("colorDataVersion", DataVersions.COLORS);
        root.add("pieces", pieces);
        String original = GSON.toJson(root);
        Files.writeString(collectionFile, original);
        CollectionManager collection = new CollectionManager(collectionFile.toFile());
        ClothConfig config = readConfig();

        var executorField = CollectionManager.class.getDeclaredField("SAVE_EXECUTOR");
        executorField.setAccessible(true);
        ExecutorService saves = (ExecutorService) executorField.get(null);
        CountDownLatch saverPaused = new CountDownLatch(1);
        CountDownLatch resumeSaver = new CountDownLatch(1);
        var pause = saves.submit(() -> {
            saverPaused.countDown();
            if (!resumeSaver.await(10, TimeUnit.SECONDS)) throw new IllegalStateException("Saver was not resumed");
            return null;
        });
        try {
            assertTrue(saverPaused.await(5, TimeUnit.SECONDS));
            collection.save(true);
            for (int pass = 0; pass < SCAN_PASSES; pass++) {
                for (int i = 0; i < EXISTING_PIECES + NEW_PIECES; i++) {
                    if (!collection.hasPiece(uuid(i))) collection.addPiece(piece(i));
                    assertTrue(collection.updatePieceLocation(uuid(i), location(i, pass), "profile-a"));
                    assertFalse(collection.updatePieceLocation(uuid(i), location(i, pass), "profile-a"));
                    if (i % 250 == 0) {
                        config.setInfoBoxX(pass * 10_000 + i);
                        config.setInfoBoxEnabled(pass % 2 == 0);
                        config.getCustomColors().put("Color " + i, piece(i).getHexcode());
                        config.getWordList().put("Word " + pass, "BEEF");
                        config.putProfile("profile-" + pass, "Äpfel " + pass);
                        config.setCustomProfileName("profile-" + pass, "Test " + pass);
                        assertTrue(config.save());
                        collection.save(true);
                    }
                }
                if (pass == 0) {
                    assertEquals(original, Files.readString(collectionFile));
                    resumeSaver.countDown();
                }
            }
        } finally {
            resumeSaver.countDown();
            pause.get(10, TimeUnit.SECONDS);
            saves.submit(() -> {}).get(10, TimeUnit.SECONDS);
        }
        collection.forceSync();
        assertTrue(config.saveData());

        CollectionManager restored = new CollectionManager(collectionFile.toFile());
        assertEquals(EXISTING_PIECES + NEW_PIECES, restored.size());
        assertEquals(DataVersions.COLORS, restored.getColorDataVersion());
        for (int i = 0; i < EXISTING_PIECES + NEW_PIECES; i++) {
            ArmorPiece expected = piece(i);
            expected.setChestLocation(location(i, SCAN_PASSES - 1));
            if (expected.isProfileUnassigned()) expected.setProfileId("profile-a");
            assertEquals(GSON.toJsonTree(expected), GSON.toJsonTree(restored.getPiece(uuid(i))), uuid(i));
        }
        ClothConfig restoredConfig = readConfig();
        assertEquals(config.getInfoBoxX(), restoredConfig.getInfoBoxX());
        assertEquals(config.isInfoBoxEnabled(), restoredConfig.isInfoBoxEnabled());
        assertEquals(config.getCustomColors(), restoredConfig.getCustomColors());
        assertEquals(config.getWordList(), restoredConfig.getWordList());
        assertEquals(config.getProfiles(), restoredConfig.getProfiles());
        assertEquals(config.getCustomProfileNames(), restoredConfig.getCustomProfileNames());
        try (var files = Files.list(directory)) {
            assertEquals(List.of("collection.json", "config.json", "data.json"),
                files.map(path -> path.getFileName().toString()).sorted().toList());
        }
    }

    private ClothConfig readConfig() throws Exception {
        var constructor = ClothConfig.class.getDeclaredConstructor(File.class);
        constructor.setAccessible(true);
        return constructor.newInstance(directory.toFile());
    }

    private static String uuid(int index) {
        return "00000000-0000-0000-0000-%012d".formatted(index);
    }

    private static ArmorPiece.ChestLocation location(int index, int pass) {
        return new ArmorPiece.ChestLocation(index / 54, 70 + pass, index % 54);
    }

    private static ArmorPiece piece(int index) {
        ArmorPiece piece = new ArmorPiece();
        piece.setUuid(uuid(index));
        piece.setPieceName("Seymour Helmet " + index);
        piece.setHexcode("%06X".formatted(index));
        piece.setProfileId(index >= EXISTING_PIECES || index % 3 == 0 ? "profile-a"
            : index % 3 == 1 ? "profile-b" : null);
        piece.setTimestamp(1_700_000_000_000L + index);
        piece.setChestLocation(new ArmorPiece.ChestLocation(-1, -1, -1));
        piece.setBestMatch("Test target", "001111", 1.25, 8, 1);
        piece.setAllMatches(List.of(new ArmorPiece.ColorMatch("Test target", "001111", 1.25, 8, 1)));
        piece.setWordMatch("Test word");
        piece.setSpecialPattern("Test pattern");
        return piece;
    }
}
