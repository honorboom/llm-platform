package com.llm.testplatform.controller;

import com.llm.testplatform.dto.RecordingRequest.*;
import com.llm.testplatform.dto.RecordingResponse.*;
import com.llm.testplatform.exception.ValidationException;
import com.llm.testplatform.model.Recording;
import com.llm.testplatform.service.HardenService;
import com.llm.testplatform.service.RecordingAssetManager;
import com.llm.testplatform.service.RecordingService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * 录制 API 控制器
 *
 * 提供录制的全生命周期管理：创建->停止->加固->查询->删除
 */
@RestController
@RequestMapping("/api/recordings")
@Slf4j
public class RecordingController {

    private final RecordingService recordingService;
    private final HardenService hardenService;
    private final RecordingAssetManager assetManager;

    public RecordingController(RecordingService recordingService, HardenService hardenService,
                               RecordingAssetManager assetManager) {
        this.recordingService = recordingService;
        this.hardenService = hardenService;
        this.assetManager = assetManager;
    }

    /**
     * POST /api/recordings/start - 创建录制会话
     */
    @PostMapping("/start")
    public ResponseEntity<?> startRecording(@RequestBody StartRecordingRequest request) {
        try {
            if (request.getProjectId() == null || request.getProjectId().isEmpty()) {
                throw new ValidationException("projectId 不能为空");
            }
            if (request.getTargetUrl() == null || request.getTargetUrl().isEmpty()) {
                throw new ValidationException("targetUrl 不能为空");
            }
            if (request.getName() == null || request.getName().isEmpty()) {
                request.setName("录制-" + System.currentTimeMillis());
            }

            Recording recording = recordingService.startRecording(request);

            StartRecordingResponse response = StartRecordingResponse.builder()
                    .recordingId(recording.getId())
                    .status(recording.getStatus().name())
                    .targetUrl(recording.getTargetUrl())
                    .startedAt(recording.getStartedAt())
                    .expiresAt(recording.getExpiresAt())
                    .build();

            log.info("录制已创建: id={}, project={}", recording.getId(), request.getProjectId());
            return ResponseEntity.status(HttpStatus.CREATED).body(response);
        } catch (ValidationException e) {
            log.warn("创建录制验证失败: {}", e.getMessage());
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        } catch (Exception e) {
            log.error("创建录制异常", e);
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    /**
     * POST /api/recordings/{id}/stop - 停止录制
     */
    @PostMapping("/{id}/stop")
    public ResponseEntity<?> stopRecording(@PathVariable String id, @RequestBody(required = false) StopRecordingRequest request) {
        try {
            Recording recording = recordingService.stopRecording(id, request);

            StopRecordingResponse response = StopRecordingResponse.builder()
                    .recordingId(recording.getId())
                    .status(recording.getStatus().name())
                    .traceRef(recording.getTraceRef())
                    .harRef(recording.getHarRef())
                    .manifestRef(recording.getManifestRef())
                    .userStepsCount(recording.getStepCount())
                    .durationMs(recording.getDurationMs())
                    .stoppedAt(recording.getStoppedAt())
                    .build();

            log.info("录制已停止: id={}, steps={}", id, recording.getStepCount());
            return ResponseEntity.ok(response);
        } catch (ValidationException e) {
            log.warn("停止录制验证失败: {}", e.getMessage());
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        } catch (Exception e) {
            log.error("停止录制异常: id={}", id, e);
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    /**
     * POST /api/recordings/{id}/harden - AI 加固
     */
    @PostMapping("/{id}/harden")
    public ResponseEntity<?> hardenRecording(@PathVariable String id, @RequestBody(required = false) HardenRecordingRequest request) {
        try {
            Recording recording = hardenService.hardenRecording(id, request);

            // 如果加固失败（HardenService 内部捕获异常后标记为 FAILED），返回错误响应
            if (recording.getStatus() == Recording.RecordingStatus.FAILED) {
                log.warn("录制加固失败: id={}, error={}", id, recording.getErrorMessage());
                return ResponseEntity.status(HttpStatus.UNPROCESSABLE_ENTITY)
                        .body(Map.of("error", recording.getErrorMessage() != null
                                ? recording.getErrorMessage() : "加固失败"));
            }

            HardenRecordingResponse response = HardenRecordingResponse.builder()
                    .recordingId(recording.getId())
                    .status(recording.getStatus().name())
                    .planIrRef(recording.getPlanIrRef())
                    .planIrHash(recording.getPlanIrHash())
                    .testId(recording.getTestId())
                    .compilerVersion(recording.getCompilerVersion())
                    .promptVersion(recording.getPromptVersion())
                    .stepsCount(recording.getStepCount())
                    .hardenedAt(recording.getHardenedAt())
                    .hardenDurationMs(recording.getHardenDurationMs())
                    .build();

            log.info("录制加固完成: id={}, testId={}", id, response.getTestId());
            return ResponseEntity.ok(response);
        } catch (ValidationException e) {
            log.warn("加固验证失败: {}", e.getMessage());
            return ResponseEntity.status(HttpStatus.UNPROCESSABLE_ENTITY).body(Map.of("error", e.getMessage()));
        } catch (Exception e) {
            log.error("加固异常: id={}", id, e);
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    /**
     * GET /api/recordings/{id} - 查看录制详情
     */
    @GetMapping("/{id}")
    public ResponseEntity<?> getRecording(@PathVariable String id) {
        try {
            return recordingService.getRecordingById(id)
                    .map(recording -> ResponseEntity.ok((Object) recording))
                    .orElse(ResponseEntity.notFound().build());
        } catch (Exception e) {
            log.error("获取录制详情失败: id={}", id, e);
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    /**
     * GET /api/recordings - 列表录制
     */
    @GetMapping
    public ResponseEntity<?> listRecordings(@RequestParam(required = false) String projectId,
                                             @RequestParam(required = false) String status) {
        try {
            List<Recording> recordings;
            if (projectId != null && !projectId.isEmpty()) {
                recordings = recordingService.getRecordingsByProjectId(projectId);
            } else {
                recordings = recordingService.getAllRecordings();
            }

            if (status != null && !status.isEmpty()) {
                recordings = recordings.stream()
                        .filter(r -> r.getStatus().name().equals(status))
                        .toList();
            }

            log.info("列表录制: 总数={}, projectId={}, status={}", recordings.size(), projectId, status);
            return ResponseEntity.ok(recordings);
        } catch (Exception e) {
            log.error("列表录制异常", e);
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    /**
     * GET /api/recordings/{id}/manifest - 获取录制 manifest（包含用户步骤）
     */
    @GetMapping("/{id}/manifest")
    public ResponseEntity<?> getManifest(@PathVariable String id) {
        try {
            // 先确认录制存在
            recordingService.getRecordingById(id)
                    .orElseThrow(() -> new ValidationException("录制不存在: " + id));

            Map<String, Object> manifest = assetManager.loadManifest(id);
            return ResponseEntity.ok(manifest);
        } catch (ValidationException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        } catch (java.io.IOException e) {
            log.warn("加载 manifest 失败: id={}, error={}", id, e.getMessage());
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(Map.of("error", "Manifest 文件不存在或无法读取"));
        } catch (Exception e) {
            log.error("获取 manifest 异常: id={}", id, e);
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    /**
     * DELETE /api/recordings/{id} - 删除录制
     */
    @DeleteMapping("/{id}")
    public ResponseEntity<?> deleteRecording(@PathVariable String id) {
        try {
            recordingService.deleteRecording(id);
            log.info("录制已删除: id={}", id);
            return ResponseEntity.ok(Map.of("message", "录制已删除"));
        } catch (Exception e) {
            log.error("删除录制异常: id={}", id, e);
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }
}
