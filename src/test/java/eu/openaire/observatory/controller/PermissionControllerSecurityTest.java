package eu.openaire.observatory.controller;

import eu.openaire.observatory.configuration.security.MethodSecurityConfig;
import eu.openaire.observatory.configuration.security.MethodSecurityExpressions;
import eu.openaire.observatory.dto.PermissionChanges;
import eu.openaire.observatory.permissions.PermissionService;
import eu.openaire.observatory.service.AdministratorService;
import eu.openaire.observatory.service.CoordinatorService;
import eu.openaire.observatory.service.SecurityService;
import eu.openaire.observatory.service.StakeholderService;
import eu.openaire.observatory.service.UserPseudonymizer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.context.SecurityContextHolder;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class PermissionControllerSecurityTest {

    private final PermissionService permissionService = mock(PermissionService.class);
    private final CoordinatorService coordinatorService = mock(CoordinatorService.class);
    private final AdministratorService administratorService = mock(AdministratorService.class);
    private final StakeholderService stakeholderService = mock(StakeholderService.class);
    private AnnotationConfigApplicationContext context;
    private PermissionController controller;

    @BeforeEach
    void setUp() {
        context = new AnnotationConfigApplicationContext();
        context.register(MethodSecurityConfig.class);
        context.registerBean(MethodSecurityExpressions.class, () -> mock(MethodSecurityExpressions.class));
        context.registerBean(SecurityService.class, () -> mock(SecurityService.class));
        context.registerBean(UserPseudonymizer.class, () -> mock(UserPseudonymizer.class));
        context.registerBean(PermissionController.class,
                () -> new PermissionController(permissionService, stakeholderService, coordinatorService, administratorService));
        context.refresh();
        controller = context.getBean(PermissionController.class);
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
        context.close();
    }

    private static void authenticate(String... authorities) {
        SecurityContextHolder.getContext().setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                "user@example.org", "token", AuthorityUtils.createAuthorityList(authorities)));
    }

    @Test
    void repairingPermissionsIsDeniedToNonAdmins() {
        authenticate("COORDINATOR");

        assertThrows(AccessDeniedException.class, () -> controller.repairPermissions());
        verifyNoInteractions(permissionService, stakeholderService, coordinatorService, administratorService);
    }

    @Test
    void repairingPermissionsReturnsTheTotalChanges() {
        authenticate("ADMIN");
        when(permissionService.removeAction("publish")).thenReturn(5);
        when(stakeholderService.updateAllPermissions()).thenReturn(new PermissionChanges(3, 2));
        when(coordinatorService.updateAllPermissions()).thenReturn(new PermissionChanges(1, 0));
        when(administratorService.updateAllPermissions()).thenReturn(new PermissionChanges(1, 0));

        assertEquals(new PermissionChanges(5, 7), controller.repairPermissions().getBody());
    }
}
