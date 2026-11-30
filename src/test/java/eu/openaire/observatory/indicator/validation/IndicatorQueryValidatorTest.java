package eu.openaire.observatory.indicator.validation;

import eu.openaire.observatory.indicator.IndicatorFixtures;
import eu.openaire.observatory.indicator.dimension.DimensionMember;
import eu.openaire.observatory.indicator.dimension.DimensionMemberProvider;
import eu.openaire.observatory.indicator.dimension.DimensionMemberProviderRegistry;
import eu.openaire.observatory.indicator.dimension.DimensionMembers;
import eu.openaire.observatory.indicator.model.AggregationType;
import eu.openaire.observatory.indicator.model.SeriesAggregationType;
import eu.openaire.observatory.indicator.model.DimensionDefinition;
import eu.openaire.observatory.indicator.model.DimensionUsage;
import eu.openaire.observatory.indicator.model.FilterOperator;
import eu.openaire.observatory.indicator.model.IndicatorAccessLevel;
import eu.openaire.observatory.indicator.model.IndicatorDefinition;
import eu.openaire.observatory.indicator.model.IndicatorDimensionBinding;
import eu.openaire.observatory.indicator.plan.QuerySecurityScope;
import eu.openaire.observatory.indicator.query.ComparisonMode;
import eu.openaire.observatory.indicator.query.IndicatorFilter;
import eu.openaire.observatory.indicator.query.IndicatorQuery;
import eu.openaire.observatory.indicator.query.IndicatorQueryBuilder;
import eu.openaire.observatory.indicator.query.TimeSeriesRequest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.Mockito;

import java.time.Year;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class IndicatorQueryValidatorTest {

    private static final String COUNT_CODE = "publications.count";
    private static final String RATIO_CODE = "publications.acceptance_rate";
    private static final String NON_TIME_SERIES_CODE = "country.name";
    private static final String RESTRICTED_CODE = "publications.count.restricted";
    private static final String REQUIRED_FILTER_CODE = "publications.count.required_filter";
    private static final String COMPARABLE_RATIO_CODE = "publications.access_status_share";
    private static final String COMPARABLE_ATTRIBUTE_CODE = "country.name.timeseries";
    private static final String NON_COMPARABLE_COUNT_CODE = "publications.count.no_comparison";
    private static final String STATUS_FILTERABLE_CODE = "publications.count.status_filterable";
    private static final String SURVEY_YEAR_FILTERABLE_CODE = "survey.backed_measure";
    private static final String GROUP_REQUIRED_CODE = "publications.count.group_required";

    private final IndicatorDefinition countIndicator = IndicatorFixtures.countIndicator(COUNT_CODE);
    private final IndicatorDefinition ratioIndicator = IndicatorFixtures.ratioIndicator(RATIO_CODE);
    private final IndicatorDefinition nonTimeSeriesIndicator = IndicatorFixtures.nonTimeSeriesIndicator(NON_TIME_SERIES_CODE);
    private final IndicatorDefinition restrictedIndicator = IndicatorFixtures.restrictedIndicator(RESTRICTED_CODE);
    private final IndicatorDefinition requiredFilterIndicator = IndicatorFixtures.requiredFilterIndicator(REQUIRED_FILTER_CODE);
    private final IndicatorDefinition comparableRatioIndicator = IndicatorFixtures.timeSeriesRatioIndicator(COMPARABLE_RATIO_CODE);
    private final IndicatorDefinition comparableAttributeIndicator =
        IndicatorFixtures.timeSeriesAttributeIndicator(COMPARABLE_ATTRIBUTE_CODE);
    private final IndicatorDefinition nonComparableCountIndicator = IndicatorFixtures.withoutComparison(IndicatorFixtures.countIndicator(NON_COMPARABLE_COUNT_CODE));
    private final IndicatorDefinition statusFilterableIndicator = IndicatorFixtures.statusFilterableIndicator(STATUS_FILTERABLE_CODE);
    private final IndicatorDefinition surveyYearFilterableIndicator =
        IndicatorFixtures.surveyYearFilterableIndicator(SURVEY_YEAR_FILTERABLE_CODE);
    private final IndicatorDefinition groupRequiredIndicator = IndicatorFixtures.groupRequiredStatusIndicator(GROUP_REQUIRED_CODE);
    private final DimensionDefinition countryDimension = IndicatorFixtures.countryDimension();

    private final Map<String, IndicatorDefinition> definitionsByCode = List.of(
        countIndicator, ratioIndicator, nonTimeSeriesIndicator, restrictedIndicator, requiredFilterIndicator,
        comparableRatioIndicator, comparableAttributeIndicator, nonComparableCountIndicator, statusFilterableIndicator,
        surveyYearFilterableIndicator, groupRequiredIndicator
    ).stream().collect(Collectors.toMap(IndicatorDefinition::code, d -> d));

    private final IndicatorDefinitionLookup definitionLookup = code -> {
        var definition = definitionsByCode.get(code);
        if (definition == null) {
            throw new UnknownIndicatorException(code);
        }
        return definition;
    };

    private final DimensionDefinition statusDimension = IndicatorFixtures.statusDimension();
    private final DimensionDefinition surveyYearDimension = IndicatorFixtures.surveyYearDimension();

    private final DimensionDefinitionLookup dimensionLookup = code -> {
        if (IndicatorFixtures.COUNTRY_DIMENSION.equals(code)) {
            return countryDimension;
        }
        if (IndicatorFixtures.STATUS_DIMENSION.equals(code)) {
            return statusDimension;
        }
        if (IndicatorFixtures.SURVEY_YEAR_DIMENSION.equals(code)) {
            return surveyYearDimension;
        }
        throw new IllegalStateException("unexpected dimension in test: " + code);
    };

    /**
     * Fixture provider: only ACTIVE/INACTIVE are valid "status" filter values. Doesn't override
     * validCodes() — exercises DimensionMemberProvider's default implementation (derived from
     * search()) through the validator, not just a hand-rolled test double.
     */
    private static final class StatusDimensionMemberProvider implements DimensionMemberProvider {
        @Override
        public String dimensionCode() {
            return IndicatorFixtures.STATUS_DIMENSION;
        }

        @Override
        public DimensionMembers search(String indicatorCode, String searchText, int limit) {
            return new DimensionMembers(List.of(
                new DimensionMember("ACTIVE", "Active"),
                new DimensionMember("INACTIVE", "Inactive")
            ));
        }
    }

    /**
     * Fixture provider: knows only about 2023. The validator must NOT gate a surveyYear filter on
     * this list (unlike a closed enumeration) — a year the survey stats-tool lacks still compiles.
     */
    private static final class SurveyYearDimensionMemberProvider implements DimensionMemberProvider {
        @Override
        public String dimensionCode() {
            return IndicatorFixtures.SURVEY_YEAR_DIMENSION;
        }

        @Override
        public DimensionMembers search(String indicatorCode, String searchText, int limit) {
            return new DimensionMembers(List.of(new DimensionMember("2023", "2023")));
        }
    }

    private final DimensionMemberProviderRegistry memberProviders =
        new DimensionMemberProviderRegistry(List.of(new StatusDimensionMemberProvider(), new SurveyYearDimensionMemberProvider()));


    private final IndicatorQueryValidator validator = new IndicatorQueryValidator(
        definitionLookup, dimensionLookup, new AllowAllIndicatorAuthorizationService(), memberProviders
    );

    private static final ActorContext ALLOW_ALL = level -> true;
    private static final ActorContext DENY_RESTRICTED = level -> level != IndicatorAccessLevel.RESTRICTED;

    @Test
    void rejectsMalformedFiltersAndRepeatedDimensions() {
        List<IndicatorFilter> malformed = Arrays.asList(
            null,
            new IndicatorFilter(null, FilterOperator.EQ, List.of("GR")),
            new IndicatorFilter(" ", FilterOperator.EQ, List.of("GR")),
            new IndicatorFilter("country", null, List.of("GR")),
            new IndicatorFilter("country", FilterOperator.EQ, null),
            new IndicatorFilter("country", FilterOperator.IN, Arrays.asList("GR", null)),
            new IndicatorFilter("country", FilterOperator.EQ, List.of("GR", "GR"))
        );
        for (IndicatorFilter filter : malformed) {
            var query = new IndicatorQuery(COUNT_CODE, null, Arrays.asList(filter),
                null, null, null, null, null, null);
            assertThatThrownBy(() -> validator.compile(query, ALLOW_ALL))
                .isInstanceOf(InvalidFilterShapeException.class);
        }
        var repeated = IndicatorQueryBuilder.forIndicator(COUNT_CODE).withFilters(
            new IndicatorFilter("country", FilterOperator.EQ, List.of("GR")),
            new IndicatorFilter("country", FilterOperator.IN, List.of("DE"))).build();
        assertThatThrownBy(() -> validator.compile(repeated, ALLOW_ALL))
            .isInstanceOf(InvalidFilterShapeException.class).hasMessageContaining("country");
        var emptyRequired = IndicatorQueryBuilder.forIndicator(REQUIRED_FILTER_CODE).withFilters(
            new IndicatorFilter("country", FilterOperator.IN, List.of())).build();
        assertThatThrownBy(() -> validator.compile(emptyRequired, ALLOW_ALL))
            .isInstanceOf(InvalidFilterShapeException.class);
    }

    @ParameterizedTest
    @CsvSource({
        "EQ,1", "NOT_EQ,1", "GT,1", "GTE,1", "LT,1", "LTE,1", "CONTAINS,1", "STARTS_WITH,1",
        "BETWEEN,2", "IN,-1", "NOT_IN,-1", "IS_NULL,0", "IS_NOT_NULL,0"
    })
    void enforcesCardinalityForEveryOperator(FilterOperator operator, int cardinality) {
        var definition = Mockito.mock(IndicatorDefinition.class);
        var binding = new IndicatorDimensionBinding(
            "country", Set.of(DimensionUsage.FILTER),
            Set.of(FilterOperator.values()), false);
        Mockito.when(definition.dimensionBindings()).thenReturn(Set.of(binding));
        Mockito.when(definition.binding("country")).thenReturn(Optional.of(binding));
        Mockito.when(definition.aggregationPolicy()).thenReturn(countIndicator.aggregationPolicy());
        Mockito.when(definition.defaultAggregation(Mockito.anyList()))
            .thenReturn(countIndicator.aggregationPolicy().defaultAggregation());
        var dimension = Mockito.mock(DimensionDefinition.class);
        Mockito.when(dimension.supportedOperators()).thenReturn(Set.of(FilterOperator.values()));
        var compiler = new IndicatorQueryValidator(code -> definition, code -> dimension,
            new AllowAllIndicatorAuthorizationService(), new DimensionMemberProviderRegistry(List.of()));
        for (int size = 0; size <= 3; size++) {
            var query = IndicatorQueryBuilder.forIndicator(COUNT_CODE).withFilters(
                new IndicatorFilter("country", operator, Collections.nCopies(size, "GR"))).build();
            if (size == cardinality || (cardinality == -1 && size > 0)) {
                assertThat(compiler.compile(query, ALLOW_ALL).filters()).hasSize(1);
            } else {
                assertThatThrownBy(() -> compiler.compile(query, ALLOW_ALL))
                    .isInstanceOf(InvalidFilterShapeException.class).hasMessageContaining(operator.name());
            }
        }
    }

    @Test
    void membershipValuesAreDeduplicatedInOrderAndCopied() {
        for (FilterOperator operator : List.of(FilterOperator.IN, FilterOperator.NOT_IN)) {
            var values = new ArrayList<Object>(List.of("INACTIVE", "ACTIVE", "INACTIVE"));
            var query = IndicatorQueryBuilder.forIndicator(STATUS_FILTERABLE_CODE).withFilters(
                new IndicatorFilter("status", operator, values)).build();
            var resolved = validator.compile(query, ALLOW_ALL).filters().get(0).values();
            assertThat(resolved).containsExactly("INACTIVE", "ACTIVE");
            assertThat(values).containsExactly("INACTIVE", "ACTIVE", "INACTIVE");
            values.clear();
            assertThat(resolved).hasSize(2);
            assertThatThrownBy(() -> resolved.add("ACTIVE")).isInstanceOf(UnsupportedOperationException.class);
        }
    }

    @Test
    void equalityValuesAreCopiedWithoutChangingTheirRepresentation() {
        var values = new ArrayList<Object>(List.of(" gr "));
        var query = IndicatorQueryBuilder.forIndicator(COUNT_CODE).withFilters(
            new IndicatorFilter("country", FilterOperator.EQ, values)).build();
        var resolved = validator.compile(query, ALLOW_ALL).filters().get(0).values();
        values.clear();
        assertThat(resolved).containsExactly(" gr ");
        assertThatThrownBy(() -> resolved.add("DE")).isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void omittedFiltersStillMeanNoFilters() {
        var query = new IndicatorQuery(COUNT_CODE, null, null, null, null, null, null, null, null);
        assertThat(validator.compile(query, ALLOW_ALL).filters()).isEmpty();
    }

    @Test
    void surveyYearIsCanonicalizedWithoutMutatingInput() {
        var values = new ArrayList<Object>(List.of(" 2023 "));
        var query = IndicatorQueryBuilder.forIndicator(SURVEY_YEAR_FILTERABLE_CODE).withFilters(
            new IndicatorFilter(IndicatorFixtures.SURVEY_YEAR_DIMENSION, FilterOperator.EQ, values)).build();
        assertThat(validator.compile(query, ALLOW_ALL).filters().get(0).values()).containsExactly("2023");
        assertThat(values).containsExactly(" 2023 ");
    }

    private static IndicatorQuery baseQuery(String code) {
        return IndicatorQueryBuilder.forIndicator(code).build();
    }

    @Test
    void compileThrowsUnknownIndicatorExceptionForUnregisteredCode() {
        var query = baseQuery("does.not.exist");

        assertThatThrownBy(() -> validator.compile(query, ALLOW_ALL))
            .isInstanceOf(UnknownIndicatorException.class);
    }

    @Test
    void compileThrowsAccessDeniedExceptionWhenActorLacksAccess() {
        var query = baseQuery(RESTRICTED_CODE);

        assertThatThrownBy(() -> validator.compile(query, DENY_RESTRICTED))
            .isInstanceOf(IndicatorAccessDeniedException.class);
    }

    @Test
    void compileThrowsInvalidAggregationExceptionWhenAggregationNotAllowed() {
        var query = IndicatorQueryBuilder.forIndicator(COUNT_CODE)
            .withAggregation(AggregationType.LAST)
            .build();

        assertThatThrownBy(() -> validator.compile(query, ALLOW_ALL))
            .isInstanceOf(InvalidAggregationException.class);
    }

    @Test
    void compileRejectsTheOverallAggregationEvenForRatioIndicators() {
        for (String code : List.of(COUNT_CODE, RATIO_CODE)) {
            var query = IndicatorQueryBuilder.forIndicator(code)
                .withAggregation(AggregationType.OVERALL)
                .build();

            assertThatThrownBy(() -> validator.compile(query, ALLOW_ALL)).as(code)
                .isInstanceOf(InvalidAggregationException.class);
        }
    }

    @Test
    void compileSkipsAggregationCheckForRatioIndicators() {
        // NONE is the only allowed aggregation on the ratio fixture; querying without specifying
        // one must not fail even though the default resolves to NONE from the policy.
        var query = baseQuery(RATIO_CODE);

        var plan = validator.compile(query, ALLOW_ALL);

        assertThat(plan.definition().code()).isEqualTo(RATIO_CODE);
    }

    @Test
    void compileDefaultsSeriesAggregationsToEmptyListWhenOmitted() {
        var query = baseQuery(COUNT_CODE);

        var plan = validator.compile(query, ALLOW_ALL);

        assertThat(plan.seriesAggregations()).isEmpty();
    }

    @Test
    void compileResolvesSeriesAggregationsOntoThePlan() {
        var query = IndicatorQueryBuilder.forIndicator(COUNT_CODE)
            .withTimeSeries(new TimeSeriesRequest(2020, 2023, null))
            .withSeriesAggregations(SeriesAggregationType.AVG, SeriesAggregationType.SUM, SeriesAggregationType.CAGR)
            .build();

        var plan = validator.compile(query, ALLOW_ALL);

        assertThat(plan.seriesAggregations())
            .containsExactly(SeriesAggregationType.AVG, SeriesAggregationType.SUM, SeriesAggregationType.CAGR);
    }

    @Test
    void compileAcceptsAChangeSeriesAggregationOnARatio() {
        var query = IndicatorQueryBuilder.forIndicator(COMPARABLE_RATIO_CODE)
            .withTimeSeries(new TimeSeriesRequest(2020, 2023, null))
            .withSeriesAggregations(SeriesAggregationType.CHANGE, SeriesAggregationType.AVG_ANNUAL_CHANGE)
            .build();

        assertThat(validator.compile(query, ALLOW_ALL).seriesAggregations())
            .containsExactly(SeriesAggregationType.CHANGE, SeriesAggregationType.AVG_ANNUAL_CHANGE);
    }

    @Test
    void compileRejectsSumAndRelativeChangeOnAPercentage() {
        for (SeriesAggregationType type : List.of(
                SeriesAggregationType.SUM, SeriesAggregationType.RELATIVE_CHANGE, SeriesAggregationType.CAGR)) {
            var query = IndicatorQueryBuilder.forIndicator(COMPARABLE_RATIO_CODE)
                .withTimeSeries(new TimeSeriesRequest(2020, 2023, null))
                .withSeriesAggregations(type)
                .build();

            assertThatThrownBy(() -> validator.compile(query, ALLOW_ALL))
                .isInstanceOf(InvalidSeriesAggregationException.class)
                .hasMessageContaining(type.name());
        }
    }

    @Test
    void compileRejectsAnySeriesAggregationOnANonNumericIndicator() {
        var query = IndicatorQueryBuilder.forIndicator(COMPARABLE_ATTRIBUTE_CODE)
            .withTimeSeries(new TimeSeriesRequest(2020, 2023, null))
            .withSeriesAggregations(SeriesAggregationType.FIRST)
            .build();

        assertThatThrownBy(() -> validator.compile(query, ALLOW_ALL))
            .isInstanceOf(InvalidSeriesAggregationException.class);
    }

    @Test
    void compileRejectsASeriesAggregationOnAQueryThatIsNotATimeSeries() {
        var query = IndicatorQueryBuilder.forIndicator(COUNT_CODE)
            .withSeriesAggregations(SeriesAggregationType.AVG)
            .build();

        assertThatThrownBy(() -> validator.compile(query, ALLOW_ALL))
            .isInstanceOf(InvalidSeriesAggregationException.class)
            .hasMessageContaining("not a time series");
    }

    @Test
    void compileThrowsUnsupportedDimensionExceptionForUnknownGroupByDimension() {
        var query = IndicatorQueryBuilder.forIndicator(COUNT_CODE)
            .withGroupBy("publicationType")
            .build();

        assertThatThrownBy(() -> validator.compile(query, ALLOW_ALL))
            .isInstanceOf(UnsupportedDimensionException.class);
    }

    @Test
    void compileThrowsUnsupportedOperatorExceptionForDisallowedFilterOperator() {
        var query = IndicatorQueryBuilder.forIndicator(COUNT_CODE)
            .withFilters(new IndicatorFilter(IndicatorFixtures.COUNTRY_DIMENSION, FilterOperator.GT, List.of("GR")))
            .build();

        assertThatThrownBy(() -> validator.compile(query, ALLOW_ALL))
            .isInstanceOf(UnsupportedOperatorException.class);
    }

    @Test
    void compileThrowsInvalidFilterValueExceptionForUnknownValueOnClosedEnumerationDimension() {
        var query = IndicatorQueryBuilder.forIndicator(STATUS_FILTERABLE_CODE)
            .withFilters(new IndicatorFilter(IndicatorFixtures.STATUS_DIMENSION, FilterOperator.EQ, List.of("NOT_A_REAL_STATUS")))
            .build();

        assertThatThrownBy(() -> validator.compile(query, ALLOW_ALL))
            .isInstanceOf(InvalidFilterValueException.class);
    }

    @Test
    void compileThrowsInvalidFilterValueExceptionWhenOneOfSeveralInValuesIsUnknown() {
        var query = IndicatorQueryBuilder.forIndicator(STATUS_FILTERABLE_CODE)
            .withFilters(new IndicatorFilter(IndicatorFixtures.STATUS_DIMENSION, FilterOperator.IN, List.of("ACTIVE", "NOT_A_REAL_STATUS")))
            .build();

        assertThatThrownBy(() -> validator.compile(query, ALLOW_ALL))
            .isInstanceOf(InvalidFilterValueException.class);
    }

    @Test
    void compileRejectsSeveralFilterValuesWithoutGroupingWhenTheBindingRequiresIt() {
        var query = IndicatorQueryBuilder.forIndicator(GROUP_REQUIRED_CODE)
            .withFilters(new IndicatorFilter(IndicatorFixtures.STATUS_DIMENSION, FilterOperator.IN, List.of("ACTIVE", "INACTIVE")))
            .build();

        assertThatThrownBy(() -> validator.compile(query, ALLOW_ALL))
            .isInstanceOf(InvalidFilterShapeException.class)
            .hasMessageContaining(IndicatorFixtures.STATUS_DIMENSION);
    }

    @Test
    void compileAcceptsSeveralFilterValuesWhenTheDimensionIsGroupedBy() {
        var query = IndicatorQueryBuilder.forIndicator(GROUP_REQUIRED_CODE)
            .withFilters(new IndicatorFilter(IndicatorFixtures.STATUS_DIMENSION, FilterOperator.IN, List.of("ACTIVE", "INACTIVE")))
            .withGroupBy(IndicatorFixtures.STATUS_DIMENSION)
            .build();

        assertThat(validator.compile(query, ALLOW_ALL).groupBy()).hasSize(1);
    }

    @Test
    void compileAcceptsASingleFilterValueWithoutGroupingWhenTheBindingRequiresGroupingForSeveral() {
        var query = IndicatorQueryBuilder.forIndicator(GROUP_REQUIRED_CODE)
            .withFilters(new IndicatorFilter(IndicatorFixtures.STATUS_DIMENSION, FilterOperator.IN, List.of("ACTIVE")))
            .build();

        assertThat(validator.compile(query, ALLOW_ALL).filters()).hasSize(1);
    }

    @Test
    void compileSucceedsForKnownValueOnClosedEnumerationDimension() {
        var query = IndicatorQueryBuilder.forIndicator(STATUS_FILTERABLE_CODE)
            .withFilters(new IndicatorFilter(IndicatorFixtures.STATUS_DIMENSION, FilterOperator.EQ, List.of("ACTIVE")))
            .build();

        var plan = validator.compile(query, ALLOW_ALL);

        assertThat(plan.filters()).hasSize(1);
    }

    @Test
    void compileDoesNotValidateFilterValuesWhenNoDimensionMemberProviderIsRegistered() {
        // "country" has no registered DimensionMemberProvider in this test's minimal registry (unlike
        // production, where CountryDimensionMemberProvider IS registered and would validate this) —
        // there's nothing to check a value against, so it must not be rejected.
        var query = IndicatorQueryBuilder.forIndicator(COUNT_CODE)
            .withFilters(new IndicatorFilter(IndicatorFixtures.COUNTRY_DIMENSION, FilterOperator.EQ, List.of("NOT_A_REAL_COUNTRY")))
            .build();

        var plan = validator.compile(query, ALLOW_ALL);

        assertThat(plan.filters()).hasSize(1);
    }

    @Test
    void compileAcceptsASurveyYearOutsideTheProvidersMemberList() {
        // The provider knows only 2023; a dashboard configured for an earlier year must still compile,
        // degrading to null data downstream rather than being rejected here.
        var query = IndicatorQueryBuilder.forIndicator(SURVEY_YEAR_FILTERABLE_CODE)
            .withFilters(new IndicatorFilter(IndicatorFixtures.SURVEY_YEAR_DIMENSION, FilterOperator.EQ, List.of("2019")))
            .build();

        var plan = validator.compile(query, ALLOW_ALL);

        assertThat(plan.filters()).hasSize(1);
    }

    @Test
    void compileAcceptsTheCurrentYearAsASurveyYearEvenWithNoSurveyForItYet() {
        var query = IndicatorQueryBuilder.forIndicator(SURVEY_YEAR_FILTERABLE_CODE)
            .withFilters(new IndicatorFilter(
                IndicatorFixtures.SURVEY_YEAR_DIMENSION, FilterOperator.EQ, List.of(String.valueOf(Year.now().getValue()))))
            .build();

        assertThat(validator.compile(query, ALLOW_ALL).filters()).hasSize(1);
    }

    @Test
    void compileRejectsANonIntegerSurveyYear() {
        var query = IndicatorQueryBuilder.forIndicator(SURVEY_YEAR_FILTERABLE_CODE)
            .withFilters(new IndicatorFilter(IndicatorFixtures.SURVEY_YEAR_DIMENSION, FilterOperator.EQ, List.of("not-a-year")))
            .build();

        assertThatThrownBy(() -> validator.compile(query, ALLOW_ALL))
            .isInstanceOf(InvalidFilterValueException.class);
    }

    @Test
    void compileRejectsASurveyYearBelowTheEarliestSupportedYear() {
        var query = IndicatorQueryBuilder.forIndicator(SURVEY_YEAR_FILTERABLE_CODE)
            .withFilters(new IndicatorFilter(IndicatorFixtures.SURVEY_YEAR_DIMENSION, FilterOperator.EQ, List.of("2014")))
            .build();

        assertThatThrownBy(() -> validator.compile(query, ALLOW_ALL))
            .isInstanceOf(InvalidFilterValueException.class);
    }

    @Test
    void compileRejectsASurveyYearAfterTheCurrentYear() {
        var query = IndicatorQueryBuilder.forIndicator(SURVEY_YEAR_FILTERABLE_CODE)
            .withFilters(new IndicatorFilter(
                IndicatorFixtures.SURVEY_YEAR_DIMENSION, FilterOperator.EQ, List.of(String.valueOf(Year.now().getValue() + 1))))
            .build();

        assertThatThrownBy(() -> validator.compile(query, ALLOW_ALL))
            .isInstanceOf(InvalidFilterValueException.class);
    }

    @Test
    void compileRejectsASurveyBackedIndicatorWithNeitherATimeSeriesNorASurveyYearFilter() {
        var query = IndicatorQueryBuilder.forIndicator(SURVEY_YEAR_FILTERABLE_CODE).build();

        assertThatThrownBy(() -> validator.compile(query, ALLOW_ALL))
            .isInstanceOf(MissingTimeScopeException.class);
    }

    @Test
    void compileAcceptsASurveyBackedIndicatorWithATimeSeriesAndNoSurveyYearFilter() {
        var query = IndicatorQueryBuilder.forIndicator(SURVEY_YEAR_FILTERABLE_CODE)
            .withTimeSeries(new TimeSeriesRequest(2020, 2023, null))
            .build();

        var plan = validator.compile(query, ALLOW_ALL);

        assertThat(plan.timeRange()).isNotNull();
        assertThat(plan.filters()).isEmpty();
    }

    @Test
    void compileThrowsTimeSeriesNotSupportedExceptionWhenIndicatorDoesNotSupportIt() {
        var query = IndicatorQueryBuilder.forIndicator(NON_TIME_SERIES_CODE)
            .withTimeSeries(new TimeSeriesRequest(2020, 2022, null))
            .build();

        assertThatThrownBy(() -> validator.compile(query, ALLOW_ALL))
            .isInstanceOf(TimeSeriesNotSupportedException.class);
    }

    @Test
    void compileThrowsInvalidTimeRangeExceptionWhenFromBeforeEarliestSupportedYear() {
        var query = IndicatorQueryBuilder.forIndicator(COUNT_CODE)
            .withTimeSeries(new TimeSeriesRequest(2014, 2020, null))
            .build();

        assertThatThrownBy(() -> validator.compile(query, ALLOW_ALL))
            .isInstanceOf(InvalidTimeRangeException.class);
    }

    @Test
    void compileThrowsInvalidTimeRangeExceptionWhenFromAfterTo() {
        var query = IndicatorQueryBuilder.forIndicator(COUNT_CODE)
            .withTimeSeries(new TimeSeriesRequest(2022, 2020, null))
            .build();

        assertThatThrownBy(() -> validator.compile(query, ALLOW_ALL))
            .isInstanceOf(InvalidTimeRangeException.class);
    }

    @Test
    void compileThrowsInvalidTimeRangeExceptionWhenToAfterCurrentYear() {
        int nextYear = Year.now().getValue() + 1;
        var query = IndicatorQueryBuilder.forIndicator(COUNT_CODE)
            .withTimeSeries(new TimeSeriesRequest(2020, nextYear, null))
            .build();

        assertThatThrownBy(() -> validator.compile(query, ALLOW_ALL))
            .isInstanceOf(InvalidTimeRangeException.class);
    }

    @Test
    void compileThrowsInvalidTimeRangeExceptionWhenFromIsMissing() {
        var query = IndicatorQueryBuilder.forIndicator(COUNT_CODE)
            .withTimeSeries(new TimeSeriesRequest(null, 2020, null))
            .build();

        assertThatThrownBy(() -> validator.compile(query, ALLOW_ALL))
            .isInstanceOf(InvalidTimeRangeException.class);
    }

    @Test
    void compileThrowsInvalidTimeRangeExceptionWhenToIsMissing() {
        var query = IndicatorQueryBuilder.forIndicator(COUNT_CODE)
            .withTimeSeries(new TimeSeriesRequest(2020, null, null))
            .build();

        assertThatThrownBy(() -> validator.compile(query, ALLOW_ALL))
            .isInstanceOf(InvalidTimeRangeException.class);
    }

    @Test
    void compileThrowsMissingRequiredFilterExceptionWhenRequiredFilterOmitted() {
        var query = baseQuery(REQUIRED_FILTER_CODE);

        assertThatThrownBy(() -> validator.compile(query, ALLOW_ALL))
            .isInstanceOf(MissingRequiredFilterException.class);
    }

    @Test
    void compileSucceedsWhenRequiredFilterIsProvided() {
        var query = IndicatorQueryBuilder.forIndicator(REQUIRED_FILTER_CODE)
            .withFilters(new IndicatorFilter(IndicatorFixtures.COUNTRY_DIMENSION, FilterOperator.EQ, List.of("GR")))
            .build();

        var plan = validator.compile(query, ALLOW_ALL);

        assertThat(plan.definition().code()).isEqualTo(REQUIRED_FILTER_CODE);
        assertThat(plan.filters()).hasSize(1);
    }

    @Test
    void compileProducesExpectedExecutionPlanForValidQuery() {
        var query = IndicatorQueryBuilder.forIndicator(COUNT_CODE)
            .withAggregation(AggregationType.SUM)
            .withFilters(new IndicatorFilter(IndicatorFixtures.COUNTRY_DIMENSION, FilterOperator.EQ, List.of("GR")))
            .withGroupBy(IndicatorFixtures.COUNTRY_DIMENSION)
            .withTimeSeries(new TimeSeriesRequest(2020, 2022, null))
            .withLimit(50)
            .build();

        var plan = validator.compile(query, ALLOW_ALL);

        assertThat(plan.definition().code()).isEqualTo(COUNT_CODE);
        assertThat(plan.aggregation()).isEqualTo(AggregationType.SUM);
        assertThat(plan.filters()).hasSize(1);
        assertThat(plan.groupBy()).extracting("dimensionCode").containsExactly(IndicatorFixtures.COUNTRY_DIMENSION);
        assertThat(plan.timeRange()).isNotNull();
        assertThat(plan.timeRange().missingPeriods())
            .isEqualTo(countIndicator.timePolicy().missingPeriodHandling());
        assertThat(plan.comparisonMode()).isNull();
        assertThat(plan.limit()).isEqualTo(50);
        assertThat(plan.securityScope()).isEqualTo(QuerySecurityScope.unrestricted());
    }

    @Test
    void compileAcceptsComparisonModeForMeasureIndicatorWithCapableHandler() {
        var query = IndicatorQueryBuilder.forIndicator(COUNT_CODE)
            .withTimeSeries(new TimeSeriesRequest(2020, 2022, null))
            .withComparisonMode(ComparisonMode.TWO_POINT)
            .build();

        var plan = validator.compile(query, ALLOW_ALL);

        assertThat(plan.comparisonMode()).isEqualTo(ComparisonMode.TWO_POINT);
    }

    @Test
    void compileAcceptsComparisonModeForRatioIndicatorWithCapableHandler() {
        var query = IndicatorQueryBuilder.forIndicator(COMPARABLE_RATIO_CODE)
            .withTimeSeries(new TimeSeriesRequest(2020, 2022, null))
            .withComparisonMode(ComparisonMode.CONSECUTIVE)
            .build();

        var plan = validator.compile(query, ALLOW_ALL);

        assertThat(plan.comparisonMode()).isEqualTo(ComparisonMode.CONSECUTIVE);
    }

    @Test
    void compileThrowsComparisonRequiresTimeSeriesExceptionWhenTimeSeriesOmitted() {
        var query = IndicatorQueryBuilder.forIndicator(COUNT_CODE)
            .withComparisonMode(ComparisonMode.TWO_POINT)
            .build();

        assertThatThrownBy(() -> validator.compile(query, ALLOW_ALL))
            .isInstanceOf(ComparisonRequiresTimeSeriesException.class);
    }

    @Test
    void compileThrowsInvalidComparisonRangeExceptionWhenFromEqualsTo() {
        var query = IndicatorQueryBuilder.forIndicator(COUNT_CODE)
            .withTimeSeries(new TimeSeriesRequest(2022, 2022, null))
            .withComparisonMode(ComparisonMode.TWO_POINT)
            .build();

        assertThatThrownBy(() -> validator.compile(query, ALLOW_ALL))
            .isInstanceOf(InvalidComparisonRangeException.class);
    }

    @Test
    void compileThrowsComparisonNotSupportedExceptionForAttributeIndicators() {
        var query = IndicatorQueryBuilder.forIndicator(COMPARABLE_ATTRIBUTE_CODE)
            .withTimeSeries(new TimeSeriesRequest(2020, 2022, null))
            .withComparisonMode(ComparisonMode.TWO_POINT)
            .build();

        assertThatThrownBy(() -> validator.compile(query, ALLOW_ALL))
            .isInstanceOf(ComparisonNotSupportedException.class);
    }

    @Test
    void compileThrowsComparisonNotSupportedExceptionWhenTheDefinitionDisallowsComparison() {
        var query = IndicatorQueryBuilder.forIndicator(NON_COMPARABLE_COUNT_CODE)
            .withTimeSeries(new TimeSeriesRequest(2020, 2022, null))
            .withComparisonMode(ComparisonMode.TWO_POINT)
            .build();

        assertThatThrownBy(() -> validator.compile(query, ALLOW_ALL))
            .isInstanceOf(ComparisonNotSupportedException.class);
    }
}
