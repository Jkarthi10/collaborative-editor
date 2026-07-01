package com.collabeditor.collaborative_editor.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;
import java.util.UUID;

@Entity
@Data
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Table(name = "rooms")
@Builder
public class Room{

    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE)
    private Long id;

    @Column(nullable = false)
    private String name;

    @CreationTimestamp
    private LocalDateTime createdAt;

    @Column(unique = true, nullable = false)
    private String roomCode;

    @Column(nullable = false)
    private String createdByEmail;

    @Column(columnDefinition = "TEXT")
    private String content;

    @PrePersist
    public void generateRoomCode() {
        if(roomCode == null){
            roomCode = UUID.randomUUID().toString().substring(0,8);
        }
    }
}