package com.collabeditor.collaborative_editor.controller;

import com.collabeditor.collaborative_editor.dto.*;
import com.collabeditor.collaborative_editor.service.DocumentEventPublisher;
import com.collabeditor.collaborative_editor.service.DocumentService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.security.Principal;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/documents")
@RequiredArgsConstructor
public class DocumentController {

    private final DocumentService documentService;
    private final DocumentEventPublisher eventPublisher;

    @PostMapping
    public ResponseEntity<DocumentResponse> createDocument(@RequestBody(required = false) CreateDocumentRequest request,
                                                           Principal principal) {
        String title = request == null ? null : request.title();
        return ResponseEntity.status(HttpStatus.CREATED).body(documentService.createDocument(title, principal.getName()));
    }

    @GetMapping
    public List<DocumentResponse> listDocuments(Principal principal) {
        return documentService.listDocuments(principal.getName());
    }

    /** Also adds the caller as a collaborator: having the link is enough to edit. */
    @GetMapping("/{documentId}")
    public DocumentResponse openDocument(@PathVariable UUID documentId, Principal principal) {
        return documentService.openDocument(documentId, principal.getName());
    }

    /** Latest snapshot + updates after it, or only the updates after {@code afterSeq}. */
    @GetMapping("/{documentId}/state")
    public DocumentStateResponse getState(@PathVariable UUID documentId,
                                          @RequestParam(required = false) Long afterSeq,
                                          Principal principal) {
        return documentService.getState(documentId, principal.getName(), afterSeq);
    }

    @GetMapping("/{documentId}/versions")
    public List<VersionResponse> listVersions(@PathVariable UUID documentId, Principal principal) {
        return documentService.listVersions(documentId, principal.getName());
    }

    @GetMapping("/{documentId}/versions/{versionId}")
    public VersionDetailResponse getVersion(@PathVariable UUID documentId,
                                            @PathVariable Long versionId,
                                            Principal principal) {
        return documentService.getVersion(documentId, versionId, principal.getName());
    }

    @PostMapping("/{documentId}/versions")
    public ResponseEntity<VersionResponse> createVersion(@PathVariable UUID documentId,
                                                         @RequestBody CreateVersionRequest request,
                                                         Principal principal) {
        VersionResponse version = documentService.createVersion(documentId, principal.getName(), request);
        // Let open editors refresh their version list
        eventPublisher.publish(DocumentEvent.snapshot(documentId, version.baseSeq()));
        return ResponseEntity.status(HttpStatus.CREATED).body(version);
    }
}
