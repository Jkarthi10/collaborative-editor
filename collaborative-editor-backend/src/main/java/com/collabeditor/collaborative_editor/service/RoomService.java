package com.collabeditor.collaborative_editor.service;

import com.collabeditor.collaborative_editor.dto.CreateRoomRequest;
import com.collabeditor.collaborative_editor.dto.RoomResponse;
import com.collabeditor.collaborative_editor.entity.Room;
import com.collabeditor.collaborative_editor.repository.RoomRepository;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class RoomService {

    private final RoomRepository roomRepository;


    public RoomResponse createRoom(CreateRoomRequest request, String userEmail) {

        Room room = Room.builder()
                .name(request.getName())
                .createdByEmail(userEmail)
                .content("")
                .build();

        Room saved = roomRepository.save(room);

        return new RoomResponse(saved.getId(), saved.getRoomCode(),
                saved.getName(), saved.getCreatedByEmail());
    }

    public RoomResponse getRoomByCode(String roomCode) {
        Room room = roomRepository.findById(roomCode)
                .orElseThrow(() -> new RuntimeException("Room not found"));

        return new RoomResponse(room.getId(), room.getRoomCode(),
                room.getName(), room.getCreatedByEmail());
    }
}
