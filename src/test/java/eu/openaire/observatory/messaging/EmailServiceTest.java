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
import gr.athenarc.messaging.mailer.service.Mailer;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

class EmailServiceTest {

    @Test
    void messageEmailLinksToTheConversation() {
        Configuration freemarker = new Configuration(Configuration.VERSION_2_3_32);
        freemarker.setTemplateLoader(new ClassTemplateLoader(getClass(), "/templates"));
        ApplicationProperties properties = new ApplicationProperties();
        properties.setLoginRedirect("https://observatory.example.org/home");
        EmailService service = new EmailService(mock(Mailer.class), mock(GroupService.class), mock(UserService.class),
                freemarker, "no-reply@example.org", properties);

        Correspondent from = new Correspondent();
        from.setName("Jane Doe");
        MessageDTO message = new MessageDTO();
        message.setFrom(from);
        message.setBody("Hello");
        ThreadDTO thread = new ThreadDTO();
        thread.setId("t1");
        thread.setSubject("Question");
        thread.setMessages(List.of(message));

        String body = service.createEmailBody(thread, "sh-country-GR", "emails/inlined-css/message.ftlh");

        assertTrue(body.contains(
                "href=\"https://observatory.example.org/contributions/sh-country-GR/messages/t1\""), body);
    }
}
