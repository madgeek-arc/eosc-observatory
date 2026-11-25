package eu.openaire.observatory.indicator.openaire;

import java.util.List;

/** Decides which countries an OpenAIRE query covers. */
public interface GeographicScopeStrategy {

    /** The scope of a query filtered to {@code requestedCountries}; empty when it names no country. */
    GeographicScope scopeFor(List<String> requestedCountries);
}
