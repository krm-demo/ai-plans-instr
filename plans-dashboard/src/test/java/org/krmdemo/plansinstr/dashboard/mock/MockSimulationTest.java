package org.krmdemo.plansinstr.dashboard.mock;

import org.junit.jupiter.api.Test;
import org.krmdemo.plansinstr.core.model.enums.AuditStatus;
import org.krmdemo.plansinstr.dashboard.model.ExecutionView;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.krmdemo.plansinstr.dashboard.TestData.T0;

class MockSimulationTest {

    private static final Duration PERIOD = Duration.ofMinutes(10);

    private static List<ExecutionView> play(long seed, Duration howLong) {
        List<ExecutionView> out = new ArrayList<>();
        MockSimulation sim = new MockSimulation(seed, 6, T0, PERIOD, out::add);
        sim.advanceTo(T0.plus(howLong));
        return out;
    }

    @Test
    void theSameSeedPlaysTheSameExecutions() {
        assertEquals(play(7, Duration.ofHours(3)), play(7, Duration.ofHours(3)));
    }

    @Test
    void statesComeInTimeOrderAndFollowTheStateMachine() {
        List<ExecutionView> states = play(42, Duration.ofHours(6));
        Map<UUID, List<ExecutionView>> byExecution = new LinkedHashMap<>();
        states.forEach(v -> byExecution.computeIfAbsent(v.executionId(), id -> new ArrayList<>()).add(v));
        assertTrue(byExecution.size() > 100, "executions played: " + byExecution.size());

        Set<AuditStatus> seenFinal = new java.util.HashSet<>();
        for (List<ExecutionView> history : byExecution.values()) {
            assertEquals(AuditStatus.SCHEDULED, history.getFirst().auditStatus());
            for (int i = 1; i < history.size(); i++) {
                AuditStatus from = history.get(i - 1).auditStatus();
                AuditStatus to = history.get(i).auditStatus();
                assertTrue(from == to || allowed(from, to), from + " -> " + to);
                assertFalse(from.isFinal(), "an event after the final status " + from);
            }
            ExecutionView last = history.getLast();
            if (last.auditStatus().isFinal()) {
                seenFinal.add(last.auditStatus());
                assertNotNull(last.startedAt());
                assertFalse(last.finishedAt().isBefore(last.startedAt()));
                for (ExecutionView.Delay d : last.delays()) {
                    assertFalse(d.from().isBefore(last.startedAt()), "a wait before the start");
                    assertFalse(d.to().isAfter(last.finishedAt()), "a wait after the finish");
                }
                assertEquals(last.delays().stream().filter(d -> d.kind() == ExecutionView.Delay.Kind.RETRY).count(),
                        last.retries());
                if (last.auditStatus().isSuccess()) {
                    assertNotNull(last.amounts().totalSwept());
                    assertTrue(last.amounts().totalSwept().signum() >= 0);
                }
            }
        }
        assertTrue(seenFinal.containsAll(Set.of(AuditStatus.SWEPT_IN, AuditStatus.SWEPT_OUT)), "seen: " + seenFinal);
        assertTrue(seenFinal.stream().anyMatch(AuditStatus::isFailed), "no failure in 6 hours: " + seenFinal);
    }

    @Test
    void eachPlanAlwaysHasItsNextExecution() {
        List<ExecutionView> out = new ArrayList<>();
        MockSimulation sim = new MockSimulation(3, 4, T0, PERIOD, out::add);
        Instant end = T0.plus(Duration.ofHours(2));
        sim.advanceTo(end);
        Map<UUID, ExecutionView> latest = new LinkedHashMap<>();
        out.forEach(v -> latest.put(v.executionId(), v));
        for (ExecutionView.PlanRef plan : sim.plans()) {
            long open = latest.values().stream()
                    .filter(v -> v.plan().planId().equals(plan.planId()) && !v.auditStatus().isFinal())
                    .count();
            assertEquals(1, open, "open executions of " + plan.title());
        }
        assertEquals(end, sim.now());
    }

    private static boolean allowed(AuditStatus from, AuditStatus to) {
        if (to.isFailed()) {
            return to == from.failure(true) || to == from.failure(false);
        }
        return switch (from) {
            case SCHEDULED -> to == AuditStatus.CHECK_ONE_PASSED;
            case CHECK_ONE_PASSED -> to == AuditStatus.LOW_BALANCE || to == AuditStatus.HIGH_BALANCE;
            case LOW_BALANCE, HIGH_BALANCE -> to == from.checkPassed();
            case CHECK_LOW_PASSED, CHECK_HIGH_PASSED -> to == from.swept();
            default -> false;
        };
    }
}
