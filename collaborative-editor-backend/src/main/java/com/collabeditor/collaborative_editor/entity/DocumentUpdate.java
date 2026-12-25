package com.collabeditor.collaborative_editor.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;
import java.util.UUID;

/**
 * One incremental Yjs update, stored as opaque bytes. The server never decodes it:
 * merging is done by Yjs on the clients, which is what makes the server CRDT-agnostic.
 */
@Entity
@Table(
        name = "document_updates",
        // Also serves as the index for "all updates of a document after seq X".
        uniqueConstraints = @UniqueConstraint(name = "uk_document_update_seq", columnNames = {"document_id", "seq"})
)
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class DocumentUpdate {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "document_id", nullable = false)
    private UUID documentId;

    @Column(nullable = false)
    private long seq;

    @Column(nullable = false)
    private byte[] data;

    @Column(nullable = false)
    private String authorEmail;

    @Column(nullable = false)
    private Instant createdAt;
}
