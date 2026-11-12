package eu.openaire.observatory.indicator.support;

import eu.openaire.observatory.indicator.model.AggregationType;
import eu.openaire.observatory.indicator.model.SeriesAggregationType;

import java.util.Comparator;
import java.util.List;

/**
 * Collapses one series' yearly values into a {@link SeriesAggregationType} summary.
 *
 * <p>Works on {@link YearValue}s sorted by year, so FIRST/LAST and the change types take the
 * earliest and latest year present, and per-year rates divide by the span between those years
 * (not by the number of values, as years may be missing). Each {@link Summary} reports the years
 * its value was computed from: every year for AVG/MEDIAN/MIN/MAX/SUM, the single endpoint for
 * FIRST/LAST, the two endpoints for the change types.
 */
public final class SeriesAggregation {

    private SeriesAggregation() {
    }

    /** One year's value of a series. */
    public record YearValue(int year, Number value) {
    }

    /**
     * A summary value ({@code null} when it cannot be computed), the years it was computed from,
     * and, for MIN/MAX only, the year holding the extreme (the earliest one on a tie).
     */
    public record Summary(Object value, List<Integer> years, Integer extremeYear) {
    }

    public static Summary apply(SeriesAggregationType type, List<YearValue> series) {
        List<YearValue> sorted = series.stream().sorted(Comparator.comparingInt(YearValue::year)).toList();
        List<Integer> allYears = sorted.stream().map(YearValue::year).toList();
        if (sorted.isEmpty()) {
            return new Summary(null, List.of(), null);
        }
        List<Number> values = sorted.stream().map(YearValue::value).toList();
        YearValue first = sorted.get(0);
        YearValue last = sorted.get(sorted.size() - 1);
        return switch (type) {
            case AVG -> new Summary(NumericAggregation.apply(AggregationType.AVG, values), allYears, null);
            case MEDIAN -> new Summary(NumericAggregation.apply(AggregationType.MEDIAN, values), allYears, null);
            case SUM -> new Summary(NumericAggregation.apply(AggregationType.SUM, values), allYears, null);
            case MIN -> extreme(sorted, AggregationType.MIN, allYears);
            case MAX -> extreme(sorted, AggregationType.MAX, allYears);
            case FIRST -> new Summary(first.value(), List.of(first.year()), null);
            case LAST -> new Summary(last.value(), List.of(last.year()), null);
            case CHANGE, AVG_ANNUAL_CHANGE, RELATIVE_CHANGE, CAGR -> change(type, first, last);
        };
    }

    private static Summary extreme(List<YearValue> sorted, AggregationType type, List<Integer> allYears) {
        Object value = NumericAggregation.apply(type, sorted.stream().map(YearValue::value).toList());
        double target = ((Number) value).doubleValue();
        Integer year = sorted.stream()
            .filter(yearValue -> yearValue.value().doubleValue() == target)
            .map(YearValue::year)
            .findFirst()
            .orElse(null);
        return new Summary(value, allYears, year);
    }

    private static Summary change(SeriesAggregationType type, YearValue first, YearValue last) {
        if (first.year() == last.year()) {
            return new Summary(null, List.of(first.year()), null);
        }
        List<Integer> endpoints = List.of(first.year(), last.year());
        int span = last.year() - first.year();
        double from = first.value().doubleValue();
        double to = last.value().doubleValue();
        Object value = switch (type) {
            case CHANGE -> first.value() instanceof Long && last.value() instanceof Long
                ? (Object) (last.value().longValue() - first.value().longValue())
                : (Object) (to - from);
            case AVG_ANNUAL_CHANGE -> (to - from) / span;
            case RELATIVE_CHANGE -> from == 0 ? null : (to - from) / from * 100.0;
            case CAGR -> from <= 0 || to <= 0 ? null : (Math.pow(to / from, 1.0 / span) - 1) * 100.0;
            default -> throw new IllegalStateException("Not a change aggregation: " + type);
        };
        return new Summary(value, endpoints, null);
    }
}
