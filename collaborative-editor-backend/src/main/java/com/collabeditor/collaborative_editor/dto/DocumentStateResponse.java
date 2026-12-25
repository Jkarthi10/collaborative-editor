package com.collabeditor.collaborative_editor.dto;

import java.util.List;

/**
 * What a client needs to rebuild the document: the latest snapshot plus the updates after it.
 * The client merges them with Yjs. {@code latestSeq} is the seq of the last update included,
 * so the client knows exactly which part of the log it has.
 */
public record DocumentStateResponse(
        byte[] snapshot,
        long snapshotSeq,
        List<UpdateEntry> updates,
        long latestSeq
) {
    public record UpdateEntry(long seq, byte[] data) {
    }
}
