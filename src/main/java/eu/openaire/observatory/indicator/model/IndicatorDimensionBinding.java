package eu.openaire.observatory.indicator.model;

import java.util.List;
import java.util.Set;

/**
 * Indicator-specific binding to a shared {@link DimensionDefinition}: which usages (filter/group/
 * sort/time) this indicator allows, and which operators this indicator's execution source actually
 * supports for it — may be narrower than the dimension's own supportedOperators.
 *
 * <p>{@code groupByRequiredForMultipleValues}: a filter on this dimension with several values only
 * makes sense when the dimension is also grouped by, since the execution source returns one point
 * per member rather than combining them.
 *
 * <p>{@code allowedMembers}: when not empty, the only members a filter on this dimension may name for
 * this indicator, a subset of the dimension's own members.
 *
 * <p>{@code exclusiveWith}: dimensions a query may not use (as a filter or a groupBy) together with
 * this one.
 *
 * <p>{@code groupExclusiveWith}: dimensions a query may not group by together with this one. Filtering
 * by either is unaffected.
 */
public record IndicatorDimensionBinding(
    String dimensionCode,
    Set<DimensionUsage> usages,
    Set<FilterOperator> allowedOperators,
    boolean requiredFilter,
    boolean groupByRequiredForMultipleValues,
    List<String> allowedMembers,
    Set<String> exclusiveWith,
    Set<String> groupExclusiveWith
) {
    public IndicatorDimensionBinding(
            String dimensionCode, Set<DimensionUsage> usages, Set<FilterOperator> allowedOperators, boolean requiredFilter) {
        this(dimensionCode, usages, allowedOperators, requiredFilter, false);
    }

    public IndicatorDimensionBinding(
            String dimensionCode, Set<DimensionUsage> usages, Set<FilterOperator> allowedOperators, boolean requiredFilter,
            boolean groupByRequiredForMultipleValues) {
        this(dimensionCode, usages, allowedOperators, requiredFilter, groupByRequiredForMultipleValues, List.of(), Set.of(), Set.of());
    }

    public IndicatorDimensionBinding {
        usages = Set.copyOf(usages);
        allowedOperators = Set.copyOf(allowedOperators);
        allowedMembers = List.copyOf(allowedMembers);
        exclusiveWith = Set.copyOf(exclusiveWith);
        groupExclusiveWith = Set.copyOf(groupExclusiveWith);
    }

    /** Whether a filter on this dimension may name {@code memberCode} for this indicator. */
    public boolean permits(String memberCode) {
        return allowedMembers.isEmpty() || allowedMembers.contains(memberCode);
    }

    public IndicatorDimensionBinding withAllowedMembers(List<String> members) {
        return new IndicatorDimensionBinding(dimensionCode, usages, allowedOperators, requiredFilter,
            groupByRequiredForMultipleValues, members, exclusiveWith, groupExclusiveWith);
    }

    public IndicatorDimensionBinding withExclusiveWith(String... dimensionCodes) {
        return new IndicatorDimensionBinding(dimensionCode, usages, allowedOperators, requiredFilter,
            groupByRequiredForMultipleValues, allowedMembers, Set.of(dimensionCodes), groupExclusiveWith);
    }

    public IndicatorDimensionBinding withGroupExclusiveWith(String... dimensionCodes) {
        return new IndicatorDimensionBinding(dimensionCode, usages, allowedOperators, requiredFilter,
            groupByRequiredForMultipleValues, allowedMembers, exclusiveWith, Set.of(dimensionCodes));
    }
}
