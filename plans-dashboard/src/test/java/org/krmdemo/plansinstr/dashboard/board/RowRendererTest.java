package org.krmdemo.plansinstr.dashboard.board;

import org.junit.jupiter.api.Test;
import org.krmdemo.plansinstr.core.model.enums.AuditStatus;
import org.krmdemo.plansinstr.dashboard.model.ExecutionView;
import org.krmdemo.plansinstr.dashboard.model.ExecutionView.Amounts;
import org.krmdemo.plansinstr.dashboard.model.ExecutionView.Delay;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.ZoneId;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.krmdemo.plansinstr.dashboard.TestData.T0;
import static org.krmdemo.plansinstr.dashboard.TestData.scheduled;

class RowRendererTest {

    private final RowRenderer renderer = new RowRenderer(ZoneId.of("America/New_York"), T0);

    @Test
    void durations() {
        assertEquals("45s", RowRenderer.duration(Duration.ofSeconds(45)));
        assertEquals("3m 05s", RowRenderer.duration(Duration.ofSeconds(185)));
        assertEquals("1h 02m", RowRenderer.duration(Duration.ofMinutes(62)));
    }

    @Test
    void theTimeSlotOfARow() {
        // T0 + 47:12 = 14:47:12 UTC: slot #7 [14:00, 16:00), shown as the 2nd column
        RowModel row = renderer.render(scheduled(1, T0.plusSeconds(47 * 60 + 12)));
        assertEquals("2026-DEC-01 (Tue) #7", row.text().get("slot"));
        assertEquals("+47:12", row.text().get("slotOffset"));
        assertEquals("slot #7: 14:00–16:00 UTC · due 14:47:12 UTC (+47:12)", row.text().get("slotTip"));
        assertEquals("+119:59", RowRenderer.slotOffset(T0.plusSeconds(2 * 3600 - 1)));
    }

    @Test
    void aScheduledRowHasNoStartAndNoAmounts() {
        RowModel row = renderer.render(scheduled(1, T0.plusSeconds(600)));
        assertEquals("TO_BE_EXECUTED", row.phase());
        assertEquals("due 09:10:00", row.text().get("duration"));
        assertEquals("waiting", row.text().get("took"));
        assertEquals(600.0, row.vars().get("due"));
        assertNull(row.vars().get("s"));
        assertNull(row.vars().get("x"));
        assertEquals(10000.0, row.vars().get("tmax"));
        assertNull(row.vars().get("t0s"));
        assertNull(row.vars().get("r" + (RowRenderer.RETRY_SLOTS - 1) + "e"));
    }

    @Test
    void anExecutedRow() {
        ExecutionView v = scheduled(1, T0).started(T0.plusSeconds(10))
                .plusDelay(new Delay(Delay.Kind.RETRY, T0.plusSeconds(20), T0.plusSeconds(40)))
                .withStatus(AuditStatus.SWEPT_OUT, T0.plusSeconds(75))
                .withAmounts(new Amounts(new BigDecimal("12500"), null, new BigDecimal("4000"), new BigDecimal("2500")));
        RowModel row = renderer.render(v);
        assertEquals("EXECUTED", row.phase());
        assertEquals("SWEPT_OUT", row.status());
        assertEquals("1m 05s", row.text().get("duration"));
        assertEquals("1m 05s", row.text().get("took"));
        assertEquals("balance x: $12,500.00\nswept-out max L: $4,000.00\nthreshold band: $8,000.00 … $10,000.00"
                + "\ntotal swept: $2,500.00", row.text().get("scaleTip"));
        assertEquals("$2,500.00", row.text().get("totalSwept"));
        assertEquals("1", row.text().get("retries"));
        assertEquals(12500.0, row.vars().get("x"));
        assertNull(row.vars().get("a"));
        assertEquals(10.0, row.vars().get("s"));
        assertEquals(75.0, row.vars().get("e"));
        assertEquals(20.0, row.vars().get("r0s"));
        assertEquals(40.0, row.vars().get("r0e"));
    }

    @Test
    void aPlanLabelHasTwoLines() {
        var plan = new ExecutionView.PlanRef(java.util.UUID.randomUUID(),
                "rebalancing · user-03 · DDA …0003 → INV …0003", java.util.Currency.getInstance("USD"), null, null);
        assertEquals("rebalancing · user-03", plan.name());
        assertEquals("DDA …0003 → INV …0003", plan.accounts());
        var noAccounts = new ExecutionView.PlanRef(plan.planId(), "plan one", plan.currency(), null, null);
        assertEquals("plan one", noAccounts.name());
        assertEquals("", noAccounts.accounts());
    }

    @Test
    void axisAmountsAreShort() {
        java.util.Currency usd = java.util.Currency.getInstance("USD");
        assertEquals("$0", RowRenderer.compactMoney(0, usd));
        assertEquals("$750", RowRenderer.compactMoney(750, usd));
        assertEquals("$2.5k", RowRenderer.compactMoney(2500, usd));
        assertEquals("$15k", RowRenderer.compactMoney(15000, usd));
        assertEquals("\u2212$5k", RowRenderer.compactMoney(-5000, usd));
        assertEquals("$1.25M", RowRenderer.compactMoney(1_250_000, usd));
    }
}
