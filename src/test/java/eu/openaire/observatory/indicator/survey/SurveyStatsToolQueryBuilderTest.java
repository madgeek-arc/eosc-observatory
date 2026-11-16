package eu.openaire.observatory.indicator.survey;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import eu.openaire.observatory.statistics.StatsToolProperties;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Pure, network-free: asserts the named-query DSL shape confirmed against a live deployment
 * and observatory-ui's DataService (e.g. getQuestion6()/getQuestion7()) — a different shape
 * from OpenAireQueryBuilder's filter-tree DSL.
 */
class SurveyStatsToolQueryBuilderTest {

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final SurveyStatsToolQueryBuilder builder =
        new SurveyStatsToolQueryBuilder(objectMapper, new StatsToolProperties().setSurveyProfile("eosc-obs"));

    @Test
    void surveyQuestionSeriesRequestBuildsNamedQueryWithProfile() throws Exception {
        String json = builder.surveyQuestionSeriesRequest(2023, "Question6");

        JsonNode root = objectMapper.readTree(json);
        assertThat(root.path("verbose").asBoolean()).isTrue();
        JsonNode query = root.path("series").get(0).path("query");
        assertThat(query.path("name").asText()).isEqualTo("eosc.sb.Question6");
        assertThat(query.path("namedParameters").path("year").asInt()).isEqualTo(2023);
        assertThat(query.path("profile").asText()).isEqualTo("eosc-obs");
    }

    @Test
    void surveyQuestionSeriesRequestInterpolatesYearAndQuestionCode() throws Exception {
        String json = builder.surveyQuestionSeriesRequest(2022, "Question6.3");

        JsonNode query = objectMapper.readTree(json).path("series").get(0).path("query");
        assertThat(query.path("name").asText()).isEqualTo("eosc.sb.Question6.3");
        assertThat(query.path("namedParameters").path("year").asInt()).isEqualTo(2022);
    }

    @Test
    void surveyQuestionSeriesRequestHasExactlyOneSeries() throws Exception {
        String json = builder.surveyQuestionSeriesRequest(2023, "Question56");

        JsonNode root = objectMapper.readTree(json);
        assertThat(root.path("series").size()).isEqualTo(1);
    }

    @Test
    void surveyAnswersRequestIsOneSeriesWithSurveyIdAndQuestionLists() throws Exception {
        String json = builder.surveyAnswersRequest(List.of("m-jlFggsCN", "m-eosc-sb-2023"), List.of("Question6", "Question6.1"));

        JsonNode root = objectMapper.readTree(json);
        assertThat(root.path("verbose").asBoolean()).isTrue();
        assertThat(root.path("series").size()).isEqualTo(1);
        JsonNode query = root.path("series").get(0).path("query");
        assertThat(query.path("name").asText()).isEqualTo("eosc.sb.answers");
        assertThat(query.path("profile").asText()).isEqualTo("eosc-obs");
        JsonNode parameters = query.path("namedParameters");
        assertThat(parameters.size()).isEqualTo(2);
        assertThat(parameters.path("surveyIds").isArray()).isTrue();
        assertThat(parameters.path("surveyIds")).extracting(JsonNode::asText).containsExactly("m-jlFggsCN", "m-eosc-sb-2023");
        assertThat(parameters.path("questions").isArray()).isTrue();
        assertThat(parameters.path("questions")).extracting(JsonNode::asText).containsExactly("Question6", "Question6.1");
    }
}
