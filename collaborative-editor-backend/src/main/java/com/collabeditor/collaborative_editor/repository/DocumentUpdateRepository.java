package com.collabeditor.collaborative_editor.repository;

import com.collabeditor.collaborative_editor.entity.DocumentUpdate;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public interface DocumentUpdateRepository extends JpaRepository<DocumentUpdate, Long> {

    List<DocumentUpdate> findByDocumentIdAndSeqGreaterThanOrderBySeqAsc(UUID documentId, long seq);
}
