package com.llm.testplatform.dsl;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.*;

import java.util.*;

/**
 * DSL 范式数据模型
 * 基于规范文档的完整实现
 *
 * 注意：所有内部类不再标注 @JsonIgnoreProperties(ignoreUnknown = true)，
 * 额外字段会导致反序列化失败，从而在校验阶段就拒绝非法 DSL。
 */
public class DslSchema {

    /**
     * 顶层 DSL 定义
     */
    @lombok.Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class TestCase {
        private String id;
        private String name;
        private String description;
        private String purpose;
        private List<String> tags;
        @JsonProperty("dsl_version")
        @Builder.Default
        private String dslVersion = "1.0";
        private Metadata metadata;
        private Environments environments;
        private TestData data;
        private List<Precondition> preconditions;
        private List<Step> steps;
        private List<Postcondition> postconditions;
        private Config config;
    }

    /**
     * 元数据
     */
    @lombok.Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class Metadata {
        private String testcaseId;
        private Integer version;
        private String createdAt;
        private String updatedAt;
        private String createdBy;
    }

    /**
     * 环境配置
     */
    @lombok.Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class Environments {
        @JsonProperty("required_auth")
        private String requiredAuth;
        private List<String> environments;
        private Map<String, String> env;
    }

    /**
     * 数据定义 (重命名为 TestData 避免与 @Data 注解冲突)
     */
    @lombok.Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class TestData {
        private Map<String, Object> values;
        private Map<String, DataVariable> variables;
    }

    /**
     * 数据变量定义
     */
    @lombok.Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class DataVariable {
        private String type;  // string, number, boolean, array, object
        private Object defaultValue;
        private List<Object> variations;
        private String description;
    }

    /**
     * 前置条件
     */
    @lombok.Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class Precondition {
        private String type;  // page_loaded, auth_valid, environment_ready, database_state
        private String description;
        private Map<String, Object> params;
    }

    /**
     * 步骤定义 - 核心
     */
    @lombok.Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class Step {
        private String id;
        private Integer index;
        private String type;  // ui.goto, ui.click, ui.fill, ui.expect_visible, net.expect_request
        private String description;
        private Map<String, Object> parameters;
        private StepTimeout timeout;
        private StepRetry retry;
        private List<Assertion> assertions;
        private String expectedResult;
        private Map<String, Object> preconditions;
    }

    /**
     * 步骤超时配置
     */
    @lombok.Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class StepTimeout {
        @JsonProperty("timeout_ms")
        private Integer timeoutMs = 5000;
    }

    /**
     * 步骤重试配置
     */
    @lombok.Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class StepRetry {
        @JsonProperty("max_retries")
        private Integer maxRetries = 3;
        @JsonProperty("backoff_ms")
        private Integer backoffMs = 1000;
        @JsonProperty("only_on_flaky_errors")
        private Boolean onlyOnFlakyErrors = true;
    }

    /**
     * 断言定义
     */
    @lombok.Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class Assertion {
        private String type;  // element_visible, element_text, response_status, api_called
        private String description;
        private Map<String, Object> params;
        private Object expectedValue;
        @JsonProperty("case_sensitive")
        @Builder.Default
        private Boolean caseSensitive = true;
    }

    /**
     * 后置条件
     */
    @lombok.Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class Postcondition {
        private String type;  // database_verify, analytics_logged
        private String description;
        private Map<String, Object> params;
    }

    /**
     * 全局配置
     */
    @lombok.Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class Config {
        @JsonProperty("timeout_total_ms")
        @Builder.Default
        private Integer totalTimeoutMs = 60000;
        @JsonProperty("retry_strategy")
        private RetryStrategy retryStrategy;
        @JsonProperty("trace_enabled")
        @Builder.Default
        private Boolean traceEnabled = true;
        @JsonProperty("video_on_failure")
        @Builder.Default
        private Boolean videoOnFailure = true;
        @JsonProperty("screenshot_on_every_step")
        @Builder.Default
        private Boolean screenshotOnEveryStep = false;
        @JsonProperty("snapshot_references")
        private List<SnapshotReference> snapshotReferences;
        @JsonProperty("api_observation_references")
        private List<ApiObservationReference> apiObservationReferences;
    }

    /**
     * 全局重试策略
     */
    @lombok.Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class RetryStrategy {
        @JsonProperty("max_retries")
        private Integer maxRetries = 3;
        @JsonProperty("backoff_ms")
        private Integer backoffMs = 2000;
        @JsonProperty("only_on_flaky_errors")
        private Boolean onlyOnFlakyErrors = true;
    }

    /**
     * 快照引用
     */
    @lombok.Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class SnapshotReference {
        @JsonProperty("snapshot_id")
        private String snapshotId;
        private String purpose;
        @JsonProperty("captured_at")
        private String capturedAt;
    }

    /**
     * API 观测引用
     */
    @lombok.Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ApiObservationReference {
        @JsonProperty("observation_id")
        private String observationId;
        private String purpose;
        @JsonProperty("api_pattern")
        private String apiPattern;
    }

    /**
     * Step 类型枚举
     */
    public enum StepType {
        // UI 步骤
        UI_GOTO("ui.goto"),
        UI_CLICK("ui.click"),
        UI_FILL("ui.fill"),
        UI_SELECT("ui.select"),
        UI_EXPECT_VISIBLE("ui.expect_visible"),
        UI_EXPECT_TEXT("ui.expect_text"),
        UI_EXPECT_ENABLED("ui.expect_enabled"),
        UI_WAIT_FOR("ui.wait_for"),
        UI_SCREENSHOT("ui.screenshot"),
        UI_HOVER("ui.hover"),
        UI_PRESS("ui.press"),
        UI_DRAG("ui.drag"),
        UI_UPLOAD("ui.upload"),

        // 网络步骤
        NET_EXPECT_REQUEST("net.expect_request"),
        NET_EXPECT_RESPONSE("net.expect_response"),

        // API 步骤
        API_REQUEST("api.request"),

        // 系统步骤
        SYS_ATTACH_TRACE("sys.attach_trace"),
        SYS_EXECUTE_SCRIPT("sys.execute_script");

        private final String value;

        StepType(String value) {
            this.value = value;
        }

        public String getValue() {
            return value;
        }

        public static StepType fromValue(String value) {
            for (StepType type : StepType.values()) {
                if (type.value.equals(value)) {
                    return type;
                }
            }
            return null;
        }
    }

    /**
     * 断言类型枚举
     */
    public enum AssertionType {
        ELEMENT_VISIBLE("element_visible"),
        ELEMENT_TEXT_CONTAINS("element_text_contains"),
        ELEMENT_TEXT_EQUALS("element_text_equals"),
        RESPONSE_STATUS("response_status"),
        RESPONSE_FIELD_EXISTS("response_field_exists"),
        RESPONSE_FIELD_EQUALS("response_field_equals"),
        API_CALLED("api_called"),
        API_RESPONSE_TIME("api_response_time"),
        ELEMENT_COUNT("element_count"),
        URL_CONTAINS("url_contains"),
        URL_MATCHES("url_matches");

        private final String value;

        AssertionType(String value) {
            this.value = value;
        }

        public String getValue() {
            return value;
        }

        public static AssertionType fromValue(String value) {
            for (AssertionType type : AssertionType.values()) {
                if (type.value.equals(value)) {
                    return type;
                }
            }
            return null;
        }
    }
}
