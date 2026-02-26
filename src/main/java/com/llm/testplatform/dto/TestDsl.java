package com.llm.testplatform.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.Map;

/**
 * Test DSL 结构定义
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
@JsonInclude(JsonInclude.Include.NON_NULL)
public class TestDsl {

    private Meta meta;
    private Map<String, Object> data; // 模板变量
    private Map<String, Object> schemas; // JSON Schema 定义
    private Budget budgets;
    private List<Step> steps;

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class Meta {
        private String name;
        private String description;
        private List<String> tags;
        private Integer version; // 应为 1
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class Budget {
        @Builder.Default
        private Integer maxSteps = 60;

        @Builder.Default
        private Integer maxSeconds = 180;

        @Builder.Default
        private Integer maxApiCalls = 50;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class Step {
        private String id; // s1, s2, ...
        private String type; // ui.goto, ui.click, api.request, net.expect_request, ...
        private Map<String, Object> params; // 步骤参数（动态结构）

        // 便捷字段访问（可选）
        public String getParamAsString(String key) {
            Object val = params.get(key);
            return val != null ? val.toString() : null;
        }

        public Map<String, Object> getParamAsMap(String key) {
            return (Map<String, Object>) params.get(key);
        }
    }
}
