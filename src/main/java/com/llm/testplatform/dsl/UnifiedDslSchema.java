package com.llm.testplatform.dsl;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.*;

import java.util.List;
import java.util.Map;

/**
 * 统一 DSL 数据模型
 *
 * 一套 DSL（单一来源），两层语义（Workflow + TestCase），多阶段执行器（Pipeline）。
 * LLM 只产 DSL，不直接写代码；Runner 解释/编译执行；平台负责资产、权限、审计、结果聚合。
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public class UnifiedDslSchema {

    // ═══════════════════════════════════════════════
    // 顶层文档
    // ═══════════════════════════════════════════════

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class UnifiedDsl {
        @JsonProperty("schema_version")
        @Builder.Default
        private String schemaVersion = "2.0";

        /** TestPipeline（含 workflow + testcase）或 TestCase（仅 testcase） */
        @Builder.Default
        private String kind = "TestPipeline";

        private Metadata metadata;

        /** 第一层：Pipeline 编排 */
        private Workflow workflow;

        /** 第二层：用例语义 */
        private TestCaseDsl testcase;
    }

    // ═══════════════════════════════════════════════
    // 元数据
    // ═══════════════════════════════════════════════

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class Metadata {
        private String id;
        private String name;
        @JsonProperty("project_id")
        private String projectId;
        @JsonProperty("created_by")
        private String createdBy;
        @JsonProperty("created_at")
        private String createdAt;
        private List<String> tags;
        @Builder.Default
        private Integer version = 1;
        @JsonProperty("parent_version")
        private Integer parentVersion;

        /** 生成此 DSL 时的 prompt 哈希（可复现性审计） */
        @JsonProperty("prompt_hash")
        private String promptHash;

        /** LLM 生成参数（可复现性） */
        @JsonProperty("model_config")
        private ModelConfig modelConfig;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class ModelConfig {
        @Builder.Default
        private String model = "claude-opus-4-6";
        @Builder.Default
        private Double temperature = 0.0;
        private Integer seed;
    }

    // ═══════════════════════════════════════════════
    // 第一层：Workflow（Pipeline 编排）
    // ═══════════════════════════════════════════════

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class Workflow {
        private Map<String, Object> variables;
        private List<Stage> stages;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class Stage {
        private String name;
        /** 白名单 stage type: snapshot.capture, snapshot.analyze, testcase.execute, artifact.publish, testdsl.validate */
        private String type;
        private Map<String, Object> input;
        @JsonProperty("output_as")
        private String outputAs;
        @JsonProperty("on_error")
        private ErrorPolicy onError;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class ErrorPolicy {
        /** retry | skip | abort */
        @Builder.Default
        private String action = "abort";
        /** 硬性上限 <= 1 */
        @JsonProperty("max_retries")
        @Builder.Default
        private Integer maxRetries = 0;
        /** 仅对这些错误码重试 */
        @JsonProperty("error_codes")
        private List<String> errorCodes;
    }

    // ═══════════════════════════════════════════════
    // 第二层：TestCase（用例语义）
    // ═══════════════════════════════════════════════

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class TestCaseDsl {
        private String id;
        private String name;
        private String description;

        private TestCaseConfig config;
        private Map<String, Object> data;
        private List<Precondition> preconditions;
        private List<Step> steps;
        /** 独立断言块：不嵌在 step 中，通过 after_step 关联 */
        private List<Assertion> assertions;
        private List<Postcondition> postconditions;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class TestCaseConfig {
        @JsonProperty("base_url")
        private String baseUrl;
        @JsonProperty("timeout_ms")
        @Builder.Default
        private Integer timeoutMs = 30000;
        private String locale;
        private String timezone;
        @JsonProperty("trace_enabled")
        @Builder.Default
        private Boolean traceEnabled = true;
        @JsonProperty("screenshot_on_failure")
        @Builder.Default
        private Boolean screenshotOnFailure = true;
        @JsonProperty("screenshot_on_every_step")
        @Builder.Default
        private Boolean screenshotOnEveryStep = false;
    }

    // ─── Step（步骤定义） ───

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class Step {
        private String id;
        /** 白名单 action: navigate, fill, click, select, hover, press, wait, screenshot, assert, upload */
        private String action;
        private String description;
        /** 元素目标（通过 element_ref 引用 Element Registry） */
        private StepTarget target;
        /** fill/select 的值 */
        private String value;
        /** press 的键 */
        private String key;
        /** 等待条件 */
        @JsonProperty("wait")
        private WaitCondition waitCondition;
        /** step 内联断言（可选，简单场景用） */
        @JsonProperty("inline_assertions")
        private List<Assertion> inlineAssertions;

        // ── 向下兼容旧 DSL 的字段 ──
        /** 旧字段：步骤类型（如 ui.goto, ui.click） */
        private String type;
        /** 旧字段：参数 map */
        private Map<String, Object> parameters;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class StepTarget {
        /** 引用 Element Registry 中的 element_id */
        @JsonProperty("element_ref")
        private String elementRef;
        /** 引用快照 ID */
        @JsonProperty("snapshot_ref")
        private String snapshotRef;
        /** 引用 API 观察 ID */
        @JsonProperty("api_ref")
        private String apiRef;
        /** navigate 的 URL */
        private String url;
        /** 向下兼容：原始选择器字符串 */
        private String selector;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class WaitCondition {
        /** networkidle | load | domcontentloaded | element_visible | navigation */
        private String type;
        @JsonProperty("timeout_ms")
        @Builder.Default
        private Integer timeoutMs = 10000;
        @JsonProperty("url_contains")
        private String urlContains;
    }

    // ─── Assertion（断言定义） ───

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class Assertion {
        private String id;
        /** 关联到哪个 step 之后执行（独立断言块用） */
        @JsonProperty("after_step")
        private String afterStep;
        /** 白名单类型: url_contains, url_equals, element_visible, element_hidden,
         *  element_text, element_count, api_response */
        private String type;
        private String description;
        private AssertionTarget target;
        private Object expected;
        /** exact | contains | regex (用于 element_text) */
        @JsonProperty("match_mode")
        private String matchMode;
        /** gt | lt | eq (用于 element_count) */
        private String operator;
        @JsonProperty("timeout_ms")
        private Integer timeoutMs;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class AssertionTarget {
        @JsonProperty("element_ref")
        private String elementRef;
        @JsonProperty("snapshot_ref")
        private String snapshotRef;
        @JsonProperty("api_ref")
        private String apiRef;
        /** API 响应中的 JSONPath */
        @JsonProperty("body_path")
        private String bodyPath;
    }

    // ─── Precondition / Postcondition ───

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class Precondition {
        /** page_loaded | auth_valid | environment_ready */
        private String type;
        private String description;
        private Map<String, Object> params;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class Postcondition {
        /** cleanup_session | database_verify */
        private String type;
        private String description;
        private Map<String, Object> params;
    }

    // ═══════════════════════════════════════════════
    // 枚举定义（白名单）
    // ═══════════════════════════════════════════════

    /** Stage type 白名单 */
    public enum StageType {
        SNAPSHOT_CAPTURE("snapshot.capture"),
        SNAPSHOT_ANALYZE("snapshot.analyze"),
        TESTCASE_EXECUTE("testcase.execute"),
        TESTDSL_VALIDATE("testdsl.validate"),
        ARTIFACT_PUBLISH("artifact.publish"),
        DATA_SEED("data.seed"),
        RECORDING_START("recording.start"),
        RECORDING_STOP("recording.stop"),
        RECORDING_HARDEN("recording.harden");

        @Getter
        private final String value;
        StageType(String value) { this.value = value; }
        public static StageType fromValue(String v) {
            for (StageType t : values()) if (t.value.equals(v)) return t;
            return null;
        }
    }

    /** Step action 白名单 */
    public enum ActionType {
        NAVIGATE("navigate"),
        FILL("fill"),
        CLICK("click"),
        SELECT("select"),
        HOVER("hover"),
        PRESS("press"),
        WAIT("wait"),
        ASSERT("assert"),
        SCREENSHOT("screenshot"),
        UPLOAD("upload");

        @Getter
        private final String value;
        ActionType(String value) { this.value = value; }
        public static ActionType fromValue(String v) {
            for (ActionType t : values()) if (t.value.equals(v)) return t;
            return null;
        }
    }

    /** Assertion type 白名单 */
    public enum AssertionType {
        URL_CONTAINS("url_contains"),
        URL_EQUALS("url_equals"),
        ELEMENT_VISIBLE("element_visible"),
        ELEMENT_HIDDEN("element_hidden"),
        ELEMENT_TEXT("element_text"),
        ELEMENT_COUNT("element_count"),
        API_RESPONSE("api_response");

        @Getter
        private final String value;
        AssertionType(String value) { this.value = value; }
        public static AssertionType fromValue(String v) {
            for (AssertionType t : values()) if (t.value.equals(v)) return t;
            return null;
        }
    }

    /** 错误码体系 */
    public enum ErrorCode {
        TIMEOUT("TIMEOUT", true),
        NAVIGATION_FAILED("NAVIGATION_FAILED", true),
        ELEMENT_NOT_FOUND("ELEMENT_NOT_FOUND", false),
        SCHEMA_INVALID("SCHEMA_INVALID", false),
        CONTAINER_OOM("CONTAINER_OOM", false),
        CONTAINER_TIMEOUT("CONTAINER_TIMEOUT", false),
        AUTH_FAILED("AUTH_FAILED", false),
        URL_BLOCKED("URL_BLOCKED", false),
        ARTIFACT_UPLOAD_FAILED("ARTIFACT_UPLOAD_FAILED", true),
        ASSERTION_FAILED("ASSERTION_FAILED", false);

        @Getter private final String code;
        @Getter private final boolean retryable;
        ErrorCode(String code, boolean retryable) {
            this.code = code;
            this.retryable = retryable;
        }
    }
}
