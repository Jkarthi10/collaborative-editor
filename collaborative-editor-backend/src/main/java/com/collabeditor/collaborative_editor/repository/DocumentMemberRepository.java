package com.collabeditor.collaborative_editor.repository;

import com.collabeditor.collaborative_editor.entity.DocumentMember;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface DocumentMemberRepository extends JpaRepository<DocumentMember, Long> {

    boolean existsByDocumentIdAndUserEmail(UUID documentId, String userEmail);

    Optional<DocumentMember> findByDocumentIdAndUserEmail(UUID documentId, String userEmail);

    List<DocumentMember> findByUserEmail(String userEmail);

    /** Idempotent join: safe when the same user opens the link twice at the same time. */
    @Modifying
    @Query(value = """
            insert into document_members (document_id, user_email, role, joined_at)
            values (:documentId, :email, :role, now())
            on conflict (document_id, user_email) do nothing
            """, nativeQuery = true)
    int insertIfAbsent(@Param("documentId") UUID documentId,
                       @Param("email") String email,
                       @Param("role") String role);
}
