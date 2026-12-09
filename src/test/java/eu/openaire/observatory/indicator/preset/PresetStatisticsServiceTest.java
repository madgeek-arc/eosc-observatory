package eu.openaire.observatory.indicator.preset;

import eu.openaire.observatory.indicator.CatalogIndicatorDefinitionLookup;
import eu.openaire.observatory.indicator.IndicatorDefinitionCatalog;
import eu.openaire.observatory.indicator.IndicatorQueryService;
import eu.openaire.observatory.indicator.model.AggregationType;
import eu.openaire.observatory.indicator.model.IndicatorCodes;
import eu.openaire.observatory.indicator.model.IndicatorFormat;
import eu.openaire.observatory.indicator.openaire.OpenAireQueryException;
import eu.openaire.observatory.indicator.preset.statistics.PresetStatistics;
import eu.openaire.observatory.indicator.preset.statistics.StatisticsBasis;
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

    private static PresetStatisticsScope scope(List<AggregationType> aggregations, boolean wholeScope) {
        return new PresetStatisticsScope(2021, 2023, aggregations, wholeScope);
    }

    private static final PresetStatisticsScope AVG_MAX_WHOLE = scope(AVG_MAX, true);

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

        PresetStatistics statistics = service().compute(PRESETS.get("inv-1"), AVG_MAX_WHOLE, ACTOR);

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
            new PresetStatisticsScope(2019, 2023, List.of(AggregationType.AVG), true), ACTOR);

        assertThat(statistics.block(ACROSS_COUNTRIES).orElseThrow().dimensions())
            .containsExactly("accessStatus", "period", "aggregation");
        assertThat(statistics.block(WHOLE_SCOPE).orElseThrow().dimensions())
            .containsExactly("accessStatus", "classification", "period");
    }

    @Test
    void aYesNoIndicatorsWholeScopeValueIsAShareOfRespondents() {
        answer();

        PresetStatistics statistics = service().compute(PRESETS.get("oa-2"),
            scope(List.of(), true), ACTOR);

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
            scope(AVG_MAX, false), ACTOR);

        assertThat(aggregationsOnly.block(WHOLE_SCOPE)).isEmpty();
        assertThat(executedQueries(1)).allSatisfy(query -> assertThat(groupsByCountry(query)).isTrue());

        org.mockito.Mockito.reset(queryService);
        answer();
        PresetStatistics wholeScopeOnly = service().compute(PRESETS.get("inv-1"),
            scope(List.of(), true), ACTOR);

        assertThat(wholeScopeOnly.block(ACROSS_COUNTRIES)).isEmpty();
        assertThat(executedQueries(1)).allSatisfy(query -> assertThat(groupsByCountry(query)).isFalse());
    }

    @Test
    void theMedianNoteSaysHowItIsTaken() {
        answer();

        PresetStatistics statistics = service().compute(PRESETS.get("inv-1"),
            scope(List.of(AggregationType.MEDIAN), false), ACTOR);

        assertThat(statistics.block(ACROSS_COUNTRIES).orElseThrow().note().median()).isEqualTo(StatisticsNote.MedianMethod.MEAN_OF_TWO_MIDDLE_VALUES);
        assertThat(statistics.block(ACROSS_COUNTRIES).orElseThrow().note().text()).contains("mean of the two middle values");
    }

    @Test
    void takesTheStatisticsAcrossCountriesAndTheWholeScopeValueFromTheirOwnCells() {
        answer();

        // nm-2, single year: the per-country cell counts areas per country, the all-countries cell is the
        // per-area matrix with a share of respondents over the whole scope
        PresetStatistics statistics = service().compute(PRESETS.get("nm-2"),
            new PresetStatisticsScope(2023, 2023, List.of(AggregationType.AVG), true), ACTOR);

        assertThat(statistics.statistics()).extracting(StatisticsBlock::kind).containsExactly(ACROSS_COUNTRIES, WHOLE_SCOPE);
        assertThat(executedQueries(2)).extracting(IndicatorQuery::indicatorCode, IndicatorQuery::groupBy)
            .containsExactlyInAnyOrder(
                tuple(PRESETS.get("nm-2").indicatorCode(), List.of(IndicatorCodes.COUNTRY_DIMENSION)),
                tuple(PRESETS.get("nm-2").indicatorCodeAt(CountryScope.ALL_COUNTRIES,
                    eu.openaire.observatory.indicator.preset.view.TimeScope.SINGLE_YEAR),
                    List.of(IndicatorCodes.INITIATIVE_TYPE_DIMENSION)));
    }

    @Test
    void skipsWhatTheCellsOfTheRequestedYearsCantComputeAndRunsNothingWhenThatIsEverything() {
        answer();

        // nm-2's all-countries time-range cell counts areas per country: no whole-scope value
        PresetStatistics statistics = service().compute(PRESETS.get("nm-2"),
            new PresetStatisticsScope(2021, 2023, List.of(), true), ACTOR);

        assertThat(statistics.statistics()).isEmpty();
        verify(queryService, times(0)).execute(any(), any());
    }

    @Test
    void rejectsWhatNoViewOfThePresetComputes() {
        assertThatThrownBy(() -> service().compute(PRESETS.get("oa-2"),
                scope(List.of(AggregationType.AVG), false), ACTOR))
            .isInstanceOf(AllCountriesAggregationNotAllowedException.class)
            .hasMessageContaining("oa-2").hasMessageContaining("AVG");
        assertThatThrownBy(() -> service().compute(PRESETS.get("oa-1"),
                scope(List.of(AggregationType.AVG, AggregationType.SUM), false), ACTOR))
            .isInstanceOf(AllCountriesAggregationNotAllowedException.class)
            .hasMessageContaining("SUM");
        assertThatThrownBy(() -> service().compute(PRESETS.get("oa-7"),
                scope(List.of(), true), ACTOR))
            .isInstanceOf(WholeScopeNotAvailableException.class)
            .hasMessageContaining("oa-7");
    }

    @Test
    void rejectsARequestForNothingOrWithoutYears() {
        assertThatThrownBy(() -> service().compute(PRESETS.get("inv-1"), scope(List.of(), false), ACTOR))
            .isInstanceOf(InvalidPresetScopeException.class)
            .hasMessageContaining("aggregations or wholeScope");
        assertThatThrownBy(() -> service().compute(PRESETS.get("inv-1"),
                new PresetStatisticsScope(2023, null, AVG_MAX, false), ACTOR))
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
            new PresetStatisticsScope(2019, 2023, List.of(AggregationType.AVG), true, StatisticsBasis.VALUE), ACTOR);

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
        assertThat(statistics.block(ACROSS_COUNTRIES).orElseThrow().format()).isEqualTo(IndicatorFormat.NUMBER);
        assertThat(statistics.block(ACROSS_COUNTRIES).orElseThrow().note().basis()).isEqualTo(StatisticsBasis.VALUE);
        assertThat(statistics.block(ACROSS_COUNTRIES).orElseThrow().note().shareOf()).isNull();
    }

    @Test
    void theOpenAccessDistributionSumsTheDocumentTypesOfEachCountryBeforeAveraging() {
        answerByStatusAndType("oaLicenseStatus");

        PresetStatistics statistics = service().compute(PRESETS.get("oa-9"),
            new PresetStatisticsScope(2023, 2023, List.of(AggregationType.AVG), false, StatisticsBasis.VALUE), ACTOR);

        assertThat(statistics.block(ACROSS_COUNTRIES).orElseThrow().data())
            .extracting(point -> point.dimensions().get("oaLicenseStatus"), IndicatorDataPoint::value, IndicatorDataPoint::memberCount)
            .containsExactlyInAnyOrder(tuple("OA", 30.0, 2), tuple("CLOSED", 30.0, 2));
    }

    // --- shares ---------------------------------------------------------------------------------------

    /** Answers oa-9's per-country query (GR 25 % OA, IT 60 % OA) and its whole-scope query (30 % of articles, 50 % of books). */
    private void answerOpenAccessDistribution() {
        when(queryService.execute(any(), any())).thenAnswer(invocation -> {
            IndicatorQuery query = invocation.getArgument(0);
            String status = "oaLicenseStatus";
            List<IndicatorDataPoint> data = groupsByCountry(query)
                ? List.of(
                    row(status, "OA", "GR", "Article", 1L), row(status, "OA", "GR", "Book", 0L),
                    row(status, "CLOSED", "GR", "Article", 3L),
                    row(status, "OA", "IT", "Article", 30L), row(status, "OA", "IT", "Book", 30L),
                    row(status, "CLOSED", "IT", "Article", 40L))
                : List.of(
                    row(status, "OA", null, "Article", 30L), row(status, "CLOSED", null, "Article", 70L),
                    row(status, "OA", null, "Book", 50L), row(status, "CLOSED", null, "Book", 50L));
            return new IndicatorResult(null, List.of(), data, new QueryExecutionMetadata(Instant.EPOCH, false, FORTY_ONE));
        });
    }

    @Test
    void aDistributionPresetDefaultsToEachCountrysSharesAndEuropesSharesPerType() {
        answerOpenAccessDistribution();

        PresetStatistics statistics = service().compute(PRESETS.get("oa-9"),
            new PresetStatisticsScope(2023, 2023, List.of(AggregationType.AVG, AggregationType.MAX), true), ACTOR);

        StatisticsBlock across = statistics.block(ACROSS_COUNTRIES).orElseThrow();
        assertThat(across.format()).isEqualTo(IndicatorFormat.PERCENTAGE);
        assertThat(across.note().basis()).isEqualTo(StatisticsBasis.SHARE);
        assertThat(across.note().shareOf()).isEqualTo("oaLicenseStatus");
        assertThat(across.note().text()).contains("share, in %, of its own total over oaLicenseStatus");
        assertThat(across.data())
            .extracting(point -> point.dimensions().get("oaLicenseStatus"), point -> point.dimensions().get("aggregation"),
                IndicatorDataPoint::value, IndicatorDataPoint::extremeMember)
            .containsExactlyInAnyOrder(
                tuple("OA", "AVG", 42.5, null), tuple("OA", "MAX", 60.0, "IT"),
                tuple("CLOSED", "AVG", 57.5, null), tuple("CLOSED", "MAX", 75.0, "GR"));

        StatisticsBlock whole = statistics.block(WHOLE_SCOPE).orElseThrow();
        assertThat(whole.format()).isEqualTo(IndicatorFormat.PERCENTAGE);
        assertThat(whole.note().shareOf()).isEqualTo("oaLicenseStatus");
        assertThat(whole.data())
            .extracting(point -> point.dimensions().get("oaLicenseStatus"), point -> point.dimensions().get("classification"),
                IndicatorDataPoint::value)
            .containsExactlyInAnyOrder(
                tuple("OA", "Article", 30.0), tuple("CLOSED", "Article", 70.0),
                tuple("OA", "Book", 50.0), tuple("CLOSED", "Book", 50.0));
    }

    /** Answers inv-2's per-country query: GR invests 1 in OPEN_DATA and 3 in SOFTWARE, IT 30 in OPEN_DATA and has no SOFTWARE answer. */
    private void answerInvestmentByArea() {
        List<IndicatorDataPoint> data = List.of(
            investment("GR", "OPEN_DATA", 1L), investment("GR", "SOFTWARE", 3L), investment("IT", "OPEN_DATA", 30L));
        when(queryService.execute(any(), any()))
            .thenReturn(new IndicatorResult(null, List.of(), data, new QueryExecutionMetadata(Instant.EPOCH, false, FORTY_ONE)));
    }

    private static IndicatorDataPoint investment(String country, String area, long value) {
        Map<String, Object> dimensions = new LinkedHashMap<>();
        dimensions.put(IndicatorCodes.INVESTMENT_AREA_DIMENSION, area);
        dimensions.put(IndicatorCodes.COUNTRY_DIMENSION, country);
        dimensions.put("period", "2023");
        return new IndicatorDataPoint(dimensions, value);
    }

    @Test
    void theInvestmentsByAreaAverageEachAreaAsAmountsOrAsEachCountrysShares() {
        answerInvestmentByArea();

        StatisticsBlock amounts = service().compute(PRESETS.get("inv-2"),
                new PresetStatisticsScope(2023, 2023, List.of(AggregationType.AVG), false, StatisticsBasis.VALUE), ACTOR)
            .block(ACROSS_COUNTRIES).orElseThrow();
        assertThat(amounts.format()).isEqualTo(IndicatorFormat.CURRENCY);
        assertThat(amounts.data())
            .extracting(point -> point.dimensions().get(IndicatorCodes.INVESTMENT_AREA_DIMENSION), IndicatorDataPoint::value,
                IndicatorDataPoint::memberCount)
            .containsExactlyInAnyOrder(tuple("OPEN_DATA", 15.5, 2), tuple("SOFTWARE", 3.0, 1));

        StatisticsBlock shares = service().compute(PRESETS.get("inv-2"),
                new PresetStatisticsScope(2023, 2023, List.of(AggregationType.AVG), false), ACTOR)
            .block(ACROSS_COUNTRIES).orElseThrow();
        assertThat(shares.format()).isEqualTo(IndicatorFormat.PERCENTAGE);
        assertThat(shares.note().shareOf()).isEqualTo(IndicatorCodes.INVESTMENT_AREA_DIMENSION);
        assertThat(shares.data())
            .extracting(point -> point.dimensions().get(IndicatorCodes.INVESTMENT_AREA_DIMENSION), IndicatorDataPoint::value,
                IndicatorDataPoint::memberCount)
            .containsExactlyInAnyOrder(tuple("OPEN_DATA", 25.0, 1), tuple("SOFTWARE", 75.0, 1));
    }

    @Test
    void sharesAreRejectedOnAPresetIndicatorWithoutThem() {
        assertThatThrownBy(() -> service().compute(PRESETS.get("oa-3"),
                new PresetStatisticsScope(2021, 2023, List.of(AggregationType.AVG), false, StatisticsBasis.SHARE), ACTOR))
            .isInstanceOf(InvalidPresetScopeException.class)
            .hasMessageContaining("basis=SHARE");
    }

    @Test
    void anIndicatorOfSharesAlreadyIsAShareAsItIs() {
        answer();

        PresetStatistics statistics = service().compute(PRESETS.get("oa-1"),
            new PresetStatisticsScope(2021, 2023, List.of(AggregationType.AVG), true, StatisticsBasis.SHARE), ACTOR);

        StatisticsBlock across = statistics.block(ACROSS_COUNTRIES).orElseThrow();
        assertThat(across.data()).extracting(IndicatorDataPoint::value).containsExactly(30.0);
        assertThat(across.format()).isEqualTo(IndicatorFormat.PERCENTAGE);
        assertThat(across.note().basis()).isEqualTo(StatisticsBasis.SHARE);
        assertThat(across.note().shareOf()).isNull();
        assertThat(statistics.block(WHOLE_SCOPE).orElseThrow().data()).extracting(IndicatorDataPoint::value)
            .containsExactly(WHOLE_SCOPE_VALUE);
    }

    @Test
    void aPresetIndicatorWithoutSharesDefaultsToItsValues() {
        answer();

        PresetStatistics statistics = service().compute(PRESETS.get("oa-3"), AVG_MAX_WHOLE, ACTOR);

        assertThat(statistics.block(ACROSS_COUNTRIES).orElseThrow().note().basis()).isEqualTo(StatisticsBasis.VALUE);
        assertThat(statistics.block(WHOLE_SCOPE).orElseThrow().note().basis()).isEqualTo(StatisticsBasis.VALUE);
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

        assertThatThrownBy(() -> service().compute(PRESETS.get("inv-1"), AVG_MAX_WHOLE, ACTOR))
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

        assertThatThrownBy(() -> service().compute(PRESETS.get("inv-1"), AVG_MAX_WHOLE, ACTOR))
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
                () -> service.compute(PRESETS.get("inv-1"), AVG_MAX_WHOLE, ACTOR), executor);
            assertThat(firstPerCountryIn.await(5, TimeUnit.SECONDS)).isTrue();
            CompletableFuture<PresetStatistics> second = CompletableFuture.supplyAsync(
                () -> service.compute(PRESETS.get("inv-1"), AVG_MAX_WHOLE, ACTOR), executor);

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

            assertThatThrownBy(() -> service.compute(PRESETS.get("inv-1"), AVG_MAX_WHOLE, ACTOR))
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
                    .compute(PRESETS.get("inv-1"), AVG_MAX_WHOLE, ACTOR))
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
                    .compute(PRESETS.get("inv-1"), AVG_MAX_WHOLE, ACTOR))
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
            .computeSequentially(PRESETS.get("inv-1"), AVG_MAX_WHOLE, ACTOR);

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
            service.compute(PRESETS.get("inv-1"), AVG_MAX_WHOLE, ACTOR);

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
            service.compute(PRESETS.get("inv-1"), AVG_MAX_WHOLE, ACTOR);

            assertThat(registry.get("indicator.preset.statistics").tag("part", "acrossCountries").timer().count()).isEqualTo(1);
            assertThat(registry.get("indicator.preset.statistics").tag("part", "wholeScope").timer().count()).isEqualTo(1);
        } finally {
            service.shutdown();
        }
    }
}
