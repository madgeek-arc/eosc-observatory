package eu.openaire.observatory.indicator.survey;

import eu.openaire.observatory.indicator.model.InitiativeStatus;
import eu.openaire.observatory.indicator.result.ExclusionReason;
import eu.openaire.observatory.indicator.result.IndicatorExclusion;
import eu.openaire.observatory.indicator.validation.InvalidFilterShapeException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Function;

/**
 * Reads one survey question's per-country answers for a reference year from the survey
 * stats-tool.
 *
 * <p>With the answers bundle enabled, a {@link Scope} reads every question of
 * {@link SurveyQuestionCodes#ANSWERS_BUNDLE} for all of its surveys in one {@code eosc.sb.answers}
 * call, made on the first read of such a question; other questions, and every question with the
 * bundle disabled, take one {@code eosc.sb.<question>} call per year. When the stats-tool has no
 * {@code eosc.sb.answers} query, the scope falls back to the per-question calls.
 *
 * <p>A year before the first survey, a question paused in that year's survey model, and a
 * question the stats-tool has no data for all read as "no answers" rather than an error. A paused
 * question is logged once (INFO) and a missing one once (WARN) per {@code (year, question)} per
 * process.
 */
final class SurveyQuestionSource {

    private static final Logger logger = LoggerFactory.getLogger(SurveyQuestionSource.class);

    private final SurveyStatsToolQueryBuilder queryBuilder;
    private final SurveyStatsToolClient client;
    private final PausedSurveyQuestions pausedQuestions;

    /** The first survey year; earlier years have no survey data, so they are answered without a call. */
    private final int firstSurveyYear;

    /** The most stats-tool calls a single query may make. */
    private final int maxUpstreamCalls;

    /** Whether bundled questions are read through one {@code eosc.sb.answers} call per scope. */
    private final boolean bundleEnabled;

    /** {@code year|questionCode} pairs already logged as missing. */
    private final Set<String> loggedMissingData = ConcurrentHashMap.newKeySet();

    /** {@code year|questionCode} pairs already logged as paused. */
    private final Set<String> loggedPausedQuestions = ConcurrentHashMap.newKeySet();

    /** {@code surveyId|questionCode} pairs already logged as absent from an answers bundle. */
    private final Set<String> loggedMissingBundleCodes = ConcurrentHashMap.newKeySet();

    /** Whether the fallback from an unavailable answers bundle has been logged. */
    private final AtomicBoolean loggedBundleFallback = new AtomicBoolean();

    SurveyQuestionSource(SurveyStatsToolQueryBuilder queryBuilder, SurveyStatsToolClient client,
                         PausedSurveyQuestions pausedQuestions, int firstSurveyYear, int maxUpstreamCalls,
                         boolean bundleEnabled) {
        this.queryBuilder = queryBuilder;
        this.client = client;
        this.pausedQuestions = pausedQuestions;
        this.firstSurveyYear = firstSurveyYear;
        this.maxUpstreamCalls = maxUpstreamCalls;
        this.bundleEnabled = bundleEnabled;
    }

    /**
     * Opens a read of {@code questionCodes} in each of {@code years}. Rejects it when it would need
     * more stats-tool calls than allowed. A per-question call costs one per survey year and
     * question; with the bundle enabled, the bundled questions cost one call in all. Years before
     * the first survey cost nothing.
     */
    Scope open(List<Integer> years, Collection<String> questionCodes) {
        long surveyYears = years.stream().filter(year -> year >= firstSurveyYear).count();
        long perQuestionCalls = surveyYears * questionCodes.size();
        if (bundleEnabled) {
            long unbundled = questionCodes.stream().filter(code -> !SurveyQuestionCodes.inAnswersBundle(code)).count();
            long bundleCalls = surveyYears > 0 && unbundled < questionCodes.size() ? 1 : 0;
            requireWithinBudget(bundleCalls + surveyYears * unbundled, "%d years x %d questions outside the answers bundle, plus %d bundle call"
                .formatted(surveyYears, unbundled, bundleCalls));
        } else {
            requireWithinBudget(perQuestionCalls, "%d years x %d questions".formatted(surveyYears, questionCodes.size()));
        }
        List<String> surveyIds = years.stream().filter(year -> year >= firstSurveyYear)
            .map(SurveyQuestionSource::surveyIdFor).flatMap(Optional::stream).distinct().toList();
        return new Scope(pausedQuestions.snapshot(years), surveyIds, perQuestionCalls,
            "%d years x %d questions".formatted(surveyYears, questionCodes.size()));
    }

    private void requireWithinBudget(long calls, String breakdown) {
        if (calls > maxUpstreamCalls) {
            throw new InvalidFilterShapeException("scope", ("the query needs %d survey stats-tool calls (%s) but at most %d "
                + "are allowed; narrow the year range or the number of values").formatted(calls, breakdown, maxUpstreamCalls));
        }
    }

    /** The survey whose data describes {@code referenceYear}. */
    private static Optional<String> surveyIdFor(int referenceYear) {
        return SurveyEditions.forReferenceYear(referenceYear).map(SurveyEditions.Edition::surveyId);
    }

    /** {@code [surveyId, questionCode, countryCode, value]} rows by survey id and question code, each reduced to {@code [countryCode, value]}. */
    private static Map<String, Map<String, List<List<String>>>> index(List<List<String>> rows) {
        Map<String, Map<String, List<List<String>>>> bySurvey = new HashMap<>();
        for (List<String> row : rows) {
            if (row.size() < 3) {
                continue;
            }
            String value = row.size() > 3 ? row.get(3) : null;
            bySurvey.computeIfAbsent(row.get(0), surveyId -> new HashMap<>())
                .computeIfAbsent(row.get(1), code -> new ArrayList<>())
                .add(Arrays.asList(row.get(2), value));
        }
        return bySurvey;
    }

    /** A read over a fixed set of years, with the paused questions of those years resolved once. */
    final class Scope {

        private final PausedSurveyQuestions.Snapshot paused;

        /** The survey ids of the scope's survey years, in year order. */
        private final List<String> surveyIds;

        /** The calls this scope needs without the bundle, and their breakdown, for the fallback's budget check. */
        private final long perQuestionCalls;
        private final String perQuestionBreakdown;

        /** Rows by survey id, then question code, each reduced to {@code [countryCode, value]}; {@code null} until fetched. */
        private Map<String, Map<String, List<List<String>>>> bundle;

        /** Whether the answers bundle turned out to be unavailable, so every question is read per year. */
        private boolean bundleUnavailable;

        private Scope(PausedSurveyQuestions.Snapshot paused, List<String> surveyIds,
                      long perQuestionCalls, String perQuestionBreakdown) {
            this.paused = paused;
            this.surveyIds = surveyIds;
            this.perQuestionCalls = perQuestionCalls;
            this.perQuestionBreakdown = perQuestionBreakdown;
        }

        boolean isPaused(int year, String questionCode) {
            return paused.isPaused(year, questionCode);
        }

        /** One question's answers for a year; {@link Answers#NONE} when there is nothing to read. */
        Answers answers(int year, String questionCode, String indicatorCode) {
            if (year < firstSurveyYear) {
                return Answers.NONE;
            }
            if (paused.isPaused(year, questionCode)) {
                if (loggedPausedQuestions.add(year + "|" + questionCode)) {
                    logger.info("Skipping paused survey question {} for {} (indicator {})", questionCode, year, indicatorCode);
                }
                return Answers.NONE;
            }
            String surveyId = surveyIdFor(year).orElse(null);
            if (surveyId == null) {
                logMissingData(year, questionCode, indicatorCode);
                return Answers.NONE;
            }
            if (bundleEnabled && SurveyQuestionCodes.inAnswersBundle(questionCode) && bundleAvailable()) {
                return bundledAnswers(year, surveyId, questionCode, indicatorCode);
            }
            Optional<List<List<String>>> maybeRows = SurveyEditions.forReferenceYear(year)
                .flatMap(edition -> client.fetchRowsIfAvailable(
                    queryBuilder.surveyQuestionSeriesRequest(edition.statsYear(), questionCode)));
            if (maybeRows.isEmpty()) {
                logMissingData(year, questionCode, indicatorCode);
                return Answers.NONE;
            }
            return Answers.of(maybeRows.get());
        }

        /** Fetches the bundle on first use; false when the stats-tool has no answers bundle. */
        private boolean bundleAvailable() {
            if (bundle != null) {
                return true;
            }
            if (bundleUnavailable) {
                return false;
            }
            Optional<List<List<String>>> rows = client.fetchRowsIfAvailable(
                queryBuilder.surveyAnswersRequest(surveyIds, SurveyQuestionCodes.ANSWERS_BUNDLE));
            if (rows.isEmpty()) {
                bundleUnavailable = true;
                if (loggedBundleFallback.compareAndSet(false, true)) {
                    logger.warn("survey-stats-tool has no {} query; reading survey questions one call per year instead",
                        SurveyStatsToolQueryBuilder.ANSWERS_QUERY_NAME);
                }
                requireWithinBudget(perQuestionCalls, perQuestionBreakdown);
                return false;
            }
            bundle = index(rows.get());
            return true;
        }

        private Answers bundledAnswers(int year, String surveyId, String questionCode, String indicatorCode) {
            Map<String, List<List<String>>> byCode = bundle.get(surveyId);
            if (byCode == null) {
                logMissingData(year, questionCode, indicatorCode);
                return Answers.NONE;
            }
            List<List<String>> rows = byCode.get(questionCode);
            if (rows == null) {
                // Unanswered questions still have a row, so no rows means the bundle doesn't serve the question.
                if (loggedMissingBundleCodes.add(surveyId + "|" + questionCode)) {
                    logger.warn("survey-stats-tool {} returned answers for survey {} but none for question {} (indicator {})",
                        SurveyStatsToolQueryBuilder.ANSWERS_QUERY_NAME, surveyId, questionCode, indicatorCode);
                }
                return Answers.NONE;
            }
            return Answers.of(rows);
        }

        private void logMissingData(int year, String questionCode, String indicatorCode) {
            if (loggedMissingData.add(year + "|" + questionCode)) {
                logger.warn("survey-stats-tool has no data for reference year {}, question {} (indicator {})", year, questionCode, indicatorCode);
            }
        }

        /** Whether the member's question is paused that year; if so, records the exclusion. */
        boolean excludeIfPaused(List<IndicatorExclusion> exclusions, int year,
                                String dimension, String member, String questionCode) {
            if (!paused.isPaused(year, questionCode)) {
                return false;
            }
            exclusions.add(IndicatorExclusion.omitted(year, ExclusionReason.QUESTION_PAUSED, dimension, member));
            return true;
        }

        /**
         * The members of {@code dimension} whose question is not paused in {@code year}, for a value
         * that is either split per member or summed across them. Split: each paused member is recorded
         * as omitted. Summed: each paused member is recorded as partial, or, when every member is
         * paused, the whole period is recorded as omitted and the result is empty.
         */
        List<String> unpausedMembers(List<IndicatorExclusion> exclusions, int year, String dimension, List<String> members,
                                     Function<String, String> questionCode, boolean splitByMember) {
            List<String> unpaused = members.stream().filter(m -> !paused.isPaused(year, questionCode.apply(m))).toList();
            if (!splitByMember && unpaused.isEmpty()) {
                exclusions.add(IndicatorExclusion.omitted(year, ExclusionReason.QUESTION_PAUSED));
                return unpaused;
            }
            for (String member : members) {
                if (!unpaused.contains(member)) {
                    exclusions.add(splitByMember
                        ? IndicatorExclusion.omitted(year, ExclusionReason.QUESTION_PAUSED, dimension, member)
                        : IndicatorExclusion.partial(year, ExclusionReason.QUESTION_PAUSED, dimension, member));
                }
            }
            return unpaused;
        }
    }

    /**
     * One question's raw answer per country, in response order ({@code null} for a country listed
     * without a value), and the number of response rows.
     */
    record Answers(Map<String, String> rawByCountry, int respondents) {

        static final Answers NONE = new Answers(Map.of(), 0);

        static Answers of(List<List<String>> rows) {
            Map<String, String> rawByCountry = new LinkedHashMap<>();
            for (List<String> row : rows) {
                if (!row.isEmpty()) {
                    rawByCountry.put(row.get(0), row.size() > 1 ? row.get(1) : null);
                }
            }
            return new Answers(rawByCountry, rows.size());
        }

        /**
         * Every listed country as Yes, No or Awaiting data. A missing answer and an unexpected value
         * (e.g. numeric data where Yes/No is expected) both read as Awaiting data.
         */
        Map<String, String> statuses() {
            Map<String, String> byCountry = new LinkedHashMap<>();
            rawByCountry.forEach((country, raw) -> byCountry.put(country, isNoAnswer(raw) ? InitiativeStatus.AWAITING_DATA : switch (raw) {
                case "Yes" -> InitiativeStatus.YES;
                case "No" -> InitiativeStatus.NO;
                default -> InitiativeStatus.AWAITING_DATA;
            }));
            return byCountry;
        }

        /** The countries with a numeric answer; others are left out. */
        Map<String, Double> numbers() {
            Map<String, Double> byCountry = new LinkedHashMap<>();
            rawByCountry.forEach((country, raw) -> {
                if (!isNoAnswer(raw)) {
                    try {
                        byCountry.put(country, Double.parseDouble(raw));
                    } catch (NumberFormatException e) {
                        // A non-numeric answer reads as no answer.
                    }
                }
            });
            return byCountry;
        }

        /** {@link #numbers()} rounded to whole counts. */
        Map<String, Long> counts() {
            Map<String, Long> byCountry = new LinkedHashMap<>();
            numbers().forEach((country, value) -> byCountry.put(country, Math.round(value)));
            return byCountry;
        }

        /** A real JSON null, the literal string "null", and an empty string were all observed live and all mean "no answer". */
        private static boolean isNoAnswer(String raw) {
            return raw == null || raw.isBlank() || raw.equals("null");
        }
    }
}
