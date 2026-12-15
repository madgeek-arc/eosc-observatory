package eu.openaire.observatory.permissions;

import gr.uoa.di.madgik.catalogue.ui.domain.Model;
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
    void actionsDependOnTheRoleAndTheState(boolean open, boolean validated, String manager, String contributor) {
        assertEquals(List.of(manager.split(" ")), SurveyAnswerPermissions.forManager(open, validated));
        assertEquals(List.of(contributor.split(" ")), SurveyAnswerPermissions.forContributor(open, validated));
    }

    @ParameterizedTest
    @CsvSource({
            "true,  false, true",
            "true,  true,  false",
            "false, false, false",
            "false, true,  false"
    })
    void aSurveyIsOpenWhenItIsActiveAndNotLocked(boolean active, boolean locked, boolean open) {
        Model survey = new Model();
        survey.setActive(active);
        survey.setLocked(locked);

        assertEquals(open, SurveyAnswerPermissions.isOpen(survey));
    }
}
