package eu.openaire.observatory.indicator.preset;

import eu.openaire.observatory.indicator.model.AggregationType;
import eu.openaire.observatory.indicator.model.SeriesAggregationType;

import java.util.List;

/**
 * The use-time scope of a preset indicator: the selected countries, the year range, the requested
 * whole-series summary statistics, and the requested aggregations across all countries.
 * {@code countries} null or empty means every country; a null list of aggregations means none.
 */
public record PresetScope(
    List<String> countries,
    Integer yearFrom,
    Integer yearTo,
    List<SeriesAggregationType> seriesAggregations,
    List<AggregationType> allCountriesAggregations
) {
    public PresetScope {
        countries = countries == null ? List.of() : List.copyOf(countries);
        seriesAggregations = seriesAggregations == null ? List.of() : List.copyOf(seriesAggregations);
        allCountriesAggregations = allCountriesAggregations == null ? List.of() : List.copyOf(allCountriesAggregations);
    }

    /** A scope requesting no aggregations across all countries. */
    public PresetScope(List<String> countries, Integer yearFrom, Integer yearTo,
                       List<SeriesAggregationType> seriesAggregations) {
        this(countries, yearFrom, yearTo, seriesAggregations, List.of());
    }

    /** A scope requesting no aggregations. */
    public static PresetScope of(List<String> countries, Integer yearFrom, Integer yearTo) {
        return new PresetScope(countries, yearFrom, yearTo, List.of(), List.of());
    }

    public PresetScope withSeriesAggregations(List<SeriesAggregationType> seriesAggregations) {
        return new PresetScope(countries, yearFrom, yearTo, seriesAggregations, allCountriesAggregations);
    }

    public PresetScope withAllCountriesAggregations(List<AggregationType> allCountriesAggregations) {
        return new PresetScope(countries, yearFrom, yearTo, seriesAggregations, allCountriesAggregations);
    }
}
