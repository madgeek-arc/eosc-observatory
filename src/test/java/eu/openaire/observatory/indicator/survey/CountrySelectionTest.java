package eu.openaire.observatory.indicator.survey;

import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class CountrySelectionTest {

    private static final Map<String, Long> VALUES = new LinkedHashMap<>(Map.of("GR", 1L, "FR", 2L));

    @Test
    void noRequestKeepsEveryCountry() {
        CountrySelection none = new CountrySelection(List.of());
        assertThat(none.narrow(VALUES)).isSameAs(VALUES);
        assertThat(none.selected(VALUES)).containsExactlyInAnyOrder(1L, 2L);
    }

    @Test
    void narrowListsEveryRequestedCountryInRequestOrder() {
        CountrySelection selection = new CountrySelection(List.of("IT", "GR"));
        Map<String, Long> narrowed = selection.narrow(VALUES);
        assertThat(narrowed.keySet()).containsExactly("IT", "GR");
        assertThat(narrowed.get("IT")).isNull();
        assertThat(narrowed.get("GR")).isEqualTo(1L);
        assertThat(selection.narrow(VALUES, 0L)).containsExactly(Map.entry("IT", 0L), Map.entry("GR", 1L));
    }

    @Test
    void selectedDropsRequestedCountriesWithoutValue() {
        assertThat(new CountrySelection(List.of("IT", "FR")).selected(VALUES)).containsExactly(2L);
    }
}
