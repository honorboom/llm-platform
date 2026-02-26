package com.llm.testplatform.service;

import com.llm.testplatform.llm.LlmProvider;
import com.llm.testplatform.model.Recording;
import com.llm.testplatform.registry.ElementRegistry;
import com.llm.testplatform.registry.RegisteredElement;
import com.llm.testplatform.util.ScreenshotEncoder;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * 录制上下文构建器
 *
 * 从 HardenService 提取的公共方法，用于构建录制相关的 LLM 上下文信息。
 * 供 HardenService 和 XMindGenerationService 复用。
 */
@Component
@Slf4j
public class RecordingContextBuilder {

    private final RecordingAssetManager assetManager;
    private final ElementRegistry elementRegistry;

    public RecordingContextBuilder(RecordingAssetManager assetManager,
                                   ElementRegistry elementRegistry) {
        this.assetManager = assetManager;
        this.elementRegistry = elementRegistry;
    }

    /**
     * 构建用户操作步骤上下文
     */
    @SuppressWarnings("unchecked")
    public String buildUserStepsContext(Map<String, Object> manifest) {
        Object stepsObj = manifest.get("user_steps");
        if (!(stepsObj instanceof List<?> steps) || steps.isEmpty()) {
            return "（无用户操作记录）";
        }

        StringBuilder sb = new StringBuilder();
        sb.append("共 ").append(steps.size()).append(" 个操作步骤:\n");
        for (Object stepObj : steps) {
            if (stepObj instanceof Map<?, ?> step) {
                sb.append("  ").append(step.get("index")).append(". ")
                        .append(step.get("action"));
                if (step.get("url") != null) sb.append(" url=").append(step.get("url"));
                if (step.get("label") != null) sb.append(" label=\"").append(step.get("label")).append("\"");
                if (step.get("value_masked") != null) sb.append(" value=").append(step.get("value_masked"));
                if (step.get("element_id") != null) sb.append(" -> ").append(step.get("element_id"));
                sb.append(" (").append(step.get("timestamp_ms")).append("ms)\n");
            }
        }

        return sb.toString();
    }

    /**
     * 构建网络请求摘要上下文
     */
    @SuppressWarnings("unchecked")
    public String buildNetworkContext(Map<String, Object> manifest) {
        Object netObj = manifest.get("network_summary");
        if (!(netObj instanceof Map<?, ?> net)) {
            return "（无网络请求数据）";
        }

        StringBuilder sb = new StringBuilder();
        sb.append("总请求数: ").append(net.get("total_requests")).append("\n");
        sb.append("API 调用: ").append(net.get("api_calls") instanceof List<?> list ? list.size() : 0).append(" 个\n");
        sb.append("静态资源: ").append(net.get("static_resources")).append("\n");
        sb.append("失败请求: ").append(net.get("failed_requests")).append("\n");

        if (net.get("api_calls") instanceof List<?> apiCalls && !apiCalls.isEmpty()) {
            sb.append("\nAPI 调用详情:\n");
            for (Object call : apiCalls) {
                if (call instanceof Map<?, ?> c) {
                    sb.append("  ").append(c.get("method")).append(" ")
                            .append(c.get("url_pattern")).append(" -> ")
                            .append(c.get("status")).append(" (")
                            .append(c.get("response_time_ms")).append("ms)\n");
                }
            }
        }

        return sb.toString();
    }

    /**
     * 构建页面元素上下文（基于 ElementRegistry）
     */
    public String buildElementsContext(Recording recording) {
        if (recording.getSnapshotIds() == null || recording.getSnapshotIds().isEmpty()) {
            return "（无可用的页面元素信息）";
        }

        String firstSnapshotId = extractFirstSnapshotId(recording.getSnapshotIds());
        if (firstSnapshotId == null) {
            return "（无可用的页面元素信息）";
        }

        List<RegisteredElement> elements = elementRegistry.findBySnapshotId(firstSnapshotId);
        if (elements.isEmpty()) {
            return "（快照 " + firstSnapshotId + " 中无已注册元素）";
        }

        StringBuilder sb = new StringBuilder();
        sb.append("snapshot_ref: ").append(firstSnapshotId).append("\n");
        sb.append("元素列表（共 ").append(elements.size()).append(" 个）:\n");
        for (RegisteredElement elem : elements) {
            sb.append("- element_id=").append(elem.getElementId());
            sb.append(", tag=").append(elem.getTag());
            if (elem.getRole() != null) sb.append(", role=").append(elem.getRole());
            if (elem.getLabel() != null) sb.append(", label=\"").append(elem.getLabel()).append("\"");
            if (elem.getInputType() != null) sb.append(", type=").append(elem.getInputType());
            sb.append(", visible=").append(elem.getVisible());
            sb.append("\n");
        }

        return sb.toString();
    }

    /**
     * 收集录制截图（用于多模态 LLM 调用）
     * 策略：收集首帧、末帧、以及中间关键操作步骤的截图（最多 maxCount 张）。
     */
    @SuppressWarnings("unchecked")
    public List<LlmProvider.ContentBlock> collectRecordingScreenshots(
            String recordingId, Map<String, Object> manifest, int maxCount) {

        List<LlmProvider.ContentBlock> imageBlocks = new ArrayList<>();

        // 1. 从 manifest 的 screenshots 字段获取截图路径
        Object screenshotsObj = manifest.get("screenshots");
        if (screenshotsObj instanceof List<?> screenshots && !screenshots.isEmpty()) {
            List<String> paths = new ArrayList<>();
            for (Object s : screenshots) {
                if (s instanceof Map<?, ?> m) {
                    String path = (String) m.get("path");
                    if (path != null) paths.add(path);
                } else if (s instanceof String str) {
                    paths.add(str);
                }
            }

            List<String> sampledPaths = sampleList(paths, maxCount);
            for (String path : sampledPaths) {
                Path fullPath = resolveScreenshotPath(recordingId, path);
                if (fullPath != null) {
                    String base64 = ScreenshotEncoder.encodeScreenshot(fullPath);
                    if (base64 != null) {
                        String mediaType = ScreenshotEncoder.getMediaType(path);
                        imageBlocks.add(LlmProvider.ContentBlock.image(base64, mediaType));
                    }
                }
            }
        }

        // 2. 如果 manifest 无截图，尝试从 trace.zip 中提取
        if (imageBlocks.isEmpty()) {
            imageBlocks.addAll(extractScreenshotsFromTrace(recordingId, maxCount));
        }

        log.info("已收集 {} 张录制截图: recordingId={}", imageBlocks.size(), recordingId);
        return imageBlocks;
    }

    /**
     * 从 JSON 字符串中提取第一个快照 ID
     */
    public String extractFirstSnapshotId(String snapshotIdsJson) {
        try {
            com.fasterxml.jackson.databind.ObjectMapper mapper = new com.fasterxml.jackson.databind.ObjectMapper();
            List<?> ids = mapper.readValue(snapshotIdsJson, List.class);
            if (!ids.isEmpty()) {
                return ids.get(0).toString();
            }
        } catch (Exception e) {
            log.debug("解析 snapshotIds JSON 失败: {}", snapshotIdsJson, e);
        }
        return null;
    }

    // ════════════════ 内部工具方法 ════════════════

    private Path resolveScreenshotPath(String recordingId, String path) {
        Path candidate = Path.of(path);
        if (Files.exists(candidate)) return candidate;

        String fileName = candidate.getFileName().toString();
        Path recordingDir = assetManager.getRecordingDir(recordingId);

        candidate = recordingDir.resolve("screenshots").resolve(fileName);
        if (Files.exists(candidate)) return candidate;

        candidate = recordingDir.resolve(path);
        if (Files.exists(candidate)) return candidate;

        log.debug("截图文件未找到: path={}, recordingId={}", path, recordingId);
        return null;
    }

    private List<LlmProvider.ContentBlock> extractScreenshotsFromTrace(
            String recordingId, int maxCount) {
        List<LlmProvider.ContentBlock> blocks = new ArrayList<>();
        Path tracePath = assetManager.getRecordingDir(recordingId).resolve("trace.zip");

        if (!Files.exists(tracePath)) return blocks;

        try (ZipFile zip = new ZipFile(tracePath.toFile())) {
            List<ZipEntry> imageEntries = new ArrayList<>();
            var entries = zip.entries();
            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                String name = entry.getName().toLowerCase();
                if (name.endsWith(".png") || name.endsWith(".jpeg") || name.endsWith(".jpg")) {
                    imageEntries.add(entry);
                }
            }

            List<ZipEntry> sampled = sampleList(imageEntries, maxCount);
            for (ZipEntry entry : sampled) {
                try (InputStream is = zip.getInputStream(entry)) {
                    byte[] bytes = is.readAllBytes();
                    String base64 = ScreenshotEncoder.encodeFromBytes(bytes);
                    if (base64 != null) {
                        String mediaType = ScreenshotEncoder.getMediaType(entry.getName());
                        blocks.add(LlmProvider.ContentBlock.image(base64, mediaType));
                    }
                }
            }
        } catch (Exception e) {
            log.warn("从 trace.zip 提取截图失败: recordingId={}, error={}", recordingId, e.getMessage());
        }

        return blocks;
    }

    /**
     * 均匀采样：首帧 + 末帧 + 中间均匀分布
     */
    private <T> List<T> sampleList(List<T> list, int maxCount) {
        if (list.size() <= maxCount) return new ArrayList<>(list);

        List<T> sampled = new ArrayList<>();
        sampled.add(list.get(0)); // 首帧
        sampled.add(list.get(list.size() - 1)); // 末帧

        int remaining = maxCount - 2;
        double step = (double) (list.size() - 2) / (remaining + 1);
        for (int i = 0; i < remaining; i++) {
            int idx = (int) (step * (i + 1)) + 1;
            if (idx > 0 && idx < list.size() - 1 && !sampled.contains(list.get(idx))) {
                sampled.add(list.get(idx));
            }
        }

        return sampled;
    }
}
