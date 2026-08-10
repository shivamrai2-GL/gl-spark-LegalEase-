package com.legalease.caseservice.service.impl;

import com.legalease.caseservice.client.UserClient;
import com.legalease.caseservice.dto.AssignInvestigatorDto;
import com.legalease.caseservice.dto.CaseDto;
import com.legalease.caseservice.dto.CreateCaseDto;
import com.legalease.caseservice.dto.UpdateCaseStatusDto;
import com.legalease.caseservice.entity.Case;
import com.legalease.caseservice.entity.CaseStatus;
import com.legalease.caseservice.repository.CaseRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.kafka.core.KafkaTemplate;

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
class CaseServiceImplTest {

    @Mock
    private CaseRepository caseRepository;

    @Mock
    private UserClient userClient;

    @Mock
    private KafkaTemplate<String, String> kafkaTemplate;

    @InjectMocks
    private CaseServiceImpl caseService;

    private Case caseWith(UUID id, String title, CaseStatus status, UUID officerId) {
        Case c = new Case();
        c.setId(id);
        c.setTitle(title);
        c.setDescription("Details");
        c.setCategory("FRAUD");
        c.setStatus(status);
        c.setPoliceOfficerId(officerId);
        return c;
    }

    @Test
    void createCase_savesAndPublishesEvent() {
        UUID officerId = UUID.randomUUID();
        CreateCaseDto dto = new CreateCaseDto("Fraud investigation", "Details", "FRAUD");

        when(caseRepository.save(any(Case.class))).thenAnswer(inv -> {
            Case c = inv.getArgument(0);
            c.setId(UUID.randomUUID());
            return c;
        });

        CaseDto result = caseService.createCase(dto, officerId);

        assertEquals("Fraud investigation", result.getTitle());
        assertEquals("FRAUD", result.getCategory());
        assertEquals(CaseStatus.OPEN, result.getStatus());
        assertEquals(officerId, result.getPoliceOfficerId());
        assertNotNull(result.getId());
        assertNotNull(result.getCreatedAt());
        verify(userClient).getUserById(officerId);
        verify(kafkaTemplate).send(eq("CASE_CREATED"), anyString());
    }

    @Test
    void assignInvestigator_assignsAndPublishesEvent() {
        UUID caseId = UUID.randomUUID();
        UUID investigatorId = UUID.randomUUID();
        Case existing = caseWith(caseId, "Fraud investigation", CaseStatus.OPEN, UUID.randomUUID());
        existing.setInvestigatorId(null);

        when(caseRepository.findById(caseId)).thenReturn(Optional.of(existing));
        when(caseRepository.save(any(Case.class))).thenAnswer(inv -> inv.getArgument(0));

        CaseDto result = caseService.assignInvestigator(caseId, new AssignInvestigatorDto(investigatorId));

        assertEquals(investigatorId, result.getInvestigatorId());
        assertEquals(investigatorId, existing.getInvestigatorId());
        verify(userClient).getUserById(investigatorId);
        verify(kafkaTemplate).send(eq("CASE_ASSIGNED"), anyString());
    }

    @Test
    void assignInvestigator_caseNotFound_throws() {
        UUID caseId = UUID.randomUUID();

        when(caseRepository.findById(caseId)).thenReturn(Optional.empty());

        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> caseService.assignInvestigator(caseId, new AssignInvestigatorDto(UUID.randomUUID())));
        assertEquals("Case not found", ex.getMessage());
    }

    @Test
    void updateCaseStatus_updatesAndPublishesEvent() {
        UUID caseId = UUID.randomUUID();
        Case existing = caseWith(caseId, "Fraud investigation", CaseStatus.OPEN, UUID.randomUUID());

        when(caseRepository.findById(caseId)).thenReturn(Optional.of(existing));
        when(caseRepository.save(any(Case.class))).thenAnswer(inv -> inv.getArgument(0));

        CaseDto result = caseService.updateCaseStatus(caseId, new UpdateCaseStatusDto(CaseStatus.CLOSED));

        assertEquals(CaseStatus.CLOSED, result.getStatus());
        assertEquals(CaseStatus.CLOSED, existing.getStatus());
        verify(kafkaTemplate).send(eq("CASE_STATUS_UPDATED"), anyString());
    }

    @Test
    void updateCaseStatus_caseNotFound_throws() {
        UUID caseId = UUID.randomUUID();

        when(caseRepository.findById(caseId)).thenReturn(Optional.empty());

        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> caseService.updateCaseStatus(caseId, new UpdateCaseStatusDto(CaseStatus.CLOSED)));
        assertEquals("Case not found", ex.getMessage());
    }

    @Test
    void getCaseById_success() {
        UUID caseId = UUID.randomUUID();
        Case existing = caseWith(caseId, "Fraud investigation", CaseStatus.OPEN, UUID.randomUUID());

        when(caseRepository.findById(caseId)).thenReturn(Optional.of(existing));

        CaseDto result = caseService.getCaseById(caseId);

        assertEquals(caseId, result.getId());
        assertEquals("Fraud investigation", result.getTitle());
    }

    @Test
    void getCaseById_notFound_throws() {
        UUID caseId = UUID.randomUUID();

        when(caseRepository.findById(caseId)).thenReturn(Optional.empty());

        RuntimeException ex = assertThrows(RuntimeException.class, () -> caseService.getCaseById(caseId));
        assertEquals("Case not found", ex.getMessage());
    }

    @Test
    void getAllCases_returnsAll() {
        Case a = caseWith(UUID.randomUUID(), "Case A", CaseStatus.OPEN, UUID.randomUUID());
        Case b = caseWith(UUID.randomUUID(), "Case B", CaseStatus.CLOSED, UUID.randomUUID());

        when(caseRepository.findAll()).thenReturn(List.of(a, b));

        List<CaseDto> result = caseService.getAllCases();

        assertEquals(2, result.size());
    }

    @Test
    void getCasesByOfficer_filtersByOfficer() {
        UUID officerId = UUID.randomUUID();
        Case a = caseWith(UUID.randomUUID(), "Case A", CaseStatus.OPEN, officerId);

        when(caseRepository.findByPoliceOfficerId(officerId)).thenReturn(List.of(a));

        List<CaseDto> result = caseService.getCasesByOfficer(officerId);

        assertEquals(1, result.size());
        assertEquals(officerId, result.get(0).getPoliceOfficerId());
    }

    @Test
    void getCasesByInvestigator_filtersByInvestigator() {
        UUID investigatorId = UUID.randomUUID();
        Case a = caseWith(UUID.randomUUID(), "Case A", CaseStatus.OPEN, UUID.randomUUID());
        a.setInvestigatorId(investigatorId);

        when(caseRepository.findByInvestigatorId(investigatorId)).thenReturn(List.of(a));

        List<CaseDto> result = caseService.getCasesByInvestigator(investigatorId);

        assertEquals(1, result.size());
        assertEquals(investigatorId, result.get(0).getInvestigatorId());
    }
}
