package eu.openaire.observatory.indicator.preset;

import eu.openaire.observatory.indicator.model.PresetView;
import eu.openaire.observatory.indicator.model.SeriesAggregationType;

import java.util.List;

/**
 * The rules a preset indicator's use-time scope ({@code countries} / {@code yearFrom} /
 * {@code yearTo} / {@code seriesAggregations}) must satisfy. Shared by
 * {@code POST /indicators/presets/{id}/query} and the {@code PUT /dashboard} save path so both
 * accept and reject the same inputs.
 */
public final class PresetScopeValidation {

    private PresetScopeValidation() {
    }

    /**
     * @param trendCapable whether the preset's backing indicator supports a time series
     *                     ({@code timePolicy().supported()})
     * @throws SeriesAggregationNotAllowedException a requested series aggregation is not in the
     *                                              {@code allowedSeriesAggregations} of the view
     *                                              {@code countries}/{@code yearFrom}/{@code yearTo}
     *                                              select
     * @throws InvalidPresetScopeException          {@code yearTo} is null, {@code yearFrom} is null
     *                                              for a trend-capable indicator, or
     *                                              {@code yearFrom > yearTo}
     */
    public static void validate(IndicatorPreset preset, boolean trendCapable,
            List<String> countries, Integer yearFrom, Integer yearTo,
            List<SeriesAggregationType> seriesAggregations) {
        List<SeriesAggregationType> requested = seriesAggregations == null ? List.of() : seriesAggregations;
        if (!requested.isEmpty()) {
            PresetView view = preset.viewFor(countries, yearFrom, yearTo);
            List<SeriesAggregationType> allowed = view == null ? List.of() : view.allowedSeriesAggregations();
            for (SeriesAggregationType aggregation : requested) {
                if (!allowed.contains(aggregation)) {
                    throw new SeriesAggregationNotAllowedException(preset.id(), view, aggregation, allowed);
                }
            }
        }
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
