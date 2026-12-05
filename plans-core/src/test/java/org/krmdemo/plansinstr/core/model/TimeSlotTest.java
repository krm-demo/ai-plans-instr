package org.krmdemo.plansinstr.core.model;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class TimeSlotTest {

    private static final LocalDate SAT = LocalDate.of(2026, 12, 5);

    @Test
    @DisplayName("twelve two-hour slots cover a UTC day: #5 is [10:00, 12:00)")
    void slotsOfADay() {
        TimeSlot slot = TimeSlot.of(5);
        assertEquals(Instant.parse("2026-12-05T10:00:00Z"), slot.begin(SAT));
        assertEquals(TimeSlot.of(0), TimeSlot.of(Instant.parse("2026-12-05T00:00:00Z")));
        assertEquals(TimeSlot.of(5), TimeSlot.of(Instant.parse("2026-12-05T11:59:59.999Z")));
        assertEquals(TimeSlot.of(11), TimeSlot.of(Instant.parse("2026-12-05T23:00:00Z")));
        assertEquals("#5", slot.toString());
        assertThrows(IllegalArgumentException.class, () -> TimeSlot.of(12));
        assertThrows(IllegalArgumentException.class, () -> TimeSlot.of(-1));
    }

    @Test
    @DisplayName("an instant in a slot: at(date, fraction), its offset and its label")
    void instantInASlot() {
        Instant at = TimeSlot.of(5).at(SAT, 0.5);
        assertEquals(Instant.parse("2026-12-05T11:00:00Z"), at);
        assertEquals(Duration.ofHours(1), TimeSlot.offsetOf(at));
        assertEquals("2026-DEC-05 (Sat) #5", TimeSlot.label(at));
        assertEquals(TimeSlot.of(5).begin(SAT), TimeSlot.of(5).at(SAT, 0));
        assertEquals(TimeSlot.of(5), TimeSlot.of(TimeSlot.of(5).at(SAT, 0.9999999)));
        assertThrows(IllegalArgumentException.class, () -> TimeSlot.of(5).at(SAT, 1));
    }

    @Test
    @DisplayName("JSON: the index, a number")
    void json() {
        JsonMapper json = JsonMapper.builder().build();
        assertEquals("5", json.writeValueAsString(TimeSlot.of(5)));
        assertEquals(TimeSlot.of(5), json.readValue("5", TimeSlot.class));
    }
}
