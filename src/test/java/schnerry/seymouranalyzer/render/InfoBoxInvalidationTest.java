package schnerry.seymouranalyzer.render;

import org.junit.jupiter.api.Test;
import java.util.concurrent.Executors;
import static org.junit.jupiter.api.Assertions.*;

class InfoBoxInvalidationTest {
    @Test
    void backgroundInvalidationDoesNotMutateDataWhileItMayBeRendering() throws Exception {
        var uuid = InfoBoxRenderer.class.getDeclaredField("lastComputedUuid");
        uuid.setAccessible(true);
        Object previous = uuid.get(null);
        InfoBoxRenderer.refreshCacheInvalidation();
        try {
            uuid.set(null, "cached");
            try (var executor = Executors.newSingleThreadExecutor()) {
                executor.submit(InfoBoxRenderer::forceCloseHoveredDataCache).get();
            }
            assertEquals("cached", uuid.get(null));
            InfoBoxRenderer.refreshCacheInvalidation();
            assertNull(uuid.get(null));
            uuid.set(null, "owned");
            InfoBoxRenderer.invalidateOwnedDeltaCache();
            assertEquals("owned", uuid.get(null));
            InfoBoxRenderer.refreshCacheInvalidation();
            assertNull(uuid.get(null));
        } finally {
            uuid.set(null, previous);
        }
    }
}
