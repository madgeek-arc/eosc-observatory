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

import eu.openaire.observatory.controller.advices.ExceptionControllerAdvice;
import eu.openaire.observatory.service.PageViewsService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.YearMonth;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.hamcrest.Matchers.startsWith;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AnalyticsControllerTest {

    private final PageViewsService pageViewsService = mock(PageViewsService.class);
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.standaloneSetup(new AnalyticsController(pageViewsService))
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
        verifyNoInteractions(pageViewsService);
    }

    @Test
    void monthsAreReturnedByNameInOrder() throws Exception {
        Map<YearMonth, Integer> views = new LinkedHashMap<>();
        views.put(YearMonth.of(2025, 12), 3);
        views.put(YearMonth.of(2026, 1), 0);
        when(pageViewsService.getCountryViews("GR", 2)).thenReturn(views);
        when(pageViewsService.getPathViews("/explore", 2)).thenReturn(views);

        mvc.perform(get("/analytics/pageviews").param("country", "GR").param("months", "2"))
                .andExpect(status().isOk())
                .andExpect(content().string(
                        "{\"country\":\"GR\",\"pageviewsPerMonth\":{\"December 2025\":3,\"January 2026\":0}}"));
        mvc.perform(get("/analytics/pageviews/explore").param("months", "2"))
                .andExpect(status().isOk())
                .andExpect(content().string("{\"pageviewsPerMonth\":{\"December 2025\":3,\"January 2026\":0}}"));
    }
}
