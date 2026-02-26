package com.llm.testplatform.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * XMind 生成任务实体
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class XMindTask {

    private String id;
    private String projectId;
    private String sourceType;   // SNAPSHOT, RECORDING, BATCH, COMBINED
    private String status;       // PENDING, GENERATING, COMPLETED, FAILED

    // 输入源引用
    private String snapshotIds;   // JSON 字符串
    private String recordingIds;  // JSON 字符串
    private String urlList;       // JSON 字符串

    // 配置
    private String configJson;
    private String customRequirements;

    // 输出
    private String resultJson;
    private String filePath;
    private Long fileSize;

    // 统计
    private Integer totalModules;
    private Integer totalCases;
    private Long generationDurationMs;

    // 审计
    private String promptHash;
    private String errorMessage;

    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    public enum SourceType {
        SNAPSHOT, RECORDING, BATCH, COMBINED
    }

    public enum Status {
        PENDING, GENERATING, COMPLETED, FAILED
    }
}
