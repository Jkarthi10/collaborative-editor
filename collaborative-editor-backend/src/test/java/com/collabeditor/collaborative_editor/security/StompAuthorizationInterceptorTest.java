package com.collabeditor.collaborative_editor.security;

import com.collabeditor.collaborative_editor.service.DocumentService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.messaging.Message;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;

import java.security.Principal;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

class StompAuthorizationInterceptorTest {

    private static final Principal ALICE = new UsernamePasswordAuthenticationToken("alice@example.com", null);
    private final UUID documentId = UUID.randomUUID();

    private DocumentService documentService;
    private StompAuthorizationInterceptor interceptor;
    private Map<String, Object> sessionAttributes;

    @BeforeEach
    void setUp() {
        documentService = mock(DocumentService.class);
        interceptor = new StompAuthorizationInterceptor(documentService);
        sessionAttributes = new HashMap<>();
        sessionAttributes.put(JwtHandshakeInterceptor.AUTHORIZED_DOCUMENTS_ATTRIBUTE, ConcurrentHashMap.newKeySet());
    }

    @Test
    void connectWithoutAuthenticatedUserIsRejected() {
        assertThatThrownBy(() -> send(StompCommand.CONNECT, null, null)).isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void memberCanSubscribeAndThenSend() {
        when(documentService.isMember(documentId, "alice@example.com")).thenReturn(true);

        assertThatCode(() -> send(StompCommand.SUBSCRIBE, "/topic/documents/" + documentId, ALICE)).doesNotThrowAnyException();
        assertThatCode(() -> send(StompCommand.SEND, "/app/documents/" + documentId + "/update", ALICE)).doesNotThrowAnyException();
        assertThatCode(() -> send(StompCommand.SEND, "/app/documents/" + documentId + "/awareness", ALICE)).doesNotThrowAnyException();
    }

    @Test
    void sendIsAuthorisedFromTheSessionWithoutAnotherDatabaseCheck() {
        when(documentService.isMember(documentId, "alice@example.com")).thenReturn(true);
        send(StompCommand.SUBSCRIBE, "/topic/documents/" + documentId, ALICE);

        for (int i = 0; i < 5; i++) {
            send(StompCommand.SEND, "/app/documents/" + documentId + "/update", ALICE);
        }

        verify(documentService, times(1)).isMember(documentId, "alice@example.com");
    }

    @Test
    void nonMemberCannotSubscribe() {
        when(documentService.isMember(documentId, "alice@example.com")).thenReturn(false);

        assertThatThrownBy(() -> send(StompCommand.SUBSCRIBE, "/topic/documents/" + documentId, ALICE))
                .isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void cannotSendToDocumentNotSubscribedOnThisSession() {
        assertThatThrownBy(() -> send(StompCommand.SEND, "/app/documents/" + documentId + "/update", ALICE))
                .isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void cannotPublishStraightToTheBroker() {
        when(documentService.isMember(documentId, "alice@example.com")).thenReturn(true);
        send(StompCommand.SUBSCRIBE, "/topic/documents/" + documentId, ALICE);

        assertThatThrownBy(() -> send(StompCommand.SEND, "/topic/documents/" + documentId, ALICE))
                .isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void unknownDestinationsAreRejected() {
        assertThatThrownBy(() -> send(StompCommand.SUBSCRIBE, "/topic/anything", ALICE))
                .isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> send(StompCommand.SUBSCRIBE, "/topic/documents/not-a-uuid", ALICE))
                .isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> send(StompCommand.SEND, "/app/documents/" + documentId + "/delete", ALICE))
                .isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void userErrorQueueIsAllowed() {
        assertThatCode(() -> send(StompCommand.SUBSCRIBE, "/user/queue/errors", ALICE)).doesNotThrowAnyException();
    }

    private void send(StompCommand command, String destination, Principal user) {
        StompHeaderAccessor accessor = StompHeaderAccessor.create(command);
        accessor.setDestination(destination);
        accessor.setUser(user);
        accessor.setSessionId("session-1");
        accessor.setSessionAttributes(sessionAttributes);
        accessor.setLeaveMutable(true);
        Message<byte[]> message = MessageBuilder.createMessage(new byte[0], accessor.getMessageHeaders());
        interceptor.preSend(message, null);
    }
}
