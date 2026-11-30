package eu.openaire.observatory.indicator.preset;

import eu.openaire.observatory.indicator.model.AggregationType;
import eu.openaire.observatory.indicator.model.SeriesAggregationType;

import java.util.List;

/**
 * The rules a preset indicator's use-time {@link PresetScope} must satisfy. Shared by
 * {@code POST /indicators/presets/{id}/query} and the {@code PUT /dashboard} save path so both
 * accept and reject the same inputs.
 */
public final class PresetScopeValidation {

    private PresetScopeValidation() {
    }

    /**
     * Checks the requested aggregations against the preset indicator's lists, whatever view the scope
     * selects. A listed aggregation the matched view can't compute is not an error: it is skipped (see
     * {@link IndicatorPreset#computable}).
     *
     * @throws SeriesAggregationNotAllowedException       a requested series aggregation is not in
     *                                                    {@link IndicatorPreset#allowedSeriesAggregations()}
     * @throws AllCountriesAggregationNotAllowedException a requested all-countries aggregation is not in
     *                                                    {@link IndicatorPreset#allowedAllCountriesAggregations()}
     */
    public static void validateAggregations(IndicatorPreset preset, PresetScope scope) {
        List<SeriesAggregationType> series = preset.allowedSeriesAggregations();
        for (SeriesAggregationType aggregation : scope.seriesAggregations()) {
            if (!series.contains(aggregation)) {
                throw new SeriesAggregationNotAllowedException(preset.id(), aggregation, series);
            }
        }
        List<AggregationType> allCountries = preset.allowedAllCountriesAggregations();
        for (AggregationType aggregation : scope.allCountriesAggregations()) {
            if (!allCountries.contains(aggregation)) {
                throw new AllCountriesAggregationNotAllowedException(preset.id(), aggregation, allCountries);
            }
        }
    }

    /**
     * @param trendCapable whether the preset's backing indicator supports a time series
     *                     ({@code timePolicy().supported()})
     * @throws InvalidPresetScopeException {@code yearTo} is null, {@code yearFrom} is null for a
     *                                     trend-capable indicator, or {@code yearFrom > yearTo}
     */
    public static void validateYears(boolean trendCapable, PresetScope scope) {
        Integer yearFrom = scope.yearFrom();
        Integer yearTo = scope.yearTo();
        if (yearTo == null) {
            throw new InvalidPresetScopeException("yearTo must not be null");
        }
        if (trendCapable && yearFrom == null) {
            throw new InvalidPresetScopeException(
                "yearFrom must not be null: this indicator supports a time series");
        }
        if (yearFrom != null && yearFrom > yearTo) {
            throw new InvalidPresetScopeException("yearFrom must be <= yearTo");
        }
    }
}
