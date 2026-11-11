package eu.openaire.observatory.indicator.survey;

import eu.openaire.observatory.indicator.model.IndicatorCodes;
import eu.openaire.observatory.indicator.plan.IndicatorExecutionPlan;
import eu.openaire.observatory.indicator.result.IndicatorResult;

import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

/** The reference years a survey query covers, and the period dimension each year's points carry. */
final class SurveyPeriods {

    private SurveyPeriods() {
    }

    /**
     * Every year in the plan's time range, or the single year of its surveyYear filter when it has
     * no time range. A plan with neither is invalid.
     */
    static List<Integer> years(IndicatorExecutionPlan plan) {
        if (plan.timeRange() != null) {
            return IntStream.rangeClosed(plan.timeRange().from(), plan.timeRange().to()).boxed().toList();
        }
        List<String> yearFilterValues = plan.filterValues(IndicatorCodes.SURVEY_YEAR_DIMENSION);
        if (yearFilterValues.isEmpty()) {
            throw new IllegalStateException(
                "Expected either a timeSeries range or a surveyYear filter to already have been validated");
        }
        return List.of(Integer.parseInt(yearFilterValues.get(0)));
    }

    /** No period dimension without a time range; otherwise the year as the period. */
    static Map<String, Object> dimensions(IndicatorExecutionPlan plan, int year) {
        return plan.timeRange() == null ? Map.of() : Map.of(IndicatorResult.PERIOD_DIMENSION, String.valueOf(year));
    }
}
