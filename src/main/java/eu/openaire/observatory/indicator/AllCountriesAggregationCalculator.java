package eu.openaire.observatory.indicator;

import eu.openaire.observatory.indicator.model.AggregationType;
import eu.openaire.observatory.indicator.model.IndicatorCodes;
import eu.openaire.observatory.indicator.result.IndicatorDataPoint;
import eu.openaire.observatory.indicator.result.IndicatorResult;
import eu.openaire.observatory.indicator.support.NumericAggregation;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Collapses a result grouped by country into one value per group of its other dimensions (period
 * included) and {@link AggregationType}: e.g. the AVG of every country's value in 2023. A different axis
 * from {@link TimeSeriesAggregationCalculator}, which collapses the periods of one series.
 *
 * <p>Only numeric values count; a country without one is left out. Each point carries the aggregation
 * under the {@code aggregation} dimension, the number of countries it was computed from in
 * {@code memberCount}, and, for MIN and MAX, the country holding the value in {@code extremeMember}
 * (the lowest country code on a tie). A group with no numeric value gets a null value and a
 * {@code memberCount} of 0.
 *
 * <p>Dimensions passed as {@code folded} are summed away per country: a country's points that differ only
 * in them make up one value, their sum, so those dimensions must be additive. A country whose points
 * there carry no numeric value is left out.
 *
 * <p>With a {@code shareOf} dimension, each country's values are first turned into its shares over that
 * dimension ({@link ShareCalculator}), after folding; a country with any non-numeric folded part has no
 * value there, so it gets no share in that group.
 */
public final class AllCountriesAggregationCalculator {

    private static final String COUNTRY = IndicatorCodes.COUNTRY_DIMENSION;

    private AllCountriesAggregationCalculator() {
    }

    /** {@link #aggregate(IndicatorResult, Set, String, List)} with no dimension folded and no shares. */
    public static List<IndicatorDataPoint> aggregate(IndicatorResult byCountry, List<AggregationType> types) {
        return aggregate(byCountry, Set.of(), null, types);
    }

    /** {@link #aggregate(IndicatorResult, Set, String, List)} with no shares. */
    public static List<IndicatorDataPoint> aggregate(
            IndicatorResult byCountry, Set<String> folded, List<AggregationType> types) {
        return aggregate(byCountry, folded, null, types);
    }

    /**
     * @param shareOf the dimension to aggregate each country's shares over instead of its values; null for
     *                the values
     * @throws IllegalArgumentException if a point of {@code byCountry} has no country
     */
    public static List<IndicatorDataPoint> aggregate(
            IndicatorResult byCountry, Set<String> folded, String shareOf, List<AggregationType> types) {
        Map<Map<String, Object>, Map<String, List<Number>>> partsByGroup = new LinkedHashMap<>();
        for (IndicatorDataPoint point : byCountry.data()) {
            Object country = point.dimensions().get(COUNTRY);
            if (country == null) {
                throw new IllegalArgumentException("A point has no " + COUNTRY + ": " + point.dimensions());
            }
            Map<String, Object> group = new LinkedHashMap<>(point.dimensions());
            group.remove(COUNTRY);
            group.keySet().removeAll(folded);
            Map<String, List<Number>> parts = partsByGroup.computeIfAbsent(group, k -> new LinkedHashMap<>());
            if (point.value() instanceof Number value) {
                parts.computeIfAbsent(country.toString(), k -> new ArrayList<>()).add(value);
            } else if (shareOf != null) {
                parts.computeIfAbsent(country.toString(), k -> new ArrayList<>()).add(null);
            }
        }
        Map<Map<String, Object>, Map<String, Number>> valuesByGroup = new LinkedHashMap<>();
        partsByGroup.forEach((group, partsByCountry) -> {
            Map<String, Number> values = new LinkedHashMap<>();
            partsByCountry.forEach((country, parts) -> values.put(country, fold(parts)));
            valuesByGroup.put(group, values);
        });
        return aggregateValues(shareOf == null ? valuesByGroup : ShareCalculator.shares(valuesByGroup, shareOf), types);
    }

    /** The sum of {@code parts}; null when one of them is unknown (null). */
    private static Number fold(List<Number> parts) {
        if (parts.contains(null)) {
            return null;
        }
        return parts.size() == 1 ? parts.get(0) : (Number) NumericAggregation.apply(AggregationType.SUM, parts);
    }

    private static List<IndicatorDataPoint> aggregateValues(
            Map<Map<String, Object>, Map<String, Number>> valuesByGroup, List<AggregationType> types) {
        List<IndicatorDataPoint> aggregated = new ArrayList<>();
        valuesByGroup.forEach((group, values) -> {
            List<Number> numbers = List.copyOf(values.values());
            for (AggregationType type : types) {
                Object value = NumericAggregation.apply(type, numbers);
                Map<String, Object> dimensions = new LinkedHashMap<>(group);
                dimensions.put(TimeSeriesAggregationCalculator.AGGREGATION_DIMENSION, type.name());
                aggregated.add(new IndicatorDataPoint(dimensions, value, null, null, null,
                    numbers.size(), extremeMember(type, value, values)));
            }
        });
        return aggregated;
    }

    /** For MIN and MAX, the lowest country code holding {@code value}; null otherwise. */
    private static String extremeMember(AggregationType type, Object value, Map<String, Number> values) {
        if ((type != AggregationType.MIN && type != AggregationType.MAX) || !(value instanceof Number extreme)) {
            return null;
        }
        return values.entrySet().stream()
            .filter(entry -> entry.getValue().doubleValue() == extreme.doubleValue())
            .map(Map.Entry::getKey)
            .sorted()
            .findFirst()
            .orElse(null);
    }
}
