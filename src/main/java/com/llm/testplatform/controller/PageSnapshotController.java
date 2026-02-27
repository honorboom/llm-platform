package com.llm.testplatform.controller;

import com.llm.testplatform.model.PageSnapshot;
import com.llm.testplatform.service.PageSnapshotService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.List;
import java.util.Map;

/**
 * 页面快照管理 API 控制器
 *
 * 功能：
 * - 采集页面快照
 * - 查询快照信息
 * - 获取快照数据用于 LLM 上下文
 * - 比较多个快照（用于回归测试）
 * - 快照清理和管理
 */
@RestController
@RequestMapping("/api/snapshots")
@Slf4j
public class PageSnapshotController {

    private final PageSnapshotService pageSnapshotService;

    public PageSnapshotController(PageSnapshotService pageSnapshotService) {
        this.pageSnapshotService = pageSnapshotService;
    }

    /**
     * 采集当前页面的快照
     *
     * @param runId 运行 ID
     * @param projectId 项目 ID
     * @param sessionId 会话 ID
     * @return 快照信息
     */
    @PostMapping("/capture")
    public PageSnapshot captureSnapshot(
            @RequestParam String runId,
            @RequestParam String projectId,
            @RequestParam(required = false) String sessionId) {
        log.info("接收快照采集请求: runId={}, projectId={}, sessionId={}", runId, projectId, sessionId);
        return pageSnapshotService.captureCurrentPage(runId, projectId, sessionId);
    }

    /**
     * 查询所有快照列表
     */
    @GetMapping("/list")
    public List<PageSnapshot> getAllSnapshots() {
        return pageSnapshotService.getAllSnapshots();
    }

    /**
     * 查询快照信息
     *
     * @param snapshotId 快照 ID
     * @return 快照信息
     */
    @GetMapping("/{snapshotId}")
    public PageSnapshot getSnapshot(@PathVariable String snapshotId) {
        return pageSnapshotService.getSnapshotById(snapshotId);
    }

    /**
     * 获取快照摘要（用于 LLM 上下文）
     *
     * @param snapshotId 快照 ID
     * @return 快照摘要（精简版本）
     */
    @GetMapping("/{snapshotId}/summary")
    public Map<String, Object> getSnapshotSummary(@PathVariable String snapshotId) throws IOException {
        return pageSnapshotService.getSnapshotSummary(snapshotId);
    }

    /**
     * 获取快照的网络调用信息（用于生成 DSL）
     *
     * @param snapshotId 快照 ID
     * @return 网络请求列表
     */
    @GetMapping("/{snapshotId}/network-summary")
    public List<Map<String, Object>> getNetworkSummary(@PathVariable String snapshotId) throws IOException {
        return pageSnapshotService.getNetworkSummary(snapshotId);
    }

    /**
     * 获取快照的控制台日志
     *
     * @param snapshotId 快照 ID
     * @return 日志列表
     */
    @GetMapping("/{snapshotId}/console-logs")
    public List<String> getConsoleLogs(@PathVariable String snapshotId) throws IOException {
        return pageSnapshotService.getConsoleLogs(snapshotId);
    }

    /**
     * 按项目查询快照
     */
    @GetMapping("/project/{projectId}")
    public List<PageSnapshot> getByProjectId(@PathVariable String projectId) {
        return pageSnapshotService.getSnapshotsByProject(projectId);
    }

    /**
     * 按会话查询快照
     */
    @GetMapping("/session/{sessionId}")
    public List<PageSnapshot> getBySessionId(@PathVariable String sessionId) {
        return pageSnapshotService.getSnapshotsBySession(sessionId);
    }

    /**
     * 获取 URL 的最新快照
     */
    @GetMapping("/latest")
    public PageSnapshot getLatestByUrl(
            @RequestParam String projectId,
            @RequestParam String url) {
        return pageSnapshotService.getLatestSnapshotByUrl(projectId, url);
    }

    /**
     * 获取 URL 的所有版本快照（用于对比）
     */
    @GetMapping("/versions")
    public List<PageSnapshot> getVersionsByUrl(
            @RequestParam String projectId,
            @RequestParam String url) {
        return pageSnapshotService.getVersionsByUrl(projectId, url);
    }

    /**
     * 比较两个快照
     *
     * @param id1 第一个快照 ID
     * @param id2 第二个快照 ID
     * @return 比较结果
     */
    @GetMapping("/compare")
    public Map<String, Object> compareSnapshots(
            @RequestParam String id1,
            @RequestParam String id2) throws IOException {
        return pageSnapshotService.compareSnapshots(id1, id2);
    }

    /**
     * 获取项目的快照统计信息
     *
     * @param projectId 项目 ID
     * @return 统计信息
     */
    @GetMapping("/project/{projectId}/stats")
    public Map<String, Object> getProjectStatistics(@PathVariable String projectId) {
        return pageSnapshotService.getProjectStatistics(projectId);
    }

    /**
     * 导入外部页面快照 JSON 文件
     *
     * @param file      上传的 JSON 文件
     * @param projectId 关联的项目 ID
     * @return 导入后的快照对象
     */
    @PostMapping("/import")
    public PageSnapshot importSnapshot(
            @RequestParam("file") MultipartFile file,
            @RequestParam("projectId") String projectId) throws IOException {
        log.info("接收快照导入请求: projectId={}, fileName={}, size={}", projectId, file.getOriginalFilename(), file.getSize());

        if (file.isEmpty()) {
            throw new IllegalArgumentException("上传文件不能为空");
        }
        String filename = file.getOriginalFilename();
        if (filename == null || !filename.endsWith(".json")) {
            throw new IllegalArgumentException("仅支持 .json 格式文件");
        }
        if (file.getSize() > 10 * 1024 * 1024) {
            throw new IllegalArgumentException("文件大小不能超过 10MB");
        }

        return pageSnapshotService.importFromExternalJson(file, projectId);
    }

    /**
     * 删除快照
     *
     * @param snapshotId 快照 ID
     * @return 操作结果
     */
    @DeleteMapping("/{snapshotId}")
    public void deleteSnapshot(@PathVariable String snapshotId) throws IOException {
        pageSnapshotService.deleteSnapshot(snapshotId);
    }

    /**
     * 批量删除快照
     */
    @PostMapping("/batch-delete")
    public void deleteBatch(@RequestBody List<String> ids) throws IOException {
        for (String id : ids) {
            pageSnapshotService.deleteSnapshot(id);
        }
    }
}
