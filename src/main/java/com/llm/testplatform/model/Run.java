package com.llm.testplatform.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * 测试运行实体
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Run {

    private String id;
    private String projectId;
    private String testcaseId;
    private RunStatus status;
    private RunResult result;
    private Long durationMs;
    private String triggeredBy;
    private LocalDateTime startedAt;
    private LocalDateTime endedAt;
    private String llmPlanJson;
    private String summaryJson;
    private String budgetUsedJson;
    private String error;  // 执行错误信息
    private String callbackSessionId;  // 关联的对话会话 ID（用于执行完成回调）
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    public enum RunStatus {
        QUEUED, RUNNING, DONE, ERROR
    }

    public enum RunResult {
        PASS, FAIL, ERROR
    }
}

