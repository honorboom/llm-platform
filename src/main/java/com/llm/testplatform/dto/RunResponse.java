package com.llm.testplatform.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 运行响应
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class RunResponse {
    private String id;
    private String projectId;
    private String testcaseId;
    private String status; // queued, running, done, error
    private String result; // pass, fail, null
    private String createdAt;
    private String startedAt;
    private String endedAt;
    private Object llmPlan;
    private Object summary;
}
