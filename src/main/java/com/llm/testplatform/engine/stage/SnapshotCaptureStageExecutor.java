package com.llm.testplatform.engine.stage;

import com.llm.testplatform.dsl.UnifiedDslSchema;
import com.llm.testplatform.engine.StageExecutor;
import com.llm.testplatform.engine.StageResult;
import com.llm.testplatform.exception.ExecutionException;
import com.llm.testplatform.model.PageSnapshot;
import com.llm.testplatform.service.PageAnalysisService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.Map;

/**
 * 页面快照捕获 Stage 执行器
 *
 * type: snapshot.capture
 *
 * 输入参数：
 * - url: 要捕获的页面 URL
 * - force_refresh: 是否强制重新分析（可选，默认 false）
 *
 * 输出：
 * - snapshot_id: 页面快照 ID
 * - url: 页面 URL
 * - title: 页面标题
 * - element_count: 交互元素数量
 */
@Component
@Slf4j
public class SnapshotCaptureStageExecutor implements StageExecutor {

    private final PageAnalysisService pageAnalysisService;

    public SnapshotCaptureStageExecutor(PageAnalysisService pageAnalysisService) {
        this.pageAnalysisService = pageAnalysisService;
    }

    @Override
    public String getType() {
        return "snapshot.capture";
    }

    @Override
    public StageResult execute(UnifiedDslSchema.Stage stage, Map<String, Object> resolvedInput,
                               StageExecutionContext context) {
        long startTime = System.currentTimeMillis();
        String stageName = stage.getName();

        try {
            // 提取输入参数
            String url = getRequiredString(resolvedInput, "url");
            boolean forceRefresh = getBooleanOrDefault(resolvedInput, "force_refresh", false);

            log.info("[{}] snapshot.capture 开始: url={}, forceRefresh={}", context.runId(), url, forceRefresh);

            // 调用 PageAnalysisService 执行页面分析
            PageSnapshot snapshot = pageAnalysisService.analyzePage(
                    context.projectId(), url, context.sessionId(), forceRefresh);

            if (snapshot == null) {
                throw new ExecutionException("页面快照捕获失败: 返回为 null, url=" + url);
            }

            // 构造输出
            Map<String, Object> output = new HashMap<>();
            output.put("snapshot_id", snapshot.getId());
            output.put("url", url);
            output.put("title", snapshot.getTitle());
            output.put("element_count", snapshot.getInteractiveElements() != null ?
                    snapshot.getInteractiveElements().length() : 0);

            long timing = System.currentTimeMillis() - startTime;
            log.info("[{}] snapshot.capture 完成: snapshotId={}, timingMs={}",
                    context.runId(), snapshot.getId(), timing);

            return StageResult.success(stageName, getType(), output, timing);

        } catch (Exception e) {
            long timing = System.currentTimeMillis() - startTime;
            log.error("[{}] snapshot.capture 失败: error={}", context.runId(), e.getMessage());
            return StageResult.failed(stageName, getType(), e.getMessage(), classifyError(e), timing);
        }
    }

    private String getRequiredString(Map<String, Object> input, String key) {
        Object value = input.get(key);
        if (value == null || value.toString().trim().isEmpty()) {
            throw new ExecutionException("snapshot.capture 缺少必需参数: " + key);
        }
        return value.toString().trim();
    }

    private boolean getBooleanOrDefault(Map<String, Object> input, String key, boolean defaultValue) {
        Object value = input.get(key);
        if (value == null) return defaultValue;
        if (value instanceof Boolean) return (Boolean) value;
        return Boolean.parseBoolean(value.toString());
    }

    private String classifyError(Exception e) {
        String msg = e.getMessage() != null ? e.getMessage().toLowerCase() : "";
        if (msg.contains("timeout")) return "TIMEOUT";
        if (msg.contains("navigation") || msg.contains("navigate")) return "NAVIGATION_FAILED";
        return "UNKNOWN";
    }
}
