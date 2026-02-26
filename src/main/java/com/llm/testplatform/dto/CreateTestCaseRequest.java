package com.llm.testplatform.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 创建测试用例请求
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CreateTestCaseRequest {
    private String projectId;
    private String name;
    private String description;
    private List<String> tags;
    private String dslJson;
}
