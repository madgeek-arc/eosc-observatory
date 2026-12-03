package eu.openaire.observatory.indicator.model;

/**
 * How an indicator's value over a whole set of countries is obtained: by running the query once over
 * the set, without a country filter or a country grouping, with {@link #aggregation()}. A sum or an
 * average of the per-country values is never used for it: when countries overlap (a result linked to
 * several countries) the per-country values count shared members once per country.
 */
public enum ScopeRollup {

    /** One query over the provider's geographic scope, counting a member shared by several countries once. */
    DEDUPLICATED_SCOPE(null),

    /** The sum of the values every responding country reported. */
    RESPONDENT_SUM(AggregationType.SUM),

    /** The share of responding countries whose value is true; a respondent without a value counts as false. */
    RESPONDENT_SHARE(AggregationType.SHARE_TRUE),

    /** The share of true values among responding countries, each weighted by its researcher count. */
    RESEARCHER_WEIGHTED_SHARE(AggregationType.WEIGHTED_SHARE_TRUE),

    /** No value over the whole set: the indicator only has per-country values. */
    NONE(null);

    private final AggregationType aggregation;

    ScopeRollup(AggregationType aggregation) {
        this.aggregation = aggregation;
    }

    /** The aggregation the whole-scope query runs; {@code null} for the indicator's default. */
    public AggregationType aggregation() {
        return aggregation;
    }

    /** Whether a whole-scope value exists. */
    public boolean available() {
        return this != NONE;
    }
}
