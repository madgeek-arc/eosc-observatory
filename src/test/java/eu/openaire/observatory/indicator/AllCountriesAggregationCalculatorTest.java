package eu.openaire.observatory.indicator;

import eu.openaire.observatory.indicator.model.AggregationType;
import eu.openaire.observatory.indicator.result.IndicatorDataPoint;
import eu.openaire.observatory.indicator.result.IndicatorResult;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static eu.openaire.observatory.indicator.model.AggregationType.AVG;
import static eu.openaire.observatory.indicator.model.AggregationType.MAX;
import static eu.openaire.observatory.indicator.model.AggregationType.MEDIAN;
import static eu.openaire.observatory.indicator.model.AggregationType.MIN;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AllCountriesAggregationCalculatorTest {

    private static IndicatorDataPoint point(String period, String country, Object value) {
        Map<String, Object> dimensions = new LinkedHashMap<>();
        dimensions.put(IndicatorResult.PERIOD_DIMENSION, period);
        dimensions.put("country", country);
        return new IndicatorDataPoint(dimensions, value);
    }

    private static IndicatorResult result(IndicatorDataPoint... points) {
        return new IndicatorResult(null, List.of("country", "period"), Arrays.asList(points), null);
    }

    private static IndicatorDataPoint find(List<IndicatorDataPoint> points, String period, AggregationType type) {
        return points.stream()
            .filter(p -> period.equals(p.dimensions().get("period")) && type.name().equals(p.dimensions().get("aggregation")))
            .findFirst().orElseThrow();
    }

    @Test
    void collapsesTheCountriesOfEachPeriod() {
        var aggregated = AllCountriesAggregationCalculator.aggregate(result(
            point("2022", "GR", 10L), point("2022", "DE", 20L), point("2022", "FR", 60L),
            point("2023", "GR", 1L), point("2023", "DE", 3L)), List.of(AVG, MEDIAN, MIN, MAX));

        assertThat(aggregated).hasSize(8);
        assertThat(find(aggregated, "2022", AVG).value()).isEqualTo(30.0);
        assertThat(find(aggregated, "2022", MEDIAN).value()).isEqualTo(20L);
        assertThat(find(aggregated, "2023", MEDIAN).value()).isEqualTo(2.0);
        assertThat(find(aggregated, "2022", MIN).value()).isEqualTo(10L);
        assertThat(find(aggregated, "2022", MAX).value()).isEqualTo(60L);
        assertThat(find(aggregated, "2022", AVG).memberCount()).isEqualTo(3);
        assertThat(find(aggregated, "2023", AVG).memberCount()).isEqualTo(2);
        assertThat(find(aggregated, "2022", AVG).dimensions()).isEqualTo(Map.of("period", "2022", "aggregation", "AVG"));
    }

    @Test
    void namesTheCountryHoldingTheMinimumAndMaximumAndOnlyThose() {
        var aggregated = AllCountriesAggregationCalculator.aggregate(result(
            point("2022", "GR", 10L), point("2022", "DE", 20L), point("2022", "FR", 60L)), List.of(AVG, MIN, MAX));

        assertThat(find(aggregated, "2022", MIN).extremeMember()).isEqualTo("GR");
        assertThat(find(aggregated, "2022", MAX).extremeMember()).isEqualTo("FR");
        assertThat(find(aggregated, "2022", AVG).extremeMember()).isNull();
    }

    @Test
    void namesTheLowestCountryCodeOnATie() {
        var aggregated = AllCountriesAggregationCalculator.aggregate(result(
            point("2022", "SE", 0L), point("2022", "AT", 0L), point("2022", "FR", 5L)), List.of(MIN));

        assertThat(find(aggregated, "2022", MIN).extremeMember()).isEqualTo("AT");
    }

    @Test
    void leavesOutCountriesWithoutANumber() {
        var aggregated = AllCountriesAggregationCalculator.aggregate(result(
            point("2022", "GR", 10.0), point("2022", "DE", null), point("2022", "FR", "N/A")), List.of(AVG));

        assertThat(find(aggregated, "2022", AVG).value()).isEqualTo(10.0);
        assertThat(find(aggregated, "2022", AVG).memberCount()).isEqualTo(1);
    }

    @Test
    void aPeriodWithNoNumberHasANullValueAndNoMembers() {
        var aggregated = AllCountriesAggregationCalculator.aggregate(result(point("2022", "GR", null)), List.of(AVG, MAX));

        assertThat(find(aggregated, "2022", AVG).value()).isNull();
        assertThat(find(aggregated, "2022", AVG).memberCount()).isZero();
        assertThat(find(aggregated, "2022", MAX).extremeMember()).isNull();
    }

    @Test
    void keepsTheOtherDimensionsAsSeparateGroups() {
        Map<String, Object> grServices = new HashMap<>(Map.of("period", "2022", "country", "GR", "investmentArea", "SERVICES"));
        Map<String, Object> deServices = new HashMap<>(Map.of("period", "2022", "country", "DE", "investmentArea", "SERVICES"));
        Map<String, Object> grTraining = new HashMap<>(Map.of("period", "2022", "country", "GR", "investmentArea", "TRAINING"));
        var aggregated = AllCountriesAggregationCalculator.aggregate(new IndicatorResult(null, List.of(), List.of(
            new IndicatorDataPoint(grServices, 4L), new IndicatorDataPoint(deServices, 8L),
            new IndicatorDataPoint(grTraining, 1L)), null), List.of(AVG));

        assertThat(aggregated).extracting(p -> p.dimensions().get("investmentArea"), IndicatorDataPoint::value)
            .containsExactlyInAnyOrder(
                org.assertj.core.groups.Tuple.tuple("SERVICES", 6.0), org.assertj.core.groups.Tuple.tuple("TRAINING", 1.0));
    }

    private static IndicatorDataPoint typed(String period, String country, String classification, Object value) {
        Map<String, Object> dimensions = new LinkedHashMap<>();
        dimensions.put(IndicatorResult.PERIOD_DIMENSION, period);
        dimensions.put("country", country);
        dimensions.put("accessStatus", "OA");
        dimensions.put("classification", classification);
        return new IndicatorDataPoint(dimensions, value);
    }

    @Test
    void sumsAFoldedDimensionPerCountryBeforeAggregating() {
        var aggregated = AllCountriesAggregationCalculator.aggregate(result(
            typed("2022", "GR", "Article", 10L), typed("2022", "GR", "Book", 5L),
            typed("2022", "DE", "Article", 20L), typed("2022", "DE", "Book", 40L),
            typed("2023", "GR", "Article", 1L)), Set.of("classification"), List.of(AVG, MIN, MAX));

        assertThat(aggregated).hasSize(6);
        assertThat(find(aggregated, "2022", AVG).value()).isEqualTo(37.5);
        assertThat(find(aggregated, "2022", AVG).memberCount()).isEqualTo(2);
        assertThat(find(aggregated, "2022", AVG).dimensions())
            .isEqualTo(Map.of("period", "2022", "accessStatus", "OA", "aggregation", "AVG"));
        assertThat(find(aggregated, "2022", MIN).value()).isEqualTo(15L);
        assertThat(find(aggregated, "2022", MIN).extremeMember()).isEqualTo("GR");
        assertThat(find(aggregated, "2022", MAX).value()).isEqualTo(60L);
        assertThat(find(aggregated, "2022", MAX).extremeMember()).isEqualTo("DE");
        assertThat(find(aggregated, "2023", AVG).value()).isEqualTo(1.0);
        assertThat(find(aggregated, "2023", AVG).memberCount()).isEqualTo(1);
    }

    @Test
    void aCountryWithNoNumberAcrossTheFoldedDimensionIsLeftOut() {
        var aggregated = AllCountriesAggregationCalculator.aggregate(result(
            typed("2022", "GR", "Article", 10L), typed("2022", "GR", "Book", null),
            typed("2022", "DE", "Article", null), typed("2022", "DE", "Book", null),
            typed("2023", "DE", "Article", null)), Set.of("classification"), List.of(AVG));

        assertThat(find(aggregated, "2022", AVG).value()).isEqualTo(10.0);
        assertThat(find(aggregated, "2022", AVG).memberCount()).isEqualTo(1);
        assertThat(find(aggregated, "2023", AVG).value()).isNull();
        assertThat(find(aggregated, "2023", AVG).memberCount()).isZero();
    }

    @Test
    void rejectsAResultNotGroupedByCountry() {
        IndicatorResult total = new IndicatorResult(null, List.of("period"),
            List.of(new IndicatorDataPoint(Map.of("period", "2022"), 5L)), null);

        assertThatThrownBy(() -> AllCountriesAggregationCalculator.aggregate(total, List.of(AVG)))
            .isInstanceOf(IllegalArgumentException.class);
    }
}
