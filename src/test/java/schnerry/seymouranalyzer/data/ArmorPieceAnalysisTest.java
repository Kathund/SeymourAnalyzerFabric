package schnerry.seymouranalyzer.data;

import org.junit.jupiter.api.Test;
import schnerry.seymouranalyzer.analyzer.ColorAnalyzer;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ArmorPieceAnalysisTest {
    @Test
    void copiesPersistentDataWithoutJsonOrSharedMutableFields() {
        ArmorPiece source = new ArmorPiece();
        source.setUuid("uuid");
        source.setProfileId("profile");
        source.setPieceName("Helmet");
        source.setHexcode("001111");
        source.setTimestamp(123);
        source.setWordMatch("word");
        source.setSpecialPattern("paired");
        source.setChestLocation(new ArmorPiece.ChestLocation(1, 2, 3));
        source.setBestMatch("Best", "001112", 0.1, 1, 0);
        var match = new ArmorPiece.ColorMatch("Match", "001113", 0.2, 2, 0);
        match.isCustom = true;
        match.isFade = true;
        source.setAllMatches(new ArrayList<>(java.util.Arrays.asList(match, null)));
        source.setCachedSearchHex("ABCDEF");
        ArmorPiece copy = source.copy();
        var gson = new com.google.gson.Gson();
        assertEquals(gson.toJson(source), gson.toJson(copy));
        assertNull(copy.getCachedSearchHex());
        assertNotSame(source.getAllMatches(), copy.getAllMatches());
        copy.getChestLocation().x = 9;
        copy.getBestMatch().colorName = "Changed";
        copy.getAllMatches().getFirst().colorName = "Changed";
        assertEquals(1, source.getChestLocation().x);
        assertEquals("Best", source.getBestMatch().colorName);
        assertEquals("Match", source.getAllMatches().getFirst().colorName);
        assertEquals(gson.toJson(new ArmorPiece()), gson.toJson(new ArmorPiece().copy()));
    }

    @Test
    void transfersSelectedScoresAndMatchFlagsWithoutChangingProvenance() {
        ArmorPiece piece = new ArmorPiece();
        piece.setUuid("uuid");
        piece.setProfileId("profile");
        piece.setPieceName("Velvet Top Hat");
        piece.setHexcode("D5FAF8");
        piece.setTimestamp(123);
        piece.setWordMatch("word");
        piece.setSpecialPattern("paired");
        var location = new ArmorPiece.ChestLocation(1, 2, 3);
        piece.setChestLocation(location);
        var selected = new ColorAnalyzer.ColorMatch("Selected", "E0FCF7", 3.46, 14, 2, true, false, false);
        var closer = new ColorAnalyzer.ColorMatch("Closer fade", "CEFAFC", 2.93, 13, 2, false, true, false);
        piece.applyAnalysis(new ColorAnalyzer.AnalysisResult(selected, List.of(closer, selected), 2));
        assertEquals("Selected", piece.getBestMatch().colorName);
        assertEquals(3.46, piece.getBestMatch().deltaE);
        assertEquals(14, piece.getBestMatch().absoluteDistance);
        assertEquals("Closer fade", piece.getAllMatches().getFirst().colorName);
        assertTrue(piece.getAllMatches().getFirst().isFade);
        assertTrue(piece.getAllMatches().get(1).isCustom);
        assertEquals("uuid", piece.getUuid());
        assertEquals("profile", piece.getProfileId());
        assertEquals("Velvet Top Hat", piece.getPieceName());
        assertEquals("D5FAF8", piece.getHexcode());
        assertEquals(123, piece.getTimestamp());
        assertEquals("word", piece.getWordMatch());
        assertEquals("paired", piece.getSpecialPattern());
        assertSame(location, piece.getChestLocation());
    }

    @Test
    void partialRebuildsChangeOnlyTheRequestedAnalysisFields() {
        var selected = new ColorAnalyzer.ColorMatch("Selected", "001111", 0.5, 7, 0, false, false, false);
        ArmorPiece piece = new ArmorPiece();
        var oldMatches = new ArrayList<ArmorPiece.ColorMatch>();
        piece.setAllMatches(oldMatches);
        piece.applyBestMatch(new ColorAnalyzer.AnalysisResult(selected, List.of(), 0));
        assertSame(oldMatches, piece.getAllMatches());
        var best = piece.getBestMatch();
        piece.applyTopMatches(List.of(selected, selected, selected, selected));
        assertSame(best, piece.getBestMatch());
        assertEquals(3, piece.getAllMatches().size());
        assertEquals(7, piece.getAllMatches().getFirst().absoluteDistance);
    }

    @Test
    void exportKeepsTheExistingLineFieldsAndFallbacks() {
        ArmorPiece piece = new ArmorPiece();
        assertEquals("Unknown | #?????? | Top: N/A\n", piece.toExportLine());
        piece.setPieceName("Velvet Top Hat");
        piece.setHexcode("00aabb");
        piece.setBestMatch("Target", "00AABC", 1.25, 1, 1);
        piece.setSpecialPattern("paired");
        String expected = "Velvet Top Hat | #00AABB | Top: Target (ΔE: "
            + String.format("%.2f", 1.25) + " | Abs: 1) | Pattern: paired\n";
        assertEquals(expected, piece.toExportLine());
    }
}
