package com.legalease.evidenceservice.dto;

import com.legalease.evidenceservice.entity.VerificationStatus;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class VerifyEvidenceDto {
    @NotNull(message = "Verification status is required")
    private VerificationStatus status;

    @Size(max = 1000, message = "Remarks must be at most 1000 characters")
    private String remarks;
}
