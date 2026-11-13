package eu.openaire.observatory.indicator.dimension;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

class OaLicenseStatusDimensionMemberProviderTest {

    private final OaLicenseStatusDimensionMemberProvider provider = new OaLicenseStatusDimensionMemberProvider();

    @Test
    void returnsTheFiveFixedStatuses() {
        DimensionMembers page = provider.search(null, "", 100);

        assertThat(page.members()).extracting("code").containsExactlyInAnyOrder(
            "OA_WITH_LICENSE", "OA_WITHOUT_LICENSE", "EMBARGOED", "RESTRICTED", "CLOSED"
        );
    }

    @Test
    void filtersByCaseInsensitiveSearchTextOnLabelOrCode() {
        DimensionMembers page = provider.search(null, "licence", 100);

        assertThat(page.members()).extracting("code")
            .containsExactlyInAnyOrder("OA_WITH_LICENSE", "OA_WITHOUT_LICENSE");
    }

    @Test
    void openAccessStatusesAreGroupedAsOpenAccessAndTheRestAreUngrouped() {
        DimensionMembers page = provider.search(null, "", 100);

        assertThat(page.members()).extracting(DimensionMember::code, DimensionMember::group).containsExactly(
            tuple("OA_WITH_LICENSE", "OPEN_ACCESS"),
            tuple("OA_WITHOUT_LICENSE", "OPEN_ACCESS"),
            tuple("EMBARGOED", null),
            tuple("RESTRICTED", null),
            tuple("CLOSED", null)
        );
    }
}
