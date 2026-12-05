package org.krmdemo.plansinstr.dashboard.board;

import org.junit.jupiter.api.Test;
import org.krmdemo.plansinstr.core.model.enums.AuditStatus;
import org.krmdemo.plansinstr.dashboard.model.ExecutionView;
import reactor.core.Disposable;

import java.time.Duration;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.krmdemo.plansinstr.dashboard.TestData.T0;
import static org.krmdemo.plansinstr.dashboard.TestData.scheduled;

class ExecutionBoardTest {

    private final ExecutionBoard board = new ExecutionBoard(
            new RowRenderer(ZoneOffset.UTC, T0), T0, 2, Duration.ofMinutes(30), 0.75);

    private static ExecutionView executed(int n) {
        return scheduled(n, T0).started(T0).withStatus(AuditStatus.CHECK_ONE_FAILED, T0.plusSeconds(n));
    }

    @Test
    void aSubscriberGetsASnapshotFirstThenTheChanges() {
        board.upsert(scheduled(1, T0));
        List<DashboardEvent> got = new ArrayList<>();
        Disposable d = board.events().subscribe(got::add);
        try {
            DashboardEvent.Snapshot snapshot = assertInstanceOf(DashboardEvent.Snapshot.class, got.getFirst());
            assertEquals(1, snapshot.rows().size());
            assertEquals(1, board.subscribers());

            board.upsert(scheduled(1, T0).started(T0.plusSeconds(1)));
            DashboardEvent.Execution e = assertInstanceOf(DashboardEvent.Execution.class, got.get(1));
            assertTrue(e.seq() > snapshot.rows().getFirst().seq());
            assertEquals("BEING_EXECUTED", e.row().phase());
            DashboardEvent.Summary s = assertInstanceOf(DashboardEvent.Summary.class, got.get(2));
            assertEquals(1, s.counts().get("BEING_EXECUTED"));
            assertEquals(0, s.counts().get("TO_BE_EXECUTED"));

            board.tick(T0.plusSeconds(90));
            DashboardEvent.Clock c = assertInstanceOf(DashboardEvent.Clock.class, got.getLast());
            assertEquals(90.0, c.vars().get("now"));
        } finally {
            d.dispose();
        }
        assertEquals(0, board.subscribers());
    }

    @Test
    void onlyTheNewestExecutedRowsStay() {
        List<DashboardEvent> got = new ArrayList<>();
        Disposable d = board.events().subscribe(got::add);
        try {
            for (int n = 1; n <= 3; n++) {
                board.upsert(executed(n));
            }
            board.upsert(scheduled(4, T0));
            DashboardEvent.Evicted evicted = got.stream()
                    .filter(DashboardEvent.Evicted.class::isInstance).map(DashboardEvent.Evicted.class::cast)
                    .findFirst().orElseThrow();
            assertEquals(executed(1).executionId().toString(), evicted.key());
            assertEquals(3, board.snapshot().rows().size());   // 2 executed and 1 to be executed
            assertEquals(2, board.snapshot().summary().counts().get("EXECUTED"));
        } finally {
            d.dispose();
        }
    }

    @Test
    void anUpdateOfAnExecutedRowDoesNotCountItTwice() {
        board.upsert(executed(1));
        board.upsert(executed(1));
        board.upsert(executed(2));
        assertEquals(2, board.snapshot().rows().size());
    }

    @Test
    void theAmountScaleCoversEveryAmount() {
        board.upsert(scheduled(1, T0));
        DashboardEvent.Summary s = board.snapshot().summary();
        assertTrue(s.vars().get("min") <= 8000.0);   // a round scale may end exactly at an amount
        assertTrue(s.vars().get("max") >= 10000.0);
        assertEquals(s.vars().get("max") - s.vars().get("min"), s.vars().get("range"), 1e-9);
    }

    @Test
    void theAmountScaleHasRoundTicksAndZeroAmongThem() {
        assertScale(-1856, 64915, -15000, 75000, 15000);   // the mock's amounts: 6 steps of $15k
        assertScale(1000, 10000, 0, 10000, 2500);
        assertScale(500, 47000, 0, 50000, 10000);
        assertScale(-2000, 13000, -3000, 15000, 3000);
        assertScale(0, 1, 0, 1, 0.25);
        assertScale(7, 7, 7, 8, 0.25);
    }

    private static void assertScale(double lo, double hi, double min, double max, double step) {
        double[] s = ExecutionBoard.niceScale(lo, hi);
        String at = "the scale of [" + lo + ", " + hi + "]";
        assertEquals(min, s[0], 1e-9, at + ": min");
        assertEquals(max, s[1], 1e-9, at + ": max");
        assertEquals(step, s[2], 1e-9, at + ": step");
        assertTrue(s[0] <= lo && hi <= s[1], at + " holds it");
        assertTrue(s[3] >= ExecutionBoard.MIN_SCALE_STEPS && s[3] <= ExecutionBoard.MAX_SCALE_STEPS, at + ": steps");
    }
}
