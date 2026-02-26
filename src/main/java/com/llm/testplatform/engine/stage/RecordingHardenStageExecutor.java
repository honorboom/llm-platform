package com.llm.testplatform.engine.stage;

import com.llm.testplatform.dto.RecordingRequest.HardenRecordingRequest;
import com.llm.testplatform.dsl.UnifiedDslSchema;
import com.llm.testplatform.engine.StageExecutor;
import com.llm.testplatform.engine.StageResult;
import com.llm.testplatform.exception.ExecutionException;
import com.llm.testplatform.model.Recording;
import com.llm.testplatform.service.HardenService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.Map;

/**
 * 录制加固 Stage 执行器
 *
 * type: recording.harden
 *
 * 将录制的用户操作通过 AI 加固为稳定的测试用例。
 *
 * 输入参数：
 * - recording_id: 要加固的录制 ID
 * - goal_override: 覆盖录制目标描述（可选）
 * - max_steps: 最大步骤数限制（可选，默认 12）
 * - include_network_assertions: 是否包含网络断言（可选，默认 true）
 *
 * 输出：
 * - recording_id: 录制 ID
 * - test_id: 生成的测试用例 ID
 * - plan_ir_ref: Plan IR 引用
 * - plan_ir_hash: Plan IR 哈希
 * - status: 加固状态（HARDENED）
 * - harden_duration_ms: 加固耗时（毫秒）
 * - compiler_version: 编译器版本
 */
@Component
@Slf4j
public class RecordingHardenStageExecutor implements StageExecutor {

    private final HardenService hardenService;

    public RecordingHardenStageExecutor(HardenService hardenService) {
        this.hardenService = hardenService;
    }

    @Override
    public String getType() {
        return "recording.harden";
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
            Integer maxSteps = getIntegerOrDefault(resolvedInput, "max_steps", 12);
            Boolean includeNetworkAssertions = getBooleanOrDefault(resolvedInput, "include_network_assertions", true);

            log.info("[{}] recording.harden 开始: recordingId={}, maxSteps={}", context.runId(), recordingId, maxSteps);

            // 构造加固请求
            HardenRecordingRequest request = HardenRecordingRequest.builder()
                    .goalOverride(goalOverride)
                    .maxSteps(maxSteps)
                    .includeNetworkAssertions(includeNetworkAssertions)
                    .build();

            // 调用 HardenService 执行加固
            Recording recording = hardenService.hardenRecording(recordingId, request);

            // 构造输出
            Map<String, Object> output = new HashMap<>();
            output.put("recording_id", recording.getId());
            output.put("test_id", recording.getTestId());
            output.put("plan_ir_ref", recording.getPlanIrRef());
            output.put("plan_ir_hash", recording.getPlanIrHash());
            output.put("status", recording.getStatus() != null ? recording.getStatus().name() : null);
            output.put("harden_duration_ms", recording.getHardenDurationMs());
            output.put("compiler_version", recording.getCompilerVersion());
            output.put("prompt_version", recording.getPromptVersion());
            output.put("hardened_at", recording.getHardenedAt() != null ? recording.getHardenedAt().toString() : null);

            long timing = System.currentTimeMillis() - startTime;
            log.info("[{}] recording.harden 完成: recordingId={}, testId={}, timingMs={}",
                    context.runId(), recordingId, recording.getTestId(), timing);

            return StageResult.success(stageName, getType(), output, timing);

        } catch (Exception e) {
            long timing = System.currentTimeMillis() - startTime;
            log.error("[{}] recording.harden 失败: error={}", context.runId(), e.getMessage());
            return StageResult.failed(stageName, getType(), e.getMessage(), classifyError(e), timing);
        }
    }

    private String getRequiredString(Map<String, Object> input, String key) {
        Object value = input.get(key);
        if (value == null || value.toString().trim().isEmpty()) {
            throw new ExecutionException("recording.harden 缺少必需参数: " + key);
        }
        return value.toString().trim();
    }

    private String getStringOrDefault(Map<String, Object> input, String key, String defaultValue) {
        Object value = input.get(key);
        if (value == null || value.toString().trim().isEmpty()) return defaultValue;
        return value.toString().trim();
    }

    private Integer getIntegerOrDefault(Map<String, Object> input, String key, Integer defaultValue) {
        Object value = input.get(key);
        if (value == null) return defaultValue;
        if (value instanceof Number) return ((Number) value).intValue();
        try {
            return Integer.parseInt(value.toString().trim());
        } catch (NumberFormatException e) {
            return defaultValue;
        }
    }

    private Boolean getBooleanOrDefault(Map<String, Object> input, String key, Boolean defaultValue) {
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
        if (msg.contains("llm") || msg.contains("ai")) return "LLM_ERROR";
        return "UNKNOWN";
    }
}
