package org.krmdemo.plansinstr.core.model;

import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import com.fasterxml.jackson.annotation.JsonTypeName;
import lombok.Builder;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Objects;
import java.util.Optional;

/**
 * How often a plan runs: which {@link TimeSlot} its next {@link PlanExecution} is scheduled into when the current
 * one completes. Part of {@link PlanInstructions}; a {@link PlanExecution} reads it from the plan instructions it
 * embeds ({@link PlanExecution#planFrequency()}).
 *
 * <p>A simplification of the real frequencies (which also pick concrete days of week and first and last days) for
 * the demo:
 * <table>
 *   <caption>The frequencies</caption>
 *   <tr><th>JSON {@code kind}</th><th>record</th><th>the next slot</th></tr>
 *   <tr><td>{@code ONE_TIME}</td><td>{@link OneTime}</td><td>none: the plan is not rescheduled</td></tr>
 *   <tr><td>{@code EVERY_TIME_SLOT}</td><td>{@link EveryTimeSlot}</td><td>the next slot (every 2 hours)</td></tr>
 *   <tr><td>{@code DAILY}</td><td>{@link Daily}</td><td>the same slot of the next day</td></tr>
 *   <tr><td>{@code WEEKLY}</td><td>{@link Weekly}</td><td>the same slot of the next {@code dayOfWeek}</td></tr>
 *   <tr><td>{@code MONTHLY}</td><td>{@link Monthly}</td><td>the same slot of the next {@code dayOfMonth}</td></tr>
 *   <tr><td>{@code TWICE_A_MONTH}</td><td>{@link TwiceAMonth}</td><td>the same slot of the next
 *       {@code firstDay} or {@code secondDay}</td></tr>
 * </table>
 *
 * <p><b>The next slot</b> ({@link #next(TimeSlot, Instant)}) is counted from the slot of the completed execution,
 * but never from before the moment it completed: an execution that completes late (retries, an outage) does not
 * schedule its successor into the past. The next slot is the first one that matches the frequency and begins after
 * both the completed execution's slot and the slot in which it completed. The slot index (the time of day) is kept;
 * so is the zone. A day of month that a month does not have (the 31st in April) means its last day.
 *
 * <p>JSON: {@code {"kind":"WEEKLY","dayOfWeek":"MONDAY"}}; the kinds are listed in {@link JsonSubTypes} below, so a
 * mapper needs no registration. Never rename a {@link JsonTypeName}: plan instructions are stored with it.
 *
 * <p>How plans are scheduled and rescheduled:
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

    /** At most one year of days is searched for the next matching date (every frequency matches within one). */
    int MAX_DAYS_AHEAD = 366;

    /** {@link OneTime}: run once, never reschedule. */
    PlanFrequency ONE_TIME = new OneTime();
    /** {@link EveryTimeSlot}: every two hours. */
    PlanFrequency EVERY_TIME_SLOT = new EveryTimeSlot();
    /** {@link Daily}: every day, in the same slot. */
    PlanFrequency DAILY = new Daily();

    /** Every week on {@code dayOfWeek}. */
    static PlanFrequency weekly(DayOfWeek dayOfWeek) {
        return new Weekly(dayOfWeek);
    }

    /** Every month on {@code dayOfMonth} ({@code 1..31}; past a month's end, its last day). */
    static PlanFrequency monthly(int dayOfMonth) {
        return new Monthly(dayOfMonth);
    }

    /** Twice a month, on {@code firstDay} and {@code secondDay} ({@code 1..31}, {@code firstDay < secondDay}). */
    static PlanFrequency twiceAMonth(int firstDay, int secondDay) {
        return new TwiceAMonth(firstDay, secondDay);
    }

    /** Whether a run on {@code date} matches (always, for the kinds that do not depend on the date). */
    boolean matches(LocalDate date);

    /** Whether the plan is rescheduled after an execution completes ({@code false} only for {@link OneTime}). */
    default boolean recurs() {
        return true;
    }

    /**
     * The slot of the next execution, after an execution in {@code completedSlot} completed at
     * {@code completedAt}; empty for {@link OneTime}. See the class comment for the rule.
     */
    default Optional<TimeSlot> next(TimeSlot completedSlot, Instant completedAt) {
        Objects.requireNonNull(completedSlot, "completedSlot");
        Objects.requireNonNull(completedAt, "completedAt");
        if (!recurs()) {
            return Optional.empty();
        }
        TimeSlot slotOfCompletion = TimeSlot.of(completedAt, completedSlot.zone());
        TimeSlot after = slotOfCompletion.isAfter(completedSlot) ? slotOfCompletion : completedSlot;
        return Optional.of(firstAfter(after, completedSlot.index()));
    }

    /**
     * The first matching slot that begins after {@code after}, with index {@code index}. {@link EveryTimeSlot}
     * overrides it: there every slot matches, whatever its index.
     */
    default TimeSlot firstAfter(TimeSlot after, int index) {
        TimeSlot candidate = new TimeSlot(after.date(), index, after.zone());
        for (int day = 0; day <= MAX_DAYS_AHEAD; day++) {
            TimeSlot slot = candidate.onDate(after.date().plusDays(day));
            if (slot.isAfter(after) && matches(slot.date())) {
                return slot;
            }
        }
        throw new IllegalStateException(this + " matches no date within " + MAX_DAYS_AHEAD + " days after " + after);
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

    /** Run once: the plan is not rescheduled after its execution completes. JSON {@code {"kind":"ONE_TIME"}}. */
    @JsonTypeName("ONE_TIME")
    record OneTime() implements PlanFrequency {
        @Override
        public boolean matches(LocalDate date) {
            return true;
        }

        @Override
        public boolean recurs() {
            return false;
        }
    }

    /** Every two hours: the next slot, whatever its index. JSON {@code {"kind":"EVERY_TIME_SLOT"}}. */
    @JsonTypeName("EVERY_TIME_SLOT")
    record EveryTimeSlot() implements PlanFrequency {
        @Override
        public boolean matches(LocalDate date) {
            return true;
        }

        @Override
        public TimeSlot firstAfter(TimeSlot after, int index) {
            return after.next();
        }
    }

    /** Every day, in the same slot. JSON {@code {"kind":"DAILY"}}. */
    @JsonTypeName("DAILY")
    record Daily() implements PlanFrequency {
        @Override
        public boolean matches(LocalDate date) {
            return true;
        }
    }

    /**
     * Every week on {@code dayOfWeek}, in the same slot. JSON {@code {"kind":"WEEKLY","dayOfWeek":"MONDAY"}}.
     *
     * @param dayOfWeek the day of the runs
     */
    @Builder(toBuilder = true)
    @JsonTypeName("WEEKLY")
    record Weekly(DayOfWeek dayOfWeek) implements PlanFrequency {
        public Weekly {
            Objects.requireNonNull(dayOfWeek, "dayOfWeek");
        }

        @Override
        public boolean matches(LocalDate date) {
            return date.getDayOfWeek() == dayOfWeek;
        }
    }

    /**
     * Every month on {@code dayOfMonth}, in the same slot. JSON {@code {"kind":"MONTHLY","dayOfMonth":15}}.
     *
     * @param dayOfMonth {@code 1..31}; in a month that does not have it, the month's last day
     */
    @Builder(toBuilder = true)
    @JsonTypeName("MONTHLY")
    record Monthly(int dayOfMonth) implements PlanFrequency {
        public Monthly {
            requireDayOfMonth("dayOfMonth", dayOfMonth);
        }

        @Override
        public boolean matches(LocalDate date) {
            return date.getDayOfMonth() == clampedDay(date, dayOfMonth);
        }
    }

    /**
     * Twice a month, on {@code firstDay} and {@code secondDay}, in the same slot.
     * JSON {@code {"kind":"TWICE_A_MONTH","firstDay":1,"secondDay":15}}.
     *
     * @param firstDay  {@code 1..30}; in a month that does not have it, the month's last day
     * @param secondDay {@code firstDay + 1 .. 31}; in a month that does not have it, the month's last day
     */
    @Builder(toBuilder = true)
    @JsonTypeName("TWICE_A_MONTH")
    record TwiceAMonth(int firstDay, int secondDay) implements PlanFrequency {
        public TwiceAMonth {
            requireDayOfMonth("firstDay", firstDay);
            requireDayOfMonth("secondDay", secondDay);
            if (firstDay >= secondDay) {
                throw new IllegalArgumentException("firstDay must be before secondDay: " + firstDay + ", " + secondDay);
            }
        }

        @Override
        public boolean matches(LocalDate date) {
            int day = date.getDayOfMonth();
            return day == clampedDay(date, firstDay) || day == clampedDay(date, secondDay);
        }
    }
}
