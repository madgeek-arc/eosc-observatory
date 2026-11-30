package eu.openaire.observatory.indicator.model;

import io.swagger.v3.oas.annotations.media.Schema;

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
 * <p>{@link #SHARE_TRUE}, {@link #WEIGHTED_SHARE_TRUE} and {@link #COUNT_TRUE} collapse boolean
 * values (one per member of the policy's {@link AggregationPolicy#collapsedDimension()}) rather
 * than numbers; the numeric members collapse numbers.
 */
@Schema(description = "How values are aggregated. As an indicator query's aggregation: SUM, AVG, MEDIAN, MIN, MAX, "
    + "FIRST and LAST collapse numbers; SHARE_TRUE, WEIGHTED_SHARE_TRUE and COUNT_TRUE collapse yes/no values; NONE "
    + "returns the values as they are. As a preset indicator's all-countries aggregation: AVG, MEDIAN, MIN and MAX "
    + "are statistics over the per-country values, one per period; OVERALL is the value of the whole country scope "
    + "per period, computed in one query in which a result linked to several countries counts once, so it is not "
    + "the sum of the country values. OVERALL is never an indicator query's aggregation.")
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
    /**
     * Percentage of the collapsed members' weight held by members whose value is true. The indicator
     * defines each member's weight; a member with no value counts as not true, and a member without a
     * weight is left out of both sides.
     */
    WEIGHTED_SHARE_TRUE,
    /** Number of the collapsed members whose value is true. */
    COUNT_TRUE,
    /**
     * All-countries aggregation of a preset indicator only, never an indicator's own aggregation: the value
     * of the whole country scope per period, computed in one query in which a result linked to several
     * countries counts once, so it is not the sum of the country values.
     */
    OVERALL,
    NONE;

    /** Whether this aggregation collapses boolean values rather than numbers. */
    public boolean collapsesBooleans() {
        return this == SHARE_TRUE || this == WEIGHTED_SHARE_TRUE || this == COUNT_TRUE;
    }
}
