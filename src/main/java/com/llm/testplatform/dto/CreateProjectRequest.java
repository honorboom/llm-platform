package com.llm.testplatform.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 创建项目请求
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CreateProjectRequest {
    private String name;
    private String baseUrl;
    private List<String> allowedDomains;
    private String environment; // test, stage, prod
    private String description;
}
