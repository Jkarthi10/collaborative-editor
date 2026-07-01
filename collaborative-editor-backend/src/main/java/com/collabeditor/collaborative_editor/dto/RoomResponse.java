package com.collabeditor.collaborative_editor.dto;

import lombok.AllArgsConstructor;
import lombok.Data;

@Data
@AllArgsConstructor
public class RoomResponse {
    private Long id;
    private String roomCode;
    private String name;
    private String createdByEmail;
}
