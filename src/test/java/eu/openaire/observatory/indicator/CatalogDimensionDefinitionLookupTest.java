package eu.openaire.observatory.indicator;

import eu.openaire.observatory.indicator.dimension.UnknownDimensionException;
import eu.openaire.observatory.indicator.model.IndicatorCodes;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CatalogDimensionDefinitionLookupTest {

    private final CatalogDimensionDefinitionLookup lookup = new CatalogDimensionDefinitionLookup(new IndicatorDefinitionCatalog());

    @Test
    void returnsTheRegisteredDimensionForAKnownCode() {
        var dimension = lookup.getRequired(IndicatorCodes.COUNTRY_DIMENSION);

        assertThat(dimension.code()).isEqualTo(IndicatorCodes.COUNTRY_DIMENSION);
    }

    @Test
    void throwsForAnUnregisteredCode() {
        assertThatThrownBy(() -> lookup.getRequired("unknown"))
            .isInstanceOf(UnknownDimensionException.class);
    }
}
