package com.collabeditor.collaborative_editor.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;
import java.util.UUID;

/**
 * A collaboratively edited document (one "room" on the WebSocket side).
 *
 * The document body itself is never stored as text: it lives in the Yjs update log
 * ({@link DocumentUpdate}) and periodic snapshots ({@link DocumentSnapshot}).
 */
@Entity
@Table(name = "documents")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Document {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false)
    private String title;

    @Column(nullable = false)
    private String ownerEmail;

    /**
     * Sequence number of the latest persisted update. It is incremented while holding a row
     * lock on this document, so the update log is gap-free and its order matches commit order.
     */
    @Column(nullable = false)
    private long updateSeq;

    /** baseSeq of the newest snapshot: loading = that snapshot + every update with seq > lastSnapshotSeq. */
    @Column(nullable = false)
    private long lastSnapshotSeq;

    @Column(nullable = false)
    private Instant createdAt;

    @Column(nullable = false)
    private Instant updatedAt;

    @PrePersist
    void onCreate() {
        Instant now = Instant.now();
        createdAt = now;
        updatedAt = now;
    }
}
