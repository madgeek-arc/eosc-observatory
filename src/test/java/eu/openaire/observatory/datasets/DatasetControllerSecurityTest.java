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

package eu.openaire.observatory.datasets;

import eu.openaire.observatory.datasets.ingest.custom.CustomIngestService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Configuration;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.context.SecurityContextHolder;

import java.io.IOException;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

class DatasetControllerSecurityTest {

    @Configuration
    @EnableMethodSecurity(proxyTargetClass = true)
    static class Config {
    }

    private AnnotationConfigApplicationContext context;
    private DatasetController controller;
    private DefaultDatasetService datasetService;
    private CustomIngestService ingestService;

    @BeforeEach
    void setUp() {
        datasetService = mock(DefaultDatasetService.class);
        ingestService = mock(CustomIngestService.class);
        context = new AnnotationConfigApplicationContext();
        context.register(Config.class);
        context.registerBean(DatasetController.class, () -> new DatasetController(datasetService, ingestService));
        context.refresh();
        controller = context.getBean(DatasetController.class);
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

    private static MockMultipartFile file() {
        return new MockMultipartFile("file", "data.csv", "text/csv", new byte[0]);
    }

    @Test
    void anonymousCannotImportOrDelete() throws IOException {
        SecurityContextHolder.getContext().setAuthentication(new AnonymousAuthenticationToken(
                "key", "anonymousUser", AuthorityUtils.createAuthorityList("ROLE_ANONYMOUS")));

        assertThrows(AccessDeniedException.class, () -> controller.importDataset(file()));
        assertThrows(AccessDeniedException.class, () -> controller.delete(1L));
        verify(ingestService, never()).ingest(any());
        verify(datasetService, never()).delete(anyLong());
    }

    @Test
    void unauthenticatedCallIsRejected() {
        assertThrows(AuthenticationCredentialsNotFoundException.class, () -> controller.delete(1L));
    }

    @Test
    void nonAdminCannotImportOrDelete() {
        authenticate();

        assertThrows(AccessDeniedException.class, () -> controller.importDataset(file()));
        assertThrows(AccessDeniedException.class, () -> controller.delete(1L));
    }

    @Test
    void adminCanImportAndDelete() throws IOException {
        authenticate("ADMIN");

        assertDoesNotThrow(() -> controller.importDataset(file()));
        assertDoesNotThrow(() -> controller.delete(1L));
        verify(ingestService).ingest(any());
        verify(datasetService).delete(1L);
    }

    @Test
    void readsStayPublic() {
        SecurityContextHolder.getContext().setAuthentication(new AnonymousAuthenticationToken(
                "key", "anonymousUser", AuthorityUtils.createAuthorityList("ROLE_ANONYMOUS")));

        assertDoesNotThrow(() -> controller.getAll(null, null, null, null, null, null));
        assertDoesNotThrow(() -> controller.getEntry(1L));
    }
}
