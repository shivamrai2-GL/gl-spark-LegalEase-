package com.legalease.caseservice.dto;

import com.legalease.caseservice.entity.CaseStatus;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class UpdateCaseStatusDto {
    @NotNull(message = "Status is required")
    private CaseStatus status;
}
