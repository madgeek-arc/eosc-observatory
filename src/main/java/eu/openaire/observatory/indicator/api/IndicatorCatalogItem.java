package eu.openaire.observatory.indicator.api;

import eu.openaire.observatory.indicator.model.AggregationType;
import eu.openaire.observatory.indicator.model.IndicatorDefinition;
import eu.openaire.observatory.indicator.model.ScopeRollup;
import eu.openaire.observatory.indicator.model.SeriesAggregationType;
import eu.openaire.observatory.indicator.validation.DimensionDefinitionLookup;

import java.util.Arrays;
import java.util.List;

/**
 * UI-facing catalog projection — deliberately excludes executionBinding and internal policy
 * objects. Exposes every dimension the indicator can be filtered/grouped by (not just country) so
 * a dynamic builder can discover and render filter controls generically, per indicator. {@code
 * format} and {@code renderHint} are two orthogonal rendering axes: format is how to format the
 * value (percentage/number/currency/category/yes-no), renderHint is whether it's a scalar or a
 * per-entity map — kept separate rather than folded into one field, unlike the format string this
 * replaced.
 *
 * <p>{@code format} and {@code allowedSeriesAggregations} describe a query run with the default
 * aggregation; {@code aggregations} lists the same for every allowed aggregation, since an indicator
 * whose aggregation collapses a dimension returns a different shape when grouped by it.
 */
public record IndicatorCatalogItem(
    String id,
    String label,
    String format, // "percentage" | "number" | "currency" | "category" | "yes-no"
    String renderHint, // "SCALAR" | "ENTITY_MAP"
    List<IndicatorDimensionCapability> dimensions,
    boolean supportsTimeRange,
    List<SeriesAggregationType> allowedSeriesAggregations, // seriesAggregations a time-series query may request
    AggregationType defaultAggregation,
    List<IndicatorAggregationCapability> aggregations,
    ScopeRollup scopeRollup // how the value over a whole set of countries is obtained; NONE when there is none
) {
    public static IndicatorCatalogItem from(IndicatorDefinition definition, DimensionDefinitionLookup dimensionLookup) {
        List<IndicatorDimensionCapability> dimensions = definition.dimensionBindings().stream()
            .map(binding -> IndicatorDimensionCapability.from(binding, dimensionLookup.getRequired(binding.dimensionCode())))
            .toList();
        AggregationType defaultAggregation = definition.aggregationPolicy().defaultAggregation();
        List<IndicatorAggregationCapability> aggregations = Arrays.stream(AggregationType.values())
            .filter(definition.aggregationPolicy().allowedAggregations()::contains)
            .map(aggregation -> IndicatorAggregationCapability.from(definition, aggregation))
            .toList();
        return new IndicatorCatalogItem(
            definition.code(), definition.label(), definition.resultShape(defaultAggregation).format().wireValue(), definition.renderHint().name(),
            dimensions, definition.timePolicy().supported(), definition.seriesAggregations(),
            defaultAggregation, aggregations, definition.scopeRollup()
        );
    }
}
