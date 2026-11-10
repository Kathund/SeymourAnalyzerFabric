package schnerry.seymouranalyzer.data;

import schnerry.seymouranalyzer.SeymourAnalyzer;
import schnerry.seymouranalyzer.util.PieceTypeUtil;

import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Utility class to generate checklist caches for all categories
 * Called on mod init and after collection changes
 */
public class ChecklistCacheGenerator {
    private static final AtomicBoolean generationRequested = new AtomicBoolean();
    private static volatile long nextGenerationRequest = System.nanoTime();
    private static final ExecutorService executor = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "Seymour-Checklist-Cache");
        thread.setDaemon(true);
        return thread;
    });

    public static void requestGeneration() {
        if (!generationRequested.compareAndSet(false, true)) return;
        if (System.nanoTime() - nextGenerationRequest < 0) {
            generationRequested.set(false);
            return;
        }
        executor.execute(() -> {
            try {
                generateAllCaches();
            } catch (Exception e) {
                SeymourAnalyzer.LOGGER.error("Checklist cache generation failed", e);
            } finally {
                nextGenerationRequest = System.nanoTime() + TimeUnit.SECONDS.toNanos(2);
                generationRequested.set(false);
            }
        });
    }


    @FunctionalInterface
    public interface ProgressListener {
        void onCategory(String categoryName, int current, int total);
    }

    /**
     * Generate all checklist caches (both normal and fade dye)
     * This is called on mod init and after collection changes
     */
    public static boolean generateAllCaches() {
        return generateAllCaches((categoryName, current, total) -> {});
    }

    public static boolean generateAllCaches(ProgressListener progressListener) {
        return generateAllCaches(CollectionManager.getInstance(), ChecklistCache.getInstance(), progressListener);
    }

    static synchronized boolean generateAllCaches(CollectionManager manager, ChecklistCache cache,
                                                   ProgressListener progressListener) {
        CollectionManager.Snapshot snapshot = manager.snapshot();
        String fingerprint = snapshot.fingerprint();
        if (cache.isFor(fingerprint)) {
            return manager.publishChecklist(snapshot, () -> true);
        }
        SeymourAnalyzer.LOGGER.info("Starting full checklist cache generation...");
        Map<String, ArmorPiece> collection = snapshot.pieces();
        Map<String, ChecklistCache.CategoryCache> normalCaches = new LinkedHashMap<>();
        Map<String, ChecklistCache.CategoryCache> fadeCaches = new LinkedHashMap<>();

        ChecklistCatalog catalog = ChecklistCatalog.bundled();
        Map<String, List<ChecklistCatalog.Entry>> normalCategories = catalog.normalCategories();
        if (normalCategories.isEmpty()) {
            SeymourAnalyzer.LOGGER.warn("No checklist data found, skipping cache generation");
            return false;
        }

        // Load fade dye categories
        Map<String, List<ChecklistCatalog.Entry>> fadeDyeCategories = catalog.fadeCategories();
        if (fadeDyeCategories.isEmpty()) {
            SeymourAnalyzer.LOGGER.warn("No fade dye data found, skipping cache publication");
            return false;
        }

        int totalCategories = normalCategories.size() + fadeDyeCategories.size();
        int currentCategory = 0;

        // Generate normal color caches
        for (Map.Entry<String, List<ChecklistCatalog.Entry>> categoryEntry : normalCategories.entrySet()) {
            String categoryName = categoryEntry.getKey();
            List<ChecklistCatalog.Entry> entries = categoryEntry.getValue();

            progressListener.onCategory(categoryName, ++currentCategory, totalCategories);

            ChecklistCache.CategoryCache categoryCache = generateCacheForCategory(
                categoryName, entries, collection
            );

            normalCaches.put(categoryName, categoryCache);
        }

        // Generate fade dye caches
        for (Map.Entry<String, List<ChecklistCatalog.Entry>> categoryEntry : fadeDyeCategories.entrySet()) {
            String categoryName = categoryEntry.getKey();
            List<ChecklistCatalog.Entry> entries = categoryEntry.getValue();

            progressListener.onCategory(categoryName, ++currentCategory, totalCategories);

            ChecklistCache.CategoryCache categoryCache = generateCacheForCategory(
                categoryName, entries, collection
            );

            fadeCaches.put(categoryName, categoryCache);
        }

        boolean saved = manager.publishChecklist(snapshot,
            () -> cache.publishAll(normalCaches, fadeCaches, collection.size(), fingerprint));
        if (saved) schnerry.seymouranalyzer.render.InfoBoxRenderer.forceCloseHoveredDataCache();

        SeymourAnalyzer.LOGGER.info("Completed full checklist cache generation for {} normal and {} fade dye categories",
            normalCategories.size(), fadeDyeCategories.size());
        return saved;
    }

    /**
     * Generate cache for a single category
     */
    private static ChecklistCache.CategoryCache generateCacheForCategory(
            String categoryName,
            List<ChecklistCatalog.Entry> entries,
            Map<String, ArmorPiece> collection) {

        ChecklistCache.CategoryCache categoryCache = new ChecklistCache.CategoryCache();
        categoryCache.category = categoryName;
        categoryCache.isCalculating = false;

        List<ChecklistMatcher.Stage> stages = entries.stream()
            .map(entry -> new ChecklistMatcher.Stage(entry.hex(), entry.pieces()))
            .toList();
        List<Map<String, ChecklistMatcher.Match>> assignments = ChecklistMatcher.assign(
            stages, collection, PieceTypeUtil::matchesPieceType);
        for (int index = 0; index < stages.size(); index++) {
            categoryCache.matchesByIndex.put(index, ChecklistMatcher.toCacheStage(stages.get(index), assignments.get(index)));
        }
        return categoryCache;
    }

}
