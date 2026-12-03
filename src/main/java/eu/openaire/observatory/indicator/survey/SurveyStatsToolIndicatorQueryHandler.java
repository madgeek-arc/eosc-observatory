package eu.openaire.observatory.indicator.survey;

import eu.openaire.observatory.indicator.model.OpenScienceArea;
import eu.openaire.observatory.indicator.handler.HandlerKeys;
import eu.openaire.observatory.indicator.handler.IndicatorQueryHandler;
import eu.openaire.observatory.indicator.handler.ProviderIndicatorRoutes;
import eu.openaire.observatory.indicator.model.IndicatorCodes;
import eu.openaire.observatory.indicator.plan.IndicatorExecutionPlan;
import eu.openaire.observatory.indicator.result.CoveredScope;
import eu.openaire.observatory.indicator.result.IndicatorResult;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.Map;
import java.util.Set;

/**
 * Serves the indicators sourced from the external survey stats-tool.
 *
 * <p>Every year here is a reference year: the year a survey's data describes, which
 * {@link SurveyEditions} translates to the stats-tool's own year for that survey. Any requested year
 * is served. When a year has no survey, the stats-tool has no data for a question, the question is
 * paused in that year's survey model, or a value can't be read as the expected Yes/No or number,
 * that country/period carries no answer, which composes into {@code null} values rather than an
 * error.
 *
 * <p>With a timeSeries range, every indicator returns one point per year; without one, the
 * surveyYear filter picks a single year.
 */
@Service
public class SurveyStatsToolIndicatorQueryHandler implements IndicatorQueryHandler {

    /** A survey query covers the countries that answered it, whichever they are. */
    private static final CoveredScope RESPONDENTS = new CoveredScope("every country that answered the survey", null);

    public static final String HANDLER_KEY = HandlerKeys.SURVEY_STATS_TOOL;

    private final ProviderIndicatorRoutes routes;

    @Autowired
    public SurveyStatsToolIndicatorQueryHandler(SurveyStatsToolQueryBuilder queryBuilder, SurveyStatsToolClient client,
                                                PausedSurveyQuestions pausedQuestions,
                                                @Value("${indicator.survey.first-year:2021}") int firstSurveyYear,
                                                @Value("${indicator.survey.max-upstream-calls:150}") int maxUpstreamCalls,
                                                @Value("${indicator.survey.bundle.enabled:true}") boolean bundleEnabled) {
        SurveyQuestionSource questions = new SurveyQuestionSource(
            queryBuilder, client, pausedQuestions, firstSurveyYear, maxUpstreamCalls, bundleEnabled);
        SurveyStatusQueries status = new SurveyStatusQueries(questions);
        SurveyNumericQueries numeric = new SurveyNumericQueries(questions);
        this.routes = new ProviderIndicatorRoutes(HANDLER_KEY, Map.ofEntries(
            Map.entry(IndicatorCodes.FINANCIAL_INVESTMENT, numeric::financialInvestment),
            Map.entry(IndicatorCodes.COUNTRY_INITIATIVE_STATUS, status::countryInitiativeStatus),
            Map.entry(IndicatorCodes.RESEARCHER_POLICY_COVERAGE, status::researcherPolicyCoverage),
            Map.entry(IndicatorCodes.COUNTRY_POLICY_STATUS, status::countryPolicyStatus),
            Map.entry(IndicatorCodes.MONITORED_AREAS_COUNT, plan -> status.areasCount(plan, OpenScienceArea.InitiativeKind.MONITORING_INITIATIVE)),
            Map.entry(IndicatorCodes.POLICY_AREAS_COUNT, plan -> status.areasCount(plan, OpenScienceArea.InitiativeKind.POLICY)),
            Map.entry(IndicatorCodes.LONG_TERM_PRESERVATION_COUNT, plan -> numeric.countByQuestion(plan, SurveyQuestionCodes.LONG_TERM_PRESERVATION)),
            Map.entry(IndicatorCodes.CITIZEN_SCIENCE_NEW_PROJECTS_COUNT, plan -> numeric.countByQuestion(plan, SurveyQuestionCodes.CITIZEN_SCIENCE_NEW_PROJECTS)),
            Map.entry(IndicatorCodes.SOFTWARE_OPEN_SOURCE_SETS_COUNT, plan -> numeric.countByQuestion(plan, SurveyQuestionCodes.SOFTWARE_OPEN_SOURCE_SETS))
        ));
    }

    /** Reads every question with its own per-year call, without the answers bundle. */
    public SurveyStatsToolIndicatorQueryHandler(SurveyStatsToolQueryBuilder queryBuilder, SurveyStatsToolClient client,
                                                PausedSurveyQuestions pausedQuestions) {
        this(queryBuilder, client, pausedQuestions, 2021, 150, false);
    }

    @Override
    public String handlerKey() {
        return HANDLER_KEY;
    }

    @Override
    public Set<String> supportedIndicatorKeys() {
        return routes.keys();
    }

    @Override
    public IndicatorResult execute(IndicatorExecutionPlan plan) {
        return routes.execute(plan).withCoveredScope(RESPONDENTS);
    }
}
