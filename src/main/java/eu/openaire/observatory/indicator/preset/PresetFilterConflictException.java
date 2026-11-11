package eu.openaire.observatory.indicator.preset;

import eu.openaire.observatory.indicator.validation.IndicatorValidationException;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

@ResponseStatus(HttpStatus.BAD_REQUEST)
public class PresetFilterConflictException extends IndicatorValidationException {
    public PresetFilterConflictException(String presetId, String dimensionCode) {
        super("Preset '" + presetId + "' already presets a filter on '" + dimensionCode
            + "' — the request must not filter that dimension itself");
    }
}
