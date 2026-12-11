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

import eu.openaire.observatory.service.PageViewsService;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.YearMonth;
import java.time.format.TextStyle;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

@RestController
@RequestMapping(path = "analytics", produces = MediaType.APPLICATION_JSON_VALUE)
public class AnalyticsController {

    /** Upper bound of the requested months; each month costs one or two calls to the analytics service. */
    static final int MAX_MONTHS = 36;

    private final PageViewsService pageViewsService;

    public AnalyticsController(PageViewsService pageViewsService) {
        this.pageViewsService = pageViewsService;
    }

    @GetMapping("/pageviews")
    public ResponseEntity<CountryPageviewsResponse> getCountryPageviews(@RequestParam(required = false) String country,
                                                                        @RequestParam @Min(1) @Max(MAX_MONTHS) int months) {
        return ResponseEntity.ok(new CountryPageviewsResponse(country,
                toMonthlyResultMap(pageViewsService.getCountryViews(country, months))));
    }

    @GetMapping("/pageviews/{*path}")
    public ResponseEntity<PageviewsPerMonthResponse> getPageviewsByPath(@PathVariable("path") String path,
                                                                        @RequestParam @Min(1) @Max(MAX_MONTHS) int months) {
        return ResponseEntity.ok(new PageviewsPerMonthResponse(
                toMonthlyResultMap(pageViewsService.getPathViews(path, months))));
    }

    private static LinkedHashMap<String, Integer> toMonthlyResultMap(Map<YearMonth, Integer> monthHits) {
        LinkedHashMap<String, Integer> result = new LinkedHashMap<>();
        monthHits.forEach((month, hits) -> result.put(
                month.getMonth().getDisplayName(TextStyle.FULL, Locale.ENGLISH) + " " + month.getYear(), hits));
        return result;
    }

    public record CountryPageviewsResponse(String country, LinkedHashMap<String, Integer> pageviewsPerMonth) {
    }

    public record PageviewsPerMonthResponse(LinkedHashMap<String, Integer> pageviewsPerMonth) {
    }

}
