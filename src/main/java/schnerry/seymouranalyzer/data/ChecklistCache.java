package schnerry.seymouranalyzer.data;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import net.fabricmc.loader.api.FabricLoader;
import schnerry.seymouranalyzer.SeymourAnalyzer;
import schnerry.seymouranalyzer.util.AtomicFiles;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

/**
 * Persistent cache for armor checklist calculations
 * Ported from ChatTriggers PogObject system
 */
public class ChecklistCache {
    private static final String CACHE_FILE = "armorChecklistCache.json";
    private static ChecklistCache instance;
    private final Path cacheFile;

    private record PublishedState(Map<String, CategoryCache> normalColorCache,
                                  Map<String, CategoryCache> fadeDyeOptimalCache,
                                  int collectionSize, String fingerprint, long lastUpdated) {
    }

    private volatile PublishedState published = new PublishedState(Map.of(), Map.of(), 0, null, 0);

    public static class CategoryCache {
        public String category;
        public Map<Integer, StageMatches> matchesByIndex = new HashMap<>();
        public boolean isCalculating = false;
    }

    public static class StageMatches {
        public MatchInfo helmet;
        public MatchInfo chestplate;
        public MatchInfo leggings;
        public MatchInfo boots;
        public boolean calculated = false;
        public String stageHex;

    }

    public static class MatchInfo {
        public String name;
        public String hex;
        public double deltaE;
        public String uuid;

        public MatchInfo(String name, String hex, double deltaE, String uuid) {
            this.name = name;
            this.hex = hex;
            this.deltaE = deltaE;
            this.uuid = uuid;
        }
    }

    private ChecklistCache() {
        this(FabricLoader.getInstance().getConfigDir().resolve("seymouranalyzer").resolve(CACHE_FILE));
    }

    ChecklistCache(Path cacheFile) {
        this.cacheFile = cacheFile;
        load();
    }

    public static synchronized ChecklistCache getInstance() {
        if (instance == null) {
            instance = new ChecklistCache();
        }
        return instance;
    }

    private void load() {
        if (!Files.exists(cacheFile)) return;
        try (BufferedReader reader = Files.newBufferedReader(cacheFile, StandardCharsets.UTF_8)) {
            Gson gson = new Gson();
            JsonObject root = gson.fromJson(reader, JsonObject.class);
            if (root == null || !root.has("cacheVersion")
                    || root.get("cacheVersion").getAsInt() != DataVersions.CHECKLIST_CACHE
                    || !root.has("fingerprint")) return;
            Map<String, CategoryCache> normal = readCategories(root.getAsJsonObject("normalColorCache"), gson);
            Map<String, CategoryCache> fades = readCategories(root.getAsJsonObject("fadeDyeOptimalCache"), gson);
            published = new PublishedState(Map.copyOf(normal), Map.copyOf(fades),
                root.get("collectionSize").getAsInt(), root.get("fingerprint").getAsString(),
                root.get("lastUpdated").getAsLong());
        } catch (Exception e) {
            SeymourAnalyzer.LOGGER.error("Failed to load checklist cache", e);
        }
    }

    private static Map<String, CategoryCache> readCategories(JsonObject json, Gson gson) {
        Map<String, CategoryCache> categories = new HashMap<>();
        for (String name : json.keySet()) categories.put(name, gson.fromJson(json.get(name), CategoryCache.class));
        return categories;
    }

    public boolean isFor(String fingerprint) {
        return fingerprint != null && fingerprint.equals(published.fingerprint());
    }

    public synchronized boolean publishAll(Map<String, CategoryCache> normal,
                                           Map<String, CategoryCache> fades,
                                           int collectionSize, String fingerprint) {
        PublishedState next = new PublishedState(Map.copyOf(normal), Map.copyOf(fades),
            collectionSize, java.util.Objects.requireNonNull(fingerprint), System.currentTimeMillis());
        if (!save(next)) return false;
        published = next;
        return true;
    }

    public synchronized boolean save() {
        return save(published);
    }

    private boolean save(PublishedState state) {
        try {
            Gson gson = new GsonBuilder().setPrettyPrinting().create();
            JsonObject root = new JsonObject();
            root.addProperty("cacheVersion", DataVersions.CHECKLIST_CACHE);
            root.addProperty("collectionSize", state.collectionSize());
            root.addProperty("lastUpdated", state.lastUpdated());
            root.addProperty("fingerprint", state.fingerprint());
            root.add("normalColorCache", gson.toJsonTree(state.normalColorCache()));
            root.add("fadeDyeOptimalCache", gson.toJsonTree(state.fadeDyeOptimalCache()));
            AtomicFiles.write(cacheFile, writer -> gson.toJson(root, writer));
            return true;
        } catch (Exception e) {
            SeymourAnalyzer.LOGGER.error("Failed to save checklist cache", e);
            return false;
        }
    }

    public synchronized void clearAll() {
        published = new PublishedState(Map.of(), Map.of(), 0, null, 0);
    }

    public int getCollectionSize() {
        return published.collectionSize();
    }

    public Map<String, CategoryCache> getNormalColorCache() {
        return published.normalColorCache();
    }

    public Map<String, CategoryCache> getFadeDyeOptimalCache() {
        return published.fadeDyeOptimalCache();
    }

    public CategoryCache getNormalColorCache(String category) {
        return published.normalColorCache().get(category);
    }

    public CategoryCache getFadeDyeOptimalCache(String category) {
        return published.fadeDyeOptimalCache().get(category);
    }

    /**
     * Check if a hex has any matches in the checklist (needed for items)
     * @param hex The hex code to check
     * @return true if this hex is needed for any checklist category
     */
    public boolean hasChecklistMatches(String hex) {
        String hexUpper = hex.toUpperCase();
        PublishedState state = published;

        // Check normal color cache
        for (CategoryCache categoryCache : state.normalColorCache().values()) {
            if (categoryCache.matchesByIndex != null) {
                for (StageMatches stageMatches : categoryCache.matchesByIndex.values()) {
                    if (stageMatches.stageHex != null && stageMatches.stageHex.equalsIgnoreCase(hexUpper)) {
                        // This hex is a target in the checklist
                        return true;
                    }
                }
            }
        }

        // Check fade dye cache
        for (CategoryCache categoryCache : state.fadeDyeOptimalCache().values()) {
            if (categoryCache.matchesByIndex != null) {
                for (StageMatches stageMatches : categoryCache.matchesByIndex.values()) {
                    if (stageMatches.stageHex != null && stageMatches.stageHex.equalsIgnoreCase(hexUpper)) {
                        // This hex is a target in the checklist
                        return true;
                    }
                }
            }
        }

        return false;
    }
}
