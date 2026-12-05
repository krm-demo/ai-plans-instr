package org.krmdemo.plansinstr.dashboard.mock;

import org.krmdemo.plansinstr.core.model.DdaAccInfo;
import org.krmdemo.plansinstr.core.model.InvAccInfo;
import org.krmdemo.plansinstr.core.model.PlanFrequency;
import org.krmdemo.plansinstr.core.model.PlanInstructions;
import org.krmdemo.plansinstr.core.model.ThresholdsInfo;
import org.krmdemo.plansinstr.core.model.enums.AuditStatus;
import org.krmdemo.plansinstr.core.model.enums.PlanStatus;
import org.krmdemo.plansinstr.core.model.enums.PlanType;
import org.krmdemo.plansinstr.dashboard.model.ExecutionView;
import org.krmdemo.plansinstr.dashboard.model.ExecutionView.Amounts;
import org.krmdemo.plansinstr.dashboard.model.ExecutionView.Delay;
import org.krmdemo.plansinstr.dashboard.model.ExecutionView.PlanRef;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Currency;
import java.util.List;
import java.util.PriorityQueue;
import java.util.Random;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * The hollow mock: plays plausible executions of a few plans on a simulated clock. It has no
 * reactive pipeline, no database and no retrievers; it only scripts what they would report.
 *
 * <p>Deterministic: the same seed and the same calls give the same executions. When an execution
 * is scheduled, its whole script is written at once as timed frames (each frame is the full state
 * at that moment); {@link #advanceTo} plays every frame that is due. When an execution ends, the
 * next one of its plan is scheduled, as {@code SweepSagaPipeline} does in the same transaction.
 *
 * <p>The statuses follow {@link AuditStatus}'s own transitions ({@code balance}, {@code checkPassed},
 * {@code swept}, {@code failure}). The balance split uses {@code thresholdMax} alone, as
 * {@code plans-exec} does today. Not thread-safe: one caller drives it.
 */
public final class MockSimulation {

    /** Chance that a call fails and is retried. */
    static final double TRANSIENT_FAILURE = 0.25;
    /** Chance that a call fails for good, without retries. */
    static final double HARD_FAILURE = 0.03;
    /** Chance that a stage waits for the rate limiter first. */
    static final double THROTTLE = 0.3;
    /** Attempts per stage (the first one and the retries). */
    static final int ATTEMPTS = 3;

    private record Frame(Instant at, long order, ExecutionView view) {
    }

    private final Random random;
    private final Duration period;
    private final List<PlanRef> plans = new ArrayList<>();
    private final PriorityQueue<Frame> frames =
            new PriorityQueue<>(Comparator.comparing(Frame::at).thenComparingLong(Frame::order));
    private final Consumer<ExecutionView> sink;
    private long order;
    private Instant now;

    /**
     * @param seed   random seed
     * @param plans  how many plans
     * @param origin simulated time at the start; the first executions are spread over one period after it
     * @param period how often each plan is executed
     * @param sink   receives every state, in time order
     */
    public MockSimulation(long seed, int plans, Instant origin, Duration period, Consumer<ExecutionView> sink) {
        if (plans < 1) {
            throw new IllegalArgumentException("plans < 1");
        }
        this.random = new Random(seed);
        this.period = period;
        this.sink = sink;
        this.now = origin;
        for (int i = 0; i < plans; i++) {
            this.plans.add(PlanRef.of(plan(i)));
        }
        for (int i = 0; i < plans; i++) {
            Instant due = origin.plus(period.multipliedBy(i + 1).dividedBy(plans));
            schedule(this.plans.get(i), origin, due);
        }
    }

    /** The plans it runs. */
    public List<PlanRef> plans() {
        return List.copyOf(plans);
    }

    /** The simulated time. */
    public Instant now() {
        return now;
    }

    /** Plays every frame due at or before {@code until}; returns how many. */
    public int advanceTo(Instant until) {
        int played = 0;
        while (!frames.isEmpty() && !frames.peek().at().isAfter(until)) {
            Frame frame = frames.poll();
            now = frame.at();
            sink.accept(frame.view());
            played++;
            if (frame.view().auditStatus().isFinal()) {
                ExecutionView done = frame.view();
                Instant next = done.scheduledAt().plus(period);
                Instant earliest = done.finishedAt().plusSeconds(5);
                schedule(done.plan(), done.finishedAt(), next.isBefore(earliest) ? earliest : next);
            }
        }
        if (until.isAfter(now)) {
            now = until;
        }
        return played;
    }

    // ---- the script of one execution ----

    private void schedule(PlanRef plan, Instant createdAt, Instant due) {
        ExecutionView v = ExecutionView.scheduled(new UUID(random.nextLong(), random.nextLong()), plan, due);
        frame(createdAt, v);
        Instant t = due.plusMillis(between(500, 8_000));
        v = v.started(t);
        frame(t, v);

        // Check One reads the balance x
        Step one = stage(v, t);
        if (one.failed()) {
            return;
        }
        v = one.view();
        t = one.at();
        BigDecimal threshold = plan.thresholdMax();
        BigDecimal x = amount(threshold.doubleValue() * (1 + 0.3 * random.nextGaussian()));
        v = v.withStatus(AuditStatus.CHECK_ONE_PASSED, t).withAmounts(new Amounts(x, null, null, null));
        frame(t, v);

        // the balance split
        t = t.plusMillis(between(200, 1_500));
        AuditStatus branch = AuditStatus.balance(x.subtract(threshold));
        v = v.withStatus(branch, t);
        frame(t, v);

        // Check Two reads A (low) or L (high)
        Step two = stage(v, t);
        if (two.failed()) {
            return;
        }
        v = two.view();
        t = two.at();
        BigDecimal limit = amount(threshold.doubleValue() * (0.05 + 0.5 * random.nextDouble()));
        boolean low = branch == AuditStatus.LOW_BALANCE;
        Amounts checked = low ? new Amounts(x, limit, null, null) : new Amounts(x, null, limit, null);
        v = v.withStatus(branch.checkPassed(), t).withAmounts(checked);
        frame(t, v);

        // the money move
        t = t.plusMillis(between(2_000, 10_000));
        BigDecimal gap = low ? threshold.subtract(x) : x.subtract(threshold);
        BigDecimal swept = gap.min(limit).max(BigDecimal.ZERO);
        v = v.withStatus(v.auditStatus().swept(), t)
                .withAmounts(new Amounts(x, checked.sweptInMax(), checked.sweptOutMax(), swept));
        frame(t, v);
    }

    private record Step(ExecutionView view, Instant at, boolean failed) {
    }

    /** One stage: maybe a throttle wait, then up to {@link #ATTEMPTS} calls with retry waits between them. */
    private Step stage(ExecutionView v, Instant t) {
        if (random.nextDouble() < THROTTLE) {
            Instant end = t.plusMillis(between(5_000, 40_000));
            v = v.plusDelay(new Delay(Delay.Kind.THROTTLE, t, end));
            frame(t, v);
            t = end;
        }
        for (int attempt = 1; ; attempt++) {
            t = t.plusMillis(between(1_500, 15_000));   // the call
            double roll = random.nextDouble();
            if (roll < HARD_FAILURE) {
                return fail(v, t);
            }
            if (roll >= HARD_FAILURE + TRANSIENT_FAILURE) {
                return new Step(v, t, false);
            }
            if (attempt == ATTEMPTS) {
                return fail(v, t);
            }
            Instant end = t.plusSeconds(10L << attempt);   // back-off: 20s, 40s
            v = v.plusDelay(new Delay(Delay.Kind.RETRY, t, end));
            frame(t, v);
            t = end;
        }
    }

    private Step fail(ExecutionView v, Instant t) {
        boolean timeout = random.nextBoolean();
        ExecutionView failed = v.withStatus(v.auditStatus().failure(timeout), t);
        frame(t, failed);
        return new Step(failed, t, true);
    }

    private void frame(Instant at, ExecutionView view) {
        frames.add(new Frame(at, order++, view));
    }

    // ---- plans and amounts ----

    private PlanInstructions plan(int i) {
        int n = i + 1;
        BigDecimal max = amount(5_000 + 5_000 * random.nextInt(10));
        BigDecimal min = amount(max.doubleValue() * 0.8);
        return new PlanInstructions(new UUID(random.nextLong(), random.nextLong()),
                PlanType.values()[i % PlanType.values().length], PlanStatus.ACTIVE,
                "user-%02d".formatted(n),
                new DdaAccInfo("10000%04d".formatted(n), "BANK-01"),
                new InvAccInfo("20000%04d".formatted(n), "OCC-01"),
                Currency.getInstance("USD"),
                new ThresholdsInfo(min, max, null, null),
                PlanFrequency.EVERY_TIME_SLOT, null, null, null, 0L);
    }

    private long between(long from, long to) {
        return from + (long) (random.nextDouble() * (to - from));
    }

    private static BigDecimal amount(double value) {
        return BigDecimal.valueOf(Math.max(0, value)).setScale(2, RoundingMode.HALF_EVEN);
    }
}
