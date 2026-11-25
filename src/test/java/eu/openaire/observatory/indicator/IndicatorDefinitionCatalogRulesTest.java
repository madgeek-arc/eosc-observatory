package eu.openaire.observatory.indicator;

import eu.openaire.observatory.indicator.dimension.AccessStatusDimensionMemberProvider;
import eu.openaire.observatory.indicator.dimension.DimensionMemberProvider;
import eu.openaire.observatory.indicator.dimension.GoldOaDimensionMemberProvider;
import eu.openaire.observatory.indicator.dimension.GreenOaDimensionMemberProvider;
import eu.openaire.observatory.indicator.dimension.InitiativeTypeDimensionMemberProvider;
import eu.openaire.observatory.indicator.dimension.InvestmentAreaDimensionMemberProvider;
import eu.openaire.observatory.indicator.dimension.OaLicenseStatusDimensionMemberProvider;
import eu.openaire.observatory.indicator.model.IndicatorDefinition;
import eu.openaire.observatory.indicator.model.DimensionUsage;
import eu.openaire.observatory.indicator.model.IndicatorDimensionBinding;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/** The request rules each catalog binding declares refer to dimensions and members that exist. */
class IndicatorDefinitionCatalogRulesTest {

    private final IndicatorDefinitionCatalog catalog = new IndicatorDefinitionCatalog();

    /** Providers that need no external service; other dimensions' allowed members aren't checked. */
    private final Map<String, DimensionMemberProvider> localProviders = Stream.of(
            new InitiativeTypeDimensionMemberProvider(),
            new InvestmentAreaDimensionMemberProvider(),
            new AccessStatusDimensionMemberProvider(),
            new OaLicenseStatusDimensionMemberProvider(),
            new GoldOaDimensionMemberProvider(),
            new GreenOaDimensionMemberProvider())
        .collect(Collectors.toMap(DimensionMemberProvider::dimensionCode, Function.identity()));

    @Test
    void exclusiveWithNamesADimensionTheSameIndicatorBinds() {
        for (IndicatorDefinition definition : catalog.getAll()) {
            for (IndicatorDimensionBinding binding : definition.dimensionBindings()) {
                for (String other : binding.exclusiveWith()) {
                    assertThat(definition.binding(other))
                        .as("%s: %s is exclusive with %s, which it doesn't bind", definition.code(), binding.dimensionCode(), other)
                        .isPresent();
                }
            }
        }
    }

    @Test
    void groupExclusiveWithNamesADimensionTheSameIndicatorCanGroupBy() {
        int checked = 0;
        for (IndicatorDefinition definition : catalog.getAll()) {
            for (IndicatorDimensionBinding binding : definition.dimensionBindings()) {
                for (String other : binding.groupExclusiveWith()) {
                    checked++;
                    assertThat(binding.usages()).as("%s: %s", definition.code(), binding.dimensionCode())
                        .contains(DimensionUsage.GROUP);
                    assertThat(definition.binding(other).map(IndicatorDimensionBinding::usages))
                        .as("%s: %s can't be grouped with %s, which it can't group by", definition.code(), binding.dimensionCode(), other)
                        .hasValueSatisfying(usages -> assertThat(usages).contains(DimensionUsage.GROUP));
                }
            }
        }
        assertThat(checked).isPositive();
    }

    @Test
    void allowedMembersAreRealMembersOfTheDimension() {
        int checked = 0;
        for (IndicatorDefinition definition : catalog.getAll()) {
            for (IndicatorDimensionBinding binding : definition.dimensionBindings()) {
                DimensionMemberProvider provider = localProviders.get(binding.dimensionCode());
                if (binding.allowedMembers().isEmpty() || provider == null) {
                    continue;
                }
                Set<String> valid = provider.validCodes(definition.code());
                assertThat(valid)
                    .as("%s: allowed members of %s", definition.code(), binding.dimensionCode())
                    .containsAll(binding.allowedMembers());
                checked++;
            }
        }
        assertThat(checked).as("bindings with allowed members checked").isPositive();
    }
}
