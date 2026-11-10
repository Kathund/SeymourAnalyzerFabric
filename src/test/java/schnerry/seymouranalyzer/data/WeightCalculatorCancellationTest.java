package schnerry.seymouranalyzer.data;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.CancellationException;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WeightCalculatorCancellationTest {
    @Test
    void interruptedCalculationStopsBeforeLoadingRulesOrReportingProgress() {
        Thread.currentThread().interrupt();
        try {
            assertThrows(CancellationException.class, () -> WeightCalculator.calculate(List.of(),
                ignored -> { throw new AssertionError("Cancelled calculation reported progress"); }));
            assertTrue(Thread.currentThread().isInterrupted());
        } finally {
            Thread.interrupted();
        }
    }

    @Test
    void interruptedChecklistWorkStopsBeforeIndexingPiecesOrMatchingTargets() {
        ArmorPiece piece = new ArmorPiece();
        piece.setPieceName("Seymour Helmet");
        piece.setHexcode("404040");
        WeightCalculator.ChecklistPieceIndex emptyIndex = WeightCalculator.ChecklistPieceIndex.create(List.of());
        Thread.currentThread().interrupt();
        try {
            assertThrows(CancellationException.class,
                () -> WeightCalculator.ChecklistPieceIndex.create(List.of(piece)));
            assertThrows(CancellationException.class, () -> WeightCalculator.maximumMatches(
                List.of(new WeightCalculator.ChecklistTarget("A", "404040", "helmet")), emptyIndex, 5));
        } finally {
            Thread.interrupted();
        }
    }
}
