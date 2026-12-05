package org.krmdemo.plansinstr.core.model;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TimeSlotTest {

    private static final ZoneId NY = TimeSlot.DEFAULT_ZONE;
    private static final LocalDate SAT = LocalDate.of(2026, 12, 5);

    @Test
    @DisplayName("twelve two-hour slots cover a day: #5 is [10:00, 12:00) local time")
    void slotsOfADay() {
        TimeSlot slot = TimeSlot.of(SAT, 5);
        assertEquals(Instant.parse("2026-12-05T15:00:00Z"), slot.begin());   // 10:00 EST
        assertEquals(Instant.parse("2026-12-05T17:00:00Z"), slot.end());
        assertEquals(Duration.ofHours(2), slot.length());
        assertEquals("2026-DEC-05 (Sat) #5", slot.toString());

        assertEquals(TimeSlot.of(SAT, 0), TimeSlot.of(Instant.parse("2026-12-05T05:00:00Z"), NY));   // 00:00
        assertEquals(TimeSlot.of(SAT, 11), TimeSlot.of(Instant.parse("2026-12-06T04:59:59.999Z"), NY)); // 23:59
        assertEquals(TimeSlot.of(SAT.plusDays(1), 0), TimeSlot.of(SAT, 11).next());
        assertThrows(IllegalArgumentException.class, () -> TimeSlot.of(SAT, 12));
    }

    @Test
    @DisplayName("an instant inside the slot: at(fraction) and its offset, to the millisecond")
    void offsetInsideTheSlot() {
        TimeSlot slot = TimeSlot.of(SAT, 5);
        Instant at = slot.at(0.5);
        assertEquals(Instant.parse("2026-12-05T16:00:00Z"), at);
        assertEquals(Duration.ofHours(1), slot.offsetOf(at));
        assertEquals(slot.begin(), slot.at(0));
        assertTrue(slot.contains(slot.at(0.9999999)));
        assertFalse(slot.contains(slot.end()));
        assertThrows(IllegalArgumentException.class, () -> slot.at(1));
        assertThrows(IllegalArgumentException.class, () -> slot.offsetOf(slot.end()));
    }

    @Test
    @DisplayName("the slot that holds a daylight saving change is an hour shorter or longer")
    void daylightSaving() {
        assertEquals(Duration.ofHours(1), TimeSlot.of(LocalDate.of(2026, 3, 8), 1).length());   // 02:00 → 03:00
        assertEquals(Duration.ofHours(3), TimeSlot.of(LocalDate.of(2026, 11, 1), 0).length());  // 01:00 twice
    }

    @Test
    @DisplayName("ordered by begin; JSON is the date, the index and the zone")
    void orderAndJson() {
        TimeSlot a = TimeSlot.of(SAT, 5);
        TimeSlot b = a.next();
        assertTrue(a.compareTo(b) < 0 && b.isAfter(a));

        JsonMapper json = JsonMapper.builder().build();
        String text = json.writeValueAsString(a);
        assertEquals("{\"date\":\"2026-12-05\",\"index\":5,\"zone\":\"America/New_York\"}", text);
        assertEquals(a, json.readValue(text, TimeSlot.class));
        assertEquals(a, a.toBuilder().build());
    }
}
