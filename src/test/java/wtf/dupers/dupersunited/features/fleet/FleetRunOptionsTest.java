package wtf.dupers.dupersunited.features.fleet;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class FleetRunOptionsTest {
    @Test
    void parsesScheduleOptionsBeforePayload() {
        assertEquals(new FleetRunOptions("hello there", 2_000L, 3_000L, false),
            FleetRunOptions.parse("delay:2s stagger:3s hello there"));
    }

    @Test
    void verboseIsOnlyAnOptionForMacroRuns() {
        assertEquals("verbose", FleetRunOptions.parse("verbose").payload());
        assertEquals(new FleetRunOptions("", null, null, true), FleetRunOptions.parse("verbose", true));
    }

    @Test
    void rejectsDuplicateAndOutOfRangeOptions() {
        assertThrows(IllegalArgumentException.class, () -> FleetRunOptions.parse("delay:1s delay:2s hi"));
        assertThrows(IllegalArgumentException.class, () -> FleetRunOptions.parse("stagger:24h hi"));
        assertThrows(IllegalArgumentException.class, () -> FleetRunOptions.parse("verbose verbose", true));
    }
}
