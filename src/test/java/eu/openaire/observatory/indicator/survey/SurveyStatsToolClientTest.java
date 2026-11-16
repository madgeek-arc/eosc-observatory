package eu.openaire.observatory.indicator.survey;

import com.sun.net.httpserver.HttpServer;
import eu.openaire.observatory.statistics.StatsToolProperties;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.reactive.function.client.ClientResponse;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * No live network: the outbound WebClient call is stubbed via an exchangeFunction, same pattern as
 * SurveyStatsToolIndicatorQueryHandlerTest.
 */
class SurveyStatsToolClientTest {

    @Test
    void returnsRowsForAPopulatedSeries() {
        SurveyStatsToolClient client = clientReturning(HttpStatus.OK,
            "{\"datasets\":[{\"series\":{\"result\":[{\"row\":[\"GR\",\"Yes\"]},{\"row\":[\"DE\",\"No\"]}]}}]}");

        Optional<List<List<String>>> rows = client.fetchRowsIfAvailable("{}");

        assertThat(rows).isPresent();
        assertThat(rows.get()).containsExactly(List.of("GR", "Yes"), List.of("DE", "No"));
    }

    @Test
    void returnsPresentEmptyListForAnAnsweredSurveyWithZeroRows() {
        SurveyStatsToolClient client = clientReturning(HttpStatus.OK,
            "{\"datasets\":[{\"series\":{\"result\":[]}}]}");

        assertThat(client.fetchRowsIfAvailable("{}")).contains(List.of());
    }

    @Test
    void returnsEmptyForAnEmptyDatasetsEnvelope() {
        SurveyStatsToolClient client = clientReturning(HttpStatus.OK, "{\"datasets\":[]}");

        assertThat(client.fetchRowsIfAvailable("{}")).isEmpty();
    }

    @Test
    void returnsEmptyForANullSeries() {
        SurveyStatsToolClient client = clientReturning(HttpStatus.OK, "{\"datasets\":[{\"series\":null}]}");

        assertThat(client.fetchRowsIfAvailable("{}")).isEmpty();
    }

    @Test
    void returnsEmptyForANullResult() {
        SurveyStatsToolClient client = clientReturning(HttpStatus.OK, "{\"datasets\":[{\"series\":{\"result\":null}}]}");

        assertThat(client.fetchRowsIfAvailable("{}")).isEmpty();
    }

    @Test
    void returnsEmptyForHttp404() {
        SurveyStatsToolClient client = clientReturning(HttpStatus.NOT_FOUND, "not found");

        assertThat(client.fetchRowsIfAvailable("{}")).isEmpty();
    }

    @Test
    void returnsEmptyForHttp422() {
        // The live survey stats-tool answers an unavailable eosc.sb.<question> with 422, not 404.
        SurveyStatsToolClient client = clientReturning(HttpStatus.UNPROCESSABLE_ENTITY, "");

        assertThat(client.fetchRowsIfAvailable("{}")).isEmpty();
    }

    @Test
    void throwsForHttp500() {
        SurveyStatsToolClient client = clientReturning(HttpStatus.INTERNAL_SERVER_ERROR, "boom");

        assertThatThrownBy(() -> client.fetchRowsIfAvailable("{}"))
            .isInstanceOf(SurveyStatsToolQueryException.class);
    }

    @Test
    void throwsForHttp400() {
        SurveyStatsToolClient client = clientReturning(HttpStatus.BAD_REQUEST, "bad request");

        assertThatThrownBy(() -> client.fetchRowsIfAvailable("{}"))
            .isInstanceOf(SurveyStatsToolQueryException.class);
    }

    @Test
    void upstreamFailuresMapToBadGateway() {
        SurveyStatsToolClient client = clientReturning(HttpStatus.INTERNAL_SERVER_ERROR, "boom");

        assertThatThrownBy(() -> client.fetchRowsIfAvailable("{}"))
            .isInstanceOfSatisfying(SurveyStatsToolQueryException.class,
                e -> assertThat(e.getStatus()).isEqualTo(HttpStatus.BAD_GATEWAY));
    }

    @Test
    void anUnreachableEndpointMapsToBadGateway() {
        WebClient.Builder builder = WebClient.builder().exchangeFunction(request ->
            Mono.error(new org.springframework.web.reactive.function.client.WebClientRequestException(
                new java.net.ConnectException("refused"), org.springframework.http.HttpMethod.GET,
                request.url(), request.headers())));
        SurveyStatsToolClient client = new SurveyStatsToolClient(builder, new StatsToolProperties()
            .setEndpoint("https://survey-stats.test/stats-api/").setSurveyProfile("eosc-obs"));

        assertThatThrownBy(() -> client.fetchRowsIfAvailable("{}"))
            .isInstanceOfSatisfying(SurveyStatsToolQueryException.class, e -> {
                assertThat(e.getStatus()).isEqualTo(HttpStatus.BAD_GATEWAY);
                assertThat(e.getMessage()).contains("unreachable");
            });
    }

    @Test
    void aStatsToolThatDoesNotAnswerInTimeMapsToGatewayTimeout() {
        WebClient.Builder builder = WebClient.builder().exchangeFunction(request -> Mono.never());
        SurveyStatsToolClient client = new SurveyStatsToolClient(builder, new StatsToolProperties()
            .setEndpoint("https://survey-stats.test/stats-api/").setSurveyProfile("eosc-obs")
            .setResponseTimeout(java.time.Duration.ofMillis(50)));

        assertThatThrownBy(() -> client.fetchRowsIfAvailable("{}"))
            .isInstanceOfSatisfying(SurveyStatsToolQueryException.class,
                e -> assertThat(e.getStatus()).isEqualTo(HttpStatus.GATEWAY_TIMEOUT));
    }

    @Test
    void fetchRowsWrapperThrowsWhenThereIsNoData() {
        SurveyStatsToolClient client = clientReturning(HttpStatus.OK, "{\"datasets\":[]}");

        assertThatThrownBy(() -> client.fetchRows("{}"))
            .isInstanceOf(SurveyStatsToolQueryException.class);
    }

    @Test
    void readsAResponseLargerThanTheDefaultInMemoryLimitOverRealHttp() throws Exception {
        StringBuilder body = new StringBuilder("{\"datasets\":[{\"series\":{\"result\":[");
        int rows = 8_000;
        for (int i = 0; i < rows; i++) {
            body.append(i == 0 ? "" : ",").append("{\"row\":[\"m-eosc-sb-2024\",\"Question6.1\",\"C").append(i)
                .append("\",\"Yes\"]}");
        }
        body.append("]}}]}");
        byte[] bytes = body.toString().getBytes(StandardCharsets.UTF_8);
        assertThat(bytes.length).isGreaterThan(256 * 1024);

        HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", exchange -> {
            exchange.getResponseHeaders().add("Content-Type", MediaType.APPLICATION_JSON_VALUE);
            exchange.sendResponseHeaders(200, bytes.length);
            try (var out = exchange.getResponseBody()) {
                out.write(bytes);
            }
        });
        server.start();
        try {
            StatsToolProperties properties = new StatsToolProperties()
                .setEndpoint("http://localhost:" + server.getAddress().getPort() + "/stats-api/")
                .setSurveyProfile("eosc-obs");
            SurveyStatsToolClient client = new SurveyStatsToolClient(WebClient.builder(), properties);

            assertThat(client.fetchRowsIfAvailable("{}")).hasValueSatisfying(result -> assertThat(result).hasSize(rows));
        } finally {
            server.stop(0);
        }
    }

    private static SurveyStatsToolClient clientReturning(HttpStatus status, String body) {
        WebClient.Builder builder = WebClient.builder().exchangeFunction(request -> {
            ClientResponse response = ClientResponse.create(status)
                .header("Content-Type", MediaType.APPLICATION_JSON_VALUE)
                .body(body)
                .build();
            return Mono.just(response);
        });
        StatsToolProperties properties = new StatsToolProperties()
            .setEndpoint("https://survey-stats.test/stats-api/")
            .setSurveyProfile("eosc-obs");
        return new SurveyStatsToolClient(builder, properties);
    }
}
