package com.collabeditor.collaborative_editor.service;

import com.collabeditor.collaborative_editor.dto.CreateRoomRequest;
import com.collabeditor.collaborative_editor.dto.RoomResponse;
import com.collabeditor.collaborative_editor.entity.Room;
import com.collabeditor.collaborative_editor.repository.RoomRepository;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;


@Service
@RequiredArgsConstructor
public class RoomService {

    private static final Logger logger = LoggerFactory.getLogger(RoomService.class);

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

    public void updateContent(String roomCode, String content) {

        Room room = roomRepository.findByRoomCode(roomCode)
                .orElseThrow(() -> new RuntimeException(("Room not found: "+ roomCode)));

        room.setContent(content);
        roomRepository.save(room);
    }


    public String getRoomContent(String roomCode) {

        Room room = roomRepository.findByRoomCode(roomCode)
                .orElseThrow( () -> new RuntimeException(("Room not found: "+ roomCode)));

        return room.getContent();
    }
}
