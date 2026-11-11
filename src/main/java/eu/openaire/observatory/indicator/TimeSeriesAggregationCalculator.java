package eu.openaire.observatory.indicator;

import eu.openaire.observatory.indicator.model.AggregationType;
import eu.openaire.observatory.indicator.result.IndicatorDataPoint;
import eu.openaire.observatory.indicator.result.IndicatorResult;
import eu.openaire.observatory.indicator.support.NumericAggregation;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Computes one or more whole-series summary statistics (e.g. AVG, MEDIAN) across an entire time
 * series — a different axis from {@code IndicatorQuery.aggregation}, which collapses per-dimension
 * values (e.g. per country) within a single period. Groups {@code result.data()} by every dimension
 * except "period" — so a multi-country series gets one summary per country, not one number blended across
 * countries and years together.
 *
 * <p>A summary is computed only from periods with a numeric value whose value is complete: a period
 * that {@link IndicatorResult#exclusions()} marks as {@code PARTIAL} for the group is skipped, since its
 * value was computed without some members and would understate the summary. Each summary point lists
 * the periods it was computed from in {@code periods}; with none, its value is null and the list empty.
 */
@Service
public class TimeSeriesAggregationCalculator {

    public static final String AGGREGATION_DIMENSION = "aggregation";

    public IndicatorResult summarize(IndicatorResult result, List<AggregationType> types) {
        if (types.isEmpty()) {
            return result;
        }

        Map<Map<String, Object>, List<IndicatorDataPoint>> byGroup = new LinkedHashMap<>();
        for (IndicatorDataPoint point : result.data()) {
            byGroup.computeIfAbsent(IndicatorResult.seriesKey(point), k -> new ArrayList<>()).add(point);
        }

        List<IndicatorDataPoint> summary = new ArrayList<>();
        for (var group : byGroup.entrySet()) {
            Map<String, Object> groupKey = group.getKey();
            List<IndicatorDataPoint> used = group.getValue().stream()
                .filter(dp -> dp.value() instanceof Number)
                .filter(dp -> !result.isPartial(groupKey, IndicatorResult.periodOf(dp)))
                .sorted(Comparator.comparingInt(dp -> Integer.parseInt(IndicatorResult.periodOf(dp))))
                .toList();
            List<Number> values = used.stream().map(dp -> (Number) dp.value()).toList();
            List<String> periods = used.stream().map(IndicatorResult::periodOf).toList();

            for (AggregationType type : types) {
                Map<String, Object> dimensions = new LinkedHashMap<>(groupKey);
                dimensions.put(AGGREGATION_DIMENSION, type.name());
                summary.add(new IndicatorDataPoint(dimensions, NumericAggregation.apply(type, values), null, periods));
            }
        }

        return result.withSummary(summary);
    }
}
