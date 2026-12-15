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

package eu.openaire.observatory.configuration.security;

import eu.openaire.observatory.service.SecurityService;
import eu.openaire.observatory.utils.OidcTestUtils;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.messaging.Message;
import org.springframework.messaging.simp.SimpMessageHeaderAccessor;
import org.springframework.messaging.simp.SimpMessageType;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authorization.AuthorizationManager;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.messaging.access.intercept.MessageMatcherDelegatingAuthorizationManager;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class WebSocketSecurityTest {

    private static final String USER = "user@example.org";
    private static final String READABLE = "sa-readable";
    private static final String UNREADABLE = "sa-hidden";

    private final Authentication user = OidcTestUtils.oidcAuthentication(USER);
    private final Authentication anonymous = new AnonymousAuthenticationToken(
            "key", "anonymousUser", AuthorityUtils.createAuthorityList("ROLE_ANONYMOUS"));

    private AuthorizationManager<Message<?>> manager;

    @BeforeEach
    void setUp() {
        SecurityService securityService = mock(SecurityService.class);
        when(securityService.canRead(any(), eq(READABLE))).thenReturn(true);
        manager = new SecurityConfig(null, null, null)
                .messageAuthorizationManager(MessageMatcherDelegatingAuthorizationManager.builder(), securityService);
    }

    private boolean granted(Authentication auth, SimpMessageType type, String destination) {
        SimpMessageHeaderAccessor headers = SimpMessageHeaderAccessor.create(type);
        if (destination != null) {
            headers.setDestination(destination);
        }
        Message<?> message = MessageBuilder.createMessage(new byte[0], headers.getMessageHeaders());
        return manager.check(() -> auth, message).isGranted();
    }

    @Test
    void connectRequiresLogin() {
        assertFalse(granted(anonymous, SimpMessageType.CONNECT, null));
        assertTrue(granted(user, SimpMessageType.CONNECT, null));
    }

    @Test
    void disconnectAndUnsubscribeAreAlwaysAllowed() {
        assertTrue(granted(anonymous, SimpMessageType.DISCONNECT, null));
        assertTrue(granted(anonymous, SimpMessageType.UNSUBSCRIBE, null));
        assertTrue(granted(anonymous, SimpMessageType.HEARTBEAT, null));
    }

    @Test
    void inboxTopicsAreLimitedToTheirOwner() {
        assertTrue(granted(user, SimpMessageType.SUBSCRIBE, "/topic/messages/inbox/notification/" + USER));
        assertTrue(granted(user, SimpMessageType.SUBSCRIBE, "/topic/messages/inbox/unread/USER@example.org"));
        assertFalse(granted(user, SimpMessageType.SUBSCRIBE, "/topic/messages/inbox/notification/other@example.org"));
        assertFalse(granted(anonymous, SimpMessageType.SUBSCRIBE, "/topic/messages/inbox/unread/" + USER));
    }

    @Test
    void surveyAnswerTopicsNeedReadAccess() {
        for (String topic : new String[]{"/topic/edit/eosc-sb/%s", "/topic/active-users/eosc-sb/%s",
                "/topic/comments/survey_answer/%s", "/topic/comments/survey_answer/%s/delete",
                "/user/topic/edit/eosc-sb/%s", "/user/topic/comments/survey_answer/%s/delete"}) {
            assertTrue(granted(user, SimpMessageType.SUBSCRIBE, topic.formatted(READABLE)), topic);
            assertFalse(granted(user, SimpMessageType.SUBSCRIBE, topic.formatted(UNREADABLE)), topic);
            assertFalse(granted(anonymous, SimpMessageType.SUBSCRIBE, topic.formatted(READABLE)), topic);
        }
    }

    @Test
    void applicationDestinationsRequireLogin() {
        assertTrue(granted(user, SimpMessageType.MESSAGE, "/app/edit/eosc-sb/" + READABLE));
        assertFalse(granted(anonymous, SimpMessageType.MESSAGE, "/app/edit/eosc-sb/" + READABLE));
    }

    @Test
    void unknownDestinationsAreDenied() {
        assertFalse(granted(user, SimpMessageType.SUBSCRIBE, "/topic/anything"));
        assertFalse(granted(user, SimpMessageType.SUBSCRIBE, "/user/topic/anything"));
        assertFalse(granted(user, SimpMessageType.MESSAGE, "/topic/edit/eosc-sb/" + READABLE));
    }
}
