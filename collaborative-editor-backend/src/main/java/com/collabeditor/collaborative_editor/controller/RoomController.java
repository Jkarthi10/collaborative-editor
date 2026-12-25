package com.collabeditor.collaborative_editor.controller;

import com.collabeditor.collaborative_editor.dto.CreateRoomRequest;
import com.collabeditor.collaborative_editor.dto.RoomResponse;
import com.collabeditor.collaborative_editor.service.RoomService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/rooms")
@RequiredArgsConstructor
public class RoomController {

    public final RoomService roomService;

    @PostMapping
    public ResponseEntity<RoomResponse> createRoom(
            @RequestBody CreateRoomRequest request,
            Authentication authentication
    ){
        String userEmail = authentication.getName();

        return ResponseEntity.ok(roomService.createRoom(request, userEmail));
    }

    @GetMapping("/{roomCode}")
    public ResponseEntity<RoomResponse> getRoomByCode(
            @PathVariable String roomCode
    ){
        RoomResponse roomResponse = roomService.getRoomByCode(roomCode);
        return ResponseEntity.ok(roomResponse);
    }

    // ✅ Add this — was missing!
    @GetMapping("/{roomCode}/content")
    public ResponseEntity<String> getRoomContent(
            @PathVariable String roomCode
    ){
        return ResponseEntity.ok(roomService.getRoomContent(roomCode));
    }
}
