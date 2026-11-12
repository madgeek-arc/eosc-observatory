package eu.openaire.observatory.indicator.preset;

import eu.openaire.observatory.indicator.model.PresetView;
import eu.openaire.observatory.indicator.model.SeriesAggregationType;
import eu.openaire.observatory.indicator.validation.IndicatorValidationException;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

import java.util.List;

@ResponseStatus(HttpStatus.BAD_REQUEST)
public class SeriesAggregationNotAllowedException extends IndicatorValidationException {
    public SeriesAggregationNotAllowedException(
            String presetId, PresetView view, SeriesAggregationType aggregation, List<SeriesAggregationType> allowed) {
        super("Preset '" + presetId + "' does not allow the series aggregation '" + aggregation + "' for "
            + (view == null ? "this scope" : "its " + view.countryScope() + "/" + view.timeScope() + " view")
            + " — allowed: " + allowed);
    }
}
