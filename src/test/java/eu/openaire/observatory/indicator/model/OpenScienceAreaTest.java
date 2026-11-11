package eu.openaire.observatory.indicator.model;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class OpenScienceAreaTest {

    @Test
    void thereAreTwelveAreas() {
        assertThat(OpenScienceArea.values()).hasSize(12);
    }

    @Test
    void initiativeTypeLabelIsTheAreaLabelForEveryKind() {
        for (OpenScienceArea.InitiativeKind kind : OpenScienceArea.InitiativeKind.values()) {
            assertThat(OpenScienceArea.OPEN_DATA.initiativeTypeLabel(kind)).isEqualTo("Open Data");
            assertThat(OpenScienceArea.SERVICES.initiativeTypeLabel(kind)).isEqualTo("Services");
        }
    }
}
