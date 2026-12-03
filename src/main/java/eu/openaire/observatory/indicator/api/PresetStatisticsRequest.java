package eu.openaire.observatory.indicator.api;

import eu.openaire.observatory.indicator.model.AggregationType;
import eu.openaire.observatory.indicator.preset.PresetStatisticsScope;
import eu.openaire.observatory.indicator.preset.view.CountryScope;
import io.swagger.v3.oas.annotations.Parameter;

import java.util.List;

/**
 * Query parameters of {@code GET /indicators/presets/{id}/statistics}. Countries are not among them: the
 * statistics don't depend on the selection, only on the cell.
 */
public record PresetStatisticsRequest(
    @Parameter(description = "The cell's country scope: ALL_COUNTRIES or SELECTED_COUNTRIES", required = true)
    CountryScope countryScope,
    @Parameter(description = "First year; required when the indicator supports a time series")
    Integer yearFrom,
    @Parameter(description = "Last year", required = true)
    Integer yearTo,
    @Parameter(description = "Aggregations across all countries (AVG, MEDIAN, MIN, MAX); comma-separated or repeated."
        + " Each must be in the preset indicator's allowedAllCountriesAggregations")
    List<AggregationType> aggregations,
    @Parameter(description = "Whether to include the value over the whole geographic scope; only for a preset"
        + " indicator whose wholeScopeAvailable is true")
    Boolean wholeScope
) {
    public PresetStatisticsScope scope() {
        return new PresetStatisticsScope(countryScope, yearFrom, yearTo, aggregations, Boolean.TRUE.equals(wholeScope));
    }
}
