package eu.openaire.observatory.indicator.model;

import java.util.ArrayList;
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
    int version,
    ScopeRollup scopeRollup // how the value over a whole set of countries is obtained
) {
    public IndicatorDefinition {
        dimensionBindings = Set.copyOf(dimensionBindings);
        if (temporalNature == null) {
            throw new IllegalArgumentException("IndicatorDefinition.temporalNature cannot be null (" + code + ")");
        }
        scopeRollup = scopeRollup == null ? ScopeRollup.NONE : scopeRollup;
    }

    /** A definition with no value over a whole set of countries ({@link ScopeRollup#NONE}). */
    public IndicatorDefinition(
            UUID id, String code, String label, String description, IndicatorValueType valueType,
            IndicatorSemanticType semanticType, UnitType unit, IndicatorFormat format, RenderHint renderHint,
            AggregationPolicy aggregationPolicy, RatioPolicy ratioPolicy, Set<IndicatorDimensionBinding> dimensionBindings,
            TimePolicy timePolicy, TemporalNature temporalNature, IndicatorExecutionBinding executionBinding,
            IndicatorAccessLevel accessLevel, IndicatorStatus status, int version) {
        this(id, code, label, description, valueType, semanticType, unit, format, renderHint, aggregationPolicy,
            ratioPolicy, dimensionBindings, timePolicy, temporalNature, executionBinding, accessLevel, status, version,
            ScopeRollup.NONE);
    }

    /** The aggregation a query over the whole scope runs: {@link ScopeRollup#aggregation()}, or the default for no grouping. */
    public AggregationType scopeAggregation(List<String> groupBy) {
        return scopeRollup.aggregation() != null ? scopeRollup.aggregation() : defaultAggregation(groupBy);
    }

    /**
     * The aggregation a query grouped by {@code groupBy} gets when it names none: {@link
     * AggregationType#NONE} when grouped by the policy's collapsed dimension (each member keeps its
     * own value), otherwise the policy's default.
     */
    public AggregationType defaultAggregation(List<String> groupBy) {
        String collapsed = aggregationPolicy.collapsedDimension();
        return collapsed != null && groupBy.contains(collapsed)
            ? AggregationType.NONE
            : aggregationPolicy.defaultAggregation();
    }

    /**
     * Value type, unit and format of what a query aggregated by {@code aggregation} returns: a share
     * or count of true values for {@link AggregationType#SHARE_TRUE}/{@link AggregationType#WEIGHTED_SHARE_TRUE}/
     * {@link AggregationType#COUNT_TRUE},
     * this indicator's own otherwise (including a {@code null} aggregation).
     */
    public ResultShape resultShape(AggregationType aggregation) {
        if (aggregation == null) {
            return new ResultShape(valueType, unit, format);
        }
        return switch (aggregation) {
            case SHARE_TRUE, WEIGHTED_SHARE_TRUE -> new ResultShape(IndicatorValueType.DECIMAL, UnitType.PERCENT, IndicatorFormat.PERCENTAGE);
            case COUNT_TRUE -> new ResultShape(IndicatorValueType.INTEGER, UnitType.COUNT, IndicatorFormat.NUMBER);
            default -> new ResultShape(valueType, unit, format);
        };
    }

    /** {@link #seriesAggregations(AggregationType)} for the policy's default aggregation. */
    public List<SeriesAggregationType> seriesAggregations() {
        return seriesAggregations(aggregationPolicy.defaultAggregation());
    }

    /**
     * The whole-series summaries meaningful for this indicator aggregated by {@code aggregation}, in
     * declaration order: none unless the result is a numeric time series; SUM only for a
     * {@link TemporalNature#FLOW}; the relative types (RELATIVE_CHANGE, CAGR) not for percentages,
     * whose change is read in percentage points.
     */
    public List<SeriesAggregationType> seriesAggregations(AggregationType aggregation) {
        ResultShape shape = resultShape(aggregation);
        if (!shape.numeric() || timePolicy == null || !timePolicy.supported()) {
            return List.of();
        }
        return Arrays.stream(SeriesAggregationType.values())
            .filter(type -> type != SeriesAggregationType.SUM || temporalNature == TemporalNature.FLOW)
            .filter(type -> shape.format() != IndicatorFormat.PERCENTAGE
                || (type != SeriesAggregationType.RELATIVE_CHANGE && type != SeriesAggregationType.CAGR))
            .toList();
    }

    /** The aggregations across countries offered by {@link #allCountriesAggregations(List)}. */
    public static final List<AggregationType> ALL_COUNTRIES_AGGREGATIONS = List.of(
        AggregationType.AVG, AggregationType.MEDIAN, AggregationType.MIN, AggregationType.MAX);

    /**
     * The aggregations that can collapse the per-country values of a query grouped by {@code groupBy}
     * into one value per period and remaining group: {@link #ALL_COUNTRIES_AGGREGATIONS} when this
     * indicator can be grouped by country together with every other dimension of {@code groupBy}, and
     * a query grouped that way returns numbers; none otherwise.
     */
    public List<AggregationType> allCountriesAggregations(List<String> groupBy) {
        String country = IndicatorCodes.COUNTRY_DIMENSION;
        Optional<IndicatorDimensionBinding> countryBinding = binding(country);
        if (countryBinding.isEmpty() || !countryBinding.get().usages().contains(DimensionUsage.GROUP)) {
            return List.of();
        }
        List<String> others = groupBy.stream().filter(code -> !code.equals(country)).toList();
        for (String other : others) {
            if (excludes(countryBinding.get(), other)
                    || binding(other).map(binding -> excludes(binding, country)).orElse(false)) {
                return List.of();
            }
        }
        List<String> byCountry = new ArrayList<>(others);
        byCountry.add(country);
        return resultShape(defaultAggregation(byCountry)).numeric() ? ALL_COUNTRIES_AGGREGATIONS : List.of();
    }

    private static boolean excludes(IndicatorDimensionBinding binding, String dimensionCode) {
        return binding.exclusiveWith().contains(dimensionCode) || binding.groupExclusiveWith().contains(dimensionCode);
    }

    /** Whether this indicator binds {@code dimensionCode} for {@code usage}. */
    public boolean binds(String dimensionCode, DimensionUsage usage) {
        return binding(dimensionCode).map(binding -> binding.usages().contains(usage)).orElse(false);
    }

    /** This indicator's binding to {@code dimensionCode}, if it binds that dimension. */
    public Optional<IndicatorDimensionBinding> binding(String dimensionCode) {
        return dimensionBindings.stream().filter(b -> b.dimensionCode().equals(dimensionCode)).findFirst();
    }
}
