package schnerry.seymouranalyzer.data;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import lombok.Getter;
import net.fabricmc.loader.api.FabricLoader;
import schnerry.seymouranalyzer.SeymourAnalyzer;
import schnerry.seymouranalyzer.SeymourAnalyzerClient;
import schnerry.seymouranalyzer.gui.GuiScaleManager;
import schnerry.seymouranalyzer.render.HexTooltipRenderer;
import schnerry.seymouranalyzer.scanner.ChestScanner;
import schnerry.seymouranalyzer.util.SkyBlockProfileTracker;
import schnerry.seymouranalyzer.util.AtomicFiles;

import java.io.File;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.Map;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.function.BooleanSupplier;
import schnerry.seymouranalyzer.render.ItemSlotHighlighter;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Manages the collection of scanned armor pieces
 * Optimized for batch operations with async saving
 */
public class CollectionManager {
    private static CollectionManager INSTANCE;
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final ExecutorService SAVE_EXECUTOR = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "CollectionSaver");
        t.setDaemon(true);
        return t;
    });

    private final File collectionFile;
    @Getter
    private final Map<String, ArmorPiece> collection = new ConcurrentHashMap<>();
    private final AtomicBoolean isDirty = new AtomicBoolean(false);
    private final AtomicBoolean isSaving = new AtomicBoolean(false);
    private final AtomicBoolean saveQueued = new AtomicBoolean(false);
    private final AtomicLong changeVersion = new AtomicLong();
    private final Object saveLock = new Object();
    private volatile boolean unsupportedDatabaseVersion;
    private volatile boolean loadFailed;
    @Getter
    private int colorDataVersion;
    private long lastSaveTime = 0;
    private static final long SAVE_DEBOUNCE_MS = 2000; // Wait 2 seconds after last change before saving
    private final AtomicLong checklistRevision = new AtomicLong();
    private volatile long lastChecklistRevision = -1;

    private CollectionManager() {
        this(resolveCollectionFile());
    }

    CollectionManager(File collectionFile) {
        this.collectionFile = collectionFile;
        load();
    }

    private static File resolveCollectionFile() {
        File configDir = new File(FabricLoader.getInstance().getConfigDir().toFile(), "seymouranalyzer");
        if (!configDir.exists() && !configDir.mkdirs()) {
            SeymourAnalyzer.LOGGER.error("Failed to create seymouranalyzer config directory");
        }
        return new File(configDir, "collection.json");
    }

    public static CollectionManager getInstance() {
        if (INSTANCE == null) {
            INSTANCE = new CollectionManager();
        }
        return INSTANCE;
    }

    public void load() {
        synchronized (saveLock) {
            loadFailed = true;
            try {
                Map<String, ArmorPiece> loaded = new HashMap<>();
                int version = DataVersions.DATABASE;
                int loadedColorVersion = DataVersions.COLORS;
                if (!Files.notExists(collectionFile.toPath())) {
                    JsonObject json;
                    try (Reader reader = Files.newBufferedReader(collectionFile.toPath(), StandardCharsets.UTF_8)) {
                        json = GSON.fromJson(reader, JsonObject.class);
                    }
                    if (json == null) throw new IllegalArgumentException("Collection must be a JSON object");
                    version = json.has("databaseVersion") ? json.get("databaseVersion").getAsBigDecimal().intValueExact() : 0;
                    if (version > DataVersions.DATABASE) {
                        unsupportedDatabaseVersion = true;
                        SeymourAnalyzer.LOGGER.error("Collection database version {} is newer than supported version {}; refusing to overwrite it",
                            version, DataVersions.DATABASE);
                        return;
                    }
                    JsonObject pieces = json.has("pieces") ? json.getAsJsonObject("pieces") : json;
                    loadedColorVersion = json.has("pieces") && json.has("colorDataVersion")
                        ? json.get("colorDataVersion").getAsBigDecimal().intValueExact() : 0;
                    if (pieces == null) throw new IllegalArgumentException("Collection pieces must be an object");
                    for (var entry : pieces.entrySet()) {
                        if (!entry.getValue().isJsonObject()) {
                            throw new IllegalArgumentException("Invalid armor piece: " + entry.getKey());
                        }
                        loaded.put(entry.getKey(), GSON.fromJson(entry.getValue(), ArmorPiece.class));
                    }
                    if (loaded.isEmpty() && loadedColorVersion < DataVersions.COLORS) loadedColorVersion = DataVersions.COLORS;
                }
                collection.clear();
                collection.putAll(loaded);
                colorDataVersion = loadedColorVersion;
                unsupportedDatabaseVersion = false;
                loadFailed = false;
                isDirty.set(version < DataVersions.DATABASE);
                changeVersion.incrementAndGet();
                checklistRevision.incrementAndGet();
                SeymourAnalyzer.LOGGER.info("Loaded {} armor pieces from collection", collection.size());
            } catch (Exception e) {
                SeymourAnalyzer.LOGGER.error("Failed to load collection; saving is disabled until a successful reload", e);
            }
        }
    }

    public boolean save() {
        return saveSync();
    }

    /**
     * Save collection to disk
     * @param async If true, saves on background thread
     */
    public void save(boolean async) {
        if (async) {
            saveAsync();
        } else {
            saveSync();
        }
    }

    private boolean saveSync() {
        synchronized (saveLock) {
            if (unsupportedDatabaseVersion || loadFailed) {
                SeymourAnalyzer.LOGGER.error("Skipping collection save because loading failed or the database schema is unsupported");
                return false;
            }

            isSaving.set(true);
            long versionAtStart = changeVersion.get();
            try {
                JsonObject json = new JsonObject();
                json.addProperty("databaseVersion", DataVersions.DATABASE);
                json.addProperty("colorDataVersion", colorDataVersion);
                JsonObject pieces = new JsonObject();
                collection.forEach((uuid, piece) -> pieces.add(uuid, GSON.toJsonTree(piece)));
                json.add("pieces", pieces);

                AtomicFiles.write(collectionFile.toPath(), writer -> GSON.toJson(json, writer));

                isDirty.set(false);
                if (changeVersion.get() != versionAtStart) {
                    isDirty.set(true);
                }
                lastSaveTime = System.currentTimeMillis();
                SeymourAnalyzer.LOGGER.info("Saved {} armor pieces to collection", collection.size());
                return true;
            } catch (Exception e) {
                isDirty.set(true);
                SeymourAnalyzer.LOGGER.error("Failed to save collection", e);
                return false;
            } finally {
                isSaving.set(false);
            }
        }
    }

    private void saveAsync() {
        if (!saveQueued.compareAndSet(false, true)) return;

        SAVE_EXECUTOR.submit(() -> {
            try {
                Thread.sleep(100); // Brief delay to batch multiple rapid changes
                saveSync();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } finally {
                saveQueued.set(false);
            }
        });
    }

    /**
     * Mark collection as dirty (needs save). Will trigger async save after debounce period.
     */
    private void markDirty() {
        changeVersion.incrementAndGet();
        isDirty.set(true);
        lastSaveTime = System.currentTimeMillis();
    }

    /**
     * Called every tick to handle auto-save and cache regeneration
     */
    public void tick() {
        if (isDirty.get() && !isSaving.get() && !saveQueued.get()) {
            long timeSinceLastChange = System.currentTimeMillis() - lastSaveTime;
            if (timeSinceLastChange >= SAVE_DEBOUNCE_MS) {
                saveAsync();
            }
        }

        // Check if collection size changed and regenerate cache if needed
        checkAndRegenerateCache();
    }

    private void checkAndRegenerateCache() {
        if (!checklistNeedsRefresh()) return;
        ChestScanner scanner = SeymourAnalyzerClient.getScanner();
        if (scanner != null && (scanner.isScanningEnabled() || scanner.isExportingEnabled())) return;
        GuiScaleManager guiManager = GuiScaleManager.getInstance();
        if (guiManager != null && guiManager.isInModGui()) return;
        ChecklistCacheGenerator.requestGeneration();
    }

    public long getRevision() {
        return changeVersion.get();
    }

    public long getChecklistRevision() {
        return checklistRevision.get();
    }

    public boolean checklistNeedsRefresh() {
        return lastChecklistRevision != checklistRevision.get();
    }

    public record Snapshot(long revision, long checklistRevision, Map<String, ArmorPiece> pieces) {
        public String fingerprint() {
            try {
                MessageDigest digest = MessageDigest.getInstance("SHA-256");
                digest.update((DataVersions.COLORS + ":" + DataVersions.CHECKLIST_CACHE).getBytes(StandardCharsets.UTF_8));
                pieces.entrySet().stream().sorted(Map.Entry.comparingByKey()).forEach(entry -> {
                    ArmorPiece piece = entry.getValue();
                    String value = GSON.toJson(new String[]{entry.getKey(), piece.getPieceName(), piece.getHexcode(), piece.getProfileId()});
                    digest.update(value.getBytes(StandardCharsets.UTF_8));
                });
                return HexFormat.of().formatHex(digest.digest());
            } catch (java.security.NoSuchAlgorithmException e) {
                throw new IllegalStateException(e);
            }
        }
    }

    public Snapshot snapshot() {
        synchronized (saveLock) {
            Map<String, ArmorPiece> pieces = new HashMap<>();
            collection.forEach((uuid, piece) -> pieces.put(uuid, piece.copy()));
            return new Snapshot(changeVersion.get(), checklistRevision.get(), Map.copyOf(pieces));
        }
    }

    public boolean publishChecklist(Snapshot snapshot, BooleanSupplier publication) {
        synchronized (saveLock) {
            if (snapshot.checklistRevision() != checklistRevision.get()) return false;
            if (!publication.getAsBoolean()) return false;
            lastChecklistRevision = snapshot.checklistRevision();
            return true;
        }
    }

    public long applyBatch(Snapshot snapshot) {
        synchronized (saveLock) {
            if (snapshot.revision() != changeVersion.get()) {
                throw new IllegalStateException("Collection changed during rebuild; please retry");
            }
            boolean matchingChanged = snapshot.pieces().entrySet().stream().anyMatch(entry -> {
                ArmorPiece current = collection.get(entry.getKey());
                ArmorPiece updated = entry.getValue();
                return current == null || !java.util.Objects.equals(current.getPieceName(), updated.getPieceName())
                    || !java.util.Objects.equals(current.getHexcode(), updated.getHexcode())
                    || !java.util.Objects.equals(current.getProfileId(), updated.getProfileId());
            });
            snapshot.pieces().forEach((uuid, piece) -> collection.put(uuid, piece));
            if (matchingChanged) checklistRevision.incrementAndGet();
            markDirty();
            invalidateDerivedViews();
            return changeVersion.get();
        }
    }

    private void invalidateDerivedViews() {
        ItemSlotHighlighter.invalidateCachedItems();
        HexTooltipRenderer.getInstance().clearDbCache();
        schnerry.seymouranalyzer.render.InfoBoxRenderer.forceCloseHoveredDataCache();
    }

    /**
     * Force immediate synchronous save (use when stopping scan or on shutdown)
     */
    public void forceSync() {
        synchronized (saveLock) {
            if (isDirty.get()) {
                saveSync();
            }
        }
    }

    public boolean needsColorDataRebuild() {
        return !loadFailed && !unsupportedDatabaseVersion && !collection.isEmpty() && colorDataVersion < DataVersions.COLORS;
    }

    public boolean completeColorDataRebuild() {
        return completeColorDataRebuild(changeVersion.get());
    }

    public boolean completeColorDataRebuild(long expectedRevision) {
        synchronized (saveLock) {
            if (expectedRevision != changeVersion.get()) return false;
            if (loadFailed || unsupportedDatabaseVersion || colorDataVersion > DataVersions.COLORS) return false;
            int previousVersion = colorDataVersion;
            colorDataVersion = DataVersions.COLORS;
            markDirty();
            if (saveSync()) {
                return true;
            }
            colorDataVersion = previousVersion;
            markDirty();
            return false;
        }
    }

    public void addPiece(ArmorPiece piece) {
        addPiece(piece, SkyBlockProfileTracker.getActiveProfileId().orElse(null));
    }

    public void addPiece(ArmorPiece piece, String observedProfileId) {
        synchronized (saveLock) {
            if (piece.getUuid() == null) {
                piece.setUuid(UUID.randomUUID().toString());
            }
            // An unknown observation must not inherit a profile detected later.
            if (piece.isProfileUnassigned() && observedProfileId != null && !observedProfileId.isBlank()) {
                piece.setProfileId(observedProfileId);
            }
            collection.put(piece.getUuid(), piece);
            checklistRevision.incrementAndGet();
            invalidateDerivedViews();
            markDirty(); // Don't save immediately!
        }
    }

    public void removePiece(String uuid) {
        synchronized (saveLock) {
            if (collection.remove(uuid) == null) return;
            checklistRevision.incrementAndGet();
            invalidateDerivedViews();
            markDirty(); // Don't save immediately!
        }
    }

    @SuppressWarnings("unused") // Public API method
    public ArmorPiece getPiece(String uuid) {
        return collection.get(uuid);
    }

    public boolean hasPiece(String uuid) {
        return collection.containsKey(uuid);
    }

    public boolean updatePieceLocation(String uuid, ArmorPiece.ChestLocation newLocation) {
        return updatePieceLocation(uuid, newLocation, null);
    }

    public boolean updatePieceLocation(String uuid, ArmorPiece.ChestLocation newLocation, String observedProfileId) {
        synchronized (saveLock) {
            if (uuid == null || newLocation == null) return false;
            ArmorPiece piece = collection.get(uuid);
            if (piece == null) return false;

            boolean changed = false;
            if (piece.isProfileUnassigned()
                    && observedProfileId != null && !observedProfileId.isBlank()) {
                piece.setProfileId(observedProfileId);
                checklistRevision.incrementAndGet();
                changed = true;
            }

            ArmorPiece.ChestLocation cur = piece.getChestLocation();
            if (cur == null || cur.x != newLocation.x || cur.y != newLocation.y || cur.z != newLocation.z) {
                piece.setChestLocation(newLocation);
                changed = true;
            }
            if (changed) {
                markDirty();
                HexTooltipRenderer.getInstance().clearDbCache();
                schnerry.seymouranalyzer.render.InfoBoxRenderer.invalidateOwnedDeltaCache();
            }
            return changed;
        }
    }

    public void clear() {
        synchronized (saveLock) {
            collection.clear();
            checklistRevision.incrementAndGet();
            invalidateDerivedViews();
            markDirty();
            forceSync(); // Clear is important, save immediately
        }
    }

    public int size() {
        return collection.size();
    }
}
