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
import eu.openaire.observatory.commenting.dto.CommentDto;
import eu.openaire.observatory.commenting.dto.CreateComment;
import eu.openaire.observatory.commenting.dto.CreateMessage;
import jakarta.validation.Valid;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.messaging.handler.annotation.DestinationVariable;
import org.springframework.messaging.handler.annotation.MessageExceptionHandler;
import org.springframework.messaging.handler.annotation.MessageMapping;
import org.springframework.messaging.handler.annotation.SendTo;
import org.springframework.messaging.simp.annotation.SendToUser;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Controller;

import java.util.UUID;

@Controller
public class SurveyAnswerCommentsController {

    private static final Logger logger = LoggerFactory.getLogger(SurveyAnswerCommentsController.class);
    private static final String BASE_PATH = "comments/survey_answer/{targetId}";
    private static final String BASE_TOPIC = "/topic/comments/survey_answer/{targetId}";

    private final CommentService commentService;

    public SurveyAnswerCommentsController(CommentService commentService) {
        this.commentService = commentService;
    }

    @MessageMapping(BASE_PATH)
    @SendTo(BASE_TOPIC)
    public CommentDto add(@DestinationVariable("targetId") String targetId,
                          @Valid CreateComment comment) {
        if (!targetId.equals(comment.targetId())) {
            throw new AccessDeniedException("The comment does not belong to this survey answer.");
        }
        return commentService.add(comment);
    }

    @MessageMapping(BASE_PATH + "/{threadId}/messages")
    @SendTo(BASE_TOPIC)
    public CommentDto addMessage(@DestinationVariable("targetId") String targetId,
                                 @DestinationVariable("threadId") UUID threadId,
                                 @Valid CreateMessage message) {
        requireThreadOnTarget(threadId, targetId);
        return commentService.addMessage(threadId, message);
    }

    @MessageMapping(BASE_PATH + "/{threadId}")
    @SendTo(BASE_TOPIC)
    public CommentDto update(@DestinationVariable("targetId") String targetId,
                             @DestinationVariable("threadId") UUID threadId,
                             CommentDto comment) {
        requireThreadOnTarget(threadId, targetId);
        return commentService.update(threadId, comment);
    }

    @MessageMapping(BASE_PATH + "/{threadId}/messages/{messageId}")
    @SendTo(BASE_TOPIC)
    public CommentDto updateMessage(@DestinationVariable("targetId") String targetId,
                                    @DestinationVariable("threadId") UUID threadId,
                                    @DestinationVariable("messageId") UUID messageId,
                                    @Valid CreateMessage message) {
        requireThreadOnTarget(threadId, targetId);
        CommentDto updated = commentService.updateMessage(messageId, message);
        if (!threadId.equals(updated.id())) {
            throw new AccessDeniedException("The message does not belong to this comment thread.");
        }
        return updated;
    }

    @MessageMapping(BASE_PATH + "/{threadId}/resolve")
    @SendTo(BASE_TOPIC)
    public CommentDto resolve(@DestinationVariable("targetId") String targetId,
                              @DestinationVariable("threadId") UUID threadId) {
        requireThreadOnTarget(threadId, targetId);
        return commentService.resolve(threadId);
    }

    @MessageMapping(BASE_PATH + "/{threadId}/messages/{messageId}/delete")
    @SendTo(BASE_TOPIC)
    public CommentDto deleteMessage(@DestinationVariable("targetId") String targetId,
                                    @DestinationVariable("threadId") UUID threadId,
                                    @DestinationVariable("messageId") UUID messageId) {
        requireThreadOnTarget(threadId, targetId);
        commentService.deleteMessage(messageId);
        return commentService.get(threadId);
    }

    @MessageMapping(BASE_PATH + "/{threadId}/delete")
    @SendTo(BASE_TOPIC + "/delete")
    public CommentDto delete(@DestinationVariable("targetId") String targetId,
                             @DestinationVariable("threadId") UUID threadId) {
        requireThreadOnTarget(threadId, targetId);
        CommentDto comment = commentService.get(threadId);
        commentService.delete(threadId);
        return comment;
    }

    /**
     * Rejects a thread that does not belong to the survey answer in the destination, so that a thread is never
     * broadcast to the topic of another survey answer.
     */
    private void requireThreadOnTarget(UUID threadId, String targetId) {
        if (!commentService.isOnTarget(threadId, targetId)) {
            throw new AccessDeniedException("The comment thread does not belong to this survey answer.");
        }
    }

    @MessageExceptionHandler(AccessDeniedException.class)
    @SendToUser(BASE_TOPIC + "/delete")
    public String handleException(Exception e) {
        return e.getMessage();
    }
}
