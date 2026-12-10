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

package eu.openaire.observatory.messaging;

import eu.openaire.observatory.configuration.ApplicationProperties;
import eu.openaire.observatory.service.GroupService;
import eu.openaire.observatory.service.UserService;
import freemarker.cache.ClassTemplateLoader;
import freemarker.template.Configuration;
import gr.athenarc.messaging.domain.Correspondent;
import gr.athenarc.messaging.dto.MessageDTO;
import gr.athenarc.messaging.dto.ThreadDTO;
import gr.athenarc.messaging.mailer.domain.EmailMessage;
import gr.athenarc.messaging.mailer.service.Mailer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class EmailServiceTest {

    private final GroupService groupService = mock(GroupService.class);
    private EmailService service;

    @BeforeEach
    void setUp() {
        Configuration freemarker = new Configuration(Configuration.VERSION_2_3_32);
        freemarker.setTemplateLoader(new ClassTemplateLoader(getClass(), "/templates"));
        ApplicationProperties properties = new ApplicationProperties();
        properties.setLoginRedirect("https://observatory.example.org/home");
        service = new EmailService(mock(Mailer.class), groupService, mock(UserService.class),
                freemarker, "no-reply@example.org", properties);
    }

    @Test
    void groupRecipientsGetALinkToTheConversation() {
        when(groupService.getUserIds("sh-country-GR")).thenReturn(Set.of("member@example.org"));
        Correspondent to = new Correspondent();
        to.setGroupId("sh-country-GR");

        EmailMessage email = emailTo(to, "member@example.org");

        assertTrue(email.getText().contains(
                "href=\"https://observatory.example.org/contributions/sh-country-GR/messages/t1\""), email.getText());
        assertCompleteMessage(email);
    }

    @Test
    void externalRecipientsGetNoLink() {
        Correspondent to = new Correspondent();
        to.setEmail("external@example.com");

        EmailMessage email = emailTo(to, "external@example.com");

        assertFalse(email.getText().contains("You can reply to this conversation"), email.getText());
        assertFalse(email.getText().contains("/messages/"), email.getText());
        assertCompleteMessage(email);
    }

    private EmailMessage emailTo(Correspondent to, String address) {
        Correspondent from = new Correspondent();
        from.setName("Jane Doe");
        MessageDTO message = new MessageDTO();
        message.setFrom(from);
        message.setTo(List.of(to));
        message.setBody("<p>Hello</p>");
        ThreadDTO thread = new ThreadDTO();
        thread.setId("t1");
        thread.setSubject("Question");
        thread.setMessages(List.of(message));

        return service.createEmails(thread, "no-reply@example.org").stream()
                .filter(email -> email.getBcc().contains(address))
                .findFirst()
                .orElseThrow(() -> new AssertionError("no email sent to " + address));
    }

    private void assertCompleteMessage(EmailMessage email) {
        assertTrue(email.getText().contains("Jane Doe"));
        assertTrue(email.getText().contains("Question"));
        assertTrue(email.getText().contains("<p>Hello</p>"));
        assertTrue(email.getText().stripTrailing().endsWith("</html>"));
    }
}
