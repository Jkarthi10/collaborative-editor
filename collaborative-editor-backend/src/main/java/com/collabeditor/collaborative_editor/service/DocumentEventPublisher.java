package com.collabeditor.collaborative_editor.service;

import com.collabeditor.collaborative_editor.dto.DocumentEvent;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

/**
 * Publishes document events to Redis instead of to the local STOMP broker.
 *
 * Every instance (including this one) is subscribed to these channels and forwards what it
 * receives to its own WebSocket clients, so two users connected to different instances still
 * see each other's edits. There is a single delivery path, so nobody gets a message twice.
 */
@Component
@RequiredArgsConstructor
public class DocumentEventPublisher {

    public static final String CHANNEL_PREFIX = "collab:doc:";

    private final StringRedisTemplate redisTemplate;
    private final ObjectMapper objectMapper;

    public void publish(DocumentEvent event) {
        redisTemplate.convertAndSend(CHANNEL_PREFIX + event.documentId(), objectMapper.writeValueAsString(event));
    }
}
