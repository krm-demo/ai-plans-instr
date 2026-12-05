package org.krmdemo.plansinstr.core.model;

import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import com.fasterxml.jackson.annotation.JsonTypeName;
import lombok.Builder;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Objects;
import java.util.Optional;

/**
 * How often a plan runs, and in which {@link TimeSlot} of the day: a required part of {@link PlanInstructions}.
 * It gives {@link PlanExecution#scheduledAt()} when a plan is scheduled ({@link #first}) and when an execution
 * completes and the plan is rescheduled ({@link #next}); the execution itself does not use it.
 *
 * <p>A simplification of the real frequencies (which also pick concrete days of week and first and last days) for
 * the demo; all in UTC:
 * <table>
 *   <caption>The frequencies</caption>
 *   <tr><th>JSON {@code kind}</th><th>parameters</th><th>runs</th></tr>
 *   <tr><td>{@code ONE_TIME}</td><td>{@code timeSlot}</td><td>once: not rescheduled after it completes</td></tr>
 *   <tr><td>{@code EVERY_TIME_SLOT}</td><td></td><td>in every slot: every two hours</td></tr>
 *   <tr><td>{@code DAILY}</td><td>{@code timeSlot}</td><td>every day</td></tr>
 *   <tr><td>{@code WEEKLY}</td><td>{@code dayOfWeek}, {@code timeSlot}</td><td>every {@code dayOfWeek}</td></tr>
 *   <tr><td>{@code MONTHLY}</td><td>{@code dayOfMonth}, {@code timeSlot}</td><td>every {@code dayOfMonth}</td></tr>
 *   <tr><td>{@code TWICE_A_MONTH}</td><td>{@code firstDay}, {@code secondDay}, {@code timeSlot}</td>
 *       <td>every {@code firstDay} and {@code secondDay}</td></tr>
 * </table>
 * A day of month that a month does not have (the 31st in April) means its last day.
 *
 * <p><b>The rule.</b> A run is due in the first matching slot that begins after a given instant, at a random
 * fraction of it: after {@code now} for the first run ({@link #first}); after both the completed execution's
 * {@code scheduledAt} and the moment it completed for the next run ({@link #next}), so an execution that completes
 * late does not schedule its successor into the past.
 *
 * <p>JSON: {@code {"kind":"WEEKLY","dayOfWeek":"MONDAY","timeSlot":5}}; the kinds are listed in {@link JsonSubTypes}
 * below, so a mapper needs no registration. Never rename a {@link JsonTypeName}: plan instructions are stored with
 * it. The domain:
 * <a href="https://github.com/krm-demo/ai-plans-instr/blob/main/plans-core/docs/domain.md">plans-core/docs/domain.md</a>
 * §5.
 */
@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, include = JsonTypeInfo.As.PROPERTY, property = PlanFrequency.KIND_PROPERTY)
@JsonSubTypes({
        @JsonSubTypes.Type(PlanFrequency.OneTime.class),
        @JsonSubTypes.Type(PlanFrequency.EveryTimeSlot.class),
        @JsonSubTypes.Type(PlanFrequency.Daily.class),
        @JsonSubTypes.Type(PlanFrequency.Weekly.class),
        @JsonSubTypes.Type(PlanFrequency.Monthly.class),
        @JsonSubTypes.Type(PlanFrequency.TwiceAMonth.class)})
public sealed interface PlanFrequency {

    /** The JSON property that names the kind of frequency. */
    String KIND_PROPERTY = "kind";

    /** At most this many days ahead are searched for a matching date (every frequency matches within a year). */
    int MAX_DAYS_AHEAD = 366;

    /** {@link EveryTimeSlot}: every two hours. */
    PlanFrequency EVERY_TIME_SLOT = new EveryTimeSlot();

    /** Once, in slot {@code timeSlot}. */
    static PlanFrequency oneTime(int timeSlot) {
        return new OneTime(TimeSlot.of(timeSlot));
    }

    /** Every day, in slot {@code timeSlot}. */
    static PlanFrequency daily(int timeSlot) {
        return new Daily(TimeSlot.of(timeSlot));
    }

    /** Every week on {@code dayOfWeek}, in slot {@code timeSlot}. */
    static PlanFrequency weekly(DayOfWeek dayOfWeek, int timeSlot) {
        return new Weekly(dayOfWeek, TimeSlot.of(timeSlot));
    }

    /** Every month on {@code dayOfMonth} ({@code 1..31}; past a month's end, its last day), in slot {@code timeSlot}. */
    static PlanFrequency monthly(int dayOfMonth, int timeSlot) {
        return new Monthly(dayOfMonth, TimeSlot.of(timeSlot));
    }

    /** Twice a month on {@code firstDay} and {@code secondDay} ({@code 1..31}, first before second), in {@code timeSlot}. */
    static PlanFrequency twiceAMonth(int firstDay, int secondDay, int timeSlot) {
        return new TwiceAMonth(firstDay, secondDay, TimeSlot.of(timeSlot));
    }

    /** The begin of the first matching slot that begins after {@code after}. */
    Instant firstSlotBeginAfter(Instant after);

    /** Whether the plan is rescheduled after an execution completes ({@code false} only for {@link OneTime}). */
    default boolean recurs() {
        return true;
    }

    /**
     * {@code scheduledAt} of the first execution of a plan: in the first matching slot that begins after
     * {@code now}, at {@code fraction} of it.
     */
    default Instant first(Instant now, double fraction) {
        return at(firstSlotBeginAfter(Objects.requireNonNull(now, "now")), fraction);
    }

    /**
     * {@code scheduledAt} of the next execution, when the one due at {@code scheduledAt} completed at
     * {@code completedAt}: in the first matching slot that begins after both, at {@code fraction} of it; empty for
     * {@link OneTime}.
     */
    default Optional<Instant> next(Instant scheduledAt, Instant completedAt, double fraction) {
        if (!recurs()) {
            return Optional.empty();
        }
        Instant after = completedAt.isAfter(scheduledAt) ? completedAt : scheduledAt;
        return Optional.of(at(firstSlotBeginAfter(after), fraction));
    }

    private static Instant at(Instant slotBegin, double fraction) {
        return TimeSlot.of(slotBegin).at(slotBegin.atZone(ZoneOffset.UTC).toLocalDate(), fraction);
    }

    /** {@code dayOfMonth}, or the last day of {@code date}'s month if the month is shorter. */
    private static int clampedDay(LocalDate date, int dayOfMonth) {
        return Math.min(dayOfMonth, date.lengthOfMonth());
    }

    private static int requireDayOfMonth(String name, int day) {
        if (day < 1 || day > 31) {
            throw new IllegalArgumentException(name + " must be 1..31: " + day);
        }
        return day;
    }

    /** A frequency that runs in one slot of the day on the dates it {@linkplain #matches matches}. */
    sealed interface InTimeSlot extends PlanFrequency permits OneTime, Daily, Weekly, Monthly, TwiceAMonth {

        /** The slot of the day the runs are due in. */
        TimeSlot timeSlot();

        /** Whether a run may be due on {@code date}. */
        boolean matches(LocalDate date);

        @Override
        default Instant firstSlotBeginAfter(Instant after) {
            LocalDate from = after.atZone(ZoneOffset.UTC).toLocalDate();
            for (int day = 0; day <= MAX_DAYS_AHEAD; day++) {
                LocalDate date = from.plusDays(day);
                Instant begin = timeSlot().begin(date);
                if (begin.isAfter(after) && matches(date)) {
                    return begin;
                }
            }
            throw new IllegalStateException(this + " matches no date within " + MAX_DAYS_AHEAD + " days after " + after);
        }
    }

    /**
     * Once: the plan is not rescheduled after its execution completes.
     * JSON {@code {"kind":"ONE_TIME","timeSlot":5}}.
     *
     * @param timeSlot the slot the only run is due in
     */
    @Builder(toBuilder = true)
    @JsonTypeName("ONE_TIME")
    record OneTime(TimeSlot timeSlot) implements InTimeSlot {
        public OneTime {
            Objects.requireNonNull(timeSlot, "timeSlot");
        }

        @Override
        public boolean matches(LocalDate date) {
            return true;
        }

        @Override
        public boolean recurs() {
            return false;
        }
    }

    /** Every two hours: in the next slot, whichever it is. JSON {@code {"kind":"EVERY_TIME_SLOT"}}. */
    @JsonTypeName("EVERY_TIME_SLOT")
    record EveryTimeSlot() implements PlanFrequency {
        @Override
        public Instant firstSlotBeginAfter(Instant after) {
            LocalDate date = after.atZone(ZoneOffset.UTC).toLocalDate();
            return TimeSlot.of(after).begin(date).plus(TimeSlot.LENGTH);
        }
    }

    /**
     * Every day. JSON {@code {"kind":"DAILY","timeSlot":5}}.
     *
     * @param timeSlot the slot the runs are due in
     */
    @Builder(toBuilder = true)
    @JsonTypeName("DAILY")
    record Daily(TimeSlot timeSlot) implements InTimeSlot {
        public Daily {
            Objects.requireNonNull(timeSlot, "timeSlot");
        }

        @Override
        public boolean matches(LocalDate date) {
            return true;
        }
    }

    /**
     * Every week on {@code dayOfWeek}. JSON {@code {"kind":"WEEKLY","dayOfWeek":"MONDAY","timeSlot":5}}.
     *
     * @param dayOfWeek the day of the runs
     * @param timeSlot  the slot the runs are due in
     */
    @Builder(toBuilder = true)
    @JsonTypeName("WEEKLY")
    record Weekly(DayOfWeek dayOfWeek, TimeSlot timeSlot) implements InTimeSlot {
        public Weekly {
            Objects.requireNonNull(dayOfWeek, "dayOfWeek");
            Objects.requireNonNull(timeSlot, "timeSlot");
        }

        @Override
        public boolean matches(LocalDate date) {
            return date.getDayOfWeek() == dayOfWeek;
        }
    }

    /**
     * Every month on {@code dayOfMonth}. JSON {@code {"kind":"MONTHLY","dayOfMonth":15,"timeSlot":5}}.
     *
     * @param dayOfMonth {@code 1..31}; in a month that does not have it, the month's last day
     * @param timeSlot   the slot the runs are due in
     */
    @Builder(toBuilder = true)
    @JsonTypeName("MONTHLY")
    record Monthly(int dayOfMonth, TimeSlot timeSlot) implements InTimeSlot {
        public Monthly {
            requireDayOfMonth("dayOfMonth", dayOfMonth);
            Objects.requireNonNull(timeSlot, "timeSlot");
        }

        @Override
        public boolean matches(LocalDate date) {
            return date.getDayOfMonth() == clampedDay(date, dayOfMonth);
        }
    }

    /**
     * Twice a month, on {@code firstDay} and {@code secondDay}.
     * JSON {@code {"kind":"TWICE_A_MONTH","firstDay":1,"secondDay":15,"timeSlot":5}}.
     *
     * @param firstDay  {@code 1..30}; in a month that does not have it, the month's last day
     * @param secondDay {@code firstDay + 1 .. 31}; in a month that does not have it, the month's last day
     * @param timeSlot  the slot the runs are due in
     */
    @Builder(toBuilder = true)
    @JsonTypeName("TWICE_A_MONTH")
    record TwiceAMonth(int firstDay, int secondDay, TimeSlot timeSlot) implements InTimeSlot {
        public TwiceAMonth {
            requireDayOfMonth("firstDay", firstDay);
            requireDayOfMonth("secondDay", secondDay);
            if (firstDay >= secondDay) {
                throw new IllegalArgumentException("firstDay must be before secondDay: " + firstDay + ", " + secondDay);
            }
            Objects.requireNonNull(timeSlot, "timeSlot");
        }

        @Override
        public boolean matches(LocalDate date) {
            int day = date.getDayOfMonth();
            return day == clampedDay(date, firstDay) || day == clampedDay(date, secondDay);
        }
    }
}
