package org.krmdemo.plansinstr.dashboard;

import org.krmdemo.plansinstr.dashboard.model.ExecutionView;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Currency;
import java.util.UUID;

/** Small fixtures for the tests. */
public final class TestData {

    public static final Instant T0 = Instant.parse("2026-12-01T14:00:00Z");
    public static final UUID PLAN_ID = new UUID(0, 1);

    private TestData() {
    }

    public static ExecutionView.PlanRef plan() {
        return new ExecutionView.PlanRef(PLAN_ID, "plan one", Currency.getInstance("USD"),
                new BigDecimal("8000.00"), new BigDecimal("10000.00"));
    }

    public static ExecutionView scheduled(int n, Instant due) {
        return ExecutionView.scheduled(new UUID(1, n), plan(), due);
    }
}
