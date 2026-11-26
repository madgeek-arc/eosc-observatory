package eu.openaire.observatory.indicator.preset;

import eu.openaire.observatory.indicator.model.SeriesAggregationType;

import java.util.List;

/**
 * The use-time scope of a preset indicator: the selected countries, the year range and the requested
 * whole-series summary statistics. {@code countries} null or empty means every country;
 * {@code seriesAggregations} null means none.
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

    /** A scope requesting no series aggregations. */
    public static PresetScope of(List<String> countries, Integer yearFrom, Integer yearTo) {
        return new PresetScope(countries, yearFrom, yearTo, List.of());
    }

    public PresetScope withSeriesAggregations(List<SeriesAggregationType> seriesAggregations) {
        return new PresetScope(countries, yearFrom, yearTo, seriesAggregations);
    }
}
