package eu.openaire.observatory.aspect;

import eu.openaire.observatory.domain.SurveySettings;
import eu.openaire.observatory.permissions.PermissionService;
import eu.openaire.observatory.service.EmailSurveyService;
import eu.openaire.observatory.service.StakeholderService;
import eu.openaire.observatory.service.SurveyAnswerCrudService;
import eu.openaire.observatory.service.SurveyService;
import eu.openaire.observatory.service.SurveySettingsService;
import gr.uoa.di.madgik.catalogue.service.ModelService;
import gr.uoa.di.madgik.catalogue.ui.domain.Model;
import org.aspectj.lang.ProceedingJoinPoint;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Date;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class SurveyAspectTest {

    private static final long DAY = 24L * 60 * 60 * 1000;

    @Mock
    private ModelService modelService;
    @Mock
    private SurveyService surveyService;
    @Mock
    private PermissionService permissionService;
    @Mock
    private StakeholderService stakeholderService;
    @Mock
    private SurveyAnswerCrudService surveyAnswerService;
    @Mock
    private EmailSurveyService emailSurveyService;
    @Mock
    private SurveySettingsService surveySettingsService;
    @Mock
    private ProceedingJoinPoint pjp;

    private SurveyAspect aspect;

    @BeforeEach
    void setUp() {
        aspect = new SurveyAspect(modelService, surveyService, permissionService, stakeholderService,
                surveyAnswerService, emailSurveyService, surveySettingsService);
    }

    @Test
    void reopeningNotifiesWhenTheSurveyTypeHasNoSettings() throws Throwable {
        Model existing = survey(false, null);
        Model updated = survey(true, null);
        when(modelService.get("m-1")).thenReturn(existing);
        when(pjp.proceed()).thenReturn(updated);
        when(surveySettingsService.findByType("country")).thenReturn(Optional.empty());

        assertSame(updated, aspect.managePermissionsWhenActivatingDeactivatingSurvey(pjp, "m-1", updated));

        verify(emailSurveyService).notifyReopened("m-1");
    }

    @Test
    void deadlineChangeNotifiesWhenTheSurveyTypeHasNoSettings() throws Throwable {
        Date newDeadline = new Date(System.currentTimeMillis() + 10 * DAY);
        Model existing = survey(true, new Date(System.currentTimeMillis() + 5 * DAY));
        Model updated = survey(true, newDeadline);
        when(modelService.get("m-1")).thenReturn(existing);
        when(pjp.proceed()).thenReturn(updated);
        when(surveySettingsService.findByType("country")).thenReturn(Optional.empty());

        assertSame(updated, aspect.managePermissionsWhenActivatingDeactivatingSurvey(pjp, "m-1", updated));

        verify(emailSurveyService).notifyDeadlineChange("m-1", newDeadline);
    }

    @Test
    void disabledSettingsSuppressTheNotifications() throws Throwable {
        Model existing = survey(false, new Date(System.currentTimeMillis() + 5 * DAY));
        Model updated = survey(true, new Date(System.currentTimeMillis() + 10 * DAY));
        SurveySettings settings = new SurveySettings();
        settings.setNotifyOnReopened(false);
        settings.setNotifyOnDeadlineChange(false);
        when(modelService.get("m-1")).thenReturn(existing);
        when(pjp.proceed()).thenReturn(updated);
        when(surveySettingsService.findByType("country")).thenReturn(Optional.of(settings));

        aspect.managePermissionsWhenActivatingDeactivatingSurvey(pjp, "m-1", updated);

        verify(emailSurveyService, never()).notifyReopened(anyString());
        verify(emailSurveyService, never()).notifyDeadlineChange(anyString(), any());
    }

    @Test
    void aFailingSettingsLookupDoesNotFailTheAlreadySavedUpdate() throws Throwable {
        Model existing = survey(false, new Date(System.currentTimeMillis() + 5 * DAY));
        Model updated = survey(true, new Date(System.currentTimeMillis() + 10 * DAY));
        when(modelService.get("m-1")).thenReturn(existing);
        when(pjp.proceed()).thenReturn(updated);
        when(surveySettingsService.findByType("country")).thenThrow(new RuntimeException("registry down"));

        assertSame(updated, aspect.managePermissionsWhenActivatingDeactivatingSurvey(pjp, "m-1", updated));

        verifyNoInteractions(emailSurveyService);
    }

    private static Model survey(boolean active, Date submissionCloseAt) {
        Model model = new Model();
        model.setType("country");
        model.setActive(active);
        model.setSubmissionStartAt(new Date(System.currentTimeMillis() - DAY));
        model.setSubmissionCloseAt(submissionCloseAt);
        return model;
    }
}
