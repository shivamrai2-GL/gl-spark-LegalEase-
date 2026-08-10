package com.legalease.evidenceservice.service.impl;

import com.legalease.evidenceservice.client.CaseStatusResponse;
import com.legalease.evidenceservice.client.CaseVerifier;
import com.legalease.evidenceservice.dto.EvidenceDto;
import com.legalease.evidenceservice.dto.VerifyEvidenceDto;
import com.legalease.evidenceservice.entity.Evidence;
import com.legalease.evidenceservice.entity.VerificationStatus;
import com.legalease.evidenceservice.exception.CaseClosedException;
import com.legalease.evidenceservice.repository.EvidenceRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.mock.web.MockMultipartFile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class EvidenceServiceImplTest {

    @Mock
    private EvidenceRepository evidenceRepository;

    @Mock
    private CaseVerifier caseVerifier;

    @Mock
    private KafkaTemplate<String, String> kafkaTemplate;

    @InjectMocks
    private EvidenceServiceImpl evidenceService;

    @AfterEach
    void cleanupUploads() throws IOException {
        Path uploads = Paths.get("uploads").toAbsolutePath();
        if (Files.exists(uploads)) {
            try (var stream = Files.walk(uploads)) {
                stream.sorted(Comparator.reverseOrder())
                        .forEach(p -> {
                            try {
                                Files.deleteIfExists(p);
                            } catch (IOException ignored) {
                                // best-effort cleanup
                            }
                        });
            }
        }
    }

    private CaseStatusResponse caseStatus(String status) {
        CaseStatusResponse response = new CaseStatusResponse();
        response.setStatus(status);
        return response;
    }

    private Evidence evidence(UUID id, UUID caseId, VerificationStatus status) {
        Evidence e = new Evidence();
        e.setId(id);
        e.setCaseId(caseId);
        e.setFileType("image/png");
        e.setFileUrl("some-file.png");
        e.setVerificationStatus(status);
        e.setUploaderId(UUID.randomUUID());
        return e;
    }

    @Test
    void uploadEvidence_storesFileAndSavesEvidence() {
        UUID caseId = UUID.randomUUID();
        UUID uploaderId = UUID.randomUUID();
        MockMultipartFile file = new MockMultipartFile("file", "photo.png", "image/png", new byte[]{1, 2, 3});

        when(caseVerifier.verifyCaseActive(caseId)).thenReturn(caseStatus("OPEN"));
        when(evidenceRepository.save(any(Evidence.class))).thenAnswer(inv -> {
            Evidence e = inv.getArgument(0);
            e.setId(UUID.randomUUID());
            return e;
        });

        EvidenceDto result = evidenceService.uploadEvidence(caseId, file, uploaderId);

        assertEquals(caseId, result.getCaseId());
        assertEquals("image/png", result.getFileType());
        assertEquals(VerificationStatus.PENDING, result.getVerificationStatus());
        assertEquals(uploaderId, result.getUploaderId());
        assertNotNull(result.getFileUrl());
        verify(kafkaTemplate).send(eq("EVIDENCE_UPLOADED"), anyString());
    }

    @Test
    void uploadEvidence_closedCase_throws() {
        UUID caseId = UUID.randomUUID();
        MockMultipartFile file = new MockMultipartFile("file", "photo.png", "image/png", new byte[]{1});

        when(caseVerifier.verifyCaseActive(caseId)).thenReturn(caseStatus("CLOSED"));

        assertThrows(CaseClosedException.class,
                () -> evidenceService.uploadEvidence(caseId, file, UUID.randomUUID()));
    }

    @Test
    void uploadEvidence_emptyFile_throws() {
        UUID caseId = UUID.randomUUID();
        MockMultipartFile file = new MockMultipartFile("file", "empty.png", "image/png", new byte[0]);

        when(caseVerifier.verifyCaseActive(caseId)).thenReturn(caseStatus("OPEN"));

        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> evidenceService.uploadEvidence(caseId, file, UUID.randomUUID()));
        assertEquals("Uploaded file is empty", ex.getMessage());
    }

    @Test
    void verifyEvidence_success() {
        UUID evidenceId = UUID.randomUUID();
        Evidence existing = evidence(evidenceId, UUID.randomUUID(), VerificationStatus.PENDING);

        when(evidenceRepository.findById(evidenceId)).thenReturn(Optional.of(existing));
        when(evidenceRepository.save(any(Evidence.class))).thenAnswer(inv -> inv.getArgument(0));

        EvidenceDto result = evidenceService.verifyEvidence(evidenceId,
                new VerifyEvidenceDto(VerificationStatus.VERIFIED, "Authenticity confirmed"));

        assertEquals(VerificationStatus.VERIFIED, result.getVerificationStatus());
        assertEquals("Authenticity confirmed", result.getRemarks());
        verify(kafkaTemplate).send(eq("EVIDENCE_VERIFIED"), anyString());
    }

    @Test
    void verifyEvidence_rejectedWithoutRemarks_throws() {
        UUID evidenceId = UUID.randomUUID();
        Evidence existing = evidence(evidenceId, UUID.randomUUID(), VerificationStatus.PENDING);

        when(evidenceRepository.findById(evidenceId)).thenReturn(Optional.of(existing));

        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> evidenceService.verifyEvidence(evidenceId, new VerifyEvidenceDto(VerificationStatus.REJECTED, "  ")));
        assertEquals("Remarks are required when rejecting evidence", ex.getMessage());
    }

    @Test
    void verifyEvidence_notFound_throws() {
        UUID evidenceId = UUID.randomUUID();

        when(evidenceRepository.findById(evidenceId)).thenReturn(Optional.empty());

        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> evidenceService.verifyEvidence(evidenceId, new VerifyEvidenceDto(VerificationStatus.VERIFIED, null)));
        assertEquals("Evidence not found", ex.getMessage());
    }

    @Test
    void getEvidenceForDownload_returnsEvidenceAndLogsAccess() {
        UUID evidenceId = UUID.randomUUID();
        UUID viewerId = UUID.randomUUID();
        Evidence existing = evidence(evidenceId, UUID.randomUUID(), VerificationStatus.VERIFIED);

        when(evidenceRepository.findById(evidenceId)).thenReturn(Optional.of(existing));

        Evidence result = evidenceService.getEvidenceForDownload(evidenceId, viewerId);

        assertEquals(evidenceId, result.getId());
        verify(kafkaTemplate).send(eq("EVIDENCE_VIEWED"), anyString());
    }

    @Test
    void getEvidenceForDownload_notFound_throws() {
        UUID evidenceId = UUID.randomUUID();

        when(evidenceRepository.findById(evidenceId)).thenReturn(Optional.empty());

        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> evidenceService.getEvidenceForDownload(evidenceId, UUID.randomUUID()));
        assertEquals("Evidence not found", ex.getMessage());
    }

    @Test
    void getEvidenceForCase_returnsEvidenceForCase() {
        UUID caseId = UUID.randomUUID();
        Evidence a = evidence(UUID.randomUUID(), caseId, VerificationStatus.PENDING);
        Evidence b = evidence(UUID.randomUUID(), caseId, VerificationStatus.VERIFIED);

        when(evidenceRepository.findByCaseId(caseId)).thenReturn(List.of(a, b));

        List<EvidenceDto> result = evidenceService.getEvidenceForCase(caseId);

        assertEquals(2, result.size());
        assertEquals(caseId, result.get(0).getCaseId());
    }
}
