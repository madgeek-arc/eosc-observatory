/*
 * Copyright 2021-2026 OpenAIRE AMKE
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package eu.openaire.observatory.service;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.benmanes.caffeine.cache.AsyncCache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.github.benmanes.caffeine.cache.Expiry;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.util.UriBuilder;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.time.Duration;
import java.time.YearMonth;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.stream.IntStream;

/**
 * Monthly page views from the analytics service. Months are requested in parallel and cached one by one;
 * failed requests are not cached.
 */
@Service
public class PageViewsService {

    /** Months of one call that are requested at the same time. */
    static final int CONCURRENCY = 6;

    private static final int MAX_CACHED_MONTHS = 1000;
    private static final Duration CURRENT_MONTH_TTL = Duration.ofMinutes(15);
    private static final Duration PAST_MONTH_TTL = Duration.ofHours(24);
    /** Requests for the same month share one call, so a call that never ends would block all of them. */
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(30);

    private final WebClient webClient;
    private final ObjectMapper objectMapper;
    private final String tokenAuth;

    private final AsyncCache<YearMonth, List<PageEntry>> countryPages = monthlyCache(Function.identity());
    private final AsyncCache<PathMonth, Integer> pathViews = monthlyCache(PathMonth::month);

    public PageViewsService(WebClient.Builder webClientBuilder, ObjectMapper objectMapper,
                            @Value("${analytics.url}") String url,
                            @Value("${analytics.token}") String token) {
        this.webClient = webClientBuilder.baseUrl(url).build();
        this.objectMapper = objectMapper;
        this.tokenAuth = token;
    }

    /**
     * Returns the views of the country pages for each of the last {@code months} months, oldest first,
     * ending with the current one.
     *
     * @param country the country code, or {@code null} for all countries
     */
    public Map<YearMonth, Integer> getCountryViews(String country, int months) {
        return collect(months, month -> countryPages
                .get(month, (key, executor) -> fetchCountryPages(key).toFuture())
                .thenApply(pages -> pages.stream()
                        .filter(page -> country == null || country.equalsIgnoreCase(page.label()))
                        .mapToInt(PageEntry::nbHits)
                        .sum()));
    }

    /**
     * Returns the views of the pages whose path starts with {@code path} for each of the last {@code months}
     * months, oldest first, ending with the current one.
     */
    public Map<YearMonth, Integer> getPathViews(String path, int months) {
        return collect(months, month -> pathViews
                .get(new PathMonth(path, month), (key, executor) -> fetchPathViews(key).toFuture()));
    }

    private static Map<YearMonth, Integer> collect(int months, Function<YearMonth, CompletableFuture<Integer>> views) {
        YearMonth current = YearMonth.now();
        return Flux.fromStream(IntStream.range(0, months).mapToObj(i -> current.minusMonths(months - 1L - i)))
                // The future belongs to the cache and may be shared, so a cancelled call must not cancel it.
                .flatMapSequential(month -> Mono.fromFuture(() -> views.apply(month), true)
                        .map(hits -> Map.entry(month, hits)), CONCURRENCY)
                .<Map<YearMonth, Integer>>collect(LinkedHashMap::new,
                        (result, entry) -> result.put(entry.getKey(), entry.getValue()))
                .block();
    }

    private Mono<List<PageEntry>> fetchCountryPages(YearMonth month) {
        return fetchPages(month, uri -> {
        }).flatMap(pages -> pages.stream()
                .filter(page -> "country".equals(page.label()))
                .findFirst()
                .map(page -> fetchPages(month, uri -> uri.queryParam("idSubtable", page.idSubtable())))
                .orElseGet(() -> Mono.just(List.of())));
    }

    private Mono<Integer> fetchPathViews(PathMonth key) {
        return fetchPages(key.month(), uri -> uri.queryParam("flat", 1).queryParam("filter_pattern", key.path()))
                .map(pages -> pages.stream()
                        .filter(page -> page.label().startsWith(key.path()))
                        .mapToInt(PageEntry::nbHits)
                        .sum());
    }

    private Mono<List<PageEntry>> fetchPages(YearMonth month, Consumer<UriBuilder> extraParams) {
        return webClient.get()
                .uri(uriBuilder -> {
                    uriBuilder.path("/index.php")
                            .queryParam("module", "API")
                            .queryParam("method", "Actions.getPageUrls")
                            .queryParam("idSite", 1)
                            .queryParam("period", "month")
                            .queryParam("date", month)
                            .queryParam("format", "JSON")
                            .queryParam("filter_limit", -1)
                            .queryParam("token_auth", tokenAuth);
                    extraParams.accept(uriBuilder);
                    return uriBuilder.build();
                })
                .retrieve()
                .bodyToMono(String.class)
                .timeout(REQUEST_TIMEOUT)
                .switchIfEmpty(Mono.error(() -> new IllegalStateException("Empty response from the analytics service")))
                .flatMap(json -> Mono.fromCallable(() -> objectMapper.readValue(json, new TypeReference<>() {
                })));
    }

    private static <K, V> AsyncCache<K, V> monthlyCache(Function<K, YearMonth> month) {
        return Caffeine.newBuilder()
                .maximumSize(MAX_CACHED_MONTHS)
                .expireAfter(Expiry.<K, V>creating((key, value) ->
                        month.apply(key).isBefore(YearMonth.now()) ? PAST_MONTH_TTL : CURRENT_MONTH_TTL))
                .buildAsync();
    }

    private record PathMonth(String path, YearMonth month) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record PageEntry(
            String label,
            @JsonProperty("idsubdatatable") int idSubtable,
            @JsonProperty("nb_hits") int nbHits) {
    }
}
