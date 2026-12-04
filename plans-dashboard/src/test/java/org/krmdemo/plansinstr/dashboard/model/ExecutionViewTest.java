package org.krmdemo.plansinstr.dashboard.model;

import org.junit.jupiter.api.Test;
import org.krmdemo.plansinstr.core.model.enums.AuditStatus;
import org.krmdemo.plansinstr.dashboard.model.ExecutionView.Amounts;
import org.krmdemo.plansinstr.dashboard.model.ExecutionView.Delay;

import java.math.BigDecimal;
import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.krmdemo.plansinstr.dashboard.TestData.T0;
import static org.krmdemo.plansinstr.dashboard.TestData.scheduled;

class ExecutionViewTest {

    @Test
    void phaseFollowsStartAndFinalStatus() {
        ExecutionView v = scheduled(1, T0);
        assertEquals(ExecutionPhase.TO_BE_EXECUTED, v.phase());
        v = v.started(T0.plusSeconds(2));
        assertEquals(ExecutionPhase.BEING_EXECUTED, v.phase());
        v = v.withStatus(AuditStatus.CHECK_ONE_PASSED, T0.plusSeconds(5));
        assertEquals(ExecutionPhase.BEING_EXECUTED, v.phase());
        assertNull(v.finishedAt());
        v = v.withStatus(AuditStatus.CHECK_ONE_PASSED.failure(true), T0.plusSeconds(9));
        assertEquals(ExecutionPhase.EXECUTED, v.phase());
        assertEquals(T0.plusSeconds(9), v.finishedAt());
        assertEquals(Duration.ofSeconds(7), v.durationAt(T0.plusSeconds(100)));
    }

    @Test
    void aRetryWaitCountsOneRetry() {
        ExecutionView v = scheduled(1, T0).started(T0)
                .plusDelay(new Delay(Delay.Kind.THROTTLE, T0, T0.plusSeconds(5)))
                .plusDelay(new Delay(Delay.Kind.RETRY, T0.plusSeconds(8), T0.plusSeconds(28)));
        assertEquals(1, v.retries());
        assertEquals(2, v.delays().size());
    }

    @Test
    void totalSweptOnlyForAMoneyMove() {
        ExecutionView running = scheduled(1, T0).started(T0).withStatus(AuditStatus.CHECK_LOW_PASSED, T0);
        Amounts swept = new Amounts(BigDecimal.ONE, BigDecimal.TEN, null, BigDecimal.ONE);
        assertThrows(IllegalArgumentException.class, () -> running.withAmounts(swept));
        ExecutionView done = running.withStatus(AuditStatus.SWEPT_IN, T0.plusSeconds(3)).withAmounts(swept);
        assertEquals(BigDecimal.ONE, done.amounts().totalSwept());
    }

    @Test
    void finishedNeedsAStart() {
        assertThrows(IllegalArgumentException.class,
                () -> scheduled(1, T0).withStatus(AuditStatus.CHECK_ONE_FAILED, T0));
    }
}
