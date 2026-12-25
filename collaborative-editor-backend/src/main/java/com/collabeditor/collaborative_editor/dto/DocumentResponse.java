package com.collabeditor.collaborative_editor.dto;

import com.collabeditor.collaborative_editor.entity.DocumentRole;

import java.time.Instant;
import java.util.UUID;

public record DocumentResponse(
        UUID id,
        String title,
        String ownerEmail,
        DocumentRole role,
        Instant createdAt,
        Instant updatedAt
) {
}
