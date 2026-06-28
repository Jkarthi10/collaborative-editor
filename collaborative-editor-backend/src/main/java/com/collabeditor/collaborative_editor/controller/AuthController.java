package com.collabeditor.collaborative_editor.controller;

import com.collabeditor.collaborative_editor.dto.AuthResponse;
import com.collabeditor.collaborative_editor.dto.LoginRequest;
import com.collabeditor.collaborative_editor.dto.RegisterRequest;
import com.collabeditor.collaborative_editor.service.AuthService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;

    @PostMapping("/register")
    public ResponseEntity<AuthResponse> register(@RequestBody RegisterRequest request){
        return ResponseEntity.ok(authService.register(request));
    }

    @PostMapping("/login")
    public ResponseEntity<AuthResponse> register(@RequestBody LoginRequest request){
        return ResponseEntity.ok(authService.login(request));
    }
}
