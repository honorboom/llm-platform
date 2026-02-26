package com.llm.testplatform.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.llm.testplatform.dto.RecordingRequest.StartRecordingRequest;
import com.llm.testplatform.dto.RecordingRequest.StopRecordingRequest;
import com.llm.testplatform.exception.ValidationException;
import com.llm.testplatform.mapper.RecordingMapper;
import com.llm.testplatform.model.Recording;
import com.llm.testplatform.model.Recording.RecordingStatus;
import com.llm.testplatform.playwright.PlaywrightContextManager;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.*;

/**
 * 录制核心服务
 *
 * 职责：
 * 1. startRecording(): 创建录制记录，启动 Playwright tracing
 * 2. stopRecording(): 停止录制，归档产物，生成 manifest
 * 3. 查询/删除录制
 * 4. 状态机校验
 *
 * 状态转换：RECORDING -> STOPPED -> (HARDENING -> HARDENED 或 FAILED)
 */
@Service
@Slf4j
public class RecordingService {

    private final RecordingMapper recordingMapper;
    private final RecordingAssetManager assetManager;
    private final TraceAnalyzer traceAnalyzer;
    private final PlaywrightContextManager playwrightManager;
    private final ObjectMapper objectMapper;

    public RecordingService(RecordingMapper recordingMapper,
                           RecordingAssetManager assetManager,
                           TraceAnalyzer traceAnalyzer,
                           PlaywrightContextManager playwrightManager,
                           ObjectMapper objectMapper) {
        this.recordingMapper = recordingMapper;
        this.assetManager = assetManager;
        this.traceAnalyzer = traceAnalyzer;
        this.playwrightManager = playwrightManager;
        this.objectMapper = objectMapper;
    }

    /**
     * 开始录制
     *
     * 1. 创建录制记录
     * 2. 启动 Playwright 浏览器（有头模式），开启 Tracing
     * 3. 导航到目标 URL，用户在弹出的浏览器窗口中手动操作
     */
    public Recording startRecording(StartRecordingRequest request) {
        // 校验项目是否已有活跃录制
        List<Recording> activeRecordings = recordingMapper.findActiveByProjectId(request.getProjectId());
        if (!activeRecordings.isEmpty()) {
            throw new ValidationException("项目已有一个活跃录制: " + activeRecordings.get(0).getId());
        }

        String recordingId = "rec-" + UUID.randomUUID().toString().substring(0, 8);
        LocalDateTime now = LocalDateTime.now();

        // 计算过期时间
        int ttlDays = 30;
        if (request.getOptions() != null && request.getOptions().getTtlDays() != null) {
            ttlDays = request.getOptions().getTtlDays();
        }

        Recording recording = Recording.builder()
                .id(recordingId)
                .projectId(request.getProjectId())
                .name(request.getName())
                .goal(request.getGoal())
                .status(RecordingStatus.RECORDING)
                .targetUrl(request.getTargetUrl())
                .assetDir(assetManager.getRecordingDir(recordingId).toString())
                .startedAt(now)
                .expiresAt(now.plusDays(ttlDays))
                .createdAt(now)
                .updatedAt(now)
                .build();

        recordingMapper.insert(recording);
        log.info("录制已创建: id={}, project={}, url={}", recordingId, request.getProjectId(), request.getTargetUrl());

        // 确保录制资产目录存在
        try {
            assetManager.ensureRecordingDir(recordingId);
        } catch (Exception e) {
            log.error("创建录制资产目录失败", e);
        }

        // 启动 Playwright 浏览器并导航到目标 URL
        try {
            var contextInfo = playwrightManager.createContext(recordingId);
            // 注入用户交互捕获脚本（跨页面持久化）
            playwrightManager.injectRecordingScript(recordingId);
            contextInfo.getPage().navigate(request.getTargetUrl());
            log.info("录制浏览器已启动并导航到: {}", request.getTargetUrl());
        } catch (Exception e) {
            log.error("启动录制浏览器失败: {}", e.getMessage(), e);
            // 浏览器启动失败时标记录制失败
            recording.setStatus(RecordingStatus.FAILED);
            recording.setErrorMessage("启动录制浏览器失败: " + e.getMessage());
            recording.setUpdatedAt(LocalDateTime.now());
            recordingMapper.update(recording);
            throw new RuntimeException("启动录制浏览器失败: " + e.getMessage(), e);
        }

        return recording;
    }

    /**
     * 停止录制并归档产物
     *
     * 1. 停止 Playwright Tracing，导出 trace.zip 到录制资产目录
     * 2. 关闭浏览器上下文
     * 3. 解析 trace 提取用户步骤
     * 4. 构建 recording_manifest.json
     */
    public Recording stopRecording(String recordingId, StopRecordingRequest request) {
        Recording recording = getRecordingOrThrow(recordingId);
        validateState(recording, RecordingStatus.RECORDING);

        LocalDateTime now = LocalDateTime.now();
        long durationMs = java.time.Duration.between(recording.getStartedAt(), now).toMillis();

        try {
            // 1. 从浏览器中提取捕获的用户交互事件（必须在关闭浏览器之前）
            List<Map<String, Object>> capturedEvents = playwrightManager.extractRecordedEvents(recordingId);
            log.info("提取到 {} 个用户交互事件", capturedEvents.size());

            // 2. 停止 Playwright tracing 并导出 trace.zip 到录制资产目录
            Path traceDir = assetManager.getRecordingDir(recordingId);
            Path tracePath = traceDir.resolve("trace.zip");

            playwrightManager.stopTracingAndClose(recordingId, tracePath);
            log.info("录制浏览器已关闭，Trace 已导出: {}", tracePath);

            String traceRef = tracePath.toString();
            String harRef = traceDir.resolve("network.har").toString();

            // 3. 解析 trace 提取用户步骤（可能为空，因为手动操作不在 trace 中）
            TraceAnalyzer.TraceAnalysisResult analysis = traceAnalyzer.analyzeTrace(traceRef);

            // 4. 将 JS 捕获的事件转换为 UserStep 格式，合并到 analysis 中
            List<TraceAnalyzer.UserStep> mergedSteps = mergeUserSteps(analysis.userSteps(), capturedEvents);

            // 4b. 从 trace.zip 解压截图到 screenshots/ 目录
            List<String> extractedScreenshots = assetManager.extractScreenshotsFromTrace(
                    recordingId, analysis.screenshotPaths());

            TraceAnalyzer.TraceAnalysisResult enrichedAnalysis = new TraceAnalyzer.TraceAnalysisResult(
                    mergedSteps,
                    analysis.networkSummary(),
                    extractedScreenshots.isEmpty() ? analysis.screenshotPaths() : extractedScreenshots,
                    durationMs
            );

            // 5. 构建 recording_manifest
            Map<String, Object> manifest = buildManifest(recording, traceRef, harRef, enrichedAnalysis, request);
            String manifestRef = assetManager.saveManifest(recordingId, manifest);

            // 6. 更新数据库
            recording.setStatus(RecordingStatus.STOPPED);
            recording.setTraceRef(traceRef);
            recording.setHarRef(harRef);
            recording.setManifestRef(manifestRef);
            recording.setStepCount(mergedSteps.size());
            recording.setDurationMs(durationMs);
            recording.setStoppedAt(now);
            recording.setUpdatedAt(now);

            // 更新 goal（如果 override）
            if (request != null && request.getGoalOverride() != null) {
                recording.setGoal(request.getGoalOverride());
            }

            recordingMapper.update(recording);
            log.info("录制已停止: id={}, steps={}, duration={}ms", recordingId, analysis.userSteps().size(), durationMs);

            return recording;
        } catch (Exception e) {
            // 确保浏览器上下文被清理
            try {
                playwrightManager.closeContext(recordingId);
            } catch (Exception ignored) {
            }

            recording.setStatus(RecordingStatus.FAILED);
            recording.setErrorMessage("停止录制失败: " + e.getMessage());
            recording.setUpdatedAt(LocalDateTime.now());
            recordingMapper.update(recording);
            throw new RuntimeException("停止录制失败: " + e.getMessage(), e);
        }
    }

    /**
     * 获取录制详情
     */
    public Optional<Recording> getRecordingById(String id) {
        return recordingMapper.findById(id);
    }

    /**
     * 获取项目的所有录制
     */
    public List<Recording> getRecordingsByProjectId(String projectId) {
        return recordingMapper.findByProjectId(projectId);
    }

    /**
     * 获取所有录制
     */
    public List<Recording> getAllRecordings() {
        return recordingMapper.findAll();
    }

    /**
     * 删除录制
     */
    public void deleteRecording(String recordingId) {
        Recording recording = getRecordingOrThrow(recordingId);

        // 如果浏览器还在运行（RECORDING 状态），先关闭
        if (recording.getStatus() == RecordingStatus.RECORDING) {
            try {
                playwrightManager.closeContext(recordingId);
                log.info("删除前已关闭录制浏览器: id={}", recordingId);
            } catch (Exception e) {
                log.warn("关闭录制浏览器失败（继续删除）: id={}", recordingId, e);
            }
        }

        assetManager.deleteAllAssets(recordingId);
        recordingMapper.deleteById(recordingId);
        log.info("录制已删除: id={}", recordingId);
    }

    // ════════════════ 内部方法 ════════════════

    /**
     * 合并 Trace 中解析的步骤和 JS 捕获的用户事件。
     * JS 捕获的事件是主要数据来源（记录用户手动操作），
     * Trace 中的步骤作为补充（如果有的话）。
     */
    private List<TraceAnalyzer.UserStep> mergeUserSteps(
            List<TraceAnalyzer.UserStep> traceSteps,
            List<Map<String, Object>> capturedEvents) {

        List<TraceAnalyzer.UserStep> result = new ArrayList<>();

        // 优先使用 JS 捕获的事件
        int index = 1;
        for (Map<String, Object> event : capturedEvents) {
            String action = String.valueOf(event.getOrDefault("action", ""));
            String url = event.containsKey("url") ? String.valueOf(event.get("url")) : null;
            String label = event.containsKey("label") ? String.valueOf(event.get("label")) : null;
            String valueMasked = event.containsKey("value_masked") ? String.valueOf(event.get("value_masked")) : null;
            String selector = event.containsKey("selector") ? String.valueOf(event.get("selector")) : null;

            long timestampMs = 0;
            Object tsObj = event.get("timestamp_ms");
            if (tsObj instanceof Number num) {
                timestampMs = num.longValue();
            }

            // 过滤掉空 action
            if (action.isEmpty()) continue;

            result.add(new TraceAnalyzer.UserStep(
                    index++,
                    action,
                    selector,     // elementId 位置放 selector
                    null,         // snapshotId
                    url,
                    valueMasked,
                    label,
                    timestampMs,
                    null          // screenshotRef
            ));
        }

        // 如果 JS 没有捕获到任何事件，回退到 trace 分析结果
        if (result.isEmpty() && !traceSteps.isEmpty()) {
            return traceSteps;
        }

        return result;
    }

    public Recording getRecordingOrThrow(String recordingId) {
        return recordingMapper.findById(recordingId)
                .orElseThrow(() -> new ValidationException("录制不存在: " + recordingId));
    }

    public void validateState(Recording recording, RecordingStatus expected) {
        if (recording.getStatus() != expected) {
            throw new ValidationException(
                String.format("录制状态不正确: 当前=%s, 期望=%s", recording.getStatus(), expected));
        }
    }

    private Map<String, Object> buildManifest(Recording recording, String traceRef, String harRef,
                                                TraceAnalyzer.TraceAnalysisResult analysis,
                                                StopRecordingRequest request) {
        Map<String, Object> manifest = new LinkedHashMap<>();
        manifest.put("$schema", "recording_manifest_v1");
        manifest.put("recording_id", recording.getId());
        manifest.put("project_id", recording.getProjectId());
        manifest.put("name", recording.getName());
        manifest.put("goal", recording.getGoal());
        manifest.put("target_url", recording.getTargetUrl());
        manifest.put("status", "STOPPED");
        manifest.put("trace_ref", traceRef);
        manifest.put("har_ref", harRef);

        // snapshots
        manifest.put("snapshots", List.of());

        // screenshots
        List<Map<String, Object>> screenshotList = new ArrayList<>();
        for (String path : analysis.screenshotPaths()) {
            String name = Path.of(path).getFileName().toString();
            screenshotList.add(Map.of("name", name, "path", path, "timestamp_ms", 0));
        }
        manifest.put("screenshots", screenshotList);

        // network_summary
        Map<String, Object> netSummary = new LinkedHashMap<>();
        netSummary.put("total_requests", analysis.networkSummary().totalRequests());
        List<Map<String, Object>> apiCallsList = new ArrayList<>();
        for (var call : analysis.networkSummary().apiCalls()) {
            Map<String, Object> c = new LinkedHashMap<>();
            c.put("method", call.method());
            c.put("url_pattern", call.urlPattern());
            c.put("status", call.status());
            c.put("response_time_ms", call.responseTimeMs());
            c.put("timestamp_ms", call.timestampMs());
            apiCallsList.add(c);
        }
        netSummary.put("api_calls", apiCallsList);
        netSummary.put("static_resources", analysis.networkSummary().staticResources());
        netSummary.put("failed_requests", analysis.networkSummary().failedRequests());
        manifest.put("network_summary", netSummary);

        // user_steps
        List<Map<String, Object>> stepsList = new ArrayList<>();
        for (var step : analysis.userSteps()) {
            Map<String, Object> s = new LinkedHashMap<>();
            s.put("index", step.index());
            s.put("action", step.action());
            if (step.elementId() != null) s.put("element_id", step.elementId());
            if (step.snapshotId() != null) s.put("snapshot_id", step.snapshotId());
            if (step.url() != null) s.put("url", step.url());
            if (step.valueMasked() != null) s.put("value_masked", step.valueMasked());
            if (step.label() != null) s.put("label", step.label());
            s.put("timestamp_ms", step.timestampMs());
            if (step.screenshotRef() != null) s.put("screenshot_ref", step.screenshotRef());
            stepsList.add(s);
        }
        manifest.put("user_steps", stepsList);

        // timing
        Map<String, Object> timing = new LinkedHashMap<>();
        timing.put("started_at", recording.getStartedAt().toString());
        timing.put("stopped_at", LocalDateTime.now().toString());
        timing.put("duration_ms", analysis.durationMs());
        manifest.put("timing", timing);

        // version
        Map<String, Object> version = new LinkedHashMap<>();
        version.put("manifest_version", "1.0");
        version.put("platform_version", "2.0");
        version.put("trace_format", "playwright-1.40");
        manifest.put("version", version);

        return manifest;
    }
}
