package eu.openaire.observatory.indicator.handler;

import eu.openaire.observatory.indicator.model.ResultShape;
import eu.openaire.observatory.indicator.plan.IndicatorExecutionPlan;
import eu.openaire.observatory.indicator.result.IndicatorDataPoint;
import eu.openaire.observatory.indicator.result.IndicatorExclusion;
import eu.openaire.observatory.indicator.result.IndicatorMetadata;
import eu.openaire.observatory.indicator.result.IndicatorResult;
import eu.openaire.observatory.indicator.result.QueryExecutionMetadata;

import java.time.Instant;
import java.util.List;

/**
 * Builds a handler's raw {@link IndicatorResult} for a plan, with metadata taken from the plan's
 * definition and the value type and unit of what its aggregation returns.
 */
public final class IndicatorResults {

    private IndicatorResults() {
    }

    public static IndicatorResult of(IndicatorExecutionPlan plan, List<String> dimensions, List<IndicatorDataPoint> data) {
        return of(plan, dimensions, data, List.of());
    }

    public static IndicatorResult of(IndicatorExecutionPlan plan, List<String> dimensions,
                                     List<IndicatorDataPoint> data, List<IndicatorExclusion> exclusions) {
        ResultShape shape = plan.definition().resultShape(plan.aggregation());
        IndicatorMetadata metadata = new IndicatorMetadata(
            plan.definition().code(), plan.definition().label(), shape.valueType(), shape.unit(), plan.aggregation()
        );
        return new IndicatorResult(metadata, dimensions, data, new QueryExecutionMetadata(Instant.now(), false),
            List.of(), exclusions);
    }
}
