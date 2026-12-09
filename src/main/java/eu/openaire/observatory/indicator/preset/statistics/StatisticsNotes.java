package eu.openaire.observatory.indicator.preset.statistics;

import eu.openaire.observatory.indicator.model.AggregationType;
import eu.openaire.observatory.indicator.model.ScopeRollup;
import eu.openaire.observatory.indicator.result.CoveredScope;

import java.util.Collection;
import java.util.List;

/** Builds the {@link StatisticsNote} of each statistics block from how it was computed. */
public final class StatisticsNotes {

    /** Stands in when a handler reports no covered scope. */
    private static final CoveredScope UNREPORTED_SCOPE = new CoveredScope("the whole geographic scope", null);

    private StatisticsNotes() {
    }

    /**
     * The note of the aggregations across countries computed over {@code covered}, each country's values
     * first summed over {@code folded}, then, for SHARE with a {@code shareOf}, turned into the country's
     * shares over it; {@code wholeScopeExists} when the cell also has a whole-scope value.
     */
    public static StatisticsNote acrossCountries(CoveredScope covered, Collection<String> folded,
                                                 Collection<AggregationType> aggregations, boolean wholeScopeExists,
                                                 StatisticsBasis basis, String shareOf) {
        CoveredScope scope = covered != null ? covered : UNREPORTED_SCOPE;
        List<String> foldedDimensions = folded.stream().sorted().toList();
        StringBuilder text = new StringBuilder("Statistics over the per-country values across ")
            .append(scope.description())
            .append("; only countries with a value count, each once, whatever its size. They describe the countries,"
                + " not the countries taken together")
            .append(wholeScopeExists ? ": the value over the whole scope does." : ".");
        if (!foldedDimensions.isEmpty()) {
            text.append(" Each country's values are first added up over ")
                .append(String.join(", ", foldedDimensions))
                .append(", so there is no breakdown by it.");
        }
        if (basis == StatisticsBasis.SHARE && shareOf != null) {
            text.append(" Each country's value is its share, in %, of its own total over ").append(shareOf)
                .append("; a country without a value for every ").append(shareOf)
                .append(" present in that period is left out.");
            if (aggregations.stream().anyMatch(aggregation -> aggregation != AggregationType.AVG)) {
                text.append(" Only the AVG shares add up to 100 %; each MEDIAN, MIN and MAX is that of one ")
                    .append(shareOf).append(" on its own.");
            }
        }
        StatisticsNote.MedianMethod median = null;
        if (aggregations.contains(AggregationType.MEDIAN)) {
            median = StatisticsNote.MedianMethod.MEAN_OF_TWO_MIDDLE_VALUES;
            text.append(" MEDIAN is the middle value, or the mean of the two middle values for an even number of countries.");
        }
        StatisticsMethod method = StatisticsMethod.ACROSS_COUNTRIES;
        return new StatisticsNote(method, method.weighting(), scope, median, foldedDimensions, basis,
            basis == StatisticsBasis.SHARE ? shareOf : null, text.toString());
    }

    /**
     * The note of the whole-scope value computed by {@code rollup} over {@code covered}, for SHARE with a
     * {@code shareOf} divided by its total over it.
     */
    public static StatisticsNote wholeScope(ScopeRollup rollup, CoveredScope covered, StatisticsBasis basis,
                                            String shareOf) {
        CoveredScope scope = covered != null ? covered : UNREPORTED_SCOPE;
        StatisticsMethod method = StatisticsMethod.of(rollup);
        String text = switch (method) {
            case DEDUPLICATED_SCOPE -> "One value over " + scope.description() + " taken together, from a single query:"
                + " a result linked to several countries counts once, so the countries' own values add up to more.";
            case RESPONDENT_SUM -> "The sum of the values reported by " + scope.description() + ".";
            case RESPONDENT_SHARE -> "The share of " + scope.description() + " answering yes; a country that answered"
                + " the survey without a value here counts as no.";
            case RESEARCHER_WEIGHTED_SHARE -> "The share of researchers in " + scope.description()
                + " whose country answers yes: each country weighs by its number of researchers.";
            case ACROSS_COUNTRIES -> throw new IllegalArgumentException("Not a whole-scope method: " + method);
        };
        boolean derivedShares = basis == StatisticsBasis.SHARE && shareOf != null;
        if (derivedShares) {
            text += " Each value is its share, in %, of the total over " + shareOf + " with the same other dimensions.";
        }
        return new StatisticsNote(method, method.weighting(), scope, null, List.of(), basis,
            derivedShares ? shareOf : null, text);
    }
}
