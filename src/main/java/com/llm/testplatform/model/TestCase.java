package com.llm.testplatform.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 测试用例实体
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class TestCase {

    private String id;
    private String projectId;
    private String name;
    private String description;
    private List<String> tags;
    private Integer version;
    private String dslJson;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}

