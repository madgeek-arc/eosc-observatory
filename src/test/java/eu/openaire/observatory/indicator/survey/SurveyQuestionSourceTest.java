package eu.openaire.observatory.indicator.survey;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import eu.openaire.observatory.indicator.model.InitiativeStatus;
import eu.openaire.observatory.indicator.validation.InvalidFilterShapeException;
import eu.openaire.observatory.statistics.StatsToolProperties;
import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.Logger;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.Property;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** {@link SurveyQuestionSource} against a mocked stats-tool client; requests are captured as parsed JSON. */
class SurveyQuestionSourceTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final String INDICATOR = "oa.test";
    private static final String SURVEY_2021 = "m-jlFggsCN";
    private static final String SURVEY_2022 = "m-eosc-sb-2023";
    private static final String SURVEY_2023 = "m-eosc-sb-2024";

    private final List<JsonNode> requests = new ArrayList<>();
    private final CapturingAppender appender = new CapturingAppender();
    private final Logger logger = (Logger) LogManager.getLogger(SurveyQuestionSource.class);

    @BeforeEach
    void captureLogs() {
        appender.start();
        logger.addAppender(appender);
    }

    @AfterEach
    void releaseLogs() {
        logger.removeAppender(appender);
    }

    @Test
    void manyAnswersOfBundledQuestionsMakeOneUpstreamCall() {
        var source = source(true, 150, PausedSurveyQuestions.none(), request -> bundleRows(
            row(SURVEY_2021, "Question6", "GR", "No"),
            row(SURVEY_2022, "Question6", "GR", "Yes"),
            row(SURVEY_2022, "Question6", "DE", "No"),
            row(SURVEY_2022, "Question6.1", "GR", "Yes"),
            row(SURVEY_2022, "Question10", "GR", "No"),
            row(SURVEY_2023, "Question6", "GR", "Yes"),
            row(SURVEY_2023, "Question6.1", "GR", "No"),
            row(SURVEY_2023, "Question10", "DE", "Yes")));
        var scope = source.open(List.of(2021, 2022, 2023), List.of("Question6", "Question6.1", "Question10"));

        var answers2022 = scope.answers(2022, "Question6", INDICATOR);
        for (int year : List.of(2021, 2022, 2023)) {
            for (String code : List.of("Question6", "Question6.1", "Question10")) {
                scope.answers(year, code, INDICATOR);
            }
        }

        assertThat(requests).singleElement().satisfies(request -> {
            JsonNode query = request.path("series").get(0).path("query");
            assertThat(request.path("series").size()).isEqualTo(1);
            assertThat(query.path("name").asText()).isEqualTo("eosc.sb.answers");
            assertThat(query.path("namedParameters").path("surveyIds")).extracting(JsonNode::asText)
                .containsExactly(SURVEY_2021, SURVEY_2022, SURVEY_2023);
            assertThat(query.path("namedParameters").path("questions")).extracting(JsonNode::asText)
                .containsExactlyElementsOf(SurveyQuestionCodes.ANSWERS_BUNDLE);
        });
        assertThat(answers2022.statuses()).containsExactly(
            java.util.Map.entry("GR", InitiativeStatus.YES), java.util.Map.entry("DE", InitiativeStatus.NO));
        assertThat(answers2022.respondents()).isEqualTo(2);
        assertThat(scope.answers(2023, "Question10", INDICATOR).statuses()).containsOnlyKeys("DE");
    }

    @Test
    void externalDatasetQuestionsKeepTheirOwnPerYearCall() {
        var source = source(true, 150, PausedSurveyQuestions.none(), request -> {
            if (queryName(request).equals("eosc.sb.answers")) {
                return bundleRows(row(SURVEY_2022, "Question6", "GR", "Yes"));
            }
            return Optional.of(List.of(List.of("GR", "1500")));
        });
        var scope = source.open(List.of(2022, 2023), List.of("Question1", "Question73", "Question6"));

        assertThat(scope.answers(2022, "Question1", INDICATOR).counts()).containsEntry("GR", 1500L);
        assertThat(scope.answers(2023, "Question73", INDICATOR).counts()).containsEntry("GR", 1500L);
        assertThat(scope.answers(2022, "Question6", INDICATOR).statuses()).containsEntry("GR", InitiativeStatus.YES);

        assertThat(requests).extracting(SurveyQuestionSourceTest::queryName)
            .containsExactly("eosc.sb.Question1", "eosc.sb.Question73", "eosc.sb.answers");
        assertThat(requests.get(0).path("series").get(0).path("query").path("namedParameters").path("year").asInt()).isEqualTo(2023);
        assertThat(requests.get(1).path("series").get(0).path("query").path("namedParameters").path("year").asInt()).isEqualTo(2024);
    }

    @Test
    void aPausedQuestionReadsAsNoAnswersWithoutACall() {
        var source = source(true, 150, new PausedSurveyQuestions(year -> Set.of("Question6")),
            request -> bundleRows(row(SURVEY_2022, "Question6", "GR", "Yes")));
        var scope = source.open(List.of(2022), List.of("Question6", "Question6.1"));

        assertThat(scope.answers(2022, "Question6", INDICATOR)).isEqualTo(SurveyQuestionSource.Answers.NONE);
        assertThat(scope.answers(2022, "Question6.1", INDICATOR)).isEqualTo(SurveyQuestionSource.Answers.NONE);
        assertThat(requests).isEmpty();
    }

    @Test
    void aSurveyWithoutRowsReadsAsNoAnswersAndIsLogged() {
        var source = source(true, 150, PausedSurveyQuestions.none(),
            request -> bundleRows(row(SURVEY_2022, "Question6", "GR", "Yes")));
        var scope = source.open(List.of(2022, 2023), List.of("Question6"));

        assertThat(scope.answers(2023, "Question6", INDICATOR)).isEqualTo(SurveyQuestionSource.Answers.NONE);
        assertThat(scope.answers(2023, "Question6", INDICATOR)).isEqualTo(SurveyQuestionSource.Answers.NONE);

        assertThat(appender.warnings)
            .filteredOn(message -> message.contains("no data for reference year 2023, question Question6"))
            .hasSize(1);
    }

    @Test
    void aBundledQuestionMissingForASurveyWithRowsReadsAsNoAnswersAndIsLoggedOnce() {
        var source = source(true, 150, PausedSurveyQuestions.none(),
            request -> bundleRows(row(SURVEY_2022, "Question6", "GR", "Yes")));
        var scope = source.open(List.of(2022), List.of("Question6", "Question10"));

        assertThat(scope.answers(2022, "Question10", INDICATOR)).isEqualTo(SurveyQuestionSource.Answers.NONE);
        assertThat(source.open(List.of(2022), List.of("Question10")).answers(2022, "Question10", INDICATOR))
            .isEqualTo(SurveyQuestionSource.Answers.NONE);

        assertThat(appender.warnings)
            .filteredOn(message -> message.contains("survey " + SURVEY_2022) && message.contains("question Question10"))
            .hasSize(1);
    }

    @Test
    void anUnavailableBundleFallsBackToPerYearCallsAndIsLoggedOnce() {
        var source = source(true, 150, PausedSurveyQuestions.none(), request -> queryName(request).equals("eosc.sb.answers")
            ? Optional.empty()
            : Optional.of(List.of(List.of("GR", "Yes"))));

        var scope = source.open(List.of(2022), List.of("Question6", "Question10"));
        assertThat(scope.answers(2022, "Question6", INDICATOR).statuses()).containsEntry("GR", InitiativeStatus.YES);
        assertThat(scope.answers(2022, "Question10", INDICATOR).statuses()).containsEntry("GR", InitiativeStatus.YES);
        source.open(List.of(2022), List.of("Question6")).answers(2022, "Question6", INDICATOR);

        assertThat(requests).extracting(SurveyQuestionSourceTest::queryName).containsExactly(
            "eosc.sb.answers", "eosc.sb.Question6", "eosc.sb.Question10", "eosc.sb.answers", "eosc.sb.Question6");
        assertThat(appender.warnings).filteredOn(message -> message.contains("no eosc.sb.answers query")).hasSize(1);
    }

    @Test
    void withTheBundleDisabledEveryQuestionHasItsOwnCall() {
        var source = source(false, 150, PausedSurveyQuestions.none(), request -> Optional.of(List.of(List.of("GR", "No"))));
        var scope = source.open(List.of(2022, 2023), List.of("Question6"));

        scope.answers(2022, "Question6", INDICATOR);
        scope.answers(2023, "Question6", INDICATOR);

        assertThat(requests).extracting(SurveyQuestionSourceTest::queryName)
            .containsExactly("eosc.sb.Question6", "eosc.sb.Question6");
    }

    @Test
    void theBundleCountsAsOneCallInTheBudget() {
        List<String> codes = new ArrayList<>(List.of(SurveyQuestionCodes.RESEARCHERS));
        codes.addAll(SurveyQuestionCodes.ANSWERS_BUNDLE.subList(0, 12));
        List<Integer> years = List.of(2021, 2022, 2023, 2024);

        // 1 bundle call + 4 years x Question1
        source(true, 5, PausedSurveyQuestions.none(), request -> Optional.empty()).open(years, codes);
        assertThatThrownBy(() -> source(true, 4, PausedSurveyQuestions.none(), request -> Optional.empty()).open(years, codes))
            .isInstanceOf(InvalidFilterShapeException.class).hasMessageContaining("needs 5 survey stats-tool calls");
        assertThatThrownBy(() -> source(false, 5, PausedSurveyQuestions.none(), request -> Optional.empty()).open(years, codes))
            .isInstanceOf(InvalidFilterShapeException.class).hasMessageContaining("needs 52 survey stats-tool calls");
        source(true, 0, PausedSurveyQuestions.none(), request -> Optional.empty()).open(List.of(2015, 2020), codes);
        assertThat(requests).isEmpty();
    }

    @Test
    void theFallbackIsHeldToThePerYearBudget() {
        var source = source(true, 5, PausedSurveyQuestions.none(), request -> Optional.empty());
        var scope = source.open(List.of(2021, 2022, 2023, 2024), SurveyQuestionCodes.ANSWERS_BUNDLE.subList(0, 12));

        assertThatThrownBy(() -> scope.answers(2022, SurveyQuestionCodes.ANSWERS_BUNDLE.get(0), INDICATOR))
            .isInstanceOf(InvalidFilterShapeException.class).hasMessageContaining("needs 48 survey stats-tool calls");
        assertThat(requests).extracting(SurveyQuestionSourceTest::queryName).containsExactly("eosc.sb.answers");
    }

    @Test
    void unansweredRowsCountAsRespondentsWithoutAnAnswer() {
        var source = source(true, 150, PausedSurveyQuestions.none(), request -> bundleRows(
            row(SURVEY_2022, "Question6", "GR", "Yes"),
            row(SURVEY_2022, "Question6", "DE", null),
            row(SURVEY_2022, "Question6", "FR", "")));

        var answers = source.open(List.of(2022), List.of("Question6")).answers(2022, "Question6", INDICATOR);

        assertThat(answers.respondents()).isEqualTo(3);
        assertThat(answers.statuses()).containsEntry("GR", InitiativeStatus.YES)
            .containsEntry("DE", InitiativeStatus.AWAITING_DATA).containsEntry("FR", InitiativeStatus.AWAITING_DATA);
    }

    private SurveyQuestionSource source(boolean bundleEnabled, int maxUpstreamCalls, PausedSurveyQuestions paused,
                                        Function<JsonNode, Optional<List<List<String>>>> responder) {
        SurveyStatsToolClient client = mock(SurveyStatsToolClient.class);
        when(client.fetchRowsIfAvailable(anyString())).thenAnswer(invocation -> {
            JsonNode request = MAPPER.readTree(invocation.<String>getArgument(0));
            requests.add(request);
            return responder.apply(request);
        });
        var queryBuilder = new SurveyStatsToolQueryBuilder(MAPPER, new StatsToolProperties().setSurveyProfile("eosc-obs"));
        return new SurveyQuestionSource(queryBuilder, client, paused, 2021, maxUpstreamCalls, bundleEnabled);
    }

    private static String queryName(JsonNode request) {
        return request.path("series").get(0).path("query").path("name").asText();
    }

    private static List<String> row(String surveyId, String code, String country, String value) {
        return Arrays.asList(surveyId, code, country, value);
    }

    @SafeVarargs
    private static Optional<List<List<String>>> bundleRows(List<String>... rows) {
        return Optional.of(List.of(rows));
    }

    private static final class CapturingAppender extends AbstractAppender {
        private final List<String> warnings = new ArrayList<>();

        private CapturingAppender() {
            super("capture-source", null, null, true, Property.EMPTY_ARRAY);
        }

        @Override
        public void append(LogEvent event) {
            if (event.getLevel() == Level.WARN) {
                warnings.add(event.getMessage().getFormattedMessage());
            }
        }
    }
}
