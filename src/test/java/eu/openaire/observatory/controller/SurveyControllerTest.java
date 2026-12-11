package eu.openaire.observatory.controller;

import eu.openaire.observatory.domain.Administrator;
import eu.openaire.observatory.domain.Coordinator;
import eu.openaire.observatory.domain.Stakeholder;
import eu.openaire.observatory.domain.SurveyAnswer;
import eu.openaire.observatory.dto.SurveyPatch;
import eu.openaire.observatory.service.AdministratorService;
import eu.openaire.observatory.service.CoordinatorService;
import eu.openaire.observatory.service.CrudService;
import eu.openaire.observatory.service.StakeholderService;
import eu.openaire.observatory.service.SurveyService;
import gr.uoa.di.madgik.catalogue.controller.FormsController;
import gr.uoa.di.madgik.registry.domain.FacetFilter;
import gr.uoa.di.madgik.registry.exception.ResourceException;
import gr.uoa.di.madgik.registry.exception.ResourceNotFoundException;
import gr.uoa.di.madgik.catalogue.ui.domain.Model;
import gr.uoa.di.madgik.catalogue.ui.domain.ModelConfiguration;
import gr.uoa.di.madgik.catalogue.ui.domain.Section;
import gr.uoa.di.madgik.catalogue.ui.domain.Series;
import gr.uoa.di.madgik.registry.domain.Browsing;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;

import java.time.Instant;
import java.util.Date;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class SurveyControllerTest {

    private SurveyService surveyService;
    private StakeholderService stakeholderService;
    private CoordinatorService coordinatorService;
    private AdministratorService administratorService;
    private SurveyController controller;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        surveyService = mock(SurveyService.class);
        stakeholderService = mock(StakeholderService.class);
        coordinatorService = mock(CoordinatorService.class);
        administratorService = mock(AdministratorService.class);
        controller = new SurveyController(mock(FormsController.class), mock(CrudService.class), surveyService,
                stakeholderService, coordinatorService, administratorService);
    }

    @Test
    void getSurveyInfo_blankGroupId_isBadRequest() {
        ResourceException ex = assertThrows(ResourceException.class, () -> controller.getSurveyInfo(" ", null, true, params(" ")));

        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatus());
        assertEquals("groupId is missing", ex.getMessage());
        verifyNoInteractions(surveyService);
    }

    @Test
    void getSurveyInfo_unknownPrefix_isNotFound() {
        assertNoSuchGroup("xyz-1");
    }

    @Test
    void getSurveyInfo_missingGroups_areNotFound() {
        when(stakeholderService.get("sh-1")).thenThrow(new ResourceNotFoundException("missing"));
        when(coordinatorService.get("co-1")).thenThrow(new ResourceNotFoundException("missing"));
        when(administratorService.get("admin-1")).thenThrow(new ResourceNotFoundException("missing"));

        assertNoSuchGroup("sh-1");
        assertNoSuchGroup("co-1");
        assertNoSuchGroup("admin-1");
    }

    @Test
    void getSurveyInfo_existingGroup_filtersByItsType() {
        Stakeholder stakeholder = new Stakeholder();
        stakeholder.setType("eosc-sb");
        when(stakeholderService.get("sh-1")).thenReturn(stakeholder);
        Coordinator coordinator = new Coordinator();
        coordinator.setType("country");
        when(coordinatorService.get("co-1")).thenReturn(coordinator);
        Administrator administrator = new Administrator();
        administrator.setType("eosc-sb");
        when(administratorService.get("admin-1")).thenReturn(administrator);

        assertEquals("eosc-sb", requestedType("sh-1"));
        assertEquals("country", requestedType("co-1"));
        assertEquals("eosc-sb", requestedType("admin-1"));
    }

    @Test
    void getSurveyInfo_groupWithoutType_isServerError() {
        when(administratorService.get("admin-1")).thenReturn(new Administrator());

        ResourceException ex = assertThrows(ResourceException.class, () -> controller.getSurveyInfo("admin-1", null, true, params("admin-1")));

        assertEquals(HttpStatus.INTERNAL_SERVER_ERROR, ex.getStatus());
        assertEquals("group has no type", ex.getMessage());
        verifyNoInteractions(surveyService);
    }

    @Test
    void getSurveyInfo_groupIdIsNotPassedAsFilter() {
        Stakeholder stakeholder = new Stakeholder();
        stakeholder.setType("eosc-sb");
        when(stakeholderService.get("sh-1")).thenReturn(stakeholder);

        controller.getSurveyInfo("sh-1", null, true, params("sh-1"));

        ArgumentCaptor<FacetFilter> filter = ArgumentCaptor.forClass(FacetFilter.class);
        verify(surveyService).browseSurveyAnswersInfo(filter.capture());
        assertFalse(filter.getValue().getFilter().containsKey("groupId"));
    }

    @Test
    void getSurveyInfo_withoutFacets_isNotPassedAsFilter() {
        Stakeholder stakeholder = new Stakeholder();
        stakeholder.setType("eosc-sb");
        when(stakeholderService.get("sh-1")).thenReturn(stakeholder);
        MultiValueMap<String, Object> params = params("sh-1");
        params.add("facets", "false");

        controller.getSurveyInfo("sh-1", null, false, params);

        ArgumentCaptor<FacetFilter> filter = ArgumentCaptor.forClass(FacetFilter.class);
        verify(surveyService).browseSurveyAnswersInfo(filter.capture(), eq(false));
        assertFalse(filter.getValue().getFilter().containsKey("facets"));
        verifyNoMoreInteractions(surveyService);
    }

    @Test
    void surveys_summaryLeavesOutSections() throws Exception {
        when(surveyService.getByStakeholder(any(), eq("sh-1"))).thenReturn(surveys());

        mockMvc().perform(get("/surveys").param("stakeholderId", "sh-1").param("summary", "true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.results[0].id").value("m-1"))
                .andExpect(jsonPath("$.results[0].configuration.prefillable").value(true))
                .andExpect(jsonPath("$.results[0].active").value(true))
                .andExpect(jsonPath("$.results[0].series.name").value("Series"))
                .andExpect(jsonPath("$.results[0].sections").doesNotExist());

        assertFalse(requestedSurveyFilter().getFilter().containsKey("summary"));
    }

    @Test
    void surveys_defaultKeepsSections() throws Exception {
        when(surveyService.getByStakeholder(any(), eq("sh-1"))).thenReturn(surveys());

        mockMvc().perform(get("/surveys").param("stakeholderId", "sh-1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.results[0].sections[0].name").value("Section"));
    }

    @Test
    void surveys_summaryFalseKeepsSectionsAndIsNotPassedAsFilter() throws Exception {
        when(surveyService.getByStakeholder(any(), eq("sh-1"))).thenReturn(surveys());

        mockMvc().perform(get("/surveys").param("stakeholderId", "sh-1").param("summary", "false"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.results[0].sections[0].name").value("Section"));

        assertFalse(requestedSurveyFilter().getFilter().containsKey("summary"));
    }

    @Test
    void patchSurvey_changesOnlyTheGivenFields() throws Exception {
        assertPatched("{\"active\": true}", true, new Date(1000), new Date(2000));
        assertPatched("{\"submissionStartAt\": \"2026-02-04\", \"submissionCloseAt\": null}",
                false, Date.from(Instant.parse("2026-02-04T00:00:00Z")), null);
        assertPatched("{\"active\": null, \"name\": \"other\"}", false, new Date(1000), new Date(2000));
    }

    private void assertPatched(String body, boolean active, Date start, Date close) throws Exception {
        Model survey = new Model();
        survey.setName("Survey");
        survey.setSubmissionStartAt(new Date(1000));
        survey.setSubmissionCloseAt(new Date(2000));
        clearInvocations(surveyService);

        when(surveyService.patchSurvey(eq("m-1"), any(), any())).thenReturn(survey);
        mockMvc().perform(patch("/surveys/m-1").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Survey"))
                .andExpect(jsonPath("$.sections").doesNotExist());

        ArgumentCaptor<SurveyPatch> patch = ArgumentCaptor.forClass(SurveyPatch.class);
        verify(surveyService).patchSurvey(eq("m-1"), patch.capture(), any());
        patch.getValue().applyTo(survey);
        assertEquals("Survey", survey.getName());
        assertEquals(active, survey.isActive());
        assertEquals(start, survey.getSubmissionStartAt());
        assertEquals(close, survey.getSubmissionCloseAt());
    }

    private MockMvc mockMvc() {
        return MockMvcBuilders.standaloneSetup(controller).build();
    }

    private FacetFilter requestedSurveyFilter() {
        ArgumentCaptor<FacetFilter> filter = ArgumentCaptor.forClass(FacetFilter.class);
        verify(surveyService).getByStakeholder(filter.capture(), eq("sh-1"));
        return filter.getValue();
    }

    private static Browsing<Model> surveys() {
        Section section = new Section();
        section.setName("Section");
        Series series = new Series();
        series.setName("Series");
        Model survey = new Model();
        survey.setId("m-1");
        survey.setActive(true);
        survey.setSeries(series);
        survey.setConfiguration(new ModelConfiguration().setPrefillable(true));
        survey.setSections(List.of(section));
        Browsing<Model> surveys = new Browsing<>();
        surveys.setTotal(1);
        surveys.setResults(List.of(survey));
        return surveys;
    }

    private void assertNoSuchGroup(String groupId) {
        ResourceException ex = assertThrows(ResourceException.class, () -> controller.getSurveyInfo(groupId, null, true, params(groupId)));

        assertEquals(HttpStatus.NOT_FOUND, ex.getStatus());
        assertEquals("no such groupId", ex.getMessage());
        verifyNoInteractions(surveyService);
    }

    private Object requestedType(String groupId) {
        clearInvocations(surveyService);
        controller.getSurveyInfo(groupId, null, true, params(groupId));

        ArgumentCaptor<FacetFilter> filter = ArgumentCaptor.forClass(FacetFilter.class);
        verify(surveyService).browseSurveyAnswersInfo(filter.capture());
        return filter.getValue().getFilter().get("type");
    }

    private static MultiValueMap<String, Object> params(String groupId) {
        MultiValueMap<String, Object> params = new LinkedMultiValueMap<>();
        params.add("groupId", groupId);
        return params;
    }
}
