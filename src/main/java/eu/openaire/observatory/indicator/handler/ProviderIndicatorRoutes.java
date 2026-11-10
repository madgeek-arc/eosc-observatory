package eu.openaire.observatory.indicator.handler;

import eu.openaire.observatory.indicator.result.IndicatorResult;
import eu.openaire.observatory.indicator.validation.IndicatorExecutionPlan;

import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/**
 * A handler's dispatch table from {@code providerIndicatorKey} to the query that computes it. The
 * table is the single source of both dispatch and {@link IndicatorQueryHandler#supportedIndicatorKeys()},
 * so the two cannot disagree.
 */
public final class ProviderIndicatorRoutes {

    private final String handlerKey;
    private final Map<String, Function<IndicatorExecutionPlan, IndicatorResult>> queries;

    public ProviderIndicatorRoutes(String handlerKey, Map<String, Function<IndicatorExecutionPlan, IndicatorResult>> queries) {
        this.handlerKey = handlerKey;
        this.queries = Map.copyOf(queries);
    }

    public Set<String> keys() {
        return queries.keySet();
    }

    public IndicatorResult execute(IndicatorExecutionPlan plan) {
        String providerIndicatorKey = plan.definition().executionBinding().providerIndicatorKey();
        Function<IndicatorExecutionPlan, IndicatorResult> query = queries.get(providerIndicatorKey);
        if (query == null) {
            throw new IllegalStateException(
                "Handler '" + handlerKey + "' has no logic for providerIndicatorKey: " + providerIndicatorKey);
        }
        return query.apply(plan);
    }
}
