package eu.openaire.observatory.indicator.model;

import java.util.Set;

/**
 * The aggregations an indicator allows and the one used when a query names none.
 *
 * <p>{@code collapsedDimension} is optional. When set, the indicator holds one value per member of
 * that dimension and an aggregation collapses those members: a query grouped by it gets the
 * members' own values ({@link AggregationType#NONE}), any other query gets them aggregated, by
 * {@code defaultAggregation} unless it names another.
 */
public record AggregationPolicy(
    AggregationType defaultAggregation,
    Set<AggregationType> allowedAggregations,
    NullHandling nullHandling,
    String collapsedDimension
) {
    public AggregationPolicy {
        allowedAggregations = Set.copyOf(allowedAggregations);
    }

    /** A policy with no collapsed dimension. */
    public AggregationPolicy(AggregationType defaultAggregation, Set<AggregationType> allowedAggregations,
                             NullHandling nullHandling) {
        this(defaultAggregation, allowedAggregations, nullHandling, null);
    }
}
