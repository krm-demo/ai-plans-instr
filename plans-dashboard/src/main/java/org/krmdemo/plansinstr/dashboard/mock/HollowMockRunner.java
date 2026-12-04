package org.krmdemo.plansinstr.dashboard.mock;

import org.krmdemo.plansinstr.dashboard.DashboardProperties;
import org.krmdemo.plansinstr.dashboard.board.ExecutionBoard;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.SmartLifecycle;
import reactor.core.Disposable;
import reactor.core.publisher.Flux;
import reactor.core.scheduler.Schedulers;

import java.time.Duration;
import java.time.Instant;

/**
 * Drives the {@link MockSimulation} on a simulated clock and feeds the {@link ExecutionBoard}:
 * every {@code tick} of real time the clock moves on by {@code tick × speed}, the frames due are
 * played, and the board gets the new time. On start it plays {@code warmup} at once, so the first
 * page already shows executed rows.
 */
public final class HollowMockRunner implements SmartLifecycle {

    private static final Logger log = LoggerFactory.getLogger(HollowMockRunner.class);

    private final MockSimulation simulation;
    private final ExecutionBoard board;
    private final DashboardProperties.Mock props;
    private final Duration step;
    private volatile Disposable ticks;
    private Instant simNow;

    public HollowMockRunner(MockSimulation simulation, ExecutionBoard board, DashboardProperties.Mock props) {
        this.simulation = simulation;
        this.board = board;
        this.props = props;
        this.step = Duration.ofNanos(Math.round(props.tick().toNanos() * props.speed()));
        this.simNow = props.origin();
    }

    @Override
    public synchronized void start() {
        if (ticks != null) {
            return;
        }
        simNow = simNow.plus(props.warmup());
        int played = simulation.advanceTo(simNow);
        board.tick(simNow);
        log.info("hollow mock: {} plans, {} frames of warm-up played, speed ×{}, tick {}",
                simulation.plans().size(), played, props.speed(), props.tick());
        ticks = Flux.interval(props.tick(), Schedulers.single())
                .subscribe(n -> advance(), error -> log.error("hollow mock stopped", error));
    }

    /** One tick: the clock moves on by {@code tick × speed}. */
    synchronized void advance() {
        simNow = simNow.plus(step);
        simulation.advanceTo(simNow);
        board.tick(simNow);
    }

    @Override
    public synchronized void stop() {
        if (ticks != null) {
            ticks.dispose();
            ticks = null;
        }
    }

    @Override
    public boolean isRunning() {
        return ticks != null;
    }
}
