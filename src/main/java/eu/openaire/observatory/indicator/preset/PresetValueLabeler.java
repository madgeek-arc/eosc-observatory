package eu.openaire.observatory.indicator.preset;

import eu.openaire.observatory.indicator.result.IndicatorDataPoint;
import eu.openaire.observatory.indicator.result.IndicatorResult;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Rewrites the raw values in a preset-query result to the display labels the preset declares
 * ({@link IndicatorPreset#labels()}), so the UI can use them straight as chart legend labels. Runs
 * after the whole {@code IndicatorQueryService.execute} pipeline — that is where
 * {@code TimeSeriesNormalizer} adds the gap-filled {@code null}s this also relabels — and only on
 * the preset paths ({@code POST /indicators/presets/{id}/query} and the whole-scope values of
 * {@code GET /indicators/presets/{id}/statistics}); the generic {@code POST /indicators/query} contract
 * keeps the raw values.
 */
@Component
public class PresetValueLabeler {

    public IndicatorResult relabel(IndicatorPreset preset, IndicatorResult result) {
        PresetValueLabels labels = preset.labels();
        if (labels.isEmpty()) {
            return result;
        }
        return result.withDataAndSummary(relabel(labels, result.data()), relabel(labels, result.summary()));
    }

    /** {@code points} with their values relabelled for {@code preset}, e.g. a statistics block's values. */
    public List<IndicatorDataPoint> relabel(IndicatorPreset preset, List<IndicatorDataPoint> points) {
        PresetValueLabels labels = preset.labels();
        return labels.isEmpty() ? points : relabel(labels, points);
    }

    private List<IndicatorDataPoint> relabel(PresetValueLabels labels, List<IndicatorDataPoint> points) {
        return points.stream().map(point -> relabelPoint(labels, point)).toList();
    }

    private IndicatorDataPoint relabelPoint(PresetValueLabels labels, IndicatorDataPoint point) {
        Object value = point.value();
        Object relabeled;
        if (value == null) {
            relabeled = labels.missingValue(); // may itself be null — then the point is unchanged
        } else if (value instanceof String raw) {
            relabeled = labels.values().getOrDefault(raw, raw);
        } else if (value instanceof Boolean flag) {
            String label = labels.values().get(flag.toString());
            relabeled = label != null ? label : flag;
        } else {
            relabeled = value; // numbers and the like are never legend categories
        }
        return relabeled == value ? point : point.withValue(relabeled);
    }
}
