package org.krmdemo.plansinstr.dashboard.web;

import org.krmdemo.plansinstr.dashboard.info.PageInfo;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.LongAdder;

/**
 * The SSE sessions of this sse-app: one per connection to {@code GET /sse-live-page/events}, from its first event to its end.
 *
 * <p>Each session gets an id when it opens; the page receives it in its first event (the {@code snapshot}) and shows
 * it in its footer. {@code POST /sse-live-page} with {@code session=<id>} returns the session's status as JSON. A closed session
 * stays known for {@link #RETAIN}, so its status can still be asked for after a reconnect.
 *
 * <p>Later, the same id is where a page will change its own session (how often the clock ticks, which events it
 * wants); today a session is only counted.
 */
public final class SseSessions {

    /** How long a closed session stays known. */
    public static final Duration RETAIN = Duration.ofMinutes(10);

    private final Map<String, Session> sessions = new ConcurrentHashMap<>();
    private final Clock clock;

    public SseSessions(Clock clock) {
        this.clock = clock;
    }

    /** A new session, open from now. */
    public Session open() {
        purge();
        Session s = new Session(UUID.randomUUID().toString(), clock.instant(), clock);
        sessions.put(s.id(), s);
        return s;
    }

    /** The session with this id, open or closed less than {@link #RETAIN} ago. */
    public Optional<Session> get(String id) {
        purge();
        return Optional.ofNullable(id == null ? null : sessions.get(id.strip()));
    }

    /** How many sessions are open now. */
    public long openCount() {
        return sessions.values().stream().filter(Session::isOpen).count();
    }

    private void purge() {
        Instant oldest = clock.instant().minus(RETAIN);
        sessions.values().removeIf(s -> s.closedAt() != null && s.closedAt().isBefore(oldest));
    }

    /** One SSE connection: when it opened, what it was sent, when it closed. */
    public static final class Session {

        private final String id;
        private final Instant connectedAt;
        private final Clock clock;
        private final AtomicLong events = new AtomicLong();
        private final Map<String, LongAdder> byName = new ConcurrentHashMap<>();
        private volatile Instant lastEventAt;
        private volatile String lastEventName;
        private volatile Instant closedAt;
        private volatile String closedBy;

        Session(String id, Instant connectedAt, Clock clock) {
            this.id = id;
            this.connectedAt = connectedAt;
            this.clock = clock;
        }

        /** One more event went out. */
        public void sent(String eventName) {
            events.incrementAndGet();
            byName.computeIfAbsent(eventName == null ? "message" : eventName, n -> new LongAdder()).increment();
            lastEventName = eventName;
            lastEventAt = clock.instant();
        }

        /** The connection ended: {@code cancel} (the page went away), {@code onError} or {@code onComplete}. */
        public void close(String signal) {
            if (closedAt == null) {
                closedBy = signal;
                closedAt = clock.instant();
            }
        }

        public String id() {
            return id;
        }

        /** The first 8 characters of the id: what the footer shows. */
        public String shortId() {
            return id.substring(0, 8);
        }

        public Instant connectedAt() {
            return connectedAt;
        }

        public long events() {
            return events.get();
        }

        public Instant lastEventAt() {
            return lastEventAt;
        }

        public String lastEventName() {
            return lastEventName;
        }

        public Instant closedAt() {
            return closedAt;
        }

        public boolean isOpen() {
            return closedAt == null;
        }

        /** The status, as {@code POST /sse-live-page} returns it. */
        public Map<String, Object> status() {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", id);
            m.put("open", isOpen());
            m.put("connectedAt", connectedAt);
            m.put("connectedFor", PageInfo.duration(Duration.between(connectedAt, closedAt != null ? closedAt : clock.instant())));
            m.put("eventsSent", events.get());
            m.put("lastEventAt", lastEventAt);
            m.put("lastEvent", lastEventName);
            Map<String, Long> counts = new TreeMap<>();
            byName.forEach((name, n) -> counts.put(name, n.sum()));
            m.put("eventsByName", counts);
            if (closedAt != null) {
                m.put("closedAt", closedAt);
                m.put("closedBy", closedBy);
            }
            return m;
        }
    }
}
