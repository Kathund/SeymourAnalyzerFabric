package schnerry.seymouranalyzer.data;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CollectionSearchTest {
    @Test
    void includesUnassignedMatchesWithoutTreatingOtherProfilesAsCandidates() {
        ArmorPiece current = piece("current", "ABCDEF", "profile-a");
        ArmorPiece unassigned = piece("unassigned", "abcdef", null);
        ArmorPiece blankProfile = piece("blank", "ABCDEF", "  ");
        ArmorPiece foreign = piece("foreign", "ABCDEF", "profile-b");
        ArmorPiece differentHex = piece("different", "123456", null);
        ArmorPiece missingHex = piece("missing", null, "profile-a");

        CollectionSearch.Result result = CollectionSearch.find(
            List.of(current, unassigned, blankProfile, foreign, differentHex, missingHex),
            List.of("abcdef", "ABCDEF"), "profile-a");

        assertEquals(List.of(current), result.confirmed());
        assertEquals(List.of(unassigned, blankProfile), result.unassigned());
        assertEquals(List.of(foreign), result.otherProfiles());
        assertNull(unassigned.getProfileId());
        assertEquals("  ", blankProfile.getProfileId());
        assertNull(unassigned.getChestLocation());
    }

    @Test
    void respectsMultipleHexTargetsAndAnEmptySearch() {
        ArmorPiece first = piece("first", "ABCDEF", "profile-a");
        ArmorPiece second = piece("second", "123456", null);
        List<ArmorPiece> pieces = List.of(first, second);

        CollectionSearch.Result result = CollectionSearch.find(pieces, List.of("ABCDEF", "123456"), "profile-a");
        assertEquals(List.of(first), result.confirmed());
        assertEquals(List.of(second), result.unassigned());

        CollectionSearch.Result empty = CollectionSearch.find(pieces, List.of(), "profile-a");
        assertTrue(empty.confirmed().isEmpty());
        assertTrue(empty.unassigned().isEmpty());
        assertTrue(empty.otherProfiles().isEmpty());
    }

    @Test
    void requiresAnActiveProfileBeforeOfferingLocations() {
        List<ArmorPiece> pieces = List.of(piece("unassigned", "ABCDEF", null));
        assertThrows(IllegalArgumentException.class, () -> CollectionSearch.find(pieces, List.of("ABCDEF"), null));
        assertThrows(IllegalArgumentException.class, () -> CollectionSearch.find(pieces, List.of("ABCDEF"), "  "));
    }

    private static ArmorPiece piece(String uuid, String hex, String profileId) {
        ArmorPiece piece = new ArmorPiece();
        piece.setUuid(uuid);
        piece.setHexcode(hex);
        piece.setProfileId(profileId);
        return piece;
    }
}
