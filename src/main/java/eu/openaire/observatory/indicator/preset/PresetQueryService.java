package eu.openaire.observatory.indicator.preset;

import eu.openaire.observatory.indicator.AllCountriesAggregationCalculator;
import eu.openaire.observatory.indicator.TimeSeriesAggregationCalculator;
import eu.openaire.observatory.indicator.model.AggregationType;
import eu.openaire.observatory.indicator.model.IndicatorCodes;
import eu.openaire.observatory.indicator.IndicatorQueryService;
import eu.openaire.observatory.indicator.model.IndicatorDefinition;
import eu.openaire.observatory.indicator.plan.IndicatorExecutionPlan;
import eu.openaire.observatory.indicator.query.IndicatorFilter;
import eu.openaire.observatory.indicator.query.IndicatorQuery;
import eu.openaire.observatory.indicator.result.IndicatorDataPoint;
import eu.openaire.observatory.indicator.result.IndicatorResult;
import eu.openaire.observatory.indicator.validation.ActorContext;
import eu.openaire.observatory.indicator.validation.IndicatorDefinitionLookup;
import eu.openaire.observatory.indicator.validation.IndicatorQueryValidator;
import jakarta.annotation.PreDestroy;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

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
    private final Executor allCountriesExecutor;
    private final ExecutorService ownedExecutor; // shut down with this service; null when the executor is given
    private final Semaphore slots;
    private final Duration slotWait;

    /**
     * Runs each all-countries and overall query on its own virtual thread. At most {@code parallelism} of them
     * are in flight at once across all requests; the others wait up to {@code slotWait} for a slot. The cap
     * applies to these queries only, not to the main queries.
     */
    @Autowired
    public PresetQueryService(IndicatorDefinitionLookup definitions, IndicatorQueryValidator validator,
                              IndicatorQueryService queryService, PresetValueLabeler valueLabeler,
                              @Value("${indicator.all-countries.parallelism:8}") int parallelism,
                              @Value("${indicator.all-countries.slot-wait:5m}") Duration slotWait) {
        this(definitions, validator, queryService, valueLabeler, virtualThreadExecutor(),
            new Semaphore(Math.max(1, parallelism), true), slotWait, true);
    }

    /** Runs the all-countries and overall queries on {@code allCountriesExecutor}, with no cap. */
    public PresetQueryService(IndicatorDefinitionLookup definitions, IndicatorQueryValidator validator,
                              IndicatorQueryService queryService, PresetValueLabeler valueLabeler,
                              Executor allCountriesExecutor) {
        this(definitions, validator, queryService, valueLabeler, allCountriesExecutor,
            new Semaphore(Integer.MAX_VALUE), Duration.ZERO);
    }

    /** Runs the all-countries and overall queries on the calling thread, before the main query. */
    public PresetQueryService(IndicatorDefinitionLookup definitions, IndicatorQueryValidator validator,
                              IndicatorQueryService queryService, PresetValueLabeler valueLabeler) {
        this(definitions, validator, queryService, valueLabeler, Runnable::run);
    }

    /** Runs the all-countries and overall queries on {@code allCountriesExecutor}, each holding one of {@code slots}. */
    PresetQueryService(IndicatorDefinitionLookup definitions, IndicatorQueryValidator validator,
                       IndicatorQueryService queryService, PresetValueLabeler valueLabeler,
                       Executor allCountriesExecutor, Semaphore slots, Duration slotWait) {
        this(definitions, validator, queryService, valueLabeler, allCountriesExecutor, slots, slotWait, false);
    }

    private PresetQueryService(IndicatorDefinitionLookup definitions, IndicatorQueryValidator validator,
                               IndicatorQueryService queryService, PresetValueLabeler valueLabeler,
                               Executor allCountriesExecutor, Semaphore slots, Duration slotWait, boolean owned) {
        this.definitions = definitions;
        this.validator = validator;
        this.queryService = queryService;
        this.valueLabeler = valueLabeler;
        this.allCountriesExecutor = allCountriesExecutor;
        this.ownedExecutor = owned ? (ExecutorService) allCountriesExecutor : null;
        this.slots = slots;
        this.slotWait = slotWait;
    }

    /** Stops accepting queries; queries already running are not waited for. */
    @PreDestroy
    void shutdown() {
        if (ownedExecutor != null) {
            ownedExecutor.shutdown();
        }
    }

    private static ExecutorService virtualThreadExecutor() {
        return Executors.newThreadPerTaskExecutor(Thread.ofVirtual().name("all-countries-query-", 1).factory());
    }

    /**
     * The query for the preset indicator's {@code scope}, carrying only the series aggregations the
     * matched view computes.
     *
     * @throws SeriesAggregationNotAllowedException       if a requested series aggregation is not on the
     *                                                    preset indicator's list
     * @throws AllCountriesAggregationNotAllowedException if a requested all-countries aggregation is not
     *                                                    on the preset indicator's list
     * @throws InvalidPresetScopeException                if {@code yearTo} is null, {@code yearFrom} is
     *                                                    null for a time-series indicator, or
     *                                                    {@code yearFrom > yearTo}
     */
    public IndicatorQuery toIndicatorQuery(IndicatorPreset preset, PresetScope scope) {
        return queryFor(preset, resolve(preset, scope));
    }

    /**
     * {@code scope} keeping only the aggregations the view it selects computes — for callers applying one
     * shared list to several presets. See {@link IndicatorPreset#computable}.
     */
    public PresetScope applicableScope(IndicatorPreset preset, PresetScope scope) {
        return preset.computable(scope);
    }

    /**
     * Validates the preset's query for {@code actor} without running it, and the all-countries and overall
     * queries too when the matched view computes a requested all-countries aggregation that needs them.
     */
    public IndicatorExecutionPlan compile(IndicatorPreset preset, PresetScope scope, ActorContext actor) {
        PresetScope resolved = resolve(preset, scope);
        IndicatorQuery query = queryFor(preset, resolved);
        IndicatorExecutionPlan plan = validator.compile(query, actor);
        if (!acrossCountries(resolved).isEmpty()) {
            validator.compile(allCountriesQuery(query), actor);
        }
        if (overall(resolved)) {
            validator.compile(overallQuery(query), actor);
        }
        return plan;
    }

    /**
     * Runs the preset's query for {@code actor}, with values relabelled for the preset. Requested
     * aggregations the matched view can't compute are skipped. The remaining all-countries aggregations
     * fill {@link IndicatorResult#allCountries()}:
     * <ul>
     *   <li>AVG, MEDIAN, MIN and MAX collapse the per-country values of {@link #allCountriesQuery};</li>
     *   <li>{@link AggregationType#OVERALL} takes the values of {@link #overallQuery} as they are.</li>
     * </ul>
     * Either query reuses the preset's own result when it returns the same values.
     *
     * <p>Separate queries run concurrently with the main one, each once a slot is free. If any of them fails,
     * or no slot frees up in time, the request fails with that query's exception: a requested aggregation is
     * never left out silently.
     */
    public IndicatorResult run(IndicatorPreset preset, PresetScope scope, ActorContext actor) {
        PresetScope resolved = resolve(preset, scope);
        IndicatorQuery query = queryFor(preset, resolved);
        List<AggregationType> acrossCountries = acrossCountries(resolved);
        boolean overall = overall(resolved);
        if (acrossCountries.isEmpty() && !overall) {
            return valueLabeler.relabel(preset, queryService.execute(query, actor));
        }
        CompletableFuture<IndicatorResult> byCountryPending = acrossCountries.isEmpty()
            ? null : startUnlessSame(query, allCountriesQuery(query), actor);
        CompletableFuture<IndicatorResult> overallPending = overall
            ? startUnlessSame(query, overallQuery(query), actor) : null;
        IndicatorResult result = queryService.execute(query, actor);
        IndicatorResult byCountry = acrossCountries.isEmpty() ? null : await(byCountryPending, result);
        IndicatorResult overallResult = overall ? await(overallPending, result) : null;

        List<IndicatorDataPoint> allCountries = new ArrayList<>();
        if (byCountry != null) {
            allCountries.addAll(AllCountriesAggregationCalculator.aggregate(byCountry, acrossCountries));
        }
        if (overallResult != null) {
            allCountries.addAll(overallPoints(overallResult));
        }
        result = result.withAllCountries(allCountries);
        return valueLabeler.relabel(preset, result);
    }

    /** The requested aggregations over the per-country values, i.e. all but {@link AggregationType#OVERALL}. */
    private static List<AggregationType> acrossCountries(PresetScope resolved) {
        return resolved.allCountriesAggregations().stream().filter(type -> type != AggregationType.OVERALL).toList();
    }

    private static boolean overall(PresetScope resolved) {
        return resolved.allCountriesAggregations().contains(AggregationType.OVERALL);
    }

    /**
     * Starts {@code other} on the all-countries executor once a slot is free; null when it returns the same
     * values as {@code query}.
     */
    private CompletableFuture<IndicatorResult> startUnlessSame(IndicatorQuery query, IndicatorQuery other, ActorContext actor) {
        if (sameValues(query, other)) {
            return null;
        }
        return CompletableFuture.supplyAsync(() -> {
            acquireSlot();
            try {
                return queryService.execute(other, actor);
            } finally {
                slots.release();
            }
        }, allCountriesExecutor);
    }

    /** Waits up to {@code slotWait} for a slot. */
    private void acquireSlot() {
        try {
            if (!slots.tryAcquire(slotWait.toNanos(), TimeUnit.NANOSECONDS)) {
                throw new AllCountriesQueryBusyException();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new AllCountriesQueryBusyException();
        }
    }

    /** {@code pending}'s result, or {@code own} when nothing was started. */
    private static IndicatorResult await(CompletableFuture<IndicatorResult> pending, IndicatorResult own) {
        return pending == null ? own : join(pending);
    }

    /** Each point of {@code overallResult}, marked as the {@link AggregationType#OVERALL} aggregation. */
    private static List<IndicatorDataPoint> overallPoints(IndicatorResult overallResult) {
        return overallResult.data().stream()
            .map(point -> {
                Map<String, Object> dimensions = new LinkedHashMap<>(point.dimensions());
                dimensions.put(TimeSeriesAggregationCalculator.AGGREGATION_DIMENSION, AggregationType.OVERALL.name());
                return new IndicatorDataPoint(dimensions, point.value());
            })
            .toList();
    }

    /** {@code pending}'s result; its failure is rethrown as the query's own exception. */
    private static IndicatorResult join(CompletableFuture<IndicatorResult> pending) {
        try {
            return pending.join();
        } catch (CompletionException e) {
            if (e.getCause() instanceof RuntimeException cause) {
                throw cause;
            }
            if (e.getCause() instanceof Error error) {
                throw error;
            }
            throw e;
        }
    }

    /** Rejects aggregations not on the preset indicator's lists, then skips those the matched view can't compute. */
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

    /**
     * {@code query} over every country, one value per country: without its country filter, grouped by
     * country as well, with the default aggregation and no series aggregations.
     */
    static IndicatorQuery allCountriesQuery(IndicatorQuery query) {
        List<IndicatorFilter> filters = query.filters().stream()
            .filter(filter -> !filter.dimension().equals(IndicatorCodes.COUNTRY_DIMENSION))
            .toList();
        List<String> groupBy = new ArrayList<>(query.groupBy());
        if (!groupBy.contains(IndicatorCodes.COUNTRY_DIMENSION)) {
            groupBy.add(IndicatorCodes.COUNTRY_DIMENSION);
        }
        return new IndicatorQuery(query.indicatorCode(), null, filters, List.copyOf(groupBy), query.timeSeries(),
            null, List.of(), null, List.of());
    }

    /**
     * {@code query} over every country as one: without its country filter and without grouping by
     * country, with the default aggregation and no series aggregations.
     */
    static IndicatorQuery overallQuery(IndicatorQuery query) {
        List<IndicatorFilter> filters = query.filters().stream()
            .filter(filter -> !filter.dimension().equals(IndicatorCodes.COUNTRY_DIMENSION))
            .toList();
        List<String> groupBy = query.groupBy().stream()
            .filter(dimension -> !dimension.equals(IndicatorCodes.COUNTRY_DIMENSION))
            .toList();
        return new IndicatorQuery(query.indicatorCode(), null, filters, groupBy, query.timeSeries(),
            null, List.of(), null, List.of());
    }

    /** Whether {@code query} returns the same data as {@code other}; series aggregations aside. */
    private static boolean sameValues(IndicatorQuery query, IndicatorQuery other) {
        return query.indicatorCode().equals(other.indicatorCode())
            && query.aggregation() == null
            && query.comparisonMode() == null
            && query.filters().equals(other.filters())
            && Set.copyOf(query.groupBy()).equals(Set.copyOf(other.groupBy()))
            && Objects.equals(query.timeSeries(), other.timeSeries());
    }
}
