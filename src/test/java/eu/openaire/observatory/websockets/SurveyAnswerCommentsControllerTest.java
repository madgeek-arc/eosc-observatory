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

import eu.openaire.observatory.commenting.CommentService;
import eu.openaire.observatory.commenting.domain.CommentStatus;
import eu.openaire.observatory.commenting.dto.CommentDto;
import eu.openaire.observatory.commenting.dto.CreateComment;
import eu.openaire.observatory.commenting.dto.CreateMessage;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SurveyAnswerCommentsControllerTest {

    private static final String ANSWER = "sa-1";
    private static final String OTHER_ANSWER = "sa-2";

    private final CommentService commentService = mock(CommentService.class);
    private final SurveyAnswerCommentsController controller = new SurveyAnswerCommentsController(commentService);
    private final CreateMessage message = new CreateMessage("body", List.of());

    private static CommentDto thread(UUID id) {
        return new CommentDto(id, "field", CommentStatus.ACTIVE, List.of(), Instant.now());
    }

    @Test
    void addRejectsACommentForAnotherSurveyAnswer() {
        CreateComment comment = new CreateComment(OTHER_ANSWER, "field", message);

        assertThrows(AccessDeniedException.class, () -> controller.add(ANSWER, comment));
        verify(commentService, never()).add(any());
    }

    @Test
    void threadOperationsRejectAThreadOfAnotherSurveyAnswer() {
        UUID threadId = UUID.randomUUID();
        UUID messageId = UUID.randomUUID();
        when(commentService.isOnTarget(threadId, ANSWER)).thenReturn(false);

        assertThrows(AccessDeniedException.class, () -> controller.addMessage(ANSWER, threadId, message));
        assertThrows(AccessDeniedException.class, () -> controller.updateMessage(ANSWER, threadId, messageId, message));
        assertThrows(AccessDeniedException.class, () -> controller.resolve(ANSWER, threadId));
        assertThrows(AccessDeniedException.class, () -> controller.deleteMessage(ANSWER, threadId, messageId));
        assertThrows(AccessDeniedException.class, () -> controller.delete(ANSWER, threadId));
        verify(commentService, never()).addMessage(any(), any());
        verify(commentService, never()).updateMessage(any(), any());
        verify(commentService, never()).resolve(any());
        verify(commentService, never()).deleteMessage(any());
        verify(commentService, never()).delete(any());
    }

    @Test
    void updateMessageRejectsAMessageOfAnotherThread() {
        UUID threadId = UUID.randomUUID();
        UUID messageId = UUID.randomUUID();
        when(commentService.isOnTarget(threadId, ANSWER)).thenReturn(true);
        when(commentService.updateMessage(messageId, message)).thenReturn(thread(UUID.randomUUID()));

        assertThrows(AccessDeniedException.class, () -> controller.updateMessage(ANSWER, threadId, messageId, message));
    }

    @Test
    void threadOperationsProceedOnTheirOwnSurveyAnswer() {
        UUID threadId = UUID.randomUUID();
        CommentDto dto = thread(threadId);
        when(commentService.isOnTarget(threadId, ANSWER)).thenReturn(true);
        when(commentService.resolve(threadId)).thenReturn(dto);

        assertSame(dto, controller.resolve(ANSWER, threadId));
    }
}
