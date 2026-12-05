package org.krmdemo.plansinstr.exec;

import org.krmdemo.plansinstr.core.model.PlanExecution;
import org.krmdemo.plansinstr.core.model.PlanFrequency;
import org.krmdemo.plansinstr.core.model.PlanInstructions;
import org.krmdemo.plansinstr.core.model.TimeSlot;
import org.krmdemo.plansinstr.exec.SweepSagaPipeline.NextRunPolicy;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NextRunPolicyTest {

    /** Saturday 5 Dec 2026, slot #5 = [10:00, 12:00) New York = [15:00, 17:00) UTC. */
    private static final TimeSlot SAT_5 = TimeSlot.of(LocalDate.of(2026, 12, 5), 5);
    private static final Instant DUE = SAT_5.at(0.25);    // 10:30
    private static final Clock COMPLETED = Clock.fixed(SAT_5.at(0.5), TimeSlot.DEFAULT_ZONE);

    private static PlanExecution finished(PlanFrequency frequency) {
        return PlanExecution.schedule(UUID.randomUUID(), plan(frequency), SAT_5, DUE);
    }

    private static PlanInstructions plan(PlanFrequency frequency) {
        return TestData.planInstr("500.00").toBuilder().planFrequency(frequency).build();
    }

    @Test
    @DisplayName("by frequency: the next slot, and the given fraction of it")
    void byFrequency() {
        NextRunPolicy policy = NextRunPolicy.byFrequency(COMPLETED, () -> 0.5);
        PlanFrequency weekly = PlanFrequency.weekly(DayOfWeek.MONDAY);

        assertEquals(Optional.of(Instant.parse("2026-12-07T16:00:00Z")),       // Mon 11:00 New York
                policy.nextRunAfter(finished(weekly), plan(weekly)));
        assertEquals(Optional.empty(), policy.nextRunAfter(finished(PlanFrequency.ONE_TIME), plan(PlanFrequency.ONE_TIME)));
    }

    @Test
    @DisplayName("the plan instructions as they are now decide: a plan changed to one-time is not rescheduled")
    void currentFrequencyApplies() {
        NextRunPolicy policy = NextRunPolicy.byFrequency(COMPLETED, () -> 0);
        assertEquals(Optional.empty(), policy.nextRunAfter(finished(PlanFrequency.DAILY), plan(PlanFrequency.ONE_TIME)));
        assertEquals(Optional.of(SAT_5.next().begin()),
                policy.nextRunAfter(finished(PlanFrequency.ONE_TIME), plan(PlanFrequency.EVERY_TIME_SLOT)));
        assertEquals(Optional.empty(), policy.nextRunAfter(finished(PlanFrequency.DAILY), plan(null)),
                "no frequency means one-time");
    }

    @Test
    @DisplayName("an execution is due inside its slot; the slot is written, the offset is calculated")
    void executionInItsSlot() {
        PlanExecution execution = finished(PlanFrequency.DAILY);
        assertEquals(Duration.ofMinutes(30), execution.slotOffset());
        assertEquals(PlanFrequency.DAILY, execution.planFrequency());
        assertThrows(IllegalArgumentException.class,
                () -> PlanExecution.schedule(UUID.randomUUID(), plan(null), SAT_5, SAT_5.end()));

        JsonMapper json = JsonMapper.builder().build();
        String text = json.writeValueAsString(execution);
        assertTrue(text.contains("\"timeSlot\":{\"date\":\"2026-12-05\",\"index\":5,\"zone\":\"America/New_York\"}"), text);
        assertTrue(text.contains("\"planFrequency\":{\"kind\":\"DAILY\"}"), text);
        assertFalse(text.contains("slotOffset") || text.contains("\"frequency\""), "calculated: " + text);
        assertEquals(execution, json.readValue(text, PlanExecution.class));
    }

    @Test
    @DisplayName("a row written before time slots existed gets the slot of its scheduledAt")
    void oldRowWithoutSlot() {
        PlanExecution execution = finished(PlanFrequency.DAILY);
        JsonMapper json = JsonMapper.builder().build();
        String old = json.writeValueAsString(execution).replaceFirst("\"timeSlot\":\\{[^}]*},", "");
        assertFalse(old.contains("timeSlot"), old);
        assertEquals(SAT_5, json.readValue(old, PlanExecution.class).timeSlot());
    }
}
