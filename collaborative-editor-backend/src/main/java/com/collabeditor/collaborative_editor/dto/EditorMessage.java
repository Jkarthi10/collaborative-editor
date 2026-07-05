package com.collabeditor.collaborative_editor.dto;

import lombok.Data;

@Data
public class EditorMessage {
    private String roomCode;
    private String content;
    private String sendEmail;
    private String type;
}
