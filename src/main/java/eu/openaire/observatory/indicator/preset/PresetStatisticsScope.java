package eu.openaire.observatory.indicator.preset;

import eu.openaire.observatory.indicator.model.AggregationType;
import eu.openaire.observatory.indicator.preset.view.CountryScope;
import eu.openaire.observatory.indicator.preset.view.TimeScope;

import java.util.List;

/**
 * What a statistics request asks of a preset indicator: the cell ({@code countryScope} and the year
 * range), the aggregations across all countries, and whether to include the value over the whole
 * geographic scope. No countries: neither part depends on the selection. A null list of aggregations
 * means none.
 */
public record PresetStatisticsScope(
    CountryScope countryScope,
    Integer yearFrom,
    Integer yearTo,
    List<AggregationType> aggregations,
    boolean wholeScope
) {
    public PresetStatisticsScope {
        aggregations = aggregations == null ? List.of() : List.copyOf(aggregations);
    }

    /** Whether the cell covers a single year or a range. */
    public TimeScope timeScope() {
        return TimeScope.of(yearFrom, yearTo);
    }

    /** The years as a {@link PresetScope}, for the year checks shared with preset queries. */
    PresetScope years() {
        return PresetScope.of(List.of(), yearFrom, yearTo);
    }
}
