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

package eu.openaire.observatory.websockets;

import eu.openaire.observatory.service.SecurityService;
import eu.openaire.observatory.utils.OidcTestUtils;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SessionActivityControllerTest {

    private static final String ANSWER = "sa-1";

    private final SessionActivityService activityService = mock(SessionActivityService.class);
    private final SecurityService securityService = mock(SecurityService.class);
    private final SessionActivityController controller = new SessionActivityController(activityService, securityService);
    private final Authentication auth = OidcTestUtils.oidcAuthentication("user@example.org");

    @Test
    void joinAndFocusNeedReadAccess() {
        when(securityService.canRead(auth, ANSWER)).thenReturn(false);

        assertThrows(AccessDeniedException.class, () -> controller.addUser("s1", "eosc-sb", ANSWER, "view", auth));
        assertThrows(AccessDeniedException.class, () -> controller.focusOnField("s1", "eosc-sb", ANSWER, "f1", auth));
        verify(activityService, never()).add(anyString(), anyString(), anyString(), any(), any());
        verify(activityService, never()).focusOnField(anyString(), anyString(), anyString(), anyString(), any());
    }

    @Test
    void readersCanJoinAndFocus() {
        when(securityService.canRead(auth, ANSWER)).thenReturn(true);

        assertDoesNotThrow(() -> controller.addUser("s1", "eosc-sb", ANSWER, "view", auth));
        assertDoesNotThrow(() -> controller.focusOnField("s1", "eosc-sb", ANSWER, "f1", auth));
        verify(activityService).add("s1", "eosc-sb", ANSWER, "view", auth);
        verify(activityService).focusOnField("s1", "eosc-sb", ANSWER, "f1", auth);
    }

    @Test
    void leavingNeedsNoReadAccess() {
        when(securityService.canRead(auth, ANSWER)).thenReturn(false);

        assertDoesNotThrow(() -> controller.removeUser("s1", "eosc-sb", ANSWER, "view", auth));
        verify(activityService).delete(eq("s1"), eq("eosc-sb"), eq(ANSWER), eq("view"), eq(auth));
    }
}
