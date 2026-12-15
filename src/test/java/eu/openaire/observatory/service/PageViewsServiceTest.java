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

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.awaitility.Awaitility;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.util.UriComponentsBuilder;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PageViewsServiceTest {

    private static final YearMonth CURRENT = YearMonth.now();

    private final ExecutorService executor = Executors.newCachedThreadPool();
    private final List<Map<String, String>> requests = new CopyOnWriteArrayList<>();
    private HttpServer server;
    private PageViewsService service;

    private volatile boolean failing;
    /** When set, a request is only answered once as many requests as its parties are waiting. */
    private volatile CyclicBarrier barrier;

    @BeforeEach
    void setUp() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.setExecutor(executor);
        server.createContext("/index.php", this::answer);
        server.start();
        service = new PageViewsService(WebClient.builder(), new ObjectMapper(),
                "http://localhost:" + server.getAddress().getPort(), "token");
    }

    @AfterEach
    void tearDown() {
        server.stop(0);
        executor.shutdownNow();
    }

    @Test
    void countryViewsAreReturnedPerMonthOldestFirst() {
        Map<YearMonth, Integer> views = service.getCountryViews("gr", 3);

        assertThat(views.keySet()).containsExactly(CURRENT.minusMonths(2), CURRENT.minusMonths(1), CURRENT);
        assertThat(views.values()).containsExactly(5, 5, 5);
        assertThat(service.getCountryViews(null, 1)).containsExactly(Map.entry(CURRENT, 12));
        assertThat(service.getCountryViews("XX", 1)).containsExactly(Map.entry(CURRENT, 0));
    }

    @Test
    void pathViewsCountOnlyPagesUnderThePath() {
        assertThat(service.getPathViews("/explore", 2).values()).containsExactly(10, 10);
        assertThat(requests).allSatisfy(request -> assertThat(request)
                .containsEntry("filter_pattern", "/explore").containsEntry("flat", "1"));
    }

    @Test
    void cachedMonthsAreNotRequestedAgain() {
        service.getCountryViews("GR", 3);
        assertThat(requests).hasSize(6);

        service.getCountryViews("GR", 3);
        service.getCountryViews("FR", 3);
        assertThat(requests).hasSize(6);

        service.getCountryViews("GR", 4);
        assertThat(requests).hasSize(8);

        service.getPathViews("/explore", 2);
        service.getPathViews("/explore", 2);
        service.getPathViews("/other", 2);
        assertThat(requests).hasSize(12);
    }

    @Test
    void monthsAreRequestedInParallel() {
        barrier = new CyclicBarrier(PageViewsService.CONCURRENCY);

        assertThat(service.getPathViews("/explore", PageViewsService.CONCURRENCY))
                .hasSize(PageViewsService.CONCURRENCY);
    }

    @Test
    void simultaneousCallsShareTheRequest() {
        // The request is only answered once the test is waiting too.
        barrier = new CyclicBarrier(2);
        CompletableFuture<?> first = CompletableFuture.runAsync(() -> service.getPathViews("/explore", 1), executor);
        CompletableFuture<?> second = CompletableFuture.runAsync(() -> service.getPathViews("/explore", 1), executor);
        await();

        CompletableFuture.allOf(first, second).orTimeout(10, TimeUnit.SECONDS).join();
        assertThat(requests).hasSize(1);
    }

    @Test
    void failuresAreNotCached() {
        failing = true;
        assertThatThrownBy(() -> service.getCountryViews("GR", 2)).isInstanceOf(RuntimeException.class);

        failing = false;
        // A call can still join a failing request that was in progress, so the first one may fail too.
        Awaitility.await().atMost(5, TimeUnit.SECONDS).ignoreExceptions().untilAsserted(() ->
                assertThat(service.getCountryViews("GR", 2).values()).containsExactly(5, 5));
    }

    private void answer(HttpExchange exchange) throws IOException {
        Map<String, String> params = UriComponentsBuilder.fromUri(exchange.getRequestURI()).build()
                .getQueryParams().toSingleValueMap();
        requests.add(params);
        if (barrier != null) await();

        String body;
        if (failing) {
            // The analytics service reports errors with status 200.
            body = "{\"result\":\"error\",\"message\":\"failed\"}";
        } else if (params.containsKey("idSubtable")) {
            body = "7".equals(params.get("idSubtable"))
                    ? "[{\"label\":\"GR\",\"nb_hits\":5},{\"label\":\"FR\",\"nb_hits\":7}]" : "[]";
        } else if (params.containsKey("flat")) {
            body = "[{\"label\":\"/explore/a\",\"nb_hits\":4},{\"label\":\"/explore\",\"nb_hits\":6},"
                    + "{\"label\":\"/news/explore\",\"nb_hits\":9}]";
        } else {
            body = "[{\"label\":\"home\",\"nb_hits\":50},{\"label\":\"country\",\"nb_hits\":12,\"idsubdatatable\":7}]";
        }
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        exchange.sendResponseHeaders(200, bytes.length);
        exchange.getResponseBody().write(bytes);
        exchange.close();
    }

    private void await() {
        try {
            barrier.await(10, TimeUnit.SECONDS);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
