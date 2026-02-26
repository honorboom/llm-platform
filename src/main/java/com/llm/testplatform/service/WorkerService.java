package com.llm.testplatform.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.llm.testplatform.dsl.UnifiedDslSchema.UnifiedDsl;
import com.llm.testplatform.engine.StageResult;
import com.llm.testplatform.engine.WorkflowEngine;
import com.llm.testplatform.engine.WorkflowEngine.WorkflowResult;
import com.llm.testplatform.model.Run;
import com.llm.testplatform.model.TestCase;
import lombok.extern.slf4j.Slf4j;
import org.redisson.api.RBlockingQueue;
import org.redisson.api.RedissonClient;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.TimeUnit;

/**
 * Worker 服务 - 消费队列中的运行任务
 *
 * 支持两种执行路径：
 * 1. V2 统一 DSL（schema_version >= 2.0）：通过 WorkflowEngine 编排执行
 * 2. V1 旧 DSL：直接委托给 ExecutionService（向下兼容）
 */
@Service
@Slf4j
public class WorkerService {

    private static final String QUEUE_NAME = "test-runs";

    private final RedissonClient redissonClient;
    private final RunService runService;
    private final TestCaseService testCaseService;
    private final ExecutionService executionService;
    private final LlmService llmService;
    private final WorkflowEngine workflowEngine;
    private final ObjectMapper objectMapper;

    @Value("${worker.enabled:false}")
    private boolean workerEnabled;

    @Value("${worker.poll-interval:5000}")
    private long pollInterval;

    public WorkerService(RedissonClient redissonClient, RunService runService,
                        TestCaseService testCaseService, ExecutionService executionService,
                        LlmService llmService, WorkflowEngine workflowEngine,
                        ObjectMapper objectMapper) {
        this.redissonClient = redissonClient;
        this.runService = runService;
        this.testCaseService = testCaseService;
        this.executionService = executionService;
        this.llmService = llmService;
        this.workflowEngine = workflowEngine;
        this.objectMapper = objectMapper;
    }

    /**
     * 将运行任务加入队列
     */
    public void enqueueRun(String runId) {
        RBlockingQueue<String> queue = redissonClient.getBlockingQueue(QUEUE_NAME);
        queue.add(runId);
        log.info("运行任务已入队: runId={}", runId);
    }

    /**
     * 启动 Worker 循环（应在 Spring 容器启动后调用）
     */
    public void startWorker() {
        if (!workerEnabled) {
            log.info("Worker 未启用，跳过启动");
            return;
        }

        log.info("Worker 已启动，开始轮询队列...");
        Thread workerThread = new Thread(this::workerLoop);
        workerThread.setName("test-platform-worker");
        workerThread.setDaemon(false);
        workerThread.start();
    }

    /**
     * Worker 主循环
     */
    private void workerLoop() {
        RBlockingQueue<String> queue = redissonClient.getBlockingQueue(QUEUE_NAME);

        while (!Thread.currentThread().isInterrupted()) {
            try {
                // 阻塞式取出，timeout 设置为 pollInterval（毫秒）
                String runId = queue.poll(pollInterval, TimeUnit.MILLISECONDS);

                if (runId != null) {
                    log.info("从队列取出运行: runId={}", runId);
                    processRun(runId);
                } else {
                    // 没有任务时短暂休眠避免空轮询
                    Thread.sleep(100);
                }

            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                log.info("Worker 被中断");
                break;
            } catch (Exception e) {
                log.error("Worker 处理出错", e);
            }
        }

        log.info("Worker 已停止");
    }

    /**
     * 处理单个运行任务
     *
     * 执行路径判断：
     * 1. 尝试将 DSL JSON 解析为 UnifiedDsl
     * 2. 如果 schema_version >= 2.0 且包含 workflow → WorkflowEngine
     * 3. 如果 schema_version >= 2.0 但只有 testcase → WorkflowEngine.executeTestCaseOnly
     * 4. 否则 → ExecutionService（V1 兼容路径）
     */
    private void processRun(String runId) {
        log.info("[Worker] 开始处理运行: runId={}", runId);
        try {
            Optional<Run> runOpt = runService.getRunById(runId);
            if (!runOpt.isPresent()) {
                log.error("[Worker] 运行不存在: runId={}", runId);
                return;
            }

            Run run = runOpt.get();
            log.info("[Worker] 运行数据已加载: runId={}, projectId={}, testcaseId={}, llmPlan={}",
                    runId, run.getProjectId(), run.getTestcaseId(),
                    run.getLlmPlanJson() != null ? "有" : "无");

            // 获取 DSL JSON
            String dslJson = resolveDslJson(run, runId);
            if (dslJson == null) {
                log.error("[Worker] 运行缺少 DSL: runId={}", runId);
                return;
            }

            // 判断执行路径：V2 统一 DSL or V1 旧 DSL
            if (isUnifiedDsl(dslJson)) {
                processUnifiedDsl(runId, dslJson, run.getProjectId());
            } else {
                processLegacyDsl(runId, dslJson);
            }

            log.info("[Worker] 运行处理完成: runId={}", runId);

        } catch (Exception e) {
            log.error("[Worker] 处理运行失败: runId={}, error={}", runId, e.getMessage(), e);
            try {
                runService.updateRunStatus(runId, Run.RunStatus.ERROR);
                log.info("[Worker] 运行状态已更新为 ERROR: runId={}", runId);
            } catch (Exception updateError) {
                log.error("[Worker] 更新运行状态失败: runId={}", runId, updateError);
            }
        }
    }

    /**
     * 从 Run 对象获取 DSL JSON
     */
    private String resolveDslJson(Run run, String runId) {
        if (run.getTestcaseId() != null) {
            log.info("[Worker] 从已保存的测试用例获取 DSL: runId={}, testcaseId={}", runId, run.getTestcaseId());
            Optional<TestCase> testCaseOpt = testCaseService.getTestCaseById(run.getTestcaseId());
            if (!testCaseOpt.isPresent()) {
                log.error("[Worker] 测试用例不存在: runId={}, testcaseId={}", runId, run.getTestcaseId());
                return null;
            }
            String dslJson = testCaseOpt.get().getDslJson();
            log.info("[Worker] DSL 已从测试用例获取: runId={}, dslLength={}", runId, dslJson.length());
            return dslJson;
        } else if (run.getLlmPlanJson() != null) {
            String dslJson = run.getLlmPlanJson();
            log.info("[Worker] 使用 LLM 生成的 DSL: runId={}, dslLength={}", runId, dslJson.length());
            return dslJson;
        }
        return null;
    }

    /**
     * 判断 DSL JSON 是否为 V2 统一 DSL 格式
     */
    private boolean isUnifiedDsl(String dslJson) {
        try {
            UnifiedDsl dsl = objectMapper.readValue(dslJson, UnifiedDsl.class);
            // 判断依据：有 schema_version >= 2.0，或有 workflow 定义，或 kind 为 TestPipeline
            if (dsl.getSchemaVersion() != null && dsl.getSchemaVersion().startsWith("2")) {
                return true;
            }
            if (dsl.getWorkflow() != null && dsl.getWorkflow().getStages() != null) {
                return true;
            }
            if ("TestPipeline".equals(dsl.getKind())) {
                return true;
            }
            return false;
        } catch (Exception e) {
            // 解析失败说明不是统一 DSL 格式
            return false;
        }
    }

    /**
     * V2 执行路径：通过 WorkflowEngine 编排执行统一 DSL
     */
    private void processUnifiedDsl(String runId, String dslJson, String projectId) throws Exception {
        log.info("[Worker] 检测到统一 DSL (V2)，通过 WorkflowEngine 执行: runId={}", runId);

        UnifiedDsl dsl = objectMapper.readValue(dslJson, UnifiedDsl.class);

        WorkflowResult result;
        if (dsl.getWorkflow() != null && dsl.getWorkflow().getStages() != null
                && !dsl.getWorkflow().getStages().isEmpty()) {
            // 有完整 Workflow 定义
            result = workflowEngine.execute(dsl, projectId, runId);
        } else {
            // 只有 TestCase，构造合成 Workflow
            result = workflowEngine.executeTestCaseOnly(dsl, projectId, runId);
        }

        // 根据 WorkflowResult 更新 Run 状态
        if (result.isSuccess()) {
            log.info("[Worker] Workflow 执行成功: runId={}, workflowId={}",
                    runId, result.workflowExecutionId());
        } else {
            // 提取 Stage 错误信息
            String errorDetail = extractStageErrors(result);
            log.error("[Worker] Workflow 执行失败: runId={}, workflowId={}, status={}, errors={}",
                    runId, result.workflowExecutionId(), result.status(), errorDetail);

            // 确保 Run 状态被正确更新（如果 ExecutionService 没有设置的话）
            try {
                Optional<Run> runOpt = runService.getRunById(runId);
                if (runOpt.isPresent()) {
                    Run run = runOpt.get();
                    // 如果 Run 还在 RUNNING 或 QUEUED 状态，说明 ExecutionService 没有正常完成
                    if (run.getStatus() == Run.RunStatus.RUNNING || run.getStatus() == Run.RunStatus.QUEUED) {
                        log.warn("[Worker] Run 状态仍为 {}，更新为 ERROR: runId={}", run.getStatus(), runId);
                        runService.updateRunStatus(runId, Run.RunStatus.ERROR);
                    }
                    log.info("[Worker] Run 最终状态: runId={}, status={}, result={}",
                            runId, run.getStatus(), run.getResult());
                }
            } catch (Exception e) {
                log.error("[Worker] 更新 Run 状态失败: runId={}", runId, e);
            }
        }
    }

    /**
     * V1 执行路径：直接委托给 ExecutionService（向下兼容）
     */
    private void processLegacyDsl(String runId, String dslJson) throws Exception {
        log.info("[Worker] 使用 V1 兼容路径执行: runId={}", runId);
        executionService.executeDsl(runId, dslJson);
    }

    /**
     * 从 WorkflowResult 中提取 Stage 错误信息
     */
    private String extractStageErrors(WorkflowResult result) {
        List<StageResult> stages = result.stageResults();
        if (stages == null || stages.isEmpty()) {
            return "无 Stage 结果";
        }
        StringBuilder sb = new StringBuilder();
        for (StageResult stage : stages) {
            if (stage.isFailed()) {
                sb.append("[").append(stage.getStageName()).append("] ");
                if (stage.getError() != null) {
                    sb.append(stage.getError());
                } else {
                    sb.append("未知错误");
                }
                if (stage.getErrorCode() != null) {
                    sb.append(" (").append(stage.getErrorCode()).append(")");
                }
                sb.append("; ");
            }
        }
        return sb.length() > 0 ? sb.toString() : "所有 Stage 均无错误信息";
    }
}
