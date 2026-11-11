package eu.openaire.observatory.indicator.survey;

import eu.openaire.observatory.indicator.model.InitiativeStatus;
import eu.openaire.observatory.indicator.result.ExclusionReason;
import eu.openaire.observatory.indicator.result.IndicatorExclusion;
import eu.openaire.observatory.indicator.validation.InvalidFilterShapeException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

/**
 * Reads one survey question's per-country answers for a reference year from the survey
 * stats-tool.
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

    /** {@code year|questionCode} pairs already logged as missing. */
    private final Set<String> loggedMissingData = ConcurrentHashMap.newKeySet();

    /** {@code year|questionCode} pairs already logged as paused. */
    private final Set<String> loggedPausedQuestions = ConcurrentHashMap.newKeySet();

    SurveyQuestionSource(SurveyStatsToolQueryBuilder queryBuilder, SurveyStatsToolClient client,
                         PausedSurveyQuestions pausedQuestions, int firstSurveyYear, int maxUpstreamCalls) {
        this.queryBuilder = queryBuilder;
        this.client = client;
        this.pausedQuestions = pausedQuestions;
        this.firstSurveyYear = firstSurveyYear;
        this.maxUpstreamCalls = maxUpstreamCalls;
    }

    /**
     * Opens a read over {@code years}. Rejects it when it would need more stats-tool calls than
     * allowed: one per survey year and item, times {@code callsPerItem}. Years before the first
     * survey cost nothing.
     */
    Scope open(List<Integer> years, int itemsPerYear, int callsPerItem) {
        long surveyYears = years.stream().filter(year -> year >= firstSurveyYear).count();
        long calls = surveyYears * itemsPerYear * callsPerItem;
        if (calls > maxUpstreamCalls) {
            throw new InvalidFilterShapeException("scope", ("the query needs %d survey stats-tool calls (%d years x %d values x %d "
                + "questions) but at most %d are allowed; narrow the year range or the number of values")
                .formatted(calls, surveyYears, itemsPerYear, callsPerItem, maxUpstreamCalls));
        }
        return new Scope(pausedQuestions.snapshot(years));
    }

    /** A read over a fixed set of years, with the paused questions of those years resolved once. */
    final class Scope {

        private final PausedSurveyQuestions.Snapshot paused;

        private Scope(PausedSurveyQuestions.Snapshot paused) {
            this.paused = paused;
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
            Optional<List<List<String>>> maybeRows = SurveyEditions.forReferenceYear(year)
                .flatMap(edition -> client.fetchRowsIfAvailable(
                    queryBuilder.surveyQuestionSeriesRequest(edition.statsYear(), questionCode)));
            if (maybeRows.isEmpty()) {
                if (loggedMissingData.add(year + "|" + questionCode)) {
                    logger.warn("survey-stats-tool has no data for reference year {}, question {} (indicator {})", year, questionCode, indicatorCode);
                }
                return Answers.NONE;
            }
            return Answers.of(maybeRows.get());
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
