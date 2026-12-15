package eu.openaire.observatory.permissions;

import eu.openaire.observatory.service.UserPseudonymizer;
import gr.uoa.di.madgik.authorization.domain.Permission;
import gr.uoa.di.madgik.authorization.repository.PermissionRepository;
import gr.uoa.di.madgik.authorization.service.Authorization;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AuthorizationServiceBridgeTest {

    @Mock
    private Authorization authorization;
    @Mock
    private PermissionRepository permissionRepository;
    @Mock
    private UserPseudonymizer userPseudonymizer;

    private AuthorizationServiceBridge service;

    @BeforeEach
    void setUp() {
        service = new AuthorizationServiceBridge(authorization, permissionRepository, userPseudonymizer);
    }

    @Test
    void addPermissionsCreatesOnlyMissingPermissions() {
        when(permissionRepository.existsBySubjectAndActionAndObjectAndSubjectGroup("user-1", "read", "res-1", "group-1")).thenReturn(false);
        when(permissionRepository.existsBySubjectAndActionAndObjectAndSubjectGroup("user-1", "write", "res-1", "group-1")).thenReturn(true);

        Set<Permission> created = service.addPermissions(
                List.of("user-1"),
                List.of("read", "write"),
                List.of("res-1"),
                "group-1"
        );

        assertEquals(1, created.size());
        Permission permission = created.iterator().next();
        assertEquals("user-1", permission.getSubject());
        assertEquals("read", permission.getAction());
        assertEquals("res-1", permission.getObject());
        verify(permissionRepository).saveAll(created);
    }

    @Test
    void removePermissionsWithGroupDeletesEveryMatchingPermission() {
        when(permissionRepository.findAllBySubjectAndActionAndObjectAndSubjectGroup("user-1", "read", "res-1", "group-1"))
                .thenReturn(Set.of(new Permission("user-1", "read", "res-1", "group-1")));
        when(permissionRepository.findAllBySubjectAndActionAndObjectAndSubjectGroup("user-1", "read", "res-2", "group-1"))
                .thenReturn(Set.of(new Permission("user-1", "read", "res-2", "group-1")));

        service.removePermissions(List.of("user-1"), List.of("read"), List.of("res-1", "res-2"), "group-1");

        verify(permissionRepository, times(2)).delete(any(Permission.class));
    }

    @Test
    void removePermissionsWithoutGroupReturnsTheNumberOfDeletedPermissions() {
        when(permissionRepository.findAllBySubjectAndActionAndObject("user-1", "write", "res-1")).thenReturn(Set.of(
                new Permission("user-1", "write", "res-1", "group-1"),
                new Permission("user-1", "write", "res-1", "group-2")));
        when(permissionRepository.findAllBySubjectAndActionAndObject("user-1", "manage", "res-1")).thenReturn(Set.of());

        assertEquals(2, service.removePermissions(List.of("user-1"), List.of("write", "manage"), List.of("res-1")));

        verify(permissionRepository, times(2)).delete(any(Permission.class));
    }

    @Test
    void addPermissionsAddsAPermissionHeldThroughAnotherGroup() {
        lenient().when(permissionRepository.existsBySubjectAndActionAndObjectAndSubjectGroup("user-1", "read", "res-1", "group-1")).thenReturn(true);

        Set<Permission> created = service.addPermissions(List.of("user-1"), List.of("read"), List.of("res-1"), "group-2");

        assertEquals(1, created.size());
        assertEquals("group-2", created.iterator().next().getSubjectGroup());
    }

    @Test
    void removeGroupDeletesEveryPermissionOfTheGroup() {
        List<Permission> read = List.of(
                new Permission("user-1", "read", "res-1", "group-1"),
                new Permission("user-2", "read", "res-2", "group-1"));
        List<Permission> write = List.of(new Permission("user-1", "write", "res-1", "group-1"));
        when(permissionRepository.findByActionAndSubjectGroup("read", "group-1")).thenReturn(read);
        when(permissionRepository.findByActionAndSubjectGroup("write", "group-1")).thenReturn(write);
        when(permissionRepository.findByActionAndSubjectGroup("manage", "group-1")).thenReturn(List.of());

        assertEquals(3, service.removeGroup("group-1"));

        verify(permissionRepository).deleteAll(read);
        verify(permissionRepository).deleteAll(write);
    }

    @Test
    void removeResourceDeletesThePermissionsOfEveryGroup() {
        List<Permission> stored = List.of(
                new Permission("user-1", "read", "res-1", "group-1"),
                new Permission("user-2", "write", "res-1", "group-2"));
        when(permissionRepository.findByObject("res-1")).thenReturn(stored);

        service.removeResource("res-1");

        verify(permissionRepository).deleteAll(stored);
    }

    @Test
    void removeActionDeletesEveryPermissionForTheAction() {
        List<Permission> stored = List.of(
                new Permission("user-1", "publish", "res-1", "group-1"),
                new Permission("user-2", "publish", "res-2", "group-1"));
        when(permissionRepository.findByAction("publish")).thenReturn(stored);

        assertEquals(2, service.removeAction("publish"));

        verify(permissionRepository).deleteAll(stored);
    }

    @Test
    void getResourcePermissionsMapsEveryRequestedId() {
        when(authorization.whatCan("user-1", "res-1")).thenReturn(Set.of(
                new Permission("user-1", "read", "res-1", null),
                new Permission("user-1", "write", "res-1", null)
        ));
        when(authorization.whatCan("user-1", "res-2")).thenReturn(Set.of(
                new Permission("user-1", "read", "res-2", null)
        ));

        var permissions = service.getResourcePermissions("user-1", List.of("res-1", "res-2"));

        assertEquals(2, permissions.size());
        assertEquals(Set.of("read", "write"), permissions.get(0).getPermissions());
        assertEquals(Set.of("read"), permissions.get(1).getPermissions());
    }
}
