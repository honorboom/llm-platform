package com.llm.testplatform.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 项目实体
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Project {

    private String id;
    private String name;
    private String baseUrl;
    private List<String> allowedDomains;
    private List<String> urls;  // 项目配置的URL列表（用于自动分析页面快照）
    private String environment; // test, stage, prod
    private String description;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}

