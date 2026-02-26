package com.llm.testplatform.engine.stage;

import com.llm.testplatform.dto.RecordingRequest.StartRecordingRequest;
import com.llm.testplatform.dsl.UnifiedDslSchema;
import com.llm.testplatform.engine.StageExecutor;
import com.llm.testplatform.engine.StageResult;
import com.llm.testplatform.exception.ExecutionException;
import com.llm.testplatform.model.Recording;
import com.llm.testplatform.service.RecordingService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.Map;

/**
 * 录制启动 Stage 执行器
 *
 * type: recording.start
 *
 * 输入参数：
 * - target_url: 要录制的目标页面 URL
 * - recording_name: 录制名称（可选）
 * - goal: 录制目标描述（可选）
 * - project_id: 项目 ID（可选，优先使用 context 中的 projectId）
 *
 * 输出：
 * - recording_id: 创建的录制 ID
 * - status: 录制状态（RECORDING）
 * - target_url: 目标 URL
 * - started_at: 开始时间
 */
@Component
@Slf4j
public class RecordingStartStageExecutor implements StageExecutor {

    private final RecordingService recordingService;

    public RecordingStartStageExecutor(RecordingService recordingService) {
        this.recordingService = recordingService;
    }

    @Override
    public String getType() {
        return "recording.start";
    }

    @Override
    public StageResult execute(UnifiedDslSchema.Stage stage, Map<String, Object> resolvedInput,
                               StageExecutionContext context) {
        long startTime = System.currentTimeMillis();
        String stageName = stage.getName();

        try {
            // 提取输入参数
            String targetUrl = getRequiredString(resolvedInput, "target_url");
            String recordingName = getStringOrDefault(resolvedInput, "recording_name", "录制-" + System.currentTimeMillis());
            String goal = getStringOrDefault(resolvedInput, "goal", null);
            String projectId = getStringOrDefault(resolvedInput, "project_id", context.projectId());

            log.info("[{}] recording.start 开始: targetUrl={}, name={}", context.runId(), targetUrl, recordingName);

            // 构造录制请求
            StartRecordingRequest request = StartRecordingRequest.builder()
                    .projectId(projectId)
                    .targetUrl(targetUrl)
                    .name(recordingName)
                    .goal(goal)
                    .build();

            // 调用 RecordingService 启动录制
            Recording recording = recordingService.startRecording(request);

            // 构造输出
            Map<String, Object> output = new HashMap<>();
            output.put("recording_id", recording.getId());
            output.put("status", recording.getStatus().name());
            output.put("target_url", recording.getTargetUrl());
            output.put("started_at", recording.getStartedAt() != null ? recording.getStartedAt().toString() : null);

            long timing = System.currentTimeMillis() - startTime;
            log.info("[{}] recording.start 完成: recordingId={}, timingMs={}",
                    context.runId(), recording.getId(), timing);

            return StageResult.success(stageName, getType(), output, timing);

        } catch (Exception e) {
            long timing = System.currentTimeMillis() - startTime;
            log.error("[{}] recording.start 失败: error={}", context.runId(), e.getMessage());
            return StageResult.failed(stageName, getType(), e.getMessage(), classifyError(e), timing);
        }
    }

    private String getRequiredString(Map<String, Object> input, String key) {
        Object value = input.get(key);
        if (value == null || value.toString().trim().isEmpty()) {
            throw new ExecutionException("recording.start 缺少必需参数: " + key);
        }
        return value.toString().trim();
    }

    private String getStringOrDefault(Map<String, Object> input, String key, String defaultValue) {
        Object value = input.get(key);
        if (value == null || value.toString().trim().isEmpty()) return defaultValue;
        return value.toString().trim();
    }

    private String classifyError(Exception e) {
        String msg = e.getMessage() != null ? e.getMessage().toLowerCase() : "";
        if (msg.contains("已有一个活跃录制") || msg.contains("active")) return "DUPLICATE_RECORDING";
        if (msg.contains("不能为空") || msg.contains("缺少")) return "MISSING_PARAMETER";
        return "UNKNOWN";
    }
}
