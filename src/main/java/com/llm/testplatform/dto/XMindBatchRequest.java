package com.llm.testplatform.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * XMind 批量 URL 生成请求
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class XMindBatchRequest {
    private String projectId;
    private List<String> urls;
    private XMindConfig config;
}
