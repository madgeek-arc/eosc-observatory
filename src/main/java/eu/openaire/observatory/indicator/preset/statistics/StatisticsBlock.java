package eu.openaire.observatory.indicator.preset.statistics;

import eu.openaire.observatory.indicator.model.IndicatorFormat;
import eu.openaire.observatory.indicator.result.IndicatorDataPoint;
import eu.openaire.observatory.indicator.result.IndicatorExclusion;

import java.util.List;

/**
 * One part of a statistics response: what it describes, how it was computed, the format of its values
 * (that of the aggregation the block's query ran, which may differ from the cell's own), the dimensions
 * keying its points, the members its query left out, and the values.
 */
public record StatisticsBlock(
    StatisticsKind kind,
    StatisticsNote note,
    IndicatorFormat format,
    List<String> dimensions,
    List<IndicatorExclusion> exclusions,
    List<IndicatorDataPoint> data
) {
    public StatisticsBlock {
        dimensions = List.copyOf(dimensions);
        exclusions = exclusions == null ? List.of() : List.copyOf(exclusions);
        data = List.copyOf(data);
    }
}
