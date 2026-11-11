package eu.openaire.observatory.indicator.api;

import eu.openaire.observatory.indicator.CatalogIndicatorDefinitionLookup;
import eu.openaire.observatory.indicator.IndicatorDefinitionCatalog;
import eu.openaire.observatory.indicator.dimension.DimensionMember;
import eu.openaire.observatory.indicator.dimension.DimensionMemberProviderRegistry;
import eu.openaire.observatory.indicator.dimension.InitiativeTypeDimensionMemberProvider;
import eu.openaire.observatory.indicator.model.IndicatorCodes;
import eu.openaire.observatory.indicator.model.OpenScienceArea;
import eu.openaire.observatory.indicator.validation.UnknownIndicatorException;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DimensionMemberControllerTest {

    private final DimensionMemberController controller = new DimensionMemberController(
        new DimensionMemberProviderRegistry(List.of(new InitiativeTypeDimensionMemberProvider())),
        new CatalogIndicatorDefinitionLookup(new IndicatorDefinitionCatalog()));

    private List<String> codes(String indicatorCode, String search, int limit) {
        return controller.search(indicatorCode, IndicatorCodes.INITIATIVE_TYPE_DIMENSION, search, limit)
            .members().stream().map(DimensionMember::code).toList();
    }

    @Test
    void policyIndicatorsListOnlyTheirAllowedInitiativeTypes() {
        List<String> policies = new ArrayList<>(OpenScienceArea.initiativeTypes(OpenScienceArea.InitiativeKind.POLICY));
        policies.add(OpenScienceArea.IMMEDIATE_OA_POLICY);

        assertThat(codes(IndicatorCodes.COUNTRY_POLICY_STATUS, "", 100)).containsExactlyInAnyOrderElementsOf(policies);
        assertThat(codes(IndicatorCodes.RESEARCHER_POLICY_COVERAGE, "", 100)).containsExactlyInAnyOrderElementsOf(policies);
    }

    @Test
    void anUnrestrictedBindingListsEveryMember() {
        assertThat(codes(IndicatorCodes.COUNTRY_INITIATIVE_STATUS, "", 100))
            .hasSize(37)
            .contains("OA_PUBLICATION_MONITORING_INITIATIVE");
    }

    @Test
    void theLimitAppliesAfterNarrowing() {
        assertThat(codes(IndicatorCodes.COUNTRY_POLICY_STATUS, "", 3))
            .hasSize(3)
            .allMatch(code -> code.endsWith("_POLICY"));
    }

    @Test
    void searchTextStillFilters() {
        assertThat(codes(IndicatorCodes.COUNTRY_POLICY_STATUS, "Open Data", 100)).containsExactly("OPEN_DATA_POLICY");
    }

    @Test
    void anUnknownIndicatorIsRejected() {
        assertThatThrownBy(() -> codes("no.such_indicator", "", 100)).isInstanceOf(UnknownIndicatorException.class);
    }
}
