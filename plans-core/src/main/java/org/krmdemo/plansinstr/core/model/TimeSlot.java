package org.krmdemo.plansinstr.core.model;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.util.Locale;

/**
 * One of the twelve two-hour slots of a day, in UTC: slot {@code #i} is {@code [2i:00, 2i+2:00)}, so {@code #0} is
 * {@code [00:00, 02:00)} and {@code #11} is {@code [22:00, 24:00)}. The slots cover the days without gaps.
 *
 * <p>A slot is a required part of every {@link PlanFrequency} (except {@link PlanFrequency.EveryTimeSlot}, which
 * runs in all of them). It is used only to generate {@link PlanExecution#scheduledAt()} when a plan is scheduled or
 * rescheduled: the slot's begin on the chosen date plus a random offset inside the slot ({@link #at}). The random
 * offset spreads the executions of many plans over the two hours, so there is no spike of executions at one moment
 * (which the throttle would only slow down). The execution itself does not care about the slot; the slot of an
 * execution is calculated from its {@code scheduledAt} ({@link #of(Instant)}), for display only. How plans are
 * scheduled: <a href="https://github.com/krm-demo/ai-plans-instr/blob/main/plans-core/docs/domain.md">plans-core/docs/domain.md</a>
 * §5.
 *
 * <p>JSON: the index, a number ({@code "timeSlot":5}). An instant is shown with its slot as
 * {@code 2026-DEC-05 (Sat) #5} ({@link #label(Instant)}).
 *
 * @param index {@code 0..11}: the slot begins at {@code 2 × index} o'clock UTC
 */
public record TimeSlot(int index) {

    /** The slots of one day. */
    public static final int SLOTS_PER_DAY = 12;
    /** The length of every slot (UTC has no daylight saving time). */
    public static final Duration LENGTH = Duration.ofHours(24 / SLOTS_PER_DAY);

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy-MMM-dd", Locale.ENGLISH);

    @JsonCreator(mode = JsonCreator.Mode.DELEGATING)
    public TimeSlot {
        if (index < 0 || index >= SLOTS_PER_DAY) {
            throw new IllegalArgumentException("index must be 0.." + (SLOTS_PER_DAY - 1) + ": " + index);
        }
    }

    /** Slot {@code #index}. */
    public static TimeSlot of(int index) {
        return new TimeSlot(index);
    }

    /** The slot that holds {@code instant} (UTC). */
    public static TimeSlot of(Instant instant) {
        return new TimeSlot(utc(instant).getHour() / (int) LENGTH.toHours());
    }

    /** {@code 2026-DEC-05 (Sat) #5}: the UTC date of {@code instant}, its day of week, and the index of its slot. */
    public static String label(Instant instant) {
        LocalDate date = utc(instant).toLocalDate();
        return DATE.format(date).toUpperCase(Locale.ENGLISH)
                + " (" + date.getDayOfWeek().getDisplayName(TextStyle.SHORT, Locale.ENGLISH) + ") #"
                + of(instant).index();
    }

    /** How far into its slot {@code instant} is, in {@code [00:00, 120:00)}. */
    public static Duration offsetOf(Instant instant) {
        return Duration.between(of(instant).begin(utc(instant).toLocalDate()), instant);
    }

    /** The index, as written in JSON. */
    @JsonValue
    @Override
    public int index() {
        return index;
    }

    /** The first instant of this slot on {@code date}. */
    public Instant begin(LocalDate date) {
        return date.atStartOfDay(ZoneOffset.UTC).plus(LENGTH.multipliedBy(index)).toInstant();
    }

    /**
     * The instant at {@code fraction} of this slot on {@code date}, to the millisecond: {@code 0} is its begin, values
     * close to {@code 1} are close to its end. The scheduler passes a random fraction (uniform, or one drawn from
     * another distribution and mapped into {@code [0, 1)}).
     */
    public Instant at(LocalDate date, double fraction) {
        if (!(fraction >= 0 && fraction < 1)) {
            throw new IllegalArgumentException("fraction must be in [0, 1): " + fraction);
        }
        return begin(date).plusMillis((long) Math.floor(LENGTH.toMillis() * fraction));
    }

    /** {@code #5}. */
    @Override
    public String toString() {
        return "#" + index;
    }

    private static ZonedDateTime utc(Instant instant) {
        return instant.atZone(ZoneOffset.UTC);
    }
}
