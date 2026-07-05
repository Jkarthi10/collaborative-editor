package com.collabeditor.collaborative_editor.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.RequiredArgsConstructor;

@Data
@AllArgsConstructor
@RequiredArgsConstructor
public class EditorResponse {
    private String roomCode;
    private String content;
    private String sendEmail;
    private String type;
    private long timestamp;
}
