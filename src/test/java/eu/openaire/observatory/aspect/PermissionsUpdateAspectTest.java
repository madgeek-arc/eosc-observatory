package eu.openaire.observatory.aspect;

import eu.openaire.observatory.domain.Administrator;
import eu.openaire.observatory.domain.Coordinator;
import eu.openaire.observatory.domain.Stakeholder;
import eu.openaire.observatory.domain.SurveyAnswer;
import eu.openaire.observatory.permissions.PermissionService;
import eu.openaire.observatory.service.AdministratorService;
import eu.openaire.observatory.service.CoordinatorService;
import eu.openaire.observatory.service.StakeholderService;
import gr.uoa.di.madgik.catalogue.service.ModelService;
import gr.uoa.di.madgik.catalogue.ui.domain.Model;
import gr.uoa.di.madgik.registry.exception.ResourceNotFoundException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

class PermissionsUpdateAspectTest {

    private static final Set<String> MANAGERS = Set.of("manager@example.org");
    private static final Set<String> CONTRIBUTORS = Set.of("contributor@example.org");
    private static final Set<String> COORDINATORS = Set.of("coordinator@example.org");
    private static final Set<String> ADMINISTRATORS = Set.of("administrator@example.org");

    private final PermissionService permissionService = mock(PermissionService.class);
    private final StakeholderService stakeholderService = mock(StakeholderService.class);
    private final CoordinatorService coordinatorService = mock(CoordinatorService.class);
    private final AdministratorService administratorService = mock(AdministratorService.class);
    private final ModelService modelService = mock(ModelService.class);
    private final PermissionsUpdateAspect aspect = new PermissionsUpdateAspect(permissionService, stakeholderService,
            coordinatorService, administratorService, modelService);
    private final SurveyAnswer answer = new SurveyAnswer();

    @BeforeEach
    void setUp() {
        answer.setId("sa-1");
        answer.setSurveyId("m-1");
        answer.setStakeholderId("sh-1");
        answer.setType("country");
        Stakeholder stakeholder = new Stakeholder();
        stakeholder.setAdmins(MANAGERS);
        stakeholder.setMembers(CONTRIBUTORS);
        Coordinator coordinator = new Coordinator();
        coordinator.setMembers(COORDINATORS);
        Administrator administrator = new Administrator();
        administrator.setMembers(ADMINISTRATORS);
        when(stakeholderService.get("sh-1")).thenReturn(stakeholder);
        when(coordinatorService.getWithFilter("type", "country")).thenReturn(Set.of(coordinator));
        when(administratorService.getWithFilter("type", "country")).thenReturn(Set.of(administrator));
    }

    @Test
    void anAnswerOnAnActiveSurveyCanBeEdited() {
        Model survey = new Model();
        survey.setActive(true);
        when(modelService.get("m-1")).thenReturn(survey);

        aspect.onAddSurveyAnswer(null, answer);

        verifyGranted(List.of("read", "write", "manage"), List.of("read", "write"));
    }

    @Test
    void anAnswerOnAClosedSurveyIsReadOnly() {
        when(modelService.get("m-1")).thenReturn(new Model());

        aspect.onAddSurveyAnswer(null, answer);

        verifyGranted(List.of("read"), List.of("read"));
    }

    @Test
    void anAnswerWithoutSurveyIsReadOnly() {
        when(modelService.get("m-1")).thenThrow(new ResourceNotFoundException("m-1", "model"));

        aspect.onAddSurveyAnswer(null, answer);

        verifyGranted(List.of("read"), List.of("read"));
    }

    @Test
    void deletingAnAnswerRemovesAllPermissions() {
        aspect.onDeleteSurveyAnswer(null, answer);

        List<String> all = List.of("read", "write", "manage");
        List<String> ids = List.of("sa-1");
        verify(permissionService).removePermissions(MANAGERS, all, ids, "stakeholder_manager");
        verify(permissionService).removePermissions(CONTRIBUTORS, all, ids, "stakeholder_contributor");
        verify(permissionService).removePermissions(COORDINATORS, all, ids, "coordinator");
        verify(permissionService).removePermissions(ADMINISTRATORS, all, ids, "admin");
        verifyNoMoreInteractions(permissionService);
    }

    private void verifyGranted(List<String> managerActions, List<String> contributorActions) {
        List<String> ids = List.of("sa-1");
        verify(permissionService).addPermissions(MANAGERS, managerActions, ids, "stakeholder_manager");
        verify(permissionService).addPermissions(CONTRIBUTORS, contributorActions, ids, "stakeholder_contributor");
        verify(permissionService).addPermissions(COORDINATORS, List.of("read"), ids, "coordinator");
        verify(permissionService).addPermissions(ADMINISTRATORS, List.of("read"), ids, "admin");
        verifyNoMoreInteractions(permissionService);
    }
}
