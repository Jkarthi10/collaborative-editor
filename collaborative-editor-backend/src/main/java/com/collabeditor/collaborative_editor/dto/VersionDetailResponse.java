package com.collabeditor.collaborative_editor.dto;

import com.collabeditor.collaborative_editor.entity.SnapshotKind;

import java.time.Instant;

public record VersionDetailResponse(
        Long id,
        long baseSeq,
        SnapshotKind kind,
        String label,
        String createdByEmail,
        Instant createdAt,
        byte[] data
) {
}
