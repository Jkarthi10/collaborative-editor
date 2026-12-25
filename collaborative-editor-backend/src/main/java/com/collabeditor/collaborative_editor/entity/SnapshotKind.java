package com.collabeditor.collaborative_editor.entity;

public enum SnapshotKind {
    /** Requested by the server every N updates to compact the update log. */
    AUTO,
    /** Named version saved by a user (also taken automatically right before a restore). */
    MANUAL
}
