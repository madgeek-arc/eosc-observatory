package eu.openaire.observatory.indicator.preset;

import eu.openaire.observatory.indicator.model.AggregationType;
import eu.openaire.observatory.indicator.model.SeriesAggregationType;

import java.util.List;

/**
 * The rules a preset indicator's use-time {@link PresetScope} and its statistics requests must satisfy.
 * Shared by {@code POST /indicators/presets/{id}/query}, {@code GET /indicators/presets/{id}/statistics}
 * and the {@code PUT /dashboard} save path so all of them accept and reject the same inputs.
 */
public final class PresetScopeValidation {

    private PresetScopeValidation() {
    }

    /**
     * Checks the requested series aggregations against the preset indicator's list, whatever view the
     * scope selects. A listed aggregation the matched view can't compute is not an error: it is skipped
     * (see {@link IndicatorPreset#computable}).
     *
     * @throws SeriesAggregationNotAllowedException a requested series aggregation is not in
     *                                              {@link IndicatorPreset#allowedSeriesAggregations()}
     */
    public static void validateAggregations(IndicatorPreset preset, PresetScope scope) {
        List<SeriesAggregationType> series = preset.allowedSeriesAggregations();
        for (SeriesAggregationType aggregation : scope.seriesAggregations()) {
            if (!series.contains(aggregation)) {
                throw new SeriesAggregationNotAllowedException(preset.id(), aggregation, series);
            }
        }
    }

    /**
     * Checks a statistics request against the preset indicator's lists, whatever cell it selects: it
     * must ask for something, and only for what some view computes. What the selected cell can't compute
     * is skipped, not rejected.
     *
     * @throws InvalidPresetScopeException                no country scope, or neither aggregations nor
     *                                                    the whole-scope value requested
     * @throws AllCountriesAggregationNotAllowedException a requested aggregation is not in
     *                                                    {@link IndicatorPreset#allowedAllCountriesAggregations()}
     * @throws WholeScopeNotAvailableException            the whole-scope value is requested and no view
     *                                                    has one ({@link IndicatorPreset#wholeScopeAvailable()})
     */
    public static void validateStatistics(IndicatorPreset preset, PresetStatisticsScope scope) {
        if (scope.countryScope() == null) {
            throw new InvalidPresetScopeException("countryScope must not be null");
        }
        if (scope.aggregations().isEmpty() && !scope.wholeScope()) {
            throw new InvalidPresetScopeException("Request at least one of aggregations or wholeScope");
        }
        List<AggregationType> allowed = preset.allowedAllCountriesAggregations();
        for (AggregationType aggregation : scope.aggregations()) {
            if (!allowed.contains(aggregation)) {
                throw new AllCountriesAggregationNotAllowedException(preset.id(), aggregation, allowed);
            }
        }
        if (scope.wholeScope() && !preset.wholeScopeAvailable()) {
            throw new WholeScopeNotAvailableException(preset.id());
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
