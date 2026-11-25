package eu.openaire.observatory.indicator.openaire;

import eu.openaire.observatory.service.StakeholderService;
import gr.uoa.di.madgik.registry.exception.ResourceException;
import org.junit.jupiter.api.Test;
import org.springframework.boot.convert.ApplicationConversionService;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class GeographicScopeStrategyTest {

    private final StakeholderService stakeholderService = mock(StakeholderService.class);
    private final GeographicScopeStrategy registered = new RegisteredCountriesScopeStrategy(stakeholderService);

    @Test
    void registeredCountriesCoverEveryStakeholderCountryWhenNoneIsRequested() {
        when(stakeholderService.getAllCountryCodes()).thenReturn(List.of("", "GE", "GR"));

        assertThat(registered.scopeFor(List.of())).isEqualTo(new GeographicScope(null, List.of("GE", "GR")));
    }

    @Test
    void registeredCountriesKeepOnlyTheRequestedOnes() {
        assertThat(registered.scopeFor(List.of("GE"))).isEqualTo(new GeographicScope(null, List.of("GE")));
        verifyNoInteractions(stakeholderService);
    }

    @Test
    void noRegisteredCountryFailsInsteadOfCoveringTheWorld() {
        when(stakeholderService.getAllCountryCodes()).thenReturn(List.of());

        assertThatThrownBy(() -> registered.scopeFor(List.of())).isInstanceOf(ResourceException.class);
    }

    @Test
    void europeIsNarrowedToTheRequestedCountries() {
        assertThat(new EuropeScopeStrategy().scopeFor(List.of())).isEqualTo(new GeographicScope("Europe", List.of()));
        assertThat(new EuropeScopeStrategy().scopeFor(List.of("GR"))).isEqualTo(new GeographicScope("Europe", List.of("GR")));
    }

    @Test
    void aScopeWithNeitherContinentNorCountriesIsRejected() {
        assertThatThrownBy(() -> GeographicScope.countries(List.of())).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void thePropertySelectsTheStrategyAndDefaultsToRegisteredCountries() {
        ApplicationContextRunner runner = new ApplicationContextRunner()
            .withInitializer(context -> context.getBeanFactory()
                .setConversionService(ApplicationConversionService.getSharedInstance()))
            .withBean(StakeholderService.class, () -> stakeholderService)
            .withUserConfiguration(GeographicScopeConfig.class);

        runner.run(context -> assertThat(context.getBean(GeographicScopeStrategy.class))
            .isInstanceOf(RegisteredCountriesScopeStrategy.class));
        runner.withPropertyValues("openaire.stats-tool.geographic-scope=registered-countries")
            .run(context -> assertThat(context.getBean(GeographicScopeStrategy.class))
                .isInstanceOf(RegisteredCountriesScopeStrategy.class));
        runner.withPropertyValues("openaire.stats-tool.geographic-scope=europe")
            .run(context -> assertThat(context.getBean(GeographicScopeStrategy.class)).isInstanceOf(EuropeScopeStrategy.class));
        runner.withPropertyValues("openaire.stats-tool.geographic-scope=world")
            .run(context -> assertThat(context).hasFailed());
    }
}
