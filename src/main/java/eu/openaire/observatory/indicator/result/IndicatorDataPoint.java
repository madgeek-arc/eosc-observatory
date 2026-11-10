package eu.openaire.observatory.indicator.result;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.List;
import java.util.Map;

/**
 * One value of a result. {@code total} is what {@code value} is out of, for values that have a
 * natural whole (e.g. the number of areas counted); null otherwise. {@code periods} lists the periods
 * a summary value was computed from; null on ordinary data points.
 */
public record IndicatorDataPoint(
    Map<String, Object> dimensions,
    Object value,
    @JsonInclude(JsonInclude.Include.NON_NULL) Object total,
    @JsonInclude(JsonInclude.Include.NON_NULL) List<String> periods
) {
    public IndicatorDataPoint(Map<String, Object> dimensions, Object value) {
        this(dimensions, value, null, null);
    }

    public IndicatorDataPoint(Map<String, Object> dimensions, Object value, Object total) {
        this(dimensions, value, total, null);
    }
}
