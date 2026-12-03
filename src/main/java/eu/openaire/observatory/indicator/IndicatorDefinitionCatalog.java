package eu.openaire.observatory.indicator;

import eu.openaire.observatory.indicator.model.OpenScienceArea;
import eu.openaire.observatory.indicator.handler.HandlerKeys;
import eu.openaire.observatory.indicator.model.AggregationPolicy;
import eu.openaire.observatory.indicator.model.AggregationType;
import eu.openaire.observatory.indicator.model.DimensionDefinition;
import eu.openaire.observatory.indicator.model.DimensionType;
import eu.openaire.observatory.indicator.model.DimensionValuePolicy;
import eu.openaire.observatory.indicator.model.DimensionUsage;
import eu.openaire.observatory.indicator.model.FilterOperator;
import eu.openaire.observatory.indicator.model.IndicatorAccessLevel;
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
import eu.openaire.observatory.indicator.model.ScopeRollup;
import eu.openaire.observatory.indicator.model.TimePolicy;
import eu.openaire.observatory.indicator.model.TemporalNature;
import eu.openaire.observatory.indicator.model.UnitType;
import eu.openaire.observatory.indicator.model.ZeroDenominatorHandling;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static eu.openaire.observatory.indicator.model.IndicatorCodes.ACCESS_STATUS_DIMENSION;
import static eu.openaire.observatory.indicator.model.IndicatorCodes.CITIZEN_SCIENCE_NEW_PROJECTS_COUNT;
import static eu.openaire.observatory.indicator.model.IndicatorCodes.CLASSIFICATION_DIMENSION;
import static eu.openaire.observatory.indicator.model.IndicatorCodes.COUNTRIES_WITH_VALIDATED_ANSWERS;
import static eu.openaire.observatory.indicator.model.IndicatorCodes.COUNTRY_DIMENSION;
import static eu.openaire.observatory.indicator.model.IndicatorCodes.COUNTRY_INITIATIVE_STATUS;
import static eu.openaire.observatory.indicator.model.IndicatorCodes.COUNTRY_POLICY_STATUS;
import static eu.openaire.observatory.indicator.model.IndicatorCodes.DATASETS_ACCESS_STATUS_SHARE;
import static eu.openaire.observatory.indicator.model.IndicatorCodes.DATASETS_COUNT;
import static eu.openaire.observatory.indicator.model.IndicatorCodes.FIELD_OF_SCIENCE_DIMENSION;
import static eu.openaire.observatory.indicator.model.IndicatorCodes.FINANCIAL_INVESTMENT;
import static eu.openaire.observatory.indicator.model.IndicatorCodes.GOLD_OA_DIMENSION;
import static eu.openaire.observatory.indicator.model.IndicatorCodes.GREEN_OA_DIMENSION;
import static eu.openaire.observatory.indicator.model.IndicatorCodes.INITIATIVE_TYPE_DIMENSION;
import static eu.openaire.observatory.indicator.model.IndicatorCodes.INVESTMENT_AREA_DIMENSION;
import static eu.openaire.observatory.indicator.model.IndicatorCodes.LONG_TERM_PRESERVATION_COUNT;
import static eu.openaire.observatory.indicator.model.IndicatorCodes.MONITORED_AREAS_COUNT;
import static eu.openaire.observatory.indicator.model.IndicatorCodes.OA_LICENSE_STATUS_DIMENSION;
import static eu.openaire.observatory.indicator.model.IndicatorCodes.POLICY_AREAS_COUNT;
import static eu.openaire.observatory.indicator.model.IndicatorCodes.PUBLICATIONS_ACCESS_STATUS_SHARE;
import static eu.openaire.observatory.indicator.model.IndicatorCodes.PUBLICATIONS_COUNT;
import static eu.openaire.observatory.indicator.model.IndicatorCodes.PUBLICATIONS_OA_LICENSE_STATUS_COUNT;
import static eu.openaire.observatory.indicator.model.IndicatorCodes.RESEARCHER_POLICY_COVERAGE;
import static eu.openaire.observatory.indicator.model.IndicatorCodes.SOFTWARE_OPEN_SOURCE_SETS_COUNT;
import static eu.openaire.observatory.indicator.model.IndicatorCodes.STAKEHOLDER_PARTICIPATING_COUNTRIES_COUNT;
import static eu.openaire.observatory.indicator.model.IndicatorCodes.SOFTWARE_COUNT;
import static eu.openaire.observatory.indicator.model.IndicatorCodes.SURVEY_ID_DIMENSION;
import static eu.openaire.observatory.indicator.model.IndicatorCodes.SURVEY_YEAR_DIMENSION;

/**
 * In-memory catalog of real indicator definitions. Not a stand-in for a future persistence layer
 * — the 18 definitions it holds today are all real: 6 route to OpenAireStatsToolIndicatorQueryHandler
 * (OpenAIRE data — publications.oa_license_status_count is the europe_monitor-profiled outlier of
 * the 6, the other 5 use the default openaire_stats profile), 10 route to
 * SurveyStatsToolIndicatorQueryHandler (survey stats-tool data; any requested year with no upstream
 * survey data degrades to null, see that handler's Javadoc), and 2 route to
 * LocalRegistryIndicatorQueryHandler (no external HTTP call at all — wraps
 * SurveyService/StakeholderService directly). It previously also held 3 synthetic mock indicators
 * with the same codes as the 3 original survey ones; those were removed and later replaced with
 * real implementations.
 */
@Service
public class IndicatorDefinitionCatalog {

    /**
     * A period with no datapoint is genuinely unknown, not zero — for the survey-backed trend
     * indicators a year outside the surveyed range has no data at all, and for the OpenAIRE-backed
     * ones a country/field silently absent from one year is a coverage gap, not a measured zero
     * (the scalar count path still reports 0 explicitly via its own parseCount). This also keeps the
     * share indicators consistent with their own zero-denominator handling, which already yields
     * {@code null}.
     */
    private static final TimePolicy TIME_POLICY = new TimePolicy(true, MissingPeriodHandling.NULL_FILL, false);

    /** {@link #TIME_POLICY}, also allowing comparisonMode queries. */
    private static final TimePolicy COMPARABLE_TIME_POLICY = new TimePolicy(true, MissingPeriodHandling.NULL_FILL, true);

    /** For the 2 local-registry indicators, which have no year/time concept at all. */
    private static final TimePolicy NON_TIME_SERIES_POLICY = new TimePolicy(false, MissingPeriodHandling.OMIT, false);

    /** Per-year aggregation for MEASURE indicators whose per-member values can be summed into a total. */
    private static final AggregationPolicy SUM_AGGREGATION_POLICY = new AggregationPolicy(
        AggregationType.SUM,
        Set.of(AggregationType.SUM, AggregationType.AVG, AggregationType.MEDIAN, AggregationType.MIN, AggregationType.MAX),
        NullHandling.EXCLUDE
    );

    /**
     * Per-year aggregation for indicators whose per-member values are never combined: ratios,
     * attributes, per-country counts and already-totalled counts. Says nothing about summaries
     * across years — see {@link IndicatorDefinition#seriesAggregations()}.
     */
    private static final AggregationPolicy NO_AGGREGATION_POLICY =
        new AggregationPolicy(AggregationType.NONE, Set.of(AggregationType.NONE), NullHandling.EXCLUDE);

    /**
     * Per-year aggregation for a boolean held per country: grouped by country each country keeps its
     * value, otherwise the countries collapse into the share (default) or count of true values.
     */
    private static final AggregationPolicy BOOLEAN_BY_COUNTRY_AGGREGATION_POLICY = new AggregationPolicy(
        AggregationType.SHARE_TRUE,
        Set.of(AggregationType.NONE, AggregationType.SHARE_TRUE, AggregationType.COUNT_TRUE),
        NullHandling.EXCLUDE,
        COUNTRY_DIMENSION
    );

    /**
     * Per-year aggregation for a boolean held per country and weighted by its researcher count:
     * grouped by country each country keeps its value, otherwise the countries collapse into the
     * researcher-weighted share of true values.
     */
    private static final AggregationPolicy RESEARCHER_WEIGHTED_BY_COUNTRY_AGGREGATION_POLICY = new AggregationPolicy(
        AggregationType.WEIGHTED_SHARE_TRUE,
        Set.of(AggregationType.NONE, AggregationType.WEIGHTED_SHARE_TRUE),
        NullHandling.EXCLUDE,
        COUNTRY_DIMENSION
    );

    private final Map<String, IndicatorDefinition> definitionsByCode;
    private final Map<String, DimensionDefinition> dimensionsByCode;

    public IndicatorDefinitionCatalog() {
        DimensionDefinition countryDimension = new DimensionDefinition(
            COUNTRY_DIMENSION, "Country", DimensionType.ENTITY_REFERENCE,
            true, true, true, Set.of(FilterOperator.EQ, FilterOperator.IN), null
        );
        DimensionDefinition accessStatusDimension = new DimensionDefinition(
            ACCESS_STATUS_DIMENSION, "Access status", DimensionType.ENUM,
            true, true, false,
            Set.of(FilterOperator.EQ, FilterOperator.IN, FilterOperator.NOT_EQ, FilterOperator.NOT_IN), null
        );
        DimensionDefinition initiativeTypeDimension = new DimensionDefinition(
            INITIATIVE_TYPE_DIMENSION, "Initiative type", DimensionType.ENUM,
            true, true, false, Set.of(FilterOperator.EQ, FilterOperator.IN), null
        );
        DimensionDefinition investmentAreaDimension = new DimensionDefinition(
            INVESTMENT_AREA_DIMENSION, "Investment area", DimensionType.ENUM,
            true, true, false, Set.of(FilterOperator.EQ, FilterOperator.IN), null
        );
        DimensionDefinition surveyIdDimension = new DimensionDefinition(
            SURVEY_ID_DIMENSION, "Survey", DimensionType.STRING,
            true, false, false, Set.of(FilterOperator.EQ), null
        );
        DimensionDefinition surveyYearDimension = new DimensionDefinition(
            SURVEY_YEAR_DIMENSION, "Survey Year", DimensionType.INTEGER,
            true, false, false, Set.of(FilterOperator.EQ), null, DimensionValuePolicy.YEAR
        );
        DimensionDefinition classificationDimension = new DimensionDefinition(
            CLASSIFICATION_DIMENSION, "Classification", DimensionType.STRING,
            true, true, false, Set.of(FilterOperator.EQ, FilterOperator.IN), null
        );
        DimensionDefinition fieldOfScienceDimension = new DimensionDefinition(
            FIELD_OF_SCIENCE_DIMENSION, "Field of science", DimensionType.STRING,
            true, true, false, Set.of(FilterOperator.EQ, FilterOperator.IN), null
        );
        DimensionDefinition goldOaDimension = new DimensionDefinition(
            GOLD_OA_DIMENSION, "Gold OA", DimensionType.ENUM,
            true, false, false, Set.of(FilterOperator.EQ), null
        );
        DimensionDefinition greenOaDimension = new DimensionDefinition(
            GREEN_OA_DIMENSION, "Green OA", DimensionType.ENUM,
            true, false, false, Set.of(FilterOperator.EQ), null
        );
        DimensionDefinition oaLicenseStatusDimension = new DimensionDefinition(
            OA_LICENSE_STATUS_DIMENSION, "OA license status", DimensionType.ENUM,
            true, true, false, Set.of(FilterOperator.EQ, FilterOperator.IN), null
        );
        this.dimensionsByCode = Map.ofEntries(
            Map.entry(COUNTRY_DIMENSION, countryDimension),
            Map.entry(ACCESS_STATUS_DIMENSION, accessStatusDimension),
            Map.entry(INITIATIVE_TYPE_DIMENSION, initiativeTypeDimension),
            Map.entry(INVESTMENT_AREA_DIMENSION, investmentAreaDimension),
            Map.entry(SURVEY_ID_DIMENSION, surveyIdDimension),
            Map.entry(SURVEY_YEAR_DIMENSION, surveyYearDimension),
            Map.entry(CLASSIFICATION_DIMENSION, classificationDimension),
            Map.entry(FIELD_OF_SCIENCE_DIMENSION, fieldOfScienceDimension),
            Map.entry(GOLD_OA_DIMENSION, goldOaDimension),
            Map.entry(GREEN_OA_DIMENSION, greenOaDimension),
            Map.entry(OA_LICENSE_STATUS_DIMENSION, oaLicenseStatusDimension)
        );

        Map<String, IndicatorDefinition> byCode = new LinkedHashMap<>();
        for (IndicatorDefinition definition : allDefinitions()) {
            byCode.put(definition.code(), definition);
        }
        this.definitionsByCode = Map.copyOf(byCode);
    }

    public List<IndicatorDefinition> getAll() {
        return List.copyOf(definitionsByCode.values());
    }

    public IndicatorDefinition get(String code) {
        return definitionsByCode.get(code);
    }

    public DimensionDefinition dimension(String code) {
        return dimensionsByCode.get(code);
    }

    private static List<IndicatorDefinition> allDefinitions() {
        return List.of(
            publicationsCount(), publicationsAccessStatusShare(), datasetsCount(), softwareCount(),
            publicationsOaLicenseStatusCount(), datasetsAccessStatusShare(),
            financialInvestment(), countryInitiativeStatus(), countryPolicyStatus(),
            monitoredAreasCount(), policyAreasCount(), researcherPolicyCoverage(),
            longTermPreservationCount(), citizenScienceNewProjectsCount(), softwareOpenSourceSetsCount(),
            countriesWithValidatedAnswers(), stakeholderParticipatingCountriesCount()
        );
    }

    /**
     * Base publication counts, filterable/groupable by accessStatus (OA vs. Closed/Embargoed/Restricted)
     * and by a single 2-letter country code (filter narrows to one country; group fans out into one row
     * per country). Country absent means every country of the configured geographic scope.
     * Also filterable/groupable by classification (document/output type, e.g. "Article") and
     * fieldOfScience (e.g. "01 natural sciences") — both use the same OpenAIRE field for filtering
     * and grouping (unlike country, which has separate filter/group fields). Also filter-only
     * (no groupBy) by goldOA and greenOA — two independent YES/NO flags (e.g. both goldOA=YES and
     * greenOA=YES together for "gold and green"), typically combined with a fieldOfScience groupBy.
     * At most one of country, classification and fieldOfScience can be grouped by.
     */
    private static IndicatorDefinition publicationsCount() {
        return definition(
            PUBLICATIONS_COUNT, "Publications",
            "Number of published works, filterable/groupable by a single access status value (OA, "
                + "Closed, Embargoed, or Restricted — never aggregated, unlike "
                + "publications.access_status_share), by country, by classification, or by "
                + "fieldOfScience. The oaLicenseStatus dimension is an alternative to accessStatus that "
                + "splits OA into with/without licence (five values); the two cannot be combined. "
                + "Also filterable (not groupable) by goldOA/greenOA, two independent YES/NO flags.",
            IndicatorValueType.INTEGER, IndicatorSemanticType.MEASURE, UnitType.COUNT, IndicatorFormat.NUMBER, RenderHint.SCALAR,
            SUM_AGGREGATION_POLICY,
            null,
            Set.of(
                new IndicatorDimensionBinding(
                    ACCESS_STATUS_DIMENSION, Set.of(DimensionUsage.FILTER, DimensionUsage.GROUP),
                    Set.of(FilterOperator.EQ), false
                ).withExclusiveWith(OA_LICENSE_STATUS_DIMENSION),
                new IndicatorDimensionBinding(
                    OA_LICENSE_STATUS_DIMENSION, Set.of(DimensionUsage.FILTER, DimensionUsage.GROUP),
                    Set.of(FilterOperator.EQ, FilterOperator.IN), false, true
                ),
                countryBinding().withGroupExclusiveWith(CLASSIFICATION_DIMENSION, FIELD_OF_SCIENCE_DIMENSION),
                filterableGroupableBinding(CLASSIFICATION_DIMENSION).withGroupExclusiveWith(FIELD_OF_SCIENCE_DIMENSION),
                filterableGroupableBinding(FIELD_OF_SCIENCE_DIMENSION),
                filterOnlyBinding(GOLD_OA_DIMENSION),
                filterOnlyBinding(GREEN_OA_DIMENSION)
            ),
            COMPARABLE_TIME_POLICY, TemporalNature.FLOW, HandlerKeys.OPENAIRE_STATS_TOOL, ScopeRollup.DEDUPLICATED_SCOPE
        );
    }

    /**
     * Legacy chart "OA Publication in Europe by License Status" (distributionOfOAPublications) —
     * the europe_monitor-profiled outlier among the OpenAIRE-routed indicators (every other one
     * uses openaire_stats). oaLicenseStatus is an optional, exhaustive 5-value partition
     * (OA_WITH_LICENSE/OA_WITHOUT_LICENSE/EMBARGOED/RESTRICTED/CLOSED): an EQ/IN filter picks the
     * status(es), grouping by it fans out one row per status (the "distribution of access types by
     * output type" preset), and with neither a single unfiltered total per classification is
     * returned. Always broken down by classification (its only mandatory groupable binding —
     * narrowed server-side to Article/Book/Conference object/Part of book or chapter of book, not
     * client-controlled). Also filterable/groupable by country (one or more countries OR'd together;
     * absent means every country of the configured geographic scope) — confirmed live:
     * the europe_monitor profile accepts classification and country as simultaneous breakdowns.
     */
    private static IndicatorDefinition publicationsOaLicenseStatusCount() {
        return definition(
            PUBLICATIONS_OA_LICENSE_STATUS_COUNT, "Publications by OA License Status",
            "Number of published works matching the given OA license status (OA with licence, OA "
                + "without licence, Embargoed, Restricted, or Closed), broken down by classification, "
                + "optionally also by country. The oaLicenseStatus filter is optional: an EQ/IN value "
                + "picks the status(es), grouping by oaLicenseStatus fans out one row per status, and "
                + "with neither a single unfiltered total per classification is returned. Routed to "
                + "the europe_monitor stats-tool profile, unlike every other OpenAIRE-routed "
                + "indicator in this catalog.",
            IndicatorValueType.INTEGER, IndicatorSemanticType.MEASURE, UnitType.COUNT, IndicatorFormat.NUMBER, RenderHint.SCALAR,
            SUM_AGGREGATION_POLICY,
            null,
            Set.of(
                new IndicatorDimensionBinding(
                    OA_LICENSE_STATUS_DIMENSION, Set.of(DimensionUsage.FILTER, DimensionUsage.GROUP),
                    Set.of(FilterOperator.EQ, FilterOperator.IN), false, true
                ),
                new IndicatorDimensionBinding(CLASSIFICATION_DIMENSION, Set.of(DimensionUsage.GROUP), Set.of(), false),
                countryBinding()
            ),
            COMPARABLE_TIME_POLICY, TemporalNature.FLOW, HandlerKeys.OPENAIRE_STATS_TOOL, ScopeRollup.DEDUPLICATED_SCOPE
        );
    }

    /**
     * Dataset counts in the configured geographic scope, filterable/groupable by accessStatus, country
     * and classification (e.g. "Dataset", "Collection"); at most one of the last two can be grouped by.
     */
    private static IndicatorDefinition datasetsCount() {
        return definition(
            DATASETS_COUNT, "Datasets",
            "Number of published datasets, filterable/groupable by a single access status value (OA, "
                + "Closed, Embargoed, or Restricted), by country, or by classification. Same shape "
                + "and upstream as publications.count, scoped to entity=dataset instead of "
                + "entity=publication.",
            IndicatorValueType.INTEGER, IndicatorSemanticType.MEASURE, UnitType.COUNT, IndicatorFormat.NUMBER, RenderHint.SCALAR,
            SUM_AGGREGATION_POLICY,
            null,
            Set.of(
                new IndicatorDimensionBinding(
                    ACCESS_STATUS_DIMENSION, Set.of(DimensionUsage.FILTER, DimensionUsage.GROUP),
                    Set.of(FilterOperator.EQ), false
                ),
                countryBinding().withGroupExclusiveWith(CLASSIFICATION_DIMENSION),
                filterableGroupableBinding(CLASSIFICATION_DIMENSION)
            ),
            COMPARABLE_TIME_POLICY, TemporalNature.FLOW, HandlerKeys.OPENAIRE_STATS_TOOL, ScopeRollup.DEDUPLICATED_SCOPE
        );
    }

    /**
     * Software counts in the configured geographic scope, filterable/groupable by accessStatus, country
     * and classification (e.g. "Software"); at most one of the last two can be grouped by.
     */
    private static IndicatorDefinition softwareCount() {
        return definition(
            SOFTWARE_COUNT, "Software",
            "Number of published software, filterable/groupable by a single access status value (OA, "
                + "Closed, Embargoed, or Restricted), by country, or by classification. Same shape "
                + "and upstream as publications.count/datasets.count, scoped to entity=software "
                + "instead of entity=publication/dataset.",
            IndicatorValueType.INTEGER, IndicatorSemanticType.MEASURE, UnitType.COUNT, IndicatorFormat.NUMBER, RenderHint.SCALAR,
            SUM_AGGREGATION_POLICY,
            null,
            Set.of(
                new IndicatorDimensionBinding(
                    ACCESS_STATUS_DIMENSION, Set.of(DimensionUsage.FILTER, DimensionUsage.GROUP),
                    Set.of(FilterOperator.EQ), false
                ),
                countryBinding().withGroupExclusiveWith(CLASSIFICATION_DIMENSION),
                filterableGroupableBinding(CLASSIFICATION_DIMENSION)
            ),
            COMPARABLE_TIME_POLICY, TemporalNature.FLOW, HandlerKeys.OPENAIRE_STATS_TOOL, ScopeRollup.DEDUPLICATED_SCOPE
        );
    }

    /**
     * Legacy id 67 — "OA Publication in Europe (OA vs Closed)". Defaults to the configured geographic scope, but a
     * country filter narrows to one country's share, and grouping by country fans out into one row
     * per country (for a map). accessStatus is required: EQ + one value returns that exact status's
     * share; IN or NOT_EQ aggregate several statuses together (e.g. NOT_EQ OA for the full non-open
     * share).
     */
    private static IndicatorDefinition publicationsAccessStatusShare() {
        return definition(
            PUBLICATIONS_ACCESS_STATUS_SHARE, "Publications by Access Status (Share)",
            "Percentage share of publications matching the given access status filter, out of all "
                + "publications. A single EQ value returns that exact status's share (e.g. OA, or just "
                + "Embargoed); NOT_EQ or a multi-value IN aggregates several statuses together (e.g. "
                + "NOT_EQ OA for the full non-open share). The accessStatus filter is required — "
                + "there is no meaningful value without specifying which status(es) to measure as a "
                + "share of the total.",
            IndicatorValueType.DECIMAL, IndicatorSemanticType.RATIO, UnitType.PERCENT, IndicatorFormat.PERCENTAGE, RenderHint.SCALAR,
            NO_AGGREGATION_POLICY,
            new RatioPolicy(ZeroDenominatorHandling.NULL),
            Set.of(
                new IndicatorDimensionBinding(
                    ACCESS_STATUS_DIMENSION, Set.of(DimensionUsage.FILTER),
                    Set.of(FilterOperator.EQ, FilterOperator.IN, FilterOperator.NOT_EQ, FilterOperator.NOT_IN), true
                ),
                countryBinding()
            ),
            COMPARABLE_TIME_POLICY, TemporalNature.STOCK, HandlerKeys.OPENAIRE_STATS_TOOL, ScopeRollup.DEDUPLICATED_SCOPE
        );
    }

    /**
     * The share of datasets with the required accessStatus, in the configured geographic scope;
     * country filters and groups it. Satisfies "Open Data in Europe (Open vs Closed)".
     */
    private static IndicatorDefinition datasetsAccessStatusShare() {
        return definition(
            DATASETS_ACCESS_STATUS_SHARE, "Datasets by Access Status (Share)",
            "Percentage share of datasets matching the given access status filter, out of all "
                + "datasets. Same shape as publications.access_status_share, scoped to entity=dataset "
                + "instead of entity=publication. The accessStatus filter is required — there is no "
                + "meaningful value without specifying which status(es) to measure as a share of the "
                + "total.",
            IndicatorValueType.DECIMAL, IndicatorSemanticType.RATIO, UnitType.PERCENT, IndicatorFormat.PERCENTAGE, RenderHint.SCALAR,
            NO_AGGREGATION_POLICY,
            new RatioPolicy(ZeroDenominatorHandling.NULL),
            Set.of(
                new IndicatorDimensionBinding(
                    ACCESS_STATUS_DIMENSION, Set.of(DimensionUsage.FILTER),
                    Set.of(FilterOperator.EQ, FilterOperator.IN, FilterOperator.NOT_EQ, FilterOperator.NOT_IN), true
                ),
                countryBinding()
            ),
            COMPARABLE_TIME_POLICY, TemporalNature.STOCK, HandlerKeys.OPENAIRE_STATS_TOOL, ScopeRollup.DEDUPLICATED_SCOPE
        );
    }

    /**
     * Legacy id 69 — "Financial investments in OA Publication", generalized to an optional,
     * groupable investmentArea filter so the same indicator serves every topic area's
     * financial-investment question (survey Question56/68/64/60/100/76/80/84/88/92/96/72 for
     * OA_PUBLICATION/OPEN_DATA/FAIR_DATA/DATA_MANAGEMENT/CITIZEN_SCIENCE/SERVICES/REPOSITORIES_CONNECT/
     * DATA_STEWARDSHIP/REPOSITORIES_PRESERVATION/TRAINING/ASSESSMENT/SOFTWARE — see SurveyStatsToolIndicatorQueryHandler.QUESTION_CODE_BY_INVESTMENT_AREA)
     * rather than being OA-Publication-only. SurveyStatsToolIndicatorQueryHandler applies the
     * ×1,000,000 scale so the returned value is in euros. Filterable/groupable by country (absent
     * country filter aggregates all countries with an answer, per the requested AggregationPolicy —
     * SUM by default). Also filterable/groupable by investmentArea: an absent filter sums every
     * area together first ("Total amount of investments in EOSC and Open Science" — legacy id 63),
     * grouping by it instead fans out into one point per area ("...by Open Science area" — legacy id
     * 64); both compose with country grouping the same way country grouping alone already did.
     * Supports a real multi-year trend: a timeSeries request fetches one point per year; without
     * one, the (optional) surveyYear filter picks a single year. A question paused in that year's
     * survey model contributes nothing for that year — see PausedSurveyQuestions.
     */
    private static IndicatorDefinition financialInvestment() {
        return definition(
            FINANCIAL_INVESTMENT, "Financial Investment",
            "Reported financial investment in the given topic area(s), in euros. Survey values are "
                + "collected in millions of euros — this indicator applies an explicit x1,000,000 "
                + "scale before returning a value, so the returned number is already in euros, not "
                + "millions. The investmentArea filter is optional: omitted, every area's investment "
                + "is summed together; grouping by investmentArea instead returns one point per area.",
            IndicatorValueType.DECIMAL, IndicatorSemanticType.MEASURE, UnitType.CURRENCY, IndicatorFormat.CURRENCY, RenderHint.SCALAR,
            SUM_AGGREGATION_POLICY,
            null,
            Set.of(countryBinding(), filterOnlyBinding(SURVEY_YEAR_DIMENSION), filterableGroupableBinding(INVESTMENT_AREA_DIMENSION)),
            TIME_POLICY, TemporalNature.FLOW, HandlerKeys.SURVEY_STATS_TOOL, ScopeRollup.RESPONDENT_SUM
        );
    }

    /**
     * A national initiative's Yes/No answer per country, for the initiativeType(s) given by a
     * required EQ/IN filter. Grouped by country, each country keeps its own boolean ({@code null}
     * when it has no Yes/No answer) — the "National monitoring" maps, yes/no cells and the country x
     * area matrix when also grouped by initiativeType. Not grouped by country, the countries are
     * collapsed into the share (default) or count of Yes answers — "EU Countries with Policy on …"
     * (legacy ids 68/70/71/72), and per area when grouped by initiativeType ("Trends in National Open
     * Science Policies/Financial-Strategy by Areas", legacy ids 59/60/69/70).
     *
     * <p>The share's denominator is every respondent to the question that year (matching
     * observatory-ui's calculation, non-EU respondents included), so a respondent with no answer
     * counts as not Yes; a country filter narrows it to the requested countries present in the
     * survey. A timeSeries range gives one point per year; without one, the optional surveyYear
     * filter picks a single year.
     */
    private static IndicatorDefinition countryInitiativeStatus() {
        return definition(
            COUNTRY_INITIATIVE_STATUS, "Country Initiative Status",
            "Whether each country answered Yes to the national initiative question of the given "
                + "initiativeType(s). Grouped by country: one boolean per country (null when it gave "
                + "no Yes/No answer), per initiativeType when also grouped by it. Not grouped by "
                + "country: the percentage (SHARE_TRUE, default) or number (COUNT_TRUE) of countries "
                + "answering Yes, out of every respondent to the question that year — a respondent "
                + "with no answer counts as not Yes. An optional country filter narrows the countries "
                + "considered. A real multi-year trend when a timeSeries range is requested.",
            IndicatorValueType.BOOLEAN, IndicatorSemanticType.ATTRIBUTE, UnitType.NONE, IndicatorFormat.YES_NO, RenderHint.ENTITY_MAP,
            BOOLEAN_BY_COUNTRY_AGGREGATION_POLICY,
            null,
            Set.of(initiativeTypeFilterGroupBinding(), filterOnlyBinding(SURVEY_YEAR_DIMENSION), countryBinding()),
            TIME_POLICY, TemporalNature.STOCK, HandlerKeys.SURVEY_STATS_TOOL, ScopeRollup.RESPONDENT_SHARE
        );
    }

    /**
     * 4-state ("Mandatory policy"/"Policy but not mandatory"/"No policy"/"No data") counterpart to
     * countryInitiativeStatus(), for the "National Policy on X" rows (legacy ids 7/15/22/28/35/42/
     * 44/50/57/72) that ask for a Mandatory/Policy-but-not-mandatory/No-policy/No-data
     * breakdown — unlike the original assessment (a now-deleted planning doc found only flat Yes/No
     * policy questions), every "*_POLICY" initiativeType member does carry a nested "Is this policy
     * mandatory?" sub-question, live-verified against both the 2022 and 2023 survey years — see
     * SurveyStatsToolIndicatorQueryHandler.queryCountryPolicyStatus. Only valid for the 12
     * "<AREA>_POLICY" members and IMMEDIATE_OA_POLICY — any other member (e.g.
     * "*_FINANCIAL_STRATEGY", "*_MONITORING_INITIATIVE") has no mandatory sub-question to combine
     * with and is rejected with a 400.
     *
     * <p>initiativeType is EQ (one policy area) or IN (several), and — like
     * countryInitiativeStatus() — also GROUP-usable: an IN filter plus a groupBy on initiativeType
     * fans out one status per (country, initiativeType) pair, i.e. the "National Open Science
     * Policies by Countries and Areas" country×area matrix.
     *
     * <p>Also filterable/groupable by country, narrowing (or, since every row is already
     * per-country, redundantly re-confirming) the rows returned.
     *
     * <p>Supports a real multi-year trend (a timeSeries request fetches one status per country per
     * year); without one, the optional surveyYear filter picks a single
     * year.
     */
    private static IndicatorDefinition countryPolicyStatus() {
        return definition(
            COUNTRY_POLICY_STATUS, "Country Policy Status",
            "Per-country policy status (\"Mandatory policy\", \"Policy but not mandatory\", \"No "
                + "policy\", or \"No data\" for a country that hasn't answered) for the "
                + "given \"*_POLICY\" initiativeType. Combines that policy's base Yes/No question "
                + "with its nested \"is this policy mandatory?\" sub-question — a country with no "
                + "policy is \"No policy\" outright (the mandatory sub-question is skip-logic'd for "
                + "them in the survey itself, not a missing answer). No aggregation — always one "
                + "status per answering-or-pending country. Optionally filterable by country to "
                + "narrow the rows returned.",
            IndicatorValueType.TEXT, IndicatorSemanticType.ATTRIBUTE, UnitType.NONE, IndicatorFormat.CATEGORY, RenderHint.ENTITY_MAP,
            NO_AGGREGATION_POLICY,
            null,
            Set.of(policyInitiativeTypeFilterGroupBinding(), filterOnlyBinding(SURVEY_YEAR_DIMENSION), countryBinding()),
            TIME_POLICY, TemporalNature.STOCK, HandlerKeys.SURVEY_STATS_TOOL, ScopeRollup.NONE
        );
    }

    /**
     * Legacy id 66 — "National Monitoring (number of monitored areas per country)": for one
     * country, how many of every "*_MONITORING_INITIATIVE" initiativeType member did it answer Yes
     * to, out of all 12 topic areas. No initiativeType filter — the subset is fixed by this
     * indicator's own code, unlike countryInitiativeStatus(). Always one row
     * per country — no aggregation. Also filterable/groupable by
     * country, narrowing (or, since every row is already per-country, redundantly re-confirming)
     * the rows returned. Supports a real multi-year trend (a timeSeries request fetches one count
     * per country per year); without one, the optional surveyYear filter picks a single year.
     */
    private static IndicatorDefinition monitoredAreasCount() {
        return definition(
            MONITORED_AREAS_COUNT, "Monitored Areas Count",
            "Per-country count of topic areas (out of every \"*_MONITORING_INITIATIVE\" "
                + "initiativeType member) with a Yes national-monitoring-initiative answer that "
                + "year. No aggregation — always one count per country. Optionally filterable by "
                + "country to narrow the rows returned. Grouped by initiativeType instead, returns one point "
                + "per area: the number of countries with a Yes answer.",
            IndicatorValueType.INTEGER, IndicatorSemanticType.MEASURE, UnitType.COUNT, IndicatorFormat.NUMBER, RenderHint.ENTITY_MAP,
            NO_AGGREGATION_POLICY,
            null,
            Set.of(filterOnlyBinding(SURVEY_YEAR_DIMENSION), countryBinding(), initiativeTypeGroupOnlyBinding()),
            TIME_POLICY, TemporalNature.STOCK, HandlerKeys.SURVEY_STATS_TOOL, ScopeRollup.NONE
        );
    }

    /**
     * Legacy id 71 — "National Policies (number of policy areas per country)", the policy-side
     * counterpart to monitoredAreasCount(): for one country, how many of every "*_POLICY"
     * initiativeType member did it answer Yes to. Also filterable/groupable by country, narrowing
     * (or, since every row is already per-country, redundantly re-confirming) the rows returned.
     * Supports a real multi-year trend (a timeSeries request fetches one count per country per
     * year); without one, the optional surveyYear filter picks a single year.
     */
    private static IndicatorDefinition policyAreasCount() {
        return definition(
            POLICY_AREAS_COUNT, "Policy Areas Count",
            "Per-country count of topic areas (out of every \"*_POLICY\" initiativeType member) "
                + "with a Yes national-policy answer that year. No aggregation — always one count "
                + "per country. Optionally filterable by country to narrow the rows returned. "
                + "Grouped by initiativeType instead, returns one point per area: the number of "
                + "countries with a Yes answer.",
            IndicatorValueType.INTEGER, IndicatorSemanticType.MEASURE, UnitType.COUNT, IndicatorFormat.NUMBER, RenderHint.ENTITY_MAP,
            NO_AGGREGATION_POLICY,
            null,
            Set.of(filterOnlyBinding(SURVEY_YEAR_DIMENSION), countryBinding(), initiativeTypeGroupOnlyBinding()),
            TIME_POLICY, TemporalNature.STOCK, HandlerKeys.SURVEY_STATS_TOOL, ScopeRollup.NONE
        );
    }

    /**
     * Inventory row "Coverage of Researchers by National Open Science Policies in Europe": whether a
     * country's researchers (survey Question1, FTE) are covered by a Yes to a {@code *_POLICY}
     * initiativeType's question. Grouped by country, one boolean per country; otherwise the
     * researcher-weighted share of those booleans, out of every country with a researcher count that
     * year. Only the policy members of initiativeType are accepted. Supports a real multi-year trend
     * and fans out one point per initiativeType when grouped by it.
     */
    private static IndicatorDefinition researcherPolicyCoverage() {
        return definition(
            RESEARCHER_POLICY_COVERAGE, "Coverage of Researchers by National Open Science Policies",
            "Whether each country's researchers (survey Question1, FTE) are covered by a Yes on the "
                + "given policy initiativeType's question. Grouped by country: one boolean per country "
                + "(null when it gave no Yes/No answer). Not grouped by country (WEIGHTED_SHARE_TRUE, "
                + "default): the percentage of researchers in countries with a Yes, out of the "
                + "researchers of every country with a researcher count that year — a country with no "
                + "answer counts as not Yes, and one with an answer but no researcher count is left out "
                + "and listed as a WEIGHT_MISSING exclusion. An optional country filter "
                + "narrows the countries considered. One point per initiativeType when grouped by it; "
                + "a real multi-year trend when a timeSeries range is requested.",
            IndicatorValueType.BOOLEAN, IndicatorSemanticType.ATTRIBUTE, UnitType.NONE, IndicatorFormat.YES_NO, RenderHint.SCALAR,
            RESEARCHER_WEIGHTED_BY_COUNTRY_AGGREGATION_POLICY,
            null,
            Set.of(policyInitiativeTypeFilterGroupBinding(), filterOnlyBinding(SURVEY_YEAR_DIMENSION), countryBinding()),
            TIME_POLICY, TemporalNature.STOCK, HandlerKeys.SURVEY_STATS_TOOL, ScopeRollup.RESEARCHER_WEIGHTED_SHARE
        );
    }

    /**
     * Survey Question89: "How many repositories offered long-term data preservation in your
     * country?" — plain per-country integer count, structurally identical to financialInvestment()
     * apart from having no unit scale. Question code confirmed live against the real survey
     * stats-tool. Supports a real multi-year trend, same as financialInvestment().
     */
    private static IndicatorDefinition longTermPreservationCount() {
        return definition(
            LONG_TERM_PRESERVATION_COUNT, "Repositories with Long-Term Preservation",
            "Number of repositories offering long-term data preservation, per country (survey "
                + "Question89). Filterable/groupable by country (absent country filter aggregates "
                + "all countries with an answer, per the requested AggregationPolicy — SUM by default).",
            IndicatorValueType.INTEGER, IndicatorSemanticType.MEASURE, UnitType.COUNT, IndicatorFormat.NUMBER, RenderHint.SCALAR,
            SUM_AGGREGATION_POLICY,
            null,
            Set.of(countryBinding(), filterOnlyBinding(SURVEY_YEAR_DIMENSION)),
            TIME_POLICY, TemporalNature.STOCK, HandlerKeys.SURVEY_STATS_TOOL, ScopeRollup.RESPONDENT_SUM
        );
    }

    /**
     * Survey Question101: "How many projects with a citizen science dimension were started in
     * your country?" — plain per-country integer count, same shape as longTermPreservationCount().
     * Question code confirmed live against the real survey stats-tool. Supports a real multi-year
     * trend, same as financialInvestment().
     */
    private static IndicatorDefinition citizenScienceNewProjectsCount() {
        return definition(
            CITIZEN_SCIENCE_NEW_PROJECTS_COUNT, "New Citizen Science Projects",
            "Number of new projects with a citizen science dimension started, per country (survey "
                + "Question101). Filterable/groupable by country (absent country filter aggregates "
                + "all countries with an answer, per the requested AggregationPolicy — SUM by default).",
            IndicatorValueType.INTEGER, IndicatorSemanticType.MEASURE, UnitType.COUNT, IndicatorFormat.NUMBER, RenderHint.SCALAR,
            SUM_AGGREGATION_POLICY,
            null,
            Set.of(countryBinding(), filterOnlyBinding(SURVEY_YEAR_DIMENSION)),
            TIME_POLICY, TemporalNature.FLOW, HandlerKeys.SURVEY_STATS_TOOL, ScopeRollup.RESPONDENT_SUM
        );
    }

    /**
     * Survey Question73: "How many Open-Source software sets were published in your country?" —
     * plain per-country integer count, same shape as longTermPreservationCount()/
     * citizenScienceNewProjectsCount(). Distinct from software.count, which counts OpenAIRE-indexed
     * software records — this is the survey's self-reported per-country figure instead, a genuinely
     * different data source kept separate rather than collapsed into software.count (see
     * IndicatorCodes.SOFTWARE_OPEN_SOURCE_SETS_COUNT). Question code confirmed live against the real
     * survey stats-tool for both 2022 and 2023. Supports a real multi-year trend, same as
     * financialInvestment().
     */
    private static IndicatorDefinition softwareOpenSourceSetsCount() {
        return definition(
            SOFTWARE_OPEN_SOURCE_SETS_COUNT, "Open-Source Software Sets Published",
            "Number of open-source software sets published, per country, as self-reported in the "
                + "national survey (survey Question73) — distinct from software.count, which counts "
                + "OpenAIRE-indexed software records directly. Filterable/groupable by country "
                + "(absent country filter aggregates all countries with an answer, per the requested "
                + "AggregationPolicy — SUM by default).",
            IndicatorValueType.INTEGER, IndicatorSemanticType.MEASURE, UnitType.COUNT, IndicatorFormat.NUMBER, RenderHint.SCALAR,
            SUM_AGGREGATION_POLICY,
            null,
            Set.of(countryBinding(), filterOnlyBinding(SURVEY_YEAR_DIMENSION)),
            TIME_POLICY, TemporalNature.FLOW, HandlerKeys.SURVEY_STATS_TOOL, ScopeRollup.RESPONDENT_SUM
        );
    }

    /**
     * Local-only — no external HTTP call. Backed directly by
     * SurveyServiceImpl.getCountriesWithValidatedAnswer, deduplicated (that method returns one
     * entry per validated answer, not per distinct country). surveyId is a required filter since
     * there's no "latest survey" concept to default to. Also optionally filterable by country,
     * narrowing the count to just the requested country/countries that have a validated answer
     * (absent means every distinct country, as before).
     */
    private static IndicatorDefinition countriesWithValidatedAnswers() {
        return definition(
            COUNTRIES_WITH_VALIDATED_ANSWERS, "Countries with Validated Survey Answers",
            "Number of distinct countries with at least one validated answer for the given survey. "
                + "The surveyId filter is required — there is no meaningful value without "
                + "specifying which survey. An optional country filter narrows the count to just the "
                + "requested country/countries.",
            IndicatorValueType.INTEGER, IndicatorSemanticType.MEASURE, UnitType.COUNT, IndicatorFormat.NUMBER, RenderHint.SCALAR,
            NO_AGGREGATION_POLICY,
            null,
            Set.of(requiredEqFilterBinding(SURVEY_ID_DIMENSION), countryFilterOnlyBinding()),
            NON_TIME_SERIES_POLICY, TemporalNature.STOCK, HandlerKeys.LOCAL_REGISTRY, ScopeRollup.NONE
        );
    }

    /**
     * Local-only — no external HTTP call. Backed directly by Stakeholder records of type
     * "eosc-sb" (the EOSC Steering Board country representatives) — hardcoded, not a
     * client-filterable dimension, since this indicator is specifically about EOSC Steering Board
     * country participation, not stakeholder types in general. Optionally filterable by the
     * participating country itself, narrowing the count to just the requested country/countries.
     */
    private static IndicatorDefinition stakeholderParticipatingCountriesCount() {
        return definition(
            STAKEHOLDER_PARTICIPATING_COUNTRIES_COUNT, "Participating Countries",
            "Number of distinct countries with an EOSC Steering Board stakeholder registered. An "
                + "optional country filter narrows the count to just the requested country/countries.",
            IndicatorValueType.INTEGER, IndicatorSemanticType.MEASURE, UnitType.COUNT, IndicatorFormat.NUMBER, RenderHint.SCALAR,
            NO_AGGREGATION_POLICY,
            null,
            Set.of(countryFilterOnlyBinding()),
            NON_TIME_SERIES_POLICY, TemporalNature.STOCK, HandlerKeys.LOCAL_REGISTRY, ScopeRollup.NONE
        );
    }

    private static IndicatorDimensionBinding countryBinding() {
        return new IndicatorDimensionBinding(
            COUNTRY_DIMENSION,
            Set.of(DimensionUsage.FILTER, DimensionUsage.GROUP),
            Set.of(FilterOperator.EQ, FilterOperator.IN),
            false
        );
    }

    /**
     * EQ/IN-filterable country binding without GROUP usage — for indicators whose result shape
     * doesn't have a client-toggleable per-country breakdown (either because it's a plain scalar, or
     * because it already always groups by country regardless of what the caller asks for). Every
     * indicator in this catalog accepts a country filter (one or more countries OR'd together;
     * absent means unscoped/all-respondents); this is the binding for the ones where GROUP isn't a
     * meaningful additional capability, unlike {@link #countryBinding()}.
     */
    private static IndicatorDimensionBinding countryFilterOnlyBinding() {
        return new IndicatorDimensionBinding(
            COUNTRY_DIMENSION, Set.of(DimensionUsage.FILTER), Set.of(FilterOperator.EQ, FilterOperator.IN), false
        );
    }

    /** A single required EQ-only filter dimension — no group usage, no other operators. Used by initiativeType and surveyId. */
    private static IndicatorDimensionBinding requiredEqFilterBinding(String dimensionCode) {
        return new IndicatorDimensionBinding(
            dimensionCode, Set.of(DimensionUsage.FILTER), Set.of(FilterOperator.EQ), true
        );
    }

    /**
     * Required EQ (single area) or IN (several) filter, also GROUP-usable — used by initiativeType
     * on countryInitiativeStatus(): EQ picks one area for the original
     * single-area shape, IN + a groupBy fans out one point per area (the country x area matrix /
     * trend-by-area rows).
     */
    private static IndicatorDimensionBinding initiativeTypeFilterGroupBinding() {
        return new IndicatorDimensionBinding(
            INITIATIVE_TYPE_DIMENSION, Set.of(DimensionUsage.FILTER, DimensionUsage.GROUP),
            Set.of(FilterOperator.EQ, FilterOperator.IN), true, true
        );
    }

    /**
     * {@link #initiativeTypeFilterGroupBinding()} narrowed to the members with a mandatory
     * sub-question: every {@code *_POLICY} member and {@link OpenScienceArea#IMMEDIATE_OA_POLICY}.
     */
    private static IndicatorDimensionBinding policyInitiativeTypeFilterGroupBinding() {
        List<String> policyTypes = new ArrayList<>(OpenScienceArea.initiativeTypes(OpenScienceArea.InitiativeKind.POLICY));
        policyTypes.add(OpenScienceArea.IMMEDIATE_OA_POLICY);
        return initiativeTypeFilterGroupBinding().withAllowedMembers(policyTypes);
    }

    /** Optional initiativeType grouping with no filtering: fans a per-country count out into one count per area. */
    private static IndicatorDimensionBinding initiativeTypeGroupOnlyBinding() {
        return new IndicatorDimensionBinding(
            INITIATIVE_TYPE_DIMENSION, Set.of(DimensionUsage.GROUP), Set.of(), false
        );
    }

    /** EQ/IN filterable and groupable, optional — used by classification/fieldOfScience. */
    private static IndicatorDimensionBinding filterableGroupableBinding(String dimensionCode) {
        return new IndicatorDimensionBinding(
            dimensionCode, Set.of(DimensionUsage.FILTER, DimensionUsage.GROUP), Set.of(FilterOperator.EQ, FilterOperator.IN), false
        );
    }

    /** A single optional EQ-only filter dimension — no group usage. Used by goldOA/greenOA. */
    private static IndicatorDimensionBinding filterOnlyBinding(String dimensionCode) {
        return new IndicatorDimensionBinding(
            dimensionCode, Set.of(DimensionUsage.FILTER), Set.of(FilterOperator.EQ), false
        );
    }

    /**
     * Fills in the boilerplate every definition shares verbatim: a fresh id, a providerIndicatorKey
     * always equal to the indicator's own code, and the fixed PUBLIC/ACTIVE/version-1 trailer.
     */
    private static IndicatorDefinition definition(
            String code, String label, String description,
            IndicatorValueType valueType, IndicatorSemanticType semanticType, UnitType unit, IndicatorFormat format, RenderHint renderHint,
            AggregationPolicy aggregationPolicy, RatioPolicy ratioPolicy,
            Set<IndicatorDimensionBinding> dimensionBindings, TimePolicy timePolicy, TemporalNature temporalNature,
            String handlerKey, ScopeRollup scopeRollup) {
        return new IndicatorDefinition(
            UUID.randomUUID(), code, label, description,
            valueType, semanticType, unit, format, renderHint,
            aggregationPolicy, ratioPolicy, dimensionBindings, timePolicy, temporalNature,
            new IndicatorExecutionBinding(handlerKey, code),
            IndicatorAccessLevel.PUBLIC, IndicatorStatus.ACTIVE, 1, scopeRollup
        );
    }
}
