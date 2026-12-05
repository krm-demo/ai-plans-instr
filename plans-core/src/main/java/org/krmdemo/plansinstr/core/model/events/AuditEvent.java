package org.krmdemo.plansinstr.core.model.events;

import org.krmdemo.plansinstr.core.model.PlanExecution;
import org.krmdemo.plansinstr.core.model.enums.AuditStatus;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonPropertyOrder;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import com.fasterxml.jackson.annotation.JsonTypeName;

import java.time.Instant;
import java.util.List;
import java.util.Objects;

/**
 * Result of one retriever. Each retriever produces exactly one event type, and each event
 * type comes from exactly one retriever.
 *
 * <p>The interface is open: implementations live next to their retrievers, outside this
 * library. Implementations should be records.
 *
 * <p>JSON: the type name is the {@code __eventType__} property and comes from the
 * implementation's {@link JsonTypeName} only. This library does not know the implementations,
 * so each one is registered with the mapper by the library that defines it, e.g.
 * {@code JsonMapper.builder().registerSubtypes(MyEvent.class)}. A type name the mapper does
 * not know is read as {@link UnknownAuditEvent}, which writes the original JSON back
 * unchanged. Never rename a {@link JsonTypeName} or a record component of an event that may
 * already be stored.
 *
 * <p><b>Timeline.</b> Every event type has the component {@code Timeline timeline}: when the pipeline began and
 * ended its exchange with the retriever, and each {@link Attempt} of it (one, or more for a retriever with
 * retries). The stage that calls the retriever stamps it ({@link #withTimeline}); throttle and retry waits,
 * retries and durations are calculated from it, never stored. Only {@link UnknownAuditEvent} has none.
 */
@JsonTypeInfo(
        use = JsonTypeInfo.Id.NAME,
        include = JsonTypeInfo.As.EXISTING_PROPERTY,
        property = AuditEvent.TYPE_PROPERTY,
        defaultImpl = UnknownAuditEvent.class,
        visible = true)
@JsonPropertyOrder(AuditEvent.TYPE_PROPERTY)
public interface AuditEvent {

    String TYPE_PROPERTY = "__eventType__";

    /**
     * When the pipeline began and ended this exchange with the retriever, with every attempt; {@code null} only
     * for {@link UnknownAuditEvent}.
     */
    Timeline timeline();

    /** This event with the given timeline (the stage stamps the times it measured). */
    AuditEvent withTimeline(Timeline timeline);

    /** When the event was ready: {@link Timeline#processingEnd()}; calculated, not stored. */
    @JsonIgnore
    default Instant at() {
        Timeline timeline = timeline();
        return timeline == null ? null : timeline.processingEnd();
    }

    /** The status this event reports; {@code null} only for {@link UnknownAuditEvent}. */
    AuditStatus status();

    /**
     * The type-specific part: returns {@code input} with the derived properties this event
     * writes, using {@code input}'s {@code with...} methods. Only the derived properties of the
     * result are kept; status and the event list are set by
     * {@link PlanExecution#apply(AuditEvent)}. Only called when the status
     * {@linkplain AuditStatus#carriesData() carries data}.
     */
    PlanExecution derive(PlanExecution input);

    /** {@code planExecOut = auditEvent.applyTo(planExecOut)}. */
    default PlanExecution applyTo(PlanExecution execution) {
        return execution.apply(this);
    }

    /** The JSON type name, taken from {@link JsonTypeName}. */
    @JsonProperty(value = TYPE_PROPERTY, access = JsonProperty.Access.READ_ONLY)
    default String eventType() {
        JsonTypeName name = getClass().getAnnotation(JsonTypeName.class);
        if (name == null) {
            throw new IllegalStateException(getClass().getName() + " needs @JsonTypeName");
        }
        return name.value();
    }

    @JsonIgnore
    default boolean isFailed() {
        return status() != null && status().isFailed();
    }

    /**
     * One try of the exchange with a retriever.
     *
     * @param attemptBegin  the attempt starts (it may wait for a throttle first)
     * @param exchangeBegin the call to the retriever's service starts: {@code exchangeBegin − attemptBegin} is the
     *                      throttle wait
     * @param attemptEnd    the attempt ends: an answer, an error or a timeout; {@code attemptEnd − exchangeBegin}
     *                      is the exchange duration
     */
    record Attempt(Instant attemptBegin, Instant exchangeBegin, Instant attemptEnd) {

        public Attempt {
            Objects.requireNonNull(attemptBegin, "attemptBegin");
            Objects.requireNonNull(exchangeBegin, "exchangeBegin");
            Objects.requireNonNull(attemptEnd, "attemptEnd");
            requireOrdered("attemptBegin", attemptBegin, "exchangeBegin", exchangeBegin);
            requireOrdered("exchangeBegin", exchangeBegin, "attemptEnd", attemptEnd);
        }
    }

    /**
     * The time line of one event: the whole exchange with the retriever, and its attempts in order. The retry wait
     * before attempt {@code i+1} is {@code attempts[i+1].attemptBegin − attempts[i].attemptEnd}; the retries are
     * {@code attempts.size() − 1}.
     *
     * @param processingBegin the pipeline starts the exchange with the retriever
     * @param processingEnd   the event is ready: the last attempt ended, or the pipeline gave up
     * @param attempts        at least one, in time order, all inside {@code [processingBegin, processingEnd]}
     */
    record Timeline(Instant processingBegin, Instant processingEnd, List<Attempt> attempts) {

        public Timeline {
            Objects.requireNonNull(processingBegin, "processingBegin");
            Objects.requireNonNull(processingEnd, "processingEnd");
            requireOrdered("processingBegin", processingBegin, "processingEnd", processingEnd);
            attempts = List.copyOf(Objects.requireNonNull(attempts, "attempts"));
            if (attempts.isEmpty()) {
                throw new IllegalArgumentException("a timeline has at least one attempt");
            }
            Instant previousEnd = processingBegin;
            for (Attempt attempt : attempts) {
                requireOrdered("the previous attempt's end", previousEnd, "attemptBegin", attempt.attemptBegin());
                previousEnd = attempt.attemptEnd();
            }
            requireOrdered("the last attemptEnd", previousEnd, "processingEnd", processingEnd);
        }

        /** One attempt, no throttle wait: from {@code begin} to {@code end}. */
        public static Timeline of(Instant begin, Instant end) {
            return new Timeline(begin, end, List.of(new Attempt(begin, begin, end)));
        }

        /** An instant event (nothing measured yet, or a step that calls nothing). */
        public static Timeline at(Instant at) {
            return of(at, at);
        }

        /** {@code attempts.size() − 1}; calculated. */
        @JsonIgnore
        public int retries() {
            return attempts.size() - 1;
        }
    }

    private static void requireOrdered(String earlierName, Instant earlier, String laterName, Instant later) {
        if (later.isBefore(earlier)) {
            throw new IllegalArgumentException(laterName + " " + later + " is before " + earlierName + " " + earlier);
        }
    }
}
