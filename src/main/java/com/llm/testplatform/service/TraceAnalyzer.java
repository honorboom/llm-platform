package com.llm.testplatform.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Playwright Trace 解析器
 *
 * 从 trace.zip 中提取：
 * 1. 用户动作序列（click, fill, navigate 等）
 * 2. 网络请求摘要（API 调用）
 * 3. 截图帧引用
 */
@Service
@Slf4j
public class TraceAnalyzer {

    private final ObjectMapper objectMapper;

    public TraceAnalyzer(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    /**
     * 用户步骤数据结构
     */
    public record UserStep(
        int index,
        String action,       // navigate, fill, click, select, hover, press, wait_navigation
        String elementId,    // 关联的 element_id（需后续通过 snapshot 映射）
        String snapshotId,   // 关联的 snapshot_id
        String url,          // navigate/wait_navigation 的 URL
        String valueMasked,  // fill 的值（已脱敏）
        String label,        // 元素的人类可读标签
        long timestampMs,    // 相对时间戳
        String screenshotRef // 截图引用
    ) {}

    /**
     * 网络请求摘要
     */
    public record NetworkSummary(
        int totalRequests,
        List<ApiCall> apiCalls,
        int staticResources,
        int failedRequests
    ) {}

    public record ApiCall(
        String method,
        String urlPattern,
        int status,
        long responseTimeMs,
        long timestampMs
    ) {}

    /**
     * Trace 分析结果
     */
    public record TraceAnalysisResult(
        List<UserStep> userSteps,
        NetworkSummary networkSummary,
        List<String> screenshotPaths,
        long durationMs
    ) {}

    /**
     * 分析 trace.zip 文件
     */
    public TraceAnalysisResult analyzeTrace(String traceZipPath) {
        log.info("开始分析 trace: {}", traceZipPath);

        Path tracePath = Path.of(traceZipPath);
        if (!Files.exists(tracePath)) {
            log.warn("trace 文件不存在: {}", traceZipPath);
            return new TraceAnalysisResult(List.of(), new NetworkSummary(0, List.of(), 0, 0), List.of(), 0);
        }

        List<UserStep> userSteps = new ArrayList<>();
        List<ApiCall> apiCalls = new ArrayList<>();
        List<String> screenshots = new ArrayList<>();
        int totalRequests = 0;
        int staticResources = 0;
        int failedRequests = 0;
        long startTime = 0;
        long endTime = 0;

        try (ZipFile zip = new ZipFile(tracePath.toFile())) {
            // 遍历 trace.zip 中的条目
            var entries = zip.entries();
            List<Map<String, Object>> traceEvents = new ArrayList<>();

            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                String name = entry.getName();

                // 解析 trace 事件文件（通常是 .trace 或 .json）
                if (name.endsWith(".trace") || (name.contains("trace") && name.endsWith(".json"))) {
                    try (InputStream is = zip.getInputStream(entry)) {
                        String content = new String(is.readAllBytes());
                        // trace 文件可能是多行 JSON（NDJSON），每行一个事件
                        for (String line : content.split("\n")) {
                            line = line.trim();
                            if (line.isEmpty() || !line.startsWith("{")) continue;
                            try {
                                @SuppressWarnings("unchecked")
                                Map<String, Object> event = objectMapper.readValue(line, Map.class);
                                traceEvents.add(event);
                            } catch (Exception e) {
                                // 跳过无法解析的行
                            }
                        }
                    }
                }

                // 收集截图
                if (name.endsWith(".png") || name.endsWith(".jpeg") || name.endsWith(".jpg")) {
                    screenshots.add(name);
                }
            }

            // 从 trace 事件中提取用户动作
            int stepIndex = 0;
            for (Map<String, Object> event : traceEvents) {
                String type = (String) event.get("type");
                if (type == null) continue;

                long timestamp = 0;
                if (event.get("timestamp") instanceof Number n) {
                    timestamp = n.longValue();
                }
                if (startTime == 0 || timestamp < startTime) startTime = timestamp;
                if (timestamp > endTime) endTime = timestamp;

                // 提取用户动作事件
                if ("action".equals(type) || "event".equals(type)) {
                    String apiName = getStringField(event, "apiName");
                    if (apiName == null) apiName = getStringField(event, "method");
                    if (apiName == null) continue;

                    UserStep step = parseActionEvent(++stepIndex, apiName, event, timestamp - startTime);
                    if (step != null) {
                        userSteps.add(step);
                    }
                }

                // 提取网络请求
                if ("resource".equals(type) || "route".equals(type)) {
                    totalRequests++;
                    String url = getStringField(event, "url");
                    if (url != null) {
                        if (isApiCall(url)) {
                            String method = getStringField(event, "method");
                            int status = getIntField(event, "status", 0);
                            long responseTime = getIntField(event, "responseTime", 0);
                            apiCalls.add(new ApiCall(
                                method != null ? method : "GET",
                                extractUrlPattern(url),
                                status,
                                responseTime,
                                timestamp - startTime
                            ));
                            if (status >= 400) failedRequests++;
                        } else {
                            staticResources++;
                        }
                    }
                }
            }
        } catch (Exception e) {
            log.error("解析 trace 失败: {}", traceZipPath, e);
        }

        long durationMs = endTime > startTime ? endTime - startTime : 0;
        NetworkSummary networkSummary = new NetworkSummary(totalRequests, apiCalls, staticResources, failedRequests);

        log.info("Trace 分析完成: steps={}, apiCalls={}, screenshots={}, duration={}ms",
                userSteps.size(), apiCalls.size(), screenshots.size(), durationMs);

        return new TraceAnalysisResult(userSteps, networkSummary, screenshots, durationMs);
    }

    private UserStep parseActionEvent(int index, String apiName, Map<String, Object> event, long relativeTimestamp) {
        String action = mapApiNameToAction(apiName);
        if (action == null) return null;

        String url = getStringField(event, "url");
        String value = getStringField(event, "value");
        String selector = getStringField(event, "selector");

        // 脱敏处理
        String valueMasked = null;
        if (value != null) {
            valueMasked = value.length() > 3 ? "***" : value;
        }

        return new UserStep(
            index, action, null, null, url, valueMasked,
            selector, relativeTimestamp, null
        );
    }

    private String mapApiNameToAction(String apiName) {
        if (apiName == null) return null;
        String lower = apiName.toLowerCase();
        if (lower.contains("goto") || lower.contains("navigate")) return "navigate";
        if (lower.contains("fill") || lower.contains("type")) return "fill";
        if (lower.contains("click")) return "click";
        if (lower.contains("selectoption") || lower.contains("select")) return "select";
        if (lower.contains("hover")) return "hover";
        if (lower.contains("press")) return "press";
        if (lower.contains("waitfor")) return "wait_navigation";
        return null;
    }

    private boolean isApiCall(String url) {
        if (url == null) return false;
        String lower = url.toLowerCase();
        // 排除静态资源
        if (lower.endsWith(".js") || lower.endsWith(".css") || lower.endsWith(".png") ||
            lower.endsWith(".jpg") || lower.endsWith(".gif") || lower.endsWith(".svg") ||
            lower.endsWith(".woff") || lower.endsWith(".woff2") || lower.endsWith(".ttf") ||
            lower.endsWith(".ico")) {
            return false;
        }
        // API 调用通常包含 /api/ 或有 JSON content-type
        return lower.contains("/api/") || lower.contains("/graphql") ||
               lower.contains("/rest/") || lower.contains("/v1/") || lower.contains("/v2/");
    }

    private String extractUrlPattern(String url) {
        try {
            java.net.URI uri = java.net.URI.create(url);
            String path = uri.getPath();
            // 将 UUID 和数字 ID 替换为通配符
            return path.replaceAll("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}", "{id}")
                       .replaceAll("/\\d+", "/{id}");
        } catch (Exception e) {
            return url;
        }
    }

    private String getStringField(Map<String, Object> map, String key) {
        Object val = map.get(key);
        if (val instanceof String s) return s;
        // 尝试在 params 子对象中查找
        Object params = map.get("params");
        if (params instanceof Map<?,?> pm) {
            Object pval = pm.get(key);
            if (pval instanceof String s) return s;
        }
        return null;
    }

    private int getIntField(Map<String, Object> map, String key, int defaultVal) {
        Object val = map.get(key);
        if (val instanceof Number n) return n.intValue();
        return defaultVal;
    }
}
