package eu.openaire.observatory.indicator.result;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class IndicatorResultSerializationTest {

    private final ObjectMapper mapper = new ObjectMapper().findAndRegisterModules();

    @Test
    void memberFieldsAndTheCoveredScopeAreOmittedUnlessSet() {
        var plain = new IndicatorResult(null, List.of(), List.of(new IndicatorDataPoint(Map.of("period", "2021"), 3)),
            new QueryExecutionMetadata(Instant.EPOCH, false));
        var covered = plain.withCoveredScope(new CoveredScope("41 countries", 41));

        JsonNode plainJson = mapper.valueToTree(plain);
        JsonNode coveredJson = mapper.valueToTree(covered);

        assertThat(plainJson.has("allCountries")).isFalse();
        assertThat(plainJson.get("execution").has("coveredScope")).isFalse();
        assertThat(plainJson.get("data").get(0).has("memberCount")).isFalse();
        assertThat(plainJson.get("data").get(0).has("extremeMember")).isFalse();
        assertThat(coveredJson.get("execution").get("coveredScope").get("description").asText()).isEqualTo("41 countries");
        assertThat(coveredJson.get("execution").get("coveredScope").get("memberCount").asInt()).isEqualTo(41);
        assertThat(covered.withSummary(List.of()).execution().coveredScope()).isEqualTo(new CoveredScope("41 countries", 41));
    }

    @Test
    void totalIsOmittedWhenNullAndPresentWhenSet() {
        var result = new IndicatorResult(null, List.of("country"), List.of(
            new IndicatorDataPoint(Map.of("country", "GR"), 3),
            new IndicatorDataPoint(Map.of("country", "DE"), 2, 10L)),
            new QueryExecutionMetadata(Instant.EPOCH, false));

        JsonNode data = mapper.valueToTree(result).get("data");

        assertThat(data.get(0).has("total")).isFalse();
        assertThat(data.get(1).get("total").asLong()).isEqualTo(10);
    }

    @Test
    void periodsArePresentOnSummaryPointsOnly() {
        var result = new IndicatorResult(null, List.of("period"),
            List.of(new IndicatorDataPoint(Map.of("period", "2021"), 3)),
            new QueryExecutionMetadata(Instant.EPOCH, false),
            List.of(new IndicatorDataPoint(Map.of("aggregation", "AVG"), 3.0, null, List.of("2021"))));

        JsonNode json = mapper.valueToTree(result);

        assertThat(json.get("data").get(0).has("periods")).isFalse();
        assertThat(json.get("summary").get(0).get("periods").get(0).asText()).isEqualTo("2021");
    }

    @Test
    void aWholeValueExclusionOmitsDimensionAndMember() {
        var result = new IndicatorResult(null, List.of(), List.of(), null, List.of(), List.of(
            IndicatorExclusion.omitted(2025, ExclusionReason.QUESTION_PAUSED),
            IndicatorExclusion.omitted(2025, ExclusionReason.QUESTION_PAUSED, "investmentArea", "SERVICES")));

        JsonNode exclusions = mapper.valueToTree(result).get("exclusions");

        assertThat(exclusions.get(0).get("period").isTextual()).isTrue();
        assertThat(exclusions.get(0).has("dimension")).isFalse();
        assertThat(exclusions.get(0).has("member")).isFalse();
        assertThat(exclusions.get(1).get("member").asText()).isEqualTo("SERVICES");
        assertThat(exclusions.get(1).get("reason").asText()).isEqualTo("QUESTION_PAUSED");
        assertThat(exclusions.get(1).get("effect").asText()).isEqualTo("OMITTED");
    }
}
