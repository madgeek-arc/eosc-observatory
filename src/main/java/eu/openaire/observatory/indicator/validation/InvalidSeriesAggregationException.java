package eu.openaire.observatory.indicator.validation;

import eu.openaire.observatory.indicator.model.SeriesAggregationType;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

@ResponseStatus(HttpStatus.BAD_REQUEST)
public class InvalidSeriesAggregationException extends IndicatorValidationException {
    public InvalidSeriesAggregationException(String code, SeriesAggregationType aggregation, String reason) {
        super("Series aggregation " + aggregation + " not allowed for indicator " + code + ": " + reason);
    }
}
