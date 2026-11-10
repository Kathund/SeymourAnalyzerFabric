package schnerry.seymouranalyzer.gui;

import org.junit.jupiter.api.Test;
import schnerry.seymouranalyzer.util.PieceTypeUtil;

import static org.junit.jupiter.api.Assertions.*;

class ChecklistCatalogSlotPredicateTest {
    @Test
    void catalogSharingDoesNotBroadenGuiSynonymsToGeneratorRules() {
        String[][] generatorOnly = {
            {"Seymour Cap", "helmet"}, {"Seymour Mask", "helmet"},
            {"Seymour Shirt", "chestplate"}, {"Seymour Vest", "chestplate"},
            {"Seymour Robe", "chestplate"}, {"Seymour Coat", "chestplate"},
            {"Seymour Plate", "chestplate"},
            {"Seymour Legs", "leggings"}, {"Seymour Shorts", "leggings"},
            {"Seymour Sandals", "boots"}, {"Seymour Feet", "boots"}
        };
        for (String[] fixture : generatorOnly) {
            assertTrue(PieceTypeUtil.matchesPieceType(fixture[0], fixture[1]), fixture[0]);
            assertFalse(ArmorChecklistScreen.matchesChecklistPieceType(fixture[0], fixture[1]), fixture[0]);
        }
        String[][] shared = {{"Seymour Crown", "helmet"}, {"Seymour Tunic", "chestplate"},
            {"Seymour Trousers", "leggings"}, {"Seymour Sneakers", "boots"}};
        for (String[] fixture : shared) {
            assertTrue(PieceTypeUtil.matchesPieceType(fixture[0], fixture[1]), fixture[0]);
            assertTrue(ArmorChecklistScreen.matchesChecklistPieceType(fixture[0], fixture[1]), fixture[0]);
        }
    }
}
