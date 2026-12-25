package com.collabeditor.collaborative_editor.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.UUID;

/**
 * Event fanned out to every instance through Redis and then to every subscriber of
 * /topic/documents/{documentId}.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record DocumentEvent(
        String type,
        UUID documentId,
        String origin,
        byte[] data,
        Long seq,
        Boolean snapshotRequested,
        Boolean query
) {
    public static final String UPDATE = "update";
    public static final String AWARENESS = "awareness";
    public static final String SNAPSHOT = "snapshot";

    public static DocumentEvent update(UUID documentId, String origin, byte[] data, long seq, boolean snapshotRequested) {
        return new DocumentEvent(UPDATE, documentId, origin, data, seq, snapshotRequested ? Boolean.TRUE : null, null);
    }

    public static DocumentEvent awareness(UUID documentId, String origin, byte[] data, boolean query) {
        return new DocumentEvent(AWARENESS, documentId, origin, data, null, null, query ? Boolean.TRUE : null);
    }

    public static DocumentEvent snapshot(UUID documentId, long baseSeq) {
        return new DocumentEvent(SNAPSHOT, documentId, null, null, baseSeq, null, null);
    }
}
