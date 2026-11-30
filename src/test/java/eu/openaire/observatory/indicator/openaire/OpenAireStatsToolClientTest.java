package eu.openaire.observatory.indicator.openaire;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.reactive.function.client.ClientResponse;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.Collections;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class OpenAireStatsToolClientTest {

    private static final String ENDPOINT = "https://openaire.test/stats-tool/";
    private static final String ROW = "[\"1234\",\"2023\",\"Conference object\",\"GR\"]";

    private HttpServer server;

    @AfterEach
    void stopServer() {
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    void aStatsToolThatDoesNotAnswerInTimeMapsToGatewayTimeout() {
        WebClient.Builder builder = WebClient.builder().exchangeFunction(request -> Mono.never());
        OpenAireStatsToolClient client = new OpenAireStatsToolClient(builder, ENDPOINT, Duration.ofMillis(50));

        assertThatThrownBy(() -> client.fetchRaw("{}"))
            .isInstanceOfSatisfying(OpenAireQueryException.class,
                e -> assertThat(e.getStatus()).isEqualTo(HttpStatus.GATEWAY_TIMEOUT));
    }

    @Test
    void aResponseLargerThanTheDefaultBufferIsRead() throws IOException {
        int rows = 7_000;
        String body = "{\"data\":[[" + String.join(",", Collections.nCopies(rows, ROW)) + "]]}";
        assertThat(body.length()).isGreaterThan(256 * 1024);

        assertThat(clientReturning(body).fetchRaw("{}").get(0)).hasSize(rows);
    }

    @Test
    void aResponseOverTheBufferLimitMapsToBadGateway() throws IOException {
        String body = " ".repeat(OpenAireStatsToolClient.MAX_RESPONSE_BYTES) + "{\"data\":[]}";
        OpenAireStatsToolClient client = clientReturning(body);

        assertThatThrownBy(() -> client.fetchRaw("{}"))
            .isInstanceOfSatisfying(OpenAireQueryException.class,
                e -> assertThat(e.getStatus()).isEqualTo(HttpStatus.BAD_GATEWAY));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
        "422 | ''                 | error status [422 UNPROCESSABLE_ENTITY]: ",
        "500 | ''                 | error status [500 INTERNAL_SERVER_ERROR]: ",
        "504 | gateway timed out  | error status [504 GATEWAY_TIMEOUT]: gateway timed out",
        "200 | ''                 | no response body",
        "200 | '{\"error\":\"x\"}' | has no data",
        "200 | '{\"data\":[[['     | not the expected JSON",
        "200 | '{\"data\":{}}'      | not the expected JSON"
    })
    void anUnusableResponseMapsToBadGatewayNamingWhatWasWrong(int status, String body, String message) throws IOException {
        OpenAireStatsToolClient client = clientReturning(status, body);

        assertThatThrownBy(() -> client.fetchRaw("{}"))
            .isInstanceOfSatisfying(OpenAireQueryException.class,
                e -> assertThat(e.getStatus()).isEqualTo(HttpStatus.BAD_GATEWAY))
            .hasMessageContaining(message);
    }

    @Test
    void anUnreachableStatsToolMapsToBadGateway() throws IOException {
        int port;
        try (ServerSocket socket = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            port = socket.getLocalPort();
        }
        OpenAireStatsToolClient client = new OpenAireStatsToolClient(WebClient.builder(), "http://127.0.0.1:" + port + "/");

        assertThatThrownBy(() -> client.fetchRaw("{}"))
            .isInstanceOfSatisfying(OpenAireQueryException.class,
                e -> assertThat(e.getStatus()).isEqualTo(HttpStatus.BAD_GATEWAY))
            .hasMessageContaining("unreachable");
    }

    @Test
    void concurrentCallsWithTheSameBodyShareOneUpstreamRequest() throws Exception {
        AtomicInteger upstreamCalls = new AtomicInteger();
        OpenAireStatsToolClient client = clientCounting(upstreamCalls, Mono.delay(Duration.ofMillis(300))
            .map(tick -> ClientResponse.create(HttpStatus.OK)
                .header("Content-Type", MediaType.APPLICATION_JSON_VALUE)
                .body("{\"data\":[[" + ROW + "]]}")
                .build()));
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<List<List<List<String>>>> first = pool.submit(() -> client.fetchRaw("{\"q\":1}"));
            await(() -> upstreamCalls.get() == 1);
            Future<List<List<List<String>>>> second = pool.submit(() -> client.fetchRaw("{\"q\":1}"));

            assertThat(second.get(5, TimeUnit.SECONDS)).isEqualTo(first.get(5, TimeUnit.SECONDS));
            assertThat(upstreamCalls).hasValue(1);
        } finally {
            pool.shutdownNow();
        }

        client.fetchRaw("{\"q\":1}");
        assertThat(upstreamCalls).as("a finished request is not reused").hasValue(2);
    }

    @Test
    void aCallerWaitingOnAFailedRequestGetsItsException() throws Exception {
        AtomicInteger upstreamCalls = new AtomicInteger();
        OpenAireStatsToolClient client = clientCounting(upstreamCalls, Mono.delay(Duration.ofMillis(300))
            .map(tick -> ClientResponse.create(HttpStatus.INTERNAL_SERVER_ERROR).build()));
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<?> first = pool.submit(() -> client.fetchRaw("{}"));
            await(() -> upstreamCalls.get() == 1);
            Future<?> second = pool.submit(() -> client.fetchRaw("{}"));

            for (Future<?> call : List.of(first, second)) {
                assertThatThrownBy(() -> call.get(5, TimeUnit.SECONDS))
                    .hasCauseInstanceOf(OpenAireQueryException.class);
            }
            assertThat(upstreamCalls).hasValue(1);
        } finally {
            pool.shutdownNow();
        }
    }

    private static OpenAireStatsToolClient clientCounting(AtomicInteger calls, Mono<ClientResponse> response) {
        WebClient.Builder builder = WebClient.builder().exchangeFunction(request -> {
            calls.incrementAndGet();
            return response;
        });
        return new OpenAireStatsToolClient(builder, ENDPOINT, Duration.ofSeconds(5));
    }

    private static void await(java.util.function.BooleanSupplier condition) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (!condition.getAsBoolean()) {
            if (System.nanoTime() > deadline) {
                throw new AssertionError("condition not met in time");
            }
            Thread.sleep(10);
        }
    }

    private OpenAireStatsToolClient clientReturning(String body) throws IOException {
        return clientReturning(200, body);
    }

    /** A client of a local HTTP server: a stubbed ClientResponse would ignore the client's own codecs. */
    private OpenAireStatsToolClient clientReturning(int status, String body) throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", exchange -> {
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", MediaType.APPLICATION_JSON_VALUE);
            exchange.sendResponseHeaders(status, bytes.length == 0 ? -1 : bytes.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(bytes);
            }
        });
        server.start();
        return new OpenAireStatsToolClient(
            WebClient.builder(), "http://127.0.0.1:" + server.getAddress().getPort() + "/");
    }
}
