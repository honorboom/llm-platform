package com.llm.testplatform.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.llm.testplatform.dto.TestDsl;
import com.llm.testplatform.executor.ApiExecutor;
import com.llm.testplatform.executor.AssertionExecutor;
import com.llm.testplatform.executor.AssertionExecutor.AssertionResult;
import com.llm.testplatform.executor.UIExecutor;
import com.llm.testplatform.dsl.UnifiedDslSchema;
import com.llm.testplatform.dsl.UnifiedDslSchema.*;
import com.llm.testplatform.listener.ExecutionCallback;
import com.llm.testplatform.model.Run;
import com.llm.testplatform.model.StepResult;
import com.llm.testplatform.dsl.DslValidator;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import com.llm.testplatform.model.Project;

import java.util.*;

/**
 * 执行服务 - 协调测试步骤的执行
 */
@Service
@Slf4j
public class ExecutionService {

    private final UIExecutor uiExecutor;
    private final ApiExecutor apiExecutor;
    private final DslValidator dslValidator;
    private final AssertionExecutor assertionExecutor;
    private final RunService runService;
    private final ProjectService projectService;
    private final ObjectMapper objectMapper;
    private final PageContextService pageContextService;
    private final ExecutionCallback executionCallback;

    public ExecutionService(UIExecutor uiExecutor, ApiExecutor apiExecutor, DslValidator dslValidator,
                           AssertionExecutor assertionExecutor,
                           RunService runService, ProjectService projectService,
                           ObjectMapper objectMapper, PageContextService pageContextService,
                           ExecutionCallback executionCallback) {
        this.uiExecutor = uiExecutor;
        this.apiExecutor = apiExecutor;
        this.dslValidator = dslValidator;
        this.assertionExecutor = assertionExecutor;
        this.runService = runService;
        this.projectService = projectService;
        this.objectMapper = objectMapper;
        this.pageContextService = pageContextService;
        this.executionCallback = executionCallback;
    }

    /**
     * 执行 DSL
     */
    public void executeDsl(String runId, String dslJson) throws Exception {
        long startTime = System.currentTimeMillis();

        try {
            log.info("========== 开始执行测试: runId={} ==========", runId);

            // 更新状态为 RUNNING
            log.debug("更新运行状态为 RUNNING: runId={}", runId);
            runService.updateRunStatus(runId, Run.RunStatus.RUNNING);
            log.info("运行状态已更新为 RUNNING: runId={}", runId);

            // 解析并校验 DSL
            log.debug("开始解析 DSL: runId={}, dslLength={}", runId, dslJson.length());
            TestDsl dsl = dslValidator.parseDsl(dslJson);
            log.info("DSL 解析成功: runId={}, stepCount={}", runId, dsl.getSteps().size());

            // 打印 DSL 的每一步
            for (int i = 0; i < dsl.getSteps().size(); i++) {
                TestDsl.Step step = dsl.getSteps().get(i);
                log.info("  [步骤 {}] 类型: {}, ID: {}, 参数: {}", i + 1, step.getType(), step.getId(), step.getParams());
            }

            // 初始化执行统计
            ExecutionStats stats = new ExecutionStats();

            // 加载项目信息，将 baseUrl 注入到 DSL data 中
            Map<String, Object> enrichedData = new HashMap<>(dsl.getData() != null ? dsl.getData() : new HashMap<>());
            Optional<Run> currentRun = runService.getRunById(runId);
            if (currentRun.isPresent() && currentRun.get().getProjectId() != null) {
                Optional<Project> projectOpt = projectService.getProjectById(currentRun.get().getProjectId());
                if (projectOpt.isPresent() && projectOpt.get().getBaseUrl() != null) {
                    String baseUrl = projectOpt.get().getBaseUrl();
                    // 去掉末尾的斜杠，方便拼接
                    if (baseUrl.endsWith("/")) {
                        baseUrl = baseUrl.substring(0, baseUrl.length() - 1);
                    }
                    enrichedData.put("__baseUrl__", baseUrl);
                    log.info("已注入项目 baseUrl: runId={}, baseUrl={}", runId, baseUrl);
                }
            }

            // 执行步骤
            log.info("开始执行步骤序列: runId={}, 总步骤数={}", runId, dsl.getSteps().size());
            for (int i = 0; i < dsl.getSteps().size(); i++) {
                TestDsl.Step step = dsl.getSteps().get(i);
                if (shouldTerminate(stats, dsl)) {
                    log.warn("执行被预算终止: runId={}", runId);
                    break;
                }

                log.debug("执行步骤: runId={}, stepId={}, type={}", runId, step.getId(), step.getType());
                executeStep(runId, step, i, enrichedData, stats);

                // 步骤失败时立即停止后续步骤执行（fail-fast 策略）
                if (stats.hasFailed) {
                    log.warn("步骤执行失败，终止后续步骤: runId={}, failedAt=stepIndex={}, stepId={}, remaining={}",
                            runId, i, step.getId(), dsl.getSteps().size() - i - 1);
                    break;
                }
            }

            // 生成最终结果
            long totalTime = System.currentTimeMillis() - startTime;
            Run.RunResult result = stats.hasFailed ? Run.RunResult.FAIL : Run.RunResult.PASS;
            String summary = generateSummary(stats, totalTime);

            log.info("更新运行结果: runId={}, result={}, totalTime={}ms, passedSteps={}, failedSteps={}",
                    runId, result, totalTime, stats.passedCount, stats.failedCount);
            runService.updateRunResult(runId, result, summary);

            // 记录页面快照的使用
            try {
                analyzePageUsageInDsl(runId, dsl);
            } catch (Exception e) {
                log.warn("记录页面快照使用失败: runId={}", runId, e);
            }

            // 调用执行完成回调
            try {
                Optional<Run> runOpt = runService.getRunById(runId);
                if (runOpt.isPresent()) {
                    executionCallback.onExecutionComplete(runId, runOpt.get());
                }
            } catch (Exception e) {
                log.warn("执行完成回调失败: runId={}", runId, e);
            }

            log.info("========== 运行已完成: runId={}, result={}, timingMs={} ==========",
                    runId, result, totalTime);

        } catch (Exception e) {
            log.error("========== 执行期间出错: runId={} ==========", runId, e);
            runService.updateRunStatus(runId, Run.RunStatus.ERROR);
            throw e;
        } finally {
            // 清理资源
            try {
                log.debug("清理 UI 执行器资源: runId={}", runId);
                uiExecutor.cleanup(runId);
                log.debug("清理 API 执行器资源: runId={}", runId);
                apiExecutor.cleanup(runId);
                log.info("资源清理完成: runId={}", runId);
            } catch (Exception e) {
                log.error("清理资源失败: runId={}", runId, e);
            }
        }
    }

    /**
     * 执行单个步骤
     */
    private void executeStep(String runId, TestDsl.Step step, int stepIndex, Map<String, Object> data,
                             ExecutionStats stats) {
        long stepStartTime = System.currentTimeMillis();
        StepResult result = null;

        try {
            if (uiExecutor.supports(step.getType())) {
                result = uiExecutor.execute(runId, step, data);
            } else if (apiExecutor.supports(step.getType())) {
                result = apiExecutor.execute(runId, step, data);
            } else {
                throw new Exception("不支持的步骤类型: " + step.getType());
            }

            if (result != null) {
                result.setRunId(runId);
                result.setStepIndex(stepIndex);
                result.setType(step.getType());
                result.setTimingMs(System.currentTimeMillis() - stepStartTime);
                runService.addStepResult(runId, result);

                if (StepResult.StepStatus.PASS.equals(result.getStatus())) {
                    stats.passedCount++;
                    log.info("步骤通过: runId={}, stepId={}, timingMs={}",
                             runId, step.getId(), result.getTimingMs());

                    // 步骤通过后，执行 after_step 断言（统一 DSL）
                    List<Assertion> unifiedAssertions = UNIFIED_ASSERTIONS.get();
                    if (unifiedAssertions != null && step.getId() != null) {
                        try {
                            // 获取 UIExecutor 的 Page 对象用于断言
                            com.microsoft.playwright.Page page = getPageForAssertions(runId);
                            if (page != null) {
                                executeAfterStepAssertions(unifiedAssertions, step.getId(), page, runId, stats);
                            }
                        } catch (Exception ae) {
                            log.warn("after_step 断言执行异常: runId={}, stepId={}", runId, step.getId(), ae);
                        }
                    }

                } else if (StepResult.StepStatus.FAIL.equals(result.getStatus())) {
                    stats.failedCount++;
                    stats.hasFailed = true;
                    log.error("步骤失败: runId={}, stepId={}, error={}",
                              runId, step.getId(), result.getError());
                }
            }
        } catch (Exception e) {
            log.error("执行步骤异常: runId={}, stepId={}", runId, step.getId(), e);
            StepResult errorResult = StepResult.builder()
                    .runId(runId)
                    .stepId(step.getId())
                    .stepIndex(stepIndex)
                    .type(step.getType())
                    .status(StepResult.StepStatus.FAIL)
                    .error(e.getMessage())
                    .timingMs(System.currentTimeMillis() - stepStartTime)
                    .build();
            runService.addStepResult(runId, errorResult);
            stats.failedCount++;
            stats.hasFailed = true;
        }

        stats.totalSteps++;
        stats.totalTime = System.currentTimeMillis() - stepStartTime;
    }

    /**
     * 获取 UIExecutor 的 Page 对象用于断言执行
     */
    private com.microsoft.playwright.Page getPageForAssertions(String runId) {
        try {
            return uiExecutor.getPage(runId);
        } catch (Exception e) {
            log.debug("获取 Page 失败: runId={}", runId);
            return null;
        }
    }

    /**
     * 判断是否应该终止执行
     */
    private boolean shouldTerminate(ExecutionStats stats, TestDsl dsl) {
        TestDsl.Budget budget = dsl.getBudgets();
        if (budget == null) return false;

        if (stats.totalSteps >= budget.getMaxSteps()) {
            log.warn("超过最大步骤数: {} >= {}", stats.totalSteps, budget.getMaxSteps());
            return true;
        }

        if (stats.totalTime >= budget.getMaxSeconds() * 1000L) {
            log.warn("超过最大执行时间: {} >= {}s", stats.totalTime, budget.getMaxSeconds());
            return true;
        }

        return false;
    }

    /**
     * 生成执行摘要
     */
    private String generateSummary(ExecutionStats stats, long totalTime) throws Exception {
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("totalSteps", stats.totalSteps);
        summary.put("passedCount", stats.passedCount);
        summary.put("failedCount", stats.failedCount);
        summary.put("totalAssertions", stats.totalAssertions);
        summary.put("assertionsPassed", stats.assertionsPassed);
        summary.put("assertionsFailed", stats.assertionsFailed);
        summary.put("totalTimeMs", totalTime);
        summary.put("timestamp", new Date());

        return objectMapper.writeValueAsString(summary);
    }

    /**
     * 分析 DSL 中使用的页面快照
     * 扫描所有步骤中的选择器，识别关联的页面快照，并记录使用情况
     */
    private void analyzePageUsageInDsl(String runId, TestDsl dsl) {
        try {
            if (dsl == null || dsl.getSteps() == null || dsl.getSteps().isEmpty()) {
                return;
            }

            // 收集所有使用过的选择器
            Set<String> usedSelectors = new HashSet<>();
            for (TestDsl.Step step : dsl.getSteps()) {
                if (step.getParams() != null) {
                    for (Object param : step.getParams().values()) {
                        if (param instanceof String) {
                            String strParam = (String) param;
                            // 简单的启发式检测：data-testid=xxx, id=xxx, text=xxx 等格式
                            if (strParam.contains("=") && !strParam.contains("://")) {
                                usedSelectors.add(strParam);
                            }
                        }
                    }
                }
            }

            // 这里可以进一步解析usedSelectors来匹配页面快照和元素
            // 目前作为简化实现，仅记录运行ID和选择器
            log.debug("DSL 中使用的选择器: runId={}, selectorCount={}", runId, usedSelectors.size());

        } catch (Exception e) {
            log.warn("分析页面使用失败: runId={}", runId, e);
        }
    }

    /**
     * 执行统计
     */
    private static class ExecutionStats {
        int totalSteps = 0;
        int passedCount = 0;
        int failedCount = 0;
        boolean hasFailed = false;
        long totalTime = 0;
        int assertionsPassed = 0;
        int assertionsFailed = 0;
        int totalAssertions = 0;
    }

    // ═══════════════════════════════════════════════
    // 统一 DSL 断言执行支持
    // ═══════════════════════════════════════════════

    /**
     * 执行统一 DSL 中的独立断言块（after_step 关联的断言）
     * 在指定步骤执行完成后，查找并执行所有 after_step == stepId 的断言。
     *
     * @param assertions 统一 DSL 中的独立断言列表
     * @param stepId     当前刚执行完的步骤 ID
     * @param page       Playwright 页面对象（从 UIExecutor 上下文获取）
     * @param runId      运行 ID
     * @param stats      执行统计
     */
    private void executeAfterStepAssertions(List<Assertion> assertions, String stepId,
                                             com.microsoft.playwright.Page page, String runId,
                                             ExecutionStats stats) {
        if (assertions == null || assertions.isEmpty() || stepId == null || page == null) return;

        List<Assertion> matching = assertions.stream()
                .filter(a -> stepId.equals(a.getAfterStep()))
                .toList();

        if (matching.isEmpty()) return;

        log.info("[{}] 执行 after_step 断言: stepId={}, assertionCount={}", runId, stepId, matching.size());

        List<AssertionResult> results = assertionExecutor.executeAll(matching, page, runId);
        for (AssertionResult result : results) {
            stats.totalAssertions++;
            if (result.passed()) {
                stats.assertionsPassed++;
            } else {
                stats.assertionsFailed++;
                stats.hasFailed = true;
                log.error("[{}] 断言失败: assertionId={}, error={}", runId, result.assertionId(), result.error());
            }
        }
    }

    /**
     * 设置统一 DSL 断言上下文（由 TestCaseExecuteStageExecutor 调用前设置）
     * 使用 ThreadLocal 传递断言列表，避免修改 executeDsl 的签名
     */
    private static final ThreadLocal<List<Assertion>> UNIFIED_ASSERTIONS = new ThreadLocal<>();

    /**
     * 设置当前线程的统一 DSL 断言上下文
     */
    public void setUnifiedAssertions(List<Assertion> assertions) {
        UNIFIED_ASSERTIONS.set(assertions);
    }

    /**
     * 清理当前线程的统一 DSL 断言上下文
     */
    public void clearUnifiedAssertions() {
        UNIFIED_ASSERTIONS.remove();
    }
}
