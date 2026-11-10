package eu.openaire.observatory.indicator.api;

import eu.openaire.observatory.indicator.preset.IndicatorPreset;

import java.util.List;

public record IndicatorPresetResponse(List<IndicatorPreset> indicatorPresets) {
}
