package eu.openaire.observatory.indicator.preset;

import eu.openaire.observatory.indicator.CatalogIndicatorDefinitionLookup;
import eu.openaire.observatory.indicator.IndicatorDefinitionCatalog;
import eu.openaire.observatory.indicator.IndicatorQueryService;
import eu.openaire.observatory.indicator.model.AggregationType;
import eu.openaire.observatory.indicator.model.IndicatorCodes;
import eu.openaire.observatory.indicator.model.IndicatorFormat;
import eu.openaire.observatory.indicator.openaire.OpenAireQueryException;
import eu.openaire.observatory.indicator.preset.statistics.PresetStatistics;
import eu.openaire.observatory.indicator.preset.statistics.StatisticsBlock;
import eu.openaire.observatory.indicator.preset.statistics.StatisticsMethod;
import eu.openaire.observatory.indicator.preset.statistics.StatisticsNote;
import eu.openaire.observatory.indicator.preset.view.CountryScope;
import eu.openaire.observatory.indicator.query.IndicatorQuery;
import eu.openaire.observatory.indicator.result.CoveredScope;
import eu.openaire.observatory.indicator.result.IndicatorDataPoint;
import eu.openaire.observatory.indicator.result.IndicatorResult;
import eu.openaire.observatory.indicator.result.QueryExecutionMetadata;
import eu.openaire.observatory.indicator.survey.SurveyStatsToolQueryException;
import eu.openaire.observatory.indicator.validation.ActorContext;
import io.micrometer.core.instrument.MeterRegistry;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.ObjectProvider;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static eu.openaire.observatory.indicator.preset.statistics.StatisticsKind.ACROSS_COUNTRIES;
import static eu.openaire.observatory.indicator.preset.statistics.StatisticsKind.WHOLE_SCOPE;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class PresetStatisticsServiceTest {

    private static final IndicatorDefinitionCatalog DEFINITIONS = new IndicatorDefinitionCatalog();
    private static final IndicatorPresetCatalog PRESETS = new IndicatorPresetCatalog(DEFINITIONS);
    private static final ActorContext ACTOR = level -> true;
    private static final List<AggregationType> AVG_MAX = List.of(AggregationType.AVG, AggregationType.MAX);
    private static final CoveredScope FORTY_ONE = new CoveredScope("41 countries", 41);
    /** The whole-scope value the mock returns: not the sum of the countries' 10 + 20 + 60, as when they overlap. */
    private static final long WHOLE_SCOPE_VALUE = 75L;

    private final IndicatorQueryService queryService = mock(IndicatorQueryService.class);

    /** Runs the per-country query on the calling thread with no cap. */
    private PresetStatisticsService service() {
        return capped(Runnable::run, new Semaphore(Integer.MAX_VALUE), Duration.ZERO);
    }

    private PresetStatisticsService capped(java.util.concurrent.Executor executor, Semaphore slots, Duration slotWait) {
        return new PresetStatisticsService(new CatalogIndicatorDefinitionLookup(DEFINITIONS), queryService,
            new PresetValueLabeler(), executor, slots, slotWait);
    }

    private static PresetStatisticsScope scope(CountryScope countryScope, List<AggregationType> aggregations,
                                               boolean wholeScope) {
        return new PresetStatisticsScope(countryScope, 2021, 2023, aggregations, wholeScope);
    }

    private static final PresetStatisticsScope SELECTED_AVG_MAX_WHOLE = scope(CountryScope.SELECTED_COUNTRIES, AVG_MAX, true);

    /** Answers a query grouped by country with GR, FR and DE in 2023, and any other with one 2023 value. */
    private void answer() {
        when(queryService.execute(any(), any())).thenAnswer(invocation -> result(invocation.getArgument(0)));
    }

    private static IndicatorResult result(IndicatorQuery query) {
        List<IndicatorDataPoint> data = new ArrayList<>();
        if (groupsByCountry(query)) {
            Map<String, Long> values = Map.of("GR", 10L, "FR", 20L, "DE", 60L);
            values.forEach((country, value) -> data.add(new IndicatorDataPoint(Map.of("period", "2023", "country", country), value)));
        } else {
            data.add(new IndicatorDataPoint(Map.of("period", "2023"), WHOLE_SCOPE_VALUE));
        }
        return new IndicatorResult(null, List.of(), data, new QueryExecutionMetadata(Instant.EPOCH, false, FORTY_ONE));
    }

    private static boolean groupsByCountry(IndicatorQuery query) {
        return query.groupBy().contains(IndicatorCodes.COUNTRY_DIMENSION);
    }

    private List<IndicatorQuery> executedQueries(int count) {
        var captor = ArgumentCaptor.forClass(IndicatorQuery.class);
        verify(queryService, times(count)).execute(captor.capture(), any());
        return captor.getAllValues();
    }

    // --- the two queries --------------------------------------------------------------------------

    @Test
    void theAllCountriesQueryDropsTheCountryFilterAndGroupsByCountry() {
        IndicatorPreset preset = PRESETS.get("oa-3");
        IndicatorQuery cell = preset.toCellQuery(DEFINITIONS.get(preset.indicatorCode()), CountryScope.SELECTED_COUNTRIES, 2021, 2023);

        IndicatorQuery allCountries = PresetStatisticsService.allCountriesQuery(cell, java.util.Set.of());

        assertThat(cell.filters()).noneMatch(f -> f.dimension().equals(IndicatorCodes.COUNTRY_DIMENSION));
        assertThat(allCountries.filters()).isEqualTo(cell.filters());
        assertThat(allCountries.groupBy()).containsOnlyOnce(IndicatorCodes.COUNTRY_DIMENSION);
        assertThat(allCountries.aggregation()).isNull();
        assertThat(allCountries.seriesAggregations()).isEmpty();
        assertThat(allCountries.timeSeries()).isEqualTo(cell.timeSeries());
    }

    @Test
    void theWholeScopeQueryDropsCountryAndRunsTheIndicatorsRollupAggregation() {
        Map<String, AggregationType> expected = new LinkedHashMap<>();
        expected.put("oa-1", null); // OpenAIRE: the default, deduplicated by the provider
        expected.put("inv-1", AggregationType.SUM);
        expected.put("oa-2", AggregationType.SHARE_TRUE);
        expected.put("osp-5", AggregationType.WEIGHTED_SHARE_TRUE);
        expected.forEach((id, aggregation) -> {
            IndicatorPreset preset = PRESETS.get(id);
            var queried = DEFINITIONS.get(preset.indicatorCodeAt(CountryScope.SELECTED_COUNTRIES,
                eu.openaire.observatory.indicator.preset.view.TimeScope.TIME_RANGE));
            IndicatorQuery cell = preset.toCellQuery(queried, CountryScope.SELECTED_COUNTRIES, 2021, 2023);

            IndicatorQuery whole = PresetStatisticsService.wholeScopeQuery(cell, queried);

            assertThat(whole.aggregation()).as(id).isEqualTo(aggregation);
            assertThat(whole.groupBy()).as(id).doesNotContain(IndicatorCodes.COUNTRY_DIMENSION);
            assertThat(whole.filters()).as(id).noneMatch(f -> f.dimension().equals(IndicatorCodes.COUNTRY_DIMENSION));
            assertThat(whole.filters()).as(id).isEqualTo(cell.filters());
            assertThat(whole.seriesAggregations()).as(id).isEmpty();
        });
    }

    @Test
    void theWholeScopeQueryKeepsEveryOtherBreakdownOfTheCell() {
        IndicatorPreset preset = PRESETS.get("od-8");
        var queried = DEFINITIONS.get(preset.indicatorCode());
        IndicatorQuery cell = preset.toCellQuery(queried, CountryScope.ALL_COUNTRIES, 2019, 2023);

        assertThat(PresetStatisticsService.wholeScopeQuery(cell, queried).groupBy())
            .containsExactly("accessStatus", "classification");
        assertThat(PresetStatisticsService.allCountriesQuery(cell, java.util.Set.of("classification")).groupBy())
            .containsExactly("accessStatus", "country");
    }

    // --- computing ----------------------------------------------------------------------------------

    @Test
    void computesTheStatisticsAcrossCountriesAndTheWholeScopeValueWithTheirNotes() {
        answer();

        PresetStatistics statistics = service().compute(PRESETS.get("inv-1"), SELECTED_AVG_MAX_WHOLE, ACTOR);

        assertThat(executedQueries(2)).allSatisfy(query ->
            assertThat(query.filters()).noneMatch(f -> f.dimension().equals(IndicatorCodes.COUNTRY_DIMENSION)));
        assertThat(statistics.block(ACROSS_COUNTRIES).orElseThrow().data()).extracting(IndicatorDataPoint::value).containsExactly(30.0, 60L);
        assertThat(statistics.block(ACROSS_COUNTRIES).orElseThrow().data().get(0).memberCount()).isEqualTo(3);
        assertThat(statistics.block(ACROSS_COUNTRIES).orElseThrow().data().get(1).extremeMember()).isEqualTo("DE");
        assertThat(statistics.block(ACROSS_COUNTRIES).orElseThrow().format()).isEqualTo(IndicatorFormat.CURRENCY);
        assertThat(statistics.block(ACROSS_COUNTRIES).orElseThrow().note().method()).isEqualTo(StatisticsMethod.ACROSS_COUNTRIES);
        assertThat(statistics.block(ACROSS_COUNTRIES).orElseThrow().note().weighting()).isEqualTo(StatisticsMethod.Weighting.UNWEIGHTED);
        assertThat(statistics.block(ACROSS_COUNTRIES).orElseThrow().note().members()).isEqualTo(FORTY_ONE);
        assertThat(statistics.block(ACROSS_COUNTRIES).orElseThrow().note().median()).isNull();
        assertThat(statistics.block(ACROSS_COUNTRIES).orElseThrow().note().text()).contains("the value over the whole scope does");

        assertThat(statistics.block(WHOLE_SCOPE).orElseThrow().data()).extracting(IndicatorDataPoint::value).containsExactly(WHOLE_SCOPE_VALUE);
        assertThat(statistics.block(WHOLE_SCOPE).orElseThrow().format()).isEqualTo(IndicatorFormat.CURRENCY);
        assertThat(statistics.block(WHOLE_SCOPE).orElseThrow().note().method()).isEqualTo(StatisticsMethod.RESPONDENT_SUM);
        assertThat(statistics.block(WHOLE_SCOPE).orElseThrow().note().weighting()).isEqualTo(StatisticsMethod.Weighting.SUMMED);
        assertThat(statistics.block(WHOLE_SCOPE).orElseThrow().note().text()).contains("41 countries");
        assertThat(statistics.statistics()).extracting(StatisticsBlock::kind).containsExactly(ACROSS_COUNTRIES, WHOLE_SCOPE);
    }

    @Test
    void eachBlockListsTheDimensionsKeyingItsPoints() {
        when(queryService.execute(any(), any())).thenAnswer(invocation -> {
            IndicatorQuery query = invocation.getArgument(0);
            List<String> dimensions = new ArrayList<>(query.groupBy());
            dimensions.add("period");
            return new IndicatorResult(null, dimensions, List.of(), new QueryExecutionMetadata(Instant.EPOCH, false, FORTY_ONE));
        });

        PresetStatistics statistics = service().compute(PRESETS.get("od-8"),
            new PresetStatisticsScope(CountryScope.ALL_COUNTRIES, 2019, 2023, List.of(AggregationType.AVG), true), ACTOR);

        assertThat(statistics.block(ACROSS_COUNTRIES).orElseThrow().dimensions())
            .containsExactly("accessStatus", "period", "aggregation");
        assertThat(statistics.block(WHOLE_SCOPE).orElseThrow().dimensions())
            .containsExactly("accessStatus", "classification", "period");
    }

    @Test
    void aYesNoIndicatorsWholeScopeValueIsAShareOfRespondents() {
        answer();

        PresetStatistics statistics = service().compute(PRESETS.get("oa-2"),
            scope(CountryScope.SELECTED_COUNTRIES, List.of(), true), ACTOR);

        assertThat(executedQueries(1).get(0).aggregation()).isEqualTo(AggregationType.SHARE_TRUE);
        assertThat(statistics.block(ACROSS_COUNTRIES)).isEmpty();
        assertThat(statistics.block(WHOLE_SCOPE).orElseThrow().format()).isEqualTo(IndicatorFormat.PERCENTAGE);
        assertThat(statistics.block(WHOLE_SCOPE).orElseThrow().note().method()).isEqualTo(StatisticsMethod.RESPONDENT_SHARE);
        assertThat(statistics.block(WHOLE_SCOPE).orElseThrow().note().text()).contains("counts as no");
    }

    @Test
    void runsOnlyTheRequestedPart() {
        answer();
        PresetStatistics aggregationsOnly = service().compute(PRESETS.get("inv-1"),
            scope(CountryScope.SELECTED_COUNTRIES, AVG_MAX, false), ACTOR);

        assertThat(aggregationsOnly.block(WHOLE_SCOPE)).isEmpty();
        assertThat(executedQueries(1)).allSatisfy(query -> assertThat(groupsByCountry(query)).isTrue());

        org.mockito.Mockito.reset(queryService);
        answer();
        PresetStatistics wholeScopeOnly = service().compute(PRESETS.get("inv-1"),
            scope(CountryScope.SELECTED_COUNTRIES, List.of(), true), ACTOR);

        assertThat(wholeScopeOnly.block(ACROSS_COUNTRIES)).isEmpty();
        assertThat(executedQueries(1)).allSatisfy(query -> assertThat(groupsByCountry(query)).isFalse());
    }

    @Test
    void theMedianNoteSaysHowItIsTaken() {
        answer();

        PresetStatistics statistics = service().compute(PRESETS.get("inv-1"),
            scope(CountryScope.SELECTED_COUNTRIES, List.of(AggregationType.MEDIAN), false), ACTOR);

        assertThat(statistics.block(ACROSS_COUNTRIES).orElseThrow().note().median()).isEqualTo(StatisticsNote.MedianMethod.MEAN_OF_TWO_MIDDLE_VALUES);
        assertThat(statistics.block(ACROSS_COUNTRIES).orElseThrow().note().text()).contains("mean of the two middle values");
    }

    @Test
    void skipsWhatTheSelectedCellCantComputeAndRunsNothingWhenThatIsEverything() {
        answer();

        // nm-2's all-countries single-year cell is the per-area matrix: a whole-scope value, no statistics
        PresetStatistics matrix = service().compute(PRESETS.get("nm-2"),
            new PresetStatisticsScope(CountryScope.ALL_COUNTRIES, 2023, 2023, List.of(AggregationType.AVG), true), ACTOR);
        assertThat(matrix.block(ACROSS_COUNTRIES)).isEmpty();
        assertThat(matrix.block(WHOLE_SCOPE)).isPresent();
        assertThat(executedQueries(1).get(0).groupBy()).containsExactly(IndicatorCodes.INITIATIVE_TYPE_DIMENSION);

        org.mockito.Mockito.reset(queryService);
        // its other cells count areas per country: statistics, no whole-scope value
        PresetStatistics areaCounts = service().compute(PRESETS.get("nm-2"),
            new PresetStatisticsScope(CountryScope.SELECTED_COUNTRIES, 2023, 2023, List.of(), true), ACTOR);
        assertThat(areaCounts.block(ACROSS_COUNTRIES)).isEmpty();
        assertThat(areaCounts.block(WHOLE_SCOPE)).isEmpty();
        verify(queryService, times(0)).execute(any(), any());
    }

    @Test
    void rejectsWhatNoViewOfThePresetComputes() {
        assertThatThrownBy(() -> service().compute(PRESETS.get("oa-2"),
                scope(CountryScope.ALL_COUNTRIES, List.of(AggregationType.AVG), false), ACTOR))
            .isInstanceOf(AllCountriesAggregationNotAllowedException.class)
            .hasMessageContaining("oa-2").hasMessageContaining("AVG");
        assertThatThrownBy(() -> service().compute(PRESETS.get("oa-1"),
                scope(CountryScope.ALL_COUNTRIES, List.of(AggregationType.AVG, AggregationType.SUM), false), ACTOR))
            .isInstanceOf(AllCountriesAggregationNotAllowedException.class)
            .hasMessageContaining("SUM");
        assertThatThrownBy(() -> service().compute(PRESETS.get("oa-7"),
                scope(CountryScope.ALL_COUNTRIES, List.of(), true), ACTOR))
            .isInstanceOf(WholeScopeNotAvailableException.class)
            .hasMessageContaining("oa-7");
    }

    @Test
    void rejectsARequestForNothingOrWithoutACountryScope() {
        assertThatThrownBy(() -> service().compute(PRESETS.get("inv-1"), scope(CountryScope.ALL_COUNTRIES, List.of(), false), ACTOR))
            .isInstanceOf(InvalidPresetScopeException.class)
            .hasMessageContaining("aggregations or wholeScope");
        assertThatThrownBy(() -> service().compute(PRESETS.get("inv-1"), scope(null, AVG_MAX, false), ACTOR))
            .isInstanceOf(InvalidPresetScopeException.class)
            .hasMessageContaining("countryScope");
        assertThatThrownBy(() -> service().compute(PRESETS.get("inv-1"),
                new PresetStatisticsScope(CountryScope.ALL_COUNTRIES, 2023, null, AVG_MAX, false), ACTOR))
            .isInstanceOf(InvalidPresetScopeException.class)
            .hasMessageContaining("yearTo");
    }

    // --- folded breakdowns ---------------------------------------------------------------------------

    /** Answers a query grouped by country with per-country rows for every status and document type, any other per status and type. */
    private void answerByStatusAndType(String statusDimension) {
        when(queryService.execute(any(), any())).thenAnswer(invocation -> {
            IndicatorQuery query = invocation.getArgument(0);
            List<IndicatorDataPoint> data = new ArrayList<>();
            for (String status : List.of("OA", "CLOSED")) {
                if (groupsByCountry(query)) {
                    data.add(row(statusDimension, status, "GR", "Dataset", 10L));
                    data.add(row(statusDimension, status, "GR", "Software", 5L));
                    data.add(row(statusDimension, status, "IT", "Dataset", 30L));
                    data.add(row(statusDimension, status, "IT", "Software", 15L));
                } else {
                    data.add(row(statusDimension, status, null, "Dataset", 100L));
                    data.add(row(statusDimension, status, null, "Software", 50L));
                }
            }
            return new IndicatorResult(null, List.of(), data, new QueryExecutionMetadata(Instant.EPOCH, false, FORTY_ONE));
        });
    }

    private static IndicatorDataPoint row(String statusDimension, String status, String country, String type, long value) {
        Map<String, Object> dimensions = new LinkedHashMap<>();
        dimensions.put(statusDimension, status);
        if (country != null) {
            dimensions.put(IndicatorCodes.COUNTRY_DIMENSION, country);
        }
        dimensions.put(IndicatorCodes.CLASSIFICATION_DIMENSION, type);
        dimensions.put("period", "2023");
        return new IndicatorDataPoint(dimensions, value);
    }

    @Test
    void aDistributionPresetAveragesPerStatusWhileItsWholeScopeValueKeepsTheTypes() {
        answerByStatusAndType("accessStatus");

        PresetStatistics statistics = service().compute(PRESETS.get("od-8"),
            new PresetStatisticsScope(CountryScope.ALL_COUNTRIES, 2019, 2023, List.of(AggregationType.AVG), true), ACTOR);

        assertThat(executedQueries(2)).extracting(IndicatorQuery::groupBy).containsExactlyInAnyOrder(
            List.of("accessStatus", "classification"), List.of("accessStatus", "country"));
        assertThat(statistics.block(ACROSS_COUNTRIES).orElseThrow().data())
            .extracting(point -> point.dimensions().get("accessStatus"), IndicatorDataPoint::value)
            .containsExactlyInAnyOrder(tuple("OA", 30.0), tuple("CLOSED", 30.0));
        assertThat(statistics.block(ACROSS_COUNTRIES).orElseThrow().data()).allSatisfy(point ->
            assertThat(point.dimensions()).doesNotContainKey("classification"));
        assertThat(statistics.block(ACROSS_COUNTRIES).orElseThrow().note().foldedDimensions()).containsExactly("classification");
        assertThat(statistics.block(ACROSS_COUNTRIES).orElseThrow().note().text()).contains("added up over classification");
        assertThat(statistics.block(WHOLE_SCOPE).orElseThrow().data()).hasSize(4).allSatisfy(point ->
            assertThat(point.dimensions()).containsKey("classification"));
        assertThat(statistics.block(WHOLE_SCOPE).orElseThrow().note().method()).isEqualTo(StatisticsMethod.DEDUPLICATED_SCOPE);
    }

    @Test
    void theOpenAccessDistributionSumsTheDocumentTypesOfEachCountryBeforeAveraging() {
        answerByStatusAndType("oaLicenseStatus");

        PresetStatistics statistics = service().compute(PRESETS.get("oa-9"),
            new PresetStatisticsScope(CountryScope.SELECTED_COUNTRIES, 2023, 2023, List.of(AggregationType.AVG), false), ACTOR);

        assertThat(statistics.block(ACROSS_COUNTRIES).orElseThrow().data())
            .extracting(point -> point.dimensions().get("oaLicenseStatus"), IndicatorDataPoint::value, IndicatorDataPoint::memberCount)
            .containsExactlyInAnyOrder(tuple("OA", 30.0, 2), tuple("CLOSED", 30.0, 2));
    }

    // --- failures -------------------------------------------------------------------------------------

    @Test
    void aFailingPerCountryQueryFailsTheRequestWithItsException() {
        when(queryService.execute(any(), any())).thenAnswer(invocation -> {
            IndicatorQuery query = invocation.getArgument(0);
            if (groupsByCountry(query)) {
                throw new SurveyStatsToolQueryException("stats-tool unavailable");
            }
            return result(query);
        });

        assertThatThrownBy(() -> service().compute(PRESETS.get("inv-1"), SELECTED_AVG_MAX_WHOLE, ACTOR))
            .isInstanceOf(SurveyStatsToolQueryException.class)
            .hasMessage("stats-tool unavailable");
    }

    @Test
    void aFailingWholeScopeQueryFailsTheRequestWithItsException() {
        when(queryService.execute(any(), any())).thenAnswer(invocation -> {
            IndicatorQuery query = invocation.getArgument(0);
            if (!groupsByCountry(query)) {
                throw new IllegalStateException("bug");
            }
            return result(query);
        });

        assertThatThrownBy(() -> service().compute(PRESETS.get("inv-1"), SELECTED_AVG_MAX_WHOLE, ACTOR))
            .isInstanceOf(IllegalStateException.class)
            .hasMessage("bug");
    }

    // --- capacity -------------------------------------------------------------------------------------

    @Test
    void perCountryQueriesTakeTheSlotsWhileWholeScopeQueriesRunOnTheCallersThread() throws Exception {
        CountDownLatch firstPerCountryIn = new CountDownLatch(1);
        CountDownLatch wholeScopeDone = new CountDownLatch(2);
        CountDownLatch releaseFirst = new CountDownLatch(1);
        AtomicInteger perCountryEntered = new AtomicInteger();
        when(queryService.execute(any(), any())).thenAnswer(invocation -> {
            IndicatorQuery query = invocation.getArgument(0);
            if (groupsByCountry(query)) {
                if (perCountryEntered.incrementAndGet() == 1) {
                    firstPerCountryIn.countDown();
                    assertThat(releaseFirst.await(5, TimeUnit.SECONDS)).isTrue();
                }
            } else {
                wholeScopeDone.countDown();
            }
            return result(query);
        });
        Semaphore slots = new Semaphore(1, true);
        ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();
        try {
            PresetStatisticsService service = capped(executor, slots, Duration.ofSeconds(5));
            CompletableFuture<PresetStatistics> first = CompletableFuture.supplyAsync(
                () -> service.compute(PRESETS.get("inv-1"), SELECTED_AVG_MAX_WHOLE, ACTOR), executor);
            assertThat(firstPerCountryIn.await(5, TimeUnit.SECONDS)).isTrue();
            CompletableFuture<PresetStatistics> second = CompletableFuture.supplyAsync(
                () -> service.compute(PRESETS.get("inv-1"), SELECTED_AVG_MAX_WHOLE, ACTOR), executor);

            assertThat(wholeScopeDone.await(5, TimeUnit.SECONDS)).as("both whole-scope queries ran, uncapped").isTrue();
            assertThat(perCountryEntered).hasValue(1);

            releaseFirst.countDown();
            assertThat(first.get(5, TimeUnit.SECONDS).block(ACROSS_COUNTRIES).orElseThrow().data()).extracting(IndicatorDataPoint::value)
                .containsExactly(30.0, 60L);
            assertThat(second.get(5, TimeUnit.SECONDS).block(ACROSS_COUNTRIES).orElseThrow().data()).extracting(IndicatorDataPoint::value)
                .containsExactly(30.0, 60L);
            assertThat(perCountryEntered).hasValue(2);
            assertThat(slots.availablePermits()).isEqualTo(1);
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void theRequestFailsWhenNoSlotFreesUpInTime() {
        answer();
        ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();
        try {
            PresetStatisticsService service = capped(executor, new Semaphore(0), Duration.ofMillis(50));

            assertThatThrownBy(() -> service.compute(PRESETS.get("inv-1"), SELECTED_AVG_MAX_WHOLE, ACTOR))
                .isInstanceOf(AllCountriesQueryBusyException.class);
            assertThat(executedQueries(1)).as("only the whole-scope query ran")
                .allSatisfy(query -> assertThat(groupsByCountry(query)).isFalse());
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void aFailingPerCountryQueryGivesItsSlotBack() {
        when(queryService.execute(any(), any())).thenAnswer(invocation -> {
            IndicatorQuery query = invocation.getArgument(0);
            if (groupsByCountry(query)) {
                throw new OpenAireQueryException("stats-tool unavailable");
            }
            return result(query);
        });
        Semaphore slots = new Semaphore(2, true);
        ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();
        try {
            assertThatThrownBy(() -> capped(executor, slots, Duration.ofSeconds(5))
                    .compute(PRESETS.get("inv-1"), SELECTED_AVG_MAX_WHOLE, ACTOR))
                .isInstanceOf(OpenAireQueryException.class);
            assertThat(slots.availablePermits()).isEqualTo(2);
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void aPerCountryQueryWhoseRequestFailedWhileItWaitedGivesItsSlotBackWithoutRunning() throws Exception {
        when(queryService.execute(any(), any())).thenAnswer(invocation -> {
            IndicatorQuery query = invocation.getArgument(0);
            if (!groupsByCountry(query)) {
                throw new OpenAireQueryException("stats-tool unavailable");
            }
            return result(query);
        });
        Semaphore slots = new Semaphore(1, true);
        slots.acquire(); // held elsewhere: the per-country task waits
        ExecutorService executor = Executors.newSingleThreadExecutor();
        try {
            assertThatThrownBy(() -> capped(executor, slots, Duration.ofSeconds(5))
                    .compute(PRESETS.get("inv-1"), SELECTED_AVG_MAX_WHOLE, ACTOR))
                .isInstanceOf(OpenAireQueryException.class);

            slots.release(); // the waiting task now gets the slot, after its request has failed
            executor.shutdown();
            assertThat(executor.awaitTermination(5, TimeUnit.SECONDS)).isTrue();

            assertThat(slots.availablePermits()).isEqualTo(1);
            assertThat(executedQueries(1)).as("the per-country query never ran")
                .allSatisfy(query -> assertThat(groupsByCountry(query)).isFalse());
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void computingSequentiallyTakesNoSlot() {
        answer();

        PresetStatistics statistics = capped(Runnable::run, new Semaphore(0), Duration.ofMillis(1))
            .computeSequentially(PRESETS.get("inv-1"), SELECTED_AVG_MAX_WHOLE, ACTOR);

        assertThat(statistics.block(ACROSS_COUNTRIES).orElseThrow().data()).hasSize(2);
        assertThat(statistics.block(WHOLE_SCOPE).orElseThrow().data()).hasSize(1);
    }

    @Test
    @SuppressWarnings("unchecked")
    void theConfiguredServiceRunsThePerCountryQueryOnAVirtualThread() {
        AtomicBoolean virtual = new AtomicBoolean();
        when(queryService.execute(any(), any())).thenAnswer(invocation -> {
            IndicatorQuery query = invocation.getArgument(0);
            if (groupsByCountry(query)) {
                virtual.set(Thread.currentThread().isVirtual());
            }
            return result(query);
        });
        PresetStatisticsService service = new PresetStatisticsService(new CatalogIndicatorDefinitionLookup(DEFINITIONS),
            queryService, new PresetValueLabeler(), 8, Duration.ofSeconds(5), mock(ObjectProvider.class));
        try {
            service.compute(PRESETS.get("inv-1"), SELECTED_AVG_MAX_WHOLE, ACTOR);

            assertThat(virtual).isTrue();
        } finally {
            service.shutdown();
        }
    }

    @Test
    @SuppressWarnings("unchecked")
    void timesEachPart() {
        answer();
        var registry = new io.micrometer.core.instrument.simple.SimpleMeterRegistry();
        ObjectProvider<MeterRegistry> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(registry);
        PresetStatisticsService service = new PresetStatisticsService(new CatalogIndicatorDefinitionLookup(DEFINITIONS),
            queryService, new PresetValueLabeler(), 8, Duration.ofSeconds(5), provider);
        try {
            service.compute(PRESETS.get("inv-1"), SELECTED_AVG_MAX_WHOLE, ACTOR);

            assertThat(registry.get("indicator.preset.statistics").tag("part", "acrossCountries").timer().count()).isEqualTo(1);
            assertThat(registry.get("indicator.preset.statistics").tag("part", "wholeScope").timer().count()).isEqualTo(1);
        } finally {
            service.shutdown();
        }
    }
}
