package eu.openaire.observatory.indicator.preset;

import eu.openaire.observatory.indicator.CatalogDimensionDefinitionLookup;
import eu.openaire.observatory.indicator.CatalogIndicatorDefinitionLookup;
import eu.openaire.observatory.indicator.IndicatorDefinitionCatalog;
import eu.openaire.observatory.indicator.dimension.AccessStatusDimensionMemberProvider;
import eu.openaire.observatory.indicator.dimension.DimensionMemberProviderRegistry;
import eu.openaire.observatory.indicator.dimension.GoldOaDimensionMemberProvider;
import eu.openaire.observatory.indicator.dimension.GreenOaDimensionMemberProvider;
import eu.openaire.observatory.indicator.dimension.InitiativeTypeDimensionMemberProvider;
import eu.openaire.observatory.indicator.dimension.InvestmentAreaDimensionMemberProvider;
import eu.openaire.observatory.indicator.dimension.OaLicenseStatusDimensionMemberProvider;
import eu.openaire.observatory.indicator.model.IndicatorDefinition;
import eu.openaire.observatory.indicator.preset.view.CountryScope;
import eu.openaire.observatory.indicator.preset.view.PresetView;
import eu.openaire.observatory.indicator.model.SeriesAggregationType;
import eu.openaire.observatory.indicator.query.IndicatorQuery;
import eu.openaire.observatory.indicator.validation.ActorContext;
import eu.openaire.observatory.indicator.validation.AllowAllIndicatorAuthorizationService;
import eu.openaire.observatory.indicator.validation.IndicatorQueryValidator;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.List;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Every preset indicator's query, in every country/time cell, passes the real query validator, so a
 * preset that conflicts with a definition's request rules fails here rather than on dashboard save.
 * Members are checked for every dimension whose provider needs no external service.
 */
class IndicatorPresetCompilationTest {

    private static final IndicatorDefinitionCatalog DEFINITIONS = new IndicatorDefinitionCatalog();
    private static final IndicatorPresetCatalog PRESETS = new IndicatorPresetCatalog(DEFINITIONS);
    private static final ActorContext ALLOW_ALL = level -> true;

    private static final IndicatorQueryValidator VALIDATOR = new IndicatorQueryValidator(
        new CatalogIndicatorDefinitionLookup(DEFINITIONS),
        new CatalogDimensionDefinitionLookup(DEFINITIONS),
        new AllowAllIndicatorAuthorizationService(),
        new DimensionMemberProviderRegistry(List.of(
            new InitiativeTypeDimensionMemberProvider(),
            new InvestmentAreaDimensionMemberProvider(),
            new AccessStatusDimensionMemberProvider(),
            new OaLicenseStatusDimensionMemberProvider(),
            new GoldOaDimensionMemberProvider(),
            new GreenOaDimensionMemberProvider())));

    private static final PresetQueryService QUERIES = new PresetQueryService(
        new CatalogIndicatorDefinitionLookup(DEFINITIONS), VALIDATOR, null, null);

    private static final List<List<String>> COUNTRY_SCOPES = List.of(List.of(), List.of("GR"), List.of("GR", "FR"));
    private static final List<int[]> YEAR_SCOPES = List.of(new int[]{2023, 2023}, new int[]{2021, 2023});

    static Stream<Arguments> presetCells() {
        return PRESETS.getAll().stream().flatMap(preset -> COUNTRY_SCOPES.stream().flatMap(countries ->
            YEAR_SCOPES.stream().map(years -> Arguments.of(preset.id(), countries, years[0], years[1]))));
    }

    @ParameterizedTest(name = "{0} countries={1} {2}-{3}")
    @MethodSource("presetCells")
    void compiles(String presetId, List<String> countries, int yearFrom, int yearTo) {
        IndicatorPreset preset = PRESETS.get(presetId);

        assertThatCode(() -> QUERIES.compile(preset, new PresetScope(countries, yearFrom, yearTo, null), ALLOW_ALL))
            .doesNotThrowAnyException();
    }

    @ParameterizedTest(name = "{0} countries={1} {2}-{3}")
    @MethodSource("presetCells")
    void compilesWithEveryAggregationThePresetIndicatorLists(String presetId, List<String> countries, int yearFrom, int yearTo) {
        IndicatorPreset preset = PRESETS.get(presetId);

        assertThatCode(() -> QUERIES.compile(preset, new PresetScope(countries, yearFrom, yearTo,
                preset.allowedSeriesAggregations()), ALLOW_ALL))
            .doesNotThrowAnyException();
    }

    @ParameterizedTest(name = "{0} countries={1} {2}-{3}")
    @MethodSource("presetCells")
    void compilesTheStatisticsQueriesOfEveryCell(String presetId, List<String> countries, int yearFrom, int yearTo) {
        IndicatorPreset preset = PRESETS.get(presetId);
        PresetView view = preset.viewFor(countries, yearFrom, yearTo);
        IndicatorDefinition queried = DEFINITIONS.get(preset.indicatorCodeFor(countries, yearFrom, yearTo));
        IndicatorQuery cell = preset.toCellQuery(queried, CountryScope.of(countries), yearFrom, yearTo);

        if (!view.allowedAllCountriesAggregations().isEmpty()) {
            assertThatCode(() -> VALIDATOR.compile(
                PresetStatisticsService.allCountriesQuery(cell, view.statisticsFolded()), ALLOW_ALL))
                .doesNotThrowAnyException();
        }
        if (view.wholeScopeAvailable()) {
            assertThatCode(() -> VALIDATOR.compile(PresetStatisticsService.wholeScopeQuery(cell, queried), ALLOW_ALL))
                .doesNotThrowAnyException();
        }
    }

    @Test
    void rejectsASeriesAggregationNotOnThePresetIndicatorsList() {
        assertThatThrownBy(() -> QUERIES.compile(
                PRESETS.get("oa-1"), new PresetScope(List.of(), 2021, 2023, List.of(SeriesAggregationType.SUM)), ALLOW_ALL))
            .isInstanceOf(SeriesAggregationNotAllowedException.class)
            .hasMessageContaining("oa-1")
            .hasMessageContaining("SUM");
    }

    @Test
    void skipsAListedSeriesAggregationOnASingleYearCell() {
        IndicatorQuery query = QUERIES.toIndicatorQuery(
            PRESETS.get("nm-2"), new PresetScope(List.of(), 2023, 2023, List.of(SeriesAggregationType.AVG)));

        assertThat(query.seriesAggregations()).isEmpty();
    }
}
