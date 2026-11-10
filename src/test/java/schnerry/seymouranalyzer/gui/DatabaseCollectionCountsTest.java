package schnerry.seymouranalyzer.gui;

import org.junit.jupiter.api.Test;
import schnerry.seymouranalyzer.data.ArmorPiece;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;

class DatabaseCollectionCountsTest {
    @Test
    void preservesTierBoundariesCustomFadePrecedenceAndGlobalDuplicateCounts() {
        List<ArmorPiece> pieces = List.of(
            piece("AAAAAA", "normal", 2, "profile-a"),
            piece("AAAAAA", "fade", 2, "profile-b"),
            piece("BBBBBB", "normal", 5, "profile-a"),
            piece("CCCCCC", "fade", 5, "profile-a"),
            piece("DDDDDD", "custom-fade", 2, "profile-a"),
            piece("EEEEEE", "custom-fade", 5, "profile-a"),
            piece("FFFFFF", "normal", Math.nextUp(5.0), "profile-a"),
            piece("FFFFFF", null, 0, null));

        var counts = DatabaseScreen.CollectionCounts.calculate(pieces, name -> name.contains("fade"),
            Set.of("custom-fade"));

        assertEquals(new DatabaseScreen.CollectionCounts(2, 1, 2, 1, 4), counts);
        assertEquals(new DatabaseScreen.CollectionCounts(0, 0, 0, 0, 0),
            DatabaseScreen.CollectionCounts.calculate(List.of(), name -> false, Set.of()));
    }

    @Test
    void recalculatesAfterSourceRemovalRatherThanRetainingOldCounts() {
        ArmorPiece first = piece("AAAAAA", "normal", 2, "profile-a");
        ArmorPiece second = piece("AAAAAA", "normal", 2, "profile-a");
        assertEquals(2, DatabaseScreen.CollectionCounts.calculate(List.of(first, second), name -> false, Set.of()).dupes());
        assertEquals(new DatabaseScreen.CollectionCounts(1, 0, 0, 0, 0),
            DatabaseScreen.CollectionCounts.calculate(List.of(first), name -> false, Set.of()));
    }

    private static ArmorPiece piece(String hex, String match, double distance, String profile) {
        ArmorPiece piece = new ArmorPiece();
        piece.setHexcode(hex);
        piece.setProfileId(profile);
        if (match != null) piece.setBestMatch(new ArmorPiece.BestMatch(match, hex, distance, 0, 0));
        return piece;
    }
}
