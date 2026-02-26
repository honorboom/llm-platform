package com.llm.testplatform.model;

import lombok.Data;
import lombok.Builder;
import lombok.NoArgsConstructor;
import lombok.AllArgsConstructor;
import java.time.LocalDateTime;

/**
 * 页面快照实体
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PageSnapshot {
    private String id;
    private String projectId;
    private String sessionId;
    private String url;
    private String urlHash;
    private String title;
    private String description;

    // JSON 字符串字段
    private String pageStructure;
    private String interactiveElements;
    private String forms;
    private String navigationLinks;
    private String metaInfo;

    private String analysisStatus;
    private String analysisError;
    private LocalDateTime analysisTimestamp;

    private Integer version;
    private Boolean isLatest;

    private Integer totalElements;
    private Integer formCount;
    private Integer linkCount;

    private Integer usedInScripts;
    private LocalDateTime lastUsedAt;

    private String screenshotPath; // 快照截图 PNG 文件路径

    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
