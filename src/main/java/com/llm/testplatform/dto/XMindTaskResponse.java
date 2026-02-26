package com.llm.testplatform.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * XMind 任务响应
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class XMindTaskResponse {
    private String taskId;
    private String projectId;
    private String sourceType;
    private String status;
    private Integer totalModules;
    private Integer totalCases;
    private Long generationDurationMs;
    private Long fileSize;
    private String errorMessage;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    public static XMindTaskResponse from(com.llm.testplatform.model.XMindTask task) {
        return XMindTaskResponse.builder()
                .taskId(task.getId())
                .projectId(task.getProjectId())
                .sourceType(task.getSourceType())
                .status(task.getStatus())
                .totalModules(task.getTotalModules())
                .totalCases(task.getTotalCases())
                .generationDurationMs(task.getGenerationDurationMs())
                .fileSize(task.getFileSize())
                .errorMessage(task.getErrorMessage())
                .createdAt(task.getCreatedAt())
                .updatedAt(task.getUpdatedAt())
                .build();
    }
}
