package schnerry.seymouranalyzer.util;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class SkyBlockProfileTrackerTest {
    private static final String PROFILE_A = "aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa";
    private static final String PROFILE_B = "bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb";
    private static final Instant NAME_TIME = Instant.parse("2026-11-09T12:00:00Z");
    private static final Instant ID_TIME = NAME_TIME.plusSeconds(2);
    private final Map<String, String> profiles = new HashMap<>();

    @BeforeEach
    @AfterEach
    void resetTracker() {
        SkyBlockProfileTracker.reset();
    }

    @Test
    void switchInvalidatesPreviousProfileUntilLatestPairIsComplete() {
        receive("You are playing on profile: Apple");
        receive("Profile ID: " + PROFILE_A);
        assertEquals(PROFILE_A, SkyBlockProfileTracker.getActiveProfileId().orElseThrow());

        receive("Your profile was changed to: Banana");
        assertFalse(SkyBlockProfileTracker.hasActiveProfile());
        assertTrue(SkyBlockProfileTracker.getActiveProfileId().isEmpty());
        assertTrue(SkyBlockProfileTracker.getActiveProfileName().isEmpty());
        assertTrue(SkyBlockProfileTracker.getLastProfileDetection().isEmpty());
        assertEquals("Banana", SkyBlockProfileTracker.getPendingProfileName().orElseThrow());
        assertEquals(Map.of(PROFILE_A, "Apple"), profiles);

        receive("Profile ID: " + PROFILE_B);
        assertEquals(PROFILE_B, SkyBlockProfileTracker.getActiveProfileId().orElseThrow());
        assertEquals("Banana", SkyBlockProfileTracker.getActiveProfileName().orElseThrow());
        assertTrue(SkyBlockProfileTracker.getPendingProfileName().isEmpty());
        assertEquals(Map.of(PROFILE_A, "Apple", PROFILE_B, "Banana"), profiles);
    }

    @Test
    void connectionResetClearsConfirmedAndPendingStateWithoutChangingSavedNames() {
        receive("You are playing on profile: Apple");
        receive("Profile ID: " + PROFILE_A);
        SkyBlockProfileTracker.reset();
        assertEmptyTracker();

        receive("Your profile was changed to: Banana");
        SkyBlockProfileTracker.reset();
        receive("Profile ID: " + PROFILE_B);
        assertEmptyTracker();
        assertEquals(Map.of(PROFILE_A, "Apple"), profiles);
    }

    @Test
    void registeredConnectionEventsClearConfirmedAndPendingProfiles() {
        SkyBlockProfileTracker.register();
        receive("You are playing on profile: Apple");
        receive("Profile ID: " + PROFILE_A);
        ClientPlayConnectionEvents.JOIN.invoker().onPlayReady(null, null, null);
        assertEmptyTracker();

        receive("Your profile was changed to: Banana");
        ClientPlayConnectionEvents.DISCONNECT.invoker().onPlayDisconnect(null, null);
        receive("Profile ID: " + PROFILE_B);
        assertEmptyTracker();
        assertEquals(Map.of(PROFILE_A, "Apple"), profiles);
    }

    @Test
    void successiveNameMessagesUseLatestNameAndTimestamp() {
        receive("You are playing on profile: Apple");
        SkyBlockProfileTracker.handleMessage("Your profile was changed to: Banana (Co-op)", false,
            NAME_TIME.plusSeconds(1), profiles::put);
        SkyBlockProfileTracker.handleMessage("Profile ID: " + PROFILE_B, false, ID_TIME, profiles::put);

        var detection = SkyBlockProfileTracker.getLastProfileDetection().orElseThrow();
        assertEquals("Banana", detection.profileName());
        assertEquals(NAME_TIME.plusSeconds(1), detection.nameReceivedAt());
        assertEquals("Your profile was changed to: Banana (Co-op)", detection.nameMessage());
        assertEquals(Map.of(PROFILE_B, "Banana"), profiles);
    }

    @Test
    void ignoresIrrelevantMessagesAndOverlayNamesAndIds() {
        SkyBlockProfileTracker.handleMessage("You are playing on profile: Apple", true, NAME_TIME, profiles::put);
        receive("Profile ID: " + PROFILE_A);
        assertEmptyTracker();

        receive("You are playing on profile: Banana");
        receive("Unrelated message");
        SkyBlockProfileTracker.handleMessage("Your profile was changed to: Apple", true, NAME_TIME, profiles::put);
        SkyBlockProfileTracker.handleMessage("Profile ID: " + PROFILE_A, true, ID_TIME, profiles::put);
        assertEquals("Banana", SkyBlockProfileTracker.getPendingProfileName().orElseThrow());
        assertFalse(SkyBlockProfileTracker.hasActiveProfile());
        assertTrue(profiles.isEmpty());

        receive("Profile ID: " + PROFILE_B);
        receive("Unrelated message");
        receive("Profile ID: " + PROFILE_A);
        assertEquals(PROFILE_B, SkyBlockProfileTracker.getActiveProfileId().orElseThrow());
        assertEquals(Map.of(PROFILE_B, "Banana"), profiles);
    }

    @Test
    void repeatedValidSequencePreservesCasingFormattingAndDetectionTimes() {
        for (int repetition = 0; repetition < 2; repetition++) {
            SkyBlockProfileTracker.handleMessage(" §aYou are playing on profile: aPpLe (Co-op)§r ", false,
                NAME_TIME, profiles::put);
            SkyBlockProfileTracker.handleMessage(" §eProfile ID: " + PROFILE_A.toUpperCase() + "§r ", false,
                ID_TIME, profiles::put);

            var detection = SkyBlockProfileTracker.getLastProfileDetection().orElseThrow();
            assertTrue(SkyBlockProfileTracker.hasActiveProfile());
            assertEquals(PROFILE_A, detection.profileId());
            assertEquals("aPpLe", detection.profileName());
            assertEquals("You are playing on profile: aPpLe (Co-op)", detection.nameMessage());
            assertEquals(NAME_TIME, detection.nameReceivedAt());
            assertEquals("Profile ID: " + PROFILE_A.toUpperCase(), detection.switchMessage());
            assertEquals(ID_TIME, detection.switchedAt());
            assertEquals(Map.of(PROFILE_A, "aPpLe"), profiles);
        }
    }

    private void receive(String message) {
        SkyBlockProfileTracker.handleMessage(message, false, NAME_TIME, profiles::put);
    }

    private static void assertEmptyTracker() {
        assertFalse(SkyBlockProfileTracker.hasActiveProfile());
        assertTrue(SkyBlockProfileTracker.getActiveProfileId().isEmpty());
        assertTrue(SkyBlockProfileTracker.getActiveProfileName().isEmpty());
        assertTrue(SkyBlockProfileTracker.getPendingProfileName().isEmpty());
        assertTrue(SkyBlockProfileTracker.getLastProfileDetection().isEmpty());
    }
}
