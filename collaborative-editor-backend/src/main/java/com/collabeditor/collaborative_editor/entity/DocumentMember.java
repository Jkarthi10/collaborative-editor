package com.collabeditor.collaborative_editor.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(
        name = "document_members",
        uniqueConstraints = @UniqueConstraint(name = "uk_document_member", columnNames = {"document_id", "user_email"}),
        indexes = @Index(name = "idx_document_member_user", columnList = "user_email")
)
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class DocumentMember {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "document_id", nullable = false)
    private UUID documentId;

    @Column(name = "user_email", nullable = false)
    private String userEmail;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private DocumentRole role;

    @Column(nullable = false)
    private Instant joinedAt;
}
