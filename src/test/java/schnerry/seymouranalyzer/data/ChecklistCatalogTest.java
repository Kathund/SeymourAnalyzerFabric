package schnerry.seymouranalyzer.data;

import org.junit.jupiter.api.Test;

import java.io.StringReader;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class ChecklistCatalogTest {
    private static final String CHECKLIST = """
        {"categories": {
          "A": [{"hex":"aabbcc", "name":"First", "pieces":["boots", "helmet"]}],
          "B": [{"hex":"000000", "name":"Second", "pieces":["chestplate"]}]
        }, "normalPageOrder":["Missing", "B"]}
        """;
    private static final String COLORS = """
        {"FADE_DYES": {
          "Zeta - Stage 2":"abcdef", "Alpha - Stage 1":"010203", "Zeta - Stage 1":"123456",
          "unrelated":"000000"
        }}
        """;

    @Test
    void preservesSourceCategoryStageAndSlotOrderAndGuiPageRules() {
        ChecklistCatalog catalog = parse(CHECKLIST, COLORS);
        assertEquals(List.of("A", "B"), new ArrayList<>(catalog.normalCategories().keySet()));
        assertEquals(List.of("B", "A"), catalog.normalPageOrder());
        assertEquals(List.of("Zeta", "Alpha"), new ArrayList<>(catalog.fadeCategories().keySet()));
        assertEquals(List.of("Alpha", "Zeta"), catalog.fadePageOrder());
        assertEquals(new ChecklistCatalog.Entry("AABBCC", "First", List.of("boots", "helmet")),
            catalog.normalCategories().get("A").getFirst());
        assertEquals(List.of("Zeta - Stage 2", "Zeta - Stage 1"),
            catalog.fadeCategories().get("Zeta").stream().map(ChecklistCatalog.Entry::name).toList());
        assertEquals(List.of("helmet", "chestplate", "leggings", "boots"),
            catalog.fadeCategories().get("Zeta").getFirst().pieces());
    }

    @Test
    void rejectsMalformedOrPartialResourcesBeforeProducingACatalog() {
        assertThrows(RuntimeException.class, () -> parse("{", COLORS));
        assertThrows(RuntimeException.class, () -> parse(CHECKLIST.replace("\"name\":\"Second\"", "\"other\":\"Second\""), COLORS));
        assertThrows(RuntimeException.class, () -> parse(CHECKLIST, COLORS.replace("\"123456\"", "null")));
        assertThrows(RuntimeException.class, () -> parse(CHECKLIST, "{}"));
        assertThrows(RuntimeException.class, () -> parse("{\"categories\":{},\"normalPageOrder\":[]}", COLORS));
        assertThrows(RuntimeException.class, () -> parse(CHECKLIST, "{\"FADE_DYES\":{}}"));
    }

    @Test
    void freezesEveryCatalogCollectionAndDefensivelyCopiesInputs() {
        List<String> slots = new ArrayList<>(List.of("boots"));
        var entry = new ChecklistCatalog.Entry("000000", "Boots", slots);
        List<ChecklistCatalog.Entry> entries = new ArrayList<>(List.of(entry));
        Map<String, List<ChecklistCatalog.Entry>> categories = new LinkedHashMap<>(Map.of("A", entries));
        List<String> order = new ArrayList<>(List.of("A"));
        var catalog = new ChecklistCatalog(categories, categories, order, order);
        slots.clear(); entries.clear(); categories.clear(); order.clear();
        assertEquals(List.of("boots"), catalog.normalCategories().get("A").getFirst().pieces());
        assertEquals(List.of("A"), catalog.normalPageOrder());
        assertThrows(UnsupportedOperationException.class, () -> catalog.normalCategories().clear());
        assertThrows(UnsupportedOperationException.class, () -> catalog.fadeCategories().clear());
        assertThrows(UnsupportedOperationException.class, () -> catalog.normalCategories().get("A").clear());
        assertThrows(UnsupportedOperationException.class, () -> entry.pieces().clear());
        assertThrows(UnsupportedOperationException.class, () -> catalog.normalPageOrder().clear());
        assertThrows(UnsupportedOperationException.class, () -> catalog.fadePageOrder().clear());
    }

    @Test
    void bundledCatalogKeepsCurrentResourceSizesPagesAndRepresentativeEntries() {
        ChecklistCatalog catalog = ChecklistCatalog.bundled();
        assertSame(catalog, ChecklistCatalog.bundled());
        assertEquals(18, catalog.normalCategories().size());
        assertEquals(381, catalog.normalCategories().values().stream().mapToInt(List::size).sum());
        assertEquals(27, catalog.fadeCategories().size());
        assertEquals(1631, catalog.fadeCategories().values().stream().mapToInt(List::size).sum());
        assertEquals(List.of("Pure Colors", "Exo Pure Dyes", "1.12+ Pure Dyes", "Other In-Game Dyes", "Fairy",
            "Crystal", "Great Spook", "Ghostly Boots", "White-Black", "Farming", "Fishing", "Mining", "Dragon",
            "Crimson", "Dungeon", "Rift", "Slayer/Mytho", "Other"), catalog.normalPageOrder());
        assertEquals("Aurora", catalog.fadePageOrder().getFirst());
        assertEquals("Warden", catalog.fadePageOrder().getLast());
        assertEquals(new ChecklistCatalog.Entry("FDE862", "Farmhand Helm", List.of("helmet")),
            catalog.normalCategories().get("Farming").getFirst());
        assertEquals(new ChecklistCatalog.Entry("72D159", "Sludge - Stage 1",
            List.of("helmet", "chestplate", "leggings", "boots")), catalog.fadeCategories().get("Sludge").getFirst());
    }

    private static ChecklistCatalog parse(String checklist, String colors) {
        return ChecklistCatalog.parse(new StringReader(checklist), new StringReader(colors));
    }
}
