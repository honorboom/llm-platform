package com.llm.testplatform.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.*;
import java.util.*;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * 录制资产管理器
 *
 * 负责录制产物的归档、读取和 TTL 清理。
 */
@Service
@Slf4j
public class RecordingAssetManager {

    @Value("${recording.asset-base-dir:./test-results/recordings}")
    private String assetBaseDir;

    private final ObjectMapper objectMapper;

    public RecordingAssetManager(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    /**
     * 获取录制资产目录
     */
    public Path getRecordingDir(String recordingId) {
        return Path.of(assetBaseDir, recordingId);
    }

    /**
     * 确保录制目录存在
     */
    public Path ensureRecordingDir(String recordingId) throws IOException {
        Path dir = getRecordingDir(recordingId);
        Files.createDirectories(dir);
        Files.createDirectories(dir.resolve("screenshots"));
        return dir;
    }

    /**
     * 归档 trace.zip
     */
    public String archiveTrace(String recordingId, Path sourceTrace) throws IOException {
        Path targetDir = ensureRecordingDir(recordingId);
        Path target = targetDir.resolve("trace.zip");
        Files.copy(sourceTrace, target, StandardCopyOption.REPLACE_EXISTING);
        log.info("Trace 已归档: {} -> {}", sourceTrace, target);
        return target.toString();
    }

    /**
     * 归档 HAR 文件
     */
    public String archiveHar(String recordingId, Path sourceHar) throws IOException {
        Path targetDir = ensureRecordingDir(recordingId);
        Path target = targetDir.resolve("network.har");
        Files.copy(sourceHar, target, StandardCopyOption.REPLACE_EXISTING);
        log.info("HAR 已归档: {} -> {}", sourceHar, target);
        return target.toString();
    }

    /**
     * 归档截图
     */
    public String archiveScreenshot(String recordingId, Path sourceScreenshot, String name) throws IOException {
        Path targetDir = ensureRecordingDir(recordingId).resolve("screenshots");
        Path target = targetDir.resolve(name);
        Files.copy(sourceScreenshot, target, StandardCopyOption.REPLACE_EXISTING);
        return target.toString();
    }

    /**
     * 保存 recording_manifest.json
     */
    public String saveManifest(String recordingId, Map<String, Object> manifest) throws IOException {
        Path targetDir = ensureRecordingDir(recordingId);
        Path target = targetDir.resolve("recording_manifest.json");
        objectMapper.writerWithDefaultPrettyPrinter().writeValue(target.toFile(), manifest);
        log.info("Recording manifest 已保存: {}", target);
        return target.toString();
    }

    /**
     * 读取 recording_manifest.json
     */
    @SuppressWarnings("unchecked")
    public Map<String, Object> loadManifest(String recordingId) throws IOException {
        Path manifestPath = getRecordingDir(recordingId).resolve("recording_manifest.json");
        if (!Files.exists(manifestPath)) {
            throw new IOException("Recording manifest 不存在: " + manifestPath);
        }
        return objectMapper.readValue(manifestPath.toFile(), Map.class);
    }

    /**
     * 保存 Plan IR JSON
     */
    public String savePlanIr(String recordingId, String planIrJson) throws IOException {
        Path targetDir = ensureRecordingDir(recordingId);
        Path target = targetDir.resolve("plan_ir.json");
        Files.writeString(target, planIrJson);
        log.info("Plan IR 已保存: {}", target);
        return target.toString();
    }

    /**
     * 读取 Plan IR JSON
     */
    public String loadPlanIr(String recordingId) throws IOException {
        Path planIrPath = getRecordingDir(recordingId).resolve("plan_ir.json");
        if (!Files.exists(planIrPath)) {
            throw new IOException("Plan IR 不存在: " + planIrPath);
        }
        return Files.readString(planIrPath);
    }

    /**
     * 从 trace.zip 中解压截图到 screenshots/ 目录
     *
     * @param recordingId 录制 ID
     * @param screenshotNames trace 分析得到的截图文件名列表
     * @return 解压后的磁盘路径列表
     */
    public List<String> extractScreenshotsFromTrace(String recordingId, List<String> screenshotNames) {
        List<String> extractedPaths = new ArrayList<>();
        if (screenshotNames == null || screenshotNames.isEmpty()) {
            return extractedPaths;
        }

        Path tracePath = getRecordingDir(recordingId).resolve("trace.zip");
        if (!Files.exists(tracePath)) {
            log.warn("trace.zip 不存在，无法解压截图: {}", tracePath);
            return extractedPaths;
        }

        try {
            Path screenshotDir = ensureRecordingDir(recordingId).resolve("screenshots");
            Set<String> targetNames = new HashSet<>(screenshotNames);

            try (ZipFile zip = new ZipFile(tracePath.toFile())) {
                var entries = zip.entries();
                while (entries.hasMoreElements()) {
                    ZipEntry entry = entries.nextElement();
                    String entryName = entry.getName();

                    // 匹配目标截图文件名（trace.zip 中可能有目录前缀）
                    String fileName = Path.of(entryName).getFileName().toString();
                    if (targetNames.contains(entryName) || targetNames.contains(fileName)) {
                        Path targetFile = screenshotDir.resolve(fileName);
                        try (InputStream is = zip.getInputStream(entry)) {
                            Files.copy(is, targetFile, StandardCopyOption.REPLACE_EXISTING);
                            extractedPaths.add(targetFile.toString());
                        }
                    }
                }
            }

            log.info("从 trace.zip 解压截图: recordingId={}, 目标={}, 成功={}",
                    recordingId, screenshotNames.size(), extractedPaths.size());
        } catch (Exception e) {
            log.error("解压截图失败: recordingId={}", recordingId, e);
        }

        return extractedPaths;
    }

    /**
     * 删除录制原始资产（保留 manifest 和 plan_ir）
     */
    public void deleteRawAssets(String recordingId) {
        Path dir = getRecordingDir(recordingId);
        try {
            Path trace = dir.resolve("trace.zip");
            Path har = dir.resolve("network.har");
            Path screenshots = dir.resolve("screenshots");

            if (Files.exists(trace)) Files.delete(trace);
            if (Files.exists(har)) Files.delete(har);
            if (Files.exists(screenshots)) {
                try (var stream = Files.walk(screenshots)) {
                    stream.sorted(Comparator.reverseOrder())
                          .map(Path::toFile)
                          .forEach(java.io.File::delete);
                }
            }
            log.info("已清理录制原始资产: recordingId={}", recordingId);
        } catch (IOException e) {
            log.error("清理录制资产失败: recordingId={}", recordingId, e);
        }
    }

    /**
     * 删除录制的所有资产
     */
    public void deleteAllAssets(String recordingId) {
        Path dir = getRecordingDir(recordingId);
        if (!Files.exists(dir)) return;

        try (var stream = Files.walk(dir)) {
            stream.sorted(Comparator.reverseOrder())
                  .map(Path::toFile)
                  .forEach(java.io.File::delete);
            log.info("已删除录制全部资产: recordingId={}", recordingId);
        } catch (IOException e) {
            log.error("删除录制资产失败: recordingId={}", recordingId, e);
        }
    }
}
