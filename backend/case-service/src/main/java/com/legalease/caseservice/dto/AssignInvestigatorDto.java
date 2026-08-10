package com.legalease.caseservice.dto;

import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.UUID;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class AssignInvestigatorDto {
    @NotNull(message = "Investigator id is required")
    private UUID investigatorId;
}
