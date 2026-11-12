package eu.openaire.observatory.indicator;

import eu.openaire.observatory.indicator.model.SeriesAggregationType;
import eu.openaire.observatory.indicator.result.IndicatorDataPoint;
import eu.openaire.observatory.indicator.result.ExclusionReason;
import eu.openaire.observatory.indicator.result.IndicatorExclusion;
import eu.openaire.observatory.indicator.result.IndicatorMetadata;
import eu.openaire.observatory.indicator.result.IndicatorResult;
import eu.openaire.observatory.indicator.result.QueryExecutionMetadata;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class TimeSeriesAggregationCalculatorTest {

    private final TimeSeriesAggregationCalculator calculator = new TimeSeriesAggregationCalculator();

    private static IndicatorResult resultWithPeriods(Map<String, Object> periodToValue) {
        List<IndicatorDataPoint> data = periodToValue.entrySet().stream()
            .map(e -> new IndicatorDataPoint(Map.of(IndicatorResult.PERIOD_DIMENSION, e.getKey()), e.getValue()))
            .toList();
        return new IndicatorResult(
            new IndicatorMetadata("publications.count", "label", null, null, null),
            List.of(IndicatorResult.PERIOD_DIMENSION),
            data,
            new QueryExecutionMetadata(Instant.now(), false)
        );
    }

    @Test
    void emptyTypesReturnsResultUnchanged() {
        var result = resultWithPeriods(Map.of("2020", 10, "2021", 20, "2022", 30));

        var summarized = calculator.summarize(result, List.of());

        assertThat(summarized).isSameAs(result);
    }

    @Test
    void computesAvgAndMedianAcrossTheWholeSeries() {
        var result = resultWithPeriods(Map.of("2020", 10L, "2021", 20L, "2022", 30L));

        var summarized = calculator.summarize(result, List.of(SeriesAggregationType.AVG, SeriesAggregationType.MEDIAN));

        assertThat(summarized.data()).isSameAs(result.data());
        assertThat(summarized.summary()).hasSize(2);
        assertThat(aggregationValue(summarized, "AVG")).isEqualTo(20.0);
        assertThat(aggregationValue(summarized, "MEDIAN")).isEqualTo(20L);
    }

    @Test
    void summarizesEachGroupIndependentlyWhenGroupedByCountry() {
        List<IndicatorDataPoint> data = List.of(
            new IndicatorDataPoint(Map.of("country", "GR", IndicatorResult.PERIOD_DIMENSION, "2020"), 100L),
            new IndicatorDataPoint(Map.of("country", "GR", IndicatorResult.PERIOD_DIMENSION, "2021"), 200L),
            new IndicatorDataPoint(Map.of("country", "DE", IndicatorResult.PERIOD_DIMENSION, "2020"), 10L),
            new IndicatorDataPoint(Map.of("country", "DE", IndicatorResult.PERIOD_DIMENSION, "2021"), 30L)
        );
        var result = new IndicatorResult(
            new IndicatorMetadata("publications.count", "label", null, null, null),
            List.of("country", IndicatorResult.PERIOD_DIMENSION),
            data,
            new QueryExecutionMetadata(Instant.now(), false)
        );

        var summarized = calculator.summarize(result, List.of(SeriesAggregationType.AVG));

        assertThat(summarized.summary()).hasSize(2);
        assertThat(summarized.summary()).anySatisfy(dp -> {
            assertThat(dp.dimensions().get("country")).isEqualTo("GR");
            assertThat(dp.value()).isEqualTo(150.0);
        });
        assertThat(summarized.summary()).anySatisfy(dp -> {
            assertThat(dp.dimensions().get("country")).isEqualTo("DE");
            assertThat(dp.value()).isEqualTo(20.0);
        });
    }

    @Test
    void excludesNullValuesFromTheComputation() {
        Map<String, Object> periodToValue = new java.util.LinkedHashMap<>();
        periodToValue.put("2020", 10L);
        periodToValue.put("2021", null);
        periodToValue.put("2022", 30L);
        var result = resultWithPeriods(periodToValue);

        var summarized = calculator.summarize(result, List.of(SeriesAggregationType.AVG));

        assertThat(aggregationValue(summarized, "AVG")).isEqualTo(20.0);
    }

    @Test
    void firstAndLastRespectChronologicalOrderRegardlessOfInputOrder() {
        List<IndicatorDataPoint> data = List.of(
            new IndicatorDataPoint(Map.of(IndicatorResult.PERIOD_DIMENSION, "2022"), 30L),
            new IndicatorDataPoint(Map.of(IndicatorResult.PERIOD_DIMENSION, "2020"), 10L),
            new IndicatorDataPoint(Map.of(IndicatorResult.PERIOD_DIMENSION, "2021"), 20L)
        );
        var result = new IndicatorResult(
            new IndicatorMetadata("publications.count", "label", null, null, null),
            List.of(IndicatorResult.PERIOD_DIMENSION),
            data,
            new QueryExecutionMetadata(Instant.now(), false)
        );

        var summarized = calculator.summarize(result, List.of(SeriesAggregationType.FIRST, SeriesAggregationType.LAST));

        assertThat(aggregationValue(summarized, "FIRST")).isEqualTo(10L);
        assertThat(aggregationValue(summarized, "LAST")).isEqualTo(30L);
    }

    @Test
    void sumPreservesLongForAnAllIntegerSeriesButDoubleForADecimalOne() {
        var longResult = resultWithPeriods(Map.of("2020", 10L, "2021", 20L));
        var doubleResult = resultWithPeriods(Map.of("2020", 10.5, "2021", 20.0));

        assertThat(aggregationValue(calculator.summarize(longResult, List.of(SeriesAggregationType.SUM)), "SUM")).isEqualTo(30L);
        assertThat(aggregationValue(calculator.summarize(doubleResult, List.of(SeriesAggregationType.SUM)), "SUM")).isEqualTo(30.5);
    }

    @Test
    void listsThePeriodsUsedInChronologicalOrderLeavingOutNullsAndMissingYears() {
        Map<String, Object> periodToValue = new java.util.LinkedHashMap<>();
        periodToValue.put("2024", 40L);
        periodToValue.put("2021", 10L);
        periodToValue.put("2022", null);
        var base = resultWithPeriods(periodToValue);
        var result = withExclusions(base, IndicatorExclusion.omitted(2023, ExclusionReason.QUESTION_PAUSED));

        var summarized = calculator.summarize(result, List.of(SeriesAggregationType.SUM));

        assertThat(aggregationValue(summarized, "SUM")).isEqualTo(50L);
        assertThat(aggregationPeriods(summarized, "SUM")).containsExactly("2021", "2024");
    }

    @Test
    void skipsAPartialYear() {
        var base = resultWithPeriods(Map.of("2021", 500L, "2022", 520L, "2023", 430L, "2024", 560L));
        var result = withExclusions(base, IndicatorExclusion.partial(2023, ExclusionReason.QUESTION_PAUSED, "investmentArea", "SERVICES"));

        var summarized = calculator.summarize(result, List.of(SeriesAggregationType.MIN, SeriesAggregationType.AVG));

        assertThat(aggregationValue(summarized, "MIN")).isEqualTo(500L);
        assertThat((Double) aggregationValue(summarized, "AVG")).isCloseTo(526.67, org.assertj.core.data.Offset.offset(0.01));
        assertThat(aggregationPeriods(summarized, "AVG")).containsExactly("2021", "2022", "2024");
    }

    @Test
    void aPartialExclusionOnASplitDimensionOnlyAffectsThatMembersGroup() {
        List<IndicatorDataPoint> data = List.of(
            new IndicatorDataPoint(Map.of("investmentArea", "SERVICES", "period", "2022"), 10L),
            new IndicatorDataPoint(Map.of("investmentArea", "SERVICES", "period", "2023"), 4L),
            new IndicatorDataPoint(Map.of("investmentArea", "OPEN_DATA", "period", "2022"), 20L),
            new IndicatorDataPoint(Map.of("investmentArea", "OPEN_DATA", "period", "2023"), 30L));
        var base = new IndicatorResult(
            new IndicatorMetadata("oa.financial_investment", "label", null, null, null),
            List.of("investmentArea", "period"), data, new QueryExecutionMetadata(Instant.now(), false));
        var result = withExclusions(base, IndicatorExclusion.partial(2023, ExclusionReason.QUESTION_PAUSED, "investmentArea", "SERVICES"));

        var summarized = calculator.summarize(result, List.of(SeriesAggregationType.SUM));

        assertThat(summarized.summary()).anySatisfy(dp -> {
            assertThat(dp.dimensions()).containsEntry("investmentArea", "SERVICES");
            assertThat(dp.value()).isEqualTo(10L);
            assertThat(dp.periods()).containsExactly("2022");
        });
        assertThat(summarized.summary()).anySatisfy(dp -> {
            assertThat(dp.dimensions()).containsEntry("investmentArea", "OPEN_DATA");
            assertThat(dp.value()).isEqualTo(50L);
            assertThat(dp.periods()).containsExactly("2022", "2023");
        });
    }

    @Test
    void aGroupWithOnlyPartialYearsHasANullSummaryAndNoPeriods() {
        var base = resultWithPeriods(Map.of("2023", 430L));
        var result = withExclusions(base, IndicatorExclusion.partial(2023, ExclusionReason.QUESTION_PAUSED, "investmentArea", "SERVICES"));

        var summarized = calculator.summarize(result, List.of(SeriesAggregationType.AVG));

        assertThat(aggregationValue(summarized, "AVG")).isNull();
        assertThat(aggregationPeriods(summarized, "AVG")).isEmpty();
    }

    @Test
    void changeFallsBackToTheNearestYearsWithAValueAndReportsThem() {
        // 2020 is gap-filled (null) and 2023 is partial: the change runs 2021 -> 2022.
        var data = new java.util.LinkedHashMap<String, Object>();
        data.put("2020", null);
        data.put("2021", 10L);
        data.put("2022", 25L);
        data.put("2023", 3L);
        var result = withExclusions(resultWithPeriods(data),
            IndicatorExclusion.partial(2023, ExclusionReason.QUESTION_PAUSED, "investmentArea", "SERVICES"));

        var summarized = calculator.summarize(result,
            List.of(SeriesAggregationType.CHANGE, SeriesAggregationType.FIRST, SeriesAggregationType.MAX));

        assertThat(aggregationValue(summarized, "CHANGE")).isEqualTo(15L);
        assertThat(aggregationPeriods(summarized, "CHANGE")).containsExactly("2021", "2022");
        assertThat(aggregationPeriods(summarized, "FIRST")).containsExactly("2021");
        assertThat(aggregationPoint(summarized, "MAX").extremePeriod()).isEqualTo("2022");
        assertThat(aggregationPoint(summarized, "CHANGE").extremePeriod()).isNull();
    }

    private static IndicatorResult withExclusions(IndicatorResult base, IndicatorExclusion... exclusions) {
        return new IndicatorResult(base.metadata(), base.dimensions(), base.data(), base.execution(),
            List.of(), List.of(exclusions));
    }

    private static IndicatorDataPoint aggregationPoint(IndicatorResult result, String aggregation) {
        return result.summary().stream()
            .filter(dp -> aggregation.equals(dp.dimensions().get(TimeSeriesAggregationCalculator.AGGREGATION_DIMENSION)))
            .findFirst()
            .orElseThrow();
    }

    private static Object aggregationValue(IndicatorResult result, String aggregation) {
        return aggregationPoint(result, aggregation).value();
    }

    private static List<String> aggregationPeriods(IndicatorResult result, String aggregation) {
        return aggregationPoint(result, aggregation).periods();
    }
}
