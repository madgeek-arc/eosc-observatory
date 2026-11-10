package eu.openaire.observatory.indicator.handler;

import eu.openaire.observatory.indicator.result.IndicatorResult;
import eu.openaire.observatory.indicator.validation.IndicatorExecutionPlan;

import java.util.Set;

/**
 * One handler typically serves many indicators (e.g. one external service client for ~10
 * indicators) — routing is by handlerKey, not by indicator code. Which indicator within this
 * handler's source is being queried comes from {@code plan.definition().executionBinding()
 * .providerIndicatorKey()}. Implementations are expected to apply {@code plan.securityScope()} in
 * addition to {@code plan.filters()}.
 */
public interface IndicatorQueryHandler {

    String handlerKey();

    /** Every {@code providerIndicatorKey} this handler can execute. */
    Set<String> supportedIndicatorKeys();

    IndicatorResult execute(IndicatorExecutionPlan plan);
}
