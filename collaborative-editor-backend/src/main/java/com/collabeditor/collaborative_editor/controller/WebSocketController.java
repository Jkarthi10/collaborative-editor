package com.collabeditor.collaborative_editor.controller;

import com.collabeditor.collaborative_editor.dto.ClientMessage;
import com.collabeditor.collaborative_editor.dto.DocumentEvent;
import com.collabeditor.collaborative_editor.dto.ErrorResponse;
import com.collabeditor.collaborative_editor.service.DocumentEventPublisher;
import com.collabeditor.collaborative_editor.service.DocumentService;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.messaging.handler.annotation.DestinationVariable;
import org.springframework.messaging.handler.annotation.MessageExceptionHandler;
import org.springframework.messaging.handler.annotation.MessageMapping;
import org.springframework.messaging.handler.annotation.Payload;
import org.springframework.messaging.simp.annotation.SendToUser;
import org.springframework.stereotype.Controller;

import java.security.Principal;
import java.util.UUID;

/**
 * STOMP endpoints of a document room. Access is already checked by StompAuthorizationInterceptor.
 */
@Controller
@RequiredArgsConstructor
public class WebSocketController {

    private static final Logger logger = LoggerFactory.getLogger(WebSocketController.class);
    private static final int MAX_ORIGIN_LENGTH = 64;
    private static final int MAX_AWARENESS_BYTES = 64 * 1024;

    private final DocumentService documentService;
    private final DocumentEventPublisher eventPublisher;

    /**
     * A Yjs update: persist it first (it gets its seq number), then broadcast it.
     * Publishing after the commit guarantees that anyone who receives it can also load it.
     */
    @MessageMapping("/documents/{documentId}/update")
    public void handleUpdate(@DestinationVariable UUID documentId,
                             @Payload ClientMessage message,
                             Principal principal) {
        String origin = requireOrigin(message);
        DocumentService.AppendResult result = documentService.appendUpdate(documentId, message.data(), principal.getName());

        eventPublisher.publish(DocumentEvent.update(
                documentId, origin, message.data(), result.seq(), result.snapshotRequested()));
    }

    /**
     * Cursor position / presence (y-protocols awareness). Ephemeral, so it is only relayed.
     */
    @MessageMapping("/documents/{documentId}/awareness")
    public void handleAwareness(@DestinationVariable UUID documentId,
                                @Payload ClientMessage message) {
        String origin = requireOrigin(message);
        if (message.data() == null || message.data().length > MAX_AWARENESS_BYTES) {
            throw new IllegalArgumentException("Invalid awareness update");
        }
        eventPublisher.publish(DocumentEvent.awareness(
                documentId, origin, message.data(), Boolean.TRUE.equals(message.query())));
    }

    @MessageExceptionHandler
    @SendToUser(destinations = "/queue/errors", broadcast = false)
    public ErrorResponse handleException(Exception e, Principal principal) {
        logger.warn("WebSocket message from {} failed: {}", principal != null ? principal.getName() : "?", e.getMessage());
        return new ErrorResponse(e.getMessage());
    }

    private static String requireOrigin(ClientMessage message) {
        if (message == null || message.origin() == null || message.origin().isBlank()
                || message.origin().length() > MAX_ORIGIN_LENGTH) {
            throw new IllegalArgumentException("Missing or invalid origin");
        }
        return message.origin();
    }
}
