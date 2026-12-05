package org.krmdemo.plansinstr.dashboard.web;

import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SseSessionsTest {

    private final AtomicReference<Instant> now = new AtomicReference<>(Instant.parse("2026-12-04T23:00:00Z"));
    private final Clock clock = new Clock() {
        public ZoneOffset getZone() {
            return ZoneOffset.UTC;
        }

        public Clock withZone(java.time.ZoneId zone) {
            return this;
        }

        public Instant instant() {
            return now.get();
        }
    };
    private final SseSessions sessions = new SseSessions(clock);

    @Test
    void aSessionCountsWhatItWasSent() {
        SseSessions.Session s = sessions.open();
        s.sent("snapshot");
        now.set(now.get().plusSeconds(5));
        s.sent("clock");
        s.sent("clock");
        Map<String, Object> st = s.status();
        assertEquals(true, st.get("open"));
        assertEquals(3L, st.get("eventsSent"));
        assertEquals("clock", st.get("lastEvent"));
        assertEquals(Instant.parse("2026-12-04T23:00:05Z"), st.get("lastEventAt"));
        assertEquals(Map.of("clock", 2L, "snapshot", 1L), st.get("eventsByName"));
        assertEquals("5s", st.get("connectedFor"));
        assertEquals(1, sessions.openCount());
        assertEquals(8, s.shortId().length());
    }

    @Test
    void aClosedSessionIsKeptForAWhile() {
        SseSessions.Session s = sessions.open();
        s.close("cancel");
        assertEquals(0, sessions.openCount());
        assertEquals("cancel", s.status().get("closedBy"));
        assertTrue(sessions.get(s.id()).isPresent());
        now.set(now.get().plus(SseSessions.RETAIN).plusSeconds(1));
        sessions.open();                                   // purges the old ones
        assertFalse(sessions.get(s.id()).isPresent());
        assertFalse(sessions.get(null).isPresent());
        assertEquals(Duration.ofMinutes(10), SseSessions.RETAIN);
    }
}
