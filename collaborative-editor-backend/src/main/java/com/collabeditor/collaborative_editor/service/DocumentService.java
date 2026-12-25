package com.collabeditor.collaborative_editor.service;

import com.collabeditor.collaborative_editor.dto.*;
import com.collabeditor.collaborative_editor.entity.*;
import com.collabeditor.collaborative_editor.repository.DocumentMemberRepository;
import com.collabeditor.collaborative_editor.repository.DocumentRepository;
import com.collabeditor.collaborative_editor.repository.DocumentSnapshotRepository;
import com.collabeditor.collaborative_editor.repository.DocumentUpdateRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Persistence side of collaboration. Yjs updates are treated as opaque bytes:
 * the server orders, stores and relays them but never needs to understand them.
 */
@Service
@RequiredArgsConstructor
public class DocumentService {

    public static final int MAX_UPDATE_BYTES = 2 * 1024 * 1024;
    public static final int MAX_SNAPSHOT_BYTES = 10 * 1024 * 1024;
    private static final int MAX_TITLE_LENGTH = 200;
    private static final int MAX_LABEL_LENGTH = 100;
    private static final int VERSION_LIST_LIMIT = 50;

    private final DocumentRepository documentRepository;
    private final DocumentMemberRepository memberRepository;
    private final DocumentUpdateRepository updateRepository;
    private final DocumentSnapshotRepository snapshotRepository;

    /** Ask a client for a compacted snapshot every N updates. */
    @Value("${collab.snapshot.every-updates:100}")
    private long snapshotEveryUpdates;

    public record AppendResult(long seq, boolean snapshotRequested) {
    }

    // ---------------------------------------------------------------- documents & access

    @Transactional
    public DocumentResponse createDocument(String title, String email) {
        Document document = documentRepository.save(Document.builder()
                .title(cleanTitle(title))
                .ownerEmail(email)
                .build());

        memberRepository.save(DocumentMember.builder()
                .documentId(document.getId())
                .userEmail(email)
                .role(DocumentRole.OWNER)
                .joinedAt(Instant.now())
                .build());

        return toResponse(document, DocumentRole.OWNER);
    }

    @Transactional(readOnly = true)
    public List<DocumentResponse> listDocuments(String email) {
        Map<UUID, DocumentRole> roles = memberRepository.findByUserEmail(email).stream()
                .collect(Collectors.toMap(DocumentMember::getDocumentId, DocumentMember::getRole));

        return documentRepository.findAllById(roles.keySet()).stream()
                .sorted(Comparator.comparing(Document::getUpdatedAt).reversed())
                .map(document -> toResponse(document, roles.get(document.getId())))
                .toList();
    }

    /**
     * Opening a document link makes the user a collaborator ("anyone with the link can edit"),
     * after which it shows up on their dashboard.
     */
    @Transactional
    public DocumentResponse openDocument(UUID documentId, String email) {
        Document document = documentRepository.findById(documentId)
                .orElseThrow(DocumentService::documentNotFound);

        memberRepository.insertIfAbsent(documentId, email, DocumentRole.EDITOR.name());
        DocumentRole role = memberRepository.findByDocumentIdAndUserEmail(documentId, email)
                .map(DocumentMember::getRole)
                .orElse(DocumentRole.EDITOR);

        return toResponse(document, role);
    }

    @Transactional(readOnly = true)
    public boolean isMember(UUID documentId, String email) {
        return memberRepository.existsByDocumentIdAndUserEmail(documentId, email);
    }

    // ---------------------------------------------------------------- update log

    /**
     * Appends one Yjs update to the document's log.
     *
     * The row lock on the document hands out seq numbers one writer at a time, so seq n+1 can only
     * commit after seq n. Clients rely on this: any reader sees a gap-free prefix of the log, and a
     * client that receives seq n+2 right after n knows it missed exactly one message.
     */
    @Transactional
    public AppendResult appendUpdate(UUID documentId, byte[] data, String authorEmail) {
        if (data == null || data.length == 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Empty update");
        }
        if (data.length > MAX_UPDATE_BYTES) {
            throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE, "Update too large");
        }

        Document document = documentRepository.findByIdForUpdate(documentId)
                .orElseThrow(DocumentService::documentNotFound);

        long seq = document.getUpdateSeq() + 1;
        document.setUpdateSeq(seq);
        document.setUpdatedAt(Instant.now());

        updateRepository.save(DocumentUpdate.builder()
                .documentId(documentId)
                .seq(seq)
                .data(data)
                .authorEmail(authorEmail)
                .createdAt(Instant.now())
                .build());

        long updatesSinceSnapshot = seq - document.getLastSnapshotSeq();
        boolean snapshotRequested = updatesSinceSnapshot > 0 && updatesSinceSnapshot % snapshotEveryUpdates == 0;
        return new AppendResult(seq, snapshotRequested);
    }

    /**
     * @param afterSeq null for a full load (latest snapshot + tail), or a seq to fetch only the
     *                 updates after it (used by clients to fill a gap they detected).
     */
    @Transactional(readOnly = true)
    public DocumentStateResponse getState(UUID documentId, String email, Long afterSeq) {
        requireMember(documentId, email);

        if (afterSeq != null) {
            long from = Math.max(0, afterSeq);
            List<DocumentStateResponse.UpdateEntry> updates = updatesAfter(documentId, from);
            return new DocumentStateResponse(null, from, updates, lastSeq(updates, from));
        }

        var snapshot = snapshotRepository.findFirstByDocumentIdOrderByBaseSeqDescIdDesc(documentId);
        long baseSeq = snapshot.map(DocumentSnapshot::getBaseSeq).orElse(0L);
        List<DocumentStateResponse.UpdateEntry> updates = updatesAfter(documentId, baseSeq);

        // latestSeq comes from the rows actually returned, never from documents.update_seq,
        // which may already be ahead of what this query saw.
        return new DocumentStateResponse(
                snapshot.map(DocumentSnapshot::getData).orElse(null),
                baseSeq,
                updates,
                lastSeq(updates, baseSeq));
    }

    // ---------------------------------------------------------------- snapshots / versions

    @Transactional
    public VersionResponse createVersion(UUID documentId, String email, CreateVersionRequest request) {
        requireMember(documentId, email);

        byte[] data = request.data();
        if (data == null || data.length == 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Snapshot data is required");
        }
        if (data.length > MAX_SNAPSHOT_BYTES) {
            throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE, "Snapshot too large");
        }

        SnapshotKind kind = request.kind() == null ? SnapshotKind.MANUAL : request.kind();
        long baseSeq = request.baseSeq() == null ? -1 : request.baseSeq();

        Document document = documentRepository.findByIdForUpdate(documentId)
                .orElseThrow(DocumentService::documentNotFound);

        if (baseSeq < 0 || baseSeq > document.getUpdateSeq()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid baseSeq");
        }
        if (kind == SnapshotKind.AUTO && baseSeq <= document.getLastSnapshotSeq()) {
            // Another client already compacted past this point.
            throw new ResponseStatusException(HttpStatus.CONFLICT, "A newer snapshot already exists");
        }

        DocumentSnapshot snapshot = snapshotRepository.save(DocumentSnapshot.builder()
                .documentId(documentId)
                .baseSeq(baseSeq)
                .data(data)
                .kind(kind)
                .label(kind == SnapshotKind.AUTO ? null : cleanLabel(request.label()))
                .createdByEmail(email)
                .createdAt(Instant.now())
                .build());

        if (baseSeq > document.getLastSnapshotSeq()) {
            document.setLastSnapshotSeq(baseSeq);
        }

        return new VersionResponse(snapshot.getId(), snapshot.getBaseSeq(), snapshot.getKind(),
                snapshot.getLabel(), snapshot.getCreatedByEmail(), snapshot.getCreatedAt());
    }

    @Transactional(readOnly = true)
    public List<VersionResponse> listVersions(UUID documentId, String email) {
        requireMember(documentId, email);
        return snapshotRepository.findVersions(documentId, PageRequest.of(0, VERSION_LIST_LIMIT));
    }

    @Transactional(readOnly = true)
    public VersionDetailResponse getVersion(UUID documentId, Long versionId, String email) {
        requireMember(documentId, email);
        DocumentSnapshot snapshot = snapshotRepository.findByIdAndDocumentId(versionId, documentId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Version not found"));

        return new VersionDetailResponse(snapshot.getId(), snapshot.getBaseSeq(), snapshot.getKind(),
                snapshot.getLabel(), snapshot.getCreatedByEmail(), snapshot.getCreatedAt(), snapshot.getData());
    }

    // ---------------------------------------------------------------- helpers

    private void requireMember(UUID documentId, String email) {
        if (memberRepository.existsByDocumentIdAndUserEmail(documentId, email)) {
            return;
        }
        if (!documentRepository.existsById(documentId)) {
            throw documentNotFound();
        }
        throw new ResponseStatusException(HttpStatus.FORBIDDEN, "You do not have access to this document");
    }

    private List<DocumentStateResponse.UpdateEntry> updatesAfter(UUID documentId, long seq) {
        return updateRepository.findByDocumentIdAndSeqGreaterThanOrderBySeqAsc(documentId, seq).stream()
                .map(update -> new DocumentStateResponse.UpdateEntry(update.getSeq(), update.getData()))
                .toList();
    }

    private static long lastSeq(List<DocumentStateResponse.UpdateEntry> updates, long fallback) {
        return updates.isEmpty() ? fallback : updates.get(updates.size() - 1).seq();
    }

    private static DocumentResponse toResponse(Document document, DocumentRole role) {
        return new DocumentResponse(document.getId(), document.getTitle(), document.getOwnerEmail(),
                role, document.getCreatedAt(), document.getUpdatedAt());
    }

    private static String cleanTitle(String title) {
        if (title == null || title.isBlank()) {
            return "Untitled document";
        }
        String trimmed = title.trim();
        return trimmed.length() > MAX_TITLE_LENGTH ? trimmed.substring(0, MAX_TITLE_LENGTH) : trimmed;
    }

    private static String cleanLabel(String label) {
        if (label == null || label.isBlank()) {
            return "Named version";
        }
        String trimmed = label.trim();
        return trimmed.length() > MAX_LABEL_LENGTH ? trimmed.substring(0, MAX_LABEL_LENGTH) : trimmed;
    }

    private static ResponseStatusException documentNotFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "Document not found");
    }
}
