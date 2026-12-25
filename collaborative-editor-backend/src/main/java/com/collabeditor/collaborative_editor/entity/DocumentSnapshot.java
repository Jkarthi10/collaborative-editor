package com.collabeditor.collaborative_editor.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;
import java.util.UUID;

/**
 * Full Yjs state of a document (Y.encodeStateAsUpdate) that contains at least every update
 * with seq <= baseSeq. Serves two purposes: fast loading (snapshot + short tail of updates
 * instead of replaying the whole log) and version history.
 */
@Entity
@Table(
        name = "document_snapshots",
        indexes = @Index(name = "idx_document_snapshot_base", columnList = "document_id, base_seq")
)
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class DocumentSnapshot {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "document_id", nullable = false)
    private UUID documentId;

    @Column(name = "base_seq", nullable = false)
    private long baseSeq;

    @Column(nullable = false)
    private byte[] data;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private SnapshotKind kind;

    private String label;

    @Column(nullable = false)
    private String createdByEmail;

    @Column(nullable = false)
    private Instant createdAt;
}
