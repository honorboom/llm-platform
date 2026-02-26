package com.llm.testplatform.engine.stage;

import com.llm.testplatform.dsl.UnifiedDslSchema;
import com.llm.testplatform.engine.StageExecutor;
import com.llm.testplatform.engine.StageResult;
import com.llm.testplatform.service.RunService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.*;

/**
 * 产物发布 Stage 执行器
 *
 * type: artifact.publish
 *
 * 负责在测试执行完成后，收集和发布测试产物：
 * - 截图（screenshot）
 * - Playwright 追踪文件（trace）
 * - 测试报告（report）
 * - 步骤结果摘要（summary）
 *
 * 输入参数：
 * - types: 要发布的产物类型列表（可选，默认 ["summary"]）
 * - include_screenshots: 是否包含截图（可选，默认 true）
 * - include_trace: 是否包含 trace 文件（可选，默认 false）
 *
 * 输出：
 * - artifacts: 产物清单列表
 * - artifact_count: 产物数量
 */
@Component
@Slf4j
public class ArtifactPublishStageExecutor implements StageExecutor {

    private final RunService runService;

    public ArtifactPublishStageExecutor(RunService runService) {
        this.runService = runService;
    }

    @Override
    public String getType() {
        return "artifact.publish";
    }

    @Override
    public StageResult execute(UnifiedDslSchema.Stage stage, Map<String, Object> resolvedInput,
                               StageExecutionContext context) {
        long startTime = System.currentTimeMillis();
        String stageName = stage.getName();

        try {
            log.info("[{}] artifact.publish 开始", context.runId());

            boolean includeScreenshots = getBooleanOrDefault(resolvedInput, "include_screenshots", true);
            boolean includeTrace = getBooleanOrDefault(resolvedInput, "include_trace", false);

            List<Map<String, String>> artifacts = new ArrayList<>();

            // 1. 发布执行摘要
            publishSummary(context.runId(), artifacts);

            // 2. 收集截图产物
            if (includeScreenshots) {
                collectScreenshots(context.runId(), artifacts);
            }

            // 3. 收集 trace 产物（预留）
            if (includeTrace) {
                collectTrace(context.runId(), artifacts);
            }

            // 构造输出
            Map<String, Object> output = new HashMap<>();
            output.put("artifacts", artifacts);
            output.put("artifact_count", artifacts.size());
            output.put("run_id", context.runId());

            long timing = System.currentTimeMillis() - startTime;
            log.info("[{}] artifact.publish 完成: artifacts={}, timingMs={}",
                    context.runId(), artifacts.size(), timing);

            return StageResult.success(stageName, getType(), output, timing);

        } catch (Exception e) {
            long timing = System.currentTimeMillis() - startTime;
            log.error("[{}] artifact.publish 失败: error={}", context.runId(), e.getMessage());
            return StageResult.failed(stageName, getType(), e.getMessage(),
                    "ARTIFACT_UPLOAD_FAILED", timing);
        }
    }

    /**
     * 发布执行摘要
     */
    private void publishSummary(String runId, List<Map<String, String>> artifacts) {
        try {
            var runOpt = runService.getRunById(runId);
            if (runOpt.isPresent()) {
                var run = runOpt.get();
                Map<String, String> summaryArtifact = new LinkedHashMap<>();
                summaryArtifact.put("type", "summary");
                summaryArtifact.put("run_id", runId);
                summaryArtifact.put("status", run.getStatus() != null ? run.getStatus().name() : "UNKNOWN");
                summaryArtifact.put("result", run.getResult() != null ? run.getResult().name() : "UNKNOWN");
                summaryArtifact.put("summary", run.getSummaryJson() != null ? run.getSummaryJson() : "");
                artifacts.add(summaryArtifact);
            }
        } catch (Exception e) {
            log.warn("发布执行摘要失败: runId={}", runId, e);
        }
    }

    /**
     * 收集截图产物
     */
    private void collectScreenshots(String runId, List<Map<String, String>> artifacts) {
        try {
            var stepResults = runService.getStepResults(runId);
            for (var result : stepResults) {
                if (result.getScreenshot() != null && !result.getScreenshot().isEmpty()) {
                    Map<String, String> screenshotArtifact = new LinkedHashMap<>();
                    screenshotArtifact.put("type", "screenshot");
                    screenshotArtifact.put("step_id", result.getStepId());
                    screenshotArtifact.put("path", result.getScreenshot());
                    artifacts.add(screenshotArtifact);
                }
            }
        } catch (Exception e) {
            log.warn("收集截图产物失败: runId={}", runId, e);
        }
    }

    /**
     * 收集 Playwright trace 产物（预留实现）
     */
    private void collectTrace(String runId, List<Map<String, String>> artifacts) {
        // V2 实现：当 TestCaseConfig.traceEnabled=true 时，
        // Playwright runner 会在 ${artifacts.dir}/${runId}/trace.zip 生成 trace
        // 此处预留：待与 PlaywrightContextManager 集成
        log.info("[{}] trace 收集暂未实现", runId);
    }

    private boolean getBooleanOrDefault(Map<String, Object> input, String key, boolean defaultValue) {
        Object value = input.get(key);
        if (value == null) return defaultValue;
        if (value instanceof Boolean) return (Boolean) value;
        return Boolean.parseBoolean(value.toString());
    }
}
