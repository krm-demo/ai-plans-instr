package org.krmdemo.plansinstr.dashboard.web;

import java.time.Duration;
import java.util.Arrays;
import java.util.Locale;

/**
 * Which AuditEvents the page is about: from {@code now - duration} to now, with the right end open (live).
 * Chosen by {@code ?range=hour|day|week|month}; {@link #DEFAULT} without it.
 *
 * <p>For now the page only says which range it is about; filtering the executions by their AuditEvents comes with
 * the reactive pipeline.
 */
public enum TimeRange {

    HOUR("last hour", Duration.ofHours(1)),
    DAY("last day", Duration.ofDays(1)),
    WEEK("last week", Duration.ofDays(7)),
    MONTH("last month", Duration.ofDays(30));

    /** The range of a page without {@code ?range=}. */
    public static final TimeRange DEFAULT = DAY;

    private final String label;
    private final Duration duration;

    TimeRange(String label, Duration duration) {
        this.label = label;
        this.duration = duration;
    }

    /** {@code hour}, {@code day}, {@code week}, {@code month}: the value of {@code ?range=}. */
    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public String label() {
        return label;
    }

    public Duration duration() {
        return duration;
    }

    /** The name of the clock text with this range's left end: {@code fromDay}. */
    public String textKey() {
        return "from" + name().charAt(0) + id().substring(1);
    }

    /** The range named in {@code ?range=} (any case); {@link #DEFAULT} for a missing or unknown one. */
    public static TimeRange parse(String id) {
        if (id == null) {
            return DEFAULT;
        }
        return Arrays.stream(values()).filter(r -> r.id().equalsIgnoreCase(id.strip())).findFirst().orElse(DEFAULT);
    }
}
