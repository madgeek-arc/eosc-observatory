package eu.openaire.observatory.indicator.preset;

import eu.openaire.observatory.indicator.model.SeriesAggregationType;
import eu.openaire.observatory.indicator.preset.view.CountryScope;
import eu.openaire.observatory.indicator.preset.view.TimeScope;

import java.util.List;

/**
 * The use-time scope of a preset indicator's query: the selected countries, the year range and the
 * requested whole-series summary statistics. {@code countries} null or empty means every country; a
 * null list of aggregations means none.
 */
public record PresetScope(
    List<String> countries,
    Integer yearFrom,
    Integer yearTo,
    List<SeriesAggregationType> seriesAggregations
) {
    public PresetScope {
        countries = countries == null ? List.of() : List.copyOf(countries);
        seriesAggregations = seriesAggregations == null ? List.of() : List.copyOf(seriesAggregations);
    }

    /** Whether this scope selects every country or a subset. */
    public CountryScope countryScope() {
        return CountryScope.of(countries);
    }

    /** Whether this scope covers a single year or a range. */
    public TimeScope timeScope() {
        return TimeScope.of(yearFrom, yearTo);
    }

    /** A scope requesting no aggregations. */
    public static PresetScope of(List<String> countries, Integer yearFrom, Integer yearTo) {
        return new PresetScope(countries, yearFrom, yearTo, List.of());
    }

    public PresetScope withSeriesAggregations(List<SeriesAggregationType> seriesAggregations) {
        return new PresetScope(countries, yearFrom, yearTo, seriesAggregations);
    }
}
