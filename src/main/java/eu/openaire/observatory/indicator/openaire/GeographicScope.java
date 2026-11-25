package eu.openaire.observatory.indicator.openaire;

import java.util.List;

/**
 * The countries whose results an OpenAIRE query counts: those of a continent, those in a list, or
 * those satisfying both. At least one of the two is always set, so no query can count every country
 * in the world by omission.
 */
public record GeographicScope(String continent, List<String> countryCodes) {

    public static final String EUROPE = "Europe";

    public GeographicScope {
        countryCodes = countryCodes == null ? List.of() : List.copyOf(countryCodes);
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

    /** Europe, narrowed to {@code countryCodes} when any are given. */
    public static GeographicScope europe(List<String> countryCodes) {
        return new GeographicScope(EUROPE, countryCodes);
    }

    /** Exactly {@code countryCodes}, whichever continent they belong to. */
    public static GeographicScope countries(List<String> countryCodes) {
        return new GeographicScope(null, countryCodes);
    }
}
