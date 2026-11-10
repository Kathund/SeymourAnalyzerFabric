package schnerry.seymouranalyzer.gambling;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.DyedItemColor;
import schnerry.seymouranalyzer.SeymourAnalyzer;
import schnerry.seymouranalyzer.data.ColorDatabase;
import schnerry.seymouranalyzer.util.ColorMath;
import schnerry.seymouranalyzer.util.AtomicFiles;

import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class RollStatsManager {
    public enum Source { COMMAND, VISITOR }

    public static final class RollRecord {
        public long timestamp;
        public Source source;
        public String pieceType;
        public String hex;
        public String closestName;
        public String closestHex;
        public double deltaE;
        public int absoluteDistance;
        public String tier;
        public List<MatchRecord> topMatches = new ArrayList<>();
    }

    public static final class MatchRecord {
        public String name;
        public String hex;
        public double deltaE;
        public int absoluteDistance;
        public String tier;
    }

    private static RollStatsManager instance;
    private final List<RollRecord> rolls = new ArrayList<>();
    private final Path path;
    private boolean loadFailed;
    private long revision;
    private long savedRevision;
    private boolean saving;
    private final SaveAction saveAction;
    private final ExecutorService writer = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "Seymour-Roll-History");
        thread.setDaemon(true);
        return thread;
    });

    @FunctionalInterface
    interface SaveAction {
        void write(Path path, List<RollRecord> records) throws Exception;
    }

    RollStatsManager(Path path) {
        this(path, (target, records) -> AtomicFiles.write(target,
            output -> new GsonBuilder().setPrettyPrinting().create().toJson(records, output)));
    }

    RollStatsManager(Path path, SaveAction saveAction) {
        this.path = path;
        this.saveAction = saveAction;
        load();
    }

    public static synchronized RollStatsManager getInstance() {
        if (instance == null) instance = new RollStatsManager(getPath());
        return instance;
    }

    public synchronized void record(ItemStack item, Source source) {
        GamblingRoller.RollColor color = GamblingRoller.getRollColor(item);
        DyedItemColor dyed = item.get(DataComponents.DYED_COLOR);
        if (color == null || dyed == null) return;

        record(color, GamblingRoller.getPieceTypeName(item), source, System.currentTimeMillis());
    }

    synchronized void record(GamblingRoller.RollColor color, String pieceType, Source source, long timestamp) {
        rolls.add(createRecord(color, pieceType, source, timestamp));
        revision++;
        requestSave();
    }

    static RollRecord createRecord(GamblingRoller.RollColor color, String pieceType, Source source, long timestamp) {
        GamblingRoller.GamblingMatch selected = color.selectedMatch();
        RollRecord record = new RollRecord();
        record.timestamp = timestamp;
        record.source = source;
        record.pieceType = pieceType;
        record.hex = color.hexString();
        record.closestName = color.closestName();
        record.closestHex = selected == null ? "" : selected.matchHex();
        record.deltaE = selected == null ? Double.NaN : selected.deltaE();
        record.absoluteDistance = absoluteDistance(color.rgb(), record.closestHex);
        record.tier = color.tier().label;

        for (GamblingRoller.GamblingMatch match : color.topMatches()) {
            MatchRecord topMatch = new MatchRecord();
            topMatch.name = match.name();
            topMatch.hex = match.matchHex();
            topMatch.deltaE = match.deltaE();
            topMatch.absoluteDistance = absoluteDistance(color.rgb(), match.matchHex());
            topMatch.tier = match.tier().label;
            record.topMatches.add(topMatch);
        }

        return record;
    }

    public synchronized List<RollRecord> getRolls() {
        return getLastRolls(rolls.size());
    }

    public synchronized List<RollRecord> getLastRolls(int limit) {
        int fromIndex = Math.max(0, rolls.size() - limit);
        List<RollRecord> recent = new ArrayList<>(rolls.subList(fromIndex, rolls.size()));
        java.util.Collections.reverse(recent);
        return recent;
    }

    private static int absoluteDistance(int rgb, String hex) {
        if (hex == null || hex.isBlank()) return 0;
        ColorMath.RGB target = ColorMath.hexToRgb(hex.replace("#", ""));
        return Math.abs(((rgb >> 16) & 0xFF) - target.r())
            + Math.abs(((rgb >> 8) & 0xFF) - target.g())
            + Math.abs((rgb & 0xFF) - target.b());
    }

    synchronized void load() {
        if (saving) throw new IllegalStateException("Flush roll history before reloading");
        loadFailed = true;
        if (Files.notExists(path)) {
            rolls.clear();
            loadFailed = false;
            savedRevision = revision;
            return;
        }
        try {
            RollRecord[] saved;
            try (Reader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
                saved = new Gson().fromJson(reader, RollRecord[].class);
            }
            if (saved == null) throw new IllegalArgumentException("Roll history must be a JSON array");
            List<RollRecord> loaded = new ArrayList<>();
            int repaired = 0;
            for (RollRecord record : saved) {
                if (record == null) throw new IllegalArgumentException("Roll history contains a null record");
                if (record.topMatches == null) record.topMatches = new ArrayList<>();
                if (hasMismatchedSelectedScore(record) || "T3".equals(record.tier) || "Fade T3".equals(record.tier)) {
                    try {
                        ColorDatabase colors = ColorDatabase.getInstance();
                        boolean changed = repairLegacyRecord(record, colors.getTargetColors(), colors.getFadeDyes());
                        changed |= repairLegacyFadeTierThree(record, colors.getTargetColors(), colors.getFadeDyes());
                        if (changed) repaired++;
                    } catch (Exception exception) {
                        SeymourAnalyzer.LOGGER.warn("Could not correct saved roll {}; preserving its existing data", record.hex, exception);
                    }
                }
                loaded.add(record);
            }
            if (repaired > 0) SeymourAnalyzer.LOGGER.info("Corrected selected-match scores for {} saved rolls", repaired);
            rolls.clear();
            rolls.addAll(loaded);
            loadFailed = false;
            savedRevision = revision;
        } catch (Exception exception) {
            SeymourAnalyzer.LOGGER.error("Failed to load roll statistics; saving is disabled until a successful reload", exception);
        }
    }

    private synchronized void requestSave() {
        if (loadFailed || saving || savedRevision == revision) return;
        saving = true;
        writer.execute(this::savePending);
    }

    private void savePending() {
        while (true) {
            List<RollRecord> snapshot;
            long snapshotRevision;
            synchronized (this) {
                snapshot = List.copyOf(rolls);
                snapshotRevision = revision;
            }
            try {
                saveAction.write(path, snapshot);
            } catch (Exception exception) {
                SeymourAnalyzer.LOGGER.error("Failed to save roll statistics; pending data retained for retry", exception);
                synchronized (this) {
                    saving = false;
                    notifyAll();
                }
                return;
            }
            synchronized (this) {
                savedRevision = snapshotRevision;
                if (savedRevision != revision) continue;
                saving = false;
                notifyAll();
                return;
            }
        }
    }

    public boolean flush() {
        requestSave();
        synchronized (this) {
            while (saving) {
                try {
                    wait();
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                    return false;
                }
            }
            return !loadFailed && savedRevision == revision;
        }
    }

    public static synchronized boolean flushIfInitialized() {
        return instance == null || instance.flush();
    }

    private static Path getPath() {
        return FabricLoader.getInstance().getConfigDir().resolve("seymouranalyzer").resolve("roll_stats.json");
    }

    private static boolean hasMismatchedSelectedScore(RollRecord record) {
        if (record.closestName == null || record.topMatches == null || record.topMatches.isEmpty()) return false;
        MatchRecord first = record.topMatches.getFirst();
        return first != null && !record.closestName.equals(first.name)
            && Objects.equals(record.closestHex, first.hex) && Double.compare(record.deltaE, first.deltaE) == 0
            && record.absoluteDistance == first.absoluteDistance;
    }

    static boolean repairLegacyRecord(RollRecord record, Map<String, String> normalColors, Map<String, String> fadeColors) {
        if (!hasMismatchedSelectedScore(record)) return false;
        MatchRecord selected = record.topMatches.stream()
            .filter(match -> match != null && record.closestName.equals(match.name)).findFirst().orElse(null);
        if (selected == null) {
            String target = normalColors.get(record.closestName);
            boolean isFade = false;
            if (target == null) {
                target = fadeColors.get(record.closestName);
                isFade = true;
            }
            if (target == null || record.hex == null) return false;
            selected = new MatchRecord();
            selected.hex = target;
            selected.deltaE = ColorMath.calculateDeltaE(record.hex.replace("#", ""), target);
            selected.absoluteDistance = absoluteDistance(Integer.parseInt(record.hex.replace("#", ""), 16), target);
            selected.tier = GamblingRoller.tierFromDeltaE(selected.deltaE, isFade).label;
        }
        boolean changed = !Objects.equals(record.closestHex, selected.hex) || Double.compare(record.deltaE, selected.deltaE) != 0
            || record.absoluteDistance != selected.absoluteDistance || !Objects.equals(record.tier, selected.tier);
        record.closestHex = selected.hex;
        record.deltaE = selected.deltaE;
        record.absoluteDistance = selected.absoluteDistance;
        record.tier = selected.tier;
        return changed;
    }

    static boolean repairLegacyFadeTierThree(RollRecord record, Map<String, String> normalColors,
                                             Map<String, String> fadeColors) {
        if (record.hex == null || record.deltaE <= 5.0 || !Double.isFinite(record.deltaE)
                || (!fadeColors.containsKey(record.closestName) && !"Fade T3".equals(record.tier))) return false;
        String pieceHex = record.hex.replace("#", "");
        String bestName = null;
        String bestHex = null;
        double bestDeltaE = Double.POSITIVE_INFINITY;
        for (Map.Entry<String, String> target : normalColors.entrySet()) {
            double deltaE = ColorMath.calculateDeltaE(pieceHex, target.getValue());
            if (deltaE < bestDeltaE) {
                bestName = target.getKey();
                bestHex = target.getValue();
                bestDeltaE = deltaE;
            }
        }
        if (bestName == null) return false;
        record.closestName = bestName;
        record.closestHex = bestHex;
        record.deltaE = bestDeltaE;
        record.absoluteDistance = absoluteDistance(Integer.parseInt(pieceHex, 16), bestHex);
        record.tier = GamblingRoller.tierFromDeltaE(bestDeltaE, false).label;
        return true;
    }
}
