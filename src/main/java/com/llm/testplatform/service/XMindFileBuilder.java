package com.llm.testplatform.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * XMind 文件生成器
 *
 * 将 LLM 输出的结构化用例树 JSON 转换为 .xmind 文件。
 * XMind Zen 格式 = ZIP 文件，内含 content.json + metadata.json
 */
@Component
@Slf4j
public class XMindFileBuilder {

    private final ObjectMapper objectMapper;

    @Value("${xmind.output-dir:./data/xmind}")
    private String outputDir;

    public XMindFileBuilder(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    /**
     * 将 LLM 输出的用例树 JSON 转换为 .xmind 文件
     *
     * @param treeJson LLM 生成的结构化 JSON
     * @param taskId   任务 ID（用于文件命名）
     * @return 生成的 .xmind 文件路径
     */
    @SuppressWarnings("unchecked")
    public Path build(String treeJson, String taskId) throws Exception {
        // 1. 解析 LLM 输出
        Map<String, Object> tree = objectMapper.readValue(treeJson, Map.class);

        // 2. 转换为 XMind content.json 格式
        List<Map<String, Object>> xmindContent = convertToXMindFormat(tree);

        // 3. 创建输出目录
        Path outputPath = Path.of(outputDir, taskId + ".xmind");
        Files.createDirectories(outputPath.getParent());

        // 4. 写入 ZIP（.xmind 就是 ZIP）
        try (ZipOutputStream zos = new ZipOutputStream(
                new FileOutputStream(outputPath.toFile()))) {

            // content.json - 核心思维导图数据
            ZipEntry contentEntry = new ZipEntry("content.json");
            zos.putNextEntry(contentEntry);
            String contentJson = objectMapper.writerWithDefaultPrettyPrinter()
                    .writeValueAsString(xmindContent);
            zos.write(contentJson.getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();

            // metadata.json - XMind 元信息
            ZipEntry metaEntry = new ZipEntry("metadata.json");
            zos.putNextEntry(metaEntry);
            Map<String, Object> metadata = new LinkedHashMap<>();
            metadata.put("creator", Map.of(
                    "name", "LLM Test Platform",
                    "version", "1.0.0"
            ));
            zos.write(objectMapper.writerWithDefaultPrettyPrinter()
                    .writeValueAsString(metadata).getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();

            // manifest.json - 文件清单
            ZipEntry manifestEntry = new ZipEntry("manifest.json");
            zos.putNextEntry(manifestEntry);
            Map<String, Object> manifest = new LinkedHashMap<>();
            manifest.put("file-entries", Map.of(
                    "content.json", Map.of(),
                    "metadata.json", Map.of()
            ));
            zos.write(objectMapper.writerWithDefaultPrettyPrinter()
                    .writeValueAsString(manifest).getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();
        }

        log.info("XMind 文件已生成: path={}, size={} bytes", outputPath, Files.size(outputPath));
        return outputPath;
    }

    /**
     * 将 LLM 的用例树格式转换为 XMind content.json 格式
     *
     * XMind Zen content.json 结构:
     * [
     *   {
     *     "id": "sheet-uuid",
     *     "class": "sheet",
     *     "title": "Sheet名称",
     *     "rootTopic": {
     *       "id": "topic-uuid",
     *       "class": "topic",
     *       "title": "根节点标题",
     *       "children": {
     *         "attached": [ ... 子 topic ... ]
     *       }
     *     }
     *   }
     * ]
     */
    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> convertToXMindFormat(Map<String, Object> tree) {
        List<Map<String, Object>> sheets = new ArrayList<>();

        Object sheetsObj = tree.get("sheets");
        if (!(sheetsObj instanceof List<?> treeSheets)) {
            // 如果没有 sheets 字段，尝试把整个 tree 当作单个 sheet
            Map<String, Object> singleSheet = new LinkedHashMap<>();
            singleSheet.put("id", UUID.randomUUID().toString());
            singleSheet.put("class", "sheet");
            singleSheet.put("title", getStringOrDefault(tree, "project_name", "测试用例"));

            Object rootTopic = tree.get("root_topic");
            if (rootTopic instanceof Map<?, ?> rt) {
                singleSheet.put("rootTopic", convertTopic((Map<String, Object>) rt));
            }
            sheets.add(singleSheet);
            return sheets;
        }

        for (Object sheetObj : treeSheets) {
            if (!(sheetObj instanceof Map<?, ?> treeSheet)) continue;

            Map<String, Object> sheet = new LinkedHashMap<>();
            sheet.put("id", UUID.randomUUID().toString());
            sheet.put("class", "sheet");
            sheet.put("title", getStringOrDefault((Map<String, Object>) treeSheet, "sheet_name", "测试用例"));

            Object rootTopicObj = ((Map<String, Object>) treeSheet).get("root_topic");
            if (rootTopicObj instanceof Map<?, ?> rt) {
                sheet.put("rootTopic", convertTopic((Map<String, Object>) rt));
            }

            sheets.add(sheet);
        }

        return sheets;
    }

    /**
     * 递归转换 topic 节点
     */
    @SuppressWarnings("unchecked")
    private Map<String, Object> convertTopic(Map<String, Object> source) {
        Map<String, Object> topic = new LinkedHashMap<>();
        topic.put("id", UUID.randomUUID().toString());
        topic.put("class", "topic");
        topic.put("title", getStringOrDefault(source, "title", "未命名"));

        // 备注 -> notes
        Object notes = source.get("notes");
        if (notes instanceof String notesStr && !notesStr.isEmpty()) {
            topic.put("notes", Map.of(
                    "plain", Map.of("content", notesStr)
            ));
        }

        // 标签 -> labels
        Object labels = source.get("labels");
        if (labels instanceof List<?> labelList && !labelList.isEmpty()) {
            topic.put("labels", labelList);
        }

        // 标记 -> markers
        Object markers = source.get("markers");
        if (markers instanceof List<?> markerList && !markerList.isEmpty()) {
            List<Map<String, String>> xmindMarkers = new ArrayList<>();
            for (Object m : markerList) {
                if (m instanceof String markerId) {
                    xmindMarkers.add(Map.of("markerId", markerId));
                }
            }
            if (!xmindMarkers.isEmpty()) {
                topic.put("markers", xmindMarkers);
            }
        }

        // 递归处理子节点
        Object children = source.get("children");
        if (children instanceof List<?> childList && !childList.isEmpty()) {
            List<Map<String, Object>> convertedChildren = new ArrayList<>();
            for (Object child : childList) {
                if (child instanceof Map<?, ?> childMap) {
                    convertedChildren.add(convertTopic((Map<String, Object>) childMap));
                }
            }
            if (!convertedChildren.isEmpty()) {
                topic.put("children", Map.of("attached", convertedChildren));
            }
        }

        return topic;
    }

    private String getStringOrDefault(Map<String, Object> map, String key, String defaultValue) {
        Object value = map.get(key);
        if (value instanceof String str && !str.isEmpty()) {
            return str;
        }
        return defaultValue;
    }

    /**
     * 获取 XMind 文件输出目录
     */
    public String getOutputDir() {
        return outputDir;
    }
}
