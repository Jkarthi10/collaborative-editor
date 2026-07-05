package com.collabeditor.collaborative_editor.controller;

import com.collabeditor.collaborative_editor.dto.EditorMessage;
import com.collabeditor.collaborative_editor.dto.EditorResponse;
import com.collabeditor.collaborative_editor.service.RoomService;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.messaging.handler.annotation.MessageMapping;
import org.springframework.messaging.handler.annotation.Payload;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.security.core.parameters.P;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

import java.security.Principal;

@Controller
@RequiredArgsConstructor
public class WebSocketController {

    private static final Logger logger = LoggerFactory.getLogger(WebSocketController.class);

    private final SimpMessagingTemplate messagingTemplate;
    private final RoomService roomService;

    @MessageMapping("/edit")
    public void handleEdit(@Payload EditorMessage editorMessage, Principal principal){
        logger.info("Edit received in the room {} from {}", editorMessage.getRoomCode(), principal.getName());

        roomService.updateContent(editorMessage.getRoomCode(), editorMessage.getContent());

        EditorResponse response = new EditorResponse(
                editorMessage.getRoomCode(),
                editorMessage.getContent(),
                principal.getName(),
                editorMessage.getType(),
                System.currentTimeMillis()
        );

        messagingTemplate.convertAndSend(
                "/topic/room/" + editorMessage.getRoomCode(), response
        );
    }

    @MessageMapping("/join")
    public void handleJoin(@Payload EditorMessage editorMessage, Principal principal){
        logger.info(" user {} joined room {}", principal.getName(), editorMessage.getRoomCode());

        EditorResponse response = new EditorResponse(
                editorMessage.getRoomCode(),
                null,
                principal.getName(),
                "JOIN",
                System.currentTimeMillis()
        );

        messagingTemplate.convertAndSend(
                "/topic/room/" + editorMessage.getRoomCode(),
                response
        );
    }

    @GetMapping("/{roomCode}/content")
    public ResponseEntity<String> getRoomContent(@PathVariable String roomCode){
        return ResponseEntity.ok(roomService.getRoomContent(roomCode));
    }

}
