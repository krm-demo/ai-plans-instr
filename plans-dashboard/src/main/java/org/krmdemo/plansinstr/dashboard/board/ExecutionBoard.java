package org.krmdemo.plansinstr.dashboard.board;

import org.krmdemo.plansinstr.core.model.enums.AuditStatus;
import org.krmdemo.plansinstr.dashboard.model.ExecutionPhase;
import org.krmdemo.plansinstr.dashboard.model.ExecutionView;
import reactor.core.Disposable;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.publisher.Sinks;
import reactor.util.concurrent.Queues;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Stream;

/**
 * What the dashboard shows: the current state of every execution on the board, and the stream
 * of changes. Whatever feeds it (the hollow mock now, the real pipeline later) calls
 * {@link #upsert} with the full state of one execution and {@link #tick} with the time.
 *
 * <p>Every change is published as a {@link DashboardEvent}. {@link #events()} starts each
 * subscriber with a {@link DashboardEvent.Snapshot} and then the live changes; both are taken
 * under one lock, so nothing falls between them and nothing comes twice.
 *
 * <p>Only the newest {@code keepExecuted} executed rows stay; older ones are
 * {@linkplain DashboardEvent.Evicted evicted}. Rows being executed and to be executed always stay.
 *
 * <p>A subscriber that falls more than {@link #SUBSCRIBER_BUFFER} events behind gets an error and
 * its stream ends; the browser's {@code EventSource} reconnects and starts again from a snapshot.
 */
public final class ExecutionBoard {

    /** Events buffered per subscriber before it is dropped (it reconnects and gets a snapshot). */
    public static final int SUBSCRIBER_BUFFER = 4096;

    private final Object lock = new Object();
    private final Function<Instant, Map<String, String>> clockTexts;
    private final RowRenderer renderer;
    private final int keepExecuted;
    private final Duration timeLineSpan;
    private final double timeLineNow;

    private final Map<UUID, DashboardEvent.Execution> rows = new LinkedHashMap<>();
    private final Deque<UUID> executed = new ArrayDeque<>();
    private final Map<UUID, ExecutionView.PlanRef> lanes = new LinkedHashMap<>();
    private final Sinks.Many<DashboardEvent> hub = Sinks.many().multicast().directBestEffort();
    private long seq;
    private Instant now;
    private DashboardEvent.Summary summary;

    public ExecutionBoard(RowRenderer renderer, Instant start, int keepExecuted,
                          Duration timeLineSpan, double timeLineNow) {
        this(renderer, start, keepExecuted, timeLineSpan, timeLineNow, now -> Map.of());
    }

    /**
     * @param clockTexts more texts for every {@code clock} event, from the board's time (for example the page
     *                   footer's uptime, or the left ends of the time ranges)
     */
    public ExecutionBoard(RowRenderer renderer, Instant start, int keepExecuted,
                          Duration timeLineSpan, double timeLineNow,
                          Function<Instant, Map<String, String>> clockTexts) {
        this.clockTexts = Objects.requireNonNull(clockTexts, "clockTexts");
        if (keepExecuted < 0) {
            throw new IllegalArgumentException("keepExecuted < 0");
        }
        if (timeLineNow <= 0 || timeLineNow >= 1) {
            throw new IllegalArgumentException("timeLineNow must be inside (0, 1)");
        }
        this.renderer = Objects.requireNonNull(renderer, "renderer");
        this.now = Objects.requireNonNull(start, "start");
        this.keepExecuted = keepExecuted;
        this.timeLineSpan = Objects.requireNonNull(timeLineSpan, "timeLineSpan");
        this.timeLineNow = timeLineNow;
        this.summary = computeSummary();
    }

    /** Puts the full current state of one execution on the board (the last call wins). */
    public void upsert(ExecutionView view) {
        synchronized (lock) {
            UUID id = view.executionId();
            DashboardEvent.Execution previous = rows.get(id);
            DashboardEvent.Execution event = new DashboardEvent.Execution(++seq, view, renderer.render(view));
            rows.put(id, event);
            lanes.putIfAbsent(view.plan().planId(), view.plan());
            boolean wasExecuted = previous != null && previous.execution().phase() == ExecutionPhase.EXECUTED;
            if (view.phase() == ExecutionPhase.EXECUTED && !wasExecuted) {
                executed.addLast(id);
            }
            emit(event);
            while (executed.size() > keepExecuted) {
                UUID oldest = executed.removeFirst();
                rows.remove(oldest);
                emit(new DashboardEvent.Evicted(++seq, oldest.toString()));
            }
            DashboardEvent.Summary next = computeSummary();
            if (!next.equals(summary)) {
                summary = next;
                emit(summary);
            }
        }
    }

    /** The time moved on. */
    public void tick(Instant now) {
        synchronized (lock) {
            this.now = Objects.requireNonNull(now, "now");
            emit(clock());
        }
    }

    /** A snapshot, then every change; one stream per page. */
    public Flux<DashboardEvent> events() {
        return Flux.defer(() -> {
            Sinks.Many<DashboardEvent> mine = Sinks.many().unicast()
                    .onBackpressureBuffer(Queues.<DashboardEvent>get(SUBSCRIBER_BUFFER).get());
            Disposable link;
            DashboardEvent.Snapshot first;
            synchronized (lock) {
                link = hub.asFlux().subscribe(event -> {
                    if (mine.tryEmitNext(event).isFailure()) {
                        mine.tryEmitError(new IllegalStateException("subscriber too slow: reconnect for a snapshot"));
                    }
                });
                first = snapshot();
            }
            return Flux.concat(Mono.just(first), mine.asFlux()).doFinally(signal -> link.dispose());
        });
    }

    /** The whole board now. */
    public DashboardEvent.Snapshot snapshot() {
        synchronized (lock) {
            return new DashboardEvent.Snapshot(clock(), summary, List.copyOf(rows.values()), null);
        }
    }

    /** The plans seen so far, in the order they first appeared: the Time-Line's lanes. */
    public List<ExecutionView.PlanRef> lanes() {
        synchronized (lock) {
            return List.copyOf(lanes.values());
        }
    }

    /** How many subscribers listen now. */
    public int subscribers() {
        return hub.currentSubscriberCount();
    }

    private void emit(DashboardEvent event) {
        hub.tryEmitNext(event);   // with no subscriber it is simply not delivered
    }

    private DashboardEvent.Clock clock() {
        Duration past = Duration.ofMillis(Math.round(timeLineSpan.toMillis() * timeLineNow));
        Map<String, String> text = new LinkedHashMap<>();
        text.put("clock", renderer.clockText(now));
        text.put("tlFrom", renderer.timeText(now.minus(past)));
        text.put("tlNow", renderer.timeText(now));
        text.put("tlTo", renderer.timeText(now.minus(past).plus(timeLineSpan)));
        text.putAll(clockTexts.apply(now));
        return new DashboardEvent.Clock(now, text, Map.of("now", renderer.seconds(now)));
    }

    private DashboardEvent.Summary computeSummary() {
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (AuditStatus s : AuditStatus.values()) {
            counts.put(s.name(), 0);
        }
        for (ExecutionPhase p : ExecutionPhase.values()) {
            counts.put(p.name(), 0);
        }
        List<Double> amounts = new ArrayList<>();
        for (DashboardEvent.Execution row : rows.values()) {
            ExecutionView v = row.execution();
            counts.merge(v.auditStatus().name(), 1, Integer::sum);
            counts.merge(v.phase().name(), 1, Integer::sum);
            Map<String, Double> vars = row.row().vars();
            Stream.of("tmin", "tmax", "x", "a", "l").map(vars::get).filter(Objects::nonNull).forEach(amounts::add);
        }
        double[] scale = niceScale(amounts.stream().mapToDouble(Double::doubleValue).min().orElse(0),
                amounts.stream().mapToDouble(Double::doubleValue).max().orElse(1));
        double min = scale[0];
        double max = scale[1];
        int steps = (int) scale[3];

        Map<String, String> text = new LinkedHashMap<>();
        text.put("scaleMin", RowRenderer.money(java.math.BigDecimal.valueOf(Math.round(min)), currency()));
        text.put("scaleMax", RowRenderer.money(java.math.BigDecimal.valueOf(Math.round(max)), currency()));
        for (int i = 0; i <= MAX_SCALE_STEPS; i++) {   // the page has a placeholder for each; unused ones stay empty
            text.put("tick" + i, i > steps ? "" : RowRenderer.compactMoney(min + i * scale[2], currency()));
        }
        for (String name : counts.keySet()) {
            text.put("count" + name, counts.get(name).toString());
        }
        Map<String, Double> vars = new LinkedHashMap<>();
        vars.put("min", min);
        vars.put("max", max);
        vars.put("range", max - min);
        vars.put("steps", (double) steps);
        return new DashboardEvent.Summary(counts, text, vars);
    }

    /** The Amount-Scale's ticks: its range is cut into this many equal steps at least, a tick at each end of a step. */
    public static final int MIN_SCALE_STEPS = 4;
    /** ... and this many at most. */
    public static final int MAX_SCALE_STEPS = 6;

    /**
     * The tightest scale over [lo, hi] of {@link #MIN_SCALE_STEPS} to {@link #MAX_SCALE_STEPS} equal round steps
     * (see {@link #niceScale(double, double, int)}); of two equally tight ones, the one with fewer steps.
     *
     * @return {min, max, step, steps}
     */
    static double[] niceScale(double lo, double hi) {
        double[] best = null;
        for (int steps = MIN_SCALE_STEPS; steps <= MAX_SCALE_STEPS; steps++) {
            double[] s = niceScale(lo, hi, steps);
            if (best == null || s[1] - s[0] < best[1] - best[0] - 1e-9) {
                best = s;
            }
        }
        return best;
    }

    /**
     * A scale that holds [lo, hi] in {@code steps} equal steps of a round size (1, 1.5, 2, 2.5, 3, 4 or 5 times a
     * power of ten), starting at a multiple of the step, so 0 is a tick whenever the scale crosses it.
     *
     * @return {min, max, step, steps}
     */
    static double[] niceScale(double lo, double hi, int steps) {
        if (hi <= lo) {
            hi = lo + 1;
        }
        double step = roundStep((hi - lo) / steps);
        while (true) {
            double min = Math.floor(lo / step) * step;
            if (min + steps * step >= hi) {
                return new double[]{min, min + steps * step, step, steps};
            }
            step = roundStep(step * 1.0001);
        }
    }

    private static double roundStep(double atLeast) {
        double power = Math.pow(10, Math.floor(Math.log10(atLeast)));
        for (double m : new double[]{1, 1.5, 2, 2.5, 3, 4, 5, 10}) {
            if (m * power >= atLeast * 0.999_999) {
                return m * power;
            }
        }
        return 10 * power;
    }

    private java.util.Currency currency() {
        return lanes.values().stream().findFirst().map(ExecutionView.PlanRef::currency)
                .orElse(java.util.Currency.getInstance("USD"));
    }
}
