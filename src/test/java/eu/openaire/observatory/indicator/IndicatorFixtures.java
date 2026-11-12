package eu.openaire.observatory.indicator;

import eu.openaire.observatory.indicator.model.AggregationPolicy;
import eu.openaire.observatory.indicator.model.AggregationType;
import eu.openaire.observatory.indicator.model.DimensionDefinition;
import eu.openaire.observatory.indicator.model.DimensionType;
import eu.openaire.observatory.indicator.model.DimensionValuePolicy;
import eu.openaire.observatory.indicator.model.DimensionUsage;
import eu.openaire.observatory.indicator.model.FilterOperator;
import eu.openaire.observatory.indicator.model.IndicatorAccessLevel;
import eu.openaire.observatory.indicator.model.IndicatorCodes;
import eu.openaire.observatory.indicator.model.IndicatorDefinition;
import eu.openaire.observatory.indicator.model.IndicatorDimensionBinding;
import eu.openaire.observatory.indicator.model.IndicatorExecutionBinding;
import eu.openaire.observatory.indicator.model.IndicatorFormat;
import eu.openaire.observatory.indicator.model.IndicatorSemanticType;
import eu.openaire.observatory.indicator.model.IndicatorStatus;
import eu.openaire.observatory.indicator.model.IndicatorValueType;
import eu.openaire.observatory.indicator.model.MissingPeriodHandling;
import eu.openaire.observatory.indicator.model.NullHandling;
import eu.openaire.observatory.indicator.model.RatioPolicy;
import eu.openaire.observatory.indicator.model.RenderHint;
import eu.openaire.observatory.indicator.model.TimePolicy;
import eu.openaire.observatory.indicator.model.TemporalNature;
import eu.openaire.observatory.indicator.model.UnitType;
import eu.openaire.observatory.indicator.model.ZeroDenominatorHandling;

import java.util.Set;
import java.util.UUID;

/** Shared fixtures for indicator-package tests. */
public final class IndicatorFixtures {

    private IndicatorFixtures() {
    }

    public static final String COUNTRY_DIMENSION = "country";
    /** A closed-enumeration dimension (ACTIVE/INACTIVE), for filter-value-validation coverage. */
    public static final String STATUS_DIMENSION = "status";
    /** The real "surveyYear" dimension code — an open, year-valued dimension not gated by its member list. */
    public static final String SURVEY_YEAR_DIMENSION = IndicatorCodes.SURVEY_YEAR_DIMENSION;

    public static DimensionDefinition countryDimension() {
        return new DimensionDefinition(
            COUNTRY_DIMENSION,
            "Country",
            DimensionType.ENTITY_REFERENCE,
            true,
            true,
            true,
            Set.of(FilterOperator.EQ, FilterOperator.IN),
            null
        );
    }

    public static DimensionDefinition statusDimension() {
        return new DimensionDefinition(
            STATUS_DIMENSION,
            "Status",
            DimensionType.ENUM,
            true,
            false,
            false,
            Set.of(FilterOperator.EQ, FilterOperator.IN, FilterOperator.NOT_EQ, FilterOperator.NOT_IN),
            null
        );
    }

    public static DimensionDefinition surveyYearDimension() {
        return new DimensionDefinition(
            SURVEY_YEAR_DIMENSION,
            "Survey Year",
            DimensionType.INTEGER,
            true,
            false,
            false,
            Set.of(FilterOperator.EQ),
            null,
            DimensionValuePolicy.YEAR
        );
    }

    /** A MEASURE indicator filterable by "surveyYear" — for the open-year-dimension validation coverage. */
    public static IndicatorDefinition surveyYearFilterableIndicator(String code) {
        return new IndicatorDefinition(
            UUID.randomUUID(),
            code,
            "Survey-backed measure",
            "A measure fed by the survey stats-tool, filterable by surveyYear",
            IndicatorValueType.INTEGER,
            IndicatorSemanticType.MEASURE,
            UnitType.COUNT,
            IndicatorFormat.NUMBER,
            RenderHint.SCALAR,
            new AggregationPolicy(AggregationType.SUM, Set.of(AggregationType.SUM), NullHandling.EXCLUDE),
            null,
            Set.of(new IndicatorDimensionBinding(
                SURVEY_YEAR_DIMENSION,
                Set.of(DimensionUsage.FILTER),
                Set.of(FilterOperator.EQ),
                false
            )),
            new TimePolicy(true, MissingPeriodHandling.NULL_FILL, true),
            TemporalNature.FLOW,
            new IndicatorExecutionBinding(code, code),
            IndicatorAccessLevel.PUBLIC,
            IndicatorStatus.ACTIVE,
            1
        );
    }

    /** A MEASURE indicator, time-series enabled, bound to a "local-test-handler" execution binding. */
    public static IndicatorDefinition countIndicator(String code) {
        return new IndicatorDefinition(
            UUID.randomUUID(),
            code,
            "Publications",
            "Number of published works",
            IndicatorValueType.INTEGER,
            IndicatorSemanticType.MEASURE,
            UnitType.COUNT,
            IndicatorFormat.NUMBER,
            RenderHint.SCALAR,
            new AggregationPolicy(
                AggregationType.SUM,
                Set.of(AggregationType.SUM, AggregationType.AVG, AggregationType.MIN, AggregationType.MAX),
                NullHandling.EXCLUDE
            ),
            null,
            Set.of(new IndicatorDimensionBinding(
                COUNTRY_DIMENSION,
                Set.of(DimensionUsage.FILTER, DimensionUsage.GROUP),
                Set.of(FilterOperator.EQ, FilterOperator.IN),
                false
            )),
            new TimePolicy(true, MissingPeriodHandling.ZERO_FILL, true),
            TemporalNature.FLOW,
            new IndicatorExecutionBinding(code, code), // handlerKey defaults to the indicator code; override per-test as needed
            IndicatorAccessLevel.PUBLIC,
            IndicatorStatus.ACTIVE,
            1
        );
    }

    /** A MEASURE indicator filterable by the closed-enumeration "status" dimension, for filter-value-validation coverage. */
    public static IndicatorDefinition statusFilterableIndicator(String code) {
        return new IndicatorDefinition(
            UUID.randomUUID(),
            code,
            "Publications",
            "Number of published works",
            IndicatorValueType.INTEGER,
            IndicatorSemanticType.MEASURE,
            UnitType.COUNT,
            IndicatorFormat.NUMBER,
            RenderHint.SCALAR,
            new AggregationPolicy(
                AggregationType.SUM,
                Set.of(AggregationType.SUM, AggregationType.AVG, AggregationType.MIN, AggregationType.MAX),
                NullHandling.EXCLUDE
            ),
            null,
            Set.of(new IndicatorDimensionBinding(
                STATUS_DIMENSION,
                Set.of(DimensionUsage.FILTER),
                Set.of(FilterOperator.EQ, FilterOperator.IN, FilterOperator.NOT_EQ, FilterOperator.NOT_IN),
                false
            )),
            new TimePolicy(true, MissingPeriodHandling.ZERO_FILL, true),
            TemporalNature.FLOW,
            new IndicatorExecutionBinding(code, code),
            IndicatorAccessLevel.PUBLIC,
            IndicatorStatus.ACTIVE,
            1
        );
    }

    /** A count indicator whose status dimension is filterable and groupable, and must be grouped by when several values are filtered. */
    public static IndicatorDefinition groupRequiredStatusIndicator(String code) {
        IndicatorDefinition base = statusFilterableIndicator(code);
        return new IndicatorDefinition(
            base.id(), base.code(), base.label(), base.description(), base.valueType(), base.semanticType(),
            base.unit(), base.format(), base.renderHint(), base.aggregationPolicy(), base.ratioPolicy(),
            Set.of(new IndicatorDimensionBinding(
                STATUS_DIMENSION,
                Set.of(DimensionUsage.FILTER, DimensionUsage.GROUP),
                Set.of(FilterOperator.EQ, FilterOperator.IN),
                false,
                true
            )),
            base.timePolicy(), base.temporalNature(), base.executionBinding(), base.accessLevel(), base.status(), base.version());
    }

    /** A RATIO indicator — allowedAggregations deliberately excludes anything the query might ask for. */
    public static IndicatorDefinition ratioIndicator(String code) {
        return new IndicatorDefinition(
            UUID.randomUUID(),
            code,
            "Acceptance rate",
            "Accepted / submitted publications",
            IndicatorValueType.DECIMAL,
            IndicatorSemanticType.RATIO,
            UnitType.PERCENT,
            IndicatorFormat.PERCENTAGE,
            RenderHint.SCALAR,
            new AggregationPolicy(
                AggregationType.NONE,
                Set.of(AggregationType.NONE),
                NullHandling.EXCLUDE
            ),
            new RatioPolicy(ZeroDenominatorHandling.NULL),
            Set.of(),
            new TimePolicy(false, MissingPeriodHandling.OMIT, false),
            TemporalNature.STOCK,
            new IndicatorExecutionBinding(code, code),
            IndicatorAccessLevel.PUBLIC,
            IndicatorStatus.ACTIVE,
            1
        );
    }

    /** An indicator with time series unsupported, for TimeSeriesNotSupportedException coverage. */
    public static IndicatorDefinition nonTimeSeriesIndicator(String code) {
        return new IndicatorDefinition(
            UUID.randomUUID(),
            code,
            "Country name",
            "Country display name",
            IndicatorValueType.TEXT,
            IndicatorSemanticType.ATTRIBUTE,
            UnitType.NONE,
            IndicatorFormat.CATEGORY,
            RenderHint.SCALAR,
            new AggregationPolicy(AggregationType.NONE, Set.of(AggregationType.NONE), NullHandling.PRESERVE),
            null,
            Set.of(),
            new TimePolicy(false, MissingPeriodHandling.OMIT, false),
            TemporalNature.STOCK,
            new IndicatorExecutionBinding(code, code),
            IndicatorAccessLevel.PUBLIC,
            IndicatorStatus.ACTIVE,
            1
        );
    }

    /** A MEASURE indicator whose sole dimension binding is a required filter (requiredFilter=true). */
    public static IndicatorDefinition requiredFilterIndicator(String code) {
        return new IndicatorDefinition(
            UUID.randomUUID(),
            code,
            "Requires a filter",
            "A measure that cannot be queried without filtering by country",
            IndicatorValueType.INTEGER,
            IndicatorSemanticType.MEASURE,
            UnitType.COUNT,
            IndicatorFormat.NUMBER,
            RenderHint.SCALAR,
            new AggregationPolicy(AggregationType.SUM, Set.of(AggregationType.SUM), NullHandling.EXCLUDE),
            null,
            Set.of(new IndicatorDimensionBinding(
                COUNTRY_DIMENSION,
                Set.of(DimensionUsage.FILTER),
                Set.of(FilterOperator.EQ, FilterOperator.IN),
                true
            )),
            new TimePolicy(true, MissingPeriodHandling.ZERO_FILL, true),
            TemporalNature.FLOW,
            new IndicatorExecutionBinding(code, code),
            IndicatorAccessLevel.PUBLIC,
            IndicatorStatus.ACTIVE,
            1
        );
    }

    /** A RATIO indicator, time-series enabled (unlike ratioIndicator()) — for comparisonMode RATIO-branch coverage. */
    public static IndicatorDefinition timeSeriesRatioIndicator(String code) {
        return new IndicatorDefinition(
            UUID.randomUUID(),
            code,
            "Access status share",
            "Percentage share of publications matching a given access status",
            IndicatorValueType.DECIMAL,
            IndicatorSemanticType.RATIO,
            UnitType.PERCENT,
            IndicatorFormat.PERCENTAGE,
            RenderHint.SCALAR,
            new AggregationPolicy(AggregationType.NONE, Set.of(AggregationType.NONE), NullHandling.EXCLUDE),
            new RatioPolicy(ZeroDenominatorHandling.NULL),
            Set.of(),
            new TimePolicy(true, MissingPeriodHandling.ZERO_FILL, true),
            TemporalNature.STOCK,
            new IndicatorExecutionBinding(code, code),
            IndicatorAccessLevel.PUBLIC,
            IndicatorStatus.ACTIVE,
            1
        );
    }

    /** An ATTRIBUTE indicator, time-series enabled — for comparisonMode's semantic-type rejection coverage. */
    public static IndicatorDefinition timeSeriesAttributeIndicator(String code) {
        return new IndicatorDefinition(
            UUID.randomUUID(),
            code,
            "Country name",
            "Country display name",
            IndicatorValueType.TEXT,
            IndicatorSemanticType.ATTRIBUTE,
            UnitType.NONE,
            IndicatorFormat.CATEGORY,
            RenderHint.SCALAR,
            new AggregationPolicy(AggregationType.NONE, Set.of(AggregationType.NONE), NullHandling.PRESERVE),
            null,
            Set.of(),
            new TimePolicy(true, MissingPeriodHandling.ZERO_FILL, true),
            TemporalNature.STOCK,
            new IndicatorExecutionBinding(code, code),
            IndicatorAccessLevel.PUBLIC,
            IndicatorStatus.ACTIVE,
            1
        );
    }

    public static IndicatorDefinition restrictedIndicator(String code) {
        IndicatorDefinition base = countIndicator(code);
        return new IndicatorDefinition(
            base.id(), base.code(), base.label(), base.description(), base.valueType(),
            base.semanticType(), base.unit(), base.format(), base.renderHint(), base.aggregationPolicy(), base.ratioPolicy(),
            base.dimensionBindings(), base.timePolicy(), base.temporalNature(), base.executionBinding(), IndicatorAccessLevel.RESTRICTED,
            base.status(), base.version()
        );
    }

    /** {@code definition} with comparisonMode queries disallowed. */
    public static IndicatorDefinition withoutComparison(IndicatorDefinition d) {
        TimePolicy time = d.timePolicy();
        return new IndicatorDefinition(d.id(), d.code(), d.label(), d.description(), d.valueType(), d.semanticType(),
            d.unit(), d.format(), d.renderHint(), d.aggregationPolicy(), d.ratioPolicy(), d.dimensionBindings(),
            new TimePolicy(time.supported(), time.missingPeriodHandling(), false), d.temporalNature(), d.executionBinding(),
            d.accessLevel(), d.status(), d.version());
    }
}
