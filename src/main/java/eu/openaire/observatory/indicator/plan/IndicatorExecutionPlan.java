package eu.openaire.observatory.indicator.plan;

import eu.openaire.observatory.indicator.model.SeriesAggregationType;
import eu.openaire.observatory.indicator.model.AggregationType;
import eu.openaire.observatory.indicator.model.IndicatorDefinition;
import eu.openaire.observatory.indicator.query.ComparisonMode;
import eu.openaire.observatory.indicator.result.IndicatorResult;

import java.util.ArrayList;
import java.util.List;

/**
 * The resolved/validated shape of an IndicatorQuery, checked against its IndicatorDefinition.
 * Handlers receive this, never the raw query.
 */
public record IndicatorExecutionPlan(
    IndicatorDefinition definition,
    AggregationType aggregation,
    List<ResolvedFilter> filters,
    List<ResolvedDimension> groupBy,
    ResolvedTimeRange timeRange, // nullable
    ComparisonMode comparisonMode, // nullable; only meaningful alongside timeRange
    QuerySecurityScope securityScope, // trusted, server-derived; never from the client request
    int limit,
    List<SeriesAggregationType> seriesAggregations
) {
    /** The codes of the dimensions the result is grouped by, in request order. */
    public List<String> groupByCodes() {
        return groupBy.stream().map(ResolvedDimension::dimensionCode).toList();
    }

    /** The filter on {@code dimensionCode}, which validation has already guaranteed is present. */
    public ResolvedFilter requiredFilter(String dimensionCode) {
        return filters.stream()
            .filter(filter -> filter.dimensionCode().equals(dimensionCode))
            .findFirst()
            .orElseThrow(() -> new IllegalStateException(
                "Expected a required '" + dimensionCode + "' filter to already have been validated"));
    }

    /** The first value of the required filter on {@code dimensionCode}. */
    public String requiredFilterValue(String dimensionCode) {
        return String.valueOf(requiredFilter(dimensionCode).values().get(0));
    }

    /** Every value of every filter on {@code dimensionCode}; empty if there is none. */
    public List<String> filterValues(String dimensionCode) {
        return filters.stream()
            .filter(filter -> filter.dimensionCode().equals(dimensionCode))
            .flatMap(filter -> filter.values().stream())
            .map(String::valueOf)
            .toList();
    }

    /** {@code groupByCodes}, followed by {@link IndicatorResult#PERIOD_DIMENSION} when the plan requests a time series. */
    public List<String> resultDimensions(List<String> groupByCodes) {
        List<String> dimensions = new ArrayList<>(groupByCodes);
        if (timeRange != null) {
            dimensions.add(IndicatorResult.PERIOD_DIMENSION);
        }
        return dimensions;
    }
}
