package eu.openaire.observatory.service;

import eu.openaire.observatory.commenting.CommentNotificationService;
import eu.openaire.observatory.commenting.domain.CommentMessage;
import eu.openaire.observatory.commenting.domain.CommentStatus;
import eu.openaire.observatory.commenting.domain.CommentTarget;
import eu.openaire.observatory.commenting.domain.CommentThread;
import eu.openaire.observatory.commenting.dto.CreateComment;
import eu.openaire.observatory.commenting.dto.CreateMessage;
import eu.openaire.observatory.commenting.repository.CommentMessageRepository;
import eu.openaire.observatory.commenting.repository.CommentRepository;
import eu.openaire.observatory.mappers.CommentMapper;
import eu.openaire.observatory.utils.OidcTestUtils;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SurveyAnswerCommentServiceTest {

    private static final String USER_ID = "user@example.org";
    private static final String PLACEHOLDER = "[Deleted User]";

    @Mock
    private CommentRepository commentRepository;
    @Mock
    private CommentMessageRepository messageRepository;
    @Mock
    private CommentMapper mapper;
    @Mock
    private CommentNotificationService notificationService;
    @Mock
    private SecurityService securityService;

    private SurveyAnswerCommentService service;

    @BeforeEach
    void setUp() {
        service = new SurveyAnswerCommentService(commentRepository, messageRepository, mapper, notificationService,
                securityService);
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void anonymizeUserScrubsMentionMarkupCaseInsensitively() {
        CommentMessage message = messageWithBody("Hey @{John Doe}(User@Example.ORG) check this out");
        when(messageRepository.findMessagesMentioning(USER_ID)).thenReturn(List.of(message));

        service.anonymizeUser(USER_ID, PLACEHOLDER);

        assertEquals("Hey " + PLACEHOLDER + " check this out", message.getBody());
        verify(messageRepository).save(message);
    }

    @Test
    void anonymizeUserScrubsMultipleMentionsOfSameUserInOneBody() {
        CommentMessage message = messageWithBody("@{A}(user@example.org) and again @{A}(user@example.org)");
        when(messageRepository.findMessagesMentioning(USER_ID)).thenReturn(List.of(message));

        service.anonymizeUser(USER_ID, PLACEHOLDER);

        assertEquals(PLACEHOLDER + " and again " + PLACEHOLDER, message.getBody());
        verify(messageRepository).save(message);
    }

    @Test
    void anonymizeUserLeavesBodyUntouchedWhenMarkupDoesNotMatch() {
        String body = "No mention markup for this user here";
        CommentMessage message = messageWithBody(body);
        when(messageRepository.findMessagesMentioning(USER_ID)).thenReturn(List.of(message));

        service.anonymizeUser(USER_ID, PLACEHOLDER);

        assertEquals(body, message.getBody());
        verify(messageRepository, never()).save(message);
    }

    @Test
    void anonymizeUserDeletesRedundantMentionsBeforeAnonymizingToAvoidPkCollision() {
        when(messageRepository.findMessagesMentioning(USER_ID)).thenReturn(List.of());

        service.anonymizeUser(USER_ID, PLACEHOLDER);

        verify(messageRepository).anonymizeAuthor(USER_ID, PLACEHOLDER);
        InOrder order = inOrder(messageRepository);
        order.verify(messageRepository).deleteRedundantMentions(USER_ID, PLACEHOLDER);
        order.verify(messageRepository).anonymizeMentions(USER_ID, PLACEHOLDER);
    }

    private CommentMessage messageWithBody(String body) {
        CommentMessage message = new CommentMessage();
        message.setBody(body);
        return message;
    }

    private static final String ANSWER = "sa-1";

    private Authentication authenticate() {
        Authentication auth = OidcTestUtils.oidcAuthentication(USER_ID);
        SecurityContextHolder.getContext().setAuthentication(auth);
        return auth;
    }

    private CommentThread threadOn(String targetId) {
        CommentThread thread = new CommentThread();
        thread.setTarget(new CommentTarget("survey_answer", targetId));
        thread.setStatus(CommentStatus.ACTIVE);
        return thread;
    }

    @Test
    void readingCommentsNeedsReadAccessToTheSurveyAnswer() {
        Authentication auth = authenticate();
        when(securityService.canRead(auth, ANSWER)).thenReturn(false);

        assertThrows(AccessDeniedException.class, () -> service.get(ANSWER));
        assertThrows(AccessDeniedException.class, () -> service.get(ANSWER, CommentStatus.ACTIVE));
        verify(commentRepository, never()).findAllByTargetOrderByCreatedAtAsc(any());
        verify(commentRepository, never()).findAllByTargetAndStatusOrderByCreatedAtAsc(any(), any());
    }

    @Test
    void readersCanListComments() {
        Authentication auth = authenticate();
        when(securityService.canRead(auth, ANSWER)).thenReturn(true);
        when(commentRepository.findAllByTargetAndStatusOrderByCreatedAtAsc(any(), any())).thenReturn(List.of());

        assertTrue(service.get(ANSWER, CommentStatus.ACTIVE).isEmpty());
    }

    @Test
    void addingACommentNeedsReadAccessToTheSurveyAnswer() {
        Authentication auth = authenticate();
        when(securityService.canRead(auth, ANSWER)).thenReturn(false);
        CreateComment comment = new CreateComment(ANSWER, "field", new CreateMessage("body", List.of()));

        assertThrows(AccessDeniedException.class, () -> service.add(comment));
        verify(commentRepository, never()).save(any());
    }

    @Test
    void addingToAThreadNeedsReadAccessToItsSurveyAnswer() {
        Authentication auth = authenticate();
        UUID threadId = UUID.randomUUID();
        when(commentRepository.findById(threadId)).thenReturn(Optional.of(threadOn(ANSWER)));
        when(securityService.canRead(auth, ANSWER)).thenReturn(false);

        assertThrows(AccessDeniedException.class,
                () -> service.addMessage(threadId, new CreateMessage("body", List.of())));
        assertThrows(AccessDeniedException.class, () -> service.get(threadId));
        verify(messageRepository, never()).save(any());
    }

    @Test
    void resolvingNeedsWriteAccess() {
        Authentication auth = authenticate();
        UUID threadId = UUID.randomUUID();
        when(commentRepository.findById(threadId)).thenReturn(Optional.of(threadOn(ANSWER)));
        when(securityService.canWrite(auth, ANSWER)).thenReturn(false);

        assertThrows(AccessDeniedException.class, () -> service.resolve(threadId));
        verify(commentRepository, never()).save(any());
    }

    @Test
    void writersCanResolve() {
        Authentication auth = authenticate();
        UUID threadId = UUID.randomUUID();
        CommentThread thread = threadOn(ANSWER);
        when(commentRepository.findById(threadId)).thenReturn(Optional.of(thread));
        when(securityService.canWrite(auth, ANSWER)).thenReturn(true);
        when(commentRepository.save(thread)).thenReturn(thread);

        service.resolve(threadId);

        assertEquals(CommentStatus.RESOLVED, thread.getStatus());
    }

    @Test
    void isOnTargetMatchesTheThreadsSurveyAnswer() {
        UUID threadId = UUID.randomUUID();
        when(commentRepository.findById(threadId)).thenReturn(Optional.of(threadOn(ANSWER)));

        assertTrue(service.isOnTarget(threadId, ANSWER));
        assertFalse(service.isOnTarget(threadId, "sa-other"));
    }

    @Test
    void isOnTargetIsFalseForAMissingThread() {
        UUID threadId = UUID.randomUUID();
        when(commentRepository.findById(threadId)).thenReturn(Optional.empty());

        assertFalse(service.isOnTarget(threadId, ANSWER));
    }
}
