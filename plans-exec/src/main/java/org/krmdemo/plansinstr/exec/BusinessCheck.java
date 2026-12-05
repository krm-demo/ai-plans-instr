package org.krmdemo.plansinstr.exec;

import org.krmdemo.plansinstr.core.model.PlanExecution;
import reactor.core.publisher.Mono;

/**
 * The business validation behind a check retriever, typically one call to a REST API. It completes when the check
 * passes and signals an error when it does not (a rejection, an HTTP error or a timeout).
 */
@FunctionalInterface
public interface BusinessCheck {

    Mono<Void> validate(PlanExecution input);

    /** A check that always passes (for a demo, or a check that is not wired yet). */
    static BusinessCheck passing() {
        return input -> Mono.empty();
    }
}
