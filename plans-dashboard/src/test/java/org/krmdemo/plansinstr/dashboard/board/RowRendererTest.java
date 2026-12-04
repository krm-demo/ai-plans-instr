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
    void aScheduledRowHasNoStartAndNoAmounts() {
        RowModel row = renderer.render(scheduled(1, T0.plusSeconds(600)));
        assertEquals("TO_BE_EXECUTED", row.phase());
        assertEquals("due 09:10:00", row.text().get("duration"));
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
        assertEquals("$2,500.00", row.text().get("totalSwept"));
        assertEquals("1", row.text().get("retries"));
        assertEquals(12500.0, row.vars().get("x"));
        assertNull(row.vars().get("a"));
        assertEquals(10.0, row.vars().get("s"));
        assertEquals(75.0, row.vars().get("e"));
        assertEquals(20.0, row.vars().get("r0s"));
        assertEquals(40.0, row.vars().get("r0e"));
    }
}
