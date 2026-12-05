package org.krmdemo.plansinstr.core.model;

import com.fasterxml.jackson.annotation.JsonIgnore;
import lombok.Builder;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.util.Comparator;
import java.util.Locale;
import java.util.Objects;

/**
 * One of the twelve two-hour slots of a day, in a time zone: slot {@code #i} is
 * {@code [2i:00, 2i+2:00)} local time, so {@code #0} is {@code [00:00, 02:00)} and {@code #11} is
 * {@code [22:00, 24:00)}. The days are covered without gaps.
 *
 * <p>A {@link PlanExecution} is scheduled into a slot, and its {@link PlanExecution#scheduledAt()} is a concrete
 * instant inside that slot: the slot's {@linkplain #begin() begin} plus an offset drawn at random when the execution
 * is scheduled ({@link #at(double)}). The random offset spreads the executions of many plans over the slot, so there
 * is no spike of executions at one moment (which the throttle would only slow down). How plans are scheduled into
 * slots: <a href="https://github.com/krm-demo/ai-plans-instr/blob/main/plans-core/docs/domain.md">plans-core/docs/domain.md</a> §5.
 *
 * <p>A slot is written {@code 2026-DEC-05 (Sat) #5} ({@link #toString()}); in JSON it is
 * {@code {"date":"2026-12-05","index":5,"zone":"America/New_York"}}.
 *
 * <p>On the days daylight saving time changes, the slot that holds the change is one hour shorter or longer: a
 * slot is defined by its local begin and end, not by its length.
 *
 * @param date  the local date of the slot, in {@code zone}
 * @param index {@code 0..11}: the slot's begin is {@code 2 × index} o'clock
 * @param zone  the time zone whose local time the slot follows
 * @see PlanFrequency which slot comes next
 */
@Builder(toBuilder = true)
public record TimeSlot(LocalDate date, int index, ZoneId zone) implements Comparable<TimeSlot> {

    /** The slots of one day. */
    public static final int SLOTS_PER_DAY = 12;
    /** The nominal length of a slot (except on the days daylight saving time changes). */
    public static final Duration LENGTH = Duration.ofHours(24 / SLOTS_PER_DAY);
    /** The zone of the demo: the bank's, and the dashboard's. */
    public static final ZoneId DEFAULT_ZONE = ZoneId.of("America/New_York");

    private static final Comparator<TimeSlot> ORDER =
            Comparator.comparing(TimeSlot::begin).thenComparing(slot -> slot.zone().getId());
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy-MMM-dd", Locale.ENGLISH);

    public TimeSlot {
        Objects.requireNonNull(date, "date");
        Objects.requireNonNull(zone, "zone");
        if (index < 0 || index >= SLOTS_PER_DAY) {
            throw new IllegalArgumentException("index must be 0.." + (SLOTS_PER_DAY - 1) + ": " + index);
        }
    }

    /** The slot that holds {@code instant}, in {@code zone}. */
    public static TimeSlot of(Instant instant, ZoneId zone) {
        ZonedDateTime local = instant.atZone(zone);
        return new TimeSlot(local.toLocalDate(), local.getHour() / (24 / SLOTS_PER_DAY), zone);
    }

    /** The slot of {@code date} that begins at {@code 2 × index} o'clock, in {@link #DEFAULT_ZONE}. */
    public static TimeSlot of(LocalDate date, int index) {
        return new TimeSlot(date, index, DEFAULT_ZONE);
    }

    /** The first instant of the slot. */
    @JsonIgnore
    public Instant begin() {
        return localBegin(date, index).atZone(zone).toInstant();
    }

    /** The first instant after the slot: the {@linkplain #begin() begin} of the {@linkplain #next() next} one. */
    @JsonIgnore
    public Instant end() {
        return next().begin();
    }

    /** The real length of the slot: {@link #LENGTH}, except on the days daylight saving time changes. */
    @JsonIgnore
    public Duration length() {
        return Duration.between(begin(), end());
    }

    /** Whether {@code instant} is in {@code [begin, end)}. */
    public boolean contains(Instant instant) {
        return !instant.isBefore(begin()) && instant.isBefore(end());
    }

    /** How far into the slot {@code instant} is: {@code instant − begin}. */
    public Duration offsetOf(Instant instant) {
        if (!contains(instant)) {
            throw new IllegalArgumentException(instant + " is not in " + this);
        }
        return Duration.between(begin(), instant);
    }

    /**
     * The instant at {@code fraction} of the slot, to the millisecond: {@code 0} is its begin, values close to
     * {@code 1} are close to its end. The scheduler passes a random fraction (uniform, or one drawn from another
     * distribution and mapped into {@code [0, 1)}).
     */
    public Instant at(double fraction) {
        if (!(fraction >= 0 && fraction < 1)) {
            throw new IllegalArgumentException("fraction must be in [0, 1): " + fraction);
        }
        return begin().plusMillis((long) Math.floor(length().toMillis() * fraction));
    }

    /** The slot right after this one (the first slot of the next day after {@code #11}). */
    public TimeSlot next() {
        return index + 1 < SLOTS_PER_DAY
                ? new TimeSlot(date, index + 1, zone)
                : new TimeSlot(date.plusDays(1), 0, zone);
    }

    /** The slot with the same index on {@code otherDate}. */
    public TimeSlot onDate(LocalDate otherDate) {
        return new TimeSlot(otherDate, index, zone);
    }

    /** Ordered by begin (then by zone, so the order agrees with {@code equals}). */
    @Override
    public int compareTo(TimeSlot other) {
        return ORDER.compare(this, other);
    }

    /** Whether this slot begins after {@code other} begins. */
    public boolean isAfter(TimeSlot other) {
        return begin().isAfter(other.begin());
    }

    /** {@code 2026-DEC-05 (Sat) #5}: the date, its day of week and the index (the zone is not written). */
    @Override
    public String toString() {
        return DATE.format(date).toUpperCase(Locale.ENGLISH)
                + " (" + date.getDayOfWeek().getDisplayName(TextStyle.SHORT, Locale.ENGLISH) + ") #" + index;
    }

    private static java.time.LocalDateTime localBegin(LocalDate date, int index) {
        return date.atTime(LocalTime.of(index * (24 / SLOTS_PER_DAY), 0));
    }
}
