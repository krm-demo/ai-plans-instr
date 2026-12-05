package org.krmdemo.plansinstr.dashboard.board;

import org.krmdemo.plansinstr.dashboard.model.ExecutionView;
import com.fasterxml.jackson.annotation.JsonIgnore;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * The events of the SSE stream ({@code GET /sse-live-page/events}). The SSE event name is {@link #eventName()};
 * the data is the record as JSON.
 *
 * <p>Every event fixes part of the page completely, so the last one received wins:
 * {@link Snapshot} the whole page, {@link Execution} one row in every view, {@link Summary}
 * the counts and the amount scale, {@link Clock} the time.
 */
public sealed interface DashboardEvent {

    /** The SSE event name. */
    @JsonIgnore
    String eventName();

    /**
     * The whole board, sent first on every connection (also after a reconnect), so a page that
     * joins late is correct at once. Rows not in it are removed by the page.
     *
     * @param session the id of the SSE session this snapshot opens ({@code POST /sse-live-page} with {@code session=<id>} gives
     *                its status); {@code null} in the board's own snapshot, set per connection
     */
    record Snapshot(Clock clock, Summary summary, List<Execution> rows, String session) implements DashboardEvent {

        /** The same snapshot, for the SSE session {@code id}. */
        public Snapshot forSession(String id) {
            return new Snapshot(clock, summary, rows, id);
        }

        public String eventName() {
            return "snapshot";
        }
    }

    /**
     * The full current state of one execution.
     *
     * @param seq       increases with every event of the board: the page ignores an event older
     *                  than what a row already shows
     * @param execution the state (the draft schema of the real pipeline)
     * @param row       what the page binds, computed from {@code execution}
     */
    record Execution(long seq, ExecutionView execution, RowModel row) implements DashboardEvent {
        public String eventName() {
            return "execution";
        }
    }

    /** An executed row left the board (only the newest executed rows are kept). */
    record Evicted(long seq, String key) implements DashboardEvent {
        public String eventName() {
            return "evicted";
        }
    }

    /**
     * Counts and scales across all rows.
     *
     * @param counts number of executions per {@code AuditStatus} name and per {@code ExecutionPhase} name
     * @param text   texts by placeholder name (for example the scale's edge labels)
     * @param vars   CSS custom properties for the page root: {@code min}, {@code max}, {@code range}
     *               of the Amount-Scale
     */
    record Summary(Map<String, Integer> counts, Map<String, String> text, Map<String, Double> vars)
            implements DashboardEvent {
        public String eventName() {
            return "summary";
        }
    }

    /**
     * The (simulated) time: the Time-Line moves by {@code vars.now}.
     *
     * @param now  the time
     * @param text texts: {@code clock}, and the times at the Time-Line's edges
     * @param vars {@code now}: seconds since the origin
     */
    record Clock(Instant now, Map<String, String> text, Map<String, Double> vars) implements DashboardEvent {
        public String eventName() {
            return "clock";
        }
    }
}
