package org.krmdemo.plansinstr.core.model.events;

import org.krmdemo.plansinstr.core.model.PlanExecution;

/**
 * The event of a check retriever: a business validation that fetches nothing. It passes (the saga moves on), or it
 * fails or times out, and the saga grounds out in the check's failure status (⏚ on the state chart).
 */
public sealed interface CheckAuditEvent extends AuditEvent
        permits CheckOneAuditEvent, CheckLowAuditEvent, CheckHighAuditEvent {

    /** Why the check failed; {@code null} when it passed. */
    String error();

    /** A check derives nothing. */
    @Override
    default PlanExecution derive(PlanExecution input) {
        return input;
    }
}
