package com.llm.testplatform.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 工件 DTO
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ArtifactDto {
    private String id;
    private String runId;
    private String type; // trace, screenshot, network, api_dump, log
    private String path;
    private Object meta;
}
