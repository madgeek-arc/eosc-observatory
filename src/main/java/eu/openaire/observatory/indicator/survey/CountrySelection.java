package eu.openaire.observatory.indicator.survey;

import eu.openaire.observatory.indicator.model.IndicatorCodes;
import eu.openaire.observatory.indicator.plan.IndicatorExecutionPlan;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** The countries a plan's country filter asks for, in request order; empty when it asks for none. */
record CountrySelection(List<String> requested) {

    static CountrySelection from(IndicatorExecutionPlan plan) {
        return new CountrySelection(plan.filterValues(IndicatorCodes.COUNTRY_DIMENSION));
    }

    boolean isEmpty() {
        return requested.isEmpty();
    }

    /** The requested countries' values (only those with one), or every country's value if none were requested. */
    <V> List<V> selected(Map<String, V> valueByCountry) {
        return requested.isEmpty()
            ? List.copyOf(valueByCountry.values())
            : requested.stream().map(valueByCountry::get).filter(Objects::nonNull).toList();
    }

    /**
     * Every requested country in request order, keeping its value from {@code byCountry} or
     * {@code null} when absent; {@code byCountry} unchanged if none were requested.
     */
    <V> Map<String, V> narrow(Map<String, V> byCountry) {
        return narrow(byCountry, null);
    }

    /** As {@link #narrow(Map)}, with {@code missingValue} for a requested country that is absent. */
    <V> Map<String, V> narrow(Map<String, V> byCountry, V missingValue) {
        if (requested.isEmpty()) {
            return byCountry;
        }
        Map<String, V> narrowed = new LinkedHashMap<>();
        for (String country : requested) {
            narrowed.put(country, byCountry.getOrDefault(country, missingValue));
        }
        return narrowed;
    }
}
