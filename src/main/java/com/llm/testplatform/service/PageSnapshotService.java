package com.llm.testplatform.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.llm.testplatform.exception.ExecutionException;
import com.llm.testplatform.mapper.PageSnapshotMapper;
import com.llm.testplatform.model.PageSnapshot;
import com.llm.testplatform.playwright.PlaywrightContextInfo;
import com.llm.testplatform.playwright.PlaywrightContextManager;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

/**
 * 页面快照采集和管理服务
 * 负责通过 Playwright 采集页面信息，并保存到数据库和文件系统
 */
@Service
@Slf4j
public class PageSnapshotService {

    private final PlaywrightContextManager playwrightManager;
    private final PageSnapshotMapper pageSnapshotMapper;
    private final ObjectMapper objectMapper;

    public PageSnapshotService(PlaywrightContextManager playwrightManager,
                               PageSnapshotMapper pageSnapshotMapper,
                               ObjectMapper objectMapper) {
        this.playwrightManager = playwrightManager;
        this.pageSnapshotMapper = pageSnapshotMapper;
        this.objectMapper = objectMapper;
    }

    /**
     * 采集当前页面的完整快照
     * 包括：URL、标题、DOM 结构、交互元素、表单、API 调用等
     *
     * @param runId 运行 ID
     * @param projectId 项目 ID
     * @param sessionId 会话 ID
     * @return PageSnapshot 快照对象
     */
    public PageSnapshot captureCurrentPage(String runId, String projectId, String sessionId)
            throws ExecutionException {
        log.info("[{}] 开始采集页面快照: project={}, session={}", runId, projectId, sessionId);

        try {
            PlaywrightContextInfo context = playwrightManager.getContext(runId);
            if (context == null) {
                throw new ExecutionException("上下文不存在: " + runId);
            }

            // 使用 PlaywrightContextInfo 进行采集
            PageSnapshot snapshot = context.capturePageSnapshot(projectId, sessionId);

            // 保存到数据库
            if (snapshot != null) {
                pageSnapshotMapper.insert(snapshot);
                log.info("[{}] ✅ 快照已保存到数据库: id={}", runId, snapshot.getId());
            }

            return snapshot;

        } catch (Exception e) {
            log.error("[{}] ❌ 采集页面快照失败", runId, e);
            throw new ExecutionException("采集页面快照失败: " + e.getMessage(), e);
        }
    }

    /**
     * 从外部 JSON 文件导入页面快照
     *
     * @param file      上传的 JSON 文件
     * @param projectId 关联的项目 ID
     * @return 导入后的 PageSnapshot 对象
     */
    public PageSnapshot importFromExternalJson(MultipartFile file, String projectId) throws IOException {
        log.info("开始导入外部快照: projectId={}, file={}", projectId, file.getOriginalFilename());

        // 1. 解析 JSON 文件
        String jsonContent = new String(file.getBytes(), StandardCharsets.UTF_8);
        JsonNode root = objectMapper.readTree(jsonContent);

        // 2. 提取并校验必要字段
        String url = getTextOrThrow(root, "url", "JSON 中缺少 url 字段");
        String title = getTextOrDefault(root, "title", "未命名页面");

        // 3. 处理快照 ID（优先使用外部 ID，冲突则生成新 UUID）
        String externalId = getTextOrDefault(root, "snapshotId", null);
        String snapshotId;
        if (externalId != null && pageSnapshotMapper.findById(externalId).isEmpty()) {
            snapshotId = externalId;
        } else {
            snapshotId = UUID.randomUUID().toString();
        }

        // 4. 提取嵌套数据并序列化为 JSON 字符串
        String interactiveElements = extractNestedArray(root, "elements", "elements");
        String forms = extractNestedArray(root, "forms", "forms");
        String navigationLinks = extractNestedArray(root, "links", "links");
        String metaInfo = nodeToString(root.get("metaInfo"));
        String pageStructure = nodeToString(root.get("pageStructure"));
        String description = getTextOrDefault(root, "description", null);

        // 5. 统计计数
        int totalElements = countNestedArraySize(root, "elements", "elements");
        int formCount = countNestedArraySize(root, "forms", "forms");
        int linkCount = countNestedArraySize(root, "links", "links");

        // 6. 计算 URL Hash 并处理版本
        String urlHash = calculateUrlHash(url);
        pageSnapshotMapper.markOthersAsOld(urlHash, snapshotId);

        // 7. 构建 PageSnapshot 对象
        PageSnapshot snapshot = PageSnapshot.builder()
                .id(snapshotId)
                .projectId(projectId)
                .sessionId(null)
                .url(url)
                .urlHash(urlHash)
                .title(title)
                .description(description)
                .pageStructure(pageStructure)
                .interactiveElements(interactiveElements)
                .forms(forms)
                .navigationLinks(navigationLinks)
                .metaInfo(metaInfo)
                .analysisStatus("completed")
                .analysisError(null)
                .version(root.has("version") ? root.get("version").asInt(1) : 1)
                .isLatest(true)
                .totalElements(totalElements)
                .formCount(formCount)
                .linkCount(linkCount)
                .usedInScripts(0)
                .lastUsedAt(null)
                .createdAt(LocalDateTime.now())
                .updatedAt(LocalDateTime.now())
                .build();

        // 8. 保存到数据库
        pageSnapshotMapper.insert(snapshot);
        log.info("外部快照导入成功: id={}, url={}, title={}, elements={}", snapshotId, url, title, totalElements);

        return snapshot;
    }

    /**
     * 从文件系统路径导入外部 JSON 快照（供 NodeSnapshotInvoker 使用）
     */
    public PageSnapshot importFromExternalJsonFile(Path filePath, String projectId) throws IOException {
        log.info("从文件导入外部快照: projectId={}, file={}", projectId, filePath);

        String jsonContent = Files.readString(filePath, StandardCharsets.UTF_8);
        JsonNode root = objectMapper.readTree(jsonContent);

        String url = getTextOrThrow(root, "url", "JSON 中缺少 url 字段");
        String title = getTextOrDefault(root, "title", "未命名页面");

        String externalId = getTextOrDefault(root, "snapshotId", null);
        String snapshotId;
        if (externalId != null && pageSnapshotMapper.findById(externalId).isEmpty()) {
            snapshotId = externalId;
        } else {
            snapshotId = UUID.randomUUID().toString();
        }

        String interactiveElements = extractNestedArray(root, "elements", "elements");
        String forms = extractNestedArray(root, "forms", "forms");
        String navigationLinks = extractNestedArray(root, "links", "links");
        String metaInfo = nodeToString(root.get("metaInfo"));
        String pageStructure = nodeToString(root.get("pageStructure"));
        String description = getTextOrDefault(root, "description", null);

        int totalElements = countNestedArraySize(root, "elements", "elements");
        int formCount = countNestedArraySize(root, "forms", "forms");
        int linkCount = countNestedArraySize(root, "links", "links");

        String urlHash = calculateUrlHash(url);
        pageSnapshotMapper.markOthersAsOld(urlHash, snapshotId);

        // 提取截图路径（如果有）
        String screenshotPath = null;
        JsonNode extendedNode = root.get("_extended");
        if (extendedNode != null && extendedNode.has("screenshotPath")) {
            String relPath = extendedNode.get("screenshotPath").asText();
            if (relPath != null && !relPath.isEmpty()) {
                screenshotPath = filePath.getParent().resolve(relPath).toString();
            }
        }

        PageSnapshot snapshot = PageSnapshot.builder()
                .id(snapshotId)
                .projectId(projectId)
                .sessionId(null)
                .url(url)
                .urlHash(urlHash)
                .title(title)
                .description(description)
                .pageStructure(pageStructure)
                .interactiveElements(interactiveElements)
                .forms(forms)
                .navigationLinks(navigationLinks)
                .metaInfo(metaInfo)
                .analysisStatus("completed")
                .analysisError(null)
                .version(root.has("version") ? root.get("version").asInt(1) : 1)
                .isLatest(true)
                .totalElements(totalElements)
                .formCount(formCount)
                .linkCount(linkCount)
                .usedInScripts(0)
                .lastUsedAt(null)
                .screenshotPath(screenshotPath)
                .createdAt(LocalDateTime.now())
                .updatedAt(LocalDateTime.now())
                .build();

        pageSnapshotMapper.insert(snapshot);
        log.info("文件快照导入成功: id={}, url={}, title={}, elements={}", snapshotId, url, title, totalElements);

        return snapshot;
    }

    private String getTextOrThrow(JsonNode root, String field, String errorMessage) {
        JsonNode node = root.get(field);
        if (node == null || node.isNull() || node.asText().isBlank()) {
            throw new IllegalArgumentException(errorMessage);
        }
        return node.asText();
    }

    private String getTextOrDefault(JsonNode root, String field, String defaultValue) {
        JsonNode node = root.get(field);
        if (node == null || node.isNull()) {
            return defaultValue;
        }
        return node.asText();
    }

    private String extractNestedArray(JsonNode root, String outerKey, String innerKey) {
        try {
            JsonNode outer = root.get(outerKey);
            if (outer == null || outer.isNull()) return null;
            JsonNode inner = outer.get(innerKey);
            if (inner == null || inner.isNull() || !inner.isArray()) return null;
            return objectMapper.writeValueAsString(inner);
        } catch (Exception e) {
            log.debug("提取嵌套数组失败: {}.{}", outerKey, innerKey, e);
            return null;
        }
    }

    private int countNestedArraySize(JsonNode root, String outerKey, String innerKey) {
        try {
            JsonNode outer = root.get(outerKey);
            if (outer == null) return 0;
            JsonNode inner = outer.get(innerKey);
            if (inner == null || !inner.isArray()) return 0;
            return inner.size();
        } catch (Exception e) {
            return 0;
        }
    }

    private String nodeToString(JsonNode node) {
        if (node == null || node.isNull()) return null;
        try {
            return objectMapper.writeValueAsString(node);
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * 查询所有最新快照
     */
    public List<PageSnapshot> getAllSnapshots() {
        return pageSnapshotMapper.findAll();
    }

    /**
     * 从数据库查询快照
     */
    public PageSnapshot getSnapshotById(String snapshotId) {
        return pageSnapshotMapper.findById(snapshotId).orElse(null);
    }

    /**
     * 按项目查询所有快照
     */
    public List<PageSnapshot> getSnapshotsByProject(String projectId) {
        return pageSnapshotMapper.findByProjectId(projectId);
    }

    /**
     * 按会话查询快照
     */
    public List<PageSnapshot> getSnapshotsBySession(String sessionId) {
        return pageSnapshotMapper.findBySessionId(sessionId);
    }

    /**
     * 查询某个 URL 的最新快照
     */
    public PageSnapshot getLatestSnapshotByUrl(String projectId, String url) {
        String urlHash = calculateUrlHash(url);
        return pageSnapshotMapper.findLatestByUrlHash(urlHash).orElse(null);
    }

    /**
     * 获取 URL 的所有版本快照（用于对比）
     */
    public List<PageSnapshot> getVersionsByUrl(String projectId, String url) {
        String urlHash = calculateUrlHash(url);
        return pageSnapshotMapper.findAllVersionsByUrlHash(urlHash);
    }

    /**
     * 删除快照
     */
    public void deleteSnapshot(String snapshotId) throws IOException {
        PageSnapshot snapshot = getSnapshotById(snapshotId);
        if (snapshot == null) {
            throw new IllegalArgumentException("快照不存在: " + snapshotId);
        }

        // 删除文件
        deleteSnapshotFiles(snapshotId);

        // 删除数据库记录
        pageSnapshotMapper.deleteById(snapshotId);
        log.info("✅ 快照已删除: {}", snapshotId);
    }

    /**
     * 清理过期快照（超过 TTL）
     * 注意：当前实现需要在 mapper 中添加 findExpiredSnapshots() 方法
     * 临时方案：通过扫描所有快照来实现清理
     */
    public int cleanupExpiredSnapshots(int ttlDays) {
        log.info("开始清理 {} 天前的过期快照", ttlDays);

        // 由于 mapper 中没有直接的 selectExpired() 方法，
        // 这里使用 SQL 直接删除的方式是更高效的
        // TODO: 在 mapper 中添加以下方法以优化性能：
        // @Delete("DELETE FROM page_snapshots WHERE created_at < DATE_SUB(NOW(), INTERVAL #{ttlDays} DAY)")
        // int deleteExpired(int ttlDays);

        // 临时方案：标记为非最新而不是物理删除
        log.warn("⚠️ 清理功能需要在 PageSnapshotMapper 中添加 deleteExpired(int ttlDays) 方法");
        return 0;
    }

    /**
     * 获取快照的快照数据（从文件系统）
     */
    public Map<String, Object> getSnapshotData(String snapshotId) throws IOException {
        Path snapshotFile = getSnapshotFilePath(snapshotId);

        if (!Files.exists(snapshotFile)) {
            log.warn("快照文件不存在: {}", snapshotFile);
            return new HashMap<>();
        }

        String content = Files.readString(snapshotFile);
        return objectMapper.readValue(content, Map.class);
    }

    /**
     * 导出快照为 JSON
     */
    public String exportSnapshotAsJson(String snapshotId) throws IOException {
        Map<String, Object> data = getSnapshotData(snapshotId);
        return objectMapper.writerWithDefaultPrettyPrinter().writeValueAsString(data);
    }

    /**
     * 获取快照摘要（用于 LLM 上下文）
     * 返回精简版本的快照数据，包含页面结构和交互元素
     */
    public Map<String, Object> getSnapshotSummary(String snapshotId) throws IOException {
        Map<String, Object> fullData = getSnapshotData(snapshotId);

        Map<String, Object> summary = new HashMap<>();
        summary.put("url", fullData.get("url"));
        summary.put("title", fullData.get("title"));
        summary.put("timestamp", fullData.get("timestamp"));

        // 添加 DOM 信息摘要
        if (fullData.containsKey("domInfo")) {
            summary.put("domInfo", fullData.get("domInfo"));
        }

        // 添加交互元素摘要（如果有）
        if (fullData.containsKey("interactiveElements")) {
            Object elements = fullData.get("interactiveElements");
            // 限制返回的元素数量
            if (elements instanceof List) {
                List<?> elementList = (List<?>) elements;
                summary.put("interactiveElements", elementList.stream()
                    .limit(10)  // 仅返回前 10 个
                    .collect(Collectors.toList()));
            }
        }

        return summary;
    }

    /**
     * 获取快照的网络调用摘要（用于生成 DSL）
     */
    public List<Map<String, Object>> getNetworkSummary(String snapshotId) throws IOException {
        Map<String, Object> fullData = getSnapshotData(snapshotId);

        if (!fullData.containsKey("networkRequests")) {
            return new ArrayList<>();
        }

        Object requests = fullData.get("networkRequests");
        if (!(requests instanceof List)) {
            return new ArrayList<>();
        }

        List<?> requestList = (List<?>) requests;
        List<Map<String, Object>> result = new ArrayList<>();
        for (Object obj : requestList) {
            if (obj instanceof Map) {
                @SuppressWarnings("unchecked")
                Map<String, Object> map = (Map<String, Object>) obj;
                result.add(map);
                if (result.size() >= 20) {  // 仅返回前 20 个请求
                    break;
                }
            }
        }
        return result;
    }

    /**
     * 获取快照的控制台日志摘要
     */
    public List<String> getConsoleLogs(String snapshotId) throws IOException {
        Map<String, Object> fullData = getSnapshotData(snapshotId);

        if (!fullData.containsKey("consoleLogs")) {
            return new ArrayList<>();
        }

        Object logs = fullData.get("consoleLogs");
        if (!(logs instanceof List)) {
            return new ArrayList<>();
        }

        List<?> logList = (List<?>) logs;
        List<String> result = new ArrayList<>();
        for (Object obj : logList) {
            if (obj instanceof String) {
                result.add((String) obj);
            }
        }
        return result;
    }

    /**
     * 比较两个快照的差异（用于回归测试）
     */
    public Map<String, Object> compareSnapshots(String snapshotId1, String snapshotId2) throws IOException {
        Map<String, Object> data1 = getSnapshotData(snapshotId1);
        Map<String, Object> data2 = getSnapshotData(snapshotId2);

        Map<String, Object> comparison = new HashMap<>();
        comparison.put("snapshot1", snapshotId1);
        comparison.put("snapshot2", snapshotId2);

        // 比较基本信息
        Map<String, Object> basicDiff = new HashMap<>();
        basicDiff.put("url_changed", !Objects.equals(data1.get("url"), data2.get("url")));
        basicDiff.put("title_changed", !Objects.equals(data1.get("title"), data2.get("title")));
        comparison.put("basicDiff", basicDiff);

        // 比较 DOM 元素数量
        if (data1.containsKey("domInfo") && data2.containsKey("domInfo")) {
            Map<String, Object> domDiff = new HashMap<>();
            @SuppressWarnings("unchecked")
            Map<String, Object> dom1 = (Map<String, Object>) data1.get("domInfo");
            @SuppressWarnings("unchecked")
            Map<String, Object> dom2 = (Map<String, Object>) data2.get("domInfo");

            if (dom1 != null && dom2 != null) {
                int elementCount1 = (Integer) dom1.getOrDefault("elementCount", 0);
                int elementCount2 = (Integer) dom2.getOrDefault("elementCount", 0);
                domDiff.put("elementCountDiff", elementCount2 - elementCount1);
                domDiff.put("percentChange", elementCount1 > 0 ?
                    ((elementCount2 - elementCount1) * 100.0 / elementCount1) : 0);
            }
            comparison.put("domDiff", domDiff);
        }

        return comparison;
    }

    /**
     * 计算 URL 的哈希值
     * 用于快照的 URL 版本管理
     */
    private String calculateUrlHash(String url) {
        try {
            java.security.MessageDigest digest = java.security.MessageDigest.getInstance("MD5");
            byte[] messageDigest = digest.digest(url.getBytes());
            StringBuilder hexString = new StringBuilder();
            for (byte b : messageDigest) {
                String hex = Integer.toHexString(0xff & b);
                if (hex.length() == 1) hexString.append('0');
                hexString.append(hex);
            }
            return hexString.toString();
        } catch (java.security.NoSuchAlgorithmException e) {
            log.error("MD5 算法不可用，使用 URL 本身作为 hash", e);
            return url;
        }
    }

    /**
     * 获取快照文件路径
     */
    private Path getSnapshotFilePath(String snapshotId) {
        return Paths.get("./test-results/snapshots").resolve(snapshotId + ".json");
    }

    /**
     * 删除快照文件
     */
    private void deleteSnapshotFiles(String snapshotId) throws IOException {
        Path snapshotFile = getSnapshotFilePath(snapshotId);
        if (Files.exists(snapshotFile)) {
            Files.delete(snapshotFile);
            log.info("快照文件已删除: {}", snapshotFile);
        }
    }

    /**
     * 获取项目的快照统计信息
     */
    public Map<String, Object> getProjectStatistics(String projectId) {
        List<PageSnapshot> snapshots = getSnapshotsByProject(projectId);

        Map<String, Object> stats = new HashMap<>();
        stats.put("totalSnapshots", snapshots.size());
        stats.put("uniqueUrls", snapshots.stream()
            .map(PageSnapshot::getUrl)
            .distinct()
            .count());

        // 按时间分组
        Map<String, Long> byDate = snapshots.stream()
            .collect(Collectors.groupingBy(
                s -> s.getCreatedAt().toLocalDate().toString(),
                Collectors.counting()
            ));
        stats.put("snapshotsByDate", byDate);

        return stats;
    }
}
