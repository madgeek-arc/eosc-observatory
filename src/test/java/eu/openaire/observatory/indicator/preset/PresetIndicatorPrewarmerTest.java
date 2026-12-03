package eu.openaire.observatory.indicator.preset;

import eu.openaire.observatory.indicator.CatalogIndicatorDefinitionLookup;
import eu.openaire.observatory.indicator.IndicatorDefinitionCatalog;
import eu.openaire.observatory.indicator.preset.view.CountryScope;
import eu.openaire.observatory.indicator.validation.ActorContext;
import eu.openaire.observatory.service.StakeholderService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class PresetIndicatorPrewarmerTest {

    private static final IndicatorDefinitionCatalog DEFINITIONS = new IndicatorDefinitionCatalog();
    private static final IndicatorPresetCatalog PRESETS = new IndicatorPresetCatalog(DEFINITIONS);
    private static final ActorContext ACTOR = level -> true;

    private final PresetQueryService presetQueries = mock(PresetQueryService.class);
    private final PresetStatisticsService presetStatistics = mock(PresetStatisticsService.class);
    private final StakeholderService stakeholders = mock(StakeholderService.class);

    private PresetIndicatorPrewarmer prewarmer(int yearFrom, int yearTo) {
        return new PresetIndicatorPrewarmer(PRESETS, new CatalogIndicatorDefinitionLookup(DEFINITIONS),
            presetQueries, presetStatistics, ACTOR, stakeholders, yearFrom, yearTo);
    }

    @Test
    void warmsOnlyTheOpenAirePresetIndicatorsOverTheRangeAndItsLastYearWithAndWithoutACountry() {
        when(stakeholders.getAllCountryCodes()).thenReturn(List.of("DE", "GR"));

        prewarmer(2018, 2023).warm("test");

        var presets = ArgumentCaptor.forClass(IndicatorPreset.class);
        var scopes = ArgumentCaptor.forClass(PresetScope.class);
        verify(presetQueries, atLeastOnce()).run(presets.capture(), scopes.capture(), eq(ACTOR));
        assertThat(presets.getAllValues()).extracting(IndicatorPreset::id).containsOnly(
            "oa-1", "oa-9", "od-1", "od-8", "ost-3", "ost-4");
        assertThat(presets.getAllValues()).hasSize(6 * 4);
        assertThat(scopes.getAllValues().subList(0, 4))
            .extracting(PresetScope::countries, PresetScope::yearFrom, PresetScope::yearTo)
            .containsExactly(
                org.assertj.core.groups.Tuple.tuple(List.of(), 2018, 2023),
                org.assertj.core.groups.Tuple.tuple(List.of(), 2023, 2023),
                org.assertj.core.groups.Tuple.tuple(List.of("DE"), 2018, 2023),
                org.assertj.core.groups.Tuple.tuple(List.of("DE"), 2023, 2023));
    }

    @Test
    void warmsEveryStatisticOncePerCellOnItsOwnThread() {
        when(stakeholders.getAllCountryCodes()).thenReturn(List.of("DE", "GR"));

        prewarmer(2018, 2023).warm("test");

        var presets = ArgumentCaptor.forClass(IndicatorPreset.class);
        var scopes = ArgumentCaptor.forClass(PresetStatisticsScope.class);
        verify(presetStatistics, atLeastOnce()).computeSequentially(presets.capture(), scopes.capture(), eq(ACTOR));
        assertThat(presets.getAllValues()).hasSize(6 * 4);
        assertThat(scopes.getAllValues().subList(0, 4))
            .extracting(PresetStatisticsScope::countryScope, PresetStatisticsScope::yearFrom, PresetStatisticsScope::yearTo)
            .containsExactly(
                org.assertj.core.groups.Tuple.tuple(CountryScope.ALL_COUNTRIES, 2018, 2023),
                org.assertj.core.groups.Tuple.tuple(CountryScope.ALL_COUNTRIES, 2023, 2023),
                org.assertj.core.groups.Tuple.tuple(CountryScope.SELECTED_COUNTRIES, 2018, 2023),
                org.assertj.core.groups.Tuple.tuple(CountryScope.SELECTED_COUNTRIES, 2023, 2023));
        assertThat(scopes.getAllValues()).allSatisfy(scope -> {
            assertThat(scope.aggregations()).isNotEmpty();
            assertThat(scope.wholeScope()).isTrue();
        });
        verify(presetStatistics, never()).compute(any(), any(), any());
    }

    @Test
    void aFailedQueryDoesNotStopTheRun() {
        when(stakeholders.getAllCountryCodes()).thenReturn(List.of());
        doThrow(new IllegalStateException("upstream down")).when(presetQueries).run(any(), any(), any());
        doThrow(new IllegalStateException("upstream down")).when(presetStatistics).computeSequentially(any(), any(), any());

        prewarmer(2023, 2023).warm("test");

        var presets = ArgumentCaptor.forClass(IndicatorPreset.class);
        verify(presetQueries, atLeastOnce()).run(presets.capture(), any(), any());
        assertThat(Set.copyOf(presets.getAllValues())).hasSize(6);
        verify(presetStatistics, times(6 * 2)).computeSequentially(any(), any(), any());
    }
}
