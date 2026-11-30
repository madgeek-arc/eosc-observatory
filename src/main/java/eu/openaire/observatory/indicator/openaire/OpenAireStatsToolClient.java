package eu.openaire.observatory.indicator.openaire;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.core.codec.CodecException;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.client.WebClientRequestException;
import org.springframework.web.reactive.function.client.WebClientResponseException;

import java.net.URI;
import java.net.URISyntaxException;
import java.net.URLEncoder;
import java.time.Duration;
import java.util.concurrent.TimeoutException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/**
 * Thin synchronous wrapper around OpenAIRE's stats-tool "raw?json=" endpoint. The URI is built as an
 * absolute java.net.URI rather than passed to WebClient as a String, which would re-encode the
 * already-encoded json parameter.
 *
 * <p>Concurrent calls with the same request body share one upstream request: a caller that finds the
 * body already in flight waits for that request's outcome, value or exception, instead of sending its
 * own. Each upstream request is logged and timed with its duration.
 */
@Component
public class OpenAireStatsToolClient {

    private static final Logger logger = LoggerFactory.getLogger(OpenAireStatsToolClient.class);

    /**
     * The largest response body read into memory. A count by status, classification and country over
     * ten years is above WebClient's 256 KB default.
     */
    static final int MAX_RESPONSE_BYTES = 16 * 1024 * 1024;

    private final String endpoint;
    private final WebClient webClient;
    private final Duration responseTimeout;
    private final Timer upstreamTimer; // null without a meter registry
    private final ConcurrentMap<String, CompletableFuture<List<List<List<String>>>>> inFlight = new ConcurrentHashMap<>();

    @Autowired
    public OpenAireStatsToolClient(WebClient.Builder webClientBuilder,
                                    @Value("${openaire.stats-tool.endpoint}") String endpoint,
                                    @Value("${openaire.stats-tool.response-timeout:120s}") Duration responseTimeout,
                                    ObjectProvider<MeterRegistry> meterRegistry) {
        this.endpoint = endpoint;
        this.webClient = webClientBuilder.baseUrl(endpoint)
            .codecs(codecs -> codecs.defaultCodecs().maxInMemorySize(MAX_RESPONSE_BYTES))
            .build();
        this.responseTimeout = responseTimeout;
        MeterRegistry registry = meterRegistry.getIfAvailable();
        this.upstreamTimer = registry == null ? null : Timer.builder("indicator.upstream.request")
            .description("Duration of one OpenAIRE stats-tool request")
            .tag("source", "openaire")
            .register(registry);
    }

    public OpenAireStatsToolClient(WebClient.Builder webClientBuilder, String endpoint, Duration responseTimeout) {
        this.endpoint = endpoint;
        this.webClient = webClientBuilder.baseUrl(endpoint)
            .codecs(codecs -> codecs.defaultCodecs().maxInMemorySize(MAX_RESPONSE_BYTES))
            .build();
        this.responseTimeout = responseTimeout;
        this.upstreamTimer = null;
    }

    public OpenAireStatsToolClient(WebClient.Builder webClientBuilder, String endpoint) {
        this(webClientBuilder, endpoint, Duration.ofSeconds(120));
    }

    public List<List<List<String>>> fetchRaw(String json) {
        CompletableFuture<List<List<List<String>>>> own = new CompletableFuture<>();
        CompletableFuture<List<List<List<String>>>> shared = inFlight.putIfAbsent(json, own);
        if (shared != null) {
            logger.debug("OpenAIRE stats-tool request {} already in flight; waiting for it", requestId(json));
            return join(shared);
        }
        try {
            List<List<List<String>>> data = timedFetch(json);
            own.complete(data);
            return data;
        } catch (RuntimeException e) {
            own.completeExceptionally(e);
            throw e;
        } finally {
            inFlight.remove(json, own);
        }
    }

    private List<List<List<String>>> timedFetch(String json) {
        long start = System.nanoTime();
        String outcome = "error";
        try {
            List<List<List<String>>> data = fetch(json);
            outcome = "ok";
            return data;
        } finally {
            long nanos = System.nanoTime() - start;
            if (upstreamTimer != null) {
                upstreamTimer.record(Duration.ofNanos(nanos));
            }
            logger.info("OpenAIRE stats-tool request {} took {} ms ({})", requestId(json), nanos / 1_000_000, outcome);
        }
    }

    /** A waiting caller sees the in-flight request's own exception, not a wrapper around it. */
    private static List<List<List<String>>> join(CompletableFuture<List<List<List<String>>>> future) {
        try {
            return future.join();
        } catch (CompletionException e) {
            if (e.getCause() instanceof RuntimeException cause) {
                throw cause;
            }
            throw e;
        }
    }

    /** A short, stable id of a request body, so log lines of the same query can be matched. */
    private static String requestId(String json) {
        return Integer.toHexString(json.hashCode());
    }

    private List<List<List<String>>> fetch(String json) {
        URI uri = rawUri(json);
        logger.trace("OpenAIRE stats-tool request: {}", uri);
        OpenAireRawResponse response = webClient.get()
            .uri(uri)
            .retrieve()
            .onStatus(HttpStatusCode::isError, clientResponse -> clientResponse.bodyToMono(String.class)
                .defaultIfEmpty("")
                .map(body -> new OpenAireQueryException(
                    "OpenAIRE stats-tool returned an error status [%s]: %s"
                        .formatted(clientResponse.statusCode(), body))))
            .bodyToMono(OpenAireRawResponse.class)
            .timeout(responseTimeout)
            .onErrorMap(TimeoutException.class, e -> new OpenAireQueryException(
                "OpenAIRE stats-tool did not answer within " + responseTimeout, HttpStatus.GATEWAY_TIMEOUT, e))
            .onErrorMap(WebClientRequestException.class, e -> new OpenAireQueryException(
                "OpenAIRE stats-tool is unreachable: " + e.getMessage(), e))
            .onErrorMap(WebClientResponseException.class, e -> new OpenAireQueryException(
                "OpenAIRE stats-tool response could not be read: " + e.getMessage(), e))
            .onErrorMap(CodecException.class, e -> new OpenAireQueryException(
                "OpenAIRE stats-tool response is not the expected JSON: " + e.getMessage(), e))
            .block();
        if (response == null) {
            throw new OpenAireQueryException("OpenAIRE stats-tool returned no response body");
        }
        if (response.data() == null) {
            throw new OpenAireQueryException("OpenAIRE stats-tool response has no data");
        }
        return response.data();
    }

    private URI rawUri(String json) {
        try {
            return new URI(endpoint + "raw?json=" + URLEncoder.encode(json, StandardCharsets.UTF_8));
        } catch (URISyntaxException e) {
            throw new OpenAireQueryException("Failed to build OpenAIRE stats-tool request URI", HttpStatus.INTERNAL_SERVER_ERROR, e);
        }
    }
}
