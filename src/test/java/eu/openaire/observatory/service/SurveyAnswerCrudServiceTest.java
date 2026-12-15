package eu.openaire.observatory.service;
import eu.openaire.observatory.domain.SurveyAnswer;
import eu.openaire.observatory.domain.SurveyAnswerRevisionsAggregation;
import gr.uoa.di.madgik.catalogue.service.ModelResponseValidator;
import gr.uoa.di.madgik.catalogue.service.id.IdGenerator;
import gr.uoa.di.madgik.registry.domain.FacetFilter;
import gr.uoa.di.madgik.registry.domain.Paging;
import gr.uoa.di.madgik.registry.domain.Resource;
import gr.uoa.di.madgik.registry.domain.ResourceType;
import gr.uoa.di.madgik.registry.exception.ResourceNotFoundException;
import gr.uoa.di.madgik.registry.service.*;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.json.simple.JSONObject;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class SurveyAnswerCrudServiceTest {

    @Mock
    private ResourceTypeService resourceTypeService;
    @Mock
    private ResourceService resourceService;
    @Mock
    private SearchService searchService;
    @Mock
    private VersionService versionService;
    @Mock
    private ParserService parserService;
    @Mock
    private IdGenerator<String> idGenerator;
    @Mock
    private CacheService<String, SurveyAnswerRevisionsAggregation> cacheService;
    @Mock
    private ModelResponseValidator validator;

    private final SurveyAnswerLocks surveyAnswerLocks = new SurveyAnswerLocks();
    private SurveyAnswerCrudService service;

    @BeforeEach
    void setUp() {
        service = spy(new SurveyAnswerCrudService(
                resourceTypeService,
                resourceService,
                searchService,
                versionService,
                parserService,
                idGenerator,
                cacheService,
                validator,
                surveyAnswerLocks
        ));
        service.setBrowseByMap(Map.of("survey_answer", List.of()));
        ReflectionTestUtils.setField(service, "labelsMap", Map.of("survey_answer", Map.of()));
    }

    @Test
    void addRejectsDuplicateAnswerPerSurveyAndStakeholder() {
        SurveyAnswer duplicate = createSurveyAnswer("survey-1", "stakeholder-1", "sa-1");
        Resource existingResource = new Resource();
        existingResource.setResourceTypeName("survey_answer");
        Paging<Resource> paging = new Paging<>();
        paging.setResults(List.of(existingResource));

        when(searchService.search(any(FacetFilter.class))).thenReturn(paging);
        when(resourceTypeService.getResourceType("survey_answer")).thenReturn(surveyAnswerResourceType());
        when(parserService.deserialize(existingResource, SurveyAnswer.class)).thenReturn(duplicate);

        assertThrows(ServiceException.class, () -> service.add(duplicate));
    }

    @Test
    void getReturnsCachedSurveyAnswerWhenPresent() {
        SurveyAnswer cachedAnswer = createSurveyAnswer("survey-1", "stakeholder-1", "sa-1");
        SurveyAnswerRevisionsAggregation cached = new SurveyAnswerRevisionsAggregation(cachedAnswer);
        when(cacheService.fetch("sa-1")).thenReturn(cached);

        SurveyAnswer result = service.get("sa-1");

        assertSame(cachedAnswer, result);
        verify(cacheService).fetch("sa-1");
    }

    @Test
    void getWithFilterReturnsTheDraftAndLooksItUpOnce() {
        Resource resource = new Resource();
        resource.setId("sa-1");
        resource.setResourceTypeName("survey_answer");
        Paging<Resource> paging = new Paging<>();
        paging.setResults(List.of(resource));
        SurveyAnswer draft = createSurveyAnswer("survey-1", "stakeholder-1", "sa-1");
        when(searchService.search(any(FacetFilter.class))).thenReturn(paging);
        when(resourceTypeService.getResourceType("survey_answer")).thenReturn(surveyAnswerResourceType());
        when(parserService.deserialize(resource, SurveyAnswer.class))
                .thenReturn(createSurveyAnswer("survey-1", "stakeholder-1", "sa-1"));
        when(cacheService.fetch("sa-1")).thenReturn(new SurveyAnswerRevisionsAggregation(draft));

        Set<SurveyAnswer> results = service.getWithFilter("surveyId", "survey-1");

        assertEquals(1, results.size());
        assertSame(draft, results.iterator().next());
        verify(cacheService, times(1)).fetch("sa-1");
    }

    @Test
    void updateRemovesCacheAndPersistsResourceOnce() throws ResourceNotFoundException {
        SurveyAnswer incoming = createSurveyAnswer("survey-1", "stakeholder-1", "sa-1");
        ResourceType resourceType = surveyAnswerResourceType();
        Resource resource = new Resource();
        resource.setId("sa-1");

        when(resourceTypeService.getResourceType("survey_answer")).thenReturn(resourceType);
        when(searchService.searchFields(eq("survey_answer"), any(SearchService.KeyValue[].class))).thenReturn(resource);
        when(parserService.serialize(any(SurveyAnswer.class), any(ParserService.ParserServiceTypes.class))).thenReturn("{}");

        SurveyAnswer result = service.update("sa-1", incoming);

        assertSame(incoming, result);
        verify(resourceService, times(1)).updateResource(resource);
        verify(cacheService).remove("sa-1");
    }

    @Test
    void autoSaveCachePersistsStaleEntriesAndSkipsFailingOnes() throws ResourceNotFoundException {
        SurveyAnswer staleAnswer = createSurveyAnswer("survey-1", "stakeholder-1", "sa-1");
        SurveyAnswerRevisionsAggregation stale = new SurveyAnswerRevisionsAggregation(staleAnswer);
        stale.getCreated().setTime(System.currentTimeMillis() - 700_000L);

        when(cacheService.fetchKeys("sa-*")).thenReturn(Set.of("sa-1", "sa-2"));
        when(cacheService.fetch("sa-1")).thenReturn(stale);
        when(cacheService.fetch("sa-2")).thenThrow(new RuntimeException("broken"));
        staleAnswer.getAnswer().put("question", "edited");
        doReturn(createSurveyAnswer("survey-1", "stakeholder-1", "sa-1")).when(service).getPersisted("sa-1");
        doReturn(staleAnswer).when(service).update("sa-1", staleAnswer);

        service.autoSaveCache();

        verify(service).update("sa-1", staleAnswer);
        verify(cacheService).fetch("sa-2");
    }

    @Test
    void autoSaveCacheDiscardsStaleEntryWhoseAnswerIsUnchanged() throws ResourceNotFoundException {
        SurveyAnswer draft = createSurveyAnswer("survey-1", "stakeholder-1", "sa-1");
        draft.getAnswer().put("question", "same");
        SurveyAnswerRevisionsAggregation stale = new SurveyAnswerRevisionsAggregation(draft);
        stale.getCreated().setTime(System.currentTimeMillis() - 700_000L);
        SurveyAnswer persisted = createSurveyAnswer("survey-1", "stakeholder-1", "sa-1");
        persisted.getAnswer().put("question", "same");

        when(cacheService.fetchKeys("sa-*")).thenReturn(Set.of("sa-1"));
        when(cacheService.fetch("sa-1")).thenReturn(stale);
        doReturn(persisted).when(service).getPersisted("sa-1");

        service.autoSaveCache();

        verify(service, never()).update(anyString(), any(SurveyAnswer.class));
        verify(cacheService).remove("sa-1");
    }

    @Test
    void autosaveWaitsBeforeReadingDraftAndUsesChangesMadeWhileWaiting() throws Exception {
        var latest = new SurveyAnswerRevisionsAggregation(createSurveyAnswer("survey-1", "stakeholder-1", "sa-1"));
        latest.getCreated().setTime(System.currentTimeMillis() - 700_000);
        var scanned = new CountDownLatch(1);
        when(cacheService.fetchKeys("sa-*")).thenAnswer(i -> {
            scanned.countDown();
            return Set.of(RedisCacheService.PREFIX + "sa-1");
        });
        when(cacheService.fetch(RedisCacheService.PREFIX + "sa-1")).thenReturn(latest);
        doReturn(createSurveyAnswer("survey-1", "stakeholder-1", "sa-1")).when(service).getPersisted("sa-1");
        doAnswer(i -> {
            assertEquals("edit during cleanup", latest.getSurveyAnswer().getAnswer().get("pending"));
            return latest.getSurveyAnswer();
        }).when(service).update("sa-1", latest.getSurveyAnswer());
        var executor = Executors.newSingleThreadExecutor();
        Future<?> autosave;
        try {
            try (var ignored = surveyAnswerLocks.acquire("sa-1")) {
                autosave = executor.submit(() -> service.autoSaveCache());
                assertTrue(scanned.await(5, TimeUnit.SECONDS));
                assertThrows(TimeoutException.class,
                        () -> autosave.get(100, TimeUnit.MILLISECONDS));
                verify(cacheService, never()).fetch(anyString());
                latest.getSurveyAnswer().getAnswer().put("pending", "edit during cleanup");
            }
            autosave.get(5, TimeUnit.SECONDS);
            verify(service).update("sa-1", latest.getSurveyAnswer());
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void saveScrubbedPersistsOnlyStoredAnswerWithoutTouchingDraft() {
        SurveyAnswer persisted = createSurveyAnswer("survey-1", "stakeholder-1", "sa-1");
        Resource resource = new Resource();
        resource.setId("sa-1");
        when(resourceTypeService.getResourceType("survey_answer")).thenReturn(surveyAnswerResourceType());
        when(searchService.searchFields(eq("survey_answer"), any(SearchService.KeyValue[].class))).thenReturn(resource);
        when(parserService.serialize(any(SurveyAnswer.class), any(ParserService.ParserServiceTypes.class))).thenReturn("{}");

        assertSame(persisted, service.saveScrubbed("sa-1", persisted));

        verify(resourceService).updateResource(resource);
        verifyNoInteractions(cacheService);
    }

    private ResourceType surveyAnswerResourceType() {
        ResourceType resourceType = new ResourceType();
        resourceType.setName("survey_answer");
        resourceType.setPayloadType("json");
        resourceType.setProperties(Map.of("class", SurveyAnswer.class.getName()));
        return resourceType;
    }

    private SurveyAnswer createSurveyAnswer(String surveyId, String stakeholderId, String id) {
        SurveyAnswer surveyAnswer = new SurveyAnswer();
        surveyAnswer.setId(id);
        surveyAnswer.setSurveyId(surveyId);
        surveyAnswer.setStakeholderId(stakeholderId);
        surveyAnswer.setAnswer(new JSONObject());
        surveyAnswer.getMetadata().setCreationDate(new Date());
        surveyAnswer.getMetadata().setModificationDate(new Date());
        return surveyAnswer;
    }
}
