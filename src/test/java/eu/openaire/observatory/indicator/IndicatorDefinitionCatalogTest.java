package eu.openaire.observatory.indicator;

import eu.openaire.observatory.indicator.handler.HandlerKeys;
import eu.openaire.observatory.indicator.model.AggregationType;
import eu.openaire.observatory.indicator.model.DimensionUsage;
import eu.openaire.observatory.indicator.model.FilterOperator;
import eu.openaire.observatory.indicator.model.IndicatorCodes;
import eu.openaire.observatory.indicator.model.IndicatorValueType;
import eu.openaire.observatory.indicator.model.MissingPeriodHandling;
import eu.openaire.observatory.indicator.model.RenderHint;
import eu.openaire.observatory.indicator.model.ResultShape;
import eu.openaire.observatory.indicator.model.UnitType;
import eu.openaire.observatory.indicator.model.IndicatorFormat;
import eu.openaire.observatory.indicator.model.SeriesAggregationType;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class IndicatorDefinitionCatalogTest {

    private final IndicatorDefinitionCatalog catalog = new IndicatorDefinitionCatalog();

    @Test
    void containsAllSeventeenRealDefinitions() {
        assertThat(catalog.getAll()).hasSize(17);
        assertThat(catalog.getAll()).extracting("code").containsExactlyInAnyOrder(
            IndicatorCodes.PUBLICATIONS_COUNT, IndicatorCodes.PUBLICATIONS_ACCESS_STATUS_SHARE, IndicatorCodes.DATASETS_COUNT,
            IndicatorCodes.SOFTWARE_COUNT, IndicatorCodes.PUBLICATIONS_OA_LICENSE_STATUS_COUNT, IndicatorCodes.DATASETS_ACCESS_STATUS_SHARE,
            IndicatorCodes.FINANCIAL_INVESTMENT, IndicatorCodes.COUNTRY_INITIATIVE_STATUS,
            IndicatorCodes.COUNTRY_POLICY_STATUS, IndicatorCodes.MONITORED_AREAS_COUNT, IndicatorCodes.POLICY_AREAS_COUNT,
            IndicatorCodes.RESEARCHER_POLICY_COVERAGE,
            IndicatorCodes.LONG_TERM_PRESERVATION_COUNT, IndicatorCodes.CITIZEN_SCIENCE_NEW_PROJECTS_COUNT,
            IndicatorCodes.SOFTWARE_OPEN_SOURCE_SETS_COUNT,
            IndicatorCodes.COUNTRIES_WITH_VALIDATED_ANSWERS, IndicatorCodes.STAKEHOLDER_PARTICIPATING_COUNTRIES_COUNT
        );
    }

    @Test
    void nonNumericAndNonTimeSeriesIndicatorsHaveNoSeriesAggregations() {
        for (String code : List.of(IndicatorCodes.COUNTRY_POLICY_STATUS,
                IndicatorCodes.COUNTRIES_WITH_VALIDATED_ANSWERS, IndicatorCodes.STAKEHOLDER_PARTICIPATING_COUNTRIES_COUNT)) {
            assertThat(catalog.get(code).seriesAggregations()).as(code).isEmpty();
        }
        assertThat(catalog.get(IndicatorCodes.COUNTRY_INITIATIVE_STATUS).seriesAggregations(AggregationType.NONE)).isEmpty();
    }

    @Test
    void countryInitiativeStatusIsABooleanPerCountryAndAPercentageAcrossCountries() {
        var definition = catalog.get(IndicatorCodes.COUNTRY_INITIATIVE_STATUS);

        assertThat(definition.resultShape(AggregationType.NONE))
            .isEqualTo(new ResultShape(IndicatorValueType.BOOLEAN, UnitType.NONE, IndicatorFormat.YES_NO));
        assertThat(definition.resultShape(AggregationType.SHARE_TRUE))
            .isEqualTo(new ResultShape(IndicatorValueType.DECIMAL, UnitType.PERCENT, IndicatorFormat.PERCENTAGE));
        assertThat(definition.resultShape(AggregationType.COUNT_TRUE))
            .isEqualTo(new ResultShape(IndicatorValueType.INTEGER, UnitType.COUNT, IndicatorFormat.NUMBER));
        assertThat(definition.defaultAggregation(List.of(IndicatorCodes.COUNTRY_DIMENSION))).isEqualTo(AggregationType.NONE);
        assertThat(definition.defaultAggregation(List.of(IndicatorCodes.INITIATIVE_TYPE_DIMENSION))).isEqualTo(AggregationType.SHARE_TRUE);
        assertThat(definition.seriesAggregations(AggregationType.SHARE_TRUE)).containsExactly(
            SeriesAggregationType.AVG, SeriesAggregationType.MEDIAN, SeriesAggregationType.MIN, SeriesAggregationType.MAX,
            SeriesAggregationType.FIRST, SeriesAggregationType.LAST, SeriesAggregationType.CHANGE,
            SeriesAggregationType.AVG_ANNUAL_CHANGE);
    }

    @Test
    void researcherPolicyCoverageIsABooleanPerCountryAndAWeightedPercentageAcrossCountries() {
        var definition = catalog.get(IndicatorCodes.RESEARCHER_POLICY_COVERAGE);

        assertThat(definition.aggregationPolicy().allowedAggregations())
            .containsExactlyInAnyOrder(AggregationType.NONE, AggregationType.WEIGHTED_SHARE_TRUE);
        assertThat(definition.resultShape(AggregationType.NONE))
            .isEqualTo(new ResultShape(IndicatorValueType.BOOLEAN, UnitType.NONE, IndicatorFormat.YES_NO));
        assertThat(definition.resultShape(AggregationType.WEIGHTED_SHARE_TRUE))
            .isEqualTo(new ResultShape(IndicatorValueType.DECIMAL, UnitType.PERCENT, IndicatorFormat.PERCENTAGE));
        assertThat(definition.defaultAggregation(List.of(IndicatorCodes.INITIATIVE_TYPE_DIMENSION, IndicatorCodes.COUNTRY_DIMENSION)))
            .isEqualTo(AggregationType.NONE);
        assertThat(definition.defaultAggregation(List.of(IndicatorCodes.INITIATIVE_TYPE_DIMENSION)))
            .isEqualTo(AggregationType.WEIGHTED_SHARE_TRUE);
        assertThat(definition.seriesAggregations(AggregationType.NONE)).isEmpty();
        assertThat(definition.seriesAggregations(AggregationType.WEIGHTED_SHARE_TRUE)).containsExactly(
            SeriesAggregationType.AVG, SeriesAggregationType.MEDIAN, SeriesAggregationType.MIN, SeriesAggregationType.MAX,
            SeriesAggregationType.FIRST, SeriesAggregationType.LAST, SeriesAggregationType.CHANGE,
            SeriesAggregationType.AVG_ANNUAL_CHANGE);
    }

    @Test
    void onlyBooleansCollapsedAcrossADimensionAllowTheBooleanAggregations() {
        for (var definition : catalog.getAll()) {
            var allowed = definition.aggregationPolicy().allowedAggregations();
            boolean booleanAggregations = allowed.stream().anyMatch(AggregationType::collapsesBooleans);
            boolean collapsedBoolean = definition.valueType() == IndicatorValueType.BOOLEAN
                && definition.aggregationPolicy().collapsedDimension() != null;
            assertThat(booleanAggregations).as(definition.code()).isEqualTo(collapsedBoolean);
        }
    }

    @Test
    void percentagesHaveNoSumAndNoRelativeChange() {
        for (var definition : catalog.getAll()) {
            if (definition.resultShape(definition.aggregationPolicy().defaultAggregation()).format() == IndicatorFormat.PERCENTAGE) {
                assertThat(definition.seriesAggregations()).as(definition.code())
                    .contains(SeriesAggregationType.AVG, SeriesAggregationType.CHANGE)
                    .doesNotContain(SeriesAggregationType.SUM, SeriesAggregationType.RELATIVE_CHANGE, SeriesAggregationType.CAGR);
            }
        }
    }

    @Test
    void onlyFlowsAllowSumAcrossYears() {
        assertThat(catalog.get(IndicatorCodes.FINANCIAL_INVESTMENT).seriesAggregations())
            .containsExactly(SeriesAggregationType.values());
        assertThat(catalog.get(IndicatorCodes.MONITORED_AREAS_COUNT).seriesAggregations())
            .contains(SeriesAggregationType.AVG, SeriesAggregationType.CAGR)
            .doesNotContain(SeriesAggregationType.SUM);
        assertThat(catalog.get(IndicatorCodes.LONG_TERM_PRESERVATION_COUNT).seriesAggregations())
            .doesNotContain(SeriesAggregationType.SUM);
    }

    @Test
    void onlyOpenAireIndicatorsAllowComparison() {
        for (var definition : catalog.getAll()) {
            boolean openAire = definition.executionBinding().handlerKey().equals(HandlerKeys.OPENAIRE_STATS_TOOL);
            assertThat(definition.timePolicy().comparisonSupported()).as(definition.code()).isEqualTo(openAire);
        }
    }

    @Test
    void financialInvestmentIsCountryAndInvestmentAreaFilterableAndGroupableWithOptionalSurveyYearFilter() {
        var bindings = catalog.get(IndicatorCodes.FINANCIAL_INVESTMENT).dimensionBindings();
        assertThat(bindings).extracting("dimensionCode")
            .containsExactlyInAnyOrder(
                IndicatorCodes.COUNTRY_DIMENSION, IndicatorCodes.SURVEY_YEAR_DIMENSION, IndicatorCodes.INVESTMENT_AREA_DIMENSION
            );
        assertThat(bindings)
            .filteredOn(binding -> binding.dimensionCode().equals(IndicatorCodes.COUNTRY_DIMENSION))
            .extracting("usages")
            .containsExactly(Set.of(DimensionUsage.FILTER, DimensionUsage.GROUP));
        assertThat(bindings)
            .filteredOn(binding -> binding.dimensionCode().equals(IndicatorCodes.SURVEY_YEAR_DIMENSION))
            .extracting("requiredFilter")
            .containsExactly(false);
        assertThat(bindings)
            .filteredOn(binding -> binding.dimensionCode().equals(IndicatorCodes.INVESTMENT_AREA_DIMENSION))
            .extracting("requiredFilter")
            .containsExactly(false);
        assertThat(bindings)
            .filteredOn(binding -> binding.dimensionCode().equals(IndicatorCodes.INVESTMENT_AREA_DIMENSION))
            .extracting("usages")
            .containsExactly(Set.of(DimensionUsage.FILTER, DimensionUsage.GROUP));
        assertThat(catalog.get(IndicatorCodes.FINANCIAL_INVESTMENT).timePolicy().supported()).isTrue();
    }

    @Test
    void countryPolicyStatusRequiresInitiativeTypeAndHasAnOptionalSurveyYearFilter() {
        var bindings = catalog.get(IndicatorCodes.COUNTRY_POLICY_STATUS).dimensionBindings();
        assertThat(bindings).extracting("dimensionCode")
            .containsExactlyInAnyOrder(
                IndicatorCodes.INITIATIVE_TYPE_DIMENSION, IndicatorCodes.SURVEY_YEAR_DIMENSION, IndicatorCodes.COUNTRY_DIMENSION
            );
        assertThat(bindings)
            .filteredOn(binding -> binding.dimensionCode().equals(IndicatorCodes.INITIATIVE_TYPE_DIMENSION))
            .extracting("requiredFilter")
            .containsExactly(true);
        assertThat(bindings)
            .filteredOn(binding -> binding.dimensionCode().equals(IndicatorCodes.SURVEY_YEAR_DIMENSION))
            .extracting("requiredFilter")
            .containsExactly(false);
        assertThat(catalog.get(IndicatorCodes.COUNTRY_POLICY_STATUS).timePolicy().supported()).isTrue();
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {IndicatorCodes.MONITORED_AREAS_COUNT, IndicatorCodes.POLICY_AREAS_COUNT})
    void areaCountIndicatorsHaveAnOptionalSurveyYearFilterAndAreOptionallyCountryFilterable(String indicatorCode) {
        var bindings = catalog.get(indicatorCode).dimensionBindings();
        assertThat(bindings).extracting("dimensionCode")
            .containsExactlyInAnyOrder(IndicatorCodes.SURVEY_YEAR_DIMENSION, IndicatorCodes.COUNTRY_DIMENSION,
                IndicatorCodes.INITIATIVE_TYPE_DIMENSION);
        assertThat(bindings)
            .filteredOn(binding -> binding.dimensionCode().equals(IndicatorCodes.SURVEY_YEAR_DIMENSION))
            .extracting("requiredFilter")
            .containsExactly(false);
        assertThat(bindings)
            .filteredOn(binding -> binding.dimensionCode().equals(IndicatorCodes.COUNTRY_DIMENSION))
            .extracting("requiredFilter")
            .containsExactly(false);
        assertThat(catalog.get(indicatorCode).renderHint()).isEqualTo(RenderHint.ENTITY_MAP);
        assertThat(catalog.get(indicatorCode).timePolicy().supported()).isTrue();
    }

    @Test
    void softwareOpenSourceSetsCountIsDistinctFromSoftwareCount() {
        assertThat(catalog.get(IndicatorCodes.SOFTWARE_OPEN_SOURCE_SETS_COUNT)).isNotNull();
        assertThat(catalog.get(IndicatorCodes.SOFTWARE_OPEN_SOURCE_SETS_COUNT).executionBinding().handlerKey())
            .isEqualTo("survey-stats-tool");
        assertThat(catalog.get(IndicatorCodes.SOFTWARE_COUNT).executionBinding().handlerKey())
            .isEqualTo("openaire-stats-tool");
    }

    @Test
    void countryInitiativeStatusRequiresInitiativeTypeAndHasAnOptionalSurveyYearFilter() {
        var bindings = catalog.get(IndicatorCodes.COUNTRY_INITIATIVE_STATUS).dimensionBindings();
        assertThat(bindings).extracting("dimensionCode")
            .containsExactlyInAnyOrder(
                IndicatorCodes.INITIATIVE_TYPE_DIMENSION, IndicatorCodes.SURVEY_YEAR_DIMENSION, IndicatorCodes.COUNTRY_DIMENSION
            );
        assertThat(bindings)
            .filteredOn(binding -> binding.dimensionCode().equals(IndicatorCodes.INITIATIVE_TYPE_DIMENSION))
            .extracting("requiredFilter")
            .containsExactly(true);
        assertThat(bindings)
            .filteredOn(binding -> binding.dimensionCode().equals(IndicatorCodes.SURVEY_YEAR_DIMENSION))
            .extracting("requiredFilter")
            .containsExactly(false);
        assertThat(catalog.get(IndicatorCodes.COUNTRY_INITIATIVE_STATUS).timePolicy().supported()).isTrue();
    }

    @Test
    void countryInitiativeStatusUsesEntityMapRenderHint() {
        assertThat(catalog.get(IndicatorCodes.COUNTRY_INITIATIVE_STATUS).renderHint())
            .isEqualTo(RenderHint.ENTITY_MAP);
    }

    @Test
    void accessStatusShareRequiresAccessStatusFilterAndIsCountryFilterableAndGroupable() {
        var bindings = catalog.get(IndicatorCodes.PUBLICATIONS_ACCESS_STATUS_SHARE).dimensionBindings();
        assertThat(bindings).extracting("dimensionCode")
            .containsExactlyInAnyOrder(IndicatorCodes.ACCESS_STATUS_DIMENSION, IndicatorCodes.COUNTRY_DIMENSION);
        assertThat(bindings)
            .filteredOn(binding -> binding.dimensionCode().equals(IndicatorCodes.ACCESS_STATUS_DIMENSION))
            .extracting("requiredFilter")
            .containsExactly(true);
        assertThat(bindings)
            .filteredOn(binding -> binding.dimensionCode().equals(IndicatorCodes.ACCESS_STATUS_DIMENSION))
            .extracting("allowedOperators")
            .containsExactly(Set.of(FilterOperator.EQ, FilterOperator.IN, FilterOperator.NOT_EQ, FilterOperator.NOT_IN));
        assertThat(bindings)
            .filteredOn(binding -> binding.dimensionCode().equals(IndicatorCodes.COUNTRY_DIMENSION))
            .extracting("usages")
            .containsExactly(Set.of(DimensionUsage.FILTER, DimensionUsage.GROUP));
        assertThat(bindings)
            .filteredOn(binding -> binding.dimensionCode().equals(IndicatorCodes.COUNTRY_DIMENSION))
            .extracting("allowedOperators")
            .containsExactly(Set.of(FilterOperator.EQ, FilterOperator.IN));
    }

    @Test
    void publicationsCountIsCountryFilterableAndGroupable() {
        var bindings = catalog.get(IndicatorCodes.PUBLICATIONS_COUNT).dimensionBindings();
        assertThat(bindings).extracting("dimensionCode")
            .containsExactlyInAnyOrder(
                IndicatorCodes.ACCESS_STATUS_DIMENSION, IndicatorCodes.COUNTRY_DIMENSION,
                IndicatorCodes.CLASSIFICATION_DIMENSION, IndicatorCodes.FIELD_OF_SCIENCE_DIMENSION,
                IndicatorCodes.GOLD_OA_DIMENSION, IndicatorCodes.GREEN_OA_DIMENSION,
                IndicatorCodes.OA_LICENSE_STATUS_DIMENSION
            );
        assertThat(bindings)
            .filteredOn(binding -> binding.dimensionCode().equals(IndicatorCodes.COUNTRY_DIMENSION))
            .extracting("usages")
            .containsExactly(Set.of(DimensionUsage.FILTER, DimensionUsage.GROUP));
        assertThat(bindings)
            .filteredOn(binding -> binding.dimensionCode().equals(IndicatorCodes.COUNTRY_DIMENSION))
            .extracting("allowedOperators")
            .containsExactly(Set.of(FilterOperator.EQ, FilterOperator.IN));
    }

    @Test
    void publicationsCountGoldOaAndGreenOaAreFilterOnlyAndEqOnly() {
        var bindings = catalog.get(IndicatorCodes.PUBLICATIONS_COUNT).dimensionBindings();
        for (String dimensionCode : Set.of(IndicatorCodes.GOLD_OA_DIMENSION, IndicatorCodes.GREEN_OA_DIMENSION)) {
            assertThat(bindings)
                .filteredOn(binding -> binding.dimensionCode().equals(dimensionCode))
                .extracting("usages")
                .containsExactly(Set.of(DimensionUsage.FILTER));
            assertThat(bindings)
                .filteredOn(binding -> binding.dimensionCode().equals(dimensionCode))
                .extracting("allowedOperators")
                .containsExactly(Set.of(FilterOperator.EQ));
        }
    }

    @Test
    void oaLicenseStatusCountHasOptionalGroupableOaLicenseStatusAndIsCountryAndClassificationGroupable() {
        var bindings = catalog.get(IndicatorCodes.PUBLICATIONS_OA_LICENSE_STATUS_COUNT).dimensionBindings();
        assertThat(bindings).extracting("dimensionCode")
            .containsExactlyInAnyOrder(
                IndicatorCodes.OA_LICENSE_STATUS_DIMENSION, IndicatorCodes.CLASSIFICATION_DIMENSION, IndicatorCodes.COUNTRY_DIMENSION
            );
        assertThat(bindings)
            .filteredOn(binding -> binding.dimensionCode().equals(IndicatorCodes.COUNTRY_DIMENSION))
            .extracting("usages")
            .containsExactly(Set.of(DimensionUsage.FILTER, DimensionUsage.GROUP));
        assertThat(bindings)
            .filteredOn(binding -> binding.dimensionCode().equals(IndicatorCodes.OA_LICENSE_STATUS_DIMENSION))
            .extracting("requiredFilter")
            .containsExactly(false);
        assertThat(bindings)
            .filteredOn(binding -> binding.dimensionCode().equals(IndicatorCodes.OA_LICENSE_STATUS_DIMENSION))
            .extracting("usages")
            .containsExactly(Set.of(DimensionUsage.FILTER, DimensionUsage.GROUP));
        assertThat(bindings)
            .filteredOn(binding -> binding.dimensionCode().equals(IndicatorCodes.CLASSIFICATION_DIMENSION))
            .extracting("usages")
            .containsExactly(Set.of(DimensionUsage.GROUP));
    }

    @Test
    void oaLicenseStatusCountRoutesToOpenAireHandler() {
        assertThat(catalog.get(IndicatorCodes.PUBLICATIONS_OA_LICENSE_STATUS_COUNT).executionBinding().handlerKey())
            .isEqualTo("openaire-stats-tool");
    }

    @Test
    void publicationsCountClassificationAndFieldOfScienceAreFilterableAndGroupable() {
        var bindings = catalog.get(IndicatorCodes.PUBLICATIONS_COUNT).dimensionBindings();
        assertThat(bindings)
            .filteredOn(binding -> binding.dimensionCode().equals(IndicatorCodes.CLASSIFICATION_DIMENSION))
            .extracting("usages")
            .containsExactly(Set.of(DimensionUsage.FILTER, DimensionUsage.GROUP));
        assertThat(bindings)
            .filteredOn(binding -> binding.dimensionCode().equals(IndicatorCodes.FIELD_OF_SCIENCE_DIMENSION))
            .extracting("usages")
            .containsExactly(Set.of(DimensionUsage.FILTER, DimensionUsage.GROUP));
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {IndicatorCodes.DATASETS_COUNT, IndicatorCodes.SOFTWARE_COUNT})
    void entityCountIsCountryAndClassificationFilterableAndGroupableButNotFieldOfScience(String indicatorCode) {
        var definition = catalog.get(indicatorCode);
        assertThat(definition.executionBinding().handlerKey()).isEqualTo("openaire-stats-tool");

        var bindings = definition.dimensionBindings();
        assertThat(bindings).extracting("dimensionCode")
            .containsExactlyInAnyOrder(
                IndicatorCodes.ACCESS_STATUS_DIMENSION, IndicatorCodes.COUNTRY_DIMENSION, IndicatorCodes.CLASSIFICATION_DIMENSION
            );
        assertThat(bindings)
            .filteredOn(binding -> binding.dimensionCode().equals(IndicatorCodes.CLASSIFICATION_DIMENSION))
            .extracting("usages")
            .containsExactly(Set.of(DimensionUsage.FILTER, DimensionUsage.GROUP));
    }

    @Test
    void longTermPreservationCountIsCountryFilterableAndGroupableWithOptionalSurveyYearFilter() {
        var bindings = catalog.get(IndicatorCodes.LONG_TERM_PRESERVATION_COUNT).dimensionBindings();
        assertThat(bindings).extracting("dimensionCode")
            .containsExactlyInAnyOrder(IndicatorCodes.COUNTRY_DIMENSION, IndicatorCodes.SURVEY_YEAR_DIMENSION);
        assertThat(bindings)
            .filteredOn(binding -> binding.dimensionCode().equals(IndicatorCodes.COUNTRY_DIMENSION))
            .extracting("usages")
            .containsExactly(Set.of(DimensionUsage.FILTER, DimensionUsage.GROUP));
        assertThat(bindings)
            .filteredOn(binding -> binding.dimensionCode().equals(IndicatorCodes.SURVEY_YEAR_DIMENSION))
            .extracting("requiredFilter")
            .containsExactly(false);
        assertThat(catalog.get(IndicatorCodes.LONG_TERM_PRESERVATION_COUNT).timePolicy().supported()).isTrue();
    }

    @Test
    void citizenScienceNewProjectsCountIsCountryFilterableAndGroupableWithOptionalSurveyYearFilter() {
        var bindings = catalog.get(IndicatorCodes.CITIZEN_SCIENCE_NEW_PROJECTS_COUNT).dimensionBindings();
        assertThat(bindings).extracting("dimensionCode")
            .containsExactlyInAnyOrder(IndicatorCodes.COUNTRY_DIMENSION, IndicatorCodes.SURVEY_YEAR_DIMENSION);
        assertThat(bindings)
            .filteredOn(binding -> binding.dimensionCode().equals(IndicatorCodes.COUNTRY_DIMENSION))
            .extracting("usages")
            .containsExactly(Set.of(DimensionUsage.FILTER, DimensionUsage.GROUP));
        assertThat(bindings)
            .filteredOn(binding -> binding.dimensionCode().equals(IndicatorCodes.SURVEY_YEAR_DIMENSION))
            .extracting("requiredFilter")
            .containsExactly(false);
        assertThat(catalog.get(IndicatorCodes.CITIZEN_SCIENCE_NEW_PROJECTS_COUNT).timePolicy().supported()).isTrue();
    }

    @Test
    void countriesWithValidatedAnswersRequiresSurveyIdFilterAndIsOptionallyCountryFilterable() {
        var bindings = catalog.get(IndicatorCodes.COUNTRIES_WITH_VALIDATED_ANSWERS).dimensionBindings();
        assertThat(bindings).extracting("dimensionCode")
            .containsExactlyInAnyOrder(IndicatorCodes.SURVEY_ID_DIMENSION, IndicatorCodes.COUNTRY_DIMENSION);
        assertThat(bindings)
            .filteredOn(binding -> binding.dimensionCode().equals(IndicatorCodes.SURVEY_ID_DIMENSION))
            .extracting("requiredFilter")
            .containsExactly(true);
        assertThat(bindings)
            .filteredOn(binding -> binding.dimensionCode().equals(IndicatorCodes.COUNTRY_DIMENSION))
            .extracting("requiredFilter")
            .containsExactly(false);
    }

    @Test
    void stakeholderParticipatingCountriesCountIsOnlyOptionallyCountryFilterable() {
        var bindings = catalog.get(IndicatorCodes.STAKEHOLDER_PARTICIPATING_COUNTRIES_COUNT).dimensionBindings();
        assertThat(bindings).extracting("dimensionCode").containsExactly(IndicatorCodes.COUNTRY_DIMENSION);
        assertThat(bindings)
            .filteredOn(binding -> binding.dimensionCode().equals(IndicatorCodes.COUNTRY_DIMENSION))
            .extracting("requiredFilter")
            .containsExactly(false);
    }

    @Test
    void fifteenDefinitionsSupportTimeSeries() {
        Set<String> timeSeriesCapable = Set.of(
            IndicatorCodes.PUBLICATIONS_COUNT, IndicatorCodes.PUBLICATIONS_ACCESS_STATUS_SHARE, IndicatorCodes.DATASETS_COUNT,
            IndicatorCodes.SOFTWARE_COUNT, IndicatorCodes.PUBLICATIONS_OA_LICENSE_STATUS_COUNT, IndicatorCodes.DATASETS_ACCESS_STATUS_SHARE,
            IndicatorCodes.FINANCIAL_INVESTMENT, IndicatorCodes.LONG_TERM_PRESERVATION_COUNT,
            IndicatorCodes.CITIZEN_SCIENCE_NEW_PROJECTS_COUNT, IndicatorCodes.SOFTWARE_OPEN_SOURCE_SETS_COUNT,
            IndicatorCodes.COUNTRY_INITIATIVE_STATUS, IndicatorCodes.COUNTRY_POLICY_STATUS,
            IndicatorCodes.MONITORED_AREAS_COUNT, IndicatorCodes.POLICY_AREAS_COUNT,
            IndicatorCodes.RESEARCHER_POLICY_COVERAGE
        );

        assertThat(catalog.getAll())
            .filteredOn(definition -> timeSeriesCapable.contains(definition.code()))
            .hasSize(15)
            .allMatch(definition -> definition.timePolicy().supported());

        assertThat(catalog.getAll())
            .filteredOn(definition -> !timeSeriesCapable.contains(definition.code()))
            .hasSize(2)
            .noneMatch(definition -> definition.timePolicy().supported());
    }

    @Test
    void everyTimeSeriesIndicatorNullFillsMissingPeriods() {
        // A period with no datapoint is unknown, not a measured zero — for both the survey-backed
        // trend indicators (a year outside the surveyed range) and the OpenAIRE-backed ones (a
        // coverage gap). The non-time-series indicators omit gaps entirely.
        assertThat(catalog.getAll())
            .filteredOn(definition -> definition.timePolicy().supported())
            .allMatch(definition -> definition.timePolicy().missingPeriodHandling() == MissingPeriodHandling.NULL_FILL);

        assertThat(catalog.getAll())
            .filteredOn(definition -> !definition.timePolicy().supported())
            .allMatch(definition -> definition.timePolicy().missingPeriodHandling() == MissingPeriodHandling.OMIT);
    }

    @Test
    void unknownCodeReturnsNull() {
        assertThat(catalog.get("999")).isNull();
    }

    @Test
    void dimensionReturnsRegisteredDimensions() {
        assertThat(catalog.dimension("country")).isNotNull();
        assertThat(catalog.dimension("accessStatus")).isNotNull();
        assertThat(catalog.dimension("initiativeType")).isNotNull();
        assertThat(catalog.dimension("investmentArea")).isNotNull();
        assertThat(catalog.dimension("surveyId")).isNotNull();
        assertThat(catalog.dimension("surveyYear")).isNotNull();
        assertThat(catalog.dimension("classification")).isNotNull();
        assertThat(catalog.dimension("fieldOfScience")).isNotNull();
        assertThat(catalog.dimension("goldOA")).isNotNull();
        assertThat(catalog.dimension("greenOA")).isNotNull();
        assertThat(catalog.dimension("oaLicenseStatus")).isNotNull();
        assertThat(catalog.dimension("unknown")).isNull();
    }

    @Test
    void everyDimensionBoundByEveryDefinitionIsRegistered() {
        for (var definition : catalog.getAll()) {
            for (var binding : definition.dimensionBindings()) {
                assertThat(catalog.dimension(binding.dimensionCode()))
                    .as("dimension %s bound by %s must be registered", binding.dimensionCode(), definition.code())
                    .isNotNull();
            }
        }
    }
}
