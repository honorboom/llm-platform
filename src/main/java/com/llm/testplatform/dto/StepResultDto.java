package com.llm.testplatform.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 步骤结果 DTO
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class StepResultDto {
    private String id;
    private String stepId;
    private String status; // pass, fail, skip
    private String error;
    private Integer assertionsPassed;
    private Long timingMs;
}
