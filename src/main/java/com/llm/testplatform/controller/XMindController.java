package com.llm.testplatform.controller;

import com.llm.testplatform.dto.XMindBatchRequest;
import com.llm.testplatform.dto.XMindConfig;
import com.llm.testplatform.dto.XMindGenerateRequest;
import com.llm.testplatform.dto.XMindTaskResponse;
import com.llm.testplatform.mapper.XMindTaskMapper;
import com.llm.testplatform.model.XMindTask;
import com.llm.testplatform.service.DocumentParserService;
import com.llm.testplatform.service.XMindGenerationService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * XMind 测试用例生成 API
 */
@RestController
@RequestMapping("/api/xmind")
@Slf4j
public class XMindController {

    private final XMindGenerationService xMindGenerationService;
    private final XMindTaskMapper xMindTaskMapper;
    private final DocumentParserService documentParserService;

    public XMindController(XMindGenerationService xMindGenerationService,
                           XMindTaskMapper xMindTaskMapper,
                           DocumentParserService documentParserService) {
        this.xMindGenerationService = xMindGenerationService;
        this.xMindTaskMapper = xMindTaskMapper;
        this.documentParserService = documentParserService;
    }

    /**
     * 手动生成 XMind（快照/录制/融合模式）
     */
    @PostMapping("/generate")
    public ResponseEntity<?> generate(@RequestBody XMindGenerateRequest request) {
        try {
            if (request.getProjectId() == null || request.getProjectId().isEmpty()) {
                return ResponseEntity.badRequest().body(Map.of("error", "projectId 不能为空"));
            }

            String sourceType = request.getSourceType() != null ? request.getSourceType() : "SNAPSHOT";
            XMindTask task;

            switch (sourceType.toUpperCase()) {
                case "SNAPSHOT":
                    if (request.getSnapshotIds() == null || request.getSnapshotIds().isEmpty()) {
                        return ResponseEntity.badRequest().body(Map.of("error", "snapshotIds 不能为空"));
                    }
                    task = xMindGenerationService.generateFromSnapshot(
                            request.getProjectId(), request.getSnapshotIds(), request.getConfig());
                    break;

                case "RECORDING":
                    if (request.getRecordingIds() == null || request.getRecordingIds().isEmpty()) {
                        return ResponseEntity.badRequest().body(Map.of("error", "recordingIds 不能为空"));
                    }
                    task = xMindGenerationService.generateFromRecording(
                            request.getProjectId(), request.getRecordingIds(), request.getConfig());
                    break;

                case "COMBINED":
                    task = xMindGenerationService.generateCombined(
                            request.getProjectId(), request.getSnapshotIds(),
                            request.getRecordingIds(), request.getConfig());
                    break;

                default:
                    return ResponseEntity.badRequest().body(Map.of("error", "不支持的 sourceType: " + sourceType));
            }

            return ResponseEntity.ok(XMindTaskResponse.from(task));
        } catch (Exception e) {
            log.error("XMind 生成失败", e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(Map.of("error", e.getMessage()));
        }
    }

    /**
     * 批量 URL 生成 XMind
     */
    @PostMapping("/generate-batch")
    public ResponseEntity<?> generateBatch(@RequestBody XMindBatchRequest request) {
        try {
            if (request.getProjectId() == null || request.getProjectId().isEmpty()) {
                return ResponseEntity.badRequest().body(Map.of("error", "projectId 不能为空"));
            }
            if (request.getUrls() == null || request.getUrls().isEmpty()) {
                return ResponseEntity.badRequest().body(Map.of("error", "urls 不能为空"));
            }

            XMindTask task = xMindGenerationService.generateBatch(
                    request.getProjectId(), request.getUrls(), request.getConfig());
            return ResponseEntity.ok(XMindTaskResponse.from(task));
        } catch (Exception e) {
            log.error("XMind 批量生成失败", e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(Map.of("error", e.getMessage()));
        }
    }

    /**
     * 需求文档上传生成 XMind
     */
    @PostMapping("/generate-from-document")
    public ResponseEntity<?> generateFromDocument(
            @RequestParam("file") MultipartFile file,
            @RequestParam("projectId") String projectId,
            @RequestParam(value = "depth", defaultValue = "4") Integer depth,
            @RequestParam(value = "scenarioTypes", defaultValue = "positive,negative,boundary") String scenarioTypes,
            @RequestParam(value = "customRequirements", required = false) String customRequirements) {
        try {
            if (projectId == null || projectId.trim().isEmpty()) {
                return ResponseEntity.badRequest().body(Map.of("error", "projectId 不能为空"));
            }

            // 解析文档
            String documentText = documentParserService.parseDocument(file);

            // 构建配置
            XMindConfig config = XMindConfig.builder()
                    .depth(depth)
                    .scenarioTypes(Arrays.asList(scenarioTypes.split(",")))
                    .customRequirements(customRequirements)
                    .build();

            // 生成
            XMindTask task = xMindGenerationService.generateFromRequirement(
                    projectId, documentText, file.getOriginalFilename(), config);
            return ResponseEntity.ok(XMindTaskResponse.from(task));
        } catch (Exception e) {
            log.error("XMind 需求文档生成失败", e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(Map.of("error", e.getMessage()));
        }
    }

    /**
     * 查询任务状态
     */
    @GetMapping("/tasks/{taskId}")
    public ResponseEntity<?> getTask(@PathVariable String taskId) {
        Optional<XMindTask> taskOpt = xMindTaskMapper.findById(taskId);
        if (taskOpt.isEmpty()) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok(XMindTaskResponse.from(taskOpt.get()));
    }

    /**
     * 获取用例树 JSON 预览
     */
    @GetMapping("/preview/{taskId}")
    public ResponseEntity<?> getPreview(@PathVariable String taskId) {
        Optional<XMindTask> taskOpt = xMindTaskMapper.findById(taskId);
        if (taskOpt.isEmpty()) {
            return ResponseEntity.notFound().build();
        }

        XMindTask task = taskOpt.get();
        if (!"COMPLETED".equals(task.getStatus()) || task.getResultJson() == null) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(Map.of("error", "任务未完成或无结果数据", "status", task.getStatus()));
        }

        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_JSON)
                .body(task.getResultJson());
    }

    /**
     * 下载 .xmind 文件
     */
    @GetMapping("/download/{taskId}")
    public ResponseEntity<?> download(@PathVariable String taskId) {
        Optional<XMindTask> taskOpt = xMindTaskMapper.findById(taskId);
        if (taskOpt.isEmpty()) {
            return ResponseEntity.notFound().build();
        }

        XMindTask task = taskOpt.get();
        if (!"COMPLETED".equals(task.getStatus()) || task.getFilePath() == null) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(Map.of("error", "文件不存在或任务未完成"));
        }

        Path filePath = Path.of(task.getFilePath());
        if (!Files.exists(filePath)) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(Map.of("error", "文件已被删除"));
        }

        Resource resource = new FileSystemResource(filePath);
        String fileName = "testcases_" + taskId.substring(0, 8) + ".xmind";

        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + fileName + "\"")
                .body(resource);
    }

    /**
     * 获取项目的任务列表
     */
    @GetMapping("/tasks")
    public ResponseEntity<?> listTasks(@RequestParam String projectId) {
        List<XMindTask> tasks = xMindTaskMapper.findByProjectId(projectId);
        List<XMindTaskResponse> responses = tasks.stream()
                .map(XMindTaskResponse::from)
                .toList();
        return ResponseEntity.ok(responses);
    }

    /**
     * 删除任务及文件
     */
    @DeleteMapping("/tasks/{taskId}")
    public ResponseEntity<?> deleteTask(@PathVariable String taskId) {
        Optional<XMindTask> taskOpt = xMindTaskMapper.findById(taskId);
        if (taskOpt.isEmpty()) {
            return ResponseEntity.notFound().build();
        }

        // 删除文件
        XMindTask task = taskOpt.get();
        if (task.getFilePath() != null) {
            try {
                Files.deleteIfExists(Path.of(task.getFilePath()));
            } catch (Exception e) {
                log.warn("删除 XMind 文件失败: path={}", task.getFilePath(), e);
            }
        }

        xMindTaskMapper.deleteById(taskId);
        return ResponseEntity.noContent().build();
    }
}
