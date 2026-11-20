package eu.openaire.observatory.indicator.model;

/**
 * Query-time aggregation of already-computed indicator values only (e.g. summing per-country
 * publication counts into a total). How a handler derives its base measure — including any
 * COUNT/COUNT_DISTINCT it performs internally — is a handler concern, not a user-selectable
 * aggregation, and so has no member here.
 *
 * <p>Single-series aggregations only. Ratio is not a member here: it is triggered by
 * {@link IndicatorSemanticType#RATIO} and handled entirely by that indicator's own execution
 * binding — see {@link RatioPolicy}.
 *
 * <p>{@link #SHARE_TRUE} and {@link #COUNT_TRUE} collapse boolean values (one per member of the
 * policy's {@link AggregationPolicy#collapsedDimension()}) rather than numbers; the numeric members
 * collapse numbers.
 */
public enum AggregationType {
    SUM,
    AVG,
    MEDIAN,
    MIN,
    MAX,
    FIRST,
    LAST,
    /** Percentage of the collapsed members whose value is true; a member with no value counts as not true. */
    SHARE_TRUE,
    /** Number of the collapsed members whose value is true. */
    COUNT_TRUE,
    NONE
}
