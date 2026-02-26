package com.llm.testplatform.engine;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.llm.testplatform.dsl.UnifiedDslSchema;
import com.llm.testplatform.dsl.UnifiedDslSchema.*;
import com.llm.testplatform.exception.ExecutionException;
import com.llm.testplatform.exception.ValidationException;
import com.llm.testplatform.mapper.WorkflowExecutionMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;

/**
 * Workflow 编排引擎
 *
 * 解析 Workflow DSL，按 stage 顺序调度各 StageExecutor。
 * 负责：变量注入、stage 编排、状态机管理、错误处理、重试（<=1）。
 */
@Service
@Slf4j
public class WorkflowEngine {

    /** 重试硬性上限 */
    private static final int MAX_RETRIES_HARD_LIMIT = 1;

    private final Map<String, StageExecutor> executorMap;
    private final VariableResolver variableResolver;
    private final WorkflowExecutionMapper workflowExecutionMapper;
    private final ObjectMapper objectMapper;

    public WorkflowEngine(List<StageExecutor> executors,
                          VariableResolver variableResolver,
                          WorkflowExecutionMapper workflowExecutionMapper,
                          ObjectMapper objectMapper) {
        this.executorMap = new HashMap<>();
        for (StageExecutor exec : executors) {
            this.executorMap.put(exec.getType(), exec);
        }
        this.variableResolver = variableResolver;
        this.workflowExecutionMapper = workflowExecutionMapper;
        this.objectMapper = objectMapper;
        log.info("WorkflowEngine 初始化完成，已注册 {} 个 StageExecutor: {}",
                executorMap.size(), executorMap.keySet());
    }

    /**
     * 执行完整的统一 DSL（Workflow + TestCase）
     *
     * @param dsl       统一 DSL 对象
     * @param projectId 项目 ID
     * @param runId     关联的 run ID
     * @return Workflow 执行结果
     */
    public WorkflowResult execute(UnifiedDsl dsl, String projectId, String runId) {
        validateDslBasic(dsl);

        String workflowExecutionId = UUID.randomUUID().toString();
        Workflow workflow = dsl.getWorkflow();
        List<Stage> stages = workflow.getStages();

        // 计算 DSL hash（可复现性审计）
        String dslHash = calculateDslHash(dsl);

        // 持久化 workflow execution 记录
        persistWorkflowExecution(workflowExecutionId, projectId, runId, dslHash, dsl, stages.size());

        // 初始化变量上下文
        VariableResolver.VariableContext varCtx = new VariableResolver.VariableContext(workflow.getVariables());

        // 构造 stage 执行上下文
        StageExecutor.StageExecutionContext stageCtx = new StageExecutor.StageExecutionContext(
                projectId, runId, workflowExecutionId, null, dsl);

        List<StageResult> stageResults = new ArrayList<>();
        boolean aborted = false;

        log.info("========== Workflow 开始执行: id={}, stages={} ==========",
                workflowExecutionId, stages.size());

        // 标记开始
        workflowExecutionMapper.markStarted(workflowExecutionId);

        for (int i = 0; i < stages.size(); i++) {
            Stage stage = stages.get(i);
            log.info("[Workflow] 执行 Stage {}/{}: name={}, type={}",
                    i + 1, stages.size(), stage.getName(), stage.getType());

            // 更新进度
            updateProgress(workflowExecutionId, stage.getName(), i, stageResults, varCtx);

            // 查找 executor
            StageExecutor executor = executorMap.get(stage.getType());
            if (executor == null) {
                StageResult failed = StageResult.failed(stage.getName(), stage.getType(),
                        "未知的 stage 类型: " + stage.getType(), "SCHEMA_INVALID", 0);
                stageResults.add(failed);
                aborted = true;
                log.error("[Workflow] 未知 stage 类型: {}", stage.getType());
                break;
            }

            // 解析变量
            Map<String, Object> resolvedInput = variableResolver.resolveMap(stage.getInput(), varCtx);

            // 执行（带重试）
            StageResult result = executeStageWithRetry(executor, stage, resolvedInput, stageCtx);
            stageResults.add(result);

            // 注册输出到变量上下文
            if (result.isSuccess() && stage.getOutputAs() != null) {
                varCtx.registerStageOutput(stage.getOutputAs(), result.getOutput());
                log.info("[Workflow] Stage 输出已注册: outputAs={}, keys={}",
                        stage.getOutputAs(), result.getOutput().keySet());
            }

            // 错误处理
            if (result.isFailed()) {
                ErrorPolicy policy = stage.getOnError();
                String action = (policy != null) ? policy.getAction() : "abort";

                switch (action) {
                    case "skip":
                        log.warn("[Workflow] Stage 失败，策略=skip: name={}", stage.getName());
                        break;
                    case "abort":
                    default:
                        log.error("[Workflow] Stage 失败，策略=abort: name={}, error={}",
                                stage.getName(), result.getError());
                        aborted = true;
                        break;
                }

                if (aborted) break;
            }
        }

        // 完成
        String finalStatus = aborted ? "FAILED" : "COMPLETED";
        completeWorkflowExecution(workflowExecutionId, finalStatus, stageResults);

        log.info("========== Workflow 执行完成: id={}, status={}, stages={}/{} ==========",
                workflowExecutionId, finalStatus, stageResults.size(), stages.size());

        return new WorkflowResult(workflowExecutionId, finalStatus, stageResults, dslHash);
    }

    /**
     * 仅执行 TestCase（无 Workflow 编排，向下兼容旧 DSL）
     */
    public WorkflowResult executeTestCaseOnly(UnifiedDsl dsl, String projectId, String runId) {
        // 构造一个只有 testcase.execute 的单 stage workflow
        Stage testcaseStage = Stage.builder()
                .name("run")
                .type("testcase.execute")
                .input(Map.of("testcase", "${testcase}"))
                .outputAs("run_result")
                .onError(ErrorPolicy.builder().action("abort").build())
                .build();

        Workflow syntheticWorkflow = Workflow.builder()
                .variables(new HashMap<>())
                .stages(List.of(testcaseStage))
                .build();

        UnifiedDsl wrappedDsl = UnifiedDsl.builder()
                .schemaVersion(dsl.getSchemaVersion())
                .kind("TestPipeline")
                .metadata(dsl.getMetadata())
                .workflow(syntheticWorkflow)
                .testcase(dsl.getTestcase())
                .build();

        return execute(wrappedDsl, projectId, runId);
    }

    // ═══════════════════════════════════════════════
    // 内部方法
    // ═══════════════════════════════════════════════

    private StageResult executeStageWithRetry(StageExecutor executor, Stage stage,
                                               Map<String, Object> resolvedInput,
                                               StageExecutor.StageExecutionContext ctx) {
        ErrorPolicy policy = stage.getOnError();
        int maxRetries = 0;
        if (policy != null && policy.getMaxRetries() != null) {
            maxRetries = Math.min(policy.getMaxRetries(), MAX_RETRIES_HARD_LIMIT);
        }

        for (int attempt = 0; attempt <= maxRetries; attempt++) {
            long startTime = System.currentTimeMillis();
            try {
                StageResult result = executor.execute(stage, resolvedInput, ctx);
                return result;
            } catch (Exception e) {
                long elapsed = System.currentTimeMillis() - startTime;
                String errorCode = classifyError(e);
                boolean retryable = isRetryable(errorCode, policy);

                if (attempt < maxRetries && retryable) {
                    log.warn("[Workflow] Stage {} 失败，重试 {}/{}: error={}",
                            stage.getName(), attempt + 1, maxRetries, e.getMessage());
                    continue;
                }

                return StageResult.failed(stage.getName(), stage.getType(),
                        e.getMessage(), errorCode, elapsed);
            }
        }

        // 不应该到达这里
        return StageResult.failed(stage.getName(), stage.getType(),
                "重试耗尽", "UNKNOWN", 0);
    }

    private String classifyError(Exception e) {
        String msg = e.getMessage() != null ? e.getMessage().toLowerCase() : "";
        if (msg.contains("timeout")) return "TIMEOUT";
        if (msg.contains("navigation")) return "NAVIGATION_FAILED";
        if (msg.contains("element") && msg.contains("not found")) return "ELEMENT_NOT_FOUND";
        if (msg.contains("validation") || msg.contains("schema")) return "SCHEMA_INVALID";
        if (e instanceof ValidationException) return "SCHEMA_INVALID";
        return "UNKNOWN";
    }

    private boolean isRetryable(String errorCode, ErrorPolicy policy) {
        UnifiedDslSchema.ErrorCode code = null;
        for (UnifiedDslSchema.ErrorCode ec : UnifiedDslSchema.ErrorCode.values()) {
            if (ec.getCode().equals(errorCode)) {
                code = ec;
                break;
            }
        }
        if (code == null) return false;
        if (!code.isRetryable()) return false;

        // 如果 policy 指定了 error_codes 白名单，只对白名单中的错误码重试
        if (policy != null && policy.getErrorCodes() != null && !policy.getErrorCodes().isEmpty()) {
            return policy.getErrorCodes().contains(errorCode);
        }

        return true;
    }

    private void validateDslBasic(UnifiedDsl dsl) {
        if (dsl == null) throw new ValidationException("DSL 不能为空");
        if (dsl.getWorkflow() == null) throw new ValidationException("DSL 缺少 workflow 定义");
        if (dsl.getWorkflow().getStages() == null || dsl.getWorkflow().getStages().isEmpty()) {
            throw new ValidationException("DSL workflow 必须包含至少一个 stage");
        }
    }

    private String calculateDslHash(UnifiedDsl dsl) {
        try {
            String json = objectMapper.writeValueAsString(dsl);
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(json.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder();
            for (byte b : hash) {
                String h = Integer.toHexString(0xff & b);
                if (h.length() == 1) hex.append('0');
                hex.append(h);
            }
            return hex.toString();
        } catch (Exception e) {
            log.warn("计算 DSL hash 失败", e);
            return "unknown";
        }
    }

    private void persistWorkflowExecution(String id, String projectId, String runId,
                                           String dslHash, UnifiedDsl dsl, int totalStages) {
        try {
            String dslJson = objectMapper.writeValueAsString(dsl);
            workflowExecutionMapper.insert(id, projectId, runId, dslHash, dslJson, "PENDING", totalStages);
        } catch (Exception e) {
            log.error("持久化 workflow execution 失败", e);
        }
    }

    private void updateProgress(String id, String currentStage, int completedStages,
                                 List<StageResult> results, VariableResolver.VariableContext varCtx) {
        try {
            String resultsJson = objectMapper.writeValueAsString(results);
            workflowExecutionMapper.updateProgress(id, "RUNNING", currentStage, completedStages, resultsJson, null);
        } catch (Exception e) {
            log.warn("更新 workflow 进度失败", e);
        }
    }

    private void completeWorkflowExecution(String id, String status, List<StageResult> results) {
        try {
            String resultsJson = objectMapper.writeValueAsString(results);
            workflowExecutionMapper.complete(id, status, resultsJson);
        } catch (Exception e) {
            log.error("完成 workflow execution 失败", e);
        }
    }

    // ═══════════════════════════════════════════════
    // Workflow 执行结果
    // ═══════════════════════════════════════════════

    public record WorkflowResult(
            String workflowExecutionId,
            String status,
            List<StageResult> stageResults,
            String dslHash
    ) {
        public boolean isSuccess() {
            return "COMPLETED".equals(status);
        }

        public boolean isFailed() {
            return "FAILED".equals(status) || "ABORTED".equals(status);
        }
    }
}
