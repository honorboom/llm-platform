package com.llm.testplatform.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * XMind 生成配置
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class XMindConfig {
    @Builder.Default
    private Integer depth = 4;                                          // 用例树深度 3-5

    @Builder.Default
    private List<String> scenarioTypes = List.of(                       // 场景类型
            "positive", "negative", "boundary");

    private String customRequirements;                                   // 用户自定义需求
}
