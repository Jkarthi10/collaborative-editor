package com.collabeditor.collaborative_editor.dto;

import lombok.Data;

@Data
public class LoginRequest {

    private String email;
    private String password;
}
