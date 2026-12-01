package eu.openaire.observatory.indicator.preset;

import eu.openaire.observatory.indicator.CatalogIndicatorDefinitionLookup;
import eu.openaire.observatory.indicator.IndicatorDefinitionCatalog;
import eu.openaire.observatory.indicator.IndicatorQueryService;
import eu.openaire.observatory.indicator.openaire.OpenAireQueryException;
import eu.openaire.observatory.indicator.survey.SurveyStatsToolQueryException;
import eu.openaire.observatory.indicator.model.AggregationType;
import eu.openaire.observatory.indicator.model.IndicatorCodes;
import eu.openaire.observatory.indicator.model.SeriesAggregationType;
import eu.openaire.observatory.indicator.query.IndicatorFilter;
import eu.openaire.observatory.indicator.query.IndicatorQuery;
import eu.openaire.observatory.indicator.result.IndicatorDataPoint;
import eu.openaire.observatory.indicator.result.IndicatorResult;
import eu.openaire.observatory.indicator.validation.ActorContext;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class PresetQueryServiceAllCountriesTest {

    private static final IndicatorDefinitionCatalog DEFINITIONS = new IndicatorDefinitionCatalog();
    private static final IndicatorPresetCatalog PRESETS = new IndicatorPresetCatalog(DEFINITIONS);
    private static final ActorContext ACTOR = level -> true;
    private static final List<AggregationType> AVG_MAX = List.of(AggregationType.AVG, AggregationType.MAX);

    private final IndicatorQueryService queryService = mock(IndicatorQueryService.class);
    private final PresetQueryService queries = new PresetQueryService(
        new CatalogIndicatorDefinitionLookup(DEFINITIONS), null, queryService, new PresetValueLabeler());

    /** Answers a query with one 2023 value per country: the filtered countries, or GR, FR and DE without a filter. */
    private void answerPerCountry() {
        when(queryService.execute(any(), any())).thenAnswer(invocation -> perCountryResult(invocation.getArgument(0)));
    }

    private static IndicatorResult perCountryResult(IndicatorQuery query) {
        List<?> countries = query.filters().stream()
            .filter(filter -> filter.dimension().equals(IndicatorCodes.COUNTRY_DIMENSION))
            .findFirst().map(IndicatorFilter::values).orElse(List.of("GR", "FR", "DE"));
        Map<String, Long> values = Map.of("GR", 10L, "FR", 20L, "DE", 60L);
        List<IndicatorDataPoint> data = countries.stream()
            .map(country -> new IndicatorDataPoint(
                Map.of("period", "2023", "country", country), values.get(country.toString())))
            .toList();
        return new IndicatorResult(null, List.of("period", "country"), data, null);
    }

    @Test
    void theAllCountriesQueryDropsTheCountryFilterAndGroupsByCountry() {
        IndicatorQuery selected = queries.toIndicatorQuery(PRESETS.get("oa-3"),
            new PresetScope(List.of("GR", "FR"), 2021, 2023, List.of(SeriesAggregationType.AVG)));

        IndicatorQuery allCountries = PresetQueryService.allCountriesQuery(selected);

        assertThat(allCountries.indicatorCode()).isEqualTo(selected.indicatorCode());
        assertThat(allCountries.filters()).noneMatch(f -> f.dimension().equals(IndicatorCodes.COUNTRY_DIMENSION));
        assertThat(allCountries.filters()).hasSize(selected.filters().size() - 1);
        assertThat(allCountries.groupBy()).containsOnlyOnce(IndicatorCodes.COUNTRY_DIMENSION);
        assertThat(allCountries.aggregation()).isNull();
        assertThat(allCountries.seriesAggregations()).isEmpty();
        assertThat(allCountries.timeSeries()).isEqualTo(selected.timeSeries());
    }

    @Test
    void reusesThePresetsOwnResultWhenItAlreadyHoldsEveryCountry() {
        answerPerCountry();

        IndicatorResult result = queries.run(PRESETS.get("inv-1"),
            new PresetScope(List.of(), 2021, 2023, List.of(SeriesAggregationType.AVG), AVG_MAX), ACTOR);

        verify(queryService, times(1)).execute(any(), any());
        assertThat(result.allCountries()).extracting(IndicatorDataPoint::value).containsExactly(30.0, 60L);
        assertThat(result.allCountries().get(1).extremeMember()).isEqualTo("DE");
    }

    @Test
    void aggregatesEveryCountryWhateverTheSelection() {
        answerPerCountry();

        IndicatorResult result = queries.run(PRESETS.get("inv-1"),
            new PresetScope(List.of("GR", "FR"), 2021, 2023, List.of(), AVG_MAX), ACTOR);

        var captor = ArgumentCaptor.forClass(IndicatorQuery.class);
        verify(queryService, times(2)).execute(captor.capture(), any());
        assertThat(captor.getAllValues())
            .filteredOn(q -> q.filters().stream().noneMatch(f -> f.dimension().equals(IndicatorCodes.COUNTRY_DIMENSION)))
            .hasSize(1);
        assertThat(result.data()).hasSize(2);
        assertThat(result.allCountries()).extracting(IndicatorDataPoint::value).containsExactly(30.0, 60L);
        assertThat(result.allCountries().get(0).memberCount()).isEqualTo(3);
    }

    @Test
    void runsTheAllCountriesQueryWhileTheMainOneRuns() throws Exception {
        CountDownLatch bothStarted = new CountDownLatch(2);
        when(queryService.execute(any(), any())).thenAnswer(invocation -> {
            bothStarted.countDown();
            assertThat(bothStarted.await(5, TimeUnit.SECONDS)).as("both queries running at once").isTrue();
            return perCountryResult(invocation.getArgument(0));
        });
        ExecutorService pool = Executors.newSingleThreadExecutor();
        try {
            PresetQueryService parallel = new PresetQueryService(
                new CatalogIndicatorDefinitionLookup(DEFINITIONS), null, queryService, new PresetValueLabeler(), pool);

            IndicatorResult result = parallel.run(PRESETS.get("inv-1"),
                new PresetScope(List.of("GR", "FR"), 2021, 2023, List.of(), AVG_MAX), ACTOR);

            assertThat(result.allCountries()).extracting(IndicatorDataPoint::value).containsExactly(30.0, 60L);
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void anAllCountriesQueryFailingUpstreamFailsTheRequestWithItsException() {
        when(queryService.execute(any(), any())).thenAnswer(invocation -> {
            IndicatorQuery query = invocation.getArgument(0);
            if (hasNoCountryFilter(query)) {
                throw new SurveyStatsToolQueryException("stats-tool unavailable");
            }
            return perCountryResult(query);
        });

        assertThatThrownBy(() -> queries.run(PRESETS.get("inv-1"),
                new PresetScope(List.of("GR", "FR"), 2021, 2023, List.of(), AVG_MAX), ACTOR))
            .isInstanceOf(SurveyStatsToolQueryException.class)
            .hasMessage("stats-tool unavailable");
    }

    @Test
    void anAllCountriesFailureThatIsNotUpstreamAlsoPropagates() {
        when(queryService.execute(any(), any())).thenAnswer(invocation -> {
            IndicatorQuery query = invocation.getArgument(0);
            if (hasNoCountryFilter(query)) {
                throw new IllegalStateException("bug");
            }
            return perCountryResult(query);
        });

        assertThatThrownBy(() -> queries.run(PRESETS.get("inv-1"),
                new PresetScope(List.of("GR", "FR"), 2021, 2023, List.of(), AVG_MAX), ACTOR))
            .isInstanceOf(IllegalStateException.class)
            .hasMessage("bug");
    }

    private static boolean hasNoCountryFilter(IndicatorQuery query) {
        return query.filters().stream().noneMatch(f -> f.dimension().equals(IndicatorCodes.COUNTRY_DIMENSION));
    }

    @Test
    void returnsNoAllCountriesSectionUnlessRequested() {
        answerPerCountry();

        IndicatorResult result = queries.run(PRESETS.get("inv-1"), PresetScope.of(List.of("GR"), 2021, 2023), ACTOR);

        verify(queryService, times(1)).execute(any(), any());
        assertThat(result.allCountries()).isNull();
    }

    @Test
    void skipsAListedAllCountriesAggregationOnACellThatCantComputeIt() {
        answerPerCountry();

        IndicatorResult result = queries.run(PRESETS.get("nm-2"),
            new PresetScope(List.of(), 2023, 2023, List.of(), List.of(AggregationType.AVG)), ACTOR);

        verify(queryService, times(1)).execute(any(), any());
        assertThat(result.allCountries()).isNull();
    }

    @Test
    void rejectsAnAllCountriesAggregationNotOnThePresetIndicatorsList() {
        assertThatThrownBy(() -> queries.toIndicatorQuery(PRESETS.get("oa-2"),
                new PresetScope(List.of(), 2021, 2023, List.of(), List.of(AggregationType.AVG))))
            .isInstanceOf(AllCountriesAggregationNotAllowedException.class)
            .hasMessageContaining("oa-2")
            .hasMessageContaining("AVG");
    }

    @Test
    void skipsAListedSeriesAggregationOnACellThatCantComputeIt() {
        answerPerCountry();

        queries.run(PRESETS.get("oa-2"),
            new PresetScope(List.of("GR"), 2021, 2023, List.of(SeriesAggregationType.AVG)), ACTOR);

        var captor = ArgumentCaptor.forClass(IndicatorQuery.class);
        verify(queryService).execute(captor.capture(), any());
        assertThat(captor.getValue().seriesAggregations()).isEmpty();
    }

    @Test
    void applicableScopeKeepsOnlyTheAllCountriesAggregationsTheViewAllows() {
        PresetScope requested = new PresetScope(List.of(), 2023, 2023, List.of(), AVG_MAX);

        assertThat(queries.applicableScope(PRESETS.get("nm-2"), requested).allCountriesAggregations()).isEmpty();
        assertThat(queries.applicableScope(PRESETS.get("inv-1"), requested).allCountriesAggregations()).isEqualTo(AVG_MAX);
    }

    @Test
    void everyAllCountriesAggregationNotOnThePresetIndicatorsListIsRejected() {
        for (AggregationType aggregation : List.of(AggregationType.AVG, AggregationType.MEDIAN, AggregationType.MIN,
                AggregationType.MAX, AggregationType.SUM)) {
            assertThatThrownBy(() -> queries.toIndicatorQuery(PRESETS.get("oa-2"),
                    new PresetScope(List.of(), 2021, 2023, List.of(), List.of(aggregation))))
                .as(aggregation.name())
                .isInstanceOf(AllCountriesAggregationNotAllowedException.class)
                .hasMessageContaining(aggregation.name());
        }
        assertThatThrownBy(() -> queries.toIndicatorQuery(PRESETS.get("oa-1"),
                new PresetScope(List.of(), 2021, 2023, List.of(), List.of(AggregationType.AVG, AggregationType.SUM))))
            .isInstanceOf(AllCountriesAggregationNotAllowedException.class)
            .hasMessageContaining("SUM");
    }

    /**
     * Answers a query grouped by country with per-country rows for every status and document type, and any other
     * query with one row per status and document type.
     */
    private void answerByStatusAndType(String statusDimension) {
        when(queryService.execute(any(), any())).thenAnswer(invocation -> {
            IndicatorQuery query = invocation.getArgument(0);
            List<IndicatorDataPoint> data = new java.util.ArrayList<>();
            for (String status : List.of("OA", "CLOSED")) {
                if (query.groupBy().contains(IndicatorCodes.COUNTRY_DIMENSION)) {
                    data.add(row(statusDimension, status, "GR", "Dataset", 10L));
                    data.add(row(statusDimension, status, "GR", "Software", 5L));
                    data.add(row(statusDimension, status, "IT", "Dataset", 30L));
                    data.add(row(statusDimension, status, "IT", "Software", 15L));
                } else {
                    data.add(row(statusDimension, status, null, "Dataset", 100L));
                    data.add(row(statusDimension, status, null, "Software", 50L));
                }
            }
            return new IndicatorResult(null, List.of(), data, null);
        });
    }

    private static IndicatorDataPoint row(String statusDimension, String status, String country, String type, long value) {
        Map<String, Object> dimensions = new java.util.LinkedHashMap<>();
        dimensions.put(statusDimension, status);
        if (country != null) {
            dimensions.put(IndicatorCodes.COUNTRY_DIMENSION, country);
        }
        dimensions.put(IndicatorCodes.CLASSIFICATION_DIMENSION, type);
        dimensions.put("period", "2023");
        return new IndicatorDataPoint(dimensions, value);
    }

    @Test
    void aDistributionPresetAveragesPerStatusWhileItsDataIsPerStatusAndType() {
        for (PresetScope scope : List.of(
                new PresetScope(List.of(), 2019, 2023, List.of(), List.of(AggregationType.AVG)),
                new PresetScope(List.of(), 2023, 2023, List.of(), List.of(AggregationType.AVG)))) {
            org.mockito.Mockito.reset(queryService);
            answerByStatusAndType("accessStatus");

            IndicatorResult result = queries.run(PRESETS.get("od-8"), scope, ACTOR);

            var captor = ArgumentCaptor.forClass(IndicatorQuery.class);
            verify(queryService, times(2)).execute(captor.capture(), any());
            assertThat(captor.getAllValues()).extracting(IndicatorQuery::groupBy).containsExactlyInAnyOrder(
                List.of("accessStatus", "classification"), List.of("accessStatus", "country"));
            assertThat(result.allCountries()).filteredOn(point -> "AVG".equals(point.dimensions().get("aggregation")))
                .extracting(point -> point.dimensions().get("accessStatus"), IndicatorDataPoint::value)
                .containsExactlyInAnyOrder(
                    org.assertj.core.groups.Tuple.tuple("OA", 30.0), org.assertj.core.groups.Tuple.tuple("CLOSED", 30.0));
            assertThat(result.allCountries()).hasSize(2)
                .allSatisfy(point -> assertThat(point.dimensions()).doesNotContainKey("classification"));
            assertThat(result.data()).allSatisfy(point -> assertThat(point.dimensions()).containsKey("classification"));
        }
    }

    @Test
    void theOpenAccessDistributionSumsTheDocumentTypesOfEachCountryBeforeAveraging() {
        answerByStatusAndType("oaLicenseStatus");

        IndicatorResult result = queries.run(PRESETS.get("oa-9"),
            new PresetScope(List.of("GR", "IT"), 2023, 2023, List.of(), List.of(AggregationType.AVG)), ACTOR);

        assertThat(result.allCountries())
            .extracting(point -> point.dimensions().get("oaLicenseStatus"), IndicatorDataPoint::value, IndicatorDataPoint::memberCount)
            .containsExactlyInAnyOrder(
                org.assertj.core.groups.Tuple.tuple("OA", 30.0, 2), org.assertj.core.groups.Tuple.tuple("CLOSED", 30.0, 2));
    }

    @Test
    void compileValidatesTheStatisticsQueryWithoutTheFoldedDimension() {
        var validator = mock(eu.openaire.observatory.indicator.validation.IndicatorQueryValidator.class);
        var compiling = new PresetQueryService(
            new CatalogIndicatorDefinitionLookup(DEFINITIONS), validator, queryService, new PresetValueLabeler());

        compiling.compile(PRESETS.get("od-8"),
            new PresetScope(List.of(), 2019, 2023, List.of(), List.of(AggregationType.AVG)), ACTOR);

        var captor = ArgumentCaptor.forClass(IndicatorQuery.class);
        verify(validator, times(2)).compile(captor.capture(), any());
        assertThat(captor.getAllValues()).extracting(IndicatorQuery::groupBy).containsExactly(
            List.of("accessStatus", "classification"), List.of("accessStatus", "country"));
    }

    private static final PresetScope GR_FR_AVG_MAX = new PresetScope(List.of("GR", "FR"), 2021, 2023, List.of(), AVG_MAX);

    private PresetQueryService capped(ExecutorService executor, Semaphore slots, Duration slotWait) {
        return new PresetQueryService(new CatalogIndicatorDefinitionLookup(DEFINITIONS), null, queryService,
            new PresetValueLabeler(), executor, slots, slotWait);
    }

    @Test
    void noMoreAllCountriesQueriesRunAtOnceThanThereAreSlots() throws Exception {
        CountDownLatch firstAllCountriesIn = new CountDownLatch(1);
        CountDownLatch mainQueriesDone = new CountDownLatch(2);
        CountDownLatch releaseFirst = new CountDownLatch(1);
        AtomicInteger allCountriesEntered = new AtomicInteger();
        when(queryService.execute(any(), any())).thenAnswer(invocation -> {
            IndicatorQuery query = invocation.getArgument(0);
            if (hasNoCountryFilter(query)) {
                if (allCountriesEntered.incrementAndGet() == 1) {
                    firstAllCountriesIn.countDown();
                    assertThat(releaseFirst.await(5, TimeUnit.SECONDS)).isTrue();
                }
            } else {
                mainQueriesDone.countDown();
            }
            return perCountryResult(query);
        });
        Semaphore slots = new Semaphore(1, true);
        ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();
        try {
            PresetQueryService service = capped(executor, slots, Duration.ofSeconds(5));
            CompletableFuture<IndicatorResult> first = CompletableFuture.supplyAsync(
                () -> service.run(PRESETS.get("inv-1"), GR_FR_AVG_MAX, ACTOR), executor);
            assertThat(firstAllCountriesIn.await(5, TimeUnit.SECONDS)).isTrue();
            CompletableFuture<IndicatorResult> second = CompletableFuture.supplyAsync(
                () -> service.run(PRESETS.get("inv-1"), GR_FR_AVG_MAX, ACTOR), executor);

            assertThat(mainQueriesDone.await(5, TimeUnit.SECONDS)).as("both main queries ran").isTrue();
            assertThat(allCountriesEntered).hasValue(1);

            releaseFirst.countDown();
            assertThat(first.get(5, TimeUnit.SECONDS).allCountries()).extracting(IndicatorDataPoint::value)
                .containsExactly(30.0, 60L);
            assertThat(second.get(5, TimeUnit.SECONDS).allCountries()).extracting(IndicatorDataPoint::value)
                .containsExactly(30.0, 60L);
            assertThat(allCountriesEntered).hasValue(2);
            assertThat(slots.availablePermits()).isEqualTo(1);
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void theMainQueryRunsWhileTheAllCountriesQueryWaitsAndTheRequestFailsWhenNoSlotFreesUp() {
        answerPerCountry();
        ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();
        try {
            PresetQueryService service = capped(executor, new Semaphore(0), Duration.ofMillis(50));

            assertThatThrownBy(() -> service.run(PRESETS.get("inv-1"), GR_FR_AVG_MAX, ACTOR))
                .isInstanceOf(AllCountriesQueryBusyException.class);

            var captor = ArgumentCaptor.forClass(IndicatorQuery.class);
            verify(queryService, times(1)).execute(captor.capture(), any());
            assertThat(hasNoCountryFilter(captor.getValue())).as("only the main query ran").isFalse();
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void aFailingAllCountriesQueryGivesItsSlotBack() {
        when(queryService.execute(any(), any())).thenAnswer(invocation -> {
            IndicatorQuery query = invocation.getArgument(0);
            if (hasNoCountryFilter(query)) {
                throw new OpenAireQueryException("stats-tool unavailable");
            }
            return perCountryResult(query);
        });
        Semaphore slots = new Semaphore(2, true);
        ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();
        try {
            PresetQueryService service = capped(executor, slots, Duration.ofSeconds(5));

            assertThatThrownBy(() -> service.run(PRESETS.get("inv-1"), GR_FR_AVG_MAX, ACTOR))
                .isInstanceOf(OpenAireQueryException.class);
            assertThat(slots.availablePermits()).isEqualTo(2);
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void theConfiguredServiceRunsTheAllCountriesQueryOnAVirtualThread() {
        AtomicBoolean virtual = new AtomicBoolean();
        when(queryService.execute(any(), any())).thenAnswer(invocation -> {
            IndicatorQuery query = invocation.getArgument(0);
            if (hasNoCountryFilter(query)) {
                virtual.set(Thread.currentThread().isVirtual());
            }
            return perCountryResult(query);
        });
        PresetQueryService service = new PresetQueryService(new CatalogIndicatorDefinitionLookup(DEFINITIONS), null,
            queryService, new PresetValueLabeler(), 8, Duration.ofSeconds(5));
        try {
            service.run(PRESETS.get("inv-1"), GR_FR_AVG_MAX, ACTOR);

            assertThat(virtual).isTrue();
        } finally {
            service.shutdown();
        }
    }
}
