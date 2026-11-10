package schnerry.seymouranalyzer.data;

import net.minecraft.client.Minecraft;
import schnerry.seymouranalyzer.analyzer.ColorAnalyzer;
import schnerry.seymouranalyzer.analyzer.PatternDetector;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Predicate;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;

public final class ColorDataRebuildManager {
    private static boolean prompted;
    private static final AtomicBoolean RUNNING = new AtomicBoolean();
    public enum Type { ANALYSIS, MATCHES, COLORS, WORDS, PATTERN }

    private ColorDataRebuildManager() {}

    public static void tick(Minecraft client) {
        if (client.player == null || client.level == null) {
            prompted = false;
            return;
        }
        if (prompted) return;
        prompted = true;
        CollectionManager manager = CollectionManager.getInstance();
        if (manager.needsColorDataRebuild()) {
            client.player.sendSystemMessage(Component.literal(
                "§e[Seymour] Color data was updated. Rebuild your saved color matches to use the new data. ")
                .append(Component.literal("§a[Rebuild now]").withStyle(style -> style
                    .withClickEvent(new ClickEvent.RunCommand("/seymour rebuild colors"))
                    .withHoverEvent(new HoverEvent.ShowText(Component.literal(
                        "Rebuild " + manager.size() + " saved pieces using color data version "
                            + DataVersions.COLORS + ". Uses the existing rebuild process and current settings. "
                            + "Profile assignments and locations are preserved."))))));
        }
    }
    public static boolean start(Type type, Consumer<String> feedback, Consumer<Exception> error) {
        CollectionManager manager = CollectionManager.getInstance();
        if (type == Type.COLORS && !manager.needsColorDataRebuild()) {
            feedback.accept("§7[Seymour] No color-data rebuild is pending.");
            return false;
        }
        if (!RUNNING.compareAndSet(false, true)) {
            feedback.accept("§e[Seymour] A collection rebuild is already running.");
            return false;
        }
        createWorker(() -> {
            try {
                feedback.accept("§a[Seymour] §7Rebuilding collection: preparing...");
                int updated = rebuild(manager, type, piece -> updatePiece(type, piece),
                    () -> ChecklistCacheGenerator.generateAllCaches((category, current, total) -> feedback.accept(
                        "§a[Seymour] §7Rebuilding collection: checklist §e" + current + "§7/§e" + total
                            + " §7- §e" + category + "§7...")), feedback);
                feedback.accept("§a[Seymour] §7Rebuilt " + type.name().toLowerCase(Locale.ROOT)
                    + " for §e" + updated + " §7pieces using current settings.");
            } catch (Exception exception) {
                feedback.accept("§c[Seymour] Rebuild failed: " + exception.getMessage());
                error.accept(exception);
            } finally {
                RUNNING.set(false);
            }
        }).start();
        return true;
    }

    static Thread createWorker(Runnable task) {
        Thread thread = new Thread(task, "CollectionRebuilder");
        // Do not inherit the game thread's elevated priority.
        thread.setPriority(Thread.MIN_PRIORITY + 2);
        return thread;
    }

    static int rebuild(CollectionManager manager, Type type, Predicate<ArmorPiece> update,
                       BooleanSupplier generateCaches, Consumer<String> feedback) {
        CollectionManager.Snapshot snapshot = manager.snapshot();
        int processed = 0;
        int updated = 0;
        int progressStep = Math.max(500, (int) Math.ceil(snapshot.pieces().size() / 20.0));
        long nextPause = System.nanoTime() + 2_000_000L;
        for (ArmorPiece piece : snapshot.pieces().values()) {
            if (update.test(piece)) updated++;
            if (System.nanoTime() >= nextPause) {
                java.util.concurrent.locks.LockSupport.parkNanos(1_000_000L);
                if (Thread.currentThread().isInterrupted()) throw new IllegalStateException("Collection rebuild interrupted");
                nextPause = System.nanoTime() + 2_000_000L;
            }
            processed++;
            if (processed % progressStep == 0 || processed == snapshot.pieces().size()) {
                feedback.accept("§a[Seymour] §7Rebuilding collection: §e" + processed + "§7/§e"
                    + snapshot.pieces().size() + " §7pieces...");
            }
        }
        long appliedRevision = manager.applyBatch(snapshot);
        if (type == Type.COLORS) {
            feedback.accept("§a[Seymour] §7Rebuilding collection: starting checklist regeneration...");
            if (!generateCaches.getAsBoolean()) throw new IllegalStateException("Checklist rebuild failed; please retry");
        }
        feedback.accept("§a[Seymour] §7Rebuilding collection: saving...");
        boolean saved = type == Type.COLORS ? manager.completeColorDataRebuild(appliedRevision) : manager.save();
        if (!saved) throw new IllegalStateException("Could not save the rebuilt collection; please retry");
        return updated;
    }

    private static boolean updatePiece(Type type, ArmorPiece piece) {
        if (type == Type.COLORS && (piece.getHexcode() == null || piece.getPieceName() == null)) {
            throw new IllegalStateException("Piece " + piece.getUuid() + " is missing its name or hex; color update is still pending");
        }
        if (piece.getHexcode() == null) return false;
        if (type == Type.WORDS) {
            piece.setWordMatch(PatternDetector.getInstance().detectWordMatch(piece.getHexcode()));
            return true;
        }
        if (type == Type.PATTERN) {
            piece.setSpecialPattern(PatternDetector.getInstance().detectPattern(piece.getHexcode()));
            return true;
        }
        if (piece.getPieceName() == null) return false;
        ColorAnalyzer.AnalysisResult analysis = ColorAnalyzer.getInstance().analyzeArmorColor(piece.getHexcode(), piece.getPieceName());
        if (type == Type.COLORS && (analysis == null || analysis.bestMatch() == null
                || analysis.top3Matches() == null || analysis.top3Matches().isEmpty())) {
            throw new IllegalStateException("Could not analyze piece " + piece.getUuid() + "; color update is still pending");
        }
        if (analysis == null) return false;
        if (type != Type.MATCHES) piece.applyBestMatch(analysis);
        if (type != Type.ANALYSIS && analysis.top3Matches() != null && !analysis.top3Matches().isEmpty()) {
            piece.applyTopMatches(analysis.top3Matches());
        }
        return true;
    }

}
