package eu.openaire.observatory.indicator;

import eu.openaire.observatory.indicator.model.SeriesAggregationType;
import eu.openaire.observatory.indicator.result.IndicatorDataPoint;
import eu.openaire.observatory.indicator.result.IndicatorResult;
import eu.openaire.observatory.indicator.support.SeriesAggregation;
import eu.openaire.observatory.indicator.support.SeriesAggregation.Summary;
import eu.openaire.observatory.indicator.support.SeriesAggregation.YearValue;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Computes one or more whole-series summary statistics ({@link SeriesAggregationType}) across an
 * entire time series — a different axis from {@code IndicatorQuery.aggregation}, which collapses
 * per-dimension values (e.g. per country) within a single period. Groups {@code result.data()} by
 * every dimension except "period" — so a multi-country series gets one summary per country, not one
 * number blended across countries and years together.
 *
 * <p>A summary is computed only from periods with a numeric value whose value is complete: a period
 * that {@link IndicatorResult#exclusions()} marks as {@code PARTIAL} for the group is skipped, since its
 * value was computed without some members and would understate the summary. Each summary point lists
 * the periods its value was computed from in {@code periods} (see {@link SeriesAggregation}); with
 * none, its value is null and the list empty.
 */
@Service
public class TimeSeriesAggregationCalculator {

    public static final String AGGREGATION_DIMENSION = "aggregation";

    public IndicatorResult summarize(IndicatorResult result, List<SeriesAggregationType> types) {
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
            List<YearValue> series = new ArrayList<>();
            for (IndicatorDataPoint point : group.getValue()) {
                Integer year = yearOf(point);
                if (year != null && point.value() instanceof Number value
                        && !result.isPartial(groupKey, IndicatorResult.periodOf(point))) {
                    series.add(new YearValue(year, value));
                }
            }

            for (SeriesAggregationType type : types) {
                Map<String, Object> dimensions = new LinkedHashMap<>(groupKey);
                dimensions.put(AGGREGATION_DIMENSION, type.name());
                Summary computed = SeriesAggregation.apply(type, series);
                summary.add(new IndicatorDataPoint(dimensions, computed.value(), null,
                    computed.years().stream().map(String::valueOf).toList(),
                    computed.extremeYear() == null ? null : String.valueOf(computed.extremeYear())));
            }
        }

        return result.withSummary(summary);
    }

    /** The point's period as a year; null when it has none or it isn't numeric. */
    private static Integer yearOf(IndicatorDataPoint point) {
        try {
            return Integer.parseInt(IndicatorResult.periodOf(point));
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
