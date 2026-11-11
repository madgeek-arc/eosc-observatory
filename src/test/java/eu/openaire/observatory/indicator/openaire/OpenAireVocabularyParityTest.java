package eu.openaire.observatory.indicator.openaire;

import eu.openaire.observatory.indicator.model.AccessStatus;
import eu.openaire.observatory.indicator.model.BooleanFlag;
import eu.openaire.observatory.indicator.model.OaLicenseStatus;
import org.junit.jupiter.api.Test;

import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/** Every dimension member has an OpenAIRE mapping, and every mapping a member. */
class OpenAireVocabularyParityTest {

    @Test
    void accessModesMatchAccessStatuses() {
        assertThat(names(OpenAireAccessMode.values())).containsExactly(names(AccessStatus.values()));
    }

    @Test
    void booleanFlagsMatch() {
        assertThat(names(OpenAireBooleanFlag.values())).containsExactly(names(BooleanFlag.values()));
    }

    @Test
    void oaLicenseStatusesMatch() {
        assertThat(names(OpenAireOaLicenseStatus.values())).containsExactly(names(OaLicenseStatus.values()));
    }

    private static String[] names(Enum<?>[] constants) {
        return Stream.of(constants).map(Enum::name).toArray(String[]::new);
    }
}
