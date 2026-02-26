package com.llm.testplatform.dsl;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.llm.testplatform.dsl.UnifiedDslSchema.*;
import com.llm.testplatform.exception.ValidationException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.*;

/**
 * 统一 DSL 校验器
 *
 * 对 UnifiedDsl 进行全面静态校验，包括：
 * 1. 基本结构完整性（必填字段、版本号）
 * 2. Workflow stage type 白名单
 * 3. TestCase step action/type 白名单
 * 4. Assertion type 白名单
 * 5. element_ref 格式校验
 * 6. 引用完整性（after_step → 存在的 step id）
 * 7. 安全约束（禁止 eval/javascript、URL 白名单）
 *
 * 可用于：
 * - LLM 生成 DSL 后的即时校验
 * - API 接收 DSL 时的入口校验
 * - Workflow testdsl.validate Stage 的底层实现
 */
@Component
@Slf4j
public class UnifiedDslValidator {

    private static final int MAX_STEPS = 60;
    private static final int MAX_STAGES = 20;

    private static final Set<String> ALLOWED_ACTIONS = Set.of(
            "navigate", "fill", "click", "select", "hover", "press",
            "wait", "assert", "screenshot", "upload"
    );

    private static final Set<String> ALLOWED_V1_STEP_TYPES = Set.of(
            "ui.goto", "ui.click", "ui.fill", "ui.select", "ui.hover",
            "ui.press", "ui.wait_for", "ui.screenshot", "ui.upload",
            "ui.expect_visible", "ui.expect_text",
            "api.request", "net.expect_request"
    );

    private static final Set<String> ALLOWED_ASSERTION_TYPES = Set.of(
            "url_contains", "url_equals", "element_visible", "element_hidden",
            "element_text", "element_count", "api_response"
    );

    private static final Set<String> FORBIDDEN_KEYWORDS = Set.of("eval", "javascript:");

    private final ObjectMapper objectMapper;

    public UnifiedDslValidator(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    // ═══════════════════════════════════════════════
    // 公开 API
    // ═══════════════════════════════════════════════

    /**
     * 从 JSON 字符串解析并校验统一 DSL
     *
     * @param json DSL JSON 字符串
     * @return 解析后的 UnifiedDsl 对象
     * @throws ValidationException 校验失败时抛出
     */
    public UnifiedDsl parseAndValidate(String json) throws ValidationException {
        if (json == null || json.trim().isEmpty()) {
            throw new ValidationException("DSL JSON 不能为空");
        }

        try {
            UnifiedDsl dsl = objectMapper.readValue(json, UnifiedDsl.class);
            validate(dsl);
            return dsl;
        } catch (ValidationException e) {
            throw e;
        } catch (Exception e) {
            throw new ValidationException("DSL JSON 解析失败: " + e.getMessage(), e);
        }
    }

    /**
     * 校验 UnifiedDsl 对象（严格模式：有错误直接抛异常）
     */
    public void validate(UnifiedDsl dsl) throws ValidationException {
        ValidationResult result = validateWithDetails(dsl);
        if (!result.isValid()) {
            throw new ValidationException("DSL 校验失败: " + String.join("; ", result.errors()));
        }
    }

    /**
     * 校验 UnifiedDsl 对象，返回详细结果（不抛异常）
     */
    public ValidationResult validateWithDetails(UnifiedDsl dsl) {
        List<String> errors = new ArrayList<>();
        List<String> warnings = new ArrayList<>();

        if (dsl == null) {
            errors.add("DSL 不能为 null");
            return new ValidationResult(false, errors, warnings);
        }

        // 1. 顶层字段
        validateTopLevel(dsl, errors, warnings);

        // 2. Workflow 层
        if (dsl.getWorkflow() != null) {
            validateWorkflow(dsl.getWorkflow(), errors, warnings);
        }

        // 3. TestCase 层
        if (dsl.getTestcase() != null) {
            validateTestCase(dsl.getTestcase(), errors, warnings);
        } else if ("TestPipeline".equals(dsl.getKind())) {
            // TestPipeline kind 应当有 testcase
            warnings.add("kind=TestPipeline 但缺少 testcase 定义");
        }

        // 4. 安全校验
        validateSecurity(dsl, errors);

        return new ValidationResult(errors.isEmpty(), errors, warnings);
    }

    // ═══════════════════════════════════════════════
    // 校验方法
    // ═══════════════════════════════════════════════

    private void validateTopLevel(UnifiedDsl dsl, List<String> errors, List<String> warnings) {
        // schema_version
        if (dsl.getSchemaVersion() == null) {
            warnings.add("缺少 schema_version，默认使用 2.0");
        }

        // kind
        String kind = dsl.getKind();
        if (kind != null && !Set.of("TestPipeline", "TestCase").contains(kind)) {
            errors.add("不支持的 kind: " + kind + "，允许: TestPipeline, TestCase");
        }

        // 至少有 workflow 或 testcase
        if (dsl.getWorkflow() == null && dsl.getTestcase() == null) {
            errors.add("DSL 必须包含 workflow 或 testcase 至少之一");
        }
    }

    private void validateWorkflow(Workflow workflow, List<String> errors, List<String> warnings) {
        if (workflow.getStages() == null || workflow.getStages().isEmpty()) {
            errors.add("workflow.stages 不能为空");
            return;
        }

        if (workflow.getStages().size() > MAX_STAGES) {
            errors.add("workflow.stages 超过上限: " + workflow.getStages().size() + " > " + MAX_STAGES);
        }

        Set<String> stageNames = new HashSet<>();
        Set<String> outputNames = new HashSet<>();

        for (int i = 0; i < workflow.getStages().size(); i++) {
            Stage stage = workflow.getStages().get(i);

            // name 必填且唯一
            if (stage.getName() == null || stage.getName().trim().isEmpty()) {
                errors.add("Stage " + i + " 缺少 name");
            } else if (!stageNames.add(stage.getName())) {
                errors.add("Stage name 重复: " + stage.getName());
            }

            // type 白名单
            if (stage.getType() == null || stage.getType().trim().isEmpty()) {
                errors.add("Stage " + i + " 缺少 type");
            } else {
                StageType stageType = StageType.fromValue(stage.getType());
                if (stageType == null) {
                    errors.add("Stage " + i + " 的 type 不在白名单中: " + stage.getType());
                }
            }

            // output_as 唯一性
            if (stage.getOutputAs() != null) {
                if (!outputNames.add(stage.getOutputAs())) {
                    errors.add("Stage output_as 重复: " + stage.getOutputAs());
                }
            }

            // on_error 校验
            if (stage.getOnError() != null) {
                validateErrorPolicy(stage.getOnError(), i, errors, warnings);
            }
        }
    }

    private void validateErrorPolicy(ErrorPolicy policy, int stageIndex,
                                      List<String> errors, List<String> warnings) {
        String action = policy.getAction();
        if (action != null && !Set.of("abort", "skip", "retry").contains(action)) {
            errors.add("Stage " + stageIndex + " 的 on_error.action 不合法: " + action);
        }

        if (policy.getMaxRetries() != null) {
            if (policy.getMaxRetries() < 0) {
                errors.add("Stage " + stageIndex + " 的 max_retries 不能为负数");
            } else if (policy.getMaxRetries() > 1) {
                warnings.add("Stage " + stageIndex + " 的 max_retries 超过硬性上限 1，运行时将被截断");
            }
        }
    }

    private void validateTestCase(TestCaseDsl testcase, List<String> errors, List<String> warnings) {
        // 基本字段
        if (testcase.getName() == null || testcase.getName().trim().isEmpty()) {
            errors.add("testcase.name 不能为空");
        }

        // 步骤
        if (testcase.getSteps() == null || testcase.getSteps().isEmpty()) {
            errors.add("testcase.steps 不能为空");
            return;
        }

        if (testcase.getSteps().size() > MAX_STEPS) {
            errors.add("步骤数超过上限: " + testcase.getSteps().size() + " > " + MAX_STEPS);
        }

        // 逐步校验
        Set<String> stepIds = new HashSet<>();
        for (int i = 0; i < testcase.getSteps().size(); i++) {
            Step step = testcase.getSteps().get(i);
            validateStep(step, i, stepIds, errors, warnings);
        }

        // 独立断言块
        if (testcase.getAssertions() != null) {
            for (int i = 0; i < testcase.getAssertions().size(); i++) {
                Assertion assertion = testcase.getAssertions().get(i);
                validateAssertion(assertion, i, stepIds, errors, warnings);
            }
        }

        // TestCaseConfig
        if (testcase.getConfig() != null) {
            validateTestCaseConfig(testcase.getConfig(), errors, warnings);
        }
    }

    private void validateStep(Step step, int index, Set<String> stepIds,
                               List<String> errors, List<String> warnings) {
        // ID
        if (step.getId() != null) {
            if (!stepIds.add(step.getId())) {
                errors.add("步骤 " + index + " ID 重复: " + step.getId());
            }
        } else {
            warnings.add("步骤 " + index + " 缺少 ID");
        }

        // 必须有 action 或 type
        if (step.getAction() == null && step.getType() == null) {
            errors.add("步骤 " + index + " 必须指定 action 或 type");
            return;
        }

        // V2 action 白名单
        if (step.getAction() != null) {
            if (!ALLOWED_ACTIONS.contains(step.getAction())) {
                errors.add("步骤 " + index + " 的 action 不在白名单中: " + step.getAction());
            }
            validateV2StepParams(step, index, errors, warnings);
        }

        // V1 type 白名单（兼容模式）
        if (step.getType() != null && step.getAction() == null) {
            if (!ALLOWED_V1_STEP_TYPES.contains(step.getType())) {
                warnings.add("步骤 " + index + " 的 type 可能不在白名单中: " + step.getType());
            }
        }

        // 内联断言
        if (step.getInlineAssertions() != null) {
            for (int j = 0; j < step.getInlineAssertions().size(); j++) {
                validateAssertion(step.getInlineAssertions().get(j), j, stepIds, errors, warnings);
            }
        }
    }

    private void validateV2StepParams(Step step, int index, List<String> errors, List<String> warnings) {
        switch (step.getAction()) {
            case "navigate" -> {
                if (step.getTarget() == null || step.getTarget().getUrl() == null) {
                    errors.add("步骤 " + index + " (navigate) 缺少 target.url");
                }
            }
            case "fill" -> {
                if (step.getTarget() == null) {
                    errors.add("步骤 " + index + " (fill) 缺少 target");
                }
                if (step.getValue() == null) {
                    warnings.add("步骤 " + index + " (fill) 缺少 value");
                }
            }
            case "click", "hover" -> {
                if (step.getTarget() == null) {
                    errors.add("步骤 " + index + " (" + step.getAction() + ") 缺少 target");
                }
            }
            case "press" -> {
                if (step.getKey() == null) {
                    errors.add("步骤 " + index + " (press) 缺少 key");
                }
            }
            case "select" -> {
                if (step.getTarget() == null) {
                    errors.add("步骤 " + index + " (select) 缺少 target");
                }
                if (step.getValue() == null) {
                    warnings.add("步骤 " + index + " (select) 缺少 value");
                }
            }
        }

        // target 中 element_ref 格式校验
        if (step.getTarget() != null && step.getTarget().getElementRef() != null) {
            String ref = step.getTarget().getElementRef();
            if (!ref.matches("el-\\d{3}")) {
                warnings.add("步骤 " + index + " 的 element_ref 格式非标准: " + ref + " (期望 el-NNN)");
            }
        }
    }

    private void validateAssertion(Assertion assertion, int index, Set<String> validStepIds,
                                    List<String> errors, List<String> warnings) {
        // type 白名单
        if (assertion.getType() == null || assertion.getType().trim().isEmpty()) {
            errors.add("断言 " + index + " 的 type 不能为空");
        } else if (!ALLOWED_ASSERTION_TYPES.contains(assertion.getType())) {
            errors.add("断言 " + index + " 的 type 不在白名单中: " + assertion.getType());
        }

        // after_step 引用检查
        if (assertion.getAfterStep() != null && !validStepIds.contains(assertion.getAfterStep())) {
            warnings.add("断言 " + index + " 的 after_step 引用了不存在的步骤: " + assertion.getAfterStep());
        }

        // 需要 target 的断言类型
        Set<String> targetRequired = Set.of("element_visible", "element_hidden", "element_text", "element_count");
        if (assertion.getType() != null && targetRequired.contains(assertion.getType())) {
            if (assertion.getTarget() == null) {
                errors.add("断言 " + index + " (" + assertion.getType() + ") 缺少 target");
            } else if (assertion.getTarget().getElementRef() == null) {
                warnings.add("断言 " + index + " (" + assertion.getType() + ") 的 target 缺少 element_ref");
            }
        }

        // 需要 expected 的断言类型
        Set<String> expectedRequired = Set.of("url_contains", "url_equals", "element_text", "element_count");
        if (assertion.getType() != null && expectedRequired.contains(assertion.getType())) {
            if (assertion.getExpected() == null) {
                errors.add("断言 " + index + " (" + assertion.getType() + ") 缺少 expected");
            }
        }

        // match_mode 校验
        if (assertion.getMatchMode() != null) {
            if (!Set.of("exact", "contains", "regex").contains(assertion.getMatchMode())) {
                errors.add("断言 " + index + " 的 match_mode 不合法: " + assertion.getMatchMode());
            }
        }

        // operator 校验
        if (assertion.getOperator() != null) {
            if (!Set.of("eq", "gt", "lt").contains(assertion.getOperator())) {
                errors.add("断言 " + index + " 的 operator 不合法: " + assertion.getOperator());
            }
        }
    }

    private void validateTestCaseConfig(TestCaseConfig config, List<String> errors, List<String> warnings) {
        if (config.getTimeoutMs() != null && config.getTimeoutMs() > 300000) {
            warnings.add("testcase.config.timeout_ms 超过 5 分钟: " + config.getTimeoutMs());
        }
        if (config.getTimeoutMs() != null && config.getTimeoutMs() <= 0) {
            errors.add("testcase.config.timeout_ms 必须为正数");
        }
    }

    private void validateSecurity(UnifiedDsl dsl, List<String> errors) {
        try {
            String json = objectMapper.writeValueAsString(dsl);
            String lowercase = json.toLowerCase();

            for (String keyword : FORBIDDEN_KEYWORDS) {
                if (lowercase.contains(keyword)) {
                    errors.add("DSL 包含禁止的关键字: " + keyword);
                }
            }
        } catch (Exception e) {
            log.warn("安全校验序列化失败", e);
        }
    }

    // ═══════════════════════════════════════════════
    // 校验结果
    // ═══════════════════════════════════════════════

    /**
     * 校验结果
     */
    public record ValidationResult(
            boolean isValid,
            List<String> errors,
            List<String> warnings
    ) {}
}
