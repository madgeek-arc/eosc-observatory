package eu.openaire.observatory.indicator.survey;

import eu.openaire.observatory.indicator.handler.IndicatorResults;
import eu.openaire.observatory.indicator.model.IndicatorCodes;
import eu.openaire.observatory.indicator.plan.IndicatorExecutionPlan;
import eu.openaire.observatory.indicator.result.IndicatorDataPoint;
import eu.openaire.observatory.indicator.result.ExclusionReason;
import eu.openaire.observatory.indicator.result.IndicatorExclusion;
import eu.openaire.observatory.indicator.result.IndicatorResult;
import eu.openaire.observatory.indicator.support.NumericAggregation;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Survey indicators built from per-country numeric answers, listed per country or collapsed with
 * the plan's aggregation.
 */
final class SurveyNumericQueries {

    private static final String COUNTRY_DIMENSION = IndicatorCodes.COUNTRY_DIMENSION;
    private static final String INVESTMENT_AREA_DIMENSION = IndicatorCodes.INVESTMENT_AREA_DIMENSION;

    private final SurveyQuestionSource questions;

    SurveyNumericQueries(SurveyQuestionSource questions) {
        this.questions = questions;
    }

    /**
     * Applies the requested AggregationPolicy server-side over per-country values still in millions
     * of euros; each year's aggregated (or per-country) result is scaled x1,000,000 to euros
     * afterward. One data point per year when a timeSeries range was requested, otherwise a single
     * point for the year picked by an explicit surveyYear filter.
     *
     * <p>investmentArea is optional: omitted, every area's investment is summed together first
     * (per country, then across countries per the requested aggregation) — "Total amount of
     * investments in EOSC and Open Science". Grouping by investmentArea instead fans out into one
     * point per area — "Investments in EOSC and Open Science (by Open Science area)". Both compose
     * with country grouping (area x country) the same way country grouping alone already did.
     */
    IndicatorResult financialInvestment(IndicatorExecutionPlan plan) {
        CountrySelection countries = CountrySelection.from(plan);
        List<String> areas = plan.filterValues(INVESTMENT_AREA_DIMENSION);
        if (areas.isEmpty()) {
            areas = SurveyQuestionCodes.investmentAreas();
        }
        boolean byCountry = plan.groupByCodes().contains(COUNTRY_DIMENSION);
        boolean byArea = plan.groupByCodes().contains(INVESTMENT_AREA_DIMENSION);

        List<IndicatorDataPoint> data = new ArrayList<>();
        List<IndicatorExclusion> exclusions = new ArrayList<>();
        List<Integer> years = SurveyPeriods.years(plan);
        SurveyQuestionSource.Scope source = questions.open(years, areas.stream().map(SurveyQuestionCodes::forInvestmentArea).toList());
        for (int year : years) {
            Map<String, Object> periodDimensions = SurveyPeriods.dimensions(plan, year);

            List<String> unpausedAreas = source.unpausedMembers(exclusions, year, INVESTMENT_AREA_DIMENSION, areas,
                SurveyQuestionCodes::forInvestmentArea, byArea);
            if (unpausedAreas.isEmpty()) {
                continue;
            }
            Map<String, Map<String, Double>> millionsByCountryPerArea = new LinkedHashMap<>();
            Map<String, Double> millionsByCountryAllAreas = new LinkedHashMap<>();
            for (String area : unpausedAreas) {
                Map<String, Double> millionsByCountry = source.answers(year, SurveyQuestionCodes.forInvestmentArea(area), plan.definition().code()).numbers();
                millionsByCountryPerArea.put(area, millionsByCountry);
                millionsByCountry.forEach((country, millions) -> millionsByCountryAllAreas.merge(country, millions, Double::sum));
            }

            if (byArea) {
                for (String area : unpausedAreas) {
                    Map<String, Double> millionsByCountry = millionsByCountryPerArea.get(area);
                    if (byCountry) {
                        countries.narrow(millionsByCountry).forEach((country, millions) -> {
                            Map<String, Object> dimensions = new LinkedHashMap<>(periodDimensions);
                            dimensions.put(INVESTMENT_AREA_DIMENSION, area);
                            dimensions.put(COUNTRY_DIMENSION, country);
                            data.add(new IndicatorDataPoint(dimensions, millions == null ? null : toEuros(millions)));
                        });
                    } else {
                        Object aggregated = aggregatedEuros(plan, millionsByCountry);
                        Map<String, Object> dimensions = new LinkedHashMap<>(periodDimensions);
                        dimensions.put(INVESTMENT_AREA_DIMENSION, area);
                        data.add(new IndicatorDataPoint(dimensions, aggregated));
                    }
                }
            } else if (byCountry) {
                countries.narrow(millionsByCountryAllAreas).forEach((country, millions) -> {
                    Map<String, Object> dimensions = new LinkedHashMap<>(periodDimensions);
                    dimensions.put(COUNTRY_DIMENSION, country);
                    data.add(new IndicatorDataPoint(dimensions, millions == null ? null : toEuros(millions)));
                });
            } else {
                data.add(new IndicatorDataPoint(periodDimensions, aggregatedEuros(plan, millionsByCountryAllAreas)));
            }
        }
        List<String> dimensionKeys = new ArrayList<>();
        if (byArea) {
            dimensionKeys.add(INVESTMENT_AREA_DIMENSION);
        }
        if (byCountry) {
            dimensionKeys.add(COUNTRY_DIMENSION);
        }
        return IndicatorResults.of(plan, plan.resultDimensions(dimensionKeys), data, exclusions);
    }

    private Object aggregatedEuros(IndicatorExecutionPlan plan, Map<String, Double> millionsByCountry) {
        Number aggregatedMillions = (Number) NumericAggregation.apply(plan.aggregation(), CountrySelection.from(plan).selected(millionsByCountry));
        return aggregatedMillions == null ? null : toEuros(aggregatedMillions.doubleValue());
    }

    /** Survey values are collected in millions of euros; the indicator's declared unit is plain currency (euros). */
    private static double toEuros(double millions) {
        return millions * 1_000_000.0;
    }

    /**
     * A plain per-country integer count read from one question, with no unit scaling. Grouping by
     * country lists each country; otherwise the requested aggregation collapses the countries into
     * one value per year.
     */
    IndicatorResult countByQuestion(IndicatorExecutionPlan plan, String questionCode) {
        CountrySelection countries = CountrySelection.from(plan);
        boolean byCountry = plan.groupByCodes().contains(COUNTRY_DIMENSION);

        List<IndicatorDataPoint> data = new ArrayList<>();
        List<IndicatorExclusion> exclusions = new ArrayList<>();
        List<Integer> years = SurveyPeriods.years(plan);
        SurveyQuestionSource.Scope source = questions.open(years, List.of(questionCode));
        for (int year : years) {
            if (source.isPaused(year, questionCode)) {
                exclusions.add(IndicatorExclusion.omitted(year, ExclusionReason.QUESTION_PAUSED));
                continue;
            }
            Map<String, Long> countByCountry = source.answers(year, questionCode, plan.definition().code()).counts();
            Map<String, Object> periodDimensions = SurveyPeriods.dimensions(plan, year);

            if (byCountry) {
                countries.narrow(countByCountry).forEach((country, value) -> {
                    Map<String, Object> dimensions = new LinkedHashMap<>(periodDimensions);
                    dimensions.put(COUNTRY_DIMENSION, country);
                    data.add(new IndicatorDataPoint(dimensions, value));
                });
            } else {
                Object aggregated = NumericAggregation.apply(plan.aggregation(), countries.selected(countByCountry));
                data.add(new IndicatorDataPoint(periodDimensions, aggregated));
            }
        }
        return IndicatorResults.of(plan, plan.resultDimensions(byCountry ? List.of(COUNTRY_DIMENSION) : List.of()), data, exclusions);
    }
}
