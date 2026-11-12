package eu.openaire.observatory.indicator.result;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.List;
import java.util.Map;

/**
 * One value of a result. {@code total} is what {@code value} is out of, for values that have a
 * natural whole (e.g. the number of areas counted); null otherwise. {@code periods} lists the periods
 * a summary value was computed from; null on ordinary data points. {@code extremePeriod} is the period
 * holding a MIN/MAX summary's value (the earliest on a tie); null otherwise.
 */
public record IndicatorDataPoint(
    Map<String, Object> dimensions,
    Object value,
    @JsonInclude(JsonInclude.Include.NON_NULL) Object total,
    @JsonInclude(JsonInclude.Include.NON_NULL) List<String> periods,
    @JsonInclude(JsonInclude.Include.NON_NULL) String extremePeriod
) {
    public IndicatorDataPoint(Map<String, Object> dimensions, Object value, Object total, List<String> periods) {
        this(dimensions, value, total, periods, null);
    }

    public IndicatorDataPoint(Map<String, Object> dimensions, Object value) {
        this(dimensions, value, null, null, null);
    }

    public IndicatorDataPoint(Map<String, Object> dimensions, Object value, Object total) {
        this(dimensions, value, total, null, null);
    }
}
