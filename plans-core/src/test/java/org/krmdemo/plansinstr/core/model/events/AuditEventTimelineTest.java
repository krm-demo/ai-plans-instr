package org.krmdemo.plansinstr.core.model.events;

import org.krmdemo.plansinstr.core.model.events.AuditEvent.Attempt;
import org.krmdemo.plansinstr.core.model.events.AuditEvent.Timeline;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;

class AuditEventTimelineTest {

    private static final Instant T0 = Instant.parse("2026-12-05T10:00:00Z");

    private static Instant ms(long millis) {
        return T0.plusMillis(millis);
    }

    /** Three attempts: throttled, then two retries after a back-off. */
    private final Timeline timeline = new Timeline(ms(0), ms(2_000), List.of(
            new Attempt(ms(0), ms(150), ms(650)),          // throttle 150, exchange 500 (an HTTP timeout)
            new Attempt(ms(850), ms(850), ms(1_350)),      // retry delay 200, no throttle, exchange 500
            new Attempt(ms(1_750), ms(1_800), ms(1_950))));// retry delay 400, throttle 50, exchange 150

    @Test
    @DisplayName("throttle delay and exchange duration of each attempt are calculated from its three instants")
    void attemptDurations() {
        List<Attempt> attempts = timeline.attempts();
        assertEquals(List.of(Duration.ofMillis(150), Duration.ZERO, Duration.ofMillis(50)),
                attempts.stream().map(Attempt::throttleDelay).toList());
        assertEquals(List.of(Duration.ofMillis(500), Duration.ofMillis(500), Duration.ofMillis(150)),
                attempts.stream().map(Attempt::exchangeDuration).toList());
    }

    @Test
    @DisplayName("retry delays sit between attempts: none before the first, none after the last")
    void retryDelays() {
        assertEquals(2, timeline.retries());
        assertEquals(List.of(Duration.ofMillis(200), Duration.ofMillis(400)), timeline.retryDelays());
        assertEquals(Duration.ZERO, timeline.retryDelay(0));
        assertEquals(Duration.ofMillis(2_000), timeline.processingDuration());
    }

    @Test
    @DisplayName("Lombok's @With replaces the timeline and keeps everything else")
    void withTimeline() {
        CheckOneAuditEvent passed = CheckOneAuditEvent.passed(T0);
        CheckOneAuditEvent stamped = passed.withTimeline(timeline);

        assertNotSame(passed, stamped);
        assertEquals(timeline, stamped.timeline());
        assertEquals(passed.status(), stamped.status());
        assertEquals(ms(2_000), stamped.at());
        assertEquals(List.of(), Timeline.at(T0).retryDelays());
    }
}
