package eu.openaire.observatory.indicator.support;

import eu.openaire.observatory.indicator.model.AggregationType;

import java.util.Comparator;
import java.util.List;

/**
 * Collapses a list of numbers into one value with an {@link AggregationType}.
 *
 * <p>All-{@code Long} input keeps a {@code Long} result for SUM, MIN and MAX, so a count stays
 * integral (186, not 186.0); any other input yields a {@code Double}. AVG always yields a
 * {@code Double}. MEDIAN returns the middle element for an odd count and the mean of the two
 * middle elements (a {@code Double}) for an even count. FIRST and LAST are positional.
 */
public final class NumericAggregation {

    private NumericAggregation() {
    }

    /** {@code null} for an empty list; throws for an aggregation that doesn't collapse values. */
    public static Object apply(AggregationType type, List<? extends Number> values) {
        if (values.isEmpty()) {
            return null;
        }
        boolean allLongs = values.stream().allMatch(v -> v instanceof Long);
        // Each branch is boxed through an Object-returning helper: a bare `allLongs ? long : double`
        // ternary would widen the long branch to double (JLS 15.25).
        return switch (type) {
            case SUM -> allLongs ? sumLongs(values) : sumDoubles(values);
            case AVG -> values.stream().mapToDouble(Number::doubleValue).average().orElseThrow();
            case MEDIAN -> median(values);
            case MIN -> allLongs ? minLong(values) : minDouble(values);
            case MAX -> allLongs ? maxLong(values) : maxDouble(values);
            case FIRST -> values.get(0);
            case LAST -> values.get(values.size() - 1);
            default -> throw new IllegalStateException("Unsupported aggregation: " + type);
        };
    }

    private static Object sumLongs(List<? extends Number> values) {
        return values.stream().mapToLong(Number::longValue).sum();
    }

    private static Object sumDoubles(List<? extends Number> values) {
        return values.stream().mapToDouble(Number::doubleValue).sum();
    }

    private static Object minLong(List<? extends Number> values) {
        return values.stream().mapToLong(Number::longValue).min().orElseThrow();
    }

    private static Object minDouble(List<? extends Number> values) {
        return values.stream().mapToDouble(Number::doubleValue).min().orElseThrow();
    }

    private static Object maxLong(List<? extends Number> values) {
        return values.stream().mapToLong(Number::longValue).max().orElseThrow();
    }

    private static Object maxDouble(List<? extends Number> values) {
        return values.stream().mapToDouble(Number::doubleValue).max().orElseThrow();
    }

    private static Object median(List<? extends Number> values) {
        List<? extends Number> sorted = values.stream().sorted(Comparator.comparingDouble(Number::doubleValue)).toList();
        int middle = sorted.size() / 2;
        if (sorted.size() % 2 == 1) {
            return sorted.get(middle);
        }
        return (sorted.get(middle - 1).doubleValue() + sorted.get(middle).doubleValue()) / 2.0;
    }
}
