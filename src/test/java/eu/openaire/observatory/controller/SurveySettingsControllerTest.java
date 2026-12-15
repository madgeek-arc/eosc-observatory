package eu.openaire.observatory.controller;

import eu.openaire.observatory.domain.SurveySettings;
import eu.openaire.observatory.service.SurveySettingsService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class SurveySettingsControllerTest {

    @Mock
    private SurveySettingsService surveySettingsService;

    @InjectMocks
    private SurveySettingsController controller;

    @Test
    void getByTypeReturnsTheDefaultsWhenNothingIsSaved() {
        when(surveySettingsService.findByType("country")).thenReturn(Optional.empty());

        ResponseEntity<SurveySettings> response = controller.getByType("country");

        assertEquals(HttpStatus.OK, response.getStatusCode());
        SurveySettings settings = response.getBody();
        assertNotNull(settings);
        assertNull(settings.getId());
        assertEquals("country", settings.getSurveyType());
        assertTrue(settings.isNotifyOnStart());
        assertTrue(settings.isNotifyOnEnd());
        assertTrue(settings.isNotifyOnDeadlineChange());
        assertTrue(settings.isNotifyOnDeadlineApproaching());
        assertTrue(settings.isNotifyOnDeadlineDay());
        assertTrue(settings.isNotifyOnReopened());
        assertTrue(settings.isNotifyOnValidation());
        assertEquals(7, settings.getDeadlineApproachingDays());
        verify(surveySettingsService, never()).add(any());
        verify(surveySettingsService, never()).upsert(any());
    }

    @Test
    void getByTypeReturnsTheSavedSettings() {
        SurveySettings saved = new SurveySettings().setSurveyType("country").setNotifyOnStart(false);
        when(surveySettingsService.findByType("country")).thenReturn(Optional.of(saved));

        assertSame(saved, controller.getByType("country").getBody());
    }
}
