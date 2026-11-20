package eu.openaire.observatory.indicator.survey;

import eu.openaire.observatory.indicator.model.AggregationType;
import eu.openaire.observatory.indicator.model.IndicatorCodes;
import eu.openaire.observatory.indicator.handler.IndicatorResults;
import eu.openaire.observatory.indicator.handler.IndicatorQueryHandler;
import eu.openaire.observatory.indicator.handler.RatioPercentage;
import eu.openaire.observatory.indicator.model.InitiativeStatus;
import eu.openaire.observatory.indicator.result.IndicatorDataPoint;
import eu.openaire.observatory.indicator.result.IndicatorResult;
import eu.openaire.observatory.indicator.plan.IndicatorExecutionPlan;
import eu.openaire.observatory.service.SurveyService;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Benchmark-only, in-process (no external HTTP call) equivalent of {@link SurveyStatsToolIndicatorQueryHandler}'s
 * {@code oa.country_initiative_status} logic (per-country booleans, or the share of Yes answers), reading the same
 * {@code survey_answer} data straight from this app's own registry via {@link SurveyService}
 * instead of a remote survey-stats-tool named query. Lives in test sources, so it is never a
 * Spring bean and serves no live traffic.
 *
 * <p>Yes/No row processing is duplicated from {@link SurveyStatsToolIndicatorQueryHandler} rather
 * than shared, so each handler does its own real work end-to-end and a benchmark between the two
 * is apples-to-apples.
 */
public class LocalSurveyStatsIndicatorQueryHandler implements IndicatorQueryHandler {

    public static final String HANDLER_KEY = "local-survey-stats";

    private static final String COUNTRY_DIMENSION = IndicatorCodes.COUNTRY_DIMENSION;
    private static final String INITIATIVE_TYPE_DIMENSION = IndicatorCodes.INITIATIVE_TYPE_DIMENSION;
    private static final String SURVEY_YEAR_DIMENSION = IndicatorCodes.SURVEY_YEAR_DIMENSION;


    /** One survey question per fixed initiativeType member. */
    private static final Map<String, String> QUESTION_CODE_BY_INITIATIVE_TYPE = SurveyQuestionCodes.byInitiativeType();

    private final SurveyService surveyService;

    public LocalSurveyStatsIndicatorQueryHandler(SurveyService surveyService) {
        this.surveyService = surveyService;
    }

    @Override
    public String handlerKey() {
        return HANDLER_KEY;
    }

    @Override
    public Set<String> supportedIndicatorKeys() {
        return Set.of(IndicatorCodes.COUNTRY_INITIATIVE_STATUS);
    }

    @Override
    public IndicatorResult execute(IndicatorExecutionPlan plan) {
        String providerIndicatorKey = plan.definition().executionBinding().providerIndicatorKey();
        return switch (providerIndicatorKey) {
            case IndicatorCodes.COUNTRY_INITIATIVE_STATUS -> plan.aggregation() == AggregationType.NONE
                ? queryCountryInitiativeStatus(plan)
                : queryYesShare(plan);
            default -> throw new IllegalStateException(
                "LocalSurveyStatsIndicatorQueryHandler has no logic for providerIndicatorKey: " + providerIndicatorKey);
        };
    }

    private IndicatorResult queryCountryInitiativeStatus(IndicatorExecutionPlan plan) {
        String questionCode = questionCodeForInitiativeType(plan.requiredFilterValue(INITIATIVE_TYPE_DIMENSION));
        InitiativeStatusFetch fetch = fetchInitiativeStatusByCountry(resolveYear(plan), questionCode);

        Map<String, Boolean> answerByCountry = new LinkedHashMap<>();
        fetch.byCountry().forEach((country, status) -> answerByCountry.put(country,
            InitiativeStatus.YES.equals(status) ? Boolean.TRUE : InitiativeStatus.NO.equals(status) ? Boolean.FALSE : null));
        List<IndicatorDataPoint> data = byCountryDataPoints(answerByCountry);
        return IndicatorResults.of(plan, plan.resultDimensions(List.of(COUNTRY_DIMENSION)), data);
    }

    private IndicatorResult queryYesShare(IndicatorExecutionPlan plan) {
        String questionCode = questionCodeForInitiativeType(plan.requiredFilterValue(INITIATIVE_TYPE_DIMENSION));
        InitiativeStatusFetch fetch = fetchInitiativeStatusByCountry(resolveYear(plan), questionCode);

        long adopted = fetch.byCountry().values().stream()
            .filter(InitiativeStatus.YES::equals).count();
        Object value = RatioPercentage.of(adopted, fetch.totalRespondents());

        return IndicatorResults.of(plan, plan.resultDimensions(List.of()), List.of(new IndicatorDataPoint(Map.of(), value)));
    }

    /**
     * Fetches the raw per-country Yes/No/no-answer rows locally, once; shared by both query
     * methods. Non-respondent countries are reported as NO_DATA rather than dropped, matching
     * SurveyStatsToolIndicatorQueryHandler's own 3-state behavior.
     */
    private InitiativeStatusFetch fetchInitiativeStatusByCountry(int year, String questionCode) {
        List<List<String>> rows = SurveyEditions.forReferenceYear(year)
            .map(edition -> surveyService.getQuestionAnswersByCountry(edition.surveyId(), questionCode))
            .orElse(List.of());

        Map<String, String> byCountry = new LinkedHashMap<>();
        for (List<String> row : rows) {
            String country = row.get(0);
            String rawValue = row.size() > 1 ? row.get(1) : null;
            byCountry.put(country, isNoAnswer(rawValue) ? InitiativeStatus.NO_DATA : switch (rawValue) {
                case "Yes" -> InitiativeStatus.YES;
                case "No" -> InitiativeStatus.NO;
                default -> throw new SurveyStatsToolQueryException(
                    "Unexpected value for %s/%s: %s".formatted(questionCode, country, rawValue));
            });
        }
        return new InitiativeStatusFetch(byCountry, rows.size());
    }

    private record InitiativeStatusFetch(Map<String, String> byCountry, int totalRespondents) {
    }

    private List<IndicatorDataPoint> byCountryDataPoints(Map<String, ?> valueByCountry) {
        return valueByCountry.entrySet().stream()
            .map(entry -> new IndicatorDataPoint(Map.of(COUNTRY_DIMENSION, entry.getKey()), entry.getValue()))
            .toList();
    }

    /** A real JSON null, the literal string "null", and an empty string all mean "no answer" — same as SurveyStatsToolIndicatorQueryHandler. */
    private static boolean isNoAnswer(String rawValue) {
        return rawValue == null || rawValue.isBlank() || rawValue.equals("null");
    }

    private String questionCodeForInitiativeType(String initiativeType) {
        String questionCode = QUESTION_CODE_BY_INITIATIVE_TYPE.get(initiativeType);
        if (questionCode == null) {
            throw new IllegalStateException("No survey question mapped for initiativeType: " + initiativeType);
        }
        return questionCode;
    }

    private int resolveYear(IndicatorExecutionPlan plan) {
        return Integer.parseInt(plan.requiredFilterValue(SURVEY_YEAR_DIMENSION));
    }
}
