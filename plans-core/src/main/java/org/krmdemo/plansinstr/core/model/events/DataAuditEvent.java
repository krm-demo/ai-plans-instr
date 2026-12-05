package org.krmdemo.plansinstr.core.model.events;

/**
 * The event of a data retriever: it fetches a value the saga needs (and keeps it, so the execution can be replayed).
 * When the fetch fails, the event carries the failure of the checkpoint the saga is in, and {@code error}.
 */
public sealed interface DataAuditEvent extends AuditEvent permits BalanceAuditEvent, PositionsAuditEvent {

    /** Why the fetch failed; {@code null} when it did not. */
    String error();
}
