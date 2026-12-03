package eu.openaire.observatory.indicator.openaire;

import eu.openaire.observatory.indicator.result.CoveredScope;

import java.util.List;

/**
 * The countries whose results an OpenAIRE query counts: those of a continent, those in a list, or
 * those satisfying both. At least one of the two is always set, so no query can count every country
 * in the world by omission.
 */
public record GeographicScope(String continent, List<String> countryCodes) {

    public static final String EUROPE = "Europe";

    public GeographicScope {
        countryCodes = List.copyOf(countryCodes);
        if (continent == null && countryCodes.isEmpty()) {
            throw new IllegalArgumentException("A geographic scope needs a continent or at least one country");
        }
    }

    /**
     * Every country the scope covers, or none when a continent limits it: a continent's countries are
     * not listed here, and a listed country may lie outside it.
     */
    public List<String> knownCountries() {
        return continent == null ? countryCodes : List.of();
    }

    /** What this scope covers, e.g. "41 countries", "every country in Europe" or "3 countries in Europe". */
    public CoveredScope covered() {
        if (countryCodes.isEmpty()) {
            return new CoveredScope("every country in " + continent, null);
        }
        String countries = countryCodes.size() == 1 ? "1 country" : countryCodes.size() + " countries";
        return new CoveredScope(continent == null ? countries : countries + " in " + continent, countryCodes.size());
    }

    /** Europe, narrowed to {@code countryCodes} when any are given. */
    public static GeographicScope europe(List<String> countryCodes) {
        return new GeographicScope(EUROPE, countryCodes);
    }

    /** Exactly {@code countryCodes}, whichever continent they belong to. */
    public static GeographicScope countries(List<String> countryCodes) {
        return new GeographicScope(null, countryCodes);
    }
}
