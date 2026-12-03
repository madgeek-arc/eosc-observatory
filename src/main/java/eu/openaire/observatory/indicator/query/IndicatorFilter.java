package eu.openaire.observatory.indicator.query;

import eu.openaire.observatory.indicator.model.FilterOperator;

import java.util.List;

public record IndicatorFilter(
    String dimension,
    FilterOperator operator,
    List<Object> values
) {
    /** A filter on {@code dimension} matching {@code values}: EQ for a single value, IN for several. */
    public static IndicatorFilter of(String dimension, List<?> values) {
        return new IndicatorFilter(dimension, values.size() == 1 ? FilterOperator.EQ : FilterOperator.IN, List.copyOf(values));
    }
}
