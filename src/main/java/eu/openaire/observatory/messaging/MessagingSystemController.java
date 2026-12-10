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

import eu.openaire.observatory.domain.User;
import gr.uoa.di.madgik.catalogue.exception.ServerError;
import gr.athenarc.messaging.config.MessagingClientProperties;
import gr.athenarc.messaging.controller.MessagingController;
import gr.athenarc.messaging.controller.RestApiPaths;
import gr.athenarc.messaging.domain.Message;
import gr.athenarc.messaging.domain.TopicThread;
import gr.athenarc.messaging.dto.ThreadDTO;
import gr.athenarc.messaging.dto.UnreadThreads;
import gr.athenarc.recaptcha.annotation.ReCaptcha;
import io.swagger.v3.oas.annotations.Parameter;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.messaging.handler.annotation.DestinationVariable;
import org.springframework.messaging.handler.annotation.MessageMapping;
import org.springframework.messaging.handler.annotation.SendTo;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.reactive.function.client.WebClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

import jakarta.servlet.http.HttpServletRequest;
import java.util.ArrayList;
import java.util.List;

@RestController
public class MessagingSystemController extends MessagingController {

    private static final Logger logger = LoggerFactory.getLogger(MessagingSystemController.class);

    private final MessagingService messagingService;
    private final EmailOperations emailOperations;

    public MessagingSystemController(MessagingClientProperties messagingClientProperties,
                                     ObjectProvider<WebClient.Builder> webClientBuilder,
                                     MessagingService messagingService,
                                     EmailOperations emailOperations) {
        super(messagingClientProperties, webClientBuilder.getIfAvailable(WebClient::builder));
        this.messagingService = messagingService;
        this.emailOperations = emailOperations;
    }

    @MessageMapping("messages/inbox/unread/{userId}")
    @SendTo("/topic/messages/inbox/unread/{userId}")
    public UnreadThreads userUnreadThreadsWS(@DestinationVariable("userId") String userId,
                                             @Parameter(hidden = true) Authentication auth) {
        if (!userId.equals(User.getId(auth))) {
            throw new AccessDeniedException(String.format("%nUser ID: %s%nAuthenticated user ID: %s", userId, User.getId(auth)));
        }
        return getUnread(userId).block();
    }

    @ReCaptcha("#recaptcha")
    @PostMapping(RestApiPaths.THREADS + "/public")
    public Mono<ThreadDTO> addExternal(@RequestHeader("g-recaptcha-response") String recaptcha, @RequestBody ThreadDTO thread) {
        return withNewMessageEmailNotifications(super.add(thread));
    }

    @Override
    @PreAuthorize("isAuthenticated() and @methodSecurityExpressionsService.userIsMemberOfGroup(authentication.principal.getAttribute('email'), #groupId)")
    public Mono<ThreadDTO> get(String threadId, String email, String groupId) {
        email = User.getId(SecurityContextHolder.getContext().getAuthentication());
        return super.get(threadId, email, groupId);
    }

    @Override
    @PreAuthorize("isAuthenticated() and authentication.principal.getAttribute('email') == #thread.from.email " +
            "and @methodSecurityExpressionsService.userIsMemberOfGroup(authentication.principal.getAttribute('email'), #thread.from.groupId)")
    public Mono<ThreadDTO> add(ThreadDTO thread) {
        return withNewMessageEmailNotifications(super.add(thread));
    }

    @Override
    @PreAuthorize("hasAuthority('ADMIN')")
    public Mono<ThreadDTO> update(String threadId, TopicThread topicThread) {
        return super.update(threadId, topicThread);
    }

    @Override
    @PreAuthorize("hasAuthority('ADMIN')")
    public Mono<Void> delete(String threadId) {
        return super.delete(threadId);
    }

    @Override
    @PreAuthorize("isAuthenticated() and @methodSecurityExpressionsService.userIsMemberOfGroup(authentication.principal.getAttribute('email'), #groups)")
    public Mono<UnreadThreads> searchUnreadThreads(@RequestParam(defaultValue = "") List<String> groups, String email) {
        email = User.getId(SecurityContextHolder.getContext().getAuthentication());
        groups = messagingService.filterUserGroups(email, groups);
        return super.searchUnreadThreads(groups, email);
    }

    @Override
    @PreAuthorize("isAuthenticated() and @methodSecurityExpressionsService.userIsMemberOfGroup(authentication.principal.getAttribute('email'), #groupId)")
    public Flux<ThreadDTO> searchInbox(String groupId, String regex, String email, String sortBy, Sort.Direction direction, Integer page, Integer size) {
        email = User.getId(SecurityContextHolder.getContext().getAuthentication());
        return super.searchInbox(groupId, regex, email, sortBy, direction, page, size);
    }


    @GetMapping("inbox/threads")
    @PreAuthorize("isAuthenticated() and @methodSecurityExpressionsService.userIsMemberOfGroup(authentication.principal.getAttribute('email'), #groupId)")
    public Mono<Page<ThreadDTO>> getInboxPage(@RequestParam String groupId,
                                              @RequestParam(defaultValue = "") String regex,
                                              @RequestParam(defaultValue = "") String email,
                                              @RequestParam(defaultValue = "created") String sortBy,
                                              @RequestParam(defaultValue = "DESC") Sort.Direction direction,
                                              @RequestParam(defaultValue = "0") Integer page,
                                              @RequestParam(defaultValue = "10") Integer size) {
        email = User.getId(SecurityContextHolder.getContext().getAuthentication());
        return super.searchInbox(groupId, regex, email, sortBy, direction, page, size)
                .collectList()
                .zipWith(super.countInbox(groupId, regex, email))
                .map(p -> new PageImpl<>(p.getT1(), PageRequest.of(page, size, Sort.by(direction, sortBy)), p.getT2()));
    }

    @Override
    @PreAuthorize("isAuthenticated() and @methodSecurityExpressionsService.userIsMemberOfGroup(authentication.principal.getAttribute('email'), #groups)")
    public Flux<ThreadDTO> searchInboxUnread(List<String> groups, String email, String sortBy, Sort.Direction direction, Integer page, Integer size) {
        email = User.getId(SecurityContextHolder.getContext().getAuthentication());
        return super.searchInboxUnread(groups, email, sortBy, direction, page, size);
    }

    @Override
    @PreAuthorize("isAuthenticated() and @methodSecurityExpressionsService.userIsMemberOfGroup(authentication.principal.getAttribute('email'), #groupId)")
    public Flux<ThreadDTO> searchOutbox(String groupId, String regex, String email, String sortBy, Sort.Direction direction, Integer page, Integer size) {
        return super.searchOutbox(groupId, regex, email, sortBy, direction, page, size);
    }

    @GetMapping("outbox/threads")
    @PreAuthorize("isAuthenticated() and @methodSecurityExpressionsService.userIsMemberOfGroup(authentication.principal.getAttribute('email'), #groupId)")
    public Mono<Page<ThreadDTO>> getOutboxPage(@RequestParam String groupId,
                                               @RequestParam(defaultValue = "") String regex,
                                               @RequestParam(defaultValue = "created") String sortBy,
                                               @RequestParam(defaultValue = "DESC") Sort.Direction direction,
                                               @RequestParam(defaultValue = "0") Integer page,
                                               @RequestParam(defaultValue = "10") Integer size) {
        String email = User.getId(SecurityContextHolder.getContext().getAuthentication());
        return super.searchOutbox(groupId, regex, email, sortBy, direction, page, size)
                .collectList()
                .zipWith(super.countOutbox(groupId, regex, email))
                .map(p -> new PageImpl<>(p.getT1(), PageRequest.of(page, size, Sort.by(direction, sortBy)), p.getT2()));
    }

    @Override
    @PreAuthorize("isAuthenticated() and #message.from?.groupId != null " +
            "and authentication.principal.getAttribute('email') == #message.from.email " +
            "and @methodSecurityExpressionsService.userIsMemberOfGroup(authentication.principal.getAttribute('email'), #message.from.groupId)")
    public Mono<ThreadDTO> addMessage(String threadId, Message message, boolean anonymous) {
        String user = User.getId(SecurityContextHolder.getContext().getAuthentication());
        return withNewMessageEmailNotifications(
                requireParticipant(threadId, user, List.of(message.getFrom().getGroupId()))
                        .then(Mono.defer(() -> super.addMessage(threadId, message, anonymous))));
    }

    @Override
    @PreAuthorize("isFullyAuthenticated()")
    public Mono<ThreadDTO> readMessage(String threadId, String messageId, boolean read, String userId) {
        String user = User.getId(SecurityContextHolder.getContext().getAuthentication());
        return requireParticipant(threadId, user, messagingService.userGroupIds(user))
                .then(Mono.defer(() -> super.readMessage(threadId, messageId, read, user))).doOnNext(t ->
                Mono.fromRunnable(() -> {
                            messagingService.updateUnread(t);
                        })
                        .subscribeOn(Schedulers.boundedElastic())
                        .subscribe(v -> {}, error -> logger.error("Failed to update unread state for thread {}", t.getId(), error)));
    }

    /**
     * Completes when the user, or one of the given groups, takes part in the thread, and errors
     * with {@link AccessDeniedException} otherwise.
     */
    private Mono<Void> requireParticipant(String threadId, String email, List<String> groupIds) {
        if (groupIds.isEmpty()) {
            // matches no group, so only the email can match
            groupIds = List.of("");
        }
        return Flux.fromIterable(groupIds)
                .concatMap(groupId -> super.get(threadId, email, groupId))
                .next()
                .switchIfEmpty(Mono.error(new AccessDeniedException("Not a participant of thread " + threadId)))
                .then();
    }

    private Mono<ThreadDTO> withNewMessageEmailNotifications(Mono<ThreadDTO> upstream) {
        return upstream.doOnNext(t ->
                Mono.fromRunnable(() -> {
                            messagingService.updateUnread(t);
                            messagingService.incomingMailNotification(t);
                            emailOperations.sendEmails(t);
                        })
                        .subscribeOn(Schedulers.boundedElastic())
                        .subscribe(v -> {}, error -> logger.error("Failed to process post-thread-update tasks for thread {}", t.getId(), error))
        );
    }

    public Mono<UnreadThreads> getUnread(String email) {
        return getUnread(new ArrayList<>(), email);
    }

    public Mono<UnreadThreads> getUnread(List<String> groups, String email) {
        groups = messagingService.filterUserGroups(email, groups);
        return super.searchUnreadThreads(groups, email);
    }

    @ExceptionHandler(value = AccessDeniedException.class)
    public ResponseEntity<ServerError> accessDenied(HttpServletRequest req, Exception ex) {
        HttpStatus status = HttpStatus.FORBIDDEN;
        return ResponseEntity
                .status(status)
                .body(new ServerError(status, req, ex));
    }
}
