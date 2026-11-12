package eu.openaire.observatory.indicator.result;

import eu.openaire.observatory.indicator.model.AggregationType;
import eu.openaire.observatory.indicator.model.IndicatorValueType;
import eu.openaire.observatory.indicator.model.UnitType;

/**
 * Describes the indicator a result belongs to. {@code aggregation} is the per-period aggregation the
 * query ran with — the request's, or the definition's default when the request set none — i.e. how
 * the values of several members were combined within one period. It is distinct from the
 * whole-series aggregations in {@link IndicatorResult#summary()}.
 */
public record IndicatorMetadata(
    String indicatorCode,
    String label,
    IndicatorValueType valueType,
    UnitType unit,
    AggregationType aggregation
) {
}
