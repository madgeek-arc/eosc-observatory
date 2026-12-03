package eu.openaire.observatory.indicator.api;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import eu.openaire.observatory.indicator.model.SeriesAggregationType;
import eu.openaire.observatory.indicator.preset.PresetScope;

import java.util.List;

/**
 * Body of {@code POST /indicators/presets/{id}/query}. A preset indicator is select-and-nudge:
 * only the country selection, the year range, and the requested series aggregations vary at
 * use time — everything else (indicatorCode, filters, grouping) is fixed by the preset. These are
 * the same scope inputs {@code PUT /dashboard} carries, validated by the same rules
 * ({@link eu.openaire.observatory.indicator.preset.PresetScopeValidation}).
 *
 * <ul>
 *   <li>{@code countries} — null/empty means no country filter (EU-wide aggregate).
 *   <li>{@code yearTo} — required.
 *   <li>{@code yearFrom} — required only when the preset's indicator supports a time series;
 *       unused for survey-backed presets, where {@code yearTo} alone picks the survey year. Must
 *       be {@code <= yearTo} when given.
 *   <li>{@code seriesAggregations} — null/empty means none; every value must be in the preset
 *       indicator's {@code allowedSeriesAggregations}. A value the view these countries/years select
 *       can't compute is skipped.
 * </ul>
 *
 * <p>The statistics across all countries and over the whole scope are
 * {@code GET /indicators/presets/{id}/statistics}'s. An {@code allCountriesAggregations} field, which
 * this body used to carry, is ignored.
 */
@JsonIgnoreProperties({"allCountriesAggregations"})
public record IndicatorPresetQueryRequest(
    List<String> countries,
    Integer yearFrom,
    Integer yearTo,
    List<SeriesAggregationType> seriesAggregations
) {
    public PresetScope scope() {
        return new PresetScope(countries, yearFrom, yearTo, seriesAggregations);
    }
}
