package eu.openaire.observatory.indicator.preset.statistics;

import eu.openaire.observatory.indicator.model.ScopeRollup;

/** How a statistics block was computed. */
public enum StatisticsMethod {

    /** AVG/MEDIAN/MIN/MAX over the per-country values, every country with a value counting once. */
    ACROSS_COUNTRIES(Weighting.UNWEIGHTED),

    /** One query over the provider's geographic scope, a member shared by several countries counted once. */
    DEDUPLICATED_SCOPE(Weighting.DEDUPLICATED),

    /** The sum of what every responding country reported. */
    RESPONDENT_SUM(Weighting.SUMMED),

    /** The share of responding countries answering yes. */
    RESPONDENT_SHARE(Weighting.RESPONDENT_DENOMINATOR),

    /** The share of yes answers among responding countries, weighted by their researcher counts. */
    RESEARCHER_WEIGHTED_SHARE(Weighting.RESEARCHER_WEIGHTED);

    /** How the members' values weigh in a block's value. */
    public enum Weighting {
        /** Every member counts once, whatever its size. */
        UNWEIGHTED,
        /** Pooled over the members, each underlying item counted once even when it belongs to several members. */
        DEDUPLICATED,
        /** Added up; the members don't overlap. */
        SUMMED,
        /** Divided by every responding member, those without a value counting as no. */
        RESPONDENT_DENOMINATOR,
        /** Each member weighted by its researcher count. */
        RESEARCHER_WEIGHTED
    }

    private final Weighting weighting;

    StatisticsMethod(Weighting weighting) {
        this.weighting = weighting;
    }

    public Weighting weighting() {
        return weighting;
    }

    /** The method a whole-scope value computed by {@code rollup} uses. */
    public static StatisticsMethod of(ScopeRollup rollup) {
        return switch (rollup) {
            case DEDUPLICATED_SCOPE -> DEDUPLICATED_SCOPE;
            case RESPONDENT_SUM -> RESPONDENT_SUM;
            case RESPONDENT_SHARE -> RESPONDENT_SHARE;
            case RESEARCHER_WEIGHTED_SHARE -> RESEARCHER_WEIGHTED_SHARE;
            case NONE -> throw new IllegalArgumentException("No whole-scope value for " + rollup);
        };
    }
}
