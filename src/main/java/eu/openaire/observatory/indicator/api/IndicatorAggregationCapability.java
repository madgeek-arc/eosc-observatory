package eu.openaire.observatory.indicator.api;

import eu.openaire.observatory.indicator.model.AggregationType;
import eu.openaire.observatory.indicator.model.IndicatorDefinition;
import eu.openaire.observatory.indicator.model.SeriesAggregationType;

import java.util.List;

/** What a query aggregated by {@code aggregation} returns: its value format and the series aggregations it allows. */
public record IndicatorAggregationCapability(
    AggregationType aggregation,
    String format,
    List<SeriesAggregationType> allowedSeriesAggregations
) {
    public static IndicatorAggregationCapability from(IndicatorDefinition definition, AggregationType aggregation) {
        return new IndicatorAggregationCapability(
            aggregation,
            definition.resultShape(aggregation).format().wireValue(),
            definition.seriesAggregations(aggregation));
    }
}
