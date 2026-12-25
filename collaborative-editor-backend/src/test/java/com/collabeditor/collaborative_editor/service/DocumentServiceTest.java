package com.collabeditor.collaborative_editor.service;

import com.collabeditor.collaborative_editor.dto.CreateVersionRequest;
import com.collabeditor.collaborative_editor.dto.DocumentStateResponse;
import com.collabeditor.collaborative_editor.entity.Document;
import com.collabeditor.collaborative_editor.entity.DocumentSnapshot;
import com.collabeditor.collaborative_editor.entity.DocumentUpdate;
import com.collabeditor.collaborative_editor.entity.SnapshotKind;
import com.collabeditor.collaborative_editor.repository.DocumentMemberRepository;
import com.collabeditor.collaborative_editor.repository.DocumentRepository;
import com.collabeditor.collaborative_editor.repository.DocumentSnapshotRepository;
import com.collabeditor.collaborative_editor.repository.DocumentUpdateRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class DocumentServiceTest {

    private static final String ALICE = "alice@example.com";
    private static final byte[] UPDATE = {1, 2, 3};

    private DocumentRepository documentRepository;
    private DocumentMemberRepository memberRepository;
    private DocumentUpdateRepository updateRepository;
    private DocumentSnapshotRepository snapshotRepository;
    private DocumentService service;
    private Document document;

    @BeforeEach
    void setUp() {
        documentRepository = mock(DocumentRepository.class);
        memberRepository = mock(DocumentMemberRepository.class);
        updateRepository = mock(DocumentUpdateRepository.class);
        snapshotRepository = mock(DocumentSnapshotRepository.class);
        service = new DocumentService(documentRepository, memberRepository, updateRepository, snapshotRepository);
        ReflectionTestUtils.setField(service, "snapshotEveryUpdates", 3L);

        document = Document.builder().id(UUID.randomUUID()).title("Doc").ownerEmail(ALICE)
                .createdAt(Instant.now()).updatedAt(Instant.now()).build();
        when(documentRepository.findByIdForUpdate(document.getId())).thenReturn(Optional.of(document));
        when(memberRepository.existsByDocumentIdAndUserEmail(document.getId(), ALICE)).thenReturn(true);
        when(snapshotRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
    }

    @Test
    void updatesGetConsecutiveSequenceNumbers() {
        List<Long> seqs = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            seqs.add(service.appendUpdate(document.getId(), UPDATE, ALICE).seq());
        }

        assertThat(seqs).containsExactly(1L, 2L, 3L, 4L);
        assertThat(document.getUpdateSeq()).isEqualTo(4);
        verify(updateRepository, times(4)).save(any(DocumentUpdate.class));
    }

    @Test
    void snapshotIsRequestedEveryNUpdatesSinceTheLastSnapshot() {
        List<Boolean> requested = new ArrayList<>();
        for (int i = 0; i < 7; i++) {
            requested.add(service.appendUpdate(document.getId(), UPDATE, ALICE).snapshotRequested());
        }
        // every-updates = 3 -> seq 3 and 6
        assertThat(requested).containsExactly(false, false, true, false, false, true, false);
    }

    @Test
    void emptyUpdateIsRejected() {
        assertThatThrownBy(() -> service.appendUpdate(document.getId(), new byte[0], ALICE))
                .isInstanceOf(ResponseStatusException.class);
    }

    @Test
    void autoSnapshotMovesTheLoadingBaseForward() {
        document.setUpdateSeq(10);

        service.createVersion(document.getId(), ALICE, new CreateVersionRequest(8L, UPDATE, SnapshotKind.AUTO, null));

        assertThat(document.getLastSnapshotSeq()).isEqualTo(8);
    }

    @Test
    void staleAutoSnapshotIsRejectedWithConflict() {
        document.setUpdateSeq(10);
        document.setLastSnapshotSeq(8);

        assertThatThrownBy(() -> service.createVersion(document.getId(), ALICE,
                new CreateVersionRequest(8L, UPDATE, SnapshotKind.AUTO, null)))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.CONFLICT));
    }

    @Test
    void manualVersionIsAlwaysKeptButNeverMovesTheBaseBackwards() {
        document.setUpdateSeq(10);
        document.setLastSnapshotSeq(8);

        service.createVersion(document.getId(), ALICE, new CreateVersionRequest(5L, UPDATE, SnapshotKind.MANUAL, "Draft"));

        assertThat(document.getLastSnapshotSeq()).isEqualTo(8);
        verify(snapshotRepository).save(any(DocumentSnapshot.class));
    }

    @Test
    void snapshotClaimingUpdatesTheServerDoesNotHaveIsRejected() {
        document.setUpdateSeq(10);

        assertThatThrownBy(() -> service.createVersion(document.getId(), ALICE,
                new CreateVersionRequest(11L, UPDATE, SnapshotKind.MANUAL, "Future")))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST));
    }

    @Test
    void stateIsLatestSnapshotPlusTheUpdatesAfterIt() {
        DocumentSnapshot snapshot = DocumentSnapshot.builder().baseSeq(5).data(new byte[]{9}).build();
        when(snapshotRepository.findFirstByDocumentIdOrderByBaseSeqDescIdDesc(document.getId())).thenReturn(Optional.of(snapshot));
        when(updateRepository.findByDocumentIdAndSeqGreaterThanOrderBySeqAsc(document.getId(), 5))
                .thenReturn(List.of(update(6), update(7)));

        DocumentStateResponse state = service.getState(document.getId(), ALICE, null);

        assertThat(state.snapshot()).containsExactly(9);
        assertThat(state.snapshotSeq()).isEqualTo(5);
        assertThat(state.updates()).extracting(DocumentStateResponse.UpdateEntry::seq).containsExactly(6L, 7L);
        assertThat(state.latestSeq()).isEqualTo(7);
    }

    @Test
    void latestSeqComesFromReturnedRowsNotFromTheDocumentCounter() {
        document.setUpdateSeq(99); // a concurrent writer may already be ahead of what we read
        when(snapshotRepository.findFirstByDocumentIdOrderByBaseSeqDescIdDesc(document.getId())).thenReturn(Optional.empty());
        when(updateRepository.findByDocumentIdAndSeqGreaterThanOrderBySeqAsc(document.getId(), 0)).thenReturn(List.of(update(1)));

        assertThat(service.getState(document.getId(), ALICE, null).latestSeq()).isEqualTo(1);
    }

    @Test
    void nonMemberCannotReadState() {
        when(memberRepository.existsByDocumentIdAndUserEmail(document.getId(), "eve@example.com")).thenReturn(false);
        when(documentRepository.existsById(document.getId())).thenReturn(true);

        assertThatThrownBy(() -> service.getState(document.getId(), "eve@example.com", null))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN));
    }

    private static DocumentUpdate update(long seq) {
        return DocumentUpdate.builder().seq(seq).data(new byte[]{(byte) seq}).build();
    }
}
