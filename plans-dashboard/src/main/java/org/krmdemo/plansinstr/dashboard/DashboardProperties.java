package org.krmdemo.plansinstr.dashboard;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;

/**
 * Settings under {@code plans.dashboard} (defaults in {@code application.yml}).
 *
 * @param zone          time zone of the times shown
 * @param keepExecuted  how many executed rows stay on the board (the oldest go first)
 * @param timeLineSpan  how much time the Time-Line view shows across its width
 * @param timeLineNow   where "now" sits on the Time-Line, as a fraction of its width (the rest is the future)
 * @param lookupCloud   whether to ask the EC2 or ECS metadata endpoints where the app runs (off in the tests)
 * @param mock          the hollow mock that plays executions
 */
@ConfigurationProperties("plans.dashboard")
public record DashboardProperties(
        ZoneId zone,
        int keepExecuted,
        Duration timeLineSpan,
        double timeLineNow,
        boolean lookupCloud,
        Mock mock) {

    /**
     * The hollow mock: a scripted source of executions on a simulated clock.
     *
     * @param enabled whether it runs
     * @param seed    random seed: the same seed plays the same executions
     * @param plans   how many plans it runs
     * @param origin  simulated time at the start
     * @param warmup  simulated time played at once on start, so the board is not empty
     * @param speed   simulated seconds per real second
     * @param tick    how often (real time) the clock advances and events go out
     * @param period  how often each plan is executed (simulated time)
     */
    public record Mock(boolean enabled, long seed, int plans, Instant origin, Duration warmup,
                       double speed, Duration tick, Duration period) {
    }
}
