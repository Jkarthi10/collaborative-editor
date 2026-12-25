package com.collabeditor.collaborative_editor.repository;

import com.collabeditor.collaborative_editor.dto.VersionResponse;
import com.collabeditor.collaborative_editor.entity.DocumentSnapshot;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface DocumentSnapshotRepository extends JpaRepository<DocumentSnapshot, Long> {

    /** The snapshot new clients start from. */
    Optional<DocumentSnapshot> findFirstByDocumentIdOrderByBaseSeqDescIdDesc(UUID documentId);

    Optional<DocumentSnapshot> findByIdAndDocumentId(Long id, UUID documentId);

    /** Version list without loading the (potentially large) snapshot blobs. */
    @Query("""
            select new com.collabeditor.collaborative_editor.dto.VersionResponse(
                s.id, s.baseSeq, s.kind, s.label, s.createdByEmail, s.createdAt)
            from DocumentSnapshot s
            where s.documentId = :documentId
            order by s.createdAt desc, s.id desc
            """)
    List<VersionResponse> findVersions(@Param("documentId") UUID documentId, Pageable pageable);
}
