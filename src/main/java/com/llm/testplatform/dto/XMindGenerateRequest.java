package com.llm.testplatform.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * XMind 生成请求
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class XMindGenerateRequest {
    private String projectId;
    private String sourceType;          // SNAPSHOT / RECORDING / COMBINED
    private List<String> snapshotIds;
    private List<String> recordingIds;
    private XMindConfig config;
}
