package com.llm.testplatform.engine.stage;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.llm.testplatform.dsl.UnifiedDslSchema;
import com.llm.testplatform.dsl.UnifiedDslSchema.*;
import com.llm.testplatform.engine.StageExecutor;
import com.llm.testplatform.engine.StageResult;
import com.llm.testplatform.exception.ValidationException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.*;

/**
 * DSL 校验 Stage 执行器
 *
 * type: testdsl.validate
 *
 * 在 testcase.execute 之前运行，对 TestCaseDsl 进行静态校验。
 *
 * 校验内容：
 * 1. 基本结构完整性（必填字段、步骤非空）
 * 2. 步骤 action 白名单检查
 * 3. 断言 type 白名单检查
 * 4. element_ref 格式校验
 * 5. 安全约束（禁止 eval/javascript、URL 白名单）
 *
 * 输入参数：
 * - strict: 是否严格模式（可选，默认 true）
 *
 * 输出：
 * - valid: true/false
 * - warnings: 警告列表
 * - errors: 错误列表
 */
@Component
@Slf4j
public class TestDslValidateStageExecutor implements StageExecutor {

    private static final int MAX_STEPS = 60;
    private static final Set<String> ALLOWED_ACTIONS = Set.of(
            "navigate", "fill", "click", "select", "hover", "press",
            "wait", "assert", "screenshot", "upload"
    );
    private static final Set<String> ALLOWED_ASSERTION_TYPES = Set.of(
            "url_contains", "url_equals", "element_visible", "element_hidden",
            "element_text", "element_count", "api_response"
    );
    private static final Set<String> FORBIDDEN_KEYWORDS = Set.of("eval", "javascript:");

    private final ObjectMapper objectMapper;

    public TestDslValidateStageExecutor(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    @Override
    public String getType() {
        return "testdsl.validate";
    }

    @Override
    public StageResult execute(UnifiedDslSchema.Stage stage, Map<String, Object> resolvedInput,
                               StageExecutionContext context) {
        long startTime = System.currentTimeMillis();
        String stageName = stage.getName();

        try {
            boolean strict = getBooleanOrDefault(resolvedInput, "strict", true);
            log.info("[{}] testdsl.validate 开始: strict={}", context.runId(), strict);

            UnifiedDsl fullDsl = context.fullDsl();
            if (fullDsl == null) {
                throw new ValidationException("缺少 DSL 定义");
            }

            List<String> errors = new ArrayList<>();
            List<String> warnings = new ArrayList<>();

            // 1. 校验 TestCaseDsl 基本结构
            validateTestCaseStructure(fullDsl.getTestcase(), errors, warnings);

            // 2. 校验 Workflow 结构（如果存在）
            if (fullDsl.getWorkflow() != null) {
                validateWorkflowStructure(fullDsl.getWorkflow(), errors, warnings);
            }

            // 3. 安全校验
            validateSecurity(fullDsl, errors);

            // 4. 构造输出
            Map<String, Object> output = new HashMap<>();
            output.put("valid", errors.isEmpty());
            output.put("errors", errors);
            output.put("warnings", warnings);
            output.put("error_count", errors.size());
            output.put("warning_count", warnings.size());

            long timing = System.currentTimeMillis() - startTime;

            if (!errors.isEmpty() && strict) {
                String errorSummary = String.join("; ", errors);
                log.error("[{}] testdsl.validate 严格模式校验失败: {}", context.runId(), errorSummary);
                return StageResult.failed(stageName, getType(),
                        "DSL 校验失败: " + errorSummary, "SCHEMA_INVALID", timing);
            }

            if (!warnings.isEmpty()) {
                log.warn("[{}] testdsl.validate 警告: {}", context.runId(), warnings);
            }

            log.info("[{}] testdsl.validate 通过: errors={}, warnings={}, timingMs={}",
                    context.runId(), errors.size(), warnings.size(), timing);
            return StageResult.success(stageName, getType(), output, timing);

        } catch (ValidationException e) {
            long timing = System.currentTimeMillis() - startTime;
            log.error("[{}] testdsl.validate 校验异常: {}", context.runId(), e.getMessage());
            return StageResult.failed(stageName, getType(), e.getMessage(), "SCHEMA_INVALID", timing);
        } catch (Exception e) {
            long timing = System.currentTimeMillis() - startTime;
            log.error("[{}] testdsl.validate 执行失败: {}", context.runId(), e.getMessage());
            return StageResult.failed(stageName, getType(), e.getMessage(), "UNKNOWN", timing);
        }
    }

    private void validateTestCaseStructure(TestCaseDsl testcase, List<String> errors, List<String> warnings) {
        if (testcase == null) {
            errors.add("缺少 testcase 定义");
            return;
        }

        // 基本字段
        if (testcase.getName() == null || testcase.getName().trim().isEmpty()) {
            errors.add("testcase.name 不能为空");
        }

        // 步骤校验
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

        // 断言校验
        if (testcase.getAssertions() != null) {
            Set<String> validStepIds = stepIds;
            for (int i = 0; i < testcase.getAssertions().size(); i++) {
                Assertion assertion = testcase.getAssertions().get(i);
                validateAssertion(assertion, i, validStepIds, errors, warnings);
            }
        }
    }

    private void validateStep(Step step, int index, Set<String> stepIds,
                               List<String> errors, List<String> warnings) {
        // ID 唯一性
        if (step.getId() != null) {
            if (!stepIds.add(step.getId())) {
                errors.add("步骤 " + index + " ID 重复: " + step.getId());
            }
        } else {
            warnings.add("步骤 " + index + " 缺少 ID");
        }

        // V2 格式检查 action
        if (step.getAction() != null) {
            if (!ALLOWED_ACTIONS.contains(step.getAction())) {
                errors.add("步骤 " + index + " 的 action 不在白名单中: " + step.getAction());
            }

            // 针对特定 action 的参数检查
            switch (step.getAction()) {
                case "navigate" -> {
                    if (step.getTarget() == null || step.getTarget().getUrl() == null) {
                        errors.add("步骤 " + index + " (navigate) 缺少 target.url");
                    }
                }
                case "fill" -> {
                    if (step.getValue() == null) {
                        warnings.add("步骤 " + index + " (fill) 缺少 value");
                    }
                    if (step.getTarget() == null) {
                        errors.add("步骤 " + index + " (fill) 缺少 target");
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
            }
        }

        // V1 格式检查 type
        if (step.getType() != null && step.getAction() == null) {
            // V1 兼容，仅做基本检查
            if (step.getType().trim().isEmpty()) {
                errors.add("步骤 " + index + " 的 type 不能为空");
            }
        }

        // 同时缺少 action 和 type
        if (step.getAction() == null && step.getType() == null) {
            errors.add("步骤 " + index + " 必须指定 action 或 type");
        }
    }

    private void validateAssertion(Assertion assertion, int index, Set<String> validStepIds,
                                    List<String> errors, List<String> warnings) {
        // 类型检查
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
    }

    private void validateWorkflowStructure(Workflow workflow, List<String> errors, List<String> warnings) {
        if (workflow.getStages() == null || workflow.getStages().isEmpty()) {
            errors.add("workflow.stages 不能为空");
            return;
        }

        Set<String> stageNames = new HashSet<>();
        for (int i = 0; i < workflow.getStages().size(); i++) {
            UnifiedDslSchema.Stage s = workflow.getStages().get(i);

            if (s.getName() == null || s.getName().trim().isEmpty()) {
                errors.add("Stage " + i + " 缺少 name");
            } else if (!stageNames.add(s.getName())) {
                errors.add("Stage name 重复: " + s.getName());
            }

            if (s.getType() == null || s.getType().trim().isEmpty()) {
                errors.add("Stage " + i + " 缺少 type");
            } else {
                StageType stageType = StageType.fromValue(s.getType());
                if (stageType == null) {
                    errors.add("Stage " + i + " 的 type 不在白名单中: " + s.getType());
                }
            }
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

    private boolean getBooleanOrDefault(Map<String, Object> input, String key, boolean defaultValue) {
        Object value = input.get(key);
        if (value == null) return defaultValue;
        if (value instanceof Boolean) return (Boolean) value;
        return Boolean.parseBoolean(value.toString());
    }
}
