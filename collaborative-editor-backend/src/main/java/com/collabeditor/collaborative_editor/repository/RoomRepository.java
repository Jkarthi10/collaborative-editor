package com.collabeditor.collaborative_editor.repository;

import com.collabeditor.collaborative_editor.entity.Room;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface RoomRepository extends JpaRepository<Room, String> {
    Optional<Room> findById(String id);

    Optional<Room> findByRoomCode(String roomCode);
}
