package eu.openaire.observatory.indicator.preset;

import eu.openaire.observatory.indicator.IndicatorQueryService;
import eu.openaire.observatory.indicator.model.AggregationType;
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
     * @throws eu.openaire.observatory.indicator.validation.SeriesAggregationNotAllowedException
     *         if a requested series aggregation is not in the preset's allowed set
     * @throws eu.openaire.observatory.indicator.validation.InvalidPresetScopeException
     *         if {@code yearTo} is null, {@code yearFrom} is null for a time-series indicator, or
     *         {@code yearFrom > yearTo}
     */
    public IndicatorQuery toIndicatorQuery(IndicatorPreset preset, List<String> countries,
            Integer yearFrom, Integer yearTo, List<AggregationType> seriesAggregations) {
        IndicatorDefinition definition = definitions.getRequired(preset.indicatorCodeFor(countries, yearFrom, yearTo));
        PresetScopeValidation.validate(
            preset, definition.timePolicy().supported(), yearFrom, yearTo, seriesAggregations);
        List<AggregationType> requested = seriesAggregations == null ? List.of() : seriesAggregations;
        return preset.toIndicatorQuery(definition, countries, yearFrom, yearTo, requested);
    }

    /** Validates the preset's query for {@code actor} without running it. */
    public IndicatorExecutionPlan compile(IndicatorPreset preset, List<String> countries, Integer yearFrom,
            Integer yearTo, List<AggregationType> seriesAggregations, ActorContext actor) {
        return validator.compile(toIndicatorQuery(preset, countries, yearFrom, yearTo, seriesAggregations), actor);
    }

    /** Runs the preset's query for {@code actor}, with values relabelled for the preset. */
    public IndicatorResult run(IndicatorPreset preset, List<String> countries, Integer yearFrom,
            Integer yearTo, List<AggregationType> seriesAggregations, ActorContext actor) {
        IndicatorQuery query = toIndicatorQuery(preset, countries, yearFrom, yearTo, seriesAggregations);
        return valueLabeler.relabel(preset, queryService.execute(query, actor));
    }
}
