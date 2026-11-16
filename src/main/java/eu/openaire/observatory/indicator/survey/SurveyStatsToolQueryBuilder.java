package eu.openaire.observatory.indicator.survey;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import eu.openaire.observatory.statistics.StatsToolProperties;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Pure, network-free builder for the survey stats-tool's "raw?json=" DSL — a named-query style
 * ({@code series[].query.name}/{@code profile}), confirmed against a live deployment and
 * cross-referenced against observatory-ui's DataService (e.g. getQuestion6()/getQuestion7()).
 * Entirely different shape from OpenAireQueryBuilder's filter-tree DSL — this tool has no ad-hoc
 * filters/select, only a fixed, pre-registered query name per survey year and question code.
 */
@Component
public class SurveyStatsToolQueryBuilder {

    private final ObjectMapper objectMapper;
    private final String profile;

    public SurveyStatsToolQueryBuilder(ObjectMapper objectMapper, StatsToolProperties statsToolProperties) {
        this.objectMapper = objectMapper;
        this.profile = statsToolProperties.getSurveyProfile();
    }

    /** Named query returning {@code [surveyId, questionCode, countryCode, value]} rows for many surveys and questions. */
    static final String ANSWERS_QUERY_NAME = "eosc.sb.answers";

    /** One series requesting a single survey question's per-country (or .sum aggregate) values for a stats-tool year. */
    public String surveyQuestionSeriesRequest(int statsYear, String questionCode) {
        ObjectNode query = objectMapper.createObjectNode();
        query.put("name", "eosc.sb." + questionCode);
        query.putObject("namedParameters").put("year", statsYear);
        return singleSeriesRequest(query);
    }

    /**
     * One series requesting the answers of every given survey to every given question, as
     * {@code [surveyId, questionCode, countryCode, value]} rows.
     */
    public String surveyAnswersRequest(List<String> surveyIds, List<String> questionCodes) {
        ObjectNode query = objectMapper.createObjectNode();
        query.put("name", ANSWERS_QUERY_NAME);
        ObjectNode parameters = query.putObject("namedParameters");
        ArrayNode surveyIdArray = parameters.putArray("surveyIds");
        surveyIds.forEach(surveyIdArray::add);
        ArrayNode questionArray = parameters.putArray("questions");
        questionCodes.forEach(questionArray::add);
        return singleSeriesRequest(query);
    }

    /** Always exactly one series: the stats-tool merges several named-query series by row position, multiplying rows. */
    private String singleSeriesRequest(ObjectNode query) {
        query.put("profile", profile);

        ObjectNode series = objectMapper.createObjectNode();
        series.set("query", query);

        ObjectNode root = objectMapper.createObjectNode();
        root.putArray("series").add(series);
        root.put("verbose", true);
        return root.toString();
    }
}
