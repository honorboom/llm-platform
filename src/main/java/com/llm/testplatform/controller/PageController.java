package com.llm.testplatform.controller;

import com.llm.testplatform.exception.ValidationException;
import com.llm.testplatform.mapper.PageSnapshotMapper;
import com.llm.testplatform.model.PageSnapshot;
import com.llm.testplatform.service.PageAnalysisService;
import com.llm.testplatform.service.PageContextService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 页面分析 API 控制器
 */
@RestController
@RequestMapping("/api/pages")
@Slf4j
public class PageController {

    private final PageAnalysisService pageAnalysisService;
    private final PageContextService pageContextService;
    private final PageSnapshotMapper pageSnapshotMapper;

    public PageController(PageAnalysisService pageAnalysisService,
                         PageContextService pageContextService,
                         PageSnapshotMapper pageSnapshotMapper) {
        this.pageAnalysisService = pageAnalysisService;
        this.pageContextService = pageContextService;
        this.pageSnapshotMapper = pageSnapshotMapper;
    }

    /**
     * 分析页面 (POST /api/pages/analyze)
     * 请求体：{ "projectId": "xxx", "url": "https://...", "sessionId": "xxx" }
     */
    @PostMapping("/analyze")
    public ResponseEntity<?> analyzePage(@RequestBody Map<String, String> request) {
        try {
            String projectId = request.get("projectId");
            String url = request.get("url");
            String sessionId = request.get("sessionId");

            if (projectId == null || projectId.trim().isEmpty()) {
                return ResponseEntity.badRequest()
                    .body(Map.of("error", "projectId 不能为空"));
            }

            if (url == null || url.trim().isEmpty()) {
                return ResponseEntity.badRequest()
                    .body(Map.of("error", "url 不能为空"));
            }

            boolean forceRefresh = Boolean.parseBoolean(request.getOrDefault("forceRefresh", "false"));
            PageSnapshot snapshot = pageAnalysisService.analyzePage(projectId, url, sessionId, forceRefresh);
            log.info("页面分析成功: projectId={}, url={}, snapshotId={}", projectId, url, snapshot.getId());

            Map<String, Object> response = new HashMap<>();
            response.put("snapshotId", snapshot.getId());
            response.put("url", snapshot.getUrl());
            response.put("title", snapshot.getTitle());
            response.put("description", snapshot.getDescription() != null ? snapshot.getDescription() : "");
            response.put("elementCount", snapshot.getTotalElements());
            response.put("formCount", snapshot.getFormCount());
            response.put("linkCount", snapshot.getLinkCount());
            response.put("elements", parseJsonField(snapshot.getInteractiveElements()));
            response.put("forms", parseJsonField(snapshot.getForms()));
            response.put("links", parseJsonField(snapshot.getNavigationLinks()));

            return ResponseEntity.ok(response);
        } catch (ValidationException e) {
            log.warn("页面分析验证失败: {}", e.getMessage());
            return ResponseEntity.badRequest()
                .body(Map.of("error", e.getMessage()));
        } catch (Exception e) {
            log.error("页面分析失败", e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(Map.of("error", e.getMessage()));
        }
    }

    /**
     * 获取项目的所有页面快照 (GET /api/pages?projectId=xxx)
     */
    @GetMapping
    public ResponseEntity<?> listPages(@RequestParam String projectId) {
        try {
            if (projectId == null || projectId.trim().isEmpty()) {
                return ResponseEntity.badRequest()
                    .body(Map.of("error", "projectId 不能为空"));
            }

            List<PageSnapshot> snapshots = pageAnalysisService.getSnapshotsByProjectId(projectId);
            log.info("获取页面快照列表: projectId={}, count={}", projectId, snapshots.size());

            List<Map<String, Object>> pages = snapshots.stream().map(s -> {
                Map<String, Object> page = new HashMap<>();
                page.put("snapshotId", s.getId());
                page.put("url", s.getUrl());
                page.put("title", s.getTitle());
                page.put("description", s.getDescription() != null ? s.getDescription() : "");
                page.put("version", s.getVersion());
                page.put("elementCount", s.getTotalElements());
                page.put("formCount", s.getFormCount());
                page.put("linkCount", s.getLinkCount());
                page.put("usedCount", s.getUsedInScripts());
                page.put("lastUsedAt", s.getLastUsedAt());
                page.put("createdAt", s.getCreatedAt());
                return page;
            }).toList();

            Map<String, Object> result = new HashMap<>();
            result.put("total", snapshots.size());
            result.put("pages", pages);

            return ResponseEntity.ok(result);
        } catch (Exception e) {
            log.error("获取页面列表失败", e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(Map.of("error", e.getMessage()));
        }
    }

    /**
     * 获取特定页面快照详情 (GET /api/pages/{snapshotId})
     */
    @GetMapping("/{snapshotId}")
    public ResponseEntity<?> getPageSnapshot(@PathVariable String snapshotId) {
        try {
            if (snapshotId == null || snapshotId.trim().isEmpty()) {
                return ResponseEntity.badRequest()
                    .body(Map.of("error", "snapshotId 不能为空"));
            }

            Optional<PageSnapshot> snapshotOpt = pageSnapshotMapper.findById(snapshotId);
            if (snapshotOpt.isEmpty()) {
                return ResponseEntity.notFound().build();
            }

            PageSnapshot snapshot = snapshotOpt.get();
            Map<String, Object> response = new HashMap<>();
            response.put("snapshotId", snapshot.getId());
            response.put("url", snapshot.getUrl());
            response.put("title", snapshot.getTitle());
            response.put("description", snapshot.getDescription() != null ? snapshot.getDescription() : "");
            response.put("pageStructure", parseJsonField(snapshot.getPageStructure()));
            response.put("elements", parseJsonField(snapshot.getInteractiveElements()));
            response.put("forms", parseJsonField(snapshot.getForms()));
            response.put("links", parseJsonField(snapshot.getNavigationLinks()));
            response.put("metaInfo", parseJsonField(snapshot.getMetaInfo()));
            response.put("version", snapshot.getVersion());
            response.put("analysisTime", snapshot.getAnalysisTimestamp());
            response.put("usedCount", snapshot.getUsedInScripts());

            return ResponseEntity.ok(response);
        } catch (Exception e) {
            log.error("获取页面详情失败", e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(Map.of("error", e.getMessage()));
        }
    }

    /**
     * 获取会话的页面上下文 (GET /api/pages/context/{sessionId})
     */
    @GetMapping("/context/{sessionId}")
    public ResponseEntity<?> getSessionPageContext(@PathVariable String sessionId) {
        try {
            if (sessionId == null || sessionId.trim().isEmpty()) {
                return ResponseEntity.badRequest()
                    .body(Map.of("error", "sessionId 不能为空"));
            }

            Map<String, Object> context = pageContextService.getSessionPageContext(sessionId);
            return ResponseEntity.ok(context);
        } catch (Exception e) {
            log.error("获取页面上下文失败", e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(Map.of("error", e.getMessage()));
        }
    }

    /**
     * 获取项目的页面上下文 (GET /api/pages/project/{projectId}/context)
     */
    @GetMapping("/project/{projectId}/context")
    public ResponseEntity<?> getProjectPageContext(@PathVariable String projectId) {
        try {
            if (projectId == null || projectId.trim().isEmpty()) {
                return ResponseEntity.badRequest()
                    .body(Map.of("error", "projectId 不能为空"));
            }

            Map<String, Object> context = pageContextService.getProjectPageContext(projectId);
            return ResponseEntity.ok(context);
        } catch (Exception e) {
            log.error("获取项目页面上下文失败", e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(Map.of("error", e.getMessage()));
        }
    }

    /**
     * 删除页面快照 (DELETE /api/pages/{snapshotId})
     */
    @DeleteMapping("/{snapshotId}")
    public ResponseEntity<?> deletePageSnapshot(@PathVariable String snapshotId) {
        try {
            if (snapshotId == null || snapshotId.trim().isEmpty()) {
                return ResponseEntity.badRequest()
                    .body(Map.of("error", "snapshotId 不能为空"));
            }

            Optional<PageSnapshot> snapshotOpt = pageSnapshotMapper.findById(snapshotId);
            if (snapshotOpt.isEmpty()) {
                return ResponseEntity.notFound().build();
            }

            pageSnapshotMapper.deleteById(snapshotId);
            log.info("页面快照已删除: snapshotId={}", snapshotId);

            return ResponseEntity.ok(Map.of("message", "页面快照已删除"));
        } catch (Exception e) {
            log.error("删除页面快照失败", e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(Map.of("error", e.getMessage()));
        }
    }

    /**
     * 获取页面的所有引用 (GET /api/pages/{snapshotId}/references)
     */
    @GetMapping("/{snapshotId}/references")
    public ResponseEntity<?> getPageReferences(@PathVariable String snapshotId) {
        try {
            if (snapshotId == null || snapshotId.trim().isEmpty()) {
                return ResponseEntity.badRequest()
                    .body(Map.of("error", "snapshotId 不能为空"));
            }

            var references = pageContextService.getPageReferences(snapshotId);
            return ResponseEntity.ok(Map.of(
                "snapshotId", snapshotId,
                "referenceCount", references.size(),
                "references", references.stream().map(r -> Map.of(
                    "id", r.getId(),
                    "refType", r.getRefType(),
                    "chatMessageId", r.getChatMessageId(),
                    "runId", r.getRunId(),
                    "testcaseId", r.getTestcaseId(),
                    "createdAt", r.getCreatedAt()
                )).toList()
            ));
        } catch (Exception e) {
            log.error("获取页面引用失败", e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(Map.of("error", e.getMessage()));
        }
    }

    /**
     * 解析 JSON 字符串字段（用于返回）
     */
    private Object parseJsonField(String jsonStr) {
        if (jsonStr == null || jsonStr.isEmpty()) {
            return new HashMap<>();
        }
        try {
            return new com.fasterxml.jackson.databind.ObjectMapper().readValue(jsonStr, Object.class);
        } catch (Exception e) {
            log.debug("解析 JSON 字段失败", e);
            return jsonStr;
        }
    }
}
