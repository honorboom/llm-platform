package com.llm.testplatform.model;

import com.fasterxml.jackson.databind.JsonNode;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * 步骤执行结果实体
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class StepResult {

    private String id;
    private String runId;
    private String stepId;
    private Integer stepIndex;
    private String type;
    private String description;
    private StepStatus status;
    private String error;
    private String errorType;
    private JsonNode input;
    private JsonNode output;

    @Builder.Default
    private Integer assertionsPassed = 0;

    @Builder.Default
    private Integer totalAssertions = 0;

    @Builder.Default
    private Long actualDurationMs = 0L;

    @Builder.Default
    private Long timingMs = 0L;

    private String screenshot;

    private LocalDateTime createdAt;

    public enum StepStatus {
        PASS, FAIL, SKIP
    }
}

