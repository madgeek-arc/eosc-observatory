/*
 * Copyright 2021-2026 OpenAIRE AMKE
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package eu.openaire.observatory.controller;

import eu.openaire.observatory.configuration.security.MethodSecurityConfig;
import eu.openaire.observatory.configuration.security.MethodSecurityExpressions;
import eu.openaire.observatory.domain.Coordinator;
import eu.openaire.observatory.domain.Stakeholder;
import eu.openaire.observatory.dto.SurveyPatch;
import eu.openaire.observatory.service.AdministratorService;
import eu.openaire.observatory.service.CoordinatorService;
import eu.openaire.observatory.service.CrudService;
import eu.openaire.observatory.service.SecurityService;
import eu.openaire.observatory.service.StakeholderService;
import eu.openaire.observatory.service.SurveyService;
import eu.openaire.observatory.service.UserPseudonymizer;
import eu.openaire.observatory.utils.OidcTestUtils;
import gr.uoa.di.madgik.catalogue.controller.FormsController;
import gr.uoa.di.madgik.catalogue.ui.domain.Model;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class SurveyControllerSecurityTest {

    private final FormsController formsController = mock(FormsController.class);
    private final MethodSecurityExpressions expressions = mock(MethodSecurityExpressions.class);
    private final SurveyService surveyService = mock(SurveyService.class);
    private final StakeholderService stakeholderService = mock(StakeholderService.class);
    private final CoordinatorService coordinatorService = mock(CoordinatorService.class);
    private final Model storedSurvey = new Model();
    private final Model survey = new Model();
    private AnnotationConfigApplicationContext context;
    private SurveyController controller;

    @BeforeEach
    void setUp() {
        context = new AnnotationConfigApplicationContext();
        context.register(MethodSecurityConfig.class);
        context.registerBean(MethodSecurityExpressions.class, () -> expressions);
        context.registerBean(SecurityService.class, () -> mock(SecurityService.class));
        context.registerBean(UserPseudonymizer.class, () -> mock(UserPseudonymizer.class));
        context.registerBean(SurveyController.class, () -> new SurveyController(formsController, mock(CrudService.class),
                surveyService, stakeholderService, coordinatorService,
                mock(AdministratorService.class)));
        context.refresh();
        controller = context.getBean(SurveyController.class);
        survey.setType("submitted");
        when(formsController.getModel("survey-1")).thenReturn(ResponseEntity.ok(storedSurvey));
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
        context.close();
    }

    private static void authenticate(String... authorities) {
        Authentication oidc = OidcTestUtils.oidcAuthentication("user@example.org");
        SecurityContextHolder.getContext().setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                oidc.getPrincipal(), "token", AuthorityUtils.createAuthorityList(authorities)));
    }

    private void update() {
        controller.updateSurvey("survey-1", survey, SecurityContextHolder.getContext().getAuthentication());
    }

    @Test
    void coordinatorOfOnlyTheSubmittedTypeIsDenied() {
        authenticate();
        when(expressions.isCoordinatorOfType("submitted")).thenReturn(true);

        assertThrows(AccessDeniedException.class, this::update);
        verify(formsController, never()).updateModel(any(), any());
    }

    @Test
    void coordinatorOfOnlyTheStoredTypeIsDenied() {
        authenticate();
        when(expressions.hasCoordinatorAccessOnSurvey("survey-1")).thenReturn(true);

        assertThrows(AccessDeniedException.class, this::update);
        verify(formsController, never()).updateModel(any(), any());
    }

    @Test
    void coordinatorOfBothTypesUpdatesTheSurvey() {
        authenticate();
        when(expressions.hasCoordinatorAccessOnSurvey("survey-1")).thenReturn(true);
        when(expressions.isCoordinatorOfType("submitted")).thenReturn(true);

        update();

        verify(formsController).updateModel("survey-1", survey);
    }

    @Test
    void adminUpdatesTheSurvey() {
        authenticate("ADMIN");

        update();

        verify(formsController).updateModel("survey-1", survey);
    }

    @Test
    void updatingASurveyKeepsItsLock() {
        authenticate("ADMIN");
        storedSurvey.setLocked(true);

        update();

        assertTrue(survey.isLocked());
    }

    @Test
    void updatingASurveyDoesNotLockIt() {
        authenticate("ADMIN");
        survey.setLocked(true);

        update();

        assertFalse(survey.isLocked());
    }

    private void patch() {
        when(surveyService.patchSurvey(eq("survey-1"), any(), any())).thenReturn(new Model());
        controller.patchSurvey("survey-1", new SurveyPatch(), SecurityContextHolder.getContext().getAuthentication());
    }

    @Test
    void coordinatorOfTheSurveyPatchesIt() {
        authenticate();
        when(expressions.hasCoordinatorAccessOnSurvey("survey-1")).thenReturn(true);

        patch();

        verify(surveyService).patchSurvey(eq("survey-1"), any(), any());
    }

    @Test
    void adminPatchesTheSurvey() {
        authenticate("ADMIN");

        patch();

        verify(surveyService).patchSurvey(eq("survey-1"), any(), any());
    }

    @Test
    void userWithoutCoordinatorAccessOnTheSurveyIsDeniedPatchingIt() {
        authenticate();
        when(expressions.hasCoordinatorAccessOnSurvey("survey-2")).thenReturn(true);

        assertThrows(AccessDeniedException.class, this::patch);
        verifyNoInteractions(surveyService);
    }

    @Test
    void coordinatorCountsTheAnswersOfTheirType() {
        authenticate();
        when(expressions.isCoordinator("co-1")).thenReturn(true);
        Coordinator coordinator = new Coordinator();
        coordinator.setType("eosc-sb");
        when(coordinatorService.get("co-1")).thenReturn(coordinator);

        controller.countAnswers("co-1");

        verify(surveyService).countAnswers("eosc-sb");
    }

    @Test
    void stakeholderManagerIsDeniedTheAnswerCounts() {
        authenticate();
        when(expressions.isStakeholderManager("sh-1")).thenReturn(true);

        assertThrows(AccessDeniedException.class, () -> controller.countAnswers("sh-1"));
        verifyNoInteractions(surveyService);
    }

    private void answersInfo(String stakeholderId) {
        MultiValueMap<String, Object> params = new LinkedMultiValueMap<>();
        params.add("groupId", "sh-1");
        controller.getSurveyInfo("sh-1", stakeholderId, false, params);
    }

    @Test
    void contributorReadsAnswersInfoOfTheirOwnStakeholder() {
        authenticate();
        when(expressions.isStakeholderMember("sh-1")).thenReturn(true);
        Stakeholder stakeholder = new Stakeholder();
        stakeholder.setType("eosc-sb");
        when(stakeholderService.get("sh-1")).thenReturn(stakeholder);

        answersInfo("sh-1");

        verify(surveyService).browseSurveyAnswersInfo(any(), eq(false));
    }

    @Test
    void contributorIsDeniedAnswersInfoOfOtherStakeholders() {
        authenticate();
        when(expressions.isStakeholderMember("sh-1")).thenReturn(true);

        assertThrows(AccessDeniedException.class, () -> answersInfo(null));
        assertThrows(AccessDeniedException.class, () -> answersInfo("sh-2"));
        // repeated parameters are bound as one comma separated value
        assertThrows(AccessDeniedException.class, () -> answersInfo("sh-1,sh-2"));
        verifyNoInteractions(surveyService);
    }

    @Test
    void userOutsideTheStakeholderIsDeniedItsAnswersInfo() {
        authenticate();

        assertThrows(AccessDeniedException.class, () -> answersInfo("sh-1"));
        verifyNoInteractions(surveyService);
    }
}
