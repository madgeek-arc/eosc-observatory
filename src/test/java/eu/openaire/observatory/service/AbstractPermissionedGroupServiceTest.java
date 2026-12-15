package eu.openaire.observatory.service;

import eu.openaire.observatory.domain.Administrator;
import eu.openaire.observatory.domain.SurveyAnswer;
import eu.openaire.observatory.dto.PermissionChanges;
import eu.openaire.observatory.permissions.AuthorizationServiceBridge;
import gr.uoa.di.madgik.authorization.domain.Permission;
import gr.uoa.di.madgik.authorization.repository.PermissionRepository;
import gr.uoa.di.madgik.authorization.service.Authorization;
import gr.uoa.di.madgik.catalogue.service.ModelResponseValidator;
import gr.uoa.di.madgik.registry.domain.Browsing;
import gr.uoa.di.madgik.registry.domain.FacetFilter;
import gr.uoa.di.madgik.registry.domain.Resource;
import gr.uoa.di.madgik.registry.domain.ResourceType;
import gr.uoa.di.madgik.registry.service.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.*;
import java.util.function.Predicate;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

class AbstractPermissionedGroupServiceTest {

    private static final String USER = "user@example.org";

    private final List<Permission> stored = new ArrayList<>();
    private final PermissionRepository repository = mock(PermissionRepository.class);
    private final ResourceTypeService resourceTypeService = mock(ResourceTypeService.class);
    private final SearchService searchService = mock(SearchService.class);
    private final ParserService parserService = mock(ParserService.class);
    @SuppressWarnings("unchecked")
    private final CrudService<SurveyAnswer> answers = mock(CrudService.class);
    private AdministratorServiceImpl service;

    @BeforeEach
    void setUp() {
        storePermissions();
        service = spy(new AdministratorServiceImpl(resourceTypeService, mock(ResourceService.class), searchService,
                mock(VersionService.class), parserService, mock(UserService.class), answers,
                new AuthorizationServiceBridge(mock(Authorization.class), repository, mock(UserPseudonymizer.class)),
                mock(ModelResponseValidator.class)));
        when(answers.getAll(any(FacetFilter.class))).thenAnswer(call -> {
            Object type = call.<FacetFilter>getArgument(0).getFilter().get("type");
            SurveyAnswer answer = new SurveyAnswer();
            answer.setId("sa-" + type);
            return browsing(List.of(answer));
        });
        ResourceType resourceType = new ResourceType();
        resourceType.setPayloadType("json");
        resourceType.setProperties(Map.of("class", Administrator.class.getName()));
        when(resourceTypeService.getResourceType(anyString())).thenReturn(resourceType);
        when(searchService.searchFields(anyString(), any(SearchService.KeyValue[].class))).thenReturn(new Resource());
        when(parserService.serialize(any(), any(ParserService.ParserServiceTypes.class))).thenReturn("{}");
        Administrator a = group("a");
        Administrator b = group("b");
        doReturn(a).when(service).get("admin-a");
        doReturn(b).when(service).get("admin-b");
        doReturn(browsing(List.of(a, b))).when(service).getAll(any());
    }

    @Test
    void leavingAGroupKeepsTheAccessGivenByAnother() {
        stored.add(new Permission(USER, "read", "sa-a", "admin-a"));
        stored.add(new Permission(USER, "read", "sa-b", "admin-b"));

        service.removeMember("admin-a", USER);

        assertEquals(Set.of("read sa-b admin-b"), storedPermissions());
    }

    @Test
    void leavingAGroupKeepsTheSharedKeyPermissionsOfOtherTypes() {
        stored.add(new Permission(USER, "read", "sa-a", "admin"));
        stored.add(new Permission(USER, "read", "sa-b", "admin"));

        service.removeMember("admin-a", USER);

        assertEquals(Set.of("read sa-b admin"), storedPermissions());
    }

    @Test
    void repairMovesTheSharedKeyPermissionsToTheGroups() {
        stored.add(new Permission(USER, "read", "sa-a", "admin"));
        stored.add(new Permission(USER, "read", "sa-b", "admin"));

        assertEquals(new PermissionChanges(2, 2), service.updateAllPermissions());

        assertEquals(Set.of("read sa-a admin-a", "read sa-b admin-b"), storedPermissions());
        assertEquals(new PermissionChanges(0, 0), service.updateAllPermissions());
    }

    @Test
    void deletingAGroupRemovesTheAccessItGave() {
        when(parserService.deserialize(any(Resource.class), any())).thenReturn(group("a"));
        stored.add(new Permission(USER, "read", "sa-a", "admin-a"));
        stored.add(new Permission(USER, "read", "sa-b", "admin-b"));

        service.delete("admin-a");

        assertEquals(Set.of("read sa-b admin-b"), storedPermissions());
    }

    private Set<String> storedPermissions() {
        return stored.stream()
                .map(p -> p.getAction() + " " + p.getObject() + " " + p.getSubjectGroup())
                .collect(Collectors.toSet());
    }

    private static Administrator group(String type) {
        Administrator group = new Administrator();
        group.setId("admin-" + type);
        group.setType(type);
        group.setMembers(Set.of(USER));
        return group;
    }

    private static <T> Browsing<T> browsing(List<T> results) {
        Browsing<T> browsing = new Browsing<>();
        browsing.setResults(results);
        return browsing;
    }

    /**
     * Backs the repository methods the permission service uses with {@link #stored}.
     */
    private void storePermissions() {
        when(repository.existsBySubjectAndActionAndObjectAndSubjectGroup(any(), any(), any(), any())).thenAnswer(c ->
                stored.stream().anyMatch(matches(c.getArgument(0), c.getArgument(1), c.getArgument(2), c.getArgument(3))));
        when(repository.findAllBySubjectAndActionAndObjectAndSubjectGroup(any(), any(), any(), any())).thenAnswer(c ->
                stored.stream().filter(matches(c.getArgument(0), c.getArgument(1), c.getArgument(2), c.getArgument(3))).collect(Collectors.toSet()));
        when(repository.findByActionAndSubjectGroup(any(), any())).thenAnswer(c ->
                stored.stream().filter(matches(null, c.getArgument(0), null, c.getArgument(1))).toList());
        when(repository.saveAll(any())).thenAnswer(c -> {
            c.<Iterable<Permission>>getArgument(0).forEach(stored::add);
            return c.getArgument(0);
        });
        doAnswer(c -> stored.remove(c.<Permission>getArgument(0))).when(repository).delete(any());
        doAnswer(c -> {
            c.<Iterable<Permission>>getArgument(0).forEach(stored::remove);
            return null;
        }).when(repository).deleteAll(any());
        doAnswer(c -> stored.removeIf(matches(c.getArgument(0), null, null, c.getArgument(1))))
                .when(repository).deleteAllBySubjectAndSubjectGroup(any(), any());
    }

    private static Predicate<Permission> matches(String subject, String action, String object, String group) {
        return p -> (subject == null || subject.equals(p.getSubject()))
                && (action == null || action.equals(p.getAction()))
                && (object == null || object.equals(p.getObject()))
                && group.equals(p.getSubjectGroup());
    }
}
