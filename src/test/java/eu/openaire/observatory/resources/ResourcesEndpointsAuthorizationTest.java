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

package eu.openaire.observatory.resources;

import eu.openaire.observatory.configuration.security.MethodSecurityConfig;
import eu.openaire.observatory.configuration.security.MethodSecurityExpressions;
import eu.openaire.observatory.resources.analyzer.DocumentAnalyzerController;
import eu.openaire.observatory.resources.analyzer.SurveyAnswerDocumentAnalyzer;
import eu.openaire.observatory.service.SecurityService;
import eu.openaire.observatory.service.UserPseudonymizer;
import gr.uoa.di.madgik.catalogue.service.GenericResourceService;
import gr.uoa.di.madgik.registry.domain.FacetFilter;
import gr.uoa.di.madgik.registry.service.ResourceService;
import gr.uoa.di.madgik.registry.service.ResourceTypeService;
import gr.uoa.di.madgik.registry.domain.Browsing;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.context.SecurityContextHolder;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ResourcesEndpointsAuthorizationTest {

    private AnnotationConfigApplicationContext context;
    private MethodSecurityExpressions expressions;
    private ResourcesController resourcesController;
    private DocumentAnalyzerController analyzerController;

    @BeforeEach
    void setUp() {
        expressions = mock(MethodSecurityExpressions.class);
        GenericResourceService genericResourceService = mock(GenericResourceService.class);
        doReturn(mock(Browsing.class)).when(genericResourceService).getResults(any(FacetFilter.class));
        SurveyAnswerDocumentAnalyzer analyzer = mock(SurveyAnswerDocumentAnalyzer.class);

        context = new AnnotationConfigApplicationContext();
        context.register(MethodSecurityConfig.class);
        context.registerBean(MethodSecurityExpressions.class, () -> expressions);
        context.registerBean(SecurityService.class, () -> mock(SecurityService.class));
        context.registerBean(UserPseudonymizer.class, () -> mock(UserPseudonymizer.class));
        context.registerBean(ResourceService.class, () -> mock(ResourceService.class));
        context.registerBean(ResourceTypeService.class, () -> mock(ResourceTypeService.class));
        context.registerBean(ResourcesController.class, () -> new ResourcesController(genericResourceService,
                mock(ResourcesService.class), mock(DocumentsCsvConverter.class)));
        context.registerBean(DocumentAnalyzerController.class, () -> new DocumentAnalyzerController(analyzer));
        context.refresh();
        resourcesController = context.getBean(ResourcesController.class);
        analyzerController = context.getBean(DocumentAnalyzerController.class);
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
    void documentsCsvNeedsAnEoscSbAdministrator() {
        authenticate();
        when(expressions.isAdministratorOfType("eosc-sb")).thenReturn(false);
        assertThrows(AccessDeniedException.class, () -> resourcesController.getCSV(mock(HttpServletResponse.class)));

        when(expressions.isAdministratorOfType("eosc-sb")).thenReturn(true);
        assertDoesNotThrow(() -> resourcesController.getCSV(mock(HttpServletResponse.class)));
    }

    @Test
    void extractUrlsNeedsAdmin() {
        authenticate();
        assertThrows(AccessDeniedException.class, () -> analyzerController.extractUrlsFromAnswer("sa-1"));

        authenticate("ADMIN");
        assertDoesNotThrow(() -> analyzerController.extractUrlsFromAnswer("sa-1"));
    }
}
