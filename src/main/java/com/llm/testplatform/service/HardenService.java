package com.llm.testplatform.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.llm.testplatform.dto.RecordingRequest.HardenRecordingRequest;
import com.llm.testplatform.dsl.PlanIR;
import com.llm.testplatform.dsl.PlanIrCompiler;
import com.llm.testplatform.dsl.PlanIrValidator;
import com.llm.testplatform.exception.LlmException;
import com.llm.testplatform.exception.ValidationException;
import com.llm.testplatform.llm.LlmProvider;
import com.llm.testplatform.mapper.RecordingMapper;
import com.llm.testplatform.mapper.TestCaseMapper;
import com.llm.testplatform.model.Recording;
import com.llm.testplatform.model.Recording.RecordingStatus;
import com.llm.testplatform.model.TestCase;
import com.llm.testplatform.registry.ElementRegistry;
import com.llm.testplatform.registry.RegisteredElement;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import jakarta.annotation.PostConstruct;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

/**
 * AI 加固编排服务
 *
 * 从录制证据中提取 Plan IR，编译为 Canonical Test DSL。
 *
 * 流程：
 * 1. 读取 recording_manifest
 * 2. 读取关联的 elements.json（从 ElementRegistry）
 * 3. 读取网络摘要
 * 4. 组装 Harden Prompt（system prompt + user message）
 * 5. 调用 LlmProvider.generatePlanIrViaToolUse()
 * 6. JSON Schema 校验（PlanIrValidator）
 * 7. 若校验失败：repair 一次（调用 repairPlanIrViaToolUse）
 * 8. PlanIrCompiler.compile() -> Canonical Test DSL
 * 9. 存入 test_cases 表（source_type=recording）
 * 10. 更新 recording 状态 -> HARDENED
 */
@Service
@Slf4j
public class HardenService {

    private static final String PROMPT_RESOURCE_PATH = "/prompts/harden_agent_system.txt";
    private static final String SCHEMA_RESOURCE_PATH = "/schemas/harden_plan_ir_schema.json";
    private static final String COMPILER_VERSION = "1.0";
    private static final String PROMPT_VERSION = "1.0";

    private final RecordingService recordingService;
    private final RecordingAssetManager assetManager;
    private final RecordingMapper recordingMapper;
    private final LlmProvider llmProvider;
    private final PlanIrCompiler planIrCompiler;
    private final PlanIrValidator planIrValidator;
    private final ElementRegistry elementRegistry;
    private final TestCaseMapper testCaseMapper;
    private final ObjectMapper objectMapper;
    private final RecordingContextBuilder recordingContextBuilder;

    private String systemPromptTemplate;
    private String toolSchema;

    public HardenService(RecordingService recordingService,
                        RecordingAssetManager assetManager,
                        RecordingMapper recordingMapper,
                        LlmProvider llmProvider,
                        PlanIrCompiler planIrCompiler,
                        PlanIrValidator planIrValidator,
                        ElementRegistry elementRegistry,
                        TestCaseMapper testCaseMapper,
                        ObjectMapper objectMapper,
                        RecordingContextBuilder recordingContextBuilder) {
        this.recordingService = recordingService;
        this.assetManager = assetManager;
        this.recordingMapper = recordingMapper;
        this.llmProvider = llmProvider;
        this.planIrCompiler = planIrCompiler;
        this.planIrValidator = planIrValidator;
        this.elementRegistry = elementRegistry;
        this.testCaseMapper = testCaseMapper;
        this.objectMapper = objectMapper;
        this.recordingContextBuilder = recordingContextBuilder;
    }

    @PostConstruct
    public void init() {
        // 加载 system prompt 模板
        systemPromptTemplate = loadClasspathResource(PROMPT_RESOURCE_PATH);
        if (systemPromptTemplate == null) {
            log.warn("Harden system prompt 模板未找到: {}，将使用默认 prompt", PROMPT_RESOURCE_PATH);
            systemPromptTemplate = buildDefaultSystemPrompt();
        }

        // 加载 tool schema（优先使用 harden 专用 schema，回退到通用 plan-ir-schema）
        toolSchema = loadClasspathResource(SCHEMA_RESOURCE_PATH);
        if (toolSchema == null) {
            log.warn("Harden Plan IR schema 未找到: {}，尝试加载通用 plan-ir-schema.json", SCHEMA_RESOURCE_PATH);
            toolSchema = loadClasspathResource("/plan-ir-schema.json");
        }
        if (toolSchema == null) {
            log.error("Plan IR schema 均未找到，Harden 功能将不可用");
        } else {
            log.info("Harden 服务初始化完成: prompt={}chars, schema={}chars",
                    systemPromptTemplate.length(), toolSchema.length());
        }
    }

    /**
     * 加固录制：从录制证据生成结构化测试用例
     *
     * @param recordingId 录制 ID
     * @param request     加固请求参数
     * @return 加固后的录制记录
     */
    public Recording hardenRecording(String recordingId, HardenRecordingRequest request) {
        long startTime = System.currentTimeMillis();

        // 1. 获取录制并校验状态
        Recording recording = recordingService.getRecordingOrThrow(recordingId);
        recordingService.validateState(recording, RecordingStatus.STOPPED);

        if (toolSchema == null) {
            throw new ValidationException("Harden 功能不可用：Plan IR schema 未加载");
        }

        // 2. 更新状态为 HARDENING
        recording.setStatus(RecordingStatus.HARDENING);
        recording.setUpdatedAt(LocalDateTime.now());
        recordingMapper.update(recording);

        try {
            // 3. 读取 recording_manifest
            Map<String, Object> manifest = assetManager.loadManifest(recordingId);
            log.info("已加载 recording manifest: recordingId={}", recordingId);

            // 4. 获取关联的元素信息
            String elementsContext = recordingContextBuilder.buildElementsContext(recording);

            // 5. 构建网络摘要上下文
            String networkContext = recordingContextBuilder.buildNetworkContext(manifest);

            // 6. 构建用户步骤上下文
            String userStepsContext = recordingContextBuilder.buildUserStepsContext(manifest);

            // 7. 组装 Harden Prompt
            String goal = (request != null && request.getGoalOverride() != null)
                    ? request.getGoalOverride() : recording.getGoal();
            String systemPrompt = buildSystemPrompt(recording, goal);
            String userMessage = buildUserMessage(recording, goal, manifest,
                    elementsContext, networkContext, userStepsContext, request);

            // 计算 prompt hash（可复现性审计）
            String promptHash = sha256(systemPrompt + userMessage);

            // 8. 收集录制截图（用于多模态 LLM 调用）
            List<LlmProvider.ContentBlock> screenshotBlocks =
                    recordingContextBuilder.collectRecordingScreenshots(recordingId, manifest, 5);

            // 9. 调用 LLM 生成 Plan IR（有截图用多模态，无截图用纯文本）
            log.info("调用 LLM 生成 Plan IR: recordingId={}, screenshots={}",
                    recordingId, screenshotBlocks.size());
            String planIrJson;
            try {
                if (!screenshotBlocks.isEmpty()) {
                    planIrJson = llmProvider.generatePlanIrViaToolUse(
                            systemPrompt, userMessage, screenshotBlocks, toolSchema);
                } else {
                    planIrJson = llmProvider.generatePlanIrViaToolUse(
                            systemPrompt, userMessage, toolSchema);
                }
            } catch (Exception e) {
                throw new LlmException("LLM 调用失败: " + e.getMessage(), e);
            }

            // 9. 获取用于校验的 element ID 集合
            Set<String> availableElementIds = null;
            Set<String> interactiveElementIds = null;
            if (recording.getSnapshotIds() != null && !recording.getSnapshotIds().isEmpty()) {
                String firstSnapshotId = recordingContextBuilder.extractFirstSnapshotId(recording.getSnapshotIds());
                if (firstSnapshotId != null) {
                    List<RegisteredElement> elements = elementRegistry.findBySnapshotId(firstSnapshotId);
                    availableElementIds = elements.stream()
                            .map(RegisteredElement::getElementId)
                            .collect(Collectors.toSet());
                    interactiveElementIds = elements.stream()
                            .filter(e -> Boolean.TRUE.equals(e.getVisible()))
                            .map(RegisteredElement::getElementId)
                            .collect(Collectors.toSet());
                }
            }

            // 10. JSON Schema + 业务校验（使用加固专用 Schema）
            boolean repairApplied = false;
            PlanIrValidator.ValidationResult validationResult = planIrValidator.validateHarden(
                    planIrJson, availableElementIds, interactiveElementIds, null);

            // 11. 若校验失败：repair 一次
            if (!validationResult.isValid()) {
                log.warn("Plan IR 初次校验失败: recordingId={}, errors={}",
                        recordingId, validationResult.getErrors().size());

                String errorsJson = validationResult.errorsToJson(objectMapper);
                try {
                    planIrJson = llmProvider.repairPlanIrViaToolUse(
                            systemPrompt, planIrJson, errorsJson, toolSchema);
                    repairApplied = true;
                } catch (Exception e) {
                    throw new LlmException("LLM Repair 调用失败: " + e.getMessage(), e);
                }

                // 重新校验（使用加固专用 Schema）
                validationResult = planIrValidator.validateHarden(
                        planIrJson, availableElementIds, interactiveElementIds, null);
                if (!validationResult.isValid()) {
                    String errorSummary = validationResult.getErrors().stream()
                            .map(err -> err.getCode() + ": " + err.getMessage())
                            .collect(Collectors.joining("; "));
                    throw new ValidationException(
                            "Plan IR 修复后仍有校验错误（" + validationResult.getErrors().size() + " 个）: " + errorSummary);
                }

                log.info("Plan IR 修复成功: recordingId={}", recordingId);
            }

            // 12. 反序列化 Plan IR
            PlanIR.Plan plan;
            try {
                plan = objectMapper.readValue(planIrJson, PlanIR.Plan.class);
            } catch (Exception e) {
                throw new ValidationException("Plan IR 反序列化失败: " + e.getMessage(), e);
            }

            // 13. 编译为 Canonical Test DSL
            String snapshotRef = plan.getSnapshotRef();
            PlanIrCompiler.CompileResult compileResult;
            try {
                compileResult = planIrCompiler.compile(plan, snapshotRef, recording.getProjectId(), promptHash);
            } catch (Exception e) {
                throw new ValidationException("Plan IR 编译失败: " + e.getMessage(), e);
            }

            // 14. 保存 Plan IR 文件
            String planIrRef = assetManager.savePlanIr(recordingId, planIrJson);
            String planIrHash = sha256(planIrJson);

            // 15. 存入 test_cases 表
            String testId = "tc-" + UUID.randomUUID().toString().substring(0, 8);
            String testName = plan.getIntent() != null ? plan.getIntent().getSummary() : recording.getName();

            TestCase testCase = TestCase.builder()
                    .id(testId)
                    .projectId(recording.getProjectId())
                    .name(testName)
                    .description("从录制加固生成: " + recording.getName())
                    .tags(plan.getIntent() != null ? plan.getIntent().getTags() : null)
                    .version(1)
                    .dslJson(compileResult.canonicalJson())
                    .createdAt(LocalDateTime.now())
                    .updatedAt(LocalDateTime.now())
                    .build();

            testCaseMapper.insert(testCase);
            log.info("测试用例已保存: testId={}, name={}", testId, testName);

            // 16. 更新 recording 状态 -> HARDENED
            long hardenDurationMs = System.currentTimeMillis() - startTime;
            recording.setStatus(RecordingStatus.HARDENED);
            recording.setPlanIrRef(planIrRef);
            recording.setPlanIrHash(planIrHash);
            recording.setTestId(testId);
            recording.setCompilerVersion(COMPILER_VERSION);
            recording.setPromptVersion(PROMPT_VERSION);
            recording.setPromptHash(promptHash);
            recording.setHardenDurationMs(hardenDurationMs);
            recording.setHardenedAt(LocalDateTime.now());
            recording.setUpdatedAt(LocalDateTime.now());
            recording.setErrorMessage(null);

            recordingMapper.update(recording);

            log.info("录制加固完成: recordingId={}, testId={}, dslHash={}, repairApplied={}, duration={}ms",
                    recordingId, testId, compileResult.dslHash(), repairApplied, hardenDurationMs);

            return recording;

        } catch (LlmException e) {
            return markFailed(recording, "LLM 调用失败: " + e.getMessage());
        } catch (ValidationException e) {
            return markFailed(recording, "校验/编译失败: " + e.getMessage());
        } catch (Exception e) {
            return markFailed(recording, "加固过程异常: " + e.getMessage());
        }
    }

    // ════════════════ Prompt 构建 ════════════════

    private String buildSystemPrompt(Recording recording, String goal) {
        return systemPromptTemplate
                .replace("{{RECORDING_ID}}", recording.getId())
                .replace("{{PROJECT_ID}}", recording.getProjectId() != null ? recording.getProjectId() : "")
                .replace("{{TARGET_URL}}", recording.getTargetUrl() != null ? recording.getTargetUrl() : "")
                .replace("{{GOAL}}", goal != null ? goal : "");
    }

    private String buildUserMessage(Recording recording, String goal, Map<String, Object> manifest,
                                     String elementsContext, String networkContext,
                                     String userStepsContext, HardenRecordingRequest request) {
        StringBuilder sb = new StringBuilder();
        sb.append("## 加固任务\n");
        sb.append("请根据以下录制证据生成结构化测试计划（Plan IR）。\n\n");

        sb.append("### 测试目标\n");
        sb.append(goal != null ? goal : "根据用户操作序列推断测试目标").append("\n\n");

        sb.append("### 目标 URL\n");
        sb.append(recording.getTargetUrl()).append("\n\n");

        sb.append("### 用户操作序列\n");
        sb.append(userStepsContext).append("\n\n");

        sb.append("### 页面元素\n");
        sb.append(elementsContext).append("\n\n");

        sb.append("### 网络请求摘要\n");
        sb.append(networkContext).append("\n\n");

        // 数据配置
        if (request != null && request.getDataProfile() != null && !request.getDataProfile().isEmpty()) {
            sb.append("### 数据配置（data_profile）\n");
            for (Map.Entry<String, String> entry : request.getDataProfile().entrySet()) {
                sb.append("- ").append(entry.getKey()).append(": ").append(entry.getValue()).append("\n");
            }
            sb.append("\n");
        }

        // 约束
        sb.append("### 约束\n");
        int maxSteps = (request != null && request.getMaxSteps() != null) ? request.getMaxSteps() : 12;
        sb.append("- 最大步骤数: ").append(maxSteps).append("\n");
        sb.append("- 必须通过 generate_test_plan 工具输出 Plan IR\n");
        sb.append("- 所有 UI 操作必须引用 element_ref（除 navigate/screenshot/wait 外）\n");
        sb.append("- 如无合适 element_ref，使用 fallback_selector 并说明原因\n");

        boolean includeNetwork = request == null || request.getIncludeNetworkAssertions() == null
                || request.getIncludeNetworkAssertions();
        if (includeNetwork) {
            sb.append("- 建议添加网络请求相关的断言（url_contains 类型）\n");
        }

        // 边界测试指令
        boolean enableBoundary = request == null || request.getEnableBoundaryTests() == null
                || request.getEnableBoundaryTests();
        if (enableBoundary) {
            sb.append("\n### 边界测试要求\n");
            sb.append("除了复现录制的正常路径外，请分析每个 fill 步骤的输入字段边界条件，\n");
            sb.append("在 Plan IR 的 `boundary_test_variants` 字段中输出额外的测试变体。\n\n");
            sb.append("对于每个 fill 类型的步骤，请分析以下边界条件：\n");
            sb.append("1. **空值**: value 为空字符串 \"\"\n");
            sb.append("2. **极长字符串**: value 为 256+ 字符，使用模板 \"{{LONG_STRING_256}}\"\n");
            sb.append("3. **特殊字符**: value 包含 `<script>alert(1)</script>`、`'OR 1=1--`\n");
            sb.append("4. **无效格式**: 如邮箱字段填 \"not-email\"、数字字段填 \"abc\"\n");
            sb.append("5. **边界值**: 数字字段的 0、-1、MAX_INT\n\n");
            sb.append("每个边界变体包含：\n");
            sb.append("- variant_name: 变体名称（如 \"empty_username\"）\n");
            sb.append("- target_step_index: 要替换值的步骤序号（从 0 开始）\n");
            sb.append("- boundary_value: 替换后的值\n");
            sb.append("- boundary_type: 分类（empty/long_string/special_chars/xss/sql_injection/invalid_format/boundary_number/unicode）\n");
            sb.append("- expected_behavior: 预期行为（error/validation_fail/reject/sanitize/truncate）\n");
            sb.append("- expected_message: 预期的错误提示文本\n\n");
            sb.append("最多 15 个边界变体，优先覆盖高风险场景：空值 > XSS > SQL注入 > 格式错误\n");
        }

        return sb.toString();
    }

    // ════════════════ 工具方法 ════════════════

    private Recording markFailed(Recording recording, String errorMessage) {
        log.error("录制加固失败: recordingId={}, error={}", recording.getId(), errorMessage);
        recording.setStatus(RecordingStatus.FAILED);
        recording.setErrorMessage(errorMessage);
        recording.setUpdatedAt(LocalDateTime.now());
        recordingMapper.update(recording);
        return recording;
    }

    private String loadClasspathResource(String path) {
        try (InputStream is = getClass().getResourceAsStream(path)) {
            if (is == null) return null;
            return new String(is.readAllBytes(), StandardCharsets.UTF_8);
        } catch (Exception e) {
            log.error("加载 classpath 资源失败: {}", path, e);
            return null;
        }
    }

    private String sha256(String input) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(input.getBytes(StandardCharsets.UTF_8));
            StringBuilder hexString = new StringBuilder();
            for (byte b : hash) {
                String hex = Integer.toHexString(0xff & b);
                if (hex.length() == 1) hexString.append('0');
                hexString.append(hex);
            }
            return "sha256:" + hexString.substring(0, 16);
        } catch (Exception e) {
            return "sha256:unknown";
        }
    }

    private String buildDefaultSystemPrompt() {
        return "你是一个专业的测试自动化 AI 代理。你的任务是将用户的录制操作序列转化为结构化的测试计划（Plan IR）。\n\n"
                + "## 角色\n"
                + "你是 Harden Agent，负责从录制证据（用户操作序列、页面元素、网络请求）中提取测试意图，\n"
                + "并生成可由编译器确定性转换为 Canonical Test DSL 的 Plan IR。\n\n"
                + "## 录制上下文\n"
                + "- Recording ID: {{RECORDING_ID}}\n"
                + "- Project ID: {{PROJECT_ID}}\n"
                + "- Target URL: {{TARGET_URL}}\n"
                + "- Goal: {{GOAL}}\n\n"
                + "## Plan IR 规则\n"
                + "1. ir_version 必须为 \"1.0\"\n"
                + "2. snapshot_ref 必须引用提供的快照 ID\n"
                + "3. intent.summary 概括测试目标（5-200 字符）\n"
                + "4. 每个 UI 操作步骤（fill, click, select, hover）必须通过 element_ref 引用元素\n"
                + "5. navigate/screenshot/wait 操作不需要 element_ref\n"
                + "6. 如果无合适 element_ref，使用 fallback_selector 并说明 reason（至少 10 字符）\n"
                + "7. assertions 应包含关键验证点（URL 变化、元素可见性、文本内容等）\n"
                + "8. fill 的 value 中敏感信息使用 {{key}} 模板引用\n\n"
                + "## 输出\n"
                + "必须通过 generate_test_plan 工具输出完整的 Plan IR JSON。\n";
    }

}
