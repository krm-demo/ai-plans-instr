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
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NextRunPolicyTest {

    /** Saturday 5 Dec 2026, 10:30 UTC: due in slot #5. */
    private static final Instant DUE = Instant.parse("2026-12-05T10:30:00Z");
    private static final Clock COMPLETED = Clock.fixed(Instant.parse("2026-12-05T10:45:00Z"), ZoneOffset.UTC);

    private static PlanExecution finished(PlanFrequency frequency) {
        return PlanExecution.schedule(UUID.randomUUID(), plan(frequency), DUE);
    }

    private static PlanInstructions plan(PlanFrequency frequency) {
        return TestData.planInstr("500.00").toBuilder().planFrequency(frequency).build();
    }

    @Test
    @DisplayName("by frequency: the next matching slot, at the given fraction of it")
    void byFrequency() {
        NextRunPolicy policy = NextRunPolicy.byFrequency(COMPLETED, () -> 0.5);
        PlanFrequency weekly = PlanFrequency.weekly(DayOfWeek.MONDAY, 5);

        assertEquals(Optional.of(Instant.parse("2026-12-07T11:00:00Z")), policy.nextRunAfter(finished(weekly), plan(weekly)));
        assertEquals(Optional.empty(),
                policy.nextRunAfter(finished(PlanFrequency.oneTime(5)), plan(PlanFrequency.oneTime(5))));
    }

    @Test
    @DisplayName("the plan instructions as they are now decide; without a frequency there is no next run")
    void currentFrequencyApplies() {
        NextRunPolicy policy = NextRunPolicy.byFrequency(COMPLETED, () -> 0);
        PlanExecution daily = finished(PlanFrequency.daily(5));
        assertEquals(Optional.empty(), policy.nextRunAfter(daily, plan(PlanFrequency.oneTime(5))));
        assertEquals(Optional.of(Instant.parse("2026-12-05T12:00:00Z")),
                policy.nextRunAfter(daily, plan(PlanFrequency.EVERY_TIME_SLOT)));
        assertEquals(Optional.empty(), policy.nextRunAfter(daily, plan(null)));
    }

    @Test
    @DisplayName("a plan without a frequency is not scheduled")
    void frequencyRequired() {
        assertThrows(NullPointerException.class, () -> PlanExecution.schedule(UUID.randomUUID(), plan(null), DUE));
    }

    @Test
    @DisplayName("the execution's slot, label and offset are calculated from scheduledAt, not written")
    void slotIsCalculated() {
        PlanExecution execution = finished(PlanFrequency.daily(5));
        assertEquals(TimeSlot.of(5), execution.timeSlot());
        assertEquals("2026-DEC-05 (Sat) #5", execution.slotLabel());
        assertEquals(Duration.ofMinutes(30), execution.slotOffset());
        assertEquals(PlanFrequency.daily(5), execution.planFrequency());

        JsonMapper json = JsonMapper.builder().build();
        String text = json.writeValueAsString(execution);
        assertTrue(text.contains("\"planFrequency\":{\"kind\":\"DAILY\",\"timeSlot\":5}"), text);
        for (String calculated : new String[] {"slotLabel", "slotOffset", "\"timeSlot\":{", "\"timeSlot\":5,\"audit"}) {
            assertFalse(text.contains(calculated), calculated + " is calculated: " + text);
        }
        assertEquals(execution, json.readValue(text, PlanExecution.class));
    }
}
