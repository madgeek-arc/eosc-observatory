package eu.openaire.observatory.indicator.model;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Storage-agnostic on purpose: whatever persistence is chosen later (registry/JSON resource type
 * or JPA) maps into this record; the record itself has no framework dependency.
 */
public record IndicatorDefinition(
    UUID id,
    String code, // stable external identifier, e.g. "publications.count"
    String label,
    String description,
    IndicatorValueType valueType,
    IndicatorSemanticType semanticType,
    UnitType unit,
    IndicatorFormat format,
    RenderHint renderHint,
    AggregationPolicy aggregationPolicy,
    RatioPolicy ratioPolicy, // nullable; meaningful only when semanticType == RATIO
    Set<IndicatorDimensionBinding> dimensionBindings, // this indicator's bindings to DimensionDefinitions, by code
    TimePolicy timePolicy,
    TemporalNature temporalNature,
    IndicatorExecutionBinding executionBinding,
    IndicatorAccessLevel accessLevel,
    IndicatorStatus status,
    int version
) {
    public IndicatorDefinition {
        dimensionBindings = Set.copyOf(dimensionBindings);
        if (temporalNature == null) {
            throw new IllegalArgumentException("IndicatorDefinition.temporalNature cannot be null (" + code + ")");
        }
    }

    /**
     * The whole-series summaries meaningful for this indicator, in declaration order: none unless
     * it is a numeric time series; SUM only for a {@link TemporalNature#FLOW}; the relative types
     * (RELATIVE_CHANGE, CAGR) not for percentages, whose change is read in percentage points.
     */
    public List<SeriesAggregationType> seriesAggregations() {
        boolean numeric = valueType == IndicatorValueType.INTEGER || valueType == IndicatorValueType.DECIMAL;
        if (!numeric || timePolicy == null || !timePolicy.supported()) {
            return List.of();
        }
        return Arrays.stream(SeriesAggregationType.values())
            .filter(type -> type != SeriesAggregationType.SUM || temporalNature == TemporalNature.FLOW)
            .filter(type -> format != IndicatorFormat.PERCENTAGE
                || (type != SeriesAggregationType.RELATIVE_CHANGE && type != SeriesAggregationType.CAGR))
            .toList();
    }

    /** This indicator's binding to {@code dimensionCode}, if it binds that dimension. */
    public Optional<IndicatorDimensionBinding> binding(String dimensionCode) {
        return dimensionBindings.stream().filter(b -> b.dimensionCode().equals(dimensionCode)).findFirst();
    }
}
