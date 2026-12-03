package eu.openaire.observatory.indicator.preset;

import eu.openaire.observatory.indicator.AllCountriesAggregationCalculator;
import eu.openaire.observatory.indicator.IndicatorQueryService;
import eu.openaire.observatory.indicator.TimeSeriesAggregationCalculator;
import eu.openaire.observatory.indicator.model.AggregationType;
import eu.openaire.observatory.indicator.model.IndicatorCodes;
import eu.openaire.observatory.indicator.model.IndicatorDefinition;
import eu.openaire.observatory.indicator.preset.statistics.PresetStatistics;
import eu.openaire.observatory.indicator.preset.statistics.StatisticsBlock;
import eu.openaire.observatory.indicator.preset.statistics.StatisticsKind;
import eu.openaire.observatory.indicator.preset.statistics.StatisticsNotes;
import eu.openaire.observatory.indicator.preset.view.PresetView;
import eu.openaire.observatory.indicator.query.IndicatorFilter;
import eu.openaire.observatory.indicator.query.IndicatorQuery;
import eu.openaire.observatory.indicator.result.CoveredScope;
import eu.openaire.observatory.indicator.result.IndicatorResult;
import eu.openaire.observatory.indicator.validation.ActorContext;
import eu.openaire.observatory.indicator.validation.IndicatorDefinitionLookup;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import jakarta.annotation.PreDestroy;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;

/**
 * Computes the statistics of a preset indicator's cell ({@link PresetStatisticsScope}), whatever countries
 * are selected:
 * <ul>
 *   <li>{@link StatisticsKind#ACROSS_COUNTRIES}: AVG/MEDIAN/MIN/MAX over the per-country values of {@link #allCountriesQuery},
 *       after summing away the dimensions the cell folds ({@link PresetView#statisticsFolded()});
 *   <li>{@link StatisticsKind#WHOLE_SCOPE}: the cell's query over the whole geographic scope ({@link #wholeScopeQuery}), run
 *       with the aggregation of the queried indicator's
 *       {@link eu.openaire.observatory.indicator.model.ScopeRollup}.
 * </ul>
 * What the request asks for and no view computes is rejected; what only the selected cell can't compute
 * is left out.
 *
 * <p>The whole-scope query runs on the calling thread. The per-country query runs concurrently on its own
 * virtual thread, once one of at most {@code parallelism} slots shared by every request is free; a request
 * that waits longer than {@code slotWait} for one fails with {@link AllCountriesQueryBusyException}. A failure
 * of either part fails the request: a requested statistic is never left out silently.
 */
@Service
public class PresetStatisticsService {

    private final IndicatorDefinitionLookup definitions;
    private final IndicatorQueryService queryService;
    private final PresetValueLabeler valueLabeler;
    private final Executor allCountriesExecutor;
    private final ExecutorService ownedExecutor; // shut down with this service; null when the executor is given
    private final Semaphore slots;
    private final Duration slotWait;
    private final Timer allCountriesTimer;
    private final Timer wholeScopeTimer;

    @Autowired
    public PresetStatisticsService(IndicatorDefinitionLookup definitions, IndicatorQueryService queryService,
                                   PresetValueLabeler valueLabeler,
                                   @Value("${indicator.all-countries.parallelism:8}") int parallelism,
                                   @Value("${indicator.statistics.slot-wait:20s}") Duration slotWait,
                                   ObjectProvider<MeterRegistry> meterRegistry) {
        this(definitions, queryService, valueLabeler, virtualThreadExecutor(),
            new Semaphore(Math.max(1, parallelism), true), slotWait, meterRegistry.getIfAvailable(), true);
    }

    /** Runs the per-country queries on {@code allCountriesExecutor}, each holding one of {@code slots}; no metrics. */
    PresetStatisticsService(IndicatorDefinitionLookup definitions, IndicatorQueryService queryService,
                            PresetValueLabeler valueLabeler, Executor allCountriesExecutor, Semaphore slots,
                            Duration slotWait) {
        this(definitions, queryService, valueLabeler, allCountriesExecutor, slots, slotWait, null, false);
    }

    private PresetStatisticsService(IndicatorDefinitionLookup definitions, IndicatorQueryService queryService,
                                    PresetValueLabeler valueLabeler, Executor allCountriesExecutor, Semaphore slots,
                                    Duration slotWait, MeterRegistry registry, boolean owned) {
        this.definitions = definitions;
        this.queryService = queryService;
        this.valueLabeler = valueLabeler;
        this.allCountriesExecutor = allCountriesExecutor;
        this.ownedExecutor = owned ? (ExecutorService) allCountriesExecutor : null;
        this.slots = slots;
        this.slotWait = slotWait;
        this.allCountriesTimer = timer(registry, "acrossCountries");
        this.wholeScopeTimer = timer(registry, "wholeScope");
    }

    private static Timer timer(MeterRegistry registry, String part) {
        return registry == null ? null : Timer.builder("indicator.preset.statistics")
            .description("Time to compute one part of a preset indicator's statistics")
            .tag("part", part)
            .register(registry);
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
     * The statistics {@code scope} asks for, for {@code actor}.
     *
     * @throws InvalidPresetScopeException                no country scope, nothing requested, or invalid years
     * @throws AllCountriesAggregationNotAllowedException an aggregation no view of the preset computes
     * @throws WholeScopeNotAvailableException            the whole-scope value, when no view has one
     * @throws AllCountriesQueryBusyException             no slot for the per-country query freed up in time
     */
    public PresetStatistics compute(IndicatorPreset preset, PresetStatisticsScope scope, ActorContext actor) {
        return compute(preset, scope, actor, true);
    }

    /**
     * {@link #compute} with every query on the calling thread and no slot taken: for a caller that runs
     * one query at a time on its own budget, such as the pre-warmer.
     */
    public PresetStatistics computeSequentially(IndicatorPreset preset, PresetStatisticsScope scope, ActorContext actor) {
        return compute(preset, scope, actor, false);
    }

    private PresetStatistics compute(IndicatorPreset preset, PresetStatisticsScope scope, ActorContext actor,
                                     boolean concurrent) {
        PresetScopeValidation.validateStatistics(preset, scope);
        PresetView view = preset.viewAt(scope.countryScope(), scope.timeScope());
        if (view == null) {
            return PresetStatistics.none();
        }
        IndicatorDefinition queried = definitions.getRequired(preset.indicatorCodeAt(scope.countryScope(), scope.timeScope()));
        PresetScopeValidation.validateYears(queried.timePolicy().supported(), scope.years());
        List<AggregationType> aggregations = scope.aggregations().stream()
            .filter(view.allowedAllCountriesAggregations()::contains)
            .toList();
        boolean wholeScope = scope.wholeScope() && view.wholeScopeAvailable();
        if (aggregations.isEmpty() && !wholeScope) {
            return PresetStatistics.none();
        }

        IndicatorQuery cell = preset.toCellQuery(queried, scope.countryScope(), scope.yearFrom(), scope.yearTo());
        Set<String> folded = view.statisticsFolded();
        IndicatorQuery byCountryQuery = allCountriesQuery(cell, folded);
        AtomicBoolean abandoned = new AtomicBoolean();
        CompletableFuture<IndicatorResult> byCountryPending = aggregations.isEmpty() ? null
            : start(() -> timed(allCountriesTimer, () -> queryService.execute(byCountryQuery, actor)), concurrent, abandoned);
        try {
            StatisticsBlock whole = wholeScope
                ? timed(wholeScopeTimer, () -> wholeScopeBlock(preset, queried, cell, actor))
                : null;
            StatisticsBlock acrossCountries = byCountryPending == null ? null
                : acrossCountriesBlock(queried, byCountryQuery, join(byCountryPending), folded, aggregations,
                    view.wholeScopeAvailable());
            return PresetStatistics.of(acrossCountries, whole);
        } finally {
            abandoned.set(true); // a per-country task still waiting for a slot gives up instead of running
        }
    }

    private StatisticsBlock acrossCountriesBlock(IndicatorDefinition queried, IndicatorQuery byCountryQuery,
                                                 IndicatorResult byCountry, Set<String> folded,
                                                 List<AggregationType> aggregations, boolean wholeScopeExists) {
        List<String> dimensions = new ArrayList<>(dimensionsOf(byCountry));
        dimensions.remove(IndicatorCodes.COUNTRY_DIMENSION);
        dimensions.removeAll(folded);
        dimensions.add(TimeSeriesAggregationCalculator.AGGREGATION_DIMENSION);
        return new StatisticsBlock(
            StatisticsKind.ACROSS_COUNTRIES,
            StatisticsNotes.acrossCountries(coveredScope(byCountry), folded, aggregations, wholeScopeExists),
            queried.resultShape(queried.defaultAggregation(byCountryQuery.groupBy())).format(),
            dimensions,
            byCountry.exclusions(),
            AllCountriesAggregationCalculator.aggregate(byCountry, folded, aggregations));
    }

    private StatisticsBlock wholeScopeBlock(IndicatorPreset preset, IndicatorDefinition queried, IndicatorQuery cell,
                                            ActorContext actor) {
        IndicatorQuery query = wholeScopeQuery(cell, queried);
        IndicatorResult result = queryService.execute(query, actor);
        return new StatisticsBlock(
            StatisticsKind.WHOLE_SCOPE,
            StatisticsNotes.wholeScope(queried.scopeRollup(), coveredScope(result)),
            queried.resultShape(queried.scopeAggregation(query.groupBy())).format(),
            dimensionsOf(result),
            result.exclusions(),
            valueLabeler.relabel(preset, result.data()));
    }

    private static List<String> dimensionsOf(IndicatorResult result) {
        return result.dimensions() == null ? List.of() : result.dimensions();
    }

    private static CoveredScope coveredScope(IndicatorResult result) {
        return result.execution() == null ? null : result.execution().coveredScope();
    }

    /**
     * Starts {@code query} on the per-country executor once a slot is free, or runs it right away on the
     * calling thread when not {@code concurrent}. A task that gets its slot after {@code abandoned} is set
     * gives the slot back without running.
     */
    private CompletableFuture<IndicatorResult> start(Supplier<IndicatorResult> query, boolean concurrent,
                                                     AtomicBoolean abandoned) {
        if (!concurrent) {
            return CompletableFuture.completedFuture(query.get());
        }
        return CompletableFuture.supplyAsync(() -> {
            if (abandoned.get()) {
                throw new AllCountriesQueryBusyException();
            }
            acquireSlot();
            try {
                if (abandoned.get()) {
                    throw new AllCountriesQueryBusyException();
                }
                return query.get();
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

    private static <T> T timed(Timer timer, Supplier<T> work) {
        return timer == null ? work.get() : timer.record(work);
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

    /**
     * {@code cell} over every country, one value per country: without its country filter, grouped by
     * country as well and not by {@code folded}, with the default aggregation and no series aggregations.
     */
    static IndicatorQuery allCountriesQuery(IndicatorQuery cell, Set<String> folded) {
        List<String> groupBy = new ArrayList<>(cell.groupBy());
        groupBy.removeAll(folded);
        if (!groupBy.contains(IndicatorCodes.COUNTRY_DIMENSION)) {
            groupBy.add(IndicatorCodes.COUNTRY_DIMENSION);
        }
        return new IndicatorQuery(cell.indicatorCode(), null, withoutCountryFilter(cell), List.copyOf(groupBy),
            cell.timeSeries(), null, List.of(), null, List.of());
    }

    /**
     * {@code cell} over the whole geographic scope: without its country filter or country grouping, every
     * other filter and grouping kept, aggregated by {@code queried}'s scope rollup, with no series aggregations.
     */
    static IndicatorQuery wholeScopeQuery(IndicatorQuery cell, IndicatorDefinition queried) {
        List<String> groupBy = cell.groupBy().stream()
            .filter(dimension -> !dimension.equals(IndicatorCodes.COUNTRY_DIMENSION))
            .toList();
        return new IndicatorQuery(cell.indicatorCode(), queried.scopeRollup().aggregation(), withoutCountryFilter(cell),
            groupBy, cell.timeSeries(), null, List.of(), null, List.of());
    }

    private static List<IndicatorFilter> withoutCountryFilter(IndicatorQuery query) {
        return query.filters().stream()
            .filter(filter -> !filter.dimension().equals(IndicatorCodes.COUNTRY_DIMENSION))
            .toList();
    }
}
