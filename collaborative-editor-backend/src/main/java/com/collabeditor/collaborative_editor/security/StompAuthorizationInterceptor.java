package com.collabeditor.collaborative_editor.security;

import com.collabeditor.collaborative_editor.service.DocumentService;
import lombok.RequiredArgsConstructor;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.messaging.support.MessageHeaderAccessor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Component;

import java.security.Principal;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Authorises every inbound STOMP frame.
 *
 * SUBSCRIBE /topic/documents/{id}  -> user must be a member of the document (one DB check);
 *                                     the id is then cached in the WebSocket session.
 * SEND /app/documents/{id}/...     -> only allowed for documents already authorised on this
 *                                     session, so per-keystroke messages cost no DB lookup.
 * Anything else (e.g. SEND straight to /topic/..., which would bypass the server) is rejected.
 */
@Component
@RequiredArgsConstructor
public class StompAuthorizationInterceptor implements ChannelInterceptor {

    private static final String TOPIC_PREFIX = "/topic/documents/";
    private static final String APP_PREFIX = "/app/documents/";
    private static final Set<String> APP_ACTIONS = Set.of("update", "awareness");
    private static final Set<String> USER_QUEUES = Set.of("/user/queue/errors");

    private final DocumentService documentService;

    @Override
    public Message<?> preSend(Message<?> message, MessageChannel channel) {
        StompHeaderAccessor accessor = MessageHeaderAccessor.getAccessor(message, StompHeaderAccessor.class);
        if (accessor == null || accessor.getCommand() == null) {
            return message;
        }

        Principal user = accessor.getUser();
        switch (accessor.getCommand()) {
            case CONNECT -> requireUser(user);
            case SUBSCRIBE -> authorizeSubscribe(accessor, requireUser(user));
            case SEND -> authorizeSend(accessor, requireUser(user));
            default -> {
                // UNSUBSCRIBE, DISCONNECT, heartbeats...
            }
        }
        return message;
    }

    private void authorizeSubscribe(StompHeaderAccessor accessor, Principal user) {
        String destination = accessor.getDestination();
        if (destination != null && USER_QUEUES.contains(destination)) {
            return;
        }
        if (destination == null || !destination.startsWith(TOPIC_PREFIX)) {
            throw new AccessDeniedException("Cannot subscribe to " + destination);
        }

        UUID documentId = parseId(destination.substring(TOPIC_PREFIX.length()));
        if (!documentService.isMember(documentId, user.getName())) {
            throw new AccessDeniedException("No access to document " + documentId);
        }
        authorizedDocuments(accessor).add(documentId);
    }

    private void authorizeSend(StompHeaderAccessor accessor, Principal user) {
        String destination = accessor.getDestination();
        if (destination == null || !destination.startsWith(APP_PREFIX)) {
            throw new AccessDeniedException("Cannot send to " + destination);
        }

        String[] parts = destination.substring(APP_PREFIX.length()).split("/");
        if (parts.length != 2 || !APP_ACTIONS.contains(parts[1])) {
            throw new AccessDeniedException("Unknown destination " + destination);
        }

        UUID documentId = parseId(parts[0]);
        if (!authorizedDocuments(accessor).contains(documentId)) {
            throw new AccessDeniedException("Subscribe to document " + documentId + " before sending to it");
        }
    }

    private static Principal requireUser(Principal user) {
        if (user == null) {
            throw new AccessDeniedException("Not authenticated");
        }
        return user;
    }

    @SuppressWarnings("unchecked")
    private static Set<UUID> authorizedDocuments(StompHeaderAccessor accessor) {
        Map<String, Object> attributes = accessor.getSessionAttributes();
        Object documents = attributes == null ? null : attributes.get(JwtHandshakeInterceptor.AUTHORIZED_DOCUMENTS_ATTRIBUTE);
        if (documents == null) {
            throw new AccessDeniedException("Session was not authenticated during the handshake");
        }
        return (Set<UUID>) documents;
    }

    private static UUID parseId(String value) {
        try {
            return UUID.fromString(value);
        } catch (IllegalArgumentException e) {
            throw new AccessDeniedException("Invalid document id");
        }
    }
}
