package eu.openaire.observatory.indicator.support;

import eu.openaire.observatory.indicator.model.AggregationType;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class NumericAggregationTest {

    @Test
    void emptyInputHasNoValue() {
        assertThat(NumericAggregation.apply(AggregationType.SUM, List.of())).isNull();
    }

    @Test
    void longInputKeepsLongForSumMinMax() {
        List<Long> values = List.of(3L, 1L, 2L);
        assertThat(NumericAggregation.apply(AggregationType.SUM, values)).isEqualTo(6L);
        assertThat(NumericAggregation.apply(AggregationType.MIN, values)).isEqualTo(1L);
        assertThat(NumericAggregation.apply(AggregationType.MAX, values)).isEqualTo(3L);
        assertThat(NumericAggregation.apply(AggregationType.AVG, values)).isEqualTo(2.0);
    }

    @Test
    void doubleInputYieldsDouble() {
        assertThat(NumericAggregation.apply(AggregationType.SUM, List.of(1.5, 2.5))).isEqualTo(4.0);
        assertThat(NumericAggregation.apply(AggregationType.MIN, List.of(1.5, 2.5))).isEqualTo(1.5);
    }

    @Test
    void medianTakesMiddleOrMeanOfTwoMiddles() {
        assertThat(NumericAggregation.apply(AggregationType.MEDIAN, List.of(5L, 1L, 3L))).isEqualTo(3L);
        assertThat(NumericAggregation.apply(AggregationType.MEDIAN, List.of(4L, 1L, 3L, 2L))).isEqualTo(2.5);
    }

    @Test
    void firstAndLastArePositional() {
        assertThat(NumericAggregation.apply(AggregationType.FIRST, List.of(7L, 8L, 9L))).isEqualTo(7L);
        assertThat(NumericAggregation.apply(AggregationType.LAST, List.of(7L, 8L, 9L))).isEqualTo(9L);
    }

    @Test
    void noneIsRejected() {
        assertThatThrownBy(() -> NumericAggregation.apply(AggregationType.NONE, List.of(1L)))
            .isInstanceOf(IllegalStateException.class);
    }
}
