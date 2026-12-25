package com.collabeditor.collaborative_editor.service;

import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.connection.Message;
import org.springframework.data.redis.connection.MessageListener;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;

/**
 * Receives document events from Redis (published by any instance) and hands them to the local
 * STOMP broker, which delivers them to the clients of this instance subscribed to the document.
 */
@Component
@RequiredArgsConstructor
public class DocumentEventSubscriber implements MessageListener {

    public static final String TOPIC_PREFIX = "/topic/documents/";

    private final SimpMessagingTemplate messagingTemplate;

    @Override
    public void onMessage(Message message, byte[] pattern) {
        String channel = new String(message.getChannel(), StandardCharsets.UTF_8);
        String documentId = channel.substring(DocumentEventPublisher.CHANNEL_PREFIX.length());

        // Forward the JSON as-is: no need to deserialise and serialise it again.
        String json = new String(message.getBody(), StandardCharsets.UTF_8);
        messagingTemplate.convertAndSend(TOPIC_PREFIX + documentId, json);
    }
}
