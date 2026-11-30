package eu.openaire.observatory.indicator.preset;

import eu.openaire.observatory.indicator.model.AggregationType;
import eu.openaire.observatory.indicator.validation.IndicatorValidationException;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

import java.util.List;

@ResponseStatus(HttpStatus.BAD_REQUEST)
public class AllCountriesAggregationNotAllowedException extends IndicatorValidationException {
    public AllCountriesAggregationNotAllowedException(String presetId, AggregationType aggregation, List<AggregationType> allowed) {
        super("Preset '" + presetId + "' does not allow the all-countries aggregation '" + aggregation + "' — allowed: " + allowed);
    }
}
