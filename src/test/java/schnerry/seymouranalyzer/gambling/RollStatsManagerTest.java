package schnerry.seymouranalyzer.gambling;

import com.google.gson.Gson;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.io.TempDir;
import schnerry.seymouranalyzer.util.ColorMath;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class RollStatsManagerTest {
    @TempDir Path tempDir;

    @Test
    void coalescesRollsArrivingDuringASaveAndFlushesTheLatestSnapshot() throws Exception {
        Path path = tempDir.resolve("roll_stats.json");
        var entered = new java.util.concurrent.CountDownLatch(1);
        var release = new java.util.concurrent.CountDownLatch(1);
        var writes = new java.util.concurrent.atomic.AtomicInteger();
        RollStatsManager manager = new RollStatsManager(path, (target, records) -> {
            if (writes.incrementAndGet() == 1) {
                entered.countDown();
                if (!release.await(10, java.util.concurrent.TimeUnit.SECONDS)) throw new IllegalStateException("Timed out");
            }
            schnerry.seymouranalyzer.util.AtomicFiles.write(target, output -> new Gson().toJson(records, output));
        });
        var color = new GamblingRoller.RollColor(0xD5FAF8, "#D5FAF8", SPEEDSTER, List.of(SPEEDSTER));
        manager.record(color, "helmet", RollStatsManager.Source.COMMAND, 0);
        assertTrue(entered.await(10, java.util.concurrent.TimeUnit.SECONDS));
        try {
            for (int index = 1; index <= 100; index++) {
                manager.record(color, "helmet", RollStatsManager.Source.VISITOR, index);
            }
            assertEquals(101, manager.getRolls().size());
            assertEquals(1, writes.get());
        } finally {
            release.countDown();
        }
        assertTrue(manager.flush());
        assertEquals(2, writes.get());
        var restored = new RollStatsManager(path).getRolls();
        assertEquals(101, restored.size());
        assertEquals(100, restored.getFirst().timestamp);
        assertEquals(0, restored.getLast().timestamp);
    }

    @Test
    void failedSaveRetainsDataAndCanBeRetriedWithoutAnotherRoll() throws Exception {
        Path path = tempDir.resolve("roll_stats.json");
        Files.writeString(path, "[]");
        var fail = new java.util.concurrent.atomic.AtomicBoolean(true);
        RollStatsManager manager = new RollStatsManager(path, (target, records) -> {
            if (fail.get()) throw new java.io.IOException("Simulated save failure");
            schnerry.seymouranalyzer.util.AtomicFiles.write(target, output -> new Gson().toJson(records, output));
        });
        manager.record(new GamblingRoller.RollColor(0xD5FAF8, "#D5FAF8", SPEEDSTER, List.of(SPEEDSTER)),
            "helmet", RollStatsManager.Source.COMMAND, 42);
        assertFalse(manager.flush());
        assertEquals("[]", Files.readString(path));
        assertEquals(1, manager.getRolls().size());
        fail.set(false);
        assertTrue(manager.flush());
        assertEquals(42, new RollStatsManager(path).getRolls().getFirst().timestamp);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "null", "{}", "[{}", "[{},null]", "[{}, {\"timestamp\":{}}]"})
    void invalidHistoryCannotBeOverwrittenByANewRoll(String source) throws Exception {
        Path path = tempDir.resolve("roll_stats.json");
        Files.writeString(path, source);
        RollStatsManager manager = new RollStatsManager(path);
        assertTrue(manager.getRolls().isEmpty());
        GamblingRoller.RollColor color = new GamblingRoller.RollColor(0xD5FAF8, "#D5FAF8", SPEEDSTER,
            List.of(BEACH, SPEEDSTER));
        manager.record(color, "Velvet Top Hat", RollStatsManager.Source.COMMAND, 123L);
        assertEquals(source, Files.readString(path));
        Files.writeString(path, "[]");
        manager.load();
        assertTrue(manager.getRolls().isEmpty());
        manager.record(color, "Velvet Top Hat", RollStatsManager.Source.COMMAND, 124L);
        assertTrue(manager.flush());
        assertEquals(124L, new RollStatsManager(path).getRolls().getFirst().timestamp);
    }

    @Test
    void firstRollCreatesMissingHistory() throws Exception {
        Path path = tempDir.resolve("nested/roll_stats.json");
        RollStatsManager manager = new RollStatsManager(path);
        manager.record(new GamblingRoller.RollColor(0xD5FAF8, "#D5FAF8", SPEEDSTER, List.of(SPEEDSTER)),
            "Velvet Top Hat", RollStatsManager.Source.COMMAND, 123L);
        assertTrue(manager.flush());
        assertEquals(123L, new RollStatsManager(path).getRolls().getFirst().timestamp);
    }

    @Test
    void replacesLegacyFadeTierThreeSelectionsWithTheClosestNormalMatch() {
        RollStatsManager.RollRecord record = new RollStatsManager.RollRecord();
        record.hex = "#000000";
        record.closestName = "Old Fade - Stage 1";
        record.closestHex = "777777";
        record.deltaE = ColorMath.calculateDeltaE("000000", "777777");
        record.tier = "T3";
        record.timestamp = 123L;

        assertTrue(RollStatsManager.repairLegacyFadeTierThree(record,
            Map.of("Farther normal", "FFFFFF", "Closest normal", "888888"),
            Map.of("Old Fade - Stage 1", "777777")));
        assertEquals("Closest normal", record.closestName);
        assertEquals("888888", record.closestHex);
        assertEquals(ColorMath.calculateDeltaE("000000", "888888"), record.deltaE);
        assertEquals(408, record.absoluteDistance);
        assertEquals("T3", record.tier);
        assertEquals(123L, record.timestamp);
        assertFalse(RollStatsManager.repairLegacyFadeTierThree(record,
            Map.of("Closest normal", "888888"), Map.of("Old Fade - Stage 1", "777777")));
    }

    @Test
    void preservesHistoricalFadeTierTwoAndUnknownTargets() {
        RollStatsManager.RollRecord record = new RollStatsManager.RollRecord();
        record.hex = "#000000";
        record.closestName = "Known Fade";
        record.deltaE = 4.0;
        record.tier = "Fade T2";
        assertFalse(RollStatsManager.repairLegacyFadeTierThree(record,
            Map.of("Normal", "FFFFFF"), Map.of("Known Fade", "111111")));
        record.closestName = "Removed target";
        record.deltaE = 8.0;
        record.tier = "T3";
        assertFalse(RollStatsManager.repairLegacyFadeTierThree(record,
            Map.of("Normal", "FFFFFF"), Map.of()));
    }

    private static final GamblingRoller.GamblingMatch BEACH = new GamblingRoller.GamblingMatch(
        "Beach - Stage 51", "CEFAFC", 2.9298995417926923, true, GamblingRoller.Tier.FADE_T2);
    private static final GamblingRoller.GamblingMatch SPEEDSTER = new GamblingRoller.GamblingMatch(
        "Speedster Set", "E0FCF7", 3.462357784109863, false, GamblingRoller.Tier.T2);

    @Test
    void recordsScoresFromTheSelectedMatchRatherThanTheClosestFade() {
        GamblingRoller.RollColor color = new GamblingRoller.RollColor(0xD5FAF8, "#D5FAF8", SPEEDSTER,
            List.of(BEACH, SPEEDSTER));
        RollStatsManager.RollRecord record = RollStatsManager.createRecord(color, "Velvet Top Hat",
            RollStatsManager.Source.COMMAND, 123L);

        assertEquals("Speedster Set", record.closestName);
        assertEquals("E0FCF7", record.closestHex);
        assertEquals(3.462357784109863, record.deltaE);
        assertEquals(14, record.absoluteDistance);
        assertEquals("T2", record.tier);
        assertEquals("Beach - Stage 51", record.topMatches.getFirst().name);
        assertEquals(11, record.topMatches.getFirst().absoluteDistance);
        assertEquals("Fade T2", record.topMatches.getFirst().tier);
    }

    @Test
    void recordsSelectedMatchesEvenWhenTheyAreNotInTheThreeNearestMatches() {
        GamblingRoller.GamblingMatch selected = new GamblingRoller.GamblingMatch("Maxor's Chestplate", "4A14B7",
            ColorMath.calculateDeltaE("5504B1", "4A14B7"), false, GamblingRoller.Tier.T2);
        GamblingRoller.GamblingMatch nearest = new GamblingRoller.GamblingMatch("Spooky - Stage 45", "5900AF",
            1.4746439551464523, true, GamblingRoller.Tier.FADE_T1);
        RollStatsManager.RollRecord record = RollStatsManager.createRecord(
            new GamblingRoller.RollColor(0x5504B1, "#5504B1", selected, List.of(nearest)),
            "Velvet Top Hat", RollStatsManager.Source.VISITOR, 124L);

        assertEquals("Maxor's Chestplate", record.closestName);
        assertEquals("4A14B7", record.closestHex);
        assertEquals(selected.deltaE(), record.deltaE);
        assertEquals(33, record.absoluteDistance);
        assertEquals("T2", record.tier);
        assertEquals(1, record.topMatches.size());
    }

    @Test
    void repairsTheReportedSavedRollWithoutChangingItsSelectionOrHoverOrder() {
        RollStatsManager.RollRecord record = brokenSpeedsterRecord();
        List<RollStatsManager.MatchRecord> originalMatches = record.topMatches;

        assertTrue(RollStatsManager.repairLegacyRecord(record, Map.of(), Map.of()));
        assertEquals("Speedster Set", record.closestName);
        assertEquals("E0FCF7", record.closestHex);
        assertEquals(SPEEDSTER.deltaE(), record.deltaE);
        assertEquals(14, record.absoluteDistance);
        assertEquals("T2", record.tier);
        assertSame(originalMatches, record.topMatches);
        assertEquals("Beach - Stage 51", record.topMatches.getFirst().name);
        assertEquals(1789333797957L, record.timestamp);
    }

    @Test
    void resolvesTheNamedTargetWhenItWasMissingFromTheSavedTopThree() {
        RollStatsManager.RollRecord record = brokenSpeedsterRecord();
        record.topMatches = List.of(record.topMatches.getFirst());

        assertTrue(RollStatsManager.repairLegacyRecord(record, Map.of("Speedster Set", "E0FCF7"), Map.of()));
        assertEquals("E0FCF7", record.closestHex);
        assertEquals(SPEEDSTER.deltaE(), record.deltaE, 0.000001);
        assertEquals(14, record.absoluteDistance);
        assertEquals("T2", record.tier);
    }

    @Test
    void preservesCorrectHistoricalScoresAndUnresolvableTargets() {
        RollStatsManager.RollRecord record = brokenSpeedsterRecord();
        assertTrue(RollStatsManager.repairLegacyRecord(record, Map.of(), Map.of()));
        assertFalse(RollStatsManager.repairLegacyRecord(record, Map.of("Speedster Set", "000000"), Map.of()));
        assertEquals("E0FCF7", record.closestHex);

        RollStatsManager.RollRecord unknown = brokenSpeedsterRecord();
        unknown.closestName = "Removed target";
        assertFalse(RollStatsManager.repairLegacyRecord(unknown, Map.of(), Map.of()));
        assertEquals("Removed target", unknown.closestName);
        assertEquals(BEACH.deltaE(), unknown.deltaE);
    }

    @Test
    void correctsSavedScoresInMemoryWithoutRewritingTheSourceOnLoad() throws Exception {
        Path path = tempDir.resolve("roll_stats.json");
        String original = new Gson().toJson(List.of(brokenSpeedsterRecord()));
        Files.writeString(path, original);

        RollStatsManager manager = new RollStatsManager(path);

        assertEquals(SPEEDSTER.deltaE(), manager.getRolls().getFirst().deltaE);
        assertEquals(14, manager.getRolls().getFirst().absoluteDistance);
        assertEquals(original, Files.readString(path));
    }

    @Test
    void retainsAndSavesTheEntireHistoryBeyondThePreviousLimits() throws Exception {
        Path path = tempDir.resolve("roll_stats.json");
        List<RollStatsManager.RollRecord> records = new ArrayList<>();
        GamblingRoller.RollColor color = new GamblingRoller.RollColor(0xD5FAF8, "#D5FAF8", SPEEDSTER,
            List.of(BEACH, SPEEDSTER));
        for (int i = 0; i < 1505; i++) {
            records.add(RollStatsManager.createRecord(color, "Velvet Top Hat", RollStatsManager.Source.COMMAND, i));
        }
        Files.writeString(path, new Gson().toJson(records));
        RollStatsManager manager = new RollStatsManager(path);
        manager.record(color, "Velvet Top Hat", RollStatsManager.Source.VISITOR, 1505L);

        assertTrue(manager.flush());
        List<RollStatsManager.RollRecord> restored = new RollStatsManager(path).getRolls();
        assertEquals(1506, restored.size());
        assertEquals(1505L, restored.getFirst().timestamp);
        assertEquals(0L, restored.getLast().timestamp);
        assertEquals(RollStatsManager.Source.VISITOR, restored.getFirst().source);
    }

    private static RollStatsManager.RollRecord brokenSpeedsterRecord() {
        return new Gson().fromJson("""
            {"timestamp":1789333797957,"source":"COMMAND","pieceType":"Velvet Top Hat","hex":"#D5FAF8",
             "closestName":"Speedster Set","closestHex":"CEFAFC","deltaE":2.9298995417926923,"absoluteDistance":11,"tier":"T2",
             "topMatches":[
               {"name":"Beach - Stage 51","hex":"CEFAFC","deltaE":2.9298995417926923,"absoluteDistance":11,"tier":"Fade T2"},
               {"name":"Speedster Set","hex":"E0FCF7","deltaE":3.462357784109863,"absoluteDistance":14,"tier":"T2"}
             ]}
            """, RollStatsManager.RollRecord.class);
    }
}
