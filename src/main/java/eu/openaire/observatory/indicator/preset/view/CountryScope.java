package eu.openaire.observatory.indicator.preset.view;

import java.util.List;

/**
 * Whether a {@link PresetView} applies when the actor
 * looks at every country ({@link #ALL_COUNTRIES}, an EU-wide aggregate) or at a hand-picked
 * subset ({@link #SELECTED_COUNTRIES}, one row per country). One of the two axes the UI keys
 * on when choosing which view of a preset to render.
 */
public enum CountryScope {
    ALL_COUNTRIES,
    SELECTED_COUNTRIES;

    /** {@link #ALL_COUNTRIES} when {@code countries} is null or empty, else {@link #SELECTED_COUNTRIES}. */
    public static CountryScope of(List<String> countries) {
        return countries == null || countries.isEmpty() ? ALL_COUNTRIES : SELECTED_COUNTRIES;
    }
}
