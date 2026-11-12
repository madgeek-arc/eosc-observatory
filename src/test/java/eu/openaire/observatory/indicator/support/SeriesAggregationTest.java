package eu.openaire.observatory.indicator.support;

import eu.openaire.observatory.indicator.model.SeriesAggregationType;
import eu.openaire.observatory.indicator.support.SeriesAggregation.Summary;
import eu.openaire.observatory.indicator.support.SeriesAggregation.YearValue;
import org.junit.jupiter.api.Test;

import java.util.List;

import static eu.openaire.observatory.indicator.model.SeriesAggregationType.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class SeriesAggregationTest {

    // 2019 is missing: survey editions are not every year.
    private static final List<YearValue> SERIES = List.of(
        new YearValue(2021, 150L), new YearValue(2018, 100L), new YearValue(2020, 300L), new YearValue(2022, 100L));

    private static Summary apply(SeriesAggregationType type, List<YearValue> series) {
        return SeriesAggregation.apply(type, series);
    }

    @Test
    void levelTypesUseEveryYear() {
        assertThat(apply(AVG, SERIES).value()).isEqualTo(162.5);
        assertThat(apply(MEDIAN, SERIES).value()).isEqualTo(125.0);
        assertThat(apply(SUM, SERIES).value()).isEqualTo(650L);
        assertThat(apply(AVG, SERIES).years()).containsExactly(2018, 2020, 2021, 2022);
    }

    @Test
    void minAndMaxReportTheYearOfTheExtremeTheEarliestOnATie() {
        Summary min = apply(MIN, SERIES);
        assertThat(min.value()).isEqualTo(100L);
        assertThat(min.extremeYear()).isEqualTo(2018);
        assertThat(min.years()).containsExactly(2018, 2020, 2021, 2022);

        Summary max = apply(MAX, SERIES);
        assertThat(max.value()).isEqualTo(300L);
        assertThat(max.extremeYear()).isEqualTo(2020);
    }

    @Test
    void firstAndLastTakeTheEarliestAndLatestYearPresent() {
        assertThat(apply(FIRST, SERIES)).isEqualTo(new Summary(100L, List.of(2018), null));
        assertThat(apply(LAST, SERIES)).isEqualTo(new Summary(100L, List.of(2022), null));
    }

    @Test
    void changeIsLastMinusFirstAndStaysIntegralForLongs() {
        List<YearValue> series = List.of(new YearValue(2020, 40L), new YearValue(2023, 70L));
        Summary change = apply(CHANGE, series);
        assertThat(change.value()).isEqualTo(30L);
        assertThat(change.years()).containsExactly(2020, 2023);

        assertThat(apply(CHANGE, List.of(new YearValue(2020, 20.5), new YearValue(2023, 30.0))).value()).isEqualTo(9.5);
    }

    @Test
    void perYearRatesDivideByTheYearSpanNotTheNumberOfValues() {
        // 2018 -> 2022 is 4 years apart although only 2 values are given.
        List<YearValue> series = List.of(new YearValue(2018, 20.0), new YearValue(2022, 40.0));
        assertThat((double) apply(AVG_ANNUAL_CHANGE, series).value()).isEqualTo(5.0);
        assertThat((double) apply(CAGR, series).value()).isCloseTo((Math.pow(2.0, 0.25) - 1) * 100, within(1e-9));
        assertThat((double) apply(RELATIVE_CHANGE, series).value()).isEqualTo(100.0);
    }

    @Test
    void changeTypesAreNullWithFewerThanTwoYears() {
        List<YearValue> single = List.of(new YearValue(2022, 10L));
        for (SeriesAggregationType type : List.of(CHANGE, AVG_ANNUAL_CHANGE, RELATIVE_CHANGE, CAGR)) {
            Summary summary = apply(type, single);
            assertThat(summary.value()).as(type.name()).isNull();
            assertThat(summary.years()).as(type.name()).containsExactly(2022);
        }
    }

    @Test
    void relativeTypesAreNullWhenTheStartingValueCannotBeDividedBy() {
        List<YearValue> fromZero = List.of(new YearValue(2020, 0L), new YearValue(2022, 10L));
        assertThat(apply(RELATIVE_CHANGE, fromZero).value()).isNull();
        assertThat(apply(CAGR, fromZero).value()).isNull();
        assertThat(apply(CAGR, List.of(new YearValue(2020, 10L), new YearValue(2022, 0L))).value()).isNull();
    }

    @Test
    void anEmptySeriesHasNoValueAndNoYears() {
        for (SeriesAggregationType type : SeriesAggregationType.values()) {
            assertThat(apply(type, List.of())).as(type.name()).isEqualTo(new Summary(null, List.of(), null));
        }
    }
}
