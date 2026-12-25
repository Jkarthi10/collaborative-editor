package com.collabeditor.collaborative_editor.dto;

import com.collabeditor.collaborative_editor.entity.SnapshotKind;

/**
 * @param baseSeq highest seq such that the client has applied every update up to and including it
 * @param data    Y.encodeStateAsUpdate(doc) of the client's document
 */
public record CreateVersionRequest(Long baseSeq, byte[] data, SnapshotKind kind, String label) {
}
