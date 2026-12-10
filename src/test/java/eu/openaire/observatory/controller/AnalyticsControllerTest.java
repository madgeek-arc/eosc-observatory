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

package eu.openaire.observatory.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import eu.openaire.observatory.controller.advices.ExceptionControllerAdvice;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.reactive.function.client.WebClient;

import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AnalyticsControllerTest {

    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        // No analytics service listens on this address: a request that passes validation would fail with 500.
        AnalyticsController controller = new AnalyticsController(WebClient.builder(), new ObjectMapper(),
                "http://localhost:1", "token");
        mvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new ExceptionControllerAdvice())
                .build();
    }

    @Test
    void monthsOutOfRangeIsBadRequest() throws Exception {
        for (String months : new String[]{"0", "-1", String.valueOf(AnalyticsController.MAX_MONTHS + 1), "100000"}) {
            mvc.perform(get("/analytics/pageviews").param("months", months))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message").value(startsWith("months ")));
            mvc.perform(get("/analytics/pageviews/explore").param("months", months))
                    .andExpect(status().isBadRequest());
        }
    }
}
