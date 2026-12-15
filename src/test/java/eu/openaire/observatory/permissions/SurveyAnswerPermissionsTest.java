package eu.openaire.observatory.permissions;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class SurveyAnswerPermissionsTest {

    @ParameterizedTest
    @CsvSource({
            "true,  false, read write manage, read write",
            "true,  true,  read manage,       read",
            "false, false, read,              read",
            "false, true,  read,              read"
    })
    void actionsDependOnTheRoleAndTheState(boolean active, boolean validated, String manager, String contributor) {
        assertEquals(List.of(manager.split(" ")), SurveyAnswerPermissions.forManager(active, validated));
        assertEquals(List.of(contributor.split(" ")), SurveyAnswerPermissions.forContributor(active, validated));
    }
}
