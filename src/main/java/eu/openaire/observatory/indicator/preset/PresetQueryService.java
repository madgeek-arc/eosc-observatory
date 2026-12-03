package eu.openaire.observatory.indicator.preset;

import eu.openaire.observatory.indicator.IndicatorQueryService;
import eu.openaire.observatory.indicator.model.IndicatorDefinition;
import eu.openaire.observatory.indicator.plan.IndicatorExecutionPlan;
import eu.openaire.observatory.indicator.query.IndicatorQuery;
import eu.openaire.observatory.indicator.result.IndicatorResult;
import eu.openaire.observatory.indicator.validation.ActorContext;
import eu.openaire.observatory.indicator.validation.IndicatorDefinitionLookup;
import eu.openaire.observatory.indicator.validation.IndicatorQueryValidator;
import org.springframework.stereotype.Service;

/**
 * Turns a preset indicator plus its use-time {@link PresetScope} into a query, and validates or runs it. Every scope is
 * checked against {@link PresetScopeValidation} before the query is built. The statistics across countries
 * and over the whole scope are {@link PresetStatisticsService}'s.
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
     * The query for the preset indicator's {@code scope}, carrying only the series aggregations the
     * matched view computes.
     *
     * @throws SeriesAggregationNotAllowedException if a requested series aggregation is not on the
     *                                              preset indicator's list
     * @throws InvalidPresetScopeException          if {@code yearTo} is null, {@code yearFrom} is
     *                                              null for a time-series indicator, or
     *                                              {@code yearFrom > yearTo}
     */
    public IndicatorQuery toIndicatorQuery(IndicatorPreset preset, PresetScope scope) {
        return queryFor(preset, resolve(preset, scope));
    }

    /**
     * {@code scope} keeping only the series aggregations the view it selects computes — for callers applying
     * one shared list to several presets. See {@link IndicatorPreset#computable}.
     */
    public PresetScope applicableScope(IndicatorPreset preset, PresetScope scope) {
        return preset.computable(scope);
    }

    /** Validates the preset's query for {@code actor} without running it. */
    public IndicatorExecutionPlan compile(IndicatorPreset preset, PresetScope scope, ActorContext actor) {
        return validator.compile(queryFor(preset, resolve(preset, scope)), actor);
    }

    /**
     * Runs the preset's query for {@code actor}, with values relabelled for the preset. Requested series
     * aggregations the matched view can't compute are skipped.
     */
    public IndicatorResult run(IndicatorPreset preset, PresetScope scope, ActorContext actor) {
        return valueLabeler.relabel(preset, queryService.execute(queryFor(preset, resolve(preset, scope)), actor));
    }

    /** Rejects aggregations not on the preset indicator's list, then skips those the matched view can't compute. */
    private static PresetScope resolve(IndicatorPreset preset, PresetScope scope) {
        PresetScopeValidation.validateAggregations(preset, scope);
        return preset.computable(scope);
    }

    private IndicatorQuery queryFor(IndicatorPreset preset, PresetScope resolved) {
        IndicatorDefinition definition = definitions.getRequired(
            preset.indicatorCodeFor(resolved.countries(), resolved.yearFrom(), resolved.yearTo()));
        PresetScopeValidation.validateYears(definition.timePolicy().supported(), resolved);
        return preset.toIndicatorQuery(
            definition, resolved.countries(), resolved.yearFrom(), resolved.yearTo(), resolved.seriesAggregations());
    }
}
