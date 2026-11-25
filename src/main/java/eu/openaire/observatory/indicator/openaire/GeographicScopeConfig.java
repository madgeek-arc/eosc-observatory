package eu.openaire.observatory.indicator.openaire;

import eu.openaire.observatory.service.StakeholderService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Selects the {@link GeographicScopeStrategy} named by {@code openaire.stats-tool.geographic-scope}. */
@Configuration
public class GeographicScopeConfig {

    @Bean
    public GeographicScopeStrategy geographicScopeStrategy(
            @Value("${openaire.stats-tool.geographic-scope:registered-countries}") GeographicScopeMode mode,
            StakeholderService stakeholderService) {
        return switch (mode) {
            case REGISTERED_COUNTRIES -> new RegisteredCountriesScopeStrategy(stakeholderService);
            case EUROPE -> new EuropeScopeStrategy();
        };
    }
}
