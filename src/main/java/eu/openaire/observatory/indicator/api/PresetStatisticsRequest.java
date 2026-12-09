package eu.openaire.observatory.indicator.api;

import eu.openaire.observatory.indicator.model.AggregationType;
import eu.openaire.observatory.indicator.preset.PresetStatisticsScope;
import eu.openaire.observatory.indicator.preset.statistics.StatisticsBasis;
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
    Boolean wholeScope,
    @Parameter(description = "VALUE for the indicator's own values, SHARE for percentage shares: each country's"
        + " (or the whole scope's) value divided by its total over the preset indicator's share dimension, before"
        + " the aggregations. Defaults to SHARE where the preset indicator offers it, VALUE elsewhere; SHARE"
        + " elsewhere is rejected")
    StatisticsBasis basis
) {
    public PresetStatisticsScope scope() {
        return new PresetStatisticsScope(yearFrom, yearTo, aggregations, Boolean.TRUE.equals(wholeScope), basis);
    }
}
