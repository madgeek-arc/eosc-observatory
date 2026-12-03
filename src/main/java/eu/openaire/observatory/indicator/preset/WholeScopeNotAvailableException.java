package eu.openaire.observatory.indicator.preset;

import eu.openaire.observatory.indicator.validation.IndicatorValidationException;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

@ResponseStatus(HttpStatus.BAD_REQUEST)
public class WholeScopeNotAvailableException extends IndicatorValidationException {
    public WholeScopeNotAvailableException(String presetId) {
        super("Preset '" + presetId + "' has no value over the whole geographic scope: wholeScope can't be requested");
    }
}
