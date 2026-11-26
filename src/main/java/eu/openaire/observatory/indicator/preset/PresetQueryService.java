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
 * Turns a preset indicator plus its use-time {@link PresetScope} into a query, and validates or runs it. Every scope is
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
    public IndicatorQuery toIndicatorQuery(IndicatorPreset preset, PresetScope scope) {
        IndicatorDefinition definition = definitions.getRequired(
            preset.indicatorCodeFor(scope.countries(), scope.yearFrom(), scope.yearTo()));
        PresetScopeValidation.validate(preset, definition.timePolicy().supported(), scope);
        return preset.toIndicatorQuery(
            definition, scope.countries(), scope.yearFrom(), scope.yearTo(), scope.seriesAggregations());
    }

    /**
     * {@code scope} keeping only the series aggregations the view it selects allows, in requested
     * order — for callers applying one shared list to several presets.
     */
    public PresetScope applicableScope(IndicatorPreset preset, PresetScope scope) {
        PresetView view = preset.viewFor(scope.countries(), scope.yearFrom(), scope.yearTo());
        List<SeriesAggregationType> allowed = view == null ? List.of() : view.allowedSeriesAggregations();
        return scope.withSeriesAggregations(scope.seriesAggregations().stream().filter(allowed::contains).toList());
    }

    /** Validates the preset's query for {@code actor} without running it. */
    public IndicatorExecutionPlan compile(IndicatorPreset preset, PresetScope scope, ActorContext actor) {
        return validator.compile(toIndicatorQuery(preset, scope), actor);
    }

    /** Runs the preset's query for {@code actor}, with values relabelled for the preset. */
    public IndicatorResult run(IndicatorPreset preset, PresetScope scope, ActorContext actor) {
        return valueLabeler.relabel(preset, queryService.execute(toIndicatorQuery(preset, scope), actor));
    }
}
