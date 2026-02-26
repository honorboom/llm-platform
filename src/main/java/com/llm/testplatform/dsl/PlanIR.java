package com.llm.testplatform.dsl;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonPropertyOrder;
import lombok.*;

import java.util.List;
import java.util.Map;

/**
 * Plan IR（中间表示）数据模型
 *
 * LLM 通过 tool_use 输出此结构，由 PlanIrCompiler 确定性编译为 Canonical Test DSL。
 * 设计原则：
 * - 最小自由度：LLM 只选模板 + 填参数 + 引用 element_id
 * - 全部 additionalProperties = false（在 JSON Schema 层约束，Java 层不标注 ignoreUnknown）
 * - 所有 UI 操作必须引用 element_ref，仅 navigate/screenshot/wait 例外
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public class PlanIR {

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    @JsonPropertyOrder({"ir_version", "recording_ref", "snapshot_ref", "intent", "config", "data_profile", "steps", "assertions", "boundary_test_variants"})
    public static class Plan {
        @JsonProperty("ir_version")
        @Builder.Default
        private String irVersion = "1.0";

        @JsonProperty("recording_ref")
        private String recordingRef;  // 关联的 recording_id（录制加固场景）

        @JsonProperty("snapshot_ref")
        private String snapshotRef;

        private Intent intent;
        private Config config;

        @JsonProperty("data_profile")
        private Map<String, String> dataProfile;

        private List<Step> steps;
        private List<Assertion> assertions;

        @JsonProperty("boundary_test_variants")
        private List<BoundaryTestVariant> boundaryTestVariants;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    @JsonPropertyOrder({"summary", "tags"})
    public static class Intent {
        private String summary;
        private List<String> tags;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    @JsonPropertyOrder({"base_url", "timeout_ms"})
    public static class Config {
        @JsonProperty("base_url")
        private String baseUrl;

        @JsonProperty("timeout_ms")
        private Integer timeoutMs;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    @JsonPropertyOrder({"action", "element_ref", "value", "description", "fallback_selector"})
    public static class Step {
        private String action;

        @JsonProperty("element_ref")
        private String elementRef;

        private String value;
        private String description;

        @JsonProperty("fallback_selector")
        private FallbackSelector fallbackSelector;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class FallbackSelector {
        private String selector;
        private String reason;
        @Builder.Default
        private Boolean fragile = true;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    @JsonPropertyOrder({"type", "element_ref", "expected", "match_mode", "operator", "description"})
    public static class Assertion {
        private String type;

        @JsonProperty("element_ref")
        private String elementRef;

        private Object expected;

        @JsonProperty("match_mode")
        private String matchMode;

        private String operator;
        private String description;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    @JsonPropertyOrder({"variant_name", "target_step_index", "boundary_value", "boundary_type", "expected_behavior", "expected_message"})
    public static class BoundaryTestVariant {
        @JsonProperty("variant_name")
        private String variantName;

        @JsonProperty("target_step_index")
        private Integer targetStepIndex;

        @JsonProperty("boundary_value")
        private String boundaryValue;

        @JsonProperty("boundary_type")
        private String boundaryType;

        @JsonProperty("expected_behavior")
        private String expectedBehavior;

        @JsonProperty("expected_message")
        private String expectedMessage;
    }
}
