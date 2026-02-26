package com.llm.testplatform.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.llm.testplatform.model.PageSnapshot;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

/**
 * Node.js 快照采集器调用服务
 *
 * 通过 ProcessBuilder 调用独立的 Node.js TypeScript 脚本完成页面快照采集，
 * 然后通过 PageSnapshotService.importFromExternalJson() 将结果导入数据库。
 */
@Service
@Slf4j
public class NodeSnapshotInvoker {

    @Value("${snapshot-collector.script-path:tools/snapshot-collector/dist/index.js}")
    private String scriptPath;

    @Value("${snapshot-collector.node-path:node}")
    private String nodePath;

    @Value("${snapshot-collector.timeout-ms:120000}")
    private int timeoutMs;

    @Value("${snapshot-collector.output-base-dir:./test-results/node-snapshots}")
    private String outputBaseDir;

    private final ObjectMapper objectMapper;
    private final PageSnapshotService pageSnapshotService;

    public NodeSnapshotInvoker(ObjectMapper objectMapper, PageSnapshotService pageSnapshotService) {
        this.objectMapper = objectMapper;
        this.pageSnapshotService = pageSnapshotService;
    }

    /**
     * 调用 Node.js 快照采集器
     *
     * @param url       目标页面 URL
     * @param projectId 项目 ID
     * @param authMode  认证模式（none/storageState/persistent/cookie/manualLogin）
     * @param authConfig 认证配置（JSON 格式，可选）
     * @return 导入后的 PageSnapshot 对象
     */
    public PageSnapshot invokeCollector(String url, String projectId, String authMode, Map<String, Object> authConfig) throws Exception {
        // 1. 准备输出目录
        String runId = UUID.randomUUID().toString().substring(0, 8);
        Path outputDir = Path.of(outputBaseDir, runId);
        Files.createDirectories(outputDir);

        // 2. 生成临时配置文件
        Path configFile = outputDir.resolve("config.json");
        Map<String, Object> config = buildConfig(url, authMode, authConfig, outputDir.toString());
        objectMapper.writeValue(configFile.toFile(), config);

        log.info("启动 Node.js 快照采集器: url={}, authMode={}, outputDir={}", url, authMode, outputDir);

        // 3. 调用 Node.js 脚本
        ProcessBuilder pb = new ProcessBuilder(nodePath, scriptPath, configFile.toString());
        pb.redirectErrorStream(false);
        pb.environment().put("NODE_OPTIONS", "--max-old-space-size=4096");

        Process process = pb.start();

        // 读取 stdout（JSON 结果）
        String stdout;
        try (InputStream is = process.getInputStream()) {
            stdout = new String(is.readAllBytes(), StandardCharsets.UTF_8);
        }

        // 读取 stderr（日志信息）
        String stderr;
        try (InputStream es = process.getErrorStream()) {
            stderr = new String(es.readAllBytes(), StandardCharsets.UTF_8);
        }

        boolean finished = process.waitFor(timeoutMs, TimeUnit.MILLISECONDS);
        if (!finished) {
            process.destroyForcibly();
            throw new RuntimeException("Node.js 快照采集器超时 (" + timeoutMs + "ms)");
        }

        int exitCode = process.exitValue();
        if (stderr != null && !stderr.isBlank()) {
            log.debug("Node.js 快照采集器 stderr: {}", stderr);
        }

        // 4. 解析结果
        @SuppressWarnings("unchecked")
        Map<String, Object> result = objectMapper.readValue(stdout, Map.class);
        Boolean success = (Boolean) result.get("success");

        if (success == null || !success) {
            String error = (String) result.get("error");
            throw new RuntimeException("Node.js 快照采集失败: " + (error != null ? error : "未知错误") + " (exitCode=" + exitCode + ")");
        }

        String snapshotPath = (String) result.get("snapshotPath");
        if (snapshotPath == null) {
            throw new RuntimeException("Node.js 快照采集器未返回 snapshotPath");
        }

        log.info("Node.js 快照采集完成: snapshotPath={}", snapshotPath);

        // 5. 导入 snapshot.json 到数据库
        Path snapshotFile = Path.of(snapshotPath);
        PageSnapshot snapshot = pageSnapshotService.importFromExternalJsonFile(snapshotFile, projectId);

        log.info("快照已导入数据库: snapshotId={}, url={}", snapshot.getId(), snapshot.getUrl());

        // 6. 清理临时配置文件（保留输出文件供调试）
        try {
            Files.deleteIfExists(configFile);
        } catch (Exception e) {
            log.debug("清理临时配置文件失败: {}", e.getMessage());
        }

        return snapshot;
    }

    private Map<String, Object> buildConfig(String url, String authMode, Map<String, Object> authConfig, String outputDir) {
        Map<String, Object> config = new java.util.LinkedHashMap<>();
        config.put("url", url);
        config.put("outputDir", outputDir);
        config.put("headless", true);
        config.put("traceEnabled", false);
        config.put("scrollForVirtualList", false);
        config.put("timeout", 60000);
        config.put("viewport", Map.of("width", 1920, "height", 1080));
        config.put("readyStrategy", Map.of(
                "waitUntil", "networkidle",
                "extraWaitMs", 2000
        ));

        // 认证配置
        Map<String, Object> auth = new java.util.LinkedHashMap<>();
        auth.put("mode", authMode != null ? authMode : "none");
        if (authConfig != null) {
            auth.putAll(authConfig);
        }
        config.put("auth", auth);

        return config;
    }
}
