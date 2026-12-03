package eu.openaire.observatory.indicator.api;

import eu.openaire.observatory.controller.advices.ExceptionControllerAdvice;
import eu.openaire.observatory.indicator.IndicatorDefinitionCatalog;
import eu.openaire.observatory.indicator.model.AggregationType;
import eu.openaire.observatory.indicator.preset.IndicatorPresetCatalog;
import eu.openaire.observatory.indicator.preset.PresetQueryService;
import eu.openaire.observatory.indicator.preset.PresetStatisticsScope;
import eu.openaire.observatory.indicator.preset.PresetStatisticsService;
import eu.openaire.observatory.indicator.preset.WholeScopeNotAvailableException;
import eu.openaire.observatory.indicator.preset.statistics.PresetStatistics;
import eu.openaire.observatory.indicator.preset.view.CountryScope;
import eu.openaire.observatory.indicator.validation.ActorContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.Duration;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class IndicatorPresetStatisticsEndpointTest {

    private static final IndicatorPresetCatalog PRESETS = new IndicatorPresetCatalog(new IndicatorDefinitionCatalog());

    private final PresetStatisticsService statistics = mock(PresetStatisticsService.class);
    private final ActorContext actor = mock(ActorContext.class);
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        var controller = new IndicatorPresetController(PRESETS, mock(PresetQueryService.class), statistics, actor,
            Duration.ofMinutes(5));
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
            .setControllerAdvice(new ExceptionControllerAdvice())
            .build();
        when(statistics.compute(any(), any(), any())).thenReturn(PresetStatistics.none());
    }

    private PresetStatisticsScope requestedScope() {
        var scope = ArgumentCaptor.forClass(PresetStatisticsScope.class);
        verify(statistics).compute(eq(PRESETS.get("oa-1")), scope.capture(), eq(actor));
        return scope.getValue();
    }

    @Test
    void bindsTheParametersWithACommaSeparatedListAndCachesPrivately() throws Exception {
        mockMvc.perform(get("/indicators/presets/oa-1/statistics")
                .param("countryScope", "SELECTED_COUNTRIES").param("yearFrom", "2021").param("yearTo", "2023")
                .param("aggregations", "AVG,MEDIAN").param("wholeScope", "true"))
            .andExpect(status().isOk())
            .andExpect(header().string("Cache-Control", "max-age=300, private"))
            .andExpect(jsonPath("$.statistics").isArray());

        assertThat(requestedScope()).isEqualTo(new PresetStatisticsScope(CountryScope.SELECTED_COUNTRIES, 2021, 2023,
            List.of(AggregationType.AVG, AggregationType.MEDIAN), true));
    }

    @Test
    void bindsARepeatedListAndAnOmittedWholeScopeAsFalse() throws Exception {
        mockMvc.perform(get("/indicators/presets/oa-1/statistics")
                .param("countryScope", "ALL_COUNTRIES").param("yearTo", "2023")
                .param("aggregations", "MIN").param("aggregations", "MAX"))
            .andExpect(status().isOk());

        assertThat(requestedScope()).isEqualTo(new PresetStatisticsScope(CountryScope.ALL_COUNTRIES, null, 2023,
            List.of(AggregationType.MIN, AggregationType.MAX), false));
    }

    @Test
    void anUnknownEnumValueIsABadRequestNamingTheParameterAndItsValues() throws Exception {
        mockMvc.perform(get("/indicators/presets/oa-1/statistics")
                .param("countryScope", "EUROPE").param("yearTo", "2023").param("wholeScope", "true"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.message").value(allOf(containsString("'EUROPE'"), containsString("countryScope"),
                containsString("ALL_COUNTRIES, SELECTED_COUNTRIES"))));

        mockMvc.perform(get("/indicators/presets/oa-1/statistics")
                .param("countryScope", "ALL_COUNTRIES").param("yearTo", "2023").param("aggregations", "AVG,MEAN"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.message").value(allOf(containsString("aggregations"), containsString("MEDIAN"))));
        verifyNoInteractions(statistics);
    }

    @Test
    void aNonNumericYearIsABadRequestNamingTheParameter() throws Exception {
        mockMvc.perform(get("/indicators/presets/oa-1/statistics")
                .param("countryScope", "ALL_COUNTRIES").param("yearTo", "last").param("wholeScope", "true"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.message").value(containsString("Invalid value 'last' for yearTo")));
    }

    @Test
    void aValidationFailureOfTheServiceIsABadRequestWithItsMessage() throws Exception {
        when(statistics.compute(any(), any(), any())).thenThrow(new WholeScopeNotAvailableException("oa-7"));

        mockMvc.perform(get("/indicators/presets/oa-1/statistics")
                .param("countryScope", "ALL_COUNTRIES").param("yearTo", "2023").param("wholeScope", "true"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.message").value(containsString("oa-7")));
    }

    @Test
    void anUnknownPresetIndicatorIsNotFound() throws Exception {
        mockMvc.perform(get("/indicators/presets/nope/statistics")
                .param("countryScope", "ALL_COUNTRIES").param("yearTo", "2023").param("wholeScope", "true"))
            .andExpect(status().isNotFound());
        verifyNoInteractions(statistics);
    }
}
