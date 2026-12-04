package eu.openaire.observatory.indicator.api;

import eu.openaire.observatory.indicator.model.AggregationType;
import eu.openaire.observatory.indicator.preset.PresetStatisticsScope;
import io.swagger.v3.oas.annotations.Parameter;

import java.util.List;

/**
 * Query parameters of {@code GET /indicators/presets/{id}/statistics}. Countries are not among them: the
 * statistics don't depend on the selection, only on the years.
 */
public record PresetStatisticsRequest(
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
        return new PresetStatisticsScope(yearFrom, yearTo, aggregations, Boolean.TRUE.equals(wholeScope));
    }
}
