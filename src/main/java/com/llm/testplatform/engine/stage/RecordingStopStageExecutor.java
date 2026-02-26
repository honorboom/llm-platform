package com.llm.testplatform.engine.stage;

import com.llm.testplatform.dto.RecordingRequest.StopRecordingRequest;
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
 * 录制停止 Stage 执行器
 *
 * type: recording.stop
 *
 * 输入参数：
 * - recording_id: 要停止的录制 ID
 * - goal_override: 覆盖录制目标描述（可选）
 * - capture_snapshots: 是否捕获快照（可选，默认 true）
 *
 * 输出：
 * - recording_id: 录制 ID
 * - status: 录制状态（STOPPED）
 * - trace_ref: Trace 文件引用
 * - har_ref: HAR 文件引用
 * - manifest_ref: Manifest 文件引用
 * - user_steps_count: 用户操作步骤数
 * - duration_ms: 录制时长（毫秒）
 */
@Component
@Slf4j
public class RecordingStopStageExecutor implements StageExecutor {

    private final RecordingService recordingService;

    public RecordingStopStageExecutor(RecordingService recordingService) {
        this.recordingService = recordingService;
    }

    @Override
    public String getType() {
        return "recording.stop";
    }

    @Override
    public StageResult execute(UnifiedDslSchema.Stage stage, Map<String, Object> resolvedInput,
                               StageExecutionContext context) {
        long startTime = System.currentTimeMillis();
        String stageName = stage.getName();

        try {
            // 提取输入参数
            String recordingId = getRequiredString(resolvedInput, "recording_id");
            String goalOverride = getStringOrDefault(resolvedInput, "goal_override", null);
            boolean captureSnapshots = getBooleanOrDefault(resolvedInput, "capture_snapshots", true);

            log.info("[{}] recording.stop 开始: recordingId={}", context.runId(), recordingId);

            // 构造停止请求
            StopRecordingRequest request = StopRecordingRequest.builder()
                    .captureSnapshots(captureSnapshots)
                    .goalOverride(goalOverride)
                    .build();

            // 调用 RecordingService 停止录制
            Recording recording = recordingService.stopRecording(recordingId, request);

            // 构造输出
            Map<String, Object> output = new HashMap<>();
            output.put("recording_id", recording.getId());
            output.put("status", recording.getStatus().name());
            output.put("trace_ref", recording.getTraceRef());
            output.put("har_ref", recording.getHarRef());
            output.put("manifest_ref", recording.getManifestRef());
            output.put("user_steps_count", recording.getStepCount());
            output.put("duration_ms", recording.getDurationMs());
            output.put("stopped_at", recording.getStoppedAt() != null ? recording.getStoppedAt().toString() : null);

            long timing = System.currentTimeMillis() - startTime;
            log.info("[{}] recording.stop 完成: recordingId={}, steps={}, timingMs={}",
                    context.runId(), recordingId, recording.getStepCount(), timing);

            return StageResult.success(stageName, getType(), output, timing);

        } catch (Exception e) {
            long timing = System.currentTimeMillis() - startTime;
            log.error("[{}] recording.stop 失败: error={}", context.runId(), e.getMessage());
            return StageResult.failed(stageName, getType(), e.getMessage(), classifyError(e), timing);
        }
    }

    private String getRequiredString(Map<String, Object> input, String key) {
        Object value = input.get(key);
        if (value == null || value.toString().trim().isEmpty()) {
            throw new ExecutionException("recording.stop 缺少必需参数: " + key);
        }
        return value.toString().trim();
    }

    private String getStringOrDefault(Map<String, Object> input, String key, String defaultValue) {
        Object value = input.get(key);
        if (value == null || value.toString().trim().isEmpty()) return defaultValue;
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
        if (msg.contains("不存在")) return "RECORDING_NOT_FOUND";
        if (msg.contains("状态不正确")) return "INVALID_STATE";
        if (msg.contains("timeout")) return "TIMEOUT";
        return "UNKNOWN";
    }
}
