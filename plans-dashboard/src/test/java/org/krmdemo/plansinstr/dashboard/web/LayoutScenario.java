package org.krmdemo.plansinstr.dashboard.web;

import org.krmdemo.plansinstr.core.model.enums.AuditStatus;
import org.krmdemo.plansinstr.dashboard.board.ExecutionBoard;
import org.krmdemo.plansinstr.dashboard.mock.MockSimulation;
import org.krmdemo.plansinstr.dashboard.model.ExecutionView;
import org.krmdemo.plansinstr.dashboard.model.ExecutionView.Amounts;
import org.krmdemo.plansinstr.dashboard.model.ExecutionView.Delay;
import org.krmdemo.plansinstr.dashboard.model.ExecutionView.PlanRef;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Currency;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

import static org.krmdemo.plansinstr.core.model.enums.AuditStatus.*;

/**
 * Fixed boards for the pictures of the sse-live-page: each puts typical executions on the board and stops the clock,
 * so the same page is drawn every time, and every status, amount and timing a layout must hold is on it at once.
 * The times are inside the Time-Line's window (30 minutes, "now" at three quarters of it).
 */
enum LayoutScenario {

    /** Every {@link AuditStatus} in every phase it can be in: to be executed, being executed, executed. */
    ALL_STATUSES {
        @Override
        void feed(ExecutionBoard board) {
            Instant now = NOW;
            List<ExecutionView> rows = new ArrayList<>();
            int n = 0;
            // to be executed: due later, and overdue (due, not claimed yet)
            rows.add(new Run(++n, plan(n, "10000"), now.plusSeconds(240)).view());
            rows.add(new Run(++n, plan(n, "10000"), now.minusSeconds(60)).view());
            // being executed, one per transient status, the last step reaching up to now
            rows.add(new Run(++n, plan(n, "10000"), now.minusSeconds(90)).start(4).throttle(120).view());
            rows.add(new Run(++n, plan(n, "10000"), now.minusSeconds(200)).start(3).call(8).one("12500.00")
                    .retry(40).view());
            rows.add(new Run(++n, plan(n, "10000"), now.minusSeconds(150)).start(2).call(9).one("7200.00")
                    .split().view());
            rows.add(new Run(++n, plan(n, "10000"), now.minusSeconds(150)).start(2).call(6).one("14800.00")
                    .split().view());
            rows.add(new Run(++n, plan(n, "10000"), now.minusSeconds(300)).start(5).call(7).one("6400.00")
                    .split().call(11).two("2500.00").view());
            rows.add(new Run(++n, plan(n, "10000"), now.minusSeconds(300)).start(5).call(7).one("18000.00")
                    .split().call(11).two("3000.00").view());
            // executed: the two successes and the six failures
            rows.add(new Run(++n, plan(n, "10000"), now.minusSeconds(900)).start(3).call(6).one("6400.00")
                    .split().call(9).two("2500.00").sweep(6).view());
            rows.add(new Run(++n, plan(n, "10000"), now.minusSeconds(840)).start(3).call(6).one("18000.00")
                    .split().call(9).two("3000.00").sweep(6).view());
            rows.add(new Run(++n, plan(n, "10000"), now.minusSeconds(1200)).start(3).call(5).retry(20).call(5)
                    .retry(40).call(5).fail(false).view());
            rows.add(new Run(++n, plan(n, "10000"), now.minusSeconds(1140)).start(3).call(15).fail(true).view());
            rows.add(new Run(++n, plan(n, "10000"), now.minusSeconds(720)).start(3).call(6).one("7900.00")
                    .split().call(5).fail(false).view());
            rows.add(new Run(++n, plan(n, "10000"), now.minusSeconds(660)).start(3).call(6).one("7900.00")
                    .split().call(15).fail(true).view());
            rows.add(new Run(++n, plan(n, "10000"), now.minusSeconds(600)).start(3).call(6).one("10100.00")
                    .split().call(5).fail(false).view());
            rows.add(new Run(++n, plan(n, "10000"), now.minusSeconds(540)).start(3).call(6).one("10100.00")
                    .split().call(15).fail(true).view());
            put(board, rows, now);
        }
    },

    /**
     * Amounts from cents to millions on one Amount-Scale: a zero balance, a balance one cent below and one exactly at
     * the threshold (a sweep of 0.01 and of 0.00), a sweep capped by A or L, a plan without a lower threshold.
     */
    AMOUNTS {
        @Override
        void feed(ExecutionBoard board) {
            Instant now = NOW;
            List<ExecutionView> rows = new ArrayList<>();
            int n = 0;
            rows.add(new Run(++n, plan(n, "8000", "10000"), now.minusSeconds(1200)).start(2).call(4).one("0.00")
                    .split().call(4).two("50000.00").sweep(3).view());                 // swept in 10,000.00
            rows.add(new Run(++n, plan(n, "8000", "10000"), now.minusSeconds(1080)).start(2).call(4).one("9999.99")
                    .split().call(4).two("50000.00").sweep(3).view());                 // swept in 0.01
            rows.add(new Run(++n, plan(n, "8000", "10000"), now.minusSeconds(960)).start(2).call(4).one("10000.00")
                    .split().call(4).two("50000.00").sweep(3).view());                 // swept out 0.00
            rows.add(new Run(++n, plan(n, "800", "1000"), now.minusSeconds(840)).start(2).call(4).one("0.01")
                    .split().call(4).two("1.50").sweep(3).view());                     // capped by A: 1.50
            rows.add(new Run(++n, plan(n, "200000", "250000"), now.minusSeconds(720)).start(2).call(4)
                    .one("1234567.89").split().call(4).two("500000.00").sweep(3).view());  // capped by L
            rows.add(new Run(++n, plan(n, null, "250000"), now.minusSeconds(600)).start(2).call(4)
                    .one("249999.99").split().call(4).two("0.00").sweep(3).view());    // A is zero: swept 0.00
            rows.add(new Run(++n, plan(n, "8000", "10000"), now.minusSeconds(120)).start(2).call(4).one("98765.43")
                    .split().call(4).two("12345.67").view());                          // being executed
            rows.add(new Run(++n, plan(n, "200000", "250000"), now.plusSeconds(200)).view());
            put(board, rows, now);
        }
    },

    /**
     * Quick and slow executions, the most throttle and retry waits a row has room for and one more, a wait that
     * reaches past now, a run that started before the Time-Line's left edge, and due times overdue and far ahead.
     */
    TIMING {
        @Override
        void feed(ExecutionBoard board) {
            Instant now = NOW;
            List<ExecutionView> rows = new ArrayList<>();
            int n = 0;
            rows.add(new Run(++n, plan(n, "10000"), now.minusSeconds(1000)).start(1).call(1).one("6000.00")
                    .split().call(1).two("9000.00").sweep(1).view());                  // five seconds
            rows.add(new Run(++n, plan(n, "10000"), now.minusSeconds(1300)).start(5).throttle(30).call(5)
                    .retry(20).call(5).retry(40).call(5).one("15000.00").split().throttle(45).call(5).retry(80)
                    .call(5).two("4000.00").sweep(8).view());                          // all the slots full
            rows.add(new Run(++n, plan(n, "10000"), now.minusSeconds(900)).start(5).call(5).retry(20).call(5)
                    .retry(40).call(5).retry(80).call(5).one("6000.00").split().call(5).retry(20).call(5)
                    .two("9000.00").sweep(5).view());                                  // four retries: one too many
            rows.add(new Run(++n, plan(n, "10000"), now.minusSeconds(2400)).start(30).throttle(600).call(10)
                    .one("13000.00").split().throttle(900).view());                    // started 40 minutes ago
            rows.add(new Run(++n, plan(n, "10000"), now.minusSeconds(100)).start(3).call(8).retry(160).view());
            rows.add(new Run(++n, plan(n, "10000"), now.minusSeconds(500)).start(4).call(20).retry(20).call(20)
                    .retry(40).call(20).fail(true).view());                            // timed out after retries
            rows.add(new Run(++n, plan(n, "10000"), now.minusSeconds(300)).view());   // overdue 5 minutes
            rows.add(new Run(++n, plan(n, "10000"), now.plusSeconds(400)).view());
            rows.add(new Run(++n, plan(n, "10000"), now.plus(Duration.ofHours(8))).view());   // past the right edge, in slot #11
            put(board, rows, now);
        }
    },

    /** Busy: the hollow mock with 24 plans for an hour, so the board is full (the oldest executed rows evicted). */
    MANY_ROWS {
        @Override
        void feed(ExecutionBoard board) {
            Instant origin = NOW.minus(Duration.ofMinutes(45));
            MockSimulation mock = new MockSimulation(20261205, 24, origin, Duration.ofMinutes(10), board::upsert);
            Instant now = origin.plus(Duration.ofHours(1));
            mock.advanceTo(now);
            board.tick(now);
        }
    };

    /** The board's time in every scenario but {@link #MANY_ROWS}: 09:45 in New York. */
    static final Instant NOW = Instant.parse("2026-12-01T14:45:00Z");
    private static final Currency USD = Currency.getInstance("USD");

    /** Puts this scenario on {@code board} and sets its clock. */
    abstract void feed(ExecutionBoard board);

    /** {@code all-statuses}: the prefix of the pictures' names. */
    String id() {
        return name().toLowerCase().replace('_', '-');
    }

    private static void put(ExecutionBoard board, List<ExecutionView> rows, Instant now) {
        rows.stream()
                .sorted(java.util.Comparator.comparing(ExecutionView::scheduledAt))
                .forEach(board::upsert);
        board.tick(now);
    }

    private static PlanRef plan(int n, String max) {
        BigDecimal t = new BigDecimal(max);
        return plan(n, t.multiply(new BigDecimal("0.8")).toPlainString(), max);
    }

    private static PlanRef plan(int n, String min, String max) {
        String title = "%s · user-%02d · DDA …%04d → INV …%04d".formatted(
                n % 2 == 0 ? "rebalancing" : "cash sweep", n, 1000 + n, 2000 + n);
        return new PlanRef(new UUID(0x5CE0, n), title, USD,
                min == null ? null : new BigDecimal(min), new BigDecimal(max));
    }

    /**
     * One execution, step by step on its own clock: what the saga would report so far. Each step moves the clock on
     * by the given seconds; a final status sets the finish time.
     */
    private static final class Run {
        private ExecutionView view;
        private Instant t;
        private BigDecimal x;

        Run(int n, PlanRef plan, Instant due) {
            this.view = ExecutionView.scheduled(new UUID(0x5CE1, n), plan, due);
            this.t = due;
        }

        Run start(long seconds) {
            return step(seconds, v -> view = v.started(t));
        }

        /** A call to a retriever. */
        Run call(long seconds) {
            return step(seconds, v -> { });
        }

        Run throttle(long seconds) {
            return pause(Delay.Kind.THROTTLE, seconds);
        }

        Run retry(long seconds) {
            return pause(Delay.Kind.RETRY, seconds);
        }

        /** Check One read the balance. */
        Run one(String balance) {
            x = new BigDecimal(balance);
            view = view.withStatus(CHECK_ONE_PASSED, t).withAmounts(new Amounts(x, null, null, null));
            return this;
        }

        /** The balance split, a second later. */
        Run split() {
            return step(1, v -> view = v.withStatus(AuditStatus.balance(x.subtract(v.plan().thresholdMax())), t));
        }

        /** Check Two read A (low) or L (high). */
        Run two(String limit) {
            boolean low = view.auditStatus() == LOW_BALANCE;
            BigDecimal max = new BigDecimal(limit);
            view = view.withStatus(view.auditStatus().checkPassed(), t)
                    .withAmounts(low ? new Amounts(x, max, null, null) : new Amounts(x, null, max, null));
            return this;
        }

        /** The money move: the gap to the threshold, at most A or L. */
        Run sweep(long seconds) {
            return step(seconds, v -> {
                Amounts a = v.amounts();
                BigDecimal threshold = v.plan().thresholdMax();
                boolean in = v.auditStatus() == CHECK_LOW_PASSED;
                BigDecimal gap = in ? threshold.subtract(x) : x.subtract(threshold);
                BigDecimal swept = gap.min(in ? a.sweptInMax() : a.sweptOutMax()).max(BigDecimal.ZERO);
                view = v.withStatus(v.auditStatus().swept(), t)
                        .withAmounts(new Amounts(x, a.sweptInMax(), a.sweptOutMax(), swept));
            });
        }

        Run fail(boolean timeout) {
            view = view.withStatus(view.auditStatus().failure(timeout), t);
            return this;
        }

        ExecutionView view() {
            return view;
        }

        private Run pause(Delay.Kind kind, long seconds) {
            Instant from = t;
            return step(seconds, v -> view = v.plusDelay(new Delay(kind, from, t)));
        }

        private Run step(long seconds, Consumer<ExecutionView> then) {
            t = t.plusSeconds(seconds);
            then.accept(view);
            return this;
        }
    }
}
