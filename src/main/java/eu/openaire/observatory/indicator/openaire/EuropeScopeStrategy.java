package eu.openaire.observatory.indicator.openaire;

import java.util.List;

/** Every country OpenAIRE places in Europe, narrowed to the requested ones when there are any. */
public class EuropeScopeStrategy implements GeographicScopeStrategy {

    @Override
    public GeographicScope scopeFor(List<String> requestedCountries) {
        return GeographicScope.europe(requestedCountries);
    }
}
