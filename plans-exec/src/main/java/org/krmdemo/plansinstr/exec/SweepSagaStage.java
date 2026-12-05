package org.krmdemo.plansinstr.exec;

import org.krmdemo.plansinstr.core.model.PlanExecution;
import org.krmdemo.plansinstr.core.model.events.AuditEvent;
import org.krmdemo.plansinstr.core.model.events.AuditEvent.Attempt;
import org.krmdemo.plansinstr.core.model.events.AuditEvent.Timeline;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Scheduler;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;

/**
 * One saga stage: runs its retrievers against the same input and folds their events into the
 * output with {@code planExecOut = auditEvent.applyTo(planExecOut)}.
 *
 * <ul>
 *   <li>Only the retrievers that {@linkplain Retriever#appliesTo apply} to the input are called; with none, the
 *       input passes through unchanged.</li>
 *   <li>{@code maxConcurrency} 1 runs the retrievers one after another; more runs up to that
 *       many at once.</li>
 *   <li>Events are folded in the order the retrievers are listed, not in the order they
 *       finish ({@code flatMapSequential}), so the result is the same on every run.</li>
 *   <li>An exception, a timeout or an empty result becomes the retriever's own
 *       {@link Retriever#failed} event; the stage itself does not fail.</li>
 *   <li>Every event gets the {@link Timeline} the stage measured ({@link AuditEvent#withTimeline}): processing
 *       begins when the stage subscribes, the exchange when the retriever is called on the scheduler (the wait
 *       for the scheduler is the attempt's throttle wait), and everything ends when the event or the failure
 *       arrives. One attempt per call: the stage does not retry (yet).</li>
 * </ul>
 */
public final class SweepSagaStage implements Function<PlanExecution, Mono<PlanExecution>> {

    private final String name;
    private final List<Retriever<? extends AuditEvent>> retrievers;
    private final int maxConcurrency;
    private final Duration retrieverTimeout;
    private final Scheduler scheduler;
    private final Clock clock;

    /**
     * @param name             stage name for logs
     * @param retrievers       the retrievers, in the order their events are applied
     * @param maxConcurrency   1 = sequential, more = parallel up to that many
     * @param retrieverTimeout per retriever call
     * @param scheduler        where retrievers run (they may block)
     */
    public SweepSagaStage(String name,
                          List<? extends Retriever<? extends AuditEvent>> retrievers,
                          int maxConcurrency,
                          Duration retrieverTimeout,
                          Scheduler scheduler) {
        this(name, retrievers, maxConcurrency, retrieverTimeout, scheduler, Clock.systemUTC());
    }

    /**
     * @param clock what the timelines of the events are measured with
     */
    public SweepSagaStage(String name,
                          List<? extends Retriever<? extends AuditEvent>> retrievers,
                          int maxConcurrency,
                          Duration retrieverTimeout,
                          Scheduler scheduler,
                          Clock clock) {
        if (maxConcurrency < 1) {
            throw new IllegalArgumentException("maxConcurrency must be at least 1");
        }
        this.name = Objects.requireNonNull(name, "name");
        this.retrievers = List.copyOf(retrievers);
        this.maxConcurrency = maxConcurrency;
        this.retrieverTimeout = Objects.requireNonNull(retrieverTimeout, "retrieverTimeout");
        this.scheduler = Objects.requireNonNull(scheduler, "scheduler");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    public String name() {
        return name;
    }

    @Override
    public Mono<PlanExecution> apply(PlanExecution input) {
        return Flux.fromIterable(retrievers)
                .filter(retriever -> retriever.appliesTo(input))
                .flatMapSequential(retriever -> call(retriever, input), maxConcurrency)
                .reduce(input, (execution, event) -> event.applyTo(execution));
    }

    private Mono<AuditEvent> call(Retriever<? extends AuditEvent> retriever, PlanExecution input) {
        return Mono.defer(() -> {
            Instant processingBegin = clock.instant();
            AtomicReference<Instant> exchangeBegin = new AtomicReference<>();
            return Mono.<AuditEvent>defer(() -> {
                        exchangeBegin.set(clock.instant());
                        return retriever.retrieve(input);
                    })
                    .subscribeOn(scheduler)
                    .timeout(retrieverTimeout)
                    .switchIfEmpty(Mono.error(() -> new NoSuchElementException(retriever.name() + " returned no event")))
                    .onErrorResume(cause -> Mono.<AuditEvent>fromSupplier(() -> retriever.failed(input, cause)))
                    .map(event -> event.withTimeline(measured(processingBegin, exchangeBegin.get())));
        });
    }

    /** One attempt; a timeout before the retriever was even called leaves no exchange: it begins at the end. */
    private Timeline measured(Instant processingBegin, Instant exchangeBegin) {
        Instant end = clock.instant();
        Instant exchange = exchangeBegin == null ? end : max(processingBegin, exchangeBegin);
        end = max(exchange, end);   // a wall clock may step back: keep the timeline ordered
        return new Timeline(processingBegin, end, List.of(new Attempt(processingBegin, exchange, end)));
    }

    private static Instant max(Instant a, Instant b) {
        return a.isAfter(b) ? a : b;
    }

    @Override
    public String toString() {
        return "SweepSagaStage[" + name + ", " + retrievers.size() + " retrievers, "
                + (maxConcurrency == 1 ? "sequential" : "parallel " + maxConcurrency) + "]";
    }
}
