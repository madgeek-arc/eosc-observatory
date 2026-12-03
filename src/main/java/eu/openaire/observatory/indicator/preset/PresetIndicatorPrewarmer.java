package eu.openaire.observatory.indicator.preset;

import eu.openaire.observatory.indicator.handler.HandlerKeys;
import eu.openaire.observatory.indicator.preset.view.CountryScope;
import eu.openaire.observatory.indicator.validation.ActorContext;
import eu.openaire.observatory.indicator.validation.IndicatorDefinitionLookup;
import eu.openaire.observatory.service.StakeholderService;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Warms the stats-tool's response cache for the preset indicators served by OpenAIRE, whose cold
 * queries take minutes. For each one it runs four query scopes: no countries and one country, each over
 * the configured year range and over its last year alone. It then computes every statistic the preset
 * indicator offers once per cell (both country scopes, the same two year ranges), one query at a time on
 * its own thread rather than in the slots user requests share. That sends the no-countries, per-country
 * and whole-scope queries of every view for those years.
 *
 * <p>Runs after startup, on {@code indicator.prewarm.cron}, and when the set of registered countries
 * changes (checked every {@code indicator.prewarm.registration-check}), since that set is part of
 * every no-countries query. One run at a time, on a thread of its own, one preset indicator after
 * another. A failed query is logged and skipped.
 */
@Component
@ConditionalOnProperty(name = "indicator.prewarm.enabled", havingValue = "true")
public class PresetIndicatorPrewarmer {

    private static final Logger logger = LoggerFactory.getLogger(PresetIndicatorPrewarmer.class);

    private final IndicatorPresetCatalog presets;
    private final IndicatorDefinitionLookup definitions;
    private final PresetQueryService presetQueries;
    private final PresetStatisticsService presetStatistics;
    private final ActorContext actor;
    private final StakeholderService stakeholders;
    private final int yearFrom;
    private final int yearTo;
    private final ExecutorService runner = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "preset-indicator-prewarm");
        thread.setDaemon(true);
        return thread;
    });
    private final AtomicBoolean running = new AtomicBoolean();
    private volatile List<String> warmedCountries;

    public PresetIndicatorPrewarmer(IndicatorPresetCatalog presets, IndicatorDefinitionLookup definitions,
                                    PresetQueryService presetQueries, PresetStatisticsService presetStatistics,
                                    ActorContext actor,
                                    StakeholderService stakeholders,
                                    @Value("${indicator.prewarm.year-from}") int yearFrom,
                                    @Value("${indicator.prewarm.year-to}") int yearTo) {
        if (yearFrom > yearTo) {
            throw new IllegalArgumentException("indicator.prewarm.year-from must not be after indicator.prewarm.year-to");
        }
        this.presets = presets;
        this.definitions = definitions;
        this.presetQueries = presetQueries;
        this.presetStatistics = presetStatistics;
        this.actor = actor;
        this.stakeholders = stakeholders;
        this.yearFrom = yearFrom;
        this.yearTo = yearTo;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void afterStartup() {
        start("startup");
    }

    @Scheduled(cron = "${indicator.prewarm.cron:0 0 3 * * *}")
    public void onSchedule() {
        start("schedule");
    }

    @Scheduled(fixedDelayString = "${indicator.prewarm.registration-check:PT15M}",
               initialDelayString = "${indicator.prewarm.registration-check:PT15M}")
    public void onRegistrationChange() {
        List<String> warmed = warmedCountries;
        if (warmed != null && !warmed.equals(registeredCountries())) {
            start("registered countries changed");
        }
    }

    @PreDestroy
    void shutdown() {
        runner.shutdownNow();
    }

    /** Starts a run unless one is in progress. */
    private void start(String reason) {
        if (!running.compareAndSet(false, true)) {
            logger.info("Preset indicator pre-warm ({}) skipped: a run is in progress", reason);
            return;
        }
        runner.execute(() -> {
            try {
                warm(reason);
            } finally {
                running.set(false);
            }
        });
    }

    void warm(String reason) {
        List<String> countries = registeredCountries();
        long start = System.nanoTime();
        logger.info("Preset indicator pre-warm ({}) started for {}-{}", reason, yearFrom, yearTo);
        int failed = 0;
        for (IndicatorPreset preset : openAirePresets()) {
            for (PresetScope scope : scopes(preset, countries)) {
                if (!warmOne(preset, describe(scope), () -> presetQueries.run(preset, scope, actor))) {
                    failed++;
                }
            }
            for (PresetStatisticsScope scope : statisticsScopes(preset)) {
                // one at a time on this thread: the users' slots for the per-country queries stay free
                if (!warmOne(preset, describe(scope), () -> presetStatistics.computeSequentially(preset, scope, actor))) {
                    failed++;
                }
            }
        }
        warmedCountries = countries;
        logger.info("Preset indicator pre-warm ({}) finished in {} min, {} queries failed", reason,
            (System.nanoTime() - start) / 60_000_000_000L, failed);
    }

    /** Runs {@code query}, logging how it went; whether it succeeded. */
    private static boolean warmOne(IndicatorPreset preset, String description, Runnable query) {
        long queryStart = System.nanoTime();
        try {
            query.run();
            logger.info("Pre-warmed preset indicator '{}' {} in {} s", preset.id(), description,
                (System.nanoTime() - queryStart) / 1_000_000_000);
            return true;
        } catch (RuntimeException e) {
            logger.warn("Pre-warming preset indicator '{}' {} failed: {}", preset.id(), description, e.getMessage());
            return false;
        }
    }

    private List<IndicatorPreset> openAirePresets() {
        return presets.getAll().stream()
            .filter(preset -> HandlerKeys.OPENAIRE_STATS_TOOL.equals(
                definitions.getRequired(preset.indicatorCode()).executionBinding().handlerKey()))
            .toList();
    }

    private List<PresetScope> scopes(IndicatorPreset preset, List<String> countries) {
        List<List<String>> selections = new ArrayList<>();
        selections.add(List.of());
        if (!countries.isEmpty()) {
            selections.add(List.of(countries.get(0)));
        }
        List<PresetScope> scopes = new ArrayList<>();
        for (List<String> selection : selections) {
            scopes.add(PresetScope.of(selection, yearFrom, yearTo));
            if (yearFrom != yearTo) {
                scopes.add(PresetScope.of(selection, yearTo, yearTo));
            }
        }
        return scopes;
    }

    /**
     * Every statistic the preset offers, once per cell: the statistics don't depend on the selection.
     * Empty when it offers none.
     */
    private List<PresetStatisticsScope> statisticsScopes(IndicatorPreset preset) {
        var aggregations = preset.allowedAllCountriesAggregations();
        boolean wholeScope = preset.wholeScopeAvailable();
        if (aggregations.isEmpty() && !wholeScope) {
            return List.of();
        }
        List<PresetStatisticsScope> scopes = new ArrayList<>();
        for (CountryScope countryScope : CountryScope.values()) {
            scopes.add(new PresetStatisticsScope(countryScope, yearFrom, yearTo, aggregations, wholeScope));
            if (yearFrom != yearTo) {
                scopes.add(new PresetStatisticsScope(countryScope, yearTo, yearTo, aggregations, wholeScope));
            }
        }
        return scopes;
    }

    private List<String> registeredCountries() {
        return stakeholders.getAllCountryCodes().stream().filter(Objects::nonNull).filter(code -> !code.isBlank()).toList();
    }

    private static String describe(PresetStatisticsScope scope) {
        return "statistics " + scope.countryScope() + " " + scope.yearFrom() + "-" + scope.yearTo();
    }

    private static String describe(PresetScope scope) {
        return (scope.countries().isEmpty() ? "all countries" : String.join(",", scope.countries()))
            + " " + scope.yearFrom() + "-" + scope.yearTo();
    }
}
