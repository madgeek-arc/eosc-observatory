package eu.openaire.observatory.indicator.result;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Visualization-neutral: no chart-library shapes leak out of the query service. */
public record IndicatorResult(
    IndicatorMetadata metadata,
    List<String> dimensions,
    List<IndicatorDataPoint> data,
    QueryExecutionMetadata execution,
    // Whole-series summary statistics (e.g. AVG/MEDIAN across every period in the queried range) —
    // see TimeSeriesAggregationCalculator. Empty unless the query set seriesAggregations; never
    // replaces `data`.
    List<IndicatorDataPoint> summary,
    // Dimension members left out of `data` for a period, e.g. because their survey question was paused.
    List<IndicatorExclusion> exclusions
) {
    /** The dimension key a time-series data point carries its period (the year, as a string) under. */
    public static final String PERIOD_DIMENSION = "period";

    public IndicatorResult {
        summary = summary != null ? summary : List.of();
        exclusions = exclusions != null ? exclusions : List.of();
    }

    public IndicatorResult(IndicatorMetadata metadata, List<String> dimensions, List<IndicatorDataPoint> data,
                            QueryExecutionMetadata execution, List<IndicatorDataPoint> summary) {
        this(metadata, dimensions, data, execution, summary, List.of());
    }

    public IndicatorResult(IndicatorMetadata metadata, List<String> dimensions, List<IndicatorDataPoint> data,
                            QueryExecutionMetadata execution) {
        this(metadata, dimensions, data, execution, List.of(), List.of());
    }

    public IndicatorResult withData(List<IndicatorDataPoint> data) {
        return new IndicatorResult(metadata, dimensions, data, execution, summary, exclusions);
    }

    public IndicatorResult withDimensionsAndData(List<String> dimensions, List<IndicatorDataPoint> data) {
        return new IndicatorResult(metadata, dimensions, data, execution, summary, exclusions);
    }

    public IndicatorResult withSummary(List<IndicatorDataPoint> summary) {
        return new IndicatorResult(metadata, dimensions, data, execution, summary, exclusions);
    }

    public IndicatorResult withDataAndSummary(List<IndicatorDataPoint> data, List<IndicatorDataPoint> summary) {
        return new IndicatorResult(metadata, dimensions, data, execution, summary, exclusions);
    }

    /** A copy whose execution metadata reports {@code coveredScope}. */
    public IndicatorResult withCoveredScope(CoveredScope coveredScope) {
        return new IndicatorResult(metadata, dimensions, data, execution.withCoveredScope(coveredScope), summary, exclusions);
    }

    /** A point's dimensions without {@link #PERIOD_DIMENSION}: the series it belongs to. */
    public static Map<String, Object> seriesKey(IndicatorDataPoint point) {
        Map<String, Object> key = new LinkedHashMap<>(point.dimensions());
        key.remove(PERIOD_DIMENSION);
        return key;
    }

    /** A point's period, as a string; {@code "null"} when it has none. */
    public static String periodOf(IndicatorDataPoint point) {
        return String.valueOf(point.dimensions().get(PERIOD_DIMENSION));
    }

    /** {@link #data()} split into series (see {@link #seriesKey}), each indexed by period, in encounter order. */
    public Map<Map<String, Object>, Map<String, IndicatorDataPoint>> seriesByPeriod() {
        Map<Map<String, Object>, Map<String, IndicatorDataPoint>> series = new LinkedHashMap<>();
        for (IndicatorDataPoint point : data) {
            series.computeIfAbsent(seriesKey(point), k -> new LinkedHashMap<>()).put(periodOf(point), point);
        }
        return series;
    }

    /** Whether an {@code OMITTED} exclusion accounts for the missing point of {@code seriesKey} in {@code period}. */
    public boolean isOmitted(Map<String, Object> seriesKey, String period) {
        return exclusions.stream().anyMatch(exclusion -> exclusion.appliesTo(seriesKey, period));
    }

    /** Whether a {@code PARTIAL} exclusion marks the value of {@code seriesKey} in {@code period} as incomplete. */
    public boolean isPartial(Map<String, Object> seriesKey, String period) {
        return exclusions.stream().anyMatch(exclusion -> exclusion.marksPartial(seriesKey, period));
    }
}
