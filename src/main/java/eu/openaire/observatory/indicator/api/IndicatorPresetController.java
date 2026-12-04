package eu.openaire.observatory.indicator.api;

import eu.openaire.observatory.indicator.preset.IndicatorPreset;
import eu.openaire.observatory.indicator.preset.IndicatorPresetCatalog;
import eu.openaire.observatory.indicator.preset.PresetQueryService;
import eu.openaire.observatory.indicator.preset.PresetStatisticsService;
import eu.openaire.observatory.indicator.preset.statistics.PresetStatistics;
import eu.openaire.observatory.indicator.result.IndicatorResult;
import eu.openaire.observatory.indicator.validation.ActorContext;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Duration;

@RestController
@RequestMapping(path = "indicators/presets", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Indicators")
public class IndicatorPresetController {

    private final IndicatorPresetCatalog presetCatalog;
    private final PresetQueryService presetQueries;
    private final PresetStatisticsService presetStatistics;
    private final ActorContext actorContext;
    private final CacheControl statisticsCacheControl;

    public IndicatorPresetController(
            IndicatorPresetCatalog presetCatalog, PresetQueryService presetQueries,
            PresetStatisticsService presetStatistics, ActorContext actorContext,
            @Value("${indicator.statistics.max-age:5m}") Duration statisticsMaxAge) {
        this.presetCatalog = presetCatalog;
        this.presetQueries = presetQueries;
        this.presetStatistics = presetStatistics;
        this.actorContext = actorContext;
        // private: the values pass through the actor's authorization
        this.statisticsCacheControl = CacheControl.maxAge(statisticsMaxAge).cachePrivate();
    }

    @Operation(summary = "List all indicator presets")
    @GetMapping
    public ResponseEntity<IndicatorPresetResponse> getPresets() {
        return ResponseEntity.ok(new IndicatorPresetResponse(presetCatalog.getAll()));
    }

    @Operation(summary = "Get a single indicator preset")
    @GetMapping("{id}")
    public ResponseEntity<IndicatorPreset> getPreset(@PathVariable String id) {
        IndicatorPreset preset = presetCatalog.get(id);
        if (preset == null) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok(preset);
    }

    @Operation(summary = "Run an indicator preset's query")
    @PostMapping("{id}/query")
    public ResponseEntity<IndicatorResult> queryPreset(
            @PathVariable String id, @RequestBody IndicatorPresetQueryRequest request) {
        IndicatorPreset preset = presetCatalog.get(id);
        if (preset == null) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok(presetQueries.run(preset, request.scope(), actorContext));
    }

    @Operation(summary = "Compute an indicator preset's statistics",
        description = "The statistics of the years, whatever countries are selected: a list of blocks, one per"
            + " kind: ACROSS_COUNTRIES (aggregations of the per-country values, from the selected-countries cell)"
            + " and WHOLE_SCOPE (the value over the whole geographic scope, from the all-countries cell). Each block"
            + " says how it was computed in its note.")
    @GetMapping("{id}/statistics")
    public ResponseEntity<PresetStatistics> presetStatistics(
            @PathVariable String id, @ParameterObject PresetStatisticsRequest request) {
        IndicatorPreset preset = presetCatalog.get(id);
        if (preset == null) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok()
            .cacheControl(statisticsCacheControl)
            .body(presetStatistics.compute(preset, request.scope(), actorContext));
    }
}
