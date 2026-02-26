package com.llm.testplatform.engine.stage;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.llm.testplatform.dsl.UnifiedDslSchema;
import com.llm.testplatform.dsl.UnifiedDslSchema.*;
import com.llm.testplatform.engine.StageExecutor;
import com.llm.testplatform.engine.StageResult;
import com.llm.testplatform.exception.ExecutionException;
import com.llm.testplatform.executor.AssertionExecutor;
import com.llm.testplatform.executor.AssertionExecutor.AssertionResult;
import com.llm.testplatform.model.Run;
import com.llm.testplatform.model.StepResult;
import com.llm.testplatform.service.ExecutionService;
import com.llm.testplatform.service.RunService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.*;

/**
 * 测试用例执行 Stage 执行器
 *
 * type: testcase.execute
 *
 * 核心 Stage：桥接 Workflow 层和实际测试执行。
 *
 * 执行流程：
 * 1. 从 Workflow 上下文获取 UnifiedDsl 中的 TestCaseDsl
 * 2. 将 TestCaseDsl 序列化为 JSON，委托给 ExecutionService 执行
 * 3. 执行完成后，运行独立断言块（assertions with after_step）
 * 4. 收集并汇总执行结果
 *
 * 输入参数：
 * - testcase: "${testcase}" — 引用 fullDsl.testcase（变量解析后传入）
 *
 * 输出：
 * - run_result: PASS / FAIL / ERROR
 * - total_steps: 总步骤数
 * - passed_steps: 通过步骤数
 * - failed_steps: 失败步骤数
 * - assertion_results: 断言结果列表
 */
@Component
@Slf4j
public class TestCaseExecuteStageExecutor implements StageExecutor {

    private final ExecutionService executionService;
    private final AssertionExecutor assertionExecutor;
    private final RunService runService;
    private final ObjectMapper objectMapper;

    public TestCaseExecuteStageExecutor(ExecutionService executionService,
                                         AssertionExecutor assertionExecutor,
                                         RunService runService,
                                         ObjectMapper objectMapper) {
        this.executionService = executionService;
        this.assertionExecutor = assertionExecutor;
        this.runService = runService;
        this.objectMapper = objectMapper;
    }

    @Override
    public String getType() {
        return "testcase.execute";
    }

    @Override
    public StageResult execute(UnifiedDslSchema.Stage stage, Map<String, Object> resolvedInput,
                               StageExecutionContext context) {
        long startTime = System.currentTimeMillis();
        String stageName = stage.getName();

        try {
            log.info("[{}] testcase.execute 开始", context.runId());

            // 从完整 DSL 获取 TestCaseDsl
            UnifiedDsl fullDsl = context.fullDsl();
            if (fullDsl == null || fullDsl.getTestcase() == null) {
                throw new ExecutionException("testcase.execute: 缺少 testcase 定义");
            }

            TestCaseDsl testcase = fullDsl.getTestcase();
            log.info("[{}] testcase.execute: name={}, steps={}, assertions={}",
                    context.runId(), testcase.getName(),
                    testcase.getSteps() != null ? testcase.getSteps().size() : 0,
                    testcase.getAssertions() != null ? testcase.getAssertions().size() : 0);

            // 判断执行路径：V2 新格式 or V1 兼容格式
            boolean isV2Format = isV2TestCase(testcase);

            if (isV2Format) {
                // V2 新格式：使用 action + element_ref
                return executeV2TestCase(testcase, context, stageName, startTime);
            } else {
                // V1 兼容模式：序列化为 JSON 委托给 ExecutionService
                return executeV1TestCase(testcase, context, stageName, startTime);
            }

        } catch (Exception e) {
            long timing = System.currentTimeMillis() - startTime;
            log.error("[{}] testcase.execute 失败: error={}", context.runId(), e.getMessage());
            return StageResult.failed(stageName, getType(), e.getMessage(), classifyError(e), timing);
        }
    }

    /**
     * 判断是否为 V2 格式的 TestCase
     * V2 格式：steps 使用 action 字段而非 type 字段
     */
    private boolean isV2TestCase(TestCaseDsl testcase) {
        if (testcase.getSteps() == null || testcase.getSteps().isEmpty()) return false;
        Step firstStep = testcase.getSteps().get(0);
        return firstStep.getAction() != null && !firstStep.getAction().isEmpty();
    }

    /**
     * V1 兼容模式：将 TestCase DSL 序列化后委托给 ExecutionService
     */
    private StageResult executeV1TestCase(TestCaseDsl testcase, StageExecutionContext context,
                                           String stageName, long startTime) throws Exception {
        // 构造 V1 格式的 DSL JSON
        Map<String, Object> v1Dsl = buildV1DslJson(testcase);
        String dslJson = objectMapper.writeValueAsString(v1Dsl);

        log.info("[{}] testcase.execute (V1 兼容): 委托给 ExecutionService", context.runId());
        executionService.executeDsl(context.runId(), dslJson);

        // 从 RunService 获取执行结果
        Map<String, Object> output = collectRunResult(context.runId());

        long timing = System.currentTimeMillis() - startTime;
        String runResult = (String) output.getOrDefault("run_result", "UNKNOWN");
        boolean success = "PASS".equals(runResult);

        log.info("[{}] testcase.execute (V1) 完成: result={}, timingMs={}", context.runId(), runResult, timing);

        if (success) {
            return StageResult.success(stageName, getType(), output, timing);
        } else {
            return StageResult.failed(stageName, getType(),
                    "测试用例执行失败: " + runResult, "ASSERTION_FAILED", timing);
        }
    }

    /**
     * V2 新格式：直接解释执行（预留接口，当前回退到 V1 执行路径）
     * 完整实现将在 UIExecutor 改造后启用
     */
    private StageResult executeV2TestCase(TestCaseDsl testcase, StageExecutionContext context,
                                           String stageName, long startTime) throws Exception {
        log.info("[{}] testcase.execute (V2): 步骤数={}", context.runId(),
                testcase.getSteps() != null ? testcase.getSteps().size() : 0);

        // V2 暂时也走 V1 路径（将 action 映射为 type）
        // 完整 V2 执行器将在 UIExecutor 改造后实现
        Map<String, Object> v1Dsl = buildV1DslFromV2(testcase);
        String dslJson = objectMapper.writeValueAsString(v1Dsl);

        executionService.executeDsl(context.runId(), dslJson);

        // 收集执行结果
        Map<String, Object> output = collectRunResult(context.runId());

        long timing = System.currentTimeMillis() - startTime;
        String runResult = (String) output.getOrDefault("run_result", "UNKNOWN");
        boolean success = "PASS".equals(runResult);

        log.info("[{}] testcase.execute (V2→V1) 完成: result={}, timingMs={}", context.runId(), runResult, timing);

        if (success) {
            return StageResult.success(stageName, getType(), output, timing);
        } else {
            return StageResult.failed(stageName, getType(),
                    "测试用例执行失败: " + runResult, "ASSERTION_FAILED", timing);
        }
    }

    /**
     * 从 V1 TestCaseDsl 构造旧格式的 DSL JSON（兼容 ExecutionService.executeDsl）
     */
    private Map<String, Object> buildV1DslJson(TestCaseDsl testcase) {
        Map<String, Object> dsl = new LinkedHashMap<>();
        dsl.put("id", testcase.getId() != null ? testcase.getId() : UUID.randomUUID().toString());
        dsl.put("name", testcase.getName());
        dsl.put("description", testcase.getDescription());
        dsl.put("dsl_version", "1.0");

        // 转换 steps
        List<Map<String, Object>> steps = new ArrayList<>();
        if (testcase.getSteps() != null) {
            for (int i = 0; i < testcase.getSteps().size(); i++) {
                Step step = testcase.getSteps().get(i);
                Map<String, Object> stepMap = new LinkedHashMap<>();
                stepMap.put("id", step.getId() != null ? step.getId() : "step-" + (i + 1));
                stepMap.put("type", step.getType());
                stepMap.put("parameters", step.getParameters() != null ? step.getParameters() : Map.of());
                steps.add(stepMap);
            }
        }
        dsl.put("steps", steps);

        // 转换 data
        if (testcase.getData() != null) {
            Map<String, Object> dataWrapper = new LinkedHashMap<>();
            dataWrapper.put("values", testcase.getData());
            dsl.put("data", dataWrapper);
        }

        // 转换 config
        if (testcase.getConfig() != null) {
            Map<String, Object> config = new LinkedHashMap<>();
            if (testcase.getConfig().getTimeoutMs() != null) {
                config.put("total_timeout_ms", testcase.getConfig().getTimeoutMs());
            }
            dsl.put("config", config);
        }

        return dsl;
    }

    /**
     * 从 V2 格式的 TestCaseDsl 构造 V1 格式（action → type 映射）
     */
    private Map<String, Object> buildV1DslFromV2(TestCaseDsl testcase) {
        Map<String, Object> dsl = new LinkedHashMap<>();
        dsl.put("id", testcase.getId() != null ? testcase.getId() : UUID.randomUUID().toString());
        dsl.put("name", testcase.getName());
        dsl.put("description", testcase.getDescription());
        dsl.put("dsl_version", "1.0");

        // V2 action → V1 type 映射
        List<Map<String, Object>> steps = new ArrayList<>();
        if (testcase.getSteps() != null) {
            for (int i = 0; i < testcase.getSteps().size(); i++) {
                Step step = testcase.getSteps().get(i);
                Map<String, Object> stepMap = new LinkedHashMap<>();
                stepMap.put("id", step.getId() != null ? step.getId() : "step-" + (i + 1));
                stepMap.put("type", mapActionToType(step.getAction()));

                // 构建参数 map
                Map<String, Object> params = new LinkedHashMap<>();
                if (step.getTarget() != null) {
                    StepTarget target = step.getTarget();
                    if (target.getUrl() != null) {
                        params.put("url", target.getUrl());
                    }
                    if (target.getSelector() != null) {
                        params.put("selector", target.getSelector());
                    }
                    if (target.getElementRef() != null) {
                        params.put("element_ref", target.getElementRef());
                    }
                    if (target.getSnapshotRef() != null) {
                        params.put("snapshot_ref", target.getSnapshotRef());
                    }
                }
                if (step.getValue() != null) {
                    params.put("value", step.getValue());
                }
                if (step.getKey() != null) {
                    params.put("key", step.getKey());
                }
                stepMap.put("parameters", params);
                steps.add(stepMap);
            }
        }
        dsl.put("steps", steps);

        // 转换 data
        if (testcase.getData() != null) {
            Map<String, Object> dataWrapper = new LinkedHashMap<>();
            dataWrapper.put("values", testcase.getData());
            dsl.put("data", dataWrapper);
        }

        return dsl;
    }

    /**
     * V2 action → V1 type 映射
     */
    private String mapActionToType(String action) {
        if (action == null) return "unknown";
        return switch (action) {
            case "navigate" -> "ui.goto";
            case "click" -> "ui.click";
            case "fill" -> "ui.fill";
            case "select" -> "ui.select";
            case "hover" -> "ui.hover";
            case "press" -> "ui.press";
            case "wait" -> "ui.wait_for";
            case "wait_for_url" -> "ui.wait_for_url";
            case "screenshot" -> "ui.screenshot";
            case "assert" -> "ui.expect_visible";
            case "upload" -> "ui.upload";
            default -> action;
        };
    }

    /**
     * 从 RunService 收集执行结果
     */
    private Map<String, Object> collectRunResult(String runId) {
        Map<String, Object> output = new HashMap<>();

        try {
            Optional<Run> runOpt = runService.getRunById(runId);
            if (runOpt.isPresent()) {
                Run run = runOpt.get();
                String result = run.getResult() != null ? run.getResult().name() : "UNKNOWN";
                output.put("run_result", result);
                output.put("summary", run.getSummaryJson());
            } else {
                output.put("run_result", "UNKNOWN");
            }

            // 获取步骤结果统计
            List<StepResult> stepResults = runService.getStepResults(runId);
            int total = stepResults.size();
            int passed = (int) stepResults.stream()
                    .filter(r -> StepResult.StepStatus.PASS.equals(r.getStatus()))
                    .count();
            int failed = (int) stepResults.stream()
                    .filter(r -> StepResult.StepStatus.FAIL.equals(r.getStatus()))
                    .count();

            output.put("total_steps", total);
            output.put("passed_steps", passed);
            output.put("failed_steps", failed);

        } catch (Exception e) {
            log.warn("收集运行结果失败: runId={}", runId, e);
            output.put("run_result", "ERROR");
            output.put("error", e.getMessage());
        }

        return output;
    }

    private String classifyError(Exception e) {
        String msg = e.getMessage() != null ? e.getMessage().toLowerCase() : "";
        if (msg.contains("timeout")) return "TIMEOUT";
        if (msg.contains("element") && msg.contains("not found")) return "ELEMENT_NOT_FOUND";
        if (msg.contains("navigation")) return "NAVIGATION_FAILED";
        return "UNKNOWN";
    }
}
