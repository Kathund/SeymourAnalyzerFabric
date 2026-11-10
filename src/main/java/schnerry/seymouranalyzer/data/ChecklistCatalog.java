package schnerry.seymouranalyzer.data;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import schnerry.seymouranalyzer.SeymourAnalyzer;

import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

public record ChecklistCatalog(Map<String, List<Entry>> normalCategories,
                               Map<String, List<Entry>> fadeCategories,
                               List<String> normalPageOrder, List<String> fadePageOrder) {
    private static final ChecklistCatalog EMPTY = new ChecklistCatalog(Map.of(), Map.of(), List.of(), List.of());
    private static ChecklistCatalog bundled;

    public record Entry(String hex, String name, List<String> pieces) {
        public Entry {
            pieces = List.copyOf(pieces);
        }
    }

    public ChecklistCatalog {
        normalCategories = immutableCategories(normalCategories);
        fadeCategories = immutableCategories(fadeCategories);
        normalPageOrder = List.copyOf(normalPageOrder);
        fadePageOrder = List.copyOf(fadePageOrder);
    }

    public static synchronized ChecklistCatalog bundled() {
        if (bundled != null) return bundled;
        try (Reader checklist = resource("checklistdata.json"); Reader colors = resource("colors.json")) {
            bundled = parse(checklist, colors);
            return bundled;
        } catch (Exception exception) {
            SeymourAnalyzer.LOGGER.error("Failed to load bundled checklist catalog", exception);
            return EMPTY;
        }
    }

    private static Reader resource(String name) {
        return new InputStreamReader(Objects.requireNonNull(ChecklistCatalog.class.getResourceAsStream(
            "/data/seymouranalyzer/" + name), "Missing " + name), StandardCharsets.UTF_8);
    }

    static ChecklistCatalog parse(Reader checklist, Reader colors) {
        Gson gson = new Gson();
        JsonObject root = gson.fromJson(checklist, JsonObject.class);
        Map<String, List<Entry>> normal = new LinkedHashMap<>();
        JsonObject categories = root.getAsJsonObject("categories");
        for (String category : categories.keySet()) {
            List<Entry> entries = new ArrayList<>();
            for (JsonElement element : categories.getAsJsonArray(category)) {
                JsonObject entry = element.getAsJsonObject();
                List<String> pieces = new ArrayList<>();
                for (JsonElement piece : entry.getAsJsonArray("pieces")) pieces.add(piece.getAsString());
                entries.add(new Entry(entry.get("hex").getAsString().toUpperCase(Locale.ROOT),
                    entry.get("name").getAsString(), pieces));
            }
            normal.put(category, entries);
        }

        List<String> normalOrder = new ArrayList<>();
        for (JsonElement element : root.getAsJsonArray("normalPageOrder")) {
            String name = element.getAsString();
            if (normal.containsKey(name)) normalOrder.add(name);
        }

        Map<String, List<Entry>> fades = new LinkedHashMap<>();
        JsonObject fadeDyes = gson.fromJson(colors, JsonObject.class).getAsJsonObject("FADE_DYES");
        for (String key : fadeDyes.keySet()) {
            String[] parts = key.split(" - Stage ");
            if (parts.length == 2) {
                fades.computeIfAbsent(parts[0], ignored -> new ArrayList<>()).add(new Entry(
                    fadeDyes.get(key).getAsString().toUpperCase(Locale.ROOT), key,
                    List.of("helmet", "chestplate", "leggings", "boots")));
            }
        }
        if (normal.isEmpty() || fades.isEmpty()) throw new IllegalArgumentException("Empty checklist catalog");
        for (String category : normal.keySet()) {
            if (!normalOrder.contains(category) && !fades.containsKey(category)) normalOrder.add(category);
        }
        List<String> fadeOrder = new ArrayList<>(fades.keySet());
        fadeOrder.sort(String.CASE_INSENSITIVE_ORDER);
        return new ChecklistCatalog(normal, fades, normalOrder, fadeOrder);
    }

    private static Map<String, List<Entry>> immutableCategories(Map<String, List<Entry>> categories) {
        Map<String, List<Entry>> copy = new LinkedHashMap<>();
        categories.forEach((category, entries) -> copy.put(category, List.copyOf(entries)));
        return Collections.unmodifiableMap(copy);
    }
}
