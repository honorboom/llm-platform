package com.llm.testplatform.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * 工件实体（trace、截图、网络请求等）
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Artifact {

    private String id;
    private String runId;
    private ArtifactType type;
    private String fileName;
    private String filePath;
    private Long fileSize;
    private String stepId;
    private String metaJson;
    private LocalDateTime createdAt;

    public enum ArtifactType {
        TRACE, SCREENSHOT, NETWORK, API_DUMP, LOG
    }
}

