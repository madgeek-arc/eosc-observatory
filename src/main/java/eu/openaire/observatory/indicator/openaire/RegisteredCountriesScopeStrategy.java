package eu.openaire.observatory.indicator.openaire;

import eu.openaire.observatory.service.StakeholderService;
import gr.uoa.di.madgik.registry.exception.ResourceException;
import org.springframework.http.HttpStatus;

import java.util.List;

/**
 * Every country with a registered stakeholder, or only the requested ones when there are any. The
 * registered countries are read on each call, so a newly registered one is covered right away.
 */
public class RegisteredCountriesScopeStrategy implements GeographicScopeStrategy {

    private final StakeholderService stakeholderService;

    public RegisteredCountriesScopeStrategy(StakeholderService stakeholderService) {
        this.stakeholderService = stakeholderService;
    }

    /** @throws ResourceException (503) when no country is requested and none is registered */
    @Override
    public GeographicScope scopeFor(List<String> requestedCountries) {
        if (!requestedCountries.isEmpty()) {
            return GeographicScope.countries(requestedCountries);
        }
        List<String> registered = stakeholderService.getAllCountryCodes().stream()
            .filter(code -> !code.isBlank())
            .toList();
        if (registered.isEmpty()) {
            throw new ResourceException(
                "OpenAIRE indicators cover the countries with a registered stakeholder, but there are none",
                HttpStatus.SERVICE_UNAVAILABLE);
        }
        return GeographicScope.countries(registered);
    }
}
