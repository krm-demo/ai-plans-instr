package org.krmdemo.plansinstr.exec;

import org.krmdemo.plansinstr.core.model.PlanExecution;
import org.krmdemo.plansinstr.core.model.enums.AuditStatus;
import org.krmdemo.plansinstr.core.model.events.AuditEvent;
import org.krmdemo.plansinstr.core.model.events.BalanceAuditEvent;
import org.krmdemo.plansinstr.core.model.events.CheckAuditEvent;
import org.krmdemo.plansinstr.core.model.events.CheckHighAuditEvent;
import org.krmdemo.plansinstr.core.model.events.CheckLowAuditEvent;
import org.krmdemo.plansinstr.core.model.events.CheckOneAuditEvent;
import org.krmdemo.plansinstr.core.model.events.DataAuditEvent;
import org.krmdemo.plansinstr.core.model.events.PositionsAuditEvent;
import org.krmdemo.plansinstr.core.model.events.SweptAmountAuditEvent;
import org.krmdemo.plansinstr.core.model.enums.MoneyMoveStage;
import org.krmdemo.plansinstr.core.model.events.UnknownAuditEvent;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeoutException;

import static org.krmdemo.plansinstr.exec.TestPlans.amt;
import static org.krmdemo.plansinstr.exec.TestPlans.at;
import static org.krmdemo.plansinstr.exec.TestPlans.scheduled;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PlanExecutionTest {

    private static final BigDecimal MOVE_MAX = amt("10000.00");

    private static PlanExecution checkedOne() {
        return CheckOneAuditEvent.passed(at(1)).applyTo(scheduled());
    }

    @Test
    @DisplayName("the balance event derives the balance and splits on the plan's threshold")
    void balanceDerives() {
        PlanExecution checked = checkedOne();
        PlanExecution out = BalanceAuditEvent.fetched(at(2), checked, amt("730.25")).applyTo(checked);

        assertEquals(AuditStatus.HIGH_BALANCE, out.auditStatus());   // 730.25 ≥ 500
        assertEquals(amt("730.25"), out.balance());
        assertNull(out.sweptInMax());
        assertEquals(2, out.auditEvents().size());
    }

    @Test
    @DisplayName("the positions event keeps the status and derives sweptInMax and sweptOutMax")
    void positionsDerive() {
        PlanExecution split = BalanceAuditEvent.fetched(at(2), checkedOne(), amt("400.00")).applyTo(checkedOne());
        PositionsAuditEvent positions = PositionsAuditEvent.fetched(at(3), split.auditStatus(), amt("2500.00"), MOVE_MAX);
        PlanExecution out = positions.applyTo(split);

        assertEquals(AuditStatus.LOW_BALANCE, out.auditStatus());   // a data retriever decides nothing
        assertEquals(amt("2500.00"), out.sweptInMax());              // A = market value
        assertEquals(amt("7500.00"), out.sweptOutMax());             // L = moneyMoveMax − market value
        assertEquals(amt("7500.00"), positions.sweptOutMax());       // calculated on the event too
    }

    @Test
    @DisplayName("statuses overwrite each other, but the first failure sticks")
    void firstFailureSticks() {
        PlanExecution checked = checkedOne();
        PlanExecution out = checked.applyAll(List.of(
                BalanceAuditEvent.fetched(at(2), checked, amt("730.25")),
                CheckHighAuditEvent.failed(at(3), new IllegalStateException("rejected")),
                CheckOneAuditEvent.failed(at(4), new IllegalStateException("later failure")),
                CheckHighAuditEvent.passed(at(5))));

        assertEquals(AuditStatus.CHECK_HIGH_FAILED, out.auditStatus());
        assertEquals(amt("730.25"), out.balance());
        assertEquals(5, out.auditEvents().size());
    }

    /** Runs the whole saga on one execution, one event after another. */
    private static PlanExecution runSaga(PlanExecution start, String balance) {
        PlanExecution checked = CheckOneAuditEvent.passed(at(1)).applyTo(start);
        PlanExecution split = BalanceAuditEvent.fetched(at(2), checked, amt(balance)).applyTo(checked);
        PlanExecution positioned = PositionsAuditEvent.fetched(at(3), split.auditStatus(), amt("2500.00"), MOVE_MAX)
                .applyTo(split);
        AuditEvent check = positioned.auditStatus() == AuditStatus.LOW_BALANCE
                ? CheckLowAuditEvent.passed(at(4)) : CheckHighAuditEvent.passed(at(4));
        PlanExecution passed = check.applyTo(positioned);
        return SweptAmountAuditEvent.calculated(at(5), passed).applyTo(passed);
    }

    private static List<AuditStatus> statuses(PlanExecution execution) {
        return execution.auditEvents().stream().map(AuditEvent::status).toList();
    }

    @Test
    @DisplayName("a balance below the threshold takes the Swept-In branch")
    void sweptIn() {
        PlanExecution out = runSaga(scheduled(), "400.00");   // threshold 500

        assertEquals(List.of(AuditStatus.CHECK_ONE_PASSED, AuditStatus.LOW_BALANCE, AuditStatus.LOW_BALANCE,
                AuditStatus.CHECK_LOW_PASSED, AuditStatus.SWEPT_IN), statuses(out));
        assertEquals(AuditStatus.SWEPT_IN, out.auditStatus());
        assertTrue(out.auditStatus().isFinal());
    }

    @Test
    @DisplayName("a balance at or above the threshold takes the Swept-Out branch")
    void sweptOut() {
        PlanExecution out = runSaga(scheduled(), "730.25");
        PlanExecution atThreshold = runSaga(scheduled(), "500.00");

        assertEquals(List.of(AuditStatus.CHECK_ONE_PASSED, AuditStatus.HIGH_BALANCE, AuditStatus.HIGH_BALANCE,
                AuditStatus.CHECK_HIGH_PASSED, AuditStatus.SWEPT_OUT), statuses(out));
        assertEquals(AuditStatus.SWEPT_OUT, atThreshold.auditStatus());   // balance ≥ T
    }

    /** The saga up to the branch check, with the given balance and market value. */
    private static PlanExecution checkedBranch(String balance, String marketValue) {
        PlanExecution checked = checkedOne();
        PlanExecution split = BalanceAuditEvent.fetched(at(2), checked, amt(balance)).applyTo(checked);
        PlanExecution positioned = PositionsAuditEvent.fetched(at(3), split.auditStatus(), amt(marketValue), MOVE_MAX)
                .applyTo(split);
        AuditEvent check = positioned.auditStatus() == AuditStatus.LOW_BALANCE
                ? CheckLowAuditEvent.passed(at(4)) : CheckHighAuditEvent.passed(at(4));
        return check.applyTo(positioned);
    }

    @Test
    @DisplayName("the swept amount follows Cash-Sweep-Math with one threshold, and forwards to the money move")
    void sweptAmount() {
        SweptAmountAuditEvent full = SweptAmountAuditEvent.calculated(at(5), checkedBranch("400.00", "2500.00"));
        SweptAmountAuditEvent partial = SweptAmountAuditEvent.calculated(at(5), checkedBranch("100.00", "250.00"));
        SweptAmountAuditEvent out = SweptAmountAuditEvent.calculated(at(5), checkedBranch("730.25", "2500.00"));

        assertEquals(AuditStatus.SWEPT_IN, full.status());
        assertEquals(amt("100.00"), full.sweptAmt());        // Swept In Full: T − x
        assertEquals(amt("250.00"), partial.sweptAmt());     // Swept In Partial: all of A, still short
        assertEquals(AuditStatus.SWEPT_OUT, out.status());
        assertEquals(amt("230.25"), out.sweptAmt());         // Swept Out: x − T
        assertEquals(List.of(MoneyMoveStage.TRADE_SWEPT_IN, MoneyMoveStage.TRANSFER_SWEPT_IN), full.forwardedTo());
        assertEquals(List.of(MoneyMoveStage.TRANSFER_SWEPT_OUT, MoneyMoveStage.TRADE_SWEPT_OUT), out.forwardedTo());
        assertEquals(amt("230.25"), out.applyTo(checkedBranch("730.25", "2500.00")).sweptAmt());
    }

    @Test
    @DisplayName("Swept In Zero and Swept Out Overflow ground the branch, with no amount and no money move")
    void sweptAmountFailures() {
        SweptAmountAuditEvent zero = SweptAmountAuditEvent.calculated(at(5), checkedBranch("400.00", "0"));
        SweptAmountAuditEvent overflow = SweptAmountAuditEvent.calculated(at(5), checkedBranch("50000.00", "2500.00"));

        assertEquals(AuditStatus.CHECK_LOW_FAILED, zero.status());
        assertTrue(zero.error().startsWith("Swept In Zero"), zero.error());
        assertEquals(AuditStatus.CHECK_HIGH_FAILED, overflow.status());   // 49500 > L = 7500
        assertTrue(overflow.error().startsWith("Swept Out Overflow"), overflow.error());
        assertNull(overflow.sweptAmt());
        assertEquals(List.of(), overflow.forwardedTo());
        assertThrows(IllegalStateException.class, () -> SweptAmountAuditEvent.calculated(at(5), checkedOne()));
    }

    @Test
    @DisplayName("a failure grounds out in the failure pair of its checkpoint")
    void failureGroundsOutPerCheckpoint() {
        assertEquals(AuditStatus.CHECK_ONE_FAILED, AuditStatus.SCHEDULED.failure(false));
        assertEquals(AuditStatus.CHECK_ONE_TIMEOUT, AuditStatus.SCHEDULED.failure(true));
        assertEquals(AuditStatus.CHECK_LOW_FAILED, AuditStatus.LOW_BALANCE.failure(false));
        assertEquals(AuditStatus.CHECK_LOW_TIMEOUT, AuditStatus.CHECK_LOW_PASSED.failure(true));
        assertEquals(AuditStatus.CHECK_HIGH_FAILED, AuditStatus.HIGH_BALANCE.failure(false));
        assertEquals(AuditStatus.CHECK_HIGH_TIMEOUT, AuditStatus.HIGH_BALANCE.failure(true));
        assertEquals(AuditStatus.CHECK_LOW_FAILED, AuditStatus.CHECK_LOW_FAILED.failure(true));   // sticks
        assertEquals(AuditStatus.CHECK_HIGH_TIMEOUT, CheckHighAuditEvent.failed(at(1), new TimeoutException()).status());
        assertEquals(AuditStatus.CHECK_ONE_TIMEOUT,
                BalanceAuditEvent.failed(at(1), AuditStatus.CHECK_ONE_PASSED, new TimeoutException()).status());
        assertEquals(AuditStatus.CHECK_LOW_FAILED,
                PositionsAuditEvent.failed(at(1), AuditStatus.LOW_BALANCE, new IllegalStateException()).status());
    }

    @Test
    @DisplayName("a transition the diagram does not have is rejected")
    void noSuchTransition() {
        assertThrows(IllegalStateException.class, AuditStatus.SCHEDULED::checkPassed);
        assertThrows(IllegalStateException.class, AuditStatus.LOW_BALANCE::swept);
        assertThrows(IllegalStateException.class, () -> AuditStatus.SWEPT_IN.failure(false));
        assertThrows(IllegalArgumentException.class,   // a check event only has its own statuses
                () -> new CheckLowAuditEvent(AuditEvent.Timeline.at(at(1)), AuditStatus.CHECK_HIGH_PASSED, null));
    }

    @Test
    @DisplayName("events without data do not wipe derived properties")
    void failureKeepsDerived() {
        PlanExecution checked = checkedOne();
        PlanExecution out = checked.applyAll(List.of(
                BalanceAuditEvent.fetched(at(2), checked, amt("730.25")),
                PositionsAuditEvent.failed(at(3), AuditStatus.HIGH_BALANCE, new IllegalStateException("503"))));

        assertEquals(amt("730.25"), out.balance());
        assertNull(out.sweptOutMax());
        assertEquals(AuditStatus.CHECK_HIGH_FAILED, out.auditStatus());
    }

    @Test
    @DisplayName("apply returns a new execution and leaves the input unchanged")
    void inputIsNeverChanged() {
        PlanExecution in = checkedOne();
        PlanExecution out = in.apply(BalanceAuditEvent.fetched(at(2), in, amt("1.00")));

        assertEquals(AuditStatus.CHECK_ONE_PASSED, in.auditStatus());
        assertEquals(1, in.auditEvents().size());
        assertNull(in.balance());
        assertThrows(UnsupportedOperationException.class,
                () -> out.auditEvents().add(CheckOneAuditEvent.passed(at(3))));
    }

    @Test
    @DisplayName("amounts are stored as numeric(18,2)")
    void numeric18x2() {
        PlanExecution out = scheduled().withBalance(new BigDecimal("400"))
                .withPositions(new BigDecimal("0.125"), new BigDecimal("0.135"));

        assertEquals("400.00", out.balance().toPlainString());
        assertEquals("0.12", out.sweptInMax().toPlainString());    // half-even
        assertEquals("0.14", out.sweptOutMax().toPlainString());
        assertEquals("9999999999999999.99",
                scheduled().withBalance(new BigDecimal("9999999999999999.99")).balance().toPlainString());
        assertThrows(IllegalArgumentException.class,
                () -> scheduled().withBalance(new BigDecimal("10000000000000000")));
    }

    @Test
    @DisplayName("replay recomputes the same state from the stored events")
    void replay() {
        PlanExecution out = runSaga(scheduled(), "730.25");

        assertEquals(out, out.replay());
        assertEquals(AuditStatus.SWEPT_OUT, out.auditStatus());
    }

    @Test
    @DisplayName("an unknown event keeps status and derived properties and flags the execution")
    void unknownEvent() {
        PlanExecution checked = checkedOne();
        PlanExecution before = BalanceAuditEvent.fetched(at(2), checked, amt("730.25")).applyTo(checked);
        PlanExecution out = new UnknownAuditEvent(Map.of("__eventType__", "FX_RATE", "rate", 1.1))
                .applyTo(before);

        assertEquals(before.auditStatus(), out.auditStatus());
        assertEquals(before.balance(), out.balance());
        assertTrue(out.hasUnknownEvents());
        assertFalse(before.hasUnknownEvents());
    }

    @Test
    @DisplayName("a plan without a threshold fails check one at the split")
    void noThreshold() {
        PlanExecution noThreshold = PlanExecution.schedule(UUID.randomUUID(), TestPlans.plan(null), TestPlans.T0);
        PlanExecution checked = CheckOneAuditEvent.passed(at(1)).applyTo(noThreshold);

        BalanceAuditEvent balance = BalanceAuditEvent.fetched(at(2), checked, amt("10"));

        assertEquals(AuditStatus.CHECK_ONE_FAILED, balance.status());
        assertEquals(amt("10"), balance.balance());   // what was fetched is still kept
    }

    /** The hierarchy is sealed: a switch over it needs no default branch. */
    static String describe(AuditEvent event) {
        return switch (event) {
            case CheckAuditEvent check when check.isFailed() -> check.eventType() + " failed: " + check.error();
            case CheckAuditEvent check -> check.eventType() + " passed";
            case BalanceAuditEvent(var timeline, var status, var balance, var error) -> "balance " + balance;
            case PositionsAuditEvent positions -> "positions " + positions.sweptInMax() + "/" + positions.sweptOutMax();
            case SweptAmountAuditEvent(var timeline, var status, var sweptAmt, var error) -> status + " " + sweptAmt;
            case UnknownAuditEvent(var raw) -> "unknown " + raw.get("__eventType__");
        };
    }

    @Test
    @DisplayName("an exhaustive switch over the sealed hierarchy")
    void exhaustiveSwitch() {
        assertEquals("CHECK_ONE passed", describe(CheckOneAuditEvent.passed(at(1))));
        assertEquals("CHECK_LOW failed: java.lang.IllegalStateException: boom",
                describe(CheckLowAuditEvent.failed(at(1), new IllegalStateException("boom"))));
        assertEquals("balance 1.00", describe(BalanceAuditEvent.fetched(at(1), checkedOne(), amt("1.00"))));
        assertEquals("positions 2.00/8.00",
                describe(PositionsAuditEvent.fetched(at(1), AuditStatus.LOW_BALANCE, amt("2.00"), amt("10.00"))));
        assertEquals("SWEPT_IN 100.00", describe(runSaga(scheduled(), "400.00").auditEvents().getLast()));
        assertEquals("unknown FX_RATE", describe(new UnknownAuditEvent(Map.of("__eventType__", "FX_RATE"))));
        assertTrue(BalanceAuditEvent.fetched(at(1), checkedOne(), amt("1.00")) instanceof DataAuditEvent);
    }
}
