package eu.openaire.observatory.indicator.result;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.List;
import java.util.Map;

/**
 * One value of a result. {@code total} is what {@code value} is out of, for values that have a
 * natural whole (e.g. the number of areas counted); null otherwise. {@code periods} lists the periods
 * a summary value was computed from; null on ordinary data points. {@code extremePeriod} is the period
 * holding a MIN/MAX summary's value (the earliest on a tie); null otherwise. {@code memberCount} is the
 * number of members an aggregated value was computed from, and {@code extremeMember} the member holding a
 * MIN/MAX aggregate's value (the lowest code on a tie); both null otherwise.
 */
public record IndicatorDataPoint(
    Map<String, Object> dimensions,
    Object value,
    @JsonInclude(JsonInclude.Include.NON_NULL) Object total,
    @JsonInclude(JsonInclude.Include.NON_NULL) List<String> periods,
    @JsonInclude(JsonInclude.Include.NON_NULL) String extremePeriod,
    @JsonInclude(JsonInclude.Include.NON_NULL) Integer memberCount,
    @JsonInclude(JsonInclude.Include.NON_NULL) String extremeMember
) {
    public IndicatorDataPoint(Map<String, Object> dimensions, Object value, Object total, List<String> periods,
                              String extremePeriod) {
        this(dimensions, value, total, periods, extremePeriod, null, null);
    }

    public IndicatorDataPoint(Map<String, Object> dimensions, Object value, Object total, List<String> periods) {
        this(dimensions, value, total, periods, null, null, null);
    }

    public IndicatorDataPoint(Map<String, Object> dimensions, Object value) {
        this(dimensions, value, null, null, null, null, null);
    }

    public IndicatorDataPoint(Map<String, Object> dimensions, Object value, Object total) {
        this(dimensions, value, total, null, null, null, null);
    }

    /** A copy with {@code value} in place of this point's value. */
    public IndicatorDataPoint withValue(Object value) {
        return new IndicatorDataPoint(dimensions, value, total, periods, extremePeriod, memberCount, extremeMember);
    }
}
