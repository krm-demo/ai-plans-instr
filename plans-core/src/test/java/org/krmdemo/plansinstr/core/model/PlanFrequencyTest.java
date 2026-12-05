package org.krmdemo.plansinstr.core.model;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class PlanFrequencyTest {

    /** Saturday 5 Dec 2026, slot #5 = [10:00, 12:00) New York. */
    private static final TimeSlot SAT_5 = TimeSlot.of(LocalDate.of(2026, 12, 5), 5);
    /** Completed inside its own slot. */
    private static final Instant ON_TIME = SAT_5.at(0.75);

    private static TimeSlot slot(int year, int month, int day, int index) {
        return TimeSlot.of(LocalDate.of(year, month, day), index);
    }

    @Test
    @DisplayName("the next slot of every frequency, after an execution that completed in its own slot")
    void nextSlot() {
        assertEquals(Optional.empty(), PlanFrequency.ONE_TIME.next(SAT_5, ON_TIME));
        assertEquals(Optional.of(slot(2026, 12, 5, 6)), PlanFrequency.EVERY_TIME_SLOT.next(SAT_5, ON_TIME));
        assertEquals(Optional.of(slot(2026, 12, 6, 5)), PlanFrequency.DAILY.next(SAT_5, ON_TIME));
        assertEquals(Optional.of(slot(2026, 12, 7, 5)),
                PlanFrequency.weekly(DayOfWeek.MONDAY).next(SAT_5, ON_TIME));
        assertEquals(Optional.of(slot(2026, 12, 12, 5)),
                PlanFrequency.weekly(DayOfWeek.SATURDAY).next(SAT_5, ON_TIME));   // not the same day again
        assertEquals(Optional.of(slot(2027, 1, 5, 5)), PlanFrequency.monthly(5).next(SAT_5, ON_TIME));
        assertEquals(Optional.of(slot(2026, 12, 15, 5)), PlanFrequency.twiceAMonth(1, 15).next(SAT_5, ON_TIME));
        assertEquals(Optional.of(slot(2027, 1, 1, 5)),
                PlanFrequency.twiceAMonth(1, 15).next(slot(2026, 12, 15, 5), slot(2026, 12, 15, 5).at(0.1)));
    }

    @Test
    @DisplayName("an execution that completes late does not schedule its successor into the past")
    void completedLate() {
        Instant twoSlotsLater = slot(2026, 12, 5, 7).at(0.5);
        assertEquals(Optional.of(slot(2026, 12, 5, 8)), PlanFrequency.EVERY_TIME_SLOT.next(SAT_5, twoSlotsLater));

        Instant nextDayAfternoon = slot(2026, 12, 6, 7).at(0.5);    // after Sunday's #5 already began
        assertEquals(Optional.of(slot(2026, 12, 7, 5)), PlanFrequency.DAILY.next(SAT_5, nextDayAfternoon));
    }

    @Test
    @DisplayName("a day of month that a month does not have means its last day")
    void shortMonths() {
        TimeSlot jan31 = slot(2027, 1, 31, 5);
        assertEquals(Optional.of(slot(2027, 2, 28, 5)), PlanFrequency.monthly(31).next(jan31, jan31.at(0.5)));
        TimeSlot feb15 = slot(2027, 2, 15, 5);
        assertEquals(Optional.of(slot(2027, 2, 28, 5)),
                PlanFrequency.twiceAMonth(15, 30).next(feb15, feb15.at(0.5)));
    }

    @Test
    @DisplayName("invalid parameters are rejected")
    void validation() {
        assertThrows(NullPointerException.class, () -> PlanFrequency.weekly(null));
        assertThrows(IllegalArgumentException.class, () -> PlanFrequency.monthly(0));
        assertThrows(IllegalArgumentException.class, () -> PlanFrequency.monthly(32));
        assertThrows(IllegalArgumentException.class, () -> PlanFrequency.twiceAMonth(15, 15));
    }

    @Test
    @DisplayName("JSON: the kind and the parameters, read back to an equal frequency")
    void json() {
        JsonMapper json = JsonMapper.builder().build();
        List<PlanFrequency> all = List.of(PlanFrequency.ONE_TIME, PlanFrequency.EVERY_TIME_SLOT, PlanFrequency.DAILY,
                PlanFrequency.weekly(DayOfWeek.MONDAY), PlanFrequency.monthly(31), PlanFrequency.twiceAMonth(1, 15));
        for (PlanFrequency frequency : all) {
            String text = json.writeValueAsString(frequency);
            assertEquals(frequency, json.readValue(text, PlanFrequency.class), text);
        }
        assertEquals("{\"kind\":\"ONE_TIME\"}", json.writeValueAsString(PlanFrequency.ONE_TIME));
        assertEquals("{\"kind\":\"WEEKLY\",\"dayOfWeek\":\"MONDAY\"}",
                json.writeValueAsString(PlanFrequency.weekly(DayOfWeek.MONDAY)));
        assertEquals("{\"kind\":\"TWICE_A_MONTH\",\"firstDay\":1,\"secondDay\":15}",
                json.writeValueAsString(PlanFrequency.twiceAMonth(1, 15)));
    }
}
