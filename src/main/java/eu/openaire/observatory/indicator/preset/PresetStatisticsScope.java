package eu.openaire.observatory.indicator.preset;

import eu.openaire.observatory.indicator.model.AggregationType;
import eu.openaire.observatory.indicator.preset.statistics.StatisticsBasis;
import eu.openaire.observatory.indicator.preset.view.PresetView;
import eu.openaire.observatory.indicator.preset.view.TimeScope;

import java.util.List;

/**
 * What a statistics request asks of a preset indicator: the year range, the aggregations across all
 * countries, whether to include the value over the whole geographic scope, and the basis of the values.
 * No countries: neither part depends on the selection. A null list of aggregations means none; a null
 * basis means each cell's default ({@link #basisFor}).
 */
public record PresetStatisticsScope(
    Integer yearFrom,
    Integer yearTo,
    List<AggregationType> aggregations,
    boolean wholeScope,
    StatisticsBasis basis
) {
    public PresetStatisticsScope {
        aggregations = aggregations == null ? List.of() : List.copyOf(aggregations);
    }

    /** A scope with each cell's default basis. */
    public PresetStatisticsScope(Integer yearFrom, Integer yearTo, List<AggregationType> aggregations, boolean wholeScope) {
        this(yearFrom, yearTo, aggregations, wholeScope, null);
    }

    /**
     * The basis of {@code cell}'s statistics: SHARE when the cell offers shares, unless VALUE is asked
     * for and the cell's values aren't shares already; VALUE otherwise.
     *
     * @throws InvalidPresetScopeException SHARE asked of a cell that offers no shares
     */
    public StatisticsBasis basisFor(PresetView cell, String presetId) {
        if (!cell.offersShares()) {
            if (basis == StatisticsBasis.SHARE) {
                throw new InvalidPresetScopeException("basis=SHARE: " + presetId + " has no shares for "
                    + cell.countryScope() + "/" + cell.timeScope());
            }
            return StatisticsBasis.VALUE;
        }
        return basis == StatisticsBasis.VALUE && !cell.statisticsAlreadyShare() ? StatisticsBasis.VALUE : StatisticsBasis.SHARE;
    }

    /** Whether the request covers a single year or a range. */
    public TimeScope timeScope() {
        return TimeScope.of(yearFrom, yearTo);
    }

    /** The years as a {@link PresetScope}, for the year checks shared with preset queries. */
    PresetScope years() {
        return PresetScope.of(List.of(), yearFrom, yearTo);
    }
}
