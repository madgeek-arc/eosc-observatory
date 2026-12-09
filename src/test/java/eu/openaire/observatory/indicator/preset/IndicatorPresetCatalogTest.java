package eu.openaire.observatory.indicator.preset;

import eu.openaire.observatory.indicator.CatalogIndicatorDefinitionLookup;
import eu.openaire.observatory.indicator.IndicatorDefinitionCatalog;
import eu.openaire.observatory.indicator.model.AggregationType;
import eu.openaire.observatory.indicator.model.ScopeRollup;
import eu.openaire.observatory.indicator.model.SeriesAggregationType;
import eu.openaire.observatory.indicator.model.IndicatorFormat;
import eu.openaire.observatory.indicator.preset.view.CountryScope;
import eu.openaire.observatory.indicator.model.DimensionUsage;
import eu.openaire.observatory.indicator.model.FilterOperator;
import eu.openaire.observatory.indicator.model.IndicatorCodes;
import eu.openaire.observatory.indicator.model.IndicatorDefinition;
import eu.openaire.observatory.indicator.model.IndicatorGroup;
import eu.openaire.observatory.indicator.preset.view.PresetView;
import eu.openaire.observatory.indicator.preset.view.RenderStyle;
import eu.openaire.observatory.indicator.preset.view.RenderStyleOption;
import eu.openaire.observatory.indicator.preset.view.TimeScope;
import eu.openaire.observatory.indicator.preset.view.ViewQuery;
import eu.openaire.observatory.indicator.preset.view.ViewSelector;
import eu.openaire.observatory.indicator.query.IndicatorFilter;
import eu.openaire.observatory.indicator.query.IndicatorQuery;
import eu.openaire.observatory.indicator.query.TimeSeriesRequest;
import eu.openaire.observatory.indicator.survey.SurveyStatsToolIndicatorQueryHandler;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.entry;
import static org.assertj.core.api.Assertions.tuple;

class IndicatorPresetCatalogTest {

    private final IndicatorDefinitionCatalog definitionCatalog = new IndicatorDefinitionCatalog();
    private final IndicatorPresetCatalog catalog = new IndicatorPresetCatalog(definitionCatalog);
    private final PresetQueryService queries =
        new PresetQueryService(new CatalogIndicatorDefinitionLookup(definitionCatalog), null, null, null);

    @Test
    void everyViewDescribesThePayloadOfTheQueryItsCellRuns() {
        for (IndicatorPreset preset : catalog.getAll()) {
            for (PresetView view : preset.views()) {
                List<String> countries = view.countryScope() == CountryScope.SELECTED_COUNTRIES ? List.of("GR") : List.of();
                int yearFrom = view.timeScope() == TimeScope.TIME_RANGE ? 2021 : 2023;
                IndicatorQuery query = queries.toIndicatorQuery(preset, new PresetScope(countries, yearFrom, 2023, List.of()));
                var definition = definitionCatalog.get(query.indicatorCode());
                var aggregation = definition.defaultAggregation(query.groupBy());
                String cell = preset.id() + " " + view.countryScope() + "/" + view.timeScope();
                assertThat(view.format()).as(cell).isEqualTo(definition.resultShape(aggregation).format());
                assertThat(view.allowedSeriesAggregations()).as(cell).isEqualTo(
                    view.timeScope() == TimeScope.SINGLE_YEAR ? List.of()
                        : definition.seriesAggregations(aggregation).stream().filter(PresetView.SERIES_AGGREGATIONS::contains).toList());
            }
        }
    }

    @Test
    void coveragePresetsArePercentagesAcrossCountriesAndYesNoPerCountry() {
        IndicatorPreset oa2 = catalog.get("oa-2");
        List<SeriesAggregationType> shareSeries = List.of(
            SeriesAggregationType.AVG, SeriesAggregationType.MEDIAN, SeriesAggregationType.LAST, SeriesAggregationType.CHANGE);

        assertThat(oa2.indicatorCode()).isEqualTo(IndicatorCodes.COUNTRY_INITIATIVE_STATUS);
        assertThat(oa2.format()).isEqualTo(IndicatorFormat.PERCENTAGE);
        assertThat(oa2.viewFor(List.of(), 2023, 2023))
            .extracting(PresetView::format, PresetView::allowedSeriesAggregations)
            .containsExactly(IndicatorFormat.PERCENTAGE, List.of());
        assertThat(oa2.viewFor(List.of(), 2021, 2023))
            .extracting(PresetView::format, PresetView::allowedSeriesAggregations)
            .containsExactly(IndicatorFormat.PERCENTAGE, shareSeries);
        assertThat(oa2.viewFor(List.of("GR"), 2023, 2023))
            .extracting(PresetView::format, PresetView::allowedSeriesAggregations)
            .containsExactly(IndicatorFormat.YES_NO, List.of());
        assertThat(oa2.viewFor(List.of("GR"), 2021, 2023))
            .extracting(PresetView::format, PresetView::allowedSeriesAggregations)
            .containsExactly(IndicatorFormat.YES_NO, List.of());
        assertThat(oa2.allowedSeriesAggregations()).isEqualTo(shareSeries);
        assertThat(oa2.allowedAllCountriesAggregations()).isEmpty();
    }

    @Test
    void theAreaCountStatusMatrixCellIsDescribedAsYesNo() {
        PresetView matrix = catalog.get("nm-2").viewFor(List.of(), 2023, 2023);
        assertThat(matrix.format()).isEqualTo(IndicatorFormat.YES_NO);
        assertThat(catalog.get("nm-2").format()).isEqualTo(IndicatorFormat.NUMBER);
        assertThat(catalog.get("nm-2").viewFor(List.of(), 2021, 2023).allowedSeriesAggregations())
            .contains(SeriesAggregationType.AVG, SeriesAggregationType.MEDIAN);
    }

    @Test
    void nationalStatusPresetsAllowNoSeriesAggregation() {
        for (String id : List.of("oa-7", "oa-8", "dm-5", "sw-7")) {
            assertThat(catalog.get(id).views()).as(id)
                .allSatisfy(view -> assertThat(view.allowedSeriesAggregations()).isEmpty());
            assertThat(catalog.get(id).allowedSeriesAggregations()).as(id).isEmpty();
        }
    }

    @Test
    void shareStylesDisplayAsPercentagesWhileTheirPayloadStaysACount() {
        PresetView inv2Range = catalog.get("inv-2").viewFor(List.of(), 2021, 2023);
        assertThat(inv2Range.format()).isEqualTo(IndicatorFormat.CURRENCY);
        assertThat(inv2Range.renderStyles()).extracting(RenderStyleOption::label, RenderStyleOption::displayFormat)
            .containsExactly(tuple("Amount", null), tuple("Share", IndicatorFormat.PERCENTAGE));

        PresetView ost3Range = catalog.get("ost-3").viewFor(List.of("GR"), 2021, 2023);
        assertThat(ost3Range.renderStyles()).extracting(RenderStyleOption::displayFormat)
            .containsOnly(IndicatorFormat.PERCENTAGE);

        assertThat(catalog.get("oa-1").views())
            .allSatisfy(view -> assertThat(view.renderStyles()).extracting(RenderStyleOption::displayFormat).containsOnlyNulls());
    }

    @Test
    void containsSeventyPresets() {
        assertThat(catalog.getAll()).hasSize(70);
    }

    @Test
    void everyIdIsUnique() {
        Set<String> ids = new HashSet<>();
        for (IndicatorPreset preset : catalog.getAll()) {
            assertThat(ids.add(preset.id())).as("duplicate id: " + preset.id()).isTrue();
        }
    }

    @Test
    void everyIndicatorCodeResolvesInTheRealCatalog() {
        for (IndicatorPreset preset : catalog.getAll()) {
            assertThat(definitionCatalog.get(preset.indicatorCode()))
                .as("preset indicator '" + preset.id() + "' references indicatorCode " + preset.indicatorCode())
                .isNotNull();
        }
    }

    @Test
    void everyPresetFilterNamesADimensionTheIndicatorActuallyBinds() {
        for (IndicatorPreset preset : catalog.getAll()) {
            IndicatorDefinition indicator = definitionCatalog.get(preset.indicatorCode());
            Set<String> boundDimensions = indicator.dimensionBindings().stream()
                .map(binding -> binding.dimensionCode())
                .collect(java.util.stream.Collectors.toSet());
            for (String presetDimension : preset.presetFilters().keySet()) {
                assertThat(boundDimensions)
                    .as("preset indicator '" + preset.id() + "' filters dimension '" + presetDimension
                        + "' which " + preset.indicatorCode() + " doesn't bind")
                    .contains(presetDimension);
            }
        }
    }

    @Test
    void everyPresetHasAFullTwoByTwoOfViews() {
        for (IndicatorPreset preset : catalog.getAll()) {
            assertThat(preset.views())
                .as("views of preset indicator '" + preset.id() + "'")
                .hasSize(4);
            Set<String> cells = new HashSet<>();
            for (PresetView view : preset.views()) {
                assertThat(view.renderStyle()).as(preset.id() + " view render style").isNotNull();
                assertThat(cells.add(view.countryScope() + "/" + view.timeScope()))
                    .as("preset indicator '" + preset.id() + "' repeats the "
                        + view.countryScope() + "/" + view.timeScope() + " cell")
                    .isTrue();
            }
        }
    }

    @Test
    void everyViewSelectorNamesADimensionTheIndicatorCanGroupBy() {
        for (IndicatorPreset preset : catalog.getAll()) {
            IndicatorDefinition indicator = definitionCatalog.get(preset.indicatorCode());
            for (PresetView view : preset.views()) {
                if (view.selector() == null) {
                    continue;
                }
                boolean groupable = indicator.dimensionBindings().stream()
                    .anyMatch(binding -> binding.dimensionCode().equals(view.selector().dimension())
                        && binding.usages().contains(DimensionUsage.GROUP));
                assertThat(groupable)
                    .as("preset indicator '" + preset.id() + "' has a selector on '"
                        + view.selector().dimension() + "' which " + preset.indicatorCode()
                        + " can't group by")
                    .isTrue();
            }
        }
    }

    @Test
    void getReturnsNullForUnknownId() {
        assertThat(catalog.get("does-not-exist")).isNull();
    }

    @Test
    void resolvesFormatFromTheAllCountriesSingleYearViewOrElseTheDefinition() {
        for (IndicatorPreset preset : catalog.getAll()) {
            PresetView euYear = preset.viewFor(List.of(), 2023, 2023);
            IndicatorFormat expected = euYear != null && euYear.viewQuery() == null
                ? euYear.format()
                : definitionCatalog.get(preset.indicatorCode()).format();
            assertThat(preset.format())
                .as("format of preset indicator '" + preset.id() + "'")
                .isEqualTo(expected);
        }
    }

    @Test
    void presetIndicatorsAreReturnedInGroupOrder() {
        int previousGroupOrder = Integer.MIN_VALUE;
        for (IndicatorPreset presetIndicator : catalog.getAll()) {
            int groupOrder = presetIndicator.group().order();
            assertThat(groupOrder)
                .as("preset indicator '" + presetIndicator.id() + "' (" + presetIndicator.group() + ") breaks group order")
                .isGreaterThanOrEqualTo(previousGroupOrder);
            previousGroupOrder = groupOrder;
        }
    }

    @Test
    void presetIndicatorsWithinAGroupAreOrdered() {
        IndicatorGroup currentGroup = null;
        int previousOrder = Integer.MIN_VALUE;
        for (IndicatorPreset presetIndicator : catalog.getAll()) {
            if (presetIndicator.group() != currentGroup) {
                currentGroup = presetIndicator.group();
                previousOrder = Integer.MIN_VALUE;
            }
            assertThat(presetIndicator.order())
                .as("preset indicator '" + presetIndicator.id() + "' breaks order within " + currentGroup)
                .isGreaterThan(previousOrder);
            previousOrder = presetIndicator.order();
        }
    }

    @Test
    void firstAndLastPresetIndicatorsAreStable() {
        List<IndicatorPreset> all = catalog.getAll();
        assertThat(all.getFirst().id()).isEqualTo("oa-1");
        assertThat(all.getLast().id()).isEqualTo("osp-5");
    }

    @Test
    void distributionOfOaTypesPresetsExistAndAreFullWidth() {
        IndicatorPreset oaDistribution = catalog.get("oa-9");
        IndicatorPreset odDistribution = catalog.get("od-8");

        assertThat(oaDistribution).isNotNull();
        assertThat(oaDistribution.indicatorCode()).isEqualTo(IndicatorCodes.PUBLICATIONS_OA_LICENSE_STATUS_COUNT);
        assertThat(oaDistribution.views()).allMatch(PresetView::fullWidth);

        assertThat(odDistribution).isNotNull();
        assertThat(odDistribution.indicatorCode()).isEqualTo(IndicatorCodes.DATASETS_COUNT);
        assertThat(odDistribution.views()).allMatch(PresetView::fullWidth);
    }

    @Test
    void distributionPresetsCarryAnAccessTypeSelectorOnEveryView() {
        for (String id : List.of("oa-9", "od-8")) {
            IndicatorPreset preset = catalog.get(id);
            assertThat(preset.views()).as(id + " views").allSatisfy(view -> {
                assertThat(view.selector()).as(id + " " + view.renderStyle() + " selector").isNotNull();
                assertThat(view.selector().label()).isEqualTo("Access type");
            });
        }
        assertThat(catalog.get("oa-9").views().get(0).selector().dimension())
            .isEqualTo(IndicatorCodes.OA_LICENSE_STATUS_DIMENSION);
        assertThat(catalog.get("od-8").views().get(0).selector().dimension())
            .isEqualTo(IndicatorCodes.ACCESS_STATUS_DIMENSION);
    }

    @Test
    void everyOtherPresetIsNotFullWidth() {
        Set<String> fullWidthIds = Set.of(
            "oa-9", "od-8", "ost-1", "ost-2", "ost-4", "inv-1", "inv-2", "nm-1",
            "osp-1", "osp-2", "osp-5");
        for (IndicatorPreset preset : catalog.getAll()) {
            if (preset.id().equals("cs-1") || preset.id().equals("sw-1")
                    || preset.id().equals("nm-2") || preset.id().equals("osp-3")) {
                continue; // cs-1 asserted in cs1OnlyChoroplethMapViewIsFullWidth(); sw-1 only has its EU map view full-width; nm-2/osp-3 in areaCountPresetsOnlyMakeTheEuSingleYearCellFullWidth()
            }
            for (PresetView view : preset.views()) {
                boolean expectedFullWidth = fullWidthIds.contains(preset.id())
                    || view.renderStyle() == RenderStyle.MAP
                    || view.renderStyle() == RenderStyle.MAP_WITH_CHANGE_COUNT;
                assertThat(view.fullWidth())
                    .as(preset.id() + " " + view.renderStyle() + " fullWidth")
                    .isEqualTo(expectedFullWidth);
            }
        }
    }

    @Test
    void areaCountPresetsOnlyMakeTheEuSingleYearCellFullWidth() {
        for (String id : List.of("nm-2", "osp-3")) {
            for (PresetView view : catalog.get(id).views()) {
                assertThat(view.fullWidth())
                    .as(id + " " + view.countryScope() + "/" + view.timeScope())
                    .isEqualTo(view.countryScope() == CountryScope.ALL_COUNTRIES && view.timeScope() == TimeScope.SINGLE_YEAR);
            }
        }
    }

    @Test
    void cs1OnlyChoroplethMapViewIsFullWidth() {
        IndicatorPreset cs1 = catalog.get("cs-1");
        assertThat(cs1).isNotNull();
        for (PresetView view : cs1.views()) {
            boolean expectedFullWidth = view.renderStyle() == RenderStyle.CHOROPLETH_MAP_WITH_TOP_5;
            assertThat(view.fullWidth())
                .as(view.renderStyle() + " fullWidth")
                .isEqualTo(expectedFullWidth);
        }
    }

    @Test
    void toIndicatorQueryBuildsACountryFilterAndGroupsByCountryForSelectedCountries() {
        IndicatorQuery query = queries.toIndicatorQuery(
            catalog.get("oa-1"), new PresetScope(List.of("GR", "IT"), 2019, 2023, List.of()));

        assertThat(query.filters())
            .contains(new IndicatorFilter(IndicatorCodes.COUNTRY_DIMENSION, FilterOperator.IN, List.of("GR", "IT")));
        assertThat(query.groupBy()).containsExactly(IndicatorCodes.COUNTRY_DIMENSION);
    }

    @Test
    void toIndicatorQueryDoesNotGroupByCountryForAnAllCountriesScalarView() {
        // oa-1 ALL_COUNTRIES / SINGLE_YEAR view is SCALAR
        IndicatorQuery query = queries.toIndicatorQuery(catalog.get("oa-1"), new PresetScope(List.of(), 2023, 2023, List.of()));

        assertThat(query.groupBy()).isEmpty();
    }

    @Test
    void toIndicatorQueryDoesNotGroupByCountryForAnAllCountriesLineChartView() {
        // oa-1 ALL_COUNTRIES / TIME_RANGE view is LINE_CHART
        IndicatorQuery query = queries.toIndicatorQuery(catalog.get("oa-1"), new PresetScope(List.of(), 2019, 2023, List.of()));

        assertThat(query.groupBy()).isEmpty();
    }

    @Test
    void toIndicatorQueryGroupsByCountryForAnAllCountriesChoroplethView() {
        // cs-1 ALL_COUNTRIES / SINGLE_YEAR view is CHOROPLETH_MAP_WITH_TOP_5
        IndicatorQuery query = queries.toIndicatorQuery(catalog.get("cs-1"), new PresetScope(List.of(), 2023, 2023, List.of()));

        assertThat(query.groupBy()).containsExactly(IndicatorCodes.COUNTRY_DIMENSION);
        assertThat(query.filters()).noneMatch(f -> f.dimension().equals(IndicatorCodes.COUNTRY_DIMENSION));
    }

    @Test
    void toIndicatorQueryGroupsByCountryForAnAllCountriesMapView() {
        // oa-7 (NATIONAL_STATUS_VIEWS) ALL_COUNTRIES / SINGLE_YEAR view is MAP
        IndicatorQuery query = queries.toIndicatorQuery(catalog.get("oa-7"), new PresetScope(List.of(), 2023, 2023, List.of()));

        assertThat(query.groupBy()).containsExactly(IndicatorCodes.COUNTRY_DIMENSION);
    }

    // ---- distribution presets: the selector dimension is always grouped, so one series comes back
    //      per member and the UI shows the one the actor picked (oa-9 = publications.oa_license_status_count,
    //      whose classification breakdown the handler always applies). ------------------------------

    @Test
    void distributionPresetGroupsByTheSelectorDimensionAndClassificationForTheEuStackedColumnCell() {
        IndicatorQuery query = queries.toIndicatorQuery(catalog.get("oa-9"), new PresetScope(List.of(), 2023, 2023, List.of()));

        assertThat(query.groupBy())
            .containsExactly(IndicatorCodes.OA_LICENSE_STATUS_DIMENSION, IndicatorCodes.CLASSIFICATION_DIMENSION);
        assertThat(query.filters()).isEmpty();
        assertThat(query.timeSeries()).isEqualTo(new TimeSeriesRequest(2023, 2023, null));
    }

    @Test
    void distributionPresetGroupsByTheSelectorDimensionAndClassificationForTheEuTrendCell() {
        IndicatorQuery query = queries.toIndicatorQuery(catalog.get("oa-9"), new PresetScope(List.of(), 2019, 2023, List.of()));

        assertThat(query.groupBy())
            .containsExactly(IndicatorCodes.OA_LICENSE_STATUS_DIMENSION, IndicatorCodes.CLASSIFICATION_DIMENSION);
        assertThat(query.timeSeries()).isEqualTo(new TimeSeriesRequest(2019, 2023, null));
    }

    @Test
    void distributionPresetAddsCountryForTheSelectedCountriesCells() {
        IndicatorQuery singleYear = queries.toIndicatorQuery(catalog.get("oa-9"), new PresetScope(List.of("GR", "IT"), 2023, 2023, List.of()));
        assertThat(singleYear.groupBy())
            .containsExactly(IndicatorCodes.OA_LICENSE_STATUS_DIMENSION, IndicatorCodes.COUNTRY_DIMENSION);
        assertThat(singleYear.filters())
            .contains(new IndicatorFilter(IndicatorCodes.COUNTRY_DIMENSION, FilterOperator.IN, List.of("GR", "IT")));

        IndicatorQuery range = queries.toIndicatorQuery(catalog.get("oa-9"), new PresetScope(List.of("GR", "IT"), 2019, 2023, List.of()));
        assertThat(range.groupBy())
            .containsExactly(IndicatorCodes.OA_LICENSE_STATUS_DIMENSION, IndicatorCodes.COUNTRY_DIMENSION);
    }

    @Test
    void openDataDistributionPresetGroupsByAccessStatusAndClassificationOnBothEuCells() {
        IndicatorQuery stacked = queries.toIndicatorQuery(catalog.get("od-8"), new PresetScope(List.of(), 2023, 2023, List.of()));
        assertThat(stacked.groupBy())
            .containsExactly(IndicatorCodes.ACCESS_STATUS_DIMENSION, IndicatorCodes.CLASSIFICATION_DIMENSION);

        IndicatorQuery trend = queries.toIndicatorQuery(catalog.get("od-8"), new PresetScope(List.of(), 2019, 2023, List.of()));
        assertThat(trend.groupBy())
            .containsExactly(IndicatorCodes.ACCESS_STATUS_DIMENSION, IndicatorCodes.CLASSIFICATION_DIMENSION);
    }

    @Test
    void accessTypeTrendPresetsDoNotGroupTheirEuCellsByClassification() {
        for (String id : List.of("ost-3", "ost-4")) {
            for (PresetScope scope : List.of(
                    new PresetScope(List.of(), 2023, 2023, List.of()), new PresetScope(List.of(), 2019, 2023, List.of()))) {
                assertThat(queries.toIndicatorQuery(catalog.get(id), scope).groupBy()).as(id)
                    .doesNotContain(IndicatorCodes.CLASSIFICATION_DIMENSION);
            }
        }
    }

    @Test
    void investmentByAreaPresetGroupsByInvestmentAreaWithNoClassification() {
        // inv-2 backs on oa.financial_investment, which does not bind classification at all
        IndicatorQuery euSingle = queries.toIndicatorQuery(catalog.get("inv-2"), new PresetScope(List.of(), 2023, 2023, List.of()));
        assertThat(euSingle.groupBy()).containsExactly(IndicatorCodes.INVESTMENT_AREA_DIMENSION);
    }

    @Test
    void trendOfOpenAccessPresetGroupsByOaLicenseStatus() {
        // ost-3 backs on publications.count with an oaLicenseStatus selector on every view (OA split by licence)
        IndicatorQuery euRange = queries.toIndicatorQuery(catalog.get("ost-3"), new PresetScope(List.of(), 2019, 2023, List.of()));
        assertThat(euRange.groupBy()).containsExactly(IndicatorCodes.OA_LICENSE_STATUS_DIMENSION);
        assertThat(euRange.filters()).isEmpty();

        IndicatorQuery selected = queries.toIndicatorQuery(catalog.get("ost-3"), new PresetScope(List.of("GR"), 2019, 2023, List.of()));
        assertThat(selected.groupBy())
            .containsExactly(IndicatorCodes.OA_LICENSE_STATUS_DIMENSION, IndicatorCodes.COUNTRY_DIMENSION);
    }

    @Test
    void investmentsInEoscPresetsAreGroupedTogether() {
        assertThat(idsInGroup(IndicatorGroup.INVESTMENTS_IN_EOSC)).containsExactly("inv-1", "inv-2");
        assertThat(catalog.get("inv-1").group().wireValue()).isEqualTo("Investments in EOSC");
    }

    @Test
    void nonDistributionPresetDerivesGroupByExactlyAsBefore() {
        // oa-1 has no selector on any view — the legacy perCountryBreakdown() path
        assertThat(queries.toIndicatorQuery(catalog.get("oa-1"), new PresetScope(List.of(), 2023, 2023, List.of())).groupBy()).isEmpty();
        assertThat(queries.toIndicatorQuery(catalog.get("oa-1"), new PresetScope(List.of("GR"), 2023, 2023, List.of())).groupBy())
            .containsExactly(IndicatorCodes.COUNTRY_DIMENSION);
    }

    @Test
    void toIndicatorQueryTurnsTheYearRangeIntoATimeSeriesForATrendCapablePreset() {
        IndicatorQuery query = queries.toIndicatorQuery(
            catalog.get("oa-1"), new PresetScope(List.of(), 2019, 2023, List.of()));

        assertThat(query.timeSeries()).isEqualTo(new TimeSeriesRequest(2019, 2023, null));
    }

    @Test
    void toIndicatorQueryTurnsTheYearRangeIntoATimeSeriesForANationalStatusPreset() {
        // oa-8 backs country_initiative_status, now trend-capable like every other survey indicator.
        IndicatorQuery query = queries.toIndicatorQuery(
            catalog.get("oa-8"), new PresetScope(List.of(), 2019, 2023, List.of()));

        assertThat(query.timeSeries()).isEqualTo(new TimeSeriesRequest(2019, 2023, null));
        assertThat(query.filters()).noneMatch(f -> f.dimension().equals(IndicatorCodes.SURVEY_YEAR_DIMENSION));
    }

    @Test
    void everyNationalMonitoringPresetDeclaresTheMonitoringLegendLabels() {
        for (String id : List.of("oa-8", "od-7", "fair-6", "dm-6", "cs-7", "repo-7", "repo-9", "train-6", "sw-7")) {
            IndicatorPreset preset = catalog.get(id);
            assertThat(preset.valueLabels()).as(id).containsOnly(
                entry("true", "Has national monitoring"),
                entry("false", "Does not have national monitoring"));
            assertThat(preset.missingValueLabel()).as(id).isEqualTo("N/A");
        }
    }

    @Test
    void nationalPolicyPresetOnlyRelabelsTheGapFilledValue() {
        IndicatorPreset oa7 = catalog.get("oa-7");

        assertThat(oa7.valueLabels()).isEmpty();
        assertThat(oa7.missingValueLabel()).isEqualTo("N/A");
    }

    @Test
    void magnitudePresetDeclaresNoLegendLabels() {
        IndicatorPreset oa1 = catalog.get("oa-1");

        assertThat(oa1.valueLabels()).isEmpty();
        assertThat(oa1.missingValueLabel()).isNull();
    }

    @Test
    void catalogRejectsValueLabelsOnAPresetWhoseFormatIsNotAStatusFormat() {
        IndicatorPreset magnitudeWithLabels = new IndicatorPreset(
            "oa-1", "OA", IndicatorGroup.OPEN_ACCESS_PUBLICATIONS, List.of(), null,
            "publications.access_status_share", java.util.Map.of(),
            PresetValueLabels.forMissing("N/A"), 10);

        assertThatThrownBy(() -> IndicatorPresetCatalog.validateValueLabels(
                magnitudeWithLabels, definitionCatalog.get("publications.access_status_share")))
            .isInstanceOf(IllegalStateException.class)
            .hasMessageContaining("oa-1")
            .hasMessageContaining("declares value labels");
    }

    @Test
    void toIndicatorQueryRejectsASeriesAggregationThePresetDoesNotAllow() {
        assertThatThrownBy(() -> queries.toIndicatorQuery(
                catalog.get("oa-1"), new PresetScope(List.of(), 2019, 2023, List.of(SeriesAggregationType.SUM))))
            .isInstanceOf(SeriesAggregationNotAllowedException.class)
            .hasMessageContaining("oa-1")
            .hasMessageContaining("SUM");
    }

    @Test
    void toIndicatorQueryAcceptsAnAllowedSeriesAggregation() {
        assertThatCode(() -> queries.toIndicatorQuery(
                catalog.get("oa-1"), new PresetScope(List.of(), 2019, 2023, List.of(SeriesAggregationType.AVG, SeriesAggregationType.MEDIAN))))
            .doesNotThrowAnyException();
    }

    @Test
    void toIndicatorQueryRejectsAMissingYearTo() {
        assertThatThrownBy(() -> queries.toIndicatorQuery(catalog.get("oa-1"), new PresetScope(List.of(), 2019, null, List.of())))
            .isInstanceOf(InvalidPresetScopeException.class)
            .hasMessageContaining("yearTo");
    }

    @Test
    void toIndicatorQueryRejectsAMissingYearFromForATrendCapablePreset() {
        assertThatThrownBy(() -> queries.toIndicatorQuery(catalog.get("oa-1"), new PresetScope(List.of(), null, 2023, List.of())))
            .isInstanceOf(InvalidPresetScopeException.class)
            .hasMessageContaining("yearFrom");
    }

    @Test
    void toIndicatorQueryRejectsYearFromAfterYearTo() {
        assertThatThrownBy(() -> queries.toIndicatorQuery(catalog.get("oa-1"), new PresetScope(List.of(), 2024, 2023, List.of())))
            .isInstanceOf(InvalidPresetScopeException.class)
            .hasMessageContaining("yearFrom");
    }

    // ---- cross-cutting pages: Open Science Trends / National Monitoring / Open Science Policies ----

    @Test
    void theThreeCrossCuttingPagesEachHaveTheirInventoryPresets() {
        assertThat(idsInGroup(IndicatorGroup.OPEN_SCIENCE_TRENDS)).containsExactly("ost-1", "ost-2", "ost-3", "ost-4");
        assertThat(idsInGroup(IndicatorGroup.NATIONAL_MONITORING)).containsExactly("nm-1", "nm-2");
        assertThat(idsInGroup(IndicatorGroup.OPEN_SCIENCE_POLICIES))
            .containsExactly("osp-1", "osp-2", "osp-3", "osp-5");
    }

    @Test
    void areaCountPresetsQueryTheStatusMatrixForTheEuSingleYearCellAndCountsForTheOthers() {
        for (String id : List.of("nm-2", "osp-3")) {
            IndicatorPreset preset = catalog.get(id);
            IndicatorQuery matrix = queries.toIndicatorQuery(preset, new PresetScope(List.of(), 2023, 2023, List.of()));
            assertThat(matrix.indicatorCode()).isEqualTo(IndicatorCodes.COUNTRY_INITIATIVE_STATUS);
            assertThat(matrix.groupBy())
                .containsExactly(IndicatorCodes.COUNTRY_DIMENSION, IndicatorCodes.INITIATIVE_TYPE_DIMENSION);
            assertThat(matrix.filters()).extracting(IndicatorFilter::dimension)
                .containsExactly(IndicatorCodes.INITIATIVE_TYPE_DIMENSION);
            assertThat(matrix.timeSeries()).isEqualTo(new TimeSeriesRequest(2023, 2023, null));
            IndicatorFilter types = matrix.filters().stream()
                .filter(filter -> filter.dimension().equals(IndicatorCodes.INITIATIVE_TYPE_DIMENSION)).findFirst().orElseThrow();
            assertThat(types.operator()).isEqualTo(FilterOperator.IN);
            assertThat(types.values()).hasSize(12)
                .allSatisfy(type -> assertThat((String) type).endsWith(id.equals("nm-2") ? "_MONITORING_INITIATIVE" : "_POLICY"));

            IndicatorQuery selected = queries.toIndicatorQuery(preset, new PresetScope(List.of("GR"), 2023, 2023, List.of()));
            assertThat(selected.indicatorCode()).isEqualTo(preset.indicatorCode());
            assertThat(selected.groupBy()).containsExactly(IndicatorCodes.COUNTRY_DIMENSION);
            IndicatorQuery range = queries.toIndicatorQuery(preset, new PresetScope(List.of(), 2019, 2023, List.of()));
            assertThat(range.indicatorCode()).isEqualTo(preset.indicatorCode());
            assertThat(range.groupBy()).isEmpty();
        }
    }

    private IndicatorPreset presetWithViewQuery(ViewQuery viewQuery, ViewSelector selector) {
        PresetView view = new PresetView(
            CountryScope.ALL_COUNTRIES, TimeScope.SINGLE_YEAR,
            List.of(new RenderStyleOption(RenderStyle.COUNT_BY_AREA_WITH_AVERAGE, null)), selector, false, viewQuery, false, Set.of(), null, false, null, List.of(), List.of(), false);
        return IndicatorPreset.builder("test-1", "Test", IndicatorGroup.NATIONAL_MONITORING)
            .views(List.of(view)).indicatorCode(IndicatorCodes.MONITORED_AREAS_COUNT).order(1).build();
    }

    @Test
    void catalogRejectsTwoPresetsWithTheSameId() {
        IndicatorPreset first = presetWithViewQuery(null, null);
        IndicatorPreset second = IndicatorPreset.builder("test-1", "Other", IndicatorGroup.NATIONAL_MONITORING)
            .views(first.views()).indicatorCode(IndicatorCodes.MONITORED_AREAS_COUNT).order(2).build();

        assertThatThrownBy(() -> new IndicatorPresetCatalog(definitionCatalog, List.of(first, second)))
            .isInstanceOf(IllegalStateException.class)
            .hasMessageContaining("Duplicate preset indicator id: test-1");
    }

    private void assertCatalogRejects(IndicatorPreset preset, String messagePart) {
        assertThatThrownBy(() -> new IndicatorPresetCatalog(definitionCatalog, List.of(preset)))
            .isInstanceOf(IllegalStateException.class)
            .hasMessageContaining(messagePart);
    }

    @Test
    void aViewQueryMustNameAKnownIndicator() {
        assertCatalogRejects(presetWithViewQuery(
            new ViewQuery("no.such_indicator", Map.of(), List.of()), null), "unknown indicatorCode: no.such_indicator");
    }

    @Test
    void aViewQueryMayOnlyGroupByDimensionsTheIndicatorBindsForGrouping() {
        assertCatalogRejects(presetWithViewQuery(
            new ViewQuery(IndicatorCodes.COUNTRY_INITIATIVE_STATUS, Map.of(), List.of(IndicatorCodes.ACCESS_STATUS_DIMENSION)), null),
            "does not bind for GROUP");
    }

    @Test
    void aViewQueryMayOnlyPinDimensionsTheIndicatorBindsForFiltering() {
        assertCatalogRejects(presetWithViewQuery(
            new ViewQuery(IndicatorCodes.COUNTRY_INITIATIVE_STATUS,
                Map.of(IndicatorCodes.ACCESS_STATUS_DIMENSION, List.of("OA")), List.of()), null),
            "does not bind for FILTER");
    }

    @Test
    void aViewCannotCarryBothAViewQueryAndASelector() {
        assertCatalogRejects(presetWithViewQuery(
            new ViewQuery(IndicatorCodes.COUNTRY_INITIATIVE_STATUS, Map.of(), List.of(IndicatorCodes.COUNTRY_DIMENSION)),
            new ViewSelector(IndicatorCodes.INITIATIVE_TYPE_DIMENSION, null, List.of())), "both a viewQuery and a selector");
    }

    @Test
    void indicatorCodeForFollowsTheMatchedViewsQuery() {
        IndicatorPreset preset = catalog.get("nm-2");
        assertThat(preset.indicatorCodeFor(List.of(), 2023, 2023)).isEqualTo(IndicatorCodes.COUNTRY_INITIATIVE_STATUS);
        assertThat(preset.indicatorCodeFor(List.of("GR"), 2023, 2023)).isEqualTo(IndicatorCodes.MONITORED_AREAS_COUNT);
        assertThat(catalog.get("oa-1").indicatorCodeFor(List.of(), 2023, 2023)).isEqualTo(catalog.get("oa-1").indicatorCode());
    }

    @Test
    void byAreaPresetsPinEveryTopicAreaAndDeriveAnInitiativeTypeGroupBy() {
        // nm-1 ("… by Areas"): EU-wide single year -> group by initiativeType only, one series per area.
        IndicatorQuery euSingle = queries.toIndicatorQuery(catalog.get("nm-1"), new PresetScope(List.of(), 2023, 2023, List.of()));
        assertThat(euSingle.groupBy()).containsExactly(IndicatorCodes.INITIATIVE_TYPE_DIMENSION);
        assertThat(euSingle.filters()).anySatisfy(f -> {
            assertThat(f.dimension()).isEqualTo(IndicatorCodes.INITIATIVE_TYPE_DIMENSION);
            assertThat(f.operator()).isEqualTo(FilterOperator.IN);
            assertThat(f.values()).hasSize(12);
        });

        // selected countries -> initiativeType + country
        IndicatorQuery selected = queries.toIndicatorQuery(catalog.get("nm-1"), new PresetScope(List.of("GR", "IT"), 2023, 2023, List.of()));
        assertThat(selected.groupBy())
            .containsExactly(IndicatorCodes.INITIATIVE_TYPE_DIMENSION, IndicatorCodes.COUNTRY_DIMENSION);
    }

    @Test
    @Disabled("osp-6 is commented out of IndicatorPresetCatalog")
    void byCountriesAndAreasMatrixPresetGroupsByInitiativeType() {
        IndicatorQuery query = queries.toIndicatorQuery(catalog.get("osp-6"), new PresetScope(List.of(), 2023, 2023, List.of()));
        assertThat(query.groupBy()).contains(IndicatorCodes.INITIATIVE_TYPE_DIMENSION);
        assertThat(query.filters()).anySatisfy(f ->
            assertThat(f.dimension()).isEqualTo(IndicatorCodes.INITIATIVE_TYPE_DIMENSION));
    }

    @Test
    void ost1SelectedCountriesTimeRangeCellOffersARenderStyleSwitcherOverTheSameGroupBy() {
        IndicatorPreset ost1 = catalog.get("ost-1");
        PresetView switcherView = ost1.views().stream()
            .filter(view -> view.countryScope() == CountryScope.SELECTED_COUNTRIES && view.timeScope() == TimeScope.TIME_RANGE)
            .findFirst().orElseThrow();

        assertThat(switcherView.renderStyles()).extracting(RenderStyleOption::style).containsExactly(
            RenderStyle.YEAR_ADOPTED_TABLE, RenderStyle.COVERAGE_TREND, RenderStyle.LATEST_YEAR_YES_NO_TABLE);
        assertThat(switcherView.renderStyles()).extracting(RenderStyleOption::label).containsExactly(
            "Year adopted", "Coverage trend", "Latest year");

        // groupBy is derived from the cell/selector, not from which switcher option is on screen.
        IndicatorQuery query = queries.toIndicatorQuery(ost1, new PresetScope(List.of("GR", "IT"), 2019, 2023, List.of()));
        assertThat(query.groupBy()).containsExactly(
            IndicatorCodes.INITIATIVE_TYPE_DIMENSION, IndicatorCodes.COUNTRY_DIMENSION);
    }

    @Test
    void ost3AndOst4SelectedCountriesTimeRangeCellOffersAnAccessTypeAndOpenAccessShareSwitcher() {
        for (String id : List.of("ost-3", "ost-4")) {
            IndicatorPreset preset = catalog.get(id);
            PresetView switcherView = preset.views().stream()
                .filter(view -> view.countryScope() == CountryScope.SELECTED_COUNTRIES && view.timeScope() == TimeScope.TIME_RANGE)
                .findFirst().orElseThrow();

            assertThat(switcherView.renderStyles()).as(id).extracting(RenderStyleOption::style).containsExactly(
                RenderStyle.SHARE_MULTI_STACKED_COLUMN_CHARTS, RenderStyle.MULTI_SERIES_LINE_CHART);
            assertThat(switcherView.renderStyles()).as(id).extracting(RenderStyleOption::label).containsExactly(
                "Composition", "Open Access share");

            // groupBy stays [<access dimension>, country] regardless of which switcher option is on screen.
            String accessDimension = id.equals("ost-3")
                ? IndicatorCodes.OA_LICENSE_STATUS_DIMENSION : IndicatorCodes.ACCESS_STATUS_DIMENSION;
            IndicatorQuery query = queries.toIndicatorQuery(preset, new PresetScope(List.of("GR", "IT"), 2019, 2023, List.of()));
            assertThat(query.groupBy()).as(id).containsExactly(accessDimension, IndicatorCodes.COUNTRY_DIMENSION);
        }
    }

    @Test
    void everyAreaTrendPresetOffersTheSameThreeWaySwitcherAsOst1() {
        // nm-1 is the one exception — see nm1TimeRangeSwitcherOmitsCoverageTrend below.
        List<String> areaTrendPresetIds = List.of("ost-1", "ost-2", "osp-1", "osp-2", "osp-5");
        for (String id : areaTrendPresetIds) {
            IndicatorPreset preset = catalog.get(id);
            PresetView switcherView = preset.views().stream()
                .filter(view -> view.countryScope() == CountryScope.SELECTED_COUNTRIES && view.timeScope() == TimeScope.TIME_RANGE)
                .findFirst().orElseThrow();
            assertThat(switcherView.renderStyles()).as("preset " + id).extracting(RenderStyleOption::style).containsExactly(
                RenderStyle.YEAR_ADOPTED_TABLE, RenderStyle.COVERAGE_TREND, RenderStyle.LATEST_YEAR_YES_NO_TABLE);
            assertThat(switcherView.renderStyles()).as("preset " + id).extracting(RenderStyleOption::label).containsExactly(
                "Year adopted", "Coverage trend", "Latest year");
        }
    }

    @Test
    void nm1TimeRangeSwitcherOmitsCoverageTrend() {
        IndicatorPreset nm1 = catalog.get("nm-1");
        PresetView switcherView = nm1.views().stream()
            .filter(view -> view.countryScope() == CountryScope.SELECTED_COUNTRIES && view.timeScope() == TimeScope.TIME_RANGE)
            .findFirst().orElseThrow();

        assertThat(switcherView.renderStyles()).extracting(RenderStyleOption::style).containsExactly(
            RenderStyle.YEAR_ADOPTED_TABLE, RenderStyle.LATEST_YEAR_YES_NO_TABLE);
        assertThat(switcherView.renderStyles()).extracting(RenderStyleOption::label).containsExactly(
            "Year adopted", "Latest year");
    }

    @Test
    void researcherCoveragePresetFansOutPerPolicyAreaOverATimeSeries() {
        IndicatorPreset preset = catalog.get("osp-5");
        assertThat(preset.indicatorCode()).isEqualTo(IndicatorCodes.RESEARCHER_POLICY_COVERAGE);
        assertThat(definitionCatalog.get(preset.indicatorCode()).executionBinding().handlerKey())
            .isEqualTo(SurveyStatsToolIndicatorQueryHandler.HANDLER_KEY);

        IndicatorQuery allCountries = queries.toIndicatorQuery(preset, new PresetScope(List.of(), 2019, 2023, List.of()));
        assertThat(allCountries.timeSeries()).isNotNull();
        assertThat(allCountries.groupBy()).containsExactly(IndicatorCodes.INITIATIVE_TYPE_DIMENSION);

        IndicatorQuery selected = queries.toIndicatorQuery(preset, new PresetScope(List.of("GR", "IT"), 2019, 2023, List.of()));
        assertThat(selected.groupBy())
            .containsExactly(IndicatorCodes.INITIATIVE_TYPE_DIMENSION, IndicatorCodes.COUNTRY_DIMENSION);
    }

    @Test
    void researcherCoveragePresetIsAPercentageAcrossCountriesAndYesNoPerCountry() {
        IndicatorPreset osp5 = catalog.get("osp-5");
        List<SeriesAggregationType> shareSeries = List.of(
            SeriesAggregationType.AVG, SeriesAggregationType.MEDIAN, SeriesAggregationType.LAST, SeriesAggregationType.CHANGE);

        assertThat(osp5.format()).isEqualTo(IndicatorFormat.PERCENTAGE);
        assertThat(osp5.viewFor(List.of(), 2023, 2023))
            .extracting(PresetView::format, PresetView::allowedSeriesAggregations)
            .containsExactly(IndicatorFormat.PERCENTAGE, List.of());
        assertThat(osp5.viewFor(List.of(), 2021, 2023))
            .extracting(PresetView::format, PresetView::allowedSeriesAggregations)
            .containsExactly(IndicatorFormat.PERCENTAGE, shareSeries);
        assertThat(osp5.viewFor(List.of("GR"), 2023, 2023))
            .extracting(PresetView::format, PresetView::allowedSeriesAggregations)
            .containsExactly(IndicatorFormat.YES_NO, List.of());
        assertThat(osp5.viewFor(List.of("GR"), 2021, 2023))
            .extracting(PresetView::format, PresetView::allowedSeriesAggregations)
            .containsExactly(IndicatorFormat.YES_NO, List.of());
    }

    private List<String> idsInGroup(IndicatorGroup group) {
        return catalog.getAll().stream()
            .filter(preset -> preset.group() == group)
            .map(IndicatorPreset::id)
            .toList();
    }

    @Test
    void allCountriesAggregationsAreOfferedOnlyWhereEachCountryHasANumber() {
        List<String> offering = catalog.getAll().stream()
            .filter(preset -> preset.views().stream().anyMatch(view -> !view.allowedAllCountriesAggregations().isEmpty()))
            .map(IndicatorPreset::id)
            .sorted()
            .toList();

        assertThat(offering).containsExactlyInAnyOrder(
            "cs-1", "cs-3", "dm-2", "fair-2", "inv-1", "inv-2", "nm-2", "oa-1", "oa-3", "oa-9", "od-1", "od-3",
            "od-8", "osp-3", "ost-3", "ost-4", "repo-1", "repo-3", "sw-1", "sw-3", "train-2");
        for (IndicatorPreset preset : catalog.getAll()) {
            for (PresetView view : preset.views()) {
                if (!view.allowedAllCountriesAggregations().isEmpty()) {
                    assertThat(view.format()).as(preset.id()).isIn(
                        IndicatorFormat.NUMBER, IndicatorFormat.PERCENTAGE, IndicatorFormat.CURRENCY);
                }
            }
        }
    }

    @Test
    void theDistributionPresetsComputeTheirStatisticsWithoutTheClassificationBreakdown() {
        // the all-countries cells group by classification, which datasets.count can't group together with
        // country; the statistics fold it away, so every cell still offers them.
        for (String id : List.of("oa-9", "od-8")) {
            for (PresetView view : catalog.get(id).views()) {
                assertThat(view.statisticsFolded()).as(id).containsExactly(IndicatorCodes.CLASSIFICATION_DIMENSION);
                assertThat(view.allowedAllCountriesAggregations()).as(id + " " + view.countryScope() + "/" + view.timeScope())
                    .containsExactly(AggregationType.AVG, AggregationType.MEDIAN, AggregationType.MIN, AggregationType.MAX);
            }
        }
        assertThat(catalog.get("od-8").viewFor(List.of(), 2019, 2023).allowedSeriesAggregations())
            .isEqualTo(catalog.get("od-8").viewFor(List.of("GR"), 2019, 2023).allowedSeriesAggregations())
            .isNotEmpty();
    }

    @Test
    void theInvestmentByAreaPresetComputesItsStatisticsPerArea() {
        for (PresetView view : catalog.get("inv-2").views()) {
            String cell = view.countryScope() + "/" + view.timeScope();
            assertThat(view.statisticsFolded()).as(cell).isEmpty();
            assertThat(view.statisticsShareOf()).as(cell).isEqualTo(IndicatorCodes.INVESTMENT_AREA_DIMENSION);
            assertThat(view.allowedAllCountriesAggregations()).as(cell)
                .containsExactly(AggregationType.AVG, AggregationType.MEDIAN, AggregationType.MIN, AggregationType.MAX);
        }
    }

    @Test
    void thePresetListsAreWhatEveryViewThatComputesAnyComputes() {
        for (IndicatorPreset preset : catalog.getAll()) {
            for (PresetView view : preset.views()) {
                String cell = preset.id() + " " + view.countryScope() + "/" + view.timeScope();
                if (!view.allowedSeriesAggregations().isEmpty()) {
                    assertThat(view.allowedSeriesAggregations()).as(cell).isEqualTo(preset.allowedSeriesAggregations());
                }
                if (!view.allowedAllCountriesAggregations().isEmpty()) {
                    assertThat(view.allowedAllCountriesAggregations()).as(cell)
                        .isEqualTo(preset.allowedAllCountriesAggregations());
                }
            }
        }
    }

    private IndicatorPreset presetWithCells(PresetView... views) {
        return IndicatorPreset.builder("test-1", "Test", IndicatorGroup.NATIONAL_MONITORING)
            .views(List.of(views)).indicatorCode(catalog.get("oa-1").indicatorCode()).order(1).build();
    }

    @Test
    void aPresetOfferingAggregationsAcrossCountriesHasASelectedCountriesCellForEveryTimeScope() {
        assertCatalogRejects(presetWithCells(
                new PresetView(CountryScope.ALL_COUNTRIES, TimeScope.SINGLE_YEAR, RenderStyle.SCALAR),
                new PresetView(CountryScope.ALL_COUNTRIES, TimeScope.TIME_RANGE, RenderStyle.LINE_CHART),
                new PresetView(CountryScope.SELECTED_COUNTRIES, TimeScope.TIME_RANGE, RenderStyle.MULTI_SERIES_LINE_CHART)),
            "no SELECTED_COUNTRIES/SINGLE_YEAR cell");
    }

    @Test
    void aPresetOfferingTheWholeScopeValueHasAnAllCountriesCellForEveryTimeScope() {
        assertCatalogRejects(presetWithCells(
                new PresetView(CountryScope.ALL_COUNTRIES, TimeScope.SINGLE_YEAR, RenderStyle.SCALAR),
                new PresetView(CountryScope.SELECTED_COUNTRIES, TimeScope.SINGLE_YEAR, RenderStyle.PROGRESS_BARS),
                new PresetView(CountryScope.SELECTED_COUNTRIES, TimeScope.TIME_RANGE, RenderStyle.MULTI_SERIES_LINE_CHART)),
            "no ALL_COUNTRIES/TIME_RANGE cell");
    }

    @Test
    void noTimeRangeViewRunsAViewQuery() {
        for (IndicatorPreset preset : catalog.getAll()) {
            assertThat(preset.views()).as(preset.id())
                .noneMatch(view -> view.viewQuery() != null && view.timeScope() != TimeScope.SINGLE_YEAR);
        }
    }

    @Test
    void thePresetsOfferingAllCountriesAggregationsListThemAtPresetLevel() {
        List<String> offering = catalog.getAll().stream()
            .filter(preset -> !preset.allowedAllCountriesAggregations().isEmpty())
            .map(IndicatorPreset::id)
            .toList();

        assertThat(offering).hasSize(21).contains("oa-1", "inv-1", "od-8", "nm-2");
        assertThat(catalog.get("oa-1").allowedAllCountriesAggregations()).containsExactly(
            AggregationType.AVG, AggregationType.MEDIAN, AggregationType.MIN, AggregationType.MAX);
    }

    @Test
    void everyIndicatorDeclaresHowItsWholeScopeValueIsObtained() {
        var definitions = new eu.openaire.observatory.indicator.IndicatorDefinitionCatalog();
        Map<String, ScopeRollup> expected = Map.ofEntries(
            Map.entry("publications.access_status_share", ScopeRollup.DEDUPLICATED_SCOPE),
            Map.entry("publications.count", ScopeRollup.DEDUPLICATED_SCOPE),
            Map.entry("oa.financial_investment", ScopeRollup.RESPONDENT_SUM),
            Map.entry("oa.country_initiative_status", ScopeRollup.RESPONDENT_SHARE),
            Map.entry("oa.researcher_policy_coverage", ScopeRollup.RESEARCHER_WEIGHTED_SHARE),
            Map.entry("oa.monitored_areas_count", ScopeRollup.NONE),
            Map.entry("oa.country_policy_status", ScopeRollup.NONE));
        expected.forEach((code, rollup) -> assertThat(definitions.get(code).scopeRollup()).as(code).isEqualTo(rollup));
    }

    @Test
    void theWholeScopeValueIsAvailablePerCellFromTheIndicatorTheCellQueries() {
        IndicatorPreset policyAreas = catalog.get("nm-2");
        // the all-countries single-year cell is the yes/no matrix per area; every other cell counts areas
        assertThat(policyAreas.viewAt(CountryScope.ALL_COUNTRIES, TimeScope.SINGLE_YEAR).wholeScopeAvailable()).isTrue();
        assertThat(policyAreas.viewAt(CountryScope.SELECTED_COUNTRIES, TimeScope.SINGLE_YEAR).wholeScopeAvailable()).isFalse();
        assertThat(policyAreas.wholeScopeAvailable()).isTrue();

        for (CountryScope countryScope : CountryScope.values()) {
            assertThat(catalog.get("oa-1").viewAt(countryScope, TimeScope.TIME_RANGE).wholeScopeAvailable())
                .as("oa-1 %s", countryScope).isTrue();
        }
        assertThat(catalog.get("oa-7").wholeScopeAvailable()).isFalse();
    }

    @Test
    void computableKeepsOnlyWhatTheMatchedViewComputes() {
        PresetScope selectedRange = new PresetScope(List.of("GR"), 2021, 2023, List.of(SeriesAggregationType.AVG));

        assertThat(catalog.get("oa-2").computable(selectedRange).seriesAggregations()).isEmpty();
        assertThat(catalog.get("oa-1").computable(selectedRange).seriesAggregations())
            .containsExactly(SeriesAggregationType.AVG);
        assertThat(catalog.get("oa-1").computable(PresetScope.of(List.of(), 2023, 2023)
                .withSeriesAggregations(List.of(SeriesAggregationType.AVG))).seriesAggregations())
            .isEmpty();
    }

    @Test
    void thePresetIndicatorsDrawnAsSharesOfferSharesOverTheirSelectorOnEveryCellAndNoOtherDoes() {
        Map<String, String> shareOf = Map.of(
            "oa-9", "oaLicenseStatus", "od-8", "accessStatus", "ost-3", "oaLicenseStatus", "ost-4", "accessStatus",
            "inv-2", "investmentArea");
        assertThat(catalog.getAll()).filteredOn(preset -> !shareOf.containsKey(preset.id()))
            .allSatisfy(preset -> assertThat(preset.views()).as(preset.id())
                .allSatisfy(view -> assertThat(view.statisticsShareOf()).isNull()));
        shareOf.forEach((id, dimension) -> assertThat(catalog.get(id).views()).as(id).hasSize(4).allSatisfy(view -> {
            assertThat(view.statisticsShareOf()).isEqualTo(dimension);
            assertThat(view.statisticsFolded()).doesNotContain(dimension);
        }));
    }

    @Test
    void theSharePresetIndicatorsAreSharesAlreadyAndNoOtherIs() {
        assertThat(catalog.getAll()).allSatisfy(preset -> assertThat(preset.views()).as(preset.id())
            .allSatisfy(view -> assertThat(view.statisticsAlreadyShare())
                .isEqualTo(Set.of("oa-1", "od-1").contains(preset.id()))));
    }

    @Test
    void aShareDimensionCannotBeFolded() {
        PresetView view = new PresetView(CountryScope.ALL_COUNTRIES, TimeScope.SINGLE_YEAR, RenderStyle.SCALAR)
            .withStatisticsFolded("accessStatus");

        assertThatThrownBy(() -> view.withStatisticsShareOf("accessStatus"))
            .isInstanceOf(IllegalArgumentException.class);
    }
}
