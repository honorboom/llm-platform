package com.llm.testplatform.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.llm.testplatform.dto.XMindConfig;
import com.llm.testplatform.llm.LlmProvider;
import com.llm.testplatform.mapper.PageSnapshotMapper;
import com.llm.testplatform.mapper.XMindTaskMapper;
import com.llm.testplatform.model.PageSnapshot;
import com.llm.testplatform.model.Recording;
import com.llm.testplatform.model.XMindTask;
import com.llm.testplatform.util.ScreenshotEncoder;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import jakarta.annotation.PostConstruct;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.util.*;

/**
 * XMind 测试用例树生成服务
 *
 * 核心编排：收集页面/录制信息 → 构建 Prompt → 调用 LLM → 生成 .xmind 文件
 *
 * 支持四种模式：
 * - SNAPSHOT: 从页面快照生成功能测试用例树
 * - RECORDING: 从录制生成业务流程用例
 * - BATCH: 批量 URL 自动分析后生成
 * - COMBINED: 快照 + 录制融合生成
 */
@Service
@Slf4j
public class XMindGenerationService {

    private static final String PROMPT_RESOURCE = "/prompts/xmind_testcase_system.txt";
    private static final String SCHEMA_RESOURCE = "/schemas/xmind_testcase_tree_schema.json";

    private final PageAnalysisService pageAnalysisService;
    private final PageSnapshotMapper pageSnapshotMapper;
    private final RecordingService recordingService;
    private final RecordingAssetManager assetManager;
    private final RecordingContextBuilder recordingContextBuilder;
    private final LlmProvider llmProvider;
    private final XMindFileBuilder xMindFileBuilder;
    private final XMindTaskMapper xMindTaskMapper;
    private final ObjectMapper objectMapper;

    private String systemPromptTemplate;
    private String toolSchema;

    public XMindGenerationService(PageAnalysisService pageAnalysisService,
                                   PageSnapshotMapper pageSnapshotMapper,
                                   RecordingService recordingService,
                                   RecordingAssetManager assetManager,
                                   RecordingContextBuilder recordingContextBuilder,
                                   LlmProvider llmProvider,
                                   XMindFileBuilder xMindFileBuilder,
                                   XMindTaskMapper xMindTaskMapper,
                                   ObjectMapper objectMapper) {
        this.pageAnalysisService = pageAnalysisService;
        this.pageSnapshotMapper = pageSnapshotMapper;
        this.recordingService = recordingService;
        this.assetManager = assetManager;
        this.recordingContextBuilder = recordingContextBuilder;
        this.llmProvider = llmProvider;
        this.xMindFileBuilder = xMindFileBuilder;
        this.xMindTaskMapper = xMindTaskMapper;
        this.objectMapper = objectMapper;
    }

    @PostConstruct
    public void init() {
        systemPromptTemplate = loadClasspathResource(PROMPT_RESOURCE);
        if (systemPromptTemplate == null) {
            log.warn("XMind system prompt 未找到: {}，将使用默认 prompt", PROMPT_RESOURCE);
            systemPromptTemplate = "你是一名资深测试架构师，请根据提供的页面信息生成结构化的测试用例树。";
        }

        toolSchema = loadClasspathResource(SCHEMA_RESOURCE);
        if (toolSchema == null) {
            log.error("XMind tool schema 未找到: {}，XMind 生成功能不可用", SCHEMA_RESOURCE);
        } else {
            log.info("XMind 生成服务初始化完成: prompt={}chars, schema={}chars",
                    systemPromptTemplate.length(), toolSchema.length());
        }
    }

    /**
     * 从页面快照生成 XMind（功能测试用例树）
     */
    public XMindTask generateFromSnapshot(String projectId, List<String> snapshotIds,
                                           XMindConfig config) {
        XMindTask task = createTask(projectId, "SNAPSHOT", snapshotIds, null, null, config);

        try {
            // 1. 收集快照数据
            List<PageSnapshot> snapshots = snapshotIds.stream()
                    .map(pageSnapshotMapper::findById)
                    .filter(Optional::isPresent)
                    .map(Optional::get)
                    .toList();

            if (snapshots.isEmpty()) {
                return markFailed(task, "未找到有效的页面快照");
            }

            // 2. 构建 LLM 输入
            String projectName = "测试项目";
            String systemPrompt = buildSystemPrompt(projectName, snapshots.size(), "FUNCTION_TREE");
            String userMessage = buildSnapshotUserMessage(snapshots, config);

            // 3. 收集截图（多模态）
            List<LlmProvider.ContentBlock> imageBlocks = collectSnapshotScreenshots(snapshots);

            // 4. 调用 LLM 生成用例树
            String treeJson = callLlm(systemPrompt, userMessage, imageBlocks);

            // 5. 生成 .xmind 文件并完成任务
            return completeTask(task, treeJson, systemPrompt + userMessage);

        } catch (Exception e) {
            log.error("快照模式 XMind 生成失败: taskId={}, error={}", task.getId(), e.getMessage(), e);
            return markFailed(task, e.getMessage());
        }
    }

    /**
     * 从录制生成 XMind（业务流程用例）
     */
    public XMindTask generateFromRecording(String projectId, List<String> recordingIds,
                                            XMindConfig config) {
        XMindTask task = createTask(projectId, "RECORDING", null, recordingIds, null, config);

        try {
            // 1. 收集录制数据
            List<Recording> recordings = recordingIds.stream()
                    .map(recordingService::getRecordingOrThrow)
                    .toList();

            if (recordings.isEmpty()) {
                return markFailed(task, "未找到有效的录制记录");
            }

            // 2. 构建 LLM 输入
            String systemPrompt = buildSystemPrompt("测试项目", recordings.size(), "BUSINESS_FLOW");
            String userMessage = buildRecordingUserMessage(recordings, config);

            // 3. 收集截图
            List<LlmProvider.ContentBlock> imageBlocks = new ArrayList<>();
            for (Recording recording : recordings) {
                try {
                    Map<String, Object> manifest = assetManager.loadManifest(recording.getId());
                    imageBlocks.addAll(recordingContextBuilder.collectRecordingScreenshots(
                            recording.getId(), manifest, 3));
                } catch (Exception e) {
                    log.warn("收集录制截图失败: recordingId={}", recording.getId(), e);
                }
            }

            // 4. 调用 LLM
            String treeJson = callLlm(systemPrompt, userMessage, imageBlocks);

            // 5. 完成
            return completeTask(task, treeJson, systemPrompt + userMessage);

        } catch (Exception e) {
            log.error("录制模式 XMind 生成失败: taskId={}", task.getId(), e);
            return markFailed(task, e.getMessage());
        }
    }

    /**
     * 批量 URL 生成
     */
    public XMindTask generateBatch(String projectId, List<String> urls, XMindConfig config) {
        XMindTask task = createTask(projectId, "BATCH", null, null, urls, config);

        try {
            // 1. 对每个 URL 执行页面分析
            List<String> snapshotIds = new ArrayList<>();
            for (String url : urls) {
                try {
                    PageSnapshot snapshot = pageAnalysisService.analyzePage(projectId, url, null);
                    snapshotIds.add(snapshot.getId());
                    log.info("批量分析页面完成: url={}, snapshotId={}", url, snapshot.getId());
                } catch (Exception e) {
                    log.warn("批量分析页面失败（跳过）: url={}, error={}", url, e.getMessage());
                }
            }

            if (snapshotIds.isEmpty()) {
                return markFailed(task, "所有 URL 分析失败，无法生成用例");
            }

            // 2. 更新任务的快照 ID
            task.setSnapshotIds(objectMapper.writeValueAsString(snapshotIds));

            // 3. 复用快照生成逻辑
            List<PageSnapshot> snapshots = snapshotIds.stream()
                    .map(pageSnapshotMapper::findById)
                    .filter(Optional::isPresent)
                    .map(Optional::get)
                    .toList();

            String systemPrompt = buildSystemPrompt("测试项目", snapshots.size(), "FUNCTION_TREE");
            String userMessage = buildSnapshotUserMessage(snapshots, config);
            List<LlmProvider.ContentBlock> imageBlocks = collectSnapshotScreenshots(snapshots);

            String treeJson = callLlm(systemPrompt, userMessage, imageBlocks);
            return completeTask(task, treeJson, systemPrompt + userMessage);

        } catch (Exception e) {
            log.error("批量模式 XMind 生成失败: taskId={}", task.getId(), e);
            return markFailed(task, e.getMessage());
        }
    }

    /**
     * 融合生成（快照 + 录制）
     */
    public XMindTask generateCombined(String projectId, List<String> snapshotIds,
                                       List<String> recordingIds, XMindConfig config) {
        XMindTask task = createTask(projectId, "COMBINED", snapshotIds, recordingIds, null, config);

        try {
            StringBuilder userMessage = new StringBuilder();
            int pageCount = 0;

            // 1. 快照部分
            if (snapshotIds != null && !snapshotIds.isEmpty()) {
                List<PageSnapshot> snapshots = snapshotIds.stream()
                        .map(pageSnapshotMapper::findById)
                        .filter(Optional::isPresent)
                        .map(Optional::get)
                        .toList();
                pageCount += snapshots.size();
                userMessage.append(buildSnapshotSection(snapshots, config));
            }

            // 2. 录制部分
            if (recordingIds != null && !recordingIds.isEmpty()) {
                List<Recording> recordings = recordingIds.stream()
                        .map(recordingService::getRecordingOrThrow)
                        .toList();
                pageCount += recordings.size();
                userMessage.append(buildRecordingSection(recordings, config));
            }

            if (pageCount == 0) {
                return markFailed(task, "未提供有效的快照或录制数据");
            }

            // 3. 添加配置说明
            userMessage.append(buildConfigSection(config));

            String systemPrompt = buildSystemPrompt("测试项目", pageCount, "COMBINED");
            String treeJson = callLlm(systemPrompt, userMessage.toString(), Collections.emptyList());
            return completeTask(task, treeJson, systemPrompt + userMessage);

        } catch (Exception e) {
            log.error("融合模式 XMind 生成失败: taskId={}", task.getId(), e);
            return markFailed(task, e.getMessage());
        }
    }

    /**
     * 从需求文档生成 XMind（功能测试用例树）
     */
    public XMindTask generateFromRequirement(String projectId, String documentText,
                                              String originalFilename, XMindConfig config) {
        XMindTask task = createTask(projectId, "REQUIREMENT", null, null, null, config);
        task.setCustomRequirements(originalFilename != null
                ? "文档: " + originalFilename + (config != null && config.getCustomRequirements() != null
                    ? "\n" + config.getCustomRequirements() : "")
                : task.getCustomRequirements());

        try {
            if (documentText == null || documentText.trim().isEmpty()) {
                return markFailed(task, "需求文档内容为空");
            }

            String projectName = "测试项目";
            String systemPrompt = buildSystemPrompt(projectName, 1, "REQUIREMENT");
            String userMessage = buildRequirementUserMessage(documentText, config);

            String treeJson = callLlm(systemPrompt, userMessage, Collections.emptyList());
            return completeTask(task, treeJson, systemPrompt + userMessage);

        } catch (Exception e) {
            log.error("需求文档模式 XMind 生成失败: taskId={}", task.getId(), e);
            return markFailed(task, e.getMessage());
        }
    }

    // ════════════════ Prompt 构建 ════════════════

    private String buildSystemPrompt(String projectName, int pageCount, String mode) {
        return systemPromptTemplate
                .replace("{{PROJECT_NAME}}", projectName)
                .replace("{{PAGE_COUNT}}", String.valueOf(pageCount))
                .replace("{{GENERATION_MODE}}", mode);
    }

    private String buildSnapshotUserMessage(List<PageSnapshot> snapshots, XMindConfig config) {
        StringBuilder sb = new StringBuilder();
        sb.append("## 任务\n");
        sb.append("请根据以下页面信息生成**功能测试用例树**。\n\n");

        sb.append(buildSnapshotSection(snapshots, config));
        sb.append(buildConfigSection(config));

        return sb.toString();
    }

    private String buildRecordingUserMessage(List<Recording> recordings, XMindConfig config) {
        StringBuilder sb = new StringBuilder();
        sb.append("## 任务\n");
        sb.append("请根据以下录制的用户操作序列生成**业务流程测试用例**。\n\n");

        sb.append(buildRecordingSection(recordings, config));
        sb.append(buildConfigSection(config));

        return sb.toString();
    }

    private String buildRequirementUserMessage(String documentText, XMindConfig config) {
        StringBuilder sb = new StringBuilder();
        sb.append("## 任务\n");
        sb.append("请根据以下需求文档内容生成**功能测试用例树**。\n\n");
        sb.append("## 需求文档内容\n");
        sb.append(documentText).append("\n\n");
        sb.append(buildConfigSection(config));
        return sb.toString();
    }

    @SuppressWarnings("unchecked")
    private String buildSnapshotSection(List<PageSnapshot> snapshots, XMindConfig config) {
        StringBuilder sb = new StringBuilder();

        for (PageSnapshot snapshot : snapshots) {
            sb.append("## 页面: ").append(snapshot.getTitle() != null ? snapshot.getTitle() : "未命名").append("\n");
            sb.append("URL: ").append(snapshot.getUrl()).append("\n\n");

            // 交互元素
            if (snapshot.getInteractiveElements() != null) {
                try {
                    Map<String, Object> elementsMap = objectMapper.readValue(
                            snapshot.getInteractiveElements(), Map.class);
                    Object elemObj = elementsMap.get("elements");
                    if (elemObj instanceof List<?> elements && !elements.isEmpty()) {
                        sb.append("### 交互元素（共 ").append(elements.size()).append(" 个）\n");
                        for (Object e : elements) {
                            if (e instanceof Map<?, ?> elem) {
                                String label = (String) elem.get("label");
                                String selector = (String) elem.get("selector");
                                String type = (String) elem.get("type");
                                Boolean required = (Boolean) elem.get("required");
                                sb.append("- [").append(type).append("] ")
                                        .append(label != null ? label : "无标签")
                                        .append(" | 选择器: `").append(selector).append("`")
                                        .append(required != null && required ? " (必填)" : "")
                                        .append("\n");
                            }
                        }
                        sb.append("\n");
                    }
                } catch (Exception e) {
                    log.debug("解析交互元素失败: snapshotId={}", snapshot.getId());
                }
            }

            // 表单
            if (snapshot.getForms() != null) {
                try {
                    Map<String, Object> formsMap = objectMapper.readValue(
                            snapshot.getForms(), Map.class);
                    Object formObj = formsMap.get("forms");
                    if (formObj instanceof List<?> forms && !forms.isEmpty()) {
                        sb.append("### 表单（共 ").append(forms.size()).append(" 个）\n");
                        for (Object f : forms) {
                            if (f instanceof Map<?, ?> form) {
                                sb.append("- ").append(form.get("name"))
                                        .append(" | 方法: ").append(form.get("method") != null ? form.get("method") : "未知")
                                        .append(" | 字段数: ").append(form.get("fieldIds") instanceof List<?> l ? l.size() : 0)
                                        .append("\n");
                            }
                        }
                        sb.append("\n");
                    }
                } catch (Exception e) {
                    log.debug("解析表单失败: snapshotId={}", snapshot.getId());
                }
            }

            // 导航链接
            if (snapshot.getNavigationLinks() != null) {
                try {
                    Map<String, Object> linksMap = objectMapper.readValue(
                            snapshot.getNavigationLinks(), Map.class);
                    Object linkObj = linksMap.get("links");
                    if (linkObj instanceof List<?> links && !links.isEmpty()) {
                        sb.append("### 导航链接（共 ").append(links.size()).append(" 个）\n");
                        for (Object l : links) {
                            if (l instanceof Map<?, ?> link) {
                                sb.append("- ").append(link.get("text"))
                                        .append(" → ").append(link.get("href"))
                                        .append("\n");
                            }
                        }
                        sb.append("\n");
                    }
                } catch (Exception e) {
                    log.debug("解析导航链接失败: snapshotId={}", snapshot.getId());
                }
            }

            // LLM 分析描述
            if (snapshot.getDescription() != null && !snapshot.getDescription().isEmpty()) {
                sb.append("### 页面分析\n").append(snapshot.getDescription()).append("\n\n");
            }
        }

        return sb.toString();
    }

    private String buildRecordingSection(List<Recording> recordings, XMindConfig config) {
        StringBuilder sb = new StringBuilder();

        for (Recording recording : recordings) {
            sb.append("## 业务流程: ").append(recording.getName()).append("\n");
            sb.append("目标: ").append(recording.getGoal() != null ? recording.getGoal() : "未指定").append("\n");
            sb.append("目标 URL: ").append(recording.getTargetUrl()).append("\n\n");

            try {
                Map<String, Object> manifest = assetManager.loadManifest(recording.getId());

                sb.append("### 用户操作序列\n");
                sb.append(recordingContextBuilder.buildUserStepsContext(manifest)).append("\n");

                sb.append("### 网络请求摘要\n");
                sb.append(recordingContextBuilder.buildNetworkContext(manifest)).append("\n");

                sb.append("### 页面元素\n");
                sb.append(recordingContextBuilder.buildElementsContext(recording)).append("\n");
            } catch (Exception e) {
                log.warn("加载录制 manifest 失败: recordingId={}", recording.getId(), e);
                sb.append("（录制 manifest 加载失败）\n\n");
            }
        }

        return sb.toString();
    }

    private String buildConfigSection(XMindConfig config) {
        StringBuilder sb = new StringBuilder();
        sb.append("## 生成配置\n");

        if (config != null) {
            sb.append("- 用例树深度: ").append(config.getDepth() != null ? config.getDepth() : 4).append(" 层\n");

            if (config.getScenarioTypes() != null && !config.getScenarioTypes().isEmpty()) {
                sb.append("- 需要覆盖的场景类型: ").append(String.join("、", config.getScenarioTypes())).append("\n");
            }

            if (config.getCustomRequirements() != null && !config.getCustomRequirements().isEmpty()) {
                sb.append("- 特殊要求: ").append(config.getCustomRequirements()).append("\n");
            }
        } else {
            sb.append("- 使用默认配置（4层深度，覆盖正向/反向/边界场景）\n");
        }

        sb.append("\n");
        return sb.toString();
    }

    // ════════════════ LLM 调用 ════════════════

    private String callLlm(String systemPrompt, String userMessage,
                            List<LlmProvider.ContentBlock> imageBlocks) throws Exception {
        if (toolSchema == null) {
            throw new IllegalStateException("XMind tool schema 未加载，无法调用 LLM");
        }

        log.info("调用 LLM 生成 XMind 用例树: promptLen={}, userMsgLen={}, images={}",
                systemPrompt.length(), userMessage.length(), imageBlocks.size());

        if (imageBlocks != null && !imageBlocks.isEmpty()) {
            return llmProvider.generatePlanIrViaToolUse(
                    systemPrompt, userMessage, imageBlocks, toolSchema);
        } else {
            return llmProvider.generatePlanIrViaToolUse(
                    systemPrompt, userMessage, toolSchema);
        }
    }

    // ════════════════ 截图收集 ════════════════

    private List<LlmProvider.ContentBlock> collectSnapshotScreenshots(List<PageSnapshot> snapshots) {
        List<LlmProvider.ContentBlock> imageBlocks = new ArrayList<>();
        int maxScreenshots = 5;

        for (PageSnapshot snapshot : snapshots) {
            if (imageBlocks.size() >= maxScreenshots) break;

            if (snapshot.getScreenshotPath() != null) {
                try {
                    String base64 = ScreenshotEncoder.encodeScreenshot(snapshot.getScreenshotPath());
                    if (base64 != null) {
                        String mediaType = ScreenshotEncoder.getMediaType(snapshot.getScreenshotPath());
                        imageBlocks.add(LlmProvider.ContentBlock.image(base64, mediaType));
                    }
                } catch (Exception e) {
                    log.debug("编码快照截图失败: snapshotId={}", snapshot.getId());
                }
            }
        }

        return imageBlocks;
    }

    // ════════════════ 任务管理 ════════════════

    private XMindTask createTask(String projectId, String sourceType,
                                  List<String> snapshotIds, List<String> recordingIds,
                                  List<String> urls, XMindConfig config) {
        XMindTask task = XMindTask.builder()
                .id(UUID.randomUUID().toString())
                .projectId(projectId)
                .sourceType(sourceType)
                .status("GENERATING")
                .createdAt(LocalDateTime.now())
                .updatedAt(LocalDateTime.now())
                .build();

        try {
            if (snapshotIds != null) task.setSnapshotIds(objectMapper.writeValueAsString(snapshotIds));
            if (recordingIds != null) task.setRecordingIds(objectMapper.writeValueAsString(recordingIds));
            if (urls != null) task.setUrlList(objectMapper.writeValueAsString(urls));
            if (config != null) {
                task.setConfigJson(objectMapper.writeValueAsString(config));
                task.setCustomRequirements(config.getCustomRequirements());
            }
        } catch (Exception e) {
            log.warn("序列化任务参数失败", e);
        }

        xMindTaskMapper.insert(task);
        log.info("XMind 任务已创建: taskId={}, sourceType={}", task.getId(), sourceType);
        return task;
    }

    @SuppressWarnings("unchecked")
    private XMindTask completeTask(XMindTask task, String treeJson, String fullPrompt) throws Exception {
        long startTime = task.getCreatedAt().atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli();
        long duration = System.currentTimeMillis() - startTime;

        // 生成 .xmind 文件
        Path filePath = xMindFileBuilder.build(treeJson, task.getId());

        // 统计
        int totalModules = 0;
        int totalCases = 0;
        try {
            Map<String, Object> tree = objectMapper.readValue(treeJson, Map.class);
            Object summary = tree.get("summary");
            if (summary instanceof Map<?, ?> s) {
                totalModules = s.get("total_modules") instanceof Number n ? n.intValue() : 0;
                totalCases = s.get("total_cases") instanceof Number n ? n.intValue() : 0;
            }
        } catch (Exception e) {
            log.debug("解析用例树统计信息失败");
        }

        task.setStatus("COMPLETED");
        task.setResultJson(treeJson);
        task.setFilePath(filePath.toString());
        task.setFileSize(Files.size(filePath));
        task.setTotalModules(totalModules);
        task.setTotalCases(totalCases);
        task.setGenerationDurationMs(duration);
        task.setPromptHash(sha256Short(fullPrompt));
        task.setUpdatedAt(LocalDateTime.now());
        xMindTaskMapper.update(task);

        log.info("XMind 生成完成: taskId={}, modules={}, cases={}, duration={}ms, file={}",
                task.getId(), totalModules, totalCases, duration, filePath);
        return task;
    }

    private XMindTask markFailed(XMindTask task, String errorMessage) {
        task.setStatus("FAILED");
        task.setErrorMessage(errorMessage);
        task.setUpdatedAt(LocalDateTime.now());
        xMindTaskMapper.update(task);
        log.error("XMind 任务失败: taskId={}, error={}", task.getId(), errorMessage);
        return task;
    }

    // ════════════════ 工具方法 ════════════════

    private String loadClasspathResource(String path) {
        try (InputStream is = getClass().getResourceAsStream(path)) {
            if (is == null) return null;
            return new String(is.readAllBytes(), StandardCharsets.UTF_8);
        } catch (Exception e) {
            log.error("加载 classpath 资源失败: {}", path, e);
            return null;
        }
    }

    private String sha256Short(String input) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(input.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder();
            for (byte b : hash) {
                String h = Integer.toHexString(0xff & b);
                if (h.length() == 1) hex.append('0');
                hex.append(h);
            }
            return "sha256:" + hex.substring(0, 16);
        } catch (Exception e) {
            return "sha256:unknown";
        }
    }
}
