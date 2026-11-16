package eu.openaire.observatory.indicator.survey;

import eu.openaire.observatory.indicator.model.OpenScienceArea;
import eu.openaire.observatory.indicator.handler.IndicatorResults;
import eu.openaire.observatory.indicator.handler.RatioPercentage;
import eu.openaire.observatory.indicator.model.IndicatorCodes;
import eu.openaire.observatory.indicator.model.InitiativeStatus;
import eu.openaire.observatory.indicator.model.PolicyStatus;
import eu.openaire.observatory.indicator.plan.IndicatorExecutionPlan;
import eu.openaire.observatory.indicator.result.IndicatorDataPoint;
import eu.openaire.observatory.indicator.result.ExclusionReason;
import eu.openaire.observatory.indicator.result.IndicatorExclusion;
import eu.openaire.observatory.indicator.result.IndicatorResult;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

/**
 * Survey indicators built from per-country Yes/No initiative answers: raw statuses, coverage
 * percentages and counts of areas answered Yes.
 *
 * <p>oa.country_initiative_status and oa.eu_country_coverage are two renderings of the same
 * per-initiativeType dataset: one the raw per-country status, one a percentage. The coverage
 * denominator is that year's raw respondent count, including countries that gave no answer, not a
 * fixed EU-membership population, so despite its name it isn't filtered to EU countries.
 */
final class SurveyStatusQueries {

    private static final String COUNTRY_DIMENSION = IndicatorCodes.COUNTRY_DIMENSION;
    private static final String INITIATIVE_TYPE_DIMENSION = IndicatorCodes.INITIATIVE_TYPE_DIMENSION;

    private final SurveyQuestionSource questions;

    SurveyStatusQueries(SurveyQuestionSource questions) {
        this.questions = questions;
    }

    /**
     * One row per (country, initiativeType) that answered. Country grouping is always present,
     * inherent to this indicator's meaning; initiativeType additionally fans out into its own
     * dimension when the plan groups by it (e.g. the "National Monitoring/Policies of Open Science by
     * Countries and Areas" country x area matrix — a flat list of (country, initiativeType, status)
     * triples the caller pivots into a matrix, needing no dedicated matrix RenderHint). Otherwise
     * initiativeType must resolve to exactly one value (the original single-type snapshot shape).
     *
     * <p>Supports a real multi-year trend (one point per year, like {@link #euCountryCoverage}):
     * a timeSeries range fetches one status per country per year; otherwise the single year comes
     * from the surveyYear filter.
     */
    IndicatorResult countryInitiativeStatus(IndicatorExecutionPlan plan) {
        CountrySelection countries = CountrySelection.from(plan);
        List<String> types = plan.filterValues(INITIATIVE_TYPE_DIMENSION);
        boolean byType = plan.groupByCodes().contains(INITIATIVE_TYPE_DIMENSION);

        List<IndicatorDataPoint> data = new ArrayList<>();
        List<IndicatorExclusion> exclusions = new ArrayList<>();
        List<Integer> years = SurveyPeriods.years(plan);
        SurveyQuestionSource.Scope source = questions.open(years, initiativeQuestions(types));
        for (int year : years) {
            Map<String, Object> periodDimensions = SurveyPeriods.dimensions(plan, year);
            for (String type : types) {
                if (source.excludeIfPaused(exclusions, year, INITIATIVE_TYPE_DIMENSION, type, SurveyQuestionCodes.forInitiativeType(type))) {
                    continue;
                }
                SurveyQuestionSource.Answers fetch = source.answers(year, SurveyQuestionCodes.forInitiativeType(type), plan.definition().code());
                countries.narrow(fetch.statuses(), InitiativeStatus.AWAITING_DATA).forEach((country, status) -> {
                    Map<String, Object> dimensions = new LinkedHashMap<>(periodDimensions);
                    dimensions.put(COUNTRY_DIMENSION, country);
                    if (byType) {
                        dimensions.put(INITIATIVE_TYPE_DIMENSION, type);
                    }
                    data.add(new IndicatorDataPoint(dimensions, status));
                });
            }
        }
        List<String> dimensionKeys = byType
            ? List.of(COUNTRY_DIMENSION, INITIATIVE_TYPE_DIMENSION) : List.of(COUNTRY_DIMENSION);
        return IndicatorResults.of(plan, plan.resultDimensions(dimensionKeys), data, exclusions);
    }

    /**
     * Denominator is that year's raw survey respondent count for this question (matching
     * observatory-ui's own calculatePercentage exactly) — a country with no answer still counts
     * toward the denominator, it's just not counted as adopting. An optional country filter narrows
     * both numerator and denominator to just the requested country/countries (respondents outside
     * the filter, if any); grouping by country instead returns one 0%/100% row per (scoped) country.
     * Supports a real multi-year trend (one point per year) and — like
     * {@link #countryInitiativeStatus} — fans out into one point per initiativeType when the plan groups
     * by it (e.g. "Trends in National Open Science Policies by Areas": one %-per-year series per
     * policy area, in a single query).
     */
    IndicatorResult euCountryCoverage(IndicatorExecutionPlan plan) {
        CountrySelection countries = CountrySelection.from(plan);
        List<String> types = plan.filterValues(INITIATIVE_TYPE_DIMENSION);
        boolean byType = plan.groupByCodes().contains(INITIATIVE_TYPE_DIMENSION);
        boolean byCountry = plan.groupByCodes().contains(COUNTRY_DIMENSION);

        List<IndicatorDataPoint> data = new ArrayList<>();
        List<IndicatorExclusion> exclusions = new ArrayList<>();
        List<Integer> years = SurveyPeriods.years(plan);
        SurveyQuestionSource.Scope source = questions.open(years, initiativeQuestions(types));
        for (int year : years) {
            Map<String, Object> periodDimensions = SurveyPeriods.dimensions(plan, year);
            for (String type : types) {
                if (source.excludeIfPaused(exclusions, year, INITIATIVE_TYPE_DIMENSION, type, SurveyQuestionCodes.forInitiativeType(type))) {
                    continue;
                }
                SurveyQuestionSource.Answers fetch = source.answers(year, SurveyQuestionCodes.forInitiativeType(type), plan.definition().code());

                if (byCountry) {
                    // Per-country rows always include every requested country, but one with no
                    // usable answer (absent from the survey response, or InitiativeStatus.AWAITING_DATA)
                    // reports as null rather than a computed percentage — only an explicit Yes/No
                    // answer does; a country that explicitly answered No is a real 0%.
                    countries.narrow(fetch.statuses()).forEach((country, status) -> {
                        Map<String, Object> dimensions = new LinkedHashMap<>(periodDimensions);
                        dimensions.put(COUNTRY_DIMENSION, country);
                        if (byType) {
                            dimensions.put(INITIATIVE_TYPE_DIMENSION, type);
                        }
                        Object value = status == null || InitiativeStatus.AWAITING_DATA.equals(status)
                            ? null
                            : RatioPercentage.of(InitiativeStatus.YES.equals(status) ? 1 : 0, 1);
                        data.add(new IndicatorDataPoint(dimensions, value));
                    });
                } else {
                    // A selected country with no answer is left out of both the numerator and the
                    // denominator rather than counted as a non-adopter.
                    List<String> selected = countries.selected(fetch.statuses());
                    long adopted = selected.stream().filter(InitiativeStatus.YES::equals).count();
                    long total = countries.isEmpty() ? fetch.respondents() : selected.size();
                    Object value = RatioPercentage.of(adopted, total);

                    Map<String, Object> dimensions = new LinkedHashMap<>(periodDimensions);
                    if (byType) {
                        dimensions.put(INITIATIVE_TYPE_DIMENSION, type);
                    }
                    data.add(new IndicatorDataPoint(dimensions, value));
                }
            }
        }
        List<String> dimensionKeys = new ArrayList<>();
        if (byType) {
            dimensionKeys.add(INITIATIVE_TYPE_DIMENSION);
        }
        if (byCountry) {
            dimensionKeys.add(COUNTRY_DIMENSION);
        }
        return IndicatorResults.of(plan, plan.resultDimensions(dimensionKeys), data, exclusions);
    }

    /**
     * Share of researchers (survey Question1, FTE) in countries answering Yes to a {@code *_POLICY}
     * question. The denominator is every country with a numeric researcher count that year, so a
     * country with no policy answer still counts towards it. An optional country filter narrows both
     * sides. Grouping by country returns 100, 0, or {@code null} when the country's researcher count
     * or Yes/No answer is missing. Grouping by initiativeType fans out one point per policy area.
     * A paused question emits no point and is listed in the exclusions instead: a paused Question1
     * drops the whole year, a paused policy question drops that area for the year.
     */
    IndicatorResult researcherPolicyCoverage(IndicatorExecutionPlan plan) {
        CountrySelection countries = CountrySelection.from(plan);
        List<String> types = plan.filterValues(INITIATIVE_TYPE_DIMENSION);
        boolean byType = plan.groupByCodes().contains(INITIATIVE_TYPE_DIMENSION);
        boolean byCountry = plan.groupByCodes().contains(COUNTRY_DIMENSION);

        List<IndicatorDataPoint> data = new ArrayList<>();
        List<IndicatorExclusion> exclusions = new ArrayList<>();
        List<Integer> years = SurveyPeriods.years(plan);
        SurveyQuestionSource.Scope source = questions.open(years, Stream.concat(Stream.of(SurveyQuestionCodes.RESEARCHERS), initiativeQuestions(types).stream()).toList());
        for (int year : years) {
            Map<String, Object> periodDimensions = SurveyPeriods.dimensions(plan, year);
            if (source.isPaused(year, SurveyQuestionCodes.RESEARCHERS)) {
                exclusions.add(IndicatorExclusion.omitted(year, ExclusionReason.QUESTION_PAUSED));
                continue;
            }
            Map<String, Long> researchers = source.answers(year, SurveyQuestionCodes.RESEARCHERS, plan.definition().code()).counts();
            for (String type : types) {
                if (source.excludeIfPaused(exclusions, year, INITIATIVE_TYPE_DIMENSION, type, SurveyQuestionCodes.forInitiativeType(type))) {
                    continue;
                }
                Map<String, String> statuses = source.answers(year, SurveyQuestionCodes.forInitiativeType(type), plan.definition().code()).statuses();

                Map<String, Object> typeDimensions = new LinkedHashMap<>(periodDimensions);
                if (byType) {
                    typeDimensions.put(INITIATIVE_TYPE_DIMENSION, type);
                }
                if (byCountry) {
                    countries.narrow(statuses).forEach((country, status) -> {
                        Map<String, Object> dimensions = new LinkedHashMap<>(typeDimensions);
                        dimensions.put(COUNTRY_DIMENSION, country);
                        boolean answered = InitiativeStatus.YES.equals(status) || InitiativeStatus.NO.equals(status);
                        Object value = answered && researchers.containsKey(country)
                            ? RatioPercentage.of(InitiativeStatus.YES.equals(status) ? 1 : 0, 1)
                            : null;
                        data.add(new IndicatorDataPoint(dimensions, value));
                    });
                } else {
                    data.add(new IndicatorDataPoint(
                        typeDimensions, researcherShare(countries.narrow(researchers), statuses)));
                }
            }
        }
        List<String> dimensionKeys = new ArrayList<>();
        if (byType) {
            dimensionKeys.add(INITIATIVE_TYPE_DIMENSION);
        }
        if (byCountry) {
            dimensionKeys.add(COUNTRY_DIMENSION);
        }
        return IndicatorResults.of(plan, plan.resultDimensions(dimensionKeys), data, exclusions);
    }

    /** {@code null} when no policy answers exist, so a question without data doesn't read as 0% coverage. */
    private static Object researcherShare(Map<String, Long> researchers, Map<String, String> statuses) {
        if (statuses.isEmpty()) {
            return null;
        }
        long adopted = 0;
        long total = 0;
        for (Map.Entry<String, Long> entry : researchers.entrySet()) {
            if (entry.getValue() == null) {
                continue;
            }
            total += entry.getValue();
            if (InitiativeStatus.YES.equals(statuses.get(entry.getKey()))) {
                adopted += entry.getValue();
            }
        }
        return RatioPercentage.of(adopted, total);
    }

    /**
     * 4-state ("Mandatory policy"/"Policy but not mandatory"/"No policy"/"Awaiting data") counterpart
     * to {@link #countryInitiativeStatus}, for the "<AREA>_POLICY" initiativeType members — combines two
     * survey answers per country: the base Yes/No policy question, and (only asked when the base
     * answer was Yes) a nested Yes/No "is this policy mandatory?" question at questionCode + ".1"
     * (see {@link SurveyQuestionCodes#mandatory}). A country that answered No to the base question is
     * "No policy" outright — the mandatory sub-question is skip-logic'd for them in the survey
     * itself, so a missing answer there does not mean "Awaiting data".
     *
     * <p>Country grouping is always present, inherent to this indicator's meaning; initiativeType
     * additionally fans out into its own dimension when the plan groups by it (an IN filter + a
     * groupBy on initiativeType — the "National Open Science Policies by Countries and Areas"
     * country×area matrix), otherwise initiativeType is a single value (the original snapshot shape).
     */
    IndicatorResult countryPolicyStatus(IndicatorExecutionPlan plan) {
        CountrySelection countries = CountrySelection.from(plan);
        List<String> types = plan.filterValues(INITIATIVE_TYPE_DIMENSION);
        boolean byType = plan.groupByCodes().contains(INITIATIVE_TYPE_DIMENSION);

        List<IndicatorDataPoint> data = new ArrayList<>();
        List<IndicatorExclusion> exclusions = new ArrayList<>();
        List<Integer> years = SurveyPeriods.years(plan);
        SurveyQuestionSource.Scope source = questions.open(years, initiativeQuestions(types).stream().flatMap(code -> Stream.of(code, SurveyQuestionCodes.mandatory(code))).toList());
        for (int year : years) {
            Map<String, Object> periodDimensions = SurveyPeriods.dimensions(plan, year);
            for (String type : types) {
                String questionCode = SurveyQuestionCodes.forInitiativeType(type);
                if (source.excludeIfPaused(exclusions, year, INITIATIVE_TYPE_DIMENSION, type, questionCode)) {
                    continue;
                }
                String indicatorCode = plan.definition().code();
                Map<String, String> baseByCountry = countries.narrow(
                    source.answers(year, questionCode, indicatorCode).statuses(), InitiativeStatus.AWAITING_DATA);
                Map<String, String> mandatoryByCountry = source.answers(year, SurveyQuestionCodes.mandatory(questionCode), indicatorCode).statuses();

                baseByCountry.forEach((country, baseStatus) -> {
                    String status = switch (baseStatus) {
                        case InitiativeStatus.NO -> PolicyStatus.NO_POLICY;
                        case InitiativeStatus.AWAITING_DATA -> PolicyStatus.AWAITING_DATA;
                        case InitiativeStatus.YES -> switch (mandatoryByCountry.getOrDefault(country, InitiativeStatus.AWAITING_DATA)) {
                            case InitiativeStatus.YES -> PolicyStatus.MANDATORY;
                            case InitiativeStatus.NO -> PolicyStatus.NON_MANDATORY;
                            default -> PolicyStatus.AWAITING_DATA;
                        };
                        default -> throw new IllegalStateException("Unexpected base policy status: " + baseStatus);
                    };
                    Map<String, Object> dimensions = new LinkedHashMap<>(periodDimensions);
                    dimensions.put(COUNTRY_DIMENSION, country);
                    if (byType) {
                        dimensions.put(INITIATIVE_TYPE_DIMENSION, type);
                    }
                    data.add(new IndicatorDataPoint(dimensions, status));
                });
            }
        }
        List<String> dimensionKeys = byType
            ? List.of(COUNTRY_DIMENSION, INITIATIVE_TYPE_DIMENSION) : List.of(COUNTRY_DIMENSION);
        return IndicatorResults.of(plan, plan.resultDimensions(dimensionKeys), data, exclusions);
    }


    /**
     * Cross-topic composite for the "National Monitoring (number of monitored areas per country)" /
     * "National Policies (number of policy areas per country)" rows: for one country, how many of
     * the {@link OpenScienceArea}s' monitoring (or policy) initiative did it answer Yes to. One
     * member per area is counted, so variants such as {@code IMMEDIATE_OA_POLICY} don't double-count
     * their area. {@code kind} selects Monitoring vs Policy — mixing the two into one count wouldn't
     * be a meaningful number. A country not answering a given area's question simply doesn't
     * contribute a Yes for that area (same "no answer" handling as everywhere else in this handler)
     * rather than being excluded from the result outright.
     *
     * <p>When the plan groups by {@code initiativeType} the shape flips to one point per
     * (year, area): {@code value} is the number of countries answering Yes for that area and
     * {@code total} the number of countries that took part in the survey that year (any
     * country present in at least one area's response), the same for every area. Areas whose question is paused are
     * reported in the exclusions and emit no point.
     */
    IndicatorResult areasCount(IndicatorExecutionPlan plan, OpenScienceArea.InitiativeKind kind) {
        CountrySelection countries = CountrySelection.from(plan);
        List<String> types = OpenScienceArea.initiativeTypes(kind);

        List<IndicatorDataPoint> data = new ArrayList<>();
        List<IndicatorExclusion> exclusions = new ArrayList<>();
        List<Integer> years = SurveyPeriods.years(plan);
        SurveyQuestionSource.Scope source = questions.open(years, initiativeQuestions(types));
        if (plan.groupByCodes().contains(INITIATIVE_TYPE_DIMENSION)) {
            for (int year : years) {
                Map<String, Object> periodDimensions = SurveyPeriods.dimensions(plan, year);
                Map<String, Long> yesByType = new LinkedHashMap<>();
                Set<String> participants = new HashSet<>();
                for (String type : types) {
                    String questionCode = SurveyQuestionCodes.forInitiativeType(type);
                    if (source.excludeIfPaused(exclusions, year, INITIATIVE_TYPE_DIMENSION, type, questionCode)) {
                        continue;
                    }
                    Map<String, String> statusByCountry = countries.narrow(
                        source.answers(year, questionCode, plan.definition().code()).statuses());
                    participants.addAll(statusByCountry.keySet());
                    yesByType.put(type, statusByCountry.values().stream().filter(InitiativeStatus.YES::equals).count());
                }
                yesByType.forEach((type, yes) -> {
                    Map<String, Object> dimensions = new LinkedHashMap<>(periodDimensions);
                    dimensions.put(INITIATIVE_TYPE_DIMENSION, type);
                    data.add(new IndicatorDataPoint(dimensions, yes, (long) participants.size()));
                });
            }
            return IndicatorResults.of(plan, plan.resultDimensions(List.of(INITIATIVE_TYPE_DIMENSION)), data, exclusions);
        }
        for (int year : years) {
            List<String> unpausedTypes = source.unpausedMembers(exclusions, year, INITIATIVE_TYPE_DIMENSION, types,
                SurveyQuestionCodes::forInitiativeType, false);
            if (unpausedTypes.isEmpty()) {
                continue;
            }
            Map<String, Long> countByCountry = new LinkedHashMap<>();
            for (String type : unpausedTypes) {
                SurveyQuestionSource.Answers fetch = source.answers(year, SurveyQuestionCodes.forInitiativeType(type), plan.definition().code());
                fetch.statuses().forEach((country, status) -> {
                    if (InitiativeStatus.YES.equals(status)) {
                        countByCountry.merge(country, 1L, Long::sum);
                    } else {
                        countByCountry.putIfAbsent(country, 0L);
                    }
                });
            }
            Map<String, Object> periodDimensions = SurveyPeriods.dimensions(plan, year);
            long total = unpausedTypes.size();
            countries.narrow(countByCountry).forEach((country, count) -> {
                Map<String, Object> dimensions = new LinkedHashMap<>(periodDimensions);
                dimensions.put(COUNTRY_DIMENSION, country);
                data.add(new IndicatorDataPoint(dimensions, count, total));
            });
        }
        return IndicatorResults.of(plan, plan.resultDimensions(List.of(COUNTRY_DIMENSION)), data, exclusions);
    }

    private static List<String> initiativeQuestions(List<String> types) {
        return types.stream().map(SurveyQuestionCodes::forInitiativeType).toList();
    }
}
