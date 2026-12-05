package org.krmdemo.plansinstr.core.model;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import java.time.DayOfWeek;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class PlanFrequencyTest {

    /** Saturday 5 Dec 2026, 10:30 UTC: due in slot #5. */
    private static final Instant DUE = Instant.parse("2026-12-05T10:30:00Z");
    /** Completed in the same slot. */
    private static final Instant DONE = Instant.parse("2026-12-05T10:45:00Z");

    private static Optional<Instant> slotBegin(String utc) {
        return Optional.of(Instant.parse(utc));
    }

    private static Optional<Instant> next(PlanFrequency frequency) {
        return frequency.next(DUE, DONE, 0);     // fraction 0: the slot's begin
    }

    @Test
    @DisplayName("the next run of every frequency: the first matching slot after the run and its completion")
    void nextRun() {
        assertEquals(Optional.empty(), next(PlanFrequency.oneTime(5)));
        assertEquals(slotBegin("2026-12-05T12:00:00Z"), next(PlanFrequency.EVERY_TIME_SLOT));
        assertEquals(slotBegin("2026-12-06T10:00:00Z"), next(PlanFrequency.daily(5)));
        assertEquals(slotBegin("2026-12-05T16:00:00Z"), next(PlanFrequency.daily(8)));     // later today
        assertEquals(slotBegin("2026-12-07T10:00:00Z"), next(PlanFrequency.weekly(DayOfWeek.MONDAY, 5)));
        assertEquals(slotBegin("2026-12-12T10:00:00Z"), next(PlanFrequency.weekly(DayOfWeek.SATURDAY, 5)));
        assertEquals(slotBegin("2027-01-05T10:00:00Z"), next(PlanFrequency.monthly(5, 5)));
        assertEquals(slotBegin("2026-12-15T10:00:00Z"), next(PlanFrequency.twiceAMonth(1, 15, 5)));
    }

    @Test
    @DisplayName("a late completion does not schedule the next run into the past")
    void completedLate() {
        Instant late = Instant.parse("2026-12-06T11:00:00Z");        // after Sunday's #5 began
        assertEquals(slotBegin("2026-12-07T10:00:00Z"), PlanFrequency.daily(5).next(DUE, late, 0));
        assertEquals(slotBegin("2026-12-06T12:00:00Z"), PlanFrequency.EVERY_TIME_SLOT.next(DUE, late, 0));
    }

    @Test
    @DisplayName("the first run: the first matching slot after now, at the given fraction of it")
    void firstRun() {
        assertEquals(Instant.parse("2026-12-06T11:00:00Z"), PlanFrequency.oneTime(5).first(DUE, 0.5));
        assertEquals(Instant.parse("2026-12-05T21:00:00Z"), PlanFrequency.daily(10).first(DUE, 0.5));
    }

    @Test
    @DisplayName("a day of month that a month does not have means its last day")
    void shortMonths() {
        Instant jan31 = Instant.parse("2027-01-31T10:30:00Z");
        assertEquals(slotBegin("2027-02-28T10:00:00Z"), PlanFrequency.monthly(31, 5).next(jan31, jan31, 0));
        Instant feb15 = Instant.parse("2027-02-15T10:30:00Z");
        assertEquals(slotBegin("2027-02-28T10:00:00Z"), PlanFrequency.twiceAMonth(15, 30, 5).next(feb15, feb15, 0));
    }

    @Test
    @DisplayName("invalid parameters are rejected")
    void validation() {
        assertThrows(NullPointerException.class, () -> PlanFrequency.weekly(null, 5));
        assertThrows(NullPointerException.class, () -> new PlanFrequency.Daily(null));
        assertThrows(IllegalArgumentException.class, () -> PlanFrequency.daily(12));
        assertThrows(IllegalArgumentException.class, () -> PlanFrequency.monthly(0, 5));
        assertThrows(IllegalArgumentException.class, () -> PlanFrequency.monthly(32, 5));
        assertThrows(IllegalArgumentException.class, () -> PlanFrequency.twiceAMonth(15, 15, 5));
    }

    @Test
    @DisplayName("JSON: the kind, the parameters and the slot, read back to an equal frequency")
    void json() {
        JsonMapper json = JsonMapper.builder().build();
        List<PlanFrequency> all = List.of(PlanFrequency.oneTime(5), PlanFrequency.EVERY_TIME_SLOT,
                PlanFrequency.daily(5), PlanFrequency.weekly(DayOfWeek.MONDAY, 5), PlanFrequency.monthly(31, 5),
                PlanFrequency.twiceAMonth(1, 15, 5));
        for (PlanFrequency frequency : all) {
            String text = json.writeValueAsString(frequency);
            assertEquals(frequency, json.readValue(text, PlanFrequency.class), text);
        }
        assertEquals("{\"kind\":\"EVERY_TIME_SLOT\"}", json.writeValueAsString(PlanFrequency.EVERY_TIME_SLOT));
        assertEquals("{\"kind\":\"WEEKLY\",\"dayOfWeek\":\"MONDAY\",\"timeSlot\":5}",
                json.writeValueAsString(PlanFrequency.weekly(DayOfWeek.MONDAY, 5)));
    }
}
