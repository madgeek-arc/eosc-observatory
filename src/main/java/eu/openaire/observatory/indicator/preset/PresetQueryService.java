package eu.openaire.observatory.indicator.preset;

import eu.openaire.observatory.indicator.model.PresetView;
import eu.openaire.observatory.indicator.model.SeriesAggregationType;
import eu.openaire.observatory.indicator.IndicatorQueryService;
import eu.openaire.observatory.indicator.model.IndicatorDefinition;
import eu.openaire.observatory.indicator.plan.IndicatorExecutionPlan;
import eu.openaire.observatory.indicator.query.IndicatorQuery;
import eu.openaire.observatory.indicator.result.IndicatorResult;
import eu.openaire.observatory.indicator.validation.ActorContext;
import eu.openaire.observatory.indicator.validation.IndicatorDefinitionLookup;
import eu.openaire.observatory.indicator.validation.IndicatorQueryValidator;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * Turns a preset indicator plus its use-time scope ({@code countries}, {@code yearFrom},
 * {@code yearTo}, {@code seriesAggregations}) into a query, and validates or runs it. Every scope is
 * checked against {@link PresetScopeValidation} before the query is built.
 */
@Service
public class PresetQueryService {

    private final IndicatorDefinitionLookup definitions;
    private final IndicatorQueryValidator validator;
    private final IndicatorQueryService queryService;
    private final PresetValueLabeler valueLabeler;

    public PresetQueryService(IndicatorDefinitionLookup definitions, IndicatorQueryValidator validator,
                              IndicatorQueryService queryService, PresetValueLabeler valueLabeler) {
        this.definitions = definitions;
        this.validator = validator;
        this.queryService = queryService;
        this.valueLabeler = valueLabeler;
    }

    /**
     * @throws eu.openaire.observatory.indicator.preset.SeriesAggregationNotAllowedException
     *         if a requested series aggregation is not allowed by the view the scope selects
     * @throws eu.openaire.observatory.indicator.preset.InvalidPresetScopeException
     *         if {@code yearTo} is null, {@code yearFrom} is null for a time-series indicator, or
     *         {@code yearFrom > yearTo}
     */
    public IndicatorQuery toIndicatorQuery(IndicatorPreset preset, List<String> countries,
            Integer yearFrom, Integer yearTo, List<SeriesAggregationType> seriesAggregations) {
        IndicatorDefinition definition = definitions.getRequired(preset.indicatorCodeFor(countries, yearFrom, yearTo));
        PresetScopeValidation.validate(
            preset, definition.timePolicy().supported(), countries, yearFrom, yearTo, seriesAggregations);
        List<SeriesAggregationType> requested = seriesAggregations == null ? List.of() : seriesAggregations;
        return preset.toIndicatorQuery(definition, countries, yearFrom, yearTo, requested);
    }

    /**
     * The members of {@code requested} that the view {@code countries}/{@code yearFrom}/{@code yearTo}
     * select allows, in requested order — for callers applying one shared list to several presets.
     */
    public List<SeriesAggregationType> applicableSeriesAggregations(IndicatorPreset preset, List<String> countries,
            Integer yearFrom, Integer yearTo, List<SeriesAggregationType> requested) {
        if (requested == null || requested.isEmpty()) {
            return List.of();
        }
        PresetView view = preset.viewFor(countries, yearFrom, yearTo);
        if (view == null) {
            return List.of();
        }
        return requested.stream().filter(view.allowedSeriesAggregations()::contains).toList();
    }

    /** Validates the preset's query for {@code actor} without running it. */
    public IndicatorExecutionPlan compile(IndicatorPreset preset, List<String> countries, Integer yearFrom,
            Integer yearTo, List<SeriesAggregationType> seriesAggregations, ActorContext actor) {
        return validator.compile(toIndicatorQuery(preset, countries, yearFrom, yearTo, seriesAggregations), actor);
    }

    /** Runs the preset's query for {@code actor}, with values relabelled for the preset. */
    public IndicatorResult run(IndicatorPreset preset, List<String> countries, Integer yearFrom,
            Integer yearTo, List<SeriesAggregationType> seriesAggregations, ActorContext actor) {
        IndicatorQuery query = toIndicatorQuery(preset, countries, yearFrom, yearTo, seriesAggregations);
        return valueLabeler.relabel(preset, queryService.execute(query, actor));
    }
}
