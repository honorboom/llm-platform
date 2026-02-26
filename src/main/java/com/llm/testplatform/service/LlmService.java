package com.llm.testplatform.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.llm.testplatform.llm.LlmProvider;
import com.llm.testplatform.model.Project;
import com.llm.testplatform.model.Run;
import com.llm.testplatform.model.TestCase;
import com.llm.testplatform.exception.ValidationException;
import com.llm.testplatform.dsl.DslValidator;
import com.llm.testplatform.dsl.PlanIR;
import com.llm.testplatform.dsl.PlanIrCompiler;
import com.llm.testplatform.dsl.PlanIrValidator;
import com.llm.testplatform.mapper.PageSnapshotMapper;
import com.llm.testplatform.model.PageSnapshot;
import com.llm.testplatform.registry.ElementRegistry;
import com.llm.testplatform.registry.RegisteredElement;
import com.llm.testplatform.util.ScreenshotEncoder;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import java.util.stream.Collectors;

/**
 * LLM 服务 - 处理 LLM 相关功能
 *
 * 支持两种 DSL 生成模式：
 * 1. 旧模式（generateDsl）：直接文本交互，从响应中提取 JSON
 * 2. 新模式（generatePlanIr）：tool_use → Plan IR → 校验 → Repair → 编译 → Canonical DSL
 */
@Service
@Slf4j
@Transactional
public class LlmService {

    private static final int MAX_REPAIR_ATTEMPTS = 1;

    private final LlmProvider llmProvider;
    private final DslValidator dslValidator;
    private final PlanIrValidator planIrValidator;
    private final PlanIrCompiler planIrCompiler;
    private final ElementRegistry elementRegistry;
    private final RunService runService;
    private final ProjectService projectService;
    private final TestCaseService testCaseService;
    private final PageContextService pageContextService;
    private final PageSnapshotMapper pageSnapshotMapper;
    private final ObjectMapper objectMapper;

    /** Plan IR JSON Schema（tool_use 的 input_schema），启动时加载一次 */
    private String planIrSchemaJson;

    public LlmService(LlmProvider llmProvider, DslValidator dslValidator,
                     PlanIrValidator planIrValidator, PlanIrCompiler planIrCompiler,
                     ElementRegistry elementRegistry,
                     RunService runService,
                     ProjectService projectService, TestCaseService testCaseService,
                     PageContextService pageContextService, PageSnapshotMapper pageSnapshotMapper,
                     ObjectMapper objectMapper) {
        this.llmProvider = llmProvider;
        this.dslValidator = dslValidator;
        this.planIrValidator = planIrValidator;
        this.planIrCompiler = planIrCompiler;
        this.elementRegistry = elementRegistry;
        this.runService = runService;
        this.projectService = projectService;
        this.testCaseService = testCaseService;
        this.pageContextService = pageContextService;
        this.pageSnapshotMapper = pageSnapshotMapper;
        this.objectMapper = objectMapper;
        this.planIrSchemaJson = loadPlanIrSchema();
    }

    // ════════════════ 新模式：Plan IR → Canonical DSL ════════════════

    /**
     * 通过 Plan IR 管线生成 Canonical Test DSL（新接口）
     *
     * 流程：
     * 1. 从 ElementRegistry 获取 snapshot 的元素列表，构建元素摘要表
     * 2. 构建包含枚举白名单 + 元素摘要的 system prompt
     * 3. 调用 LLM tool_use 生成 Plan IR
     * 4. PlanIrValidator 校验（Schema + 业务规则）
     * 5. 若校验失败 → 最多 1 次 Repair Loop
     * 6. PlanIrCompiler 确定性编译为 Canonical DSL
     *
     * @param requirement   用户的测试需求描述
     * @param snapshotId    页面快照 ID（元素来源）
     * @param projectId     项目 ID
     * @return 编译结果（含 Canonical DSL JSON 和 hash）
     */
    public PlanIrCompiler.CompileResult generatePlanIr(String requirement, String snapshotId,
                                                        String projectId) throws Exception {
        if (planIrSchemaJson == null || planIrSchemaJson.isEmpty()) {
            throw new ValidationException("Plan IR Schema 未加载，无法使用 tool_use 模式");
        }

        Project project = projectService.getProjectById(projectId)
                .orElseThrow(() -> new ValidationException("项目不存在: projectId=" + projectId));

        // 1. 获取 snapshot 的已注册元素
        List<RegisteredElement> elements = elementRegistry.findBySnapshotId(snapshotId);
        Set<String> availableElementIds = elements.stream()
                .map(RegisteredElement::getElementId)
                .collect(Collectors.toSet());
        Set<String> interactiveElementIds = elements.stream()
                .filter(e -> isInteractiveTag(e.getTag()))
                .map(RegisteredElement::getElementId)
                .collect(Collectors.toSet());

        // 2. 构建 system prompt（含枚举白名单 + 元素摘要）
        String systemPrompt = buildPlanIrSystemPrompt(elements, project);

        // 3. 构建 user message
        String userMessage = buildPlanIrUserMessage(requirement, snapshotId);

        // 4. 获取快照截图（用于多模态 LLM 调用）
        List<LlmProvider.ContentBlock> imageBlocks = new ArrayList<>();
        pageSnapshotMapper.findById(snapshotId).ifPresent(snapshot -> {
            if (snapshot.getScreenshotPath() != null) {
                String base64 = ScreenshotEncoder.encodeScreenshot(snapshot.getScreenshotPath());
                if (base64 != null) {
                    String mediaType = ScreenshotEncoder.getMediaType(snapshot.getScreenshotPath());
                    imageBlocks.add(LlmProvider.ContentBlock.image(base64, mediaType));
                    log.info("已添加快照截图到 Plan IR 请求: snapshotId={}", snapshotId);
                }
            }
        });

        // 5. 调用 LLM tool_use（有截图用多模态，无截图用纯文本）
        log.info("开始通过 tool_use 生成 Plan IR: snapshotId={}, projectId={}, screenshots={}",
                snapshotId, projectId, imageBlocks.size());
        String planIrJson;
        if (!imageBlocks.isEmpty()) {
            planIrJson = llmProvider.generatePlanIrViaToolUse(systemPrompt, userMessage, imageBlocks, planIrSchemaJson);
        } else {
            planIrJson = llmProvider.generatePlanIrViaToolUse(systemPrompt, userMessage, planIrSchemaJson);
        }
        log.info("LLM 返回 Plan IR: {} chars", planIrJson.length());

        // 5. 校验
        List<String> allowedDomains = parseAllowedDomains(project.getAllowedDomains());
        PlanIrValidator.ValidationResult result = planIrValidator.validate(
                planIrJson, availableElementIds, interactiveElementIds, allowedDomains);

        // 6. Repair Loop（最多 1 次）
        if (!result.isValid()) {
            log.warn("Plan IR 校验失败（{} 个错误），尝试 Repair Loop", result.getErrors().size());
            planIrJson = attemptRepair(systemPrompt, planIrJson, result,
                    availableElementIds, interactiveElementIds, allowedDomains);
        } else {
            logWarnings(result);
        }

        // 7. 反序列化 + 编译
        PlanIR.Plan plan = objectMapper.readValue(planIrJson, PlanIR.Plan.class);
        String promptHash = sha256Short(systemPrompt + userMessage);
        PlanIrCompiler.CompileResult compileResult = planIrCompiler.compile(
                plan, snapshotId, projectId, promptHash);

        log.info("Plan IR 编译完成: dslHash={}, steps={}", compileResult.dslHash(),
                compileResult.dsl().getTestcase() != null
                        ? compileResult.dsl().getTestcase().getSteps().size() : 0);

        return compileResult;
    }

    /**
     * Repair Loop：将校验错误反馈给 LLM，请求修复
     */
    private String attemptRepair(String systemPrompt, String originalPlanIrJson,
                                  PlanIrValidator.ValidationResult originalResult,
                                  Set<String> availableElementIds,
                                  Set<String> interactiveElementIds,
                                  List<String> allowedDomains) throws Exception {
        String errorsJson = originalResult.errorsToJson(objectMapper);

        for (int attempt = 0; attempt < MAX_REPAIR_ATTEMPTS; attempt++) {
            log.info("Repair 第 {} 次尝试", attempt + 1);

            String repairedJson = llmProvider.repairPlanIrViaToolUse(
                    systemPrompt, originalPlanIrJson, errorsJson, planIrSchemaJson);

            PlanIrValidator.ValidationResult repairedResult = planIrValidator.validate(
                    repairedJson, availableElementIds, interactiveElementIds, allowedDomains);

            if (repairedResult.isValid()) {
                log.info("Repair 成功（第 {} 次）", attempt + 1);
                logWarnings(repairedResult);
                return repairedJson;
            }

            log.warn("Repair 后仍有 {} 个错误", repairedResult.getErrors().size());
            originalPlanIrJson = repairedJson;
            errorsJson = repairedResult.errorsToJson(objectMapper);
        }

        // Repair 失败
        throw new ValidationException(
                "E_PLAN_IR_INVALID: Plan IR 校验失败且 Repair 无法修复。错误: " + errorsJson);
    }

    // ════════════════ Plan IR System Prompt 构建 ════════════════

    /**
     * 构建 Plan IR 生成的 system prompt
     * 包含：角色定义、枚举白名单、元素摘要表、输出约束
     */
    private String buildPlanIrSystemPrompt(List<RegisteredElement> elements, Project project) {
        StringBuilder sb = new StringBuilder();

        // 角色
        sb.append("你是一个测试计划生成引擎。你的职责是根据页面元素和用户需求，生成结构化的测试计划（Plan IR）。\n\n");

        // 枚举白名单
        sb.append("## 枚举白名单（action 和 assertion type 只允许以下值）\n\n");
        sb.append("### step.action 允许值\n");
        sb.append("| action     | 必填字段          | 说明 |\n");
        sb.append("|------------|------------------|------|\n");
        sb.append("| navigate   | value（URL）      | 导航到指定页面 |\n");
        sb.append("| fill       | element_ref, value | 在输入框中填入文字 |\n");
        sb.append("| click      | element_ref       | 点击元素 |\n");
        sb.append("| select     | element_ref, value | 在下拉框中选择选项 |\n");
        sb.append("| hover      | element_ref       | 悬停在元素上 |\n");
        sb.append("| press      | value（键名）     | 按下键盘键（如 Enter, Tab） |\n");
        sb.append("| wait       | （可选 element_ref）| 等待网络空闲或元素出现 |\n");
        sb.append("| screenshot | （无必填）         | 截图 |\n\n");

        sb.append("### assertion.type 允许值\n");
        sb.append("| type            | 必填字段              | 说明 |\n");
        sb.append("|-----------------|----------------------|------|\n");
        sb.append("| url_contains    | expected（字符串）    | 当前 URL 包含指定文本 |\n");
        sb.append("| url_equals      | expected（字符串）    | 当前 URL 精确匹配 |\n");
        sb.append("| element_visible | element_ref, expected | 元素可见 |\n");
        sb.append("| element_hidden  | element_ref, expected | 元素不可见 |\n");
        sb.append("| element_text    | element_ref, expected | 元素文本匹配 |\n");
        sb.append("| element_count   | element_ref, expected, operator | 元素数量比较 |\n\n");

        // 元素摘要表
        if (elements != null && !elements.isEmpty()) {
            sb.append("## 可用的页面元素（element_ref 必须从此列表中选择）\n\n");
            sb.append("| element_ref | tag | label | input_type | 可交互 |\n");
            sb.append("|-------------|-----|-------|------------|--------|\n");
            for (RegisteredElement elem : elements) {
                sb.append("| ").append(elem.getElementId());
                sb.append(" | ").append(elem.getTag() != null ? elem.getTag() : "-");
                sb.append(" | ").append(elem.getLabel() != null ? truncate(elem.getLabel(), 40) : "-");
                sb.append(" | ").append(elem.getInputType() != null ? elem.getInputType() : "-");
                sb.append(" | ").append(isInteractiveTag(elem.getTag()) ? "✓" : "✗");
                sb.append(" |\n");
            }
            sb.append("\n");
        }

        // 域名约束
        if (project.getAllowedDomains() != null && !project.getAllowedDomains().isEmpty()) {
            sb.append("## 域名约束\n");
            sb.append("navigate 的 value 必须是相对路径（/开头）或属于以下域名: ")
                    .append(project.getAllowedDomains()).append("\n\n");
        }

        // 输出约束
        sb.append("## 输出约束\n");
        sb.append("1. 你必须通过 generate_test_plan 工具输出 Plan IR，不要输出普通文本\n");
        sb.append("2. ir_version 固定为 \"1.0\"\n");
        sb.append("3. element_ref 必须从上方元素表中选择，绝对不允许编造不存在的 element_ref\n");
        sb.append("4. 仅 navigate/screenshot/wait 步骤可以不提供 element_ref\n");
        sb.append("5. 若上方元素表中没有合适的元素，必须使用 fallback_selector 并在 reason 中说明原因（至少 10 字）\n");
        sb.append("6. 不要输出 step.id 或 assertion.id，编译器会自动生成\n");
        sb.append("7. ⚠️ 如果上方元素表为空或不包含目标元素，所有操作步骤都必须使用 fallback_selector，不得编造 element_ref\n");
        sb.append("8. ⚠️ 绝对不允许编造 snapshot_ref，只能引用系统提供的真实快照 ID\n");

        // 注入 Playwright 执行稳定性规则
        String stabilityRules = loadClasspathText("/prompts/stability_rules_plan_ir.txt");
        if (stabilityRules != null) {
            sb.append("\n").append(stabilityRules).append("\n");
        }

        return sb.toString();
    }

    /**
     * 构建 Plan IR 的用户消息
     */
    private String buildPlanIrUserMessage(String requirement, String snapshotId) {
        return "快照引用: " + snapshotId + "\n\n" +
                "## 测试需求\n" + requirement;
    }

    // ════════════════ 旧模式（保留兼容） ════════════════

    /**
     * 基于意图文本生成 DSL（旧接口）
     */
    public String generateDsl(String intentText, String projectId) throws Exception {
        Optional<Project> projectOpt = projectService.getProjectById(projectId);
        if (!projectOpt.isPresent()) {
            throw new ValidationException("项目不存在: projectId=" + projectId);
        }

        Project project = projectOpt.get();

        // 准备 DSL 示例（用于 LLM prompt）
        List<String> dslExamples = getDslExamples();

        // 获取项目的页面快照上下文，增强 LLM prompt
        String pageContextPrompt = getEnrichedPageContext(projectId);

        // 调用 LLM 生成 DSL（页面上下文作为用户消息的一部分）
        String userPrompt = buildEnrichedUserPrompt(intentText, pageContextPrompt);
        String systemPrompt = buildBaseSystemPrompt(project, dslExamples);

        String response = llmProvider.chatWithLlm(systemPrompt, userPrompt);
        String dslJson = extractDslFromResponse(response);

        // 校验并保存
        dslValidator.validateDslJson(dslJson);
        dslValidator.validateDslSecurity(dslValidator.parseDsl(dslJson), project.getBaseUrl(),
                                         project.getAllowedDomains());

        log.info("LLM 已生成 DSL（包含页面上下文）: projectId={}", projectId);
        return dslJson;
    }

    /**
     * 构建增强的用户提示，包含页面上下文
     */
    private String buildEnrichedUserPrompt(String intentText, String pageContextPrompt) {
        StringBuilder prompt = new StringBuilder();

        if (!pageContextPrompt.isEmpty()) {
            prompt.append(pageContextPrompt).append("\n\n");
        }

        prompt.append("请基于以下意图生成测试 DSL（必须是有效的 JSON）:\n\n");
        prompt.append(intentText);

        return prompt.toString();
    }

    /**
     * 构建基础系统提示
     */
    private String buildBaseSystemPrompt(Project project, List<String> dslExamples) {
        StringBuilder prompt = new StringBuilder();
        prompt.append("你是一个测试用例生成专家。\n");
        prompt.append("你的任务是根据用户描述，生成一个严格遵循 JSON Schema 的测试 DSL。\n\n");

        prompt.append("## 约束条件：\n");
        prompt.append("1. 必须输出**仅有**一个 JSON 对象，从 { 开始，到 } 结束\n");
        prompt.append("2. 不允许文字、注释或说明\n");
        prompt.append("3. 所有 URL 必须是相对路径（/开头）或属于: ").append(project.getAllowedDomains()).append("\n");
        prompt.append("4. 顶层必须包含 \"id\"（唯一标识如 tc-001）、\"dsl_version\": \"1.0\"、\"name\" 和 \"steps\" 数组\n");
        prompt.append("5. 每个 step 必须包含 \"id\"（如 s1、s2）和 \"type\"，参数放在 \"parameters\" 对象中\n");
        prompt.append("6. 选择器格式必须使用以下格式之一（按优先级排列）：\n");
        prompt.append("   - data-testid=xxx  （推荐，最稳定）\n");
        prompt.append("   - id=xxx           （通过 ID 定位）\n");
        prompt.append("   - name=xxx         （通过 name 属性定位）\n");
        prompt.append("   - placeholder=xxx  （通过 placeholder 属性定位）\n");
        prompt.append("   - text_exact=xxx   （精确文本匹配，推荐用于按钮/链接）\n");
        prompt.append("   - text=xxx         （文本子串匹配，容易匹配多个元素，慎用）\n");
        prompt.append("   - css=xxx          （CSS 选择器）\n");
        prompt.append("   - #xxx             （CSS ID 选择器）\n");
        prompt.append("   - .xxx             （CSS 类选择器）\n");
        prompt.append("   - [attr=\"value\"]   （CSS 属性选择器）\n");
        prompt.append("7. 如果用户提供了页面快照信息，必须直接使用其中的选择器（保持原始格式如 id=xxx）\n");
        prompt.append("8. 重要：当页面快照中的 text= 选择器文本较短或可能在页面中多次出现时，优先使用 text_exact= 或其他更精确的选择器\n\n");

        return prompt.toString();
    }

    /**
     * 从 LLM 响应中提取 DSL JSON
     */
    private String extractDslFromResponse(String response) {
        if (response == null || response.isEmpty()) {
            throw new ValidationException("LLM 返回空响应");
        }

        // 尝试找到 JSON 对象
        int startIdx = response.indexOf('{');
        int endIdx = response.lastIndexOf('}');

        if (startIdx == -1 || endIdx == -1 || endIdx <= startIdx) {
            throw new ValidationException("响应中未找到有效的 JSON 对象: " + response);
        }

        return response.substring(startIdx, endIdx + 1);
    }

    /**
     * 基于意图创建运行
     *
     * @param snapshotId 页面快照 ID（非 null 时走 Plan IR 新管线，null 时走旧 generateDsl）
     */
    public Map<String, Object> createRunFromIntent(String intentText, String projectId,
                                                   String testcaseName, String testcaseDescription,
                                                   java.util.List<String> testcaseTags,
                                                   Boolean saveAsTestCase,
                                                   String snapshotId) throws Exception {
        // 生成 DSL：有 snapshotId 走新管线，没有走旧管线
        String dslJson;
        String dslHash = null;

        if (snapshotId != null && !snapshotId.isEmpty()) {
            // 新管线：tool_use → Plan IR → 校验 → Repair → 编译 → Canonical DSL
            log.info("使用 Plan IR 管线生成 DSL: snapshotId={}, projectId={}", snapshotId, projectId);
            PlanIrCompiler.CompileResult compileResult = generatePlanIr(intentText, snapshotId, projectId);
            dslJson = compileResult.canonicalJson();
            dslHash = compileResult.dslHash();
        } else {
            // 旧管线：直接文本交互
            log.info("使用旧管线生成 DSL: projectId={}", projectId);
            dslJson = generateDsl(intentText, projectId);
        }

        // 创建 Run
        com.llm.testplatform.dto.CreateRunRequest request =
                com.llm.testplatform.dto.CreateRunRequest.builder()
                        .projectId(projectId)
                        .intentText(intentText)
                        .triggeredBy("manual")
                        .build();

        Run run = runService.createRun(request);

        // 保存生成的 DSL
        run.setLlmPlanJson(dslJson);
        runService.updateRunLlmPlan(run.getId(), dslJson);

        Map<String, Object> result = new java.util.HashMap<>();
        result.put("runId", run.getId());
        result.put("status", run.getStatus());
        result.put("dslJson", dslJson);
        if (dslHash != null) {
            result.put("dslHash", dslHash);
        }
        result.put("pipeline", snapshotId != null ? "plan_ir" : "legacy");

        // 如果指定保存为测试用例，则保存
        if (saveAsTestCase != null && saveAsTestCase) {
            com.llm.testplatform.dto.CreateTestCaseRequest testCaseRequest =
                    com.llm.testplatform.dto.CreateTestCaseRequest.builder()
                            .projectId(projectId)
                            .name(testcaseName != null ? testcaseName : "Auto-generated: " + intentText.substring(0, Math.min(30, intentText.length())))
                            .description(testcaseDescription != null ? testcaseDescription : "Generated from intent: " + intentText)
                            .tags(testcaseTags)
                            .dslJson(dslJson)
                            .build();

            TestCase testCase = testCaseService.createTestCase(testCaseRequest);

            // 更新 run 的 testcaseId，关联到新创建的测试用例
            run.setTestcaseId(testCase.getId());
            runService.updateRunTestCase(run.getId(), testCase.getId());

            result.put("testcaseId", testCase.getId());
            result.put("testcaseName", testCase.getName());
            log.info("测试用例已保存: testcaseId={}", testCase.getId());
        }

        log.info("基于意图的运行已创建: runId={}, projectId={}", run.getId(), projectId);
        return result;
    }

    /**
     * 获取项目的页面快照上下文，格式化为 LLM prompt
     */
    private String getEnrichedPageContext(String projectId) {
        try {
            java.util.Map<String, Object> projectContext = pageContextService.getProjectPageContext(projectId);

            if (projectContext == null || projectContext.isEmpty() || (Integer) projectContext.get("pageCount") == 0) {
                log.debug("项目未分析任何页面快照: projectId={}", projectId);
                return "";
            }

            @SuppressWarnings("unchecked")
            java.util.List<com.llm.testplatform.model.PageSnapshot> snapshots =
                    (java.util.List<com.llm.testplatform.model.PageSnapshot>) projectContext.get("pages");

            // 如果没有快照，则返回空字符串
            if (snapshots == null || snapshots.isEmpty()) {
                return "";
            }

            // 使用 PageContextService 的格式化方法
            String formattedContext = pageContextService.formatPageContextForPrompt(snapshots);
            log.debug("页面上下文已准备: projectId={}, pageCount={}", projectId, snapshots.size());
            return formattedContext;
        } catch (Exception e) {
            log.warn("获取页面上下文失败（继续生成 DSL 但无页面信息）: projectId={}, error={}", projectId, e.getMessage());
            return "";
        }
    }

    /**
     * 获取 DSL 示例（用于 LLM prompt）
     */
    private List<String> getDslExamples() {
        // 这些是内置的示例，通常从资源文件或数据库加载
        return Arrays.asList(
                loadExampleDsl("login_smoke.json"),
                loadExampleDsl("api_contract.json")
        );
    }

    /**
     * 加载示例 DSL 文件
     */
    private String loadExampleDsl(String filename) {
        try {
            String resourcePath = "/examples/" + filename;
            byte[] bytes = this.getClass().getResourceAsStream(resourcePath).readAllBytes();
            return new String(bytes);
        } catch (Exception e) {
            log.warn("无法加载示例 DSL: {}", filename);
            return "{}";
        }
    }

    // ════════════════ 通用工具方法 ════════════════

    /**
     * 从 classpath 加载文本资源
     */
    private String loadClasspathText(String resourcePath) {
        try (InputStream is = getClass().getResourceAsStream(resourcePath)) {
            if (is == null) {
                log.warn("classpath 资源未找到: {}", resourcePath);
                return null;
            }
            return new String(is.readAllBytes(), StandardCharsets.UTF_8);
        } catch (Exception e) {
            log.warn("加载 classpath 资源失败: {}, error={}", resourcePath, e.getMessage());
            return null;
        }
    }

    /**
     * 加载 Plan IR JSON Schema（用作 tool_use 的 input_schema）
     */
    private String loadPlanIrSchema() {
        try {
            InputStream is = getClass().getResourceAsStream("/plan-ir-schema.json");
            if (is == null) {
                log.warn("plan-ir-schema.json 未找到（将无法使用 tool_use 模式）");
                return null;
            }
            return new String(is.readAllBytes(), StandardCharsets.UTF_8);
        } catch (Exception e) {
            log.error("加载 plan-ir-schema.json 失败", e);
            return null;
        }
    }

    /**
     * 判断 HTML 标签是否为可交互元素
     */
    private boolean isInteractiveTag(String tag) {
        if (tag == null) return false;
        return Set.of("input", "button", "select", "textarea", "a").contains(tag.toLowerCase());
    }

    /**
     * 解析允许的域名列表
     */
    private List<String> parseAllowedDomains(List<String> domains) {
        if (domains == null) return List.of();
        return domains;
    }

    /**
     * 记录校验警告
     */
    private void logWarnings(PlanIrValidator.ValidationResult result) {
        if (result.getWarnings() != null && !result.getWarnings().isEmpty()) {
            for (String warning : result.getWarnings()) {
                log.warn("Plan IR 校验警告: {}", warning);
            }
        }
    }

    /**
     * 字符串截断
     */
    private String truncate(String str, int maxLen) {
        if (str == null) return null;
        return str.length() <= maxLen ? str : str.substring(0, maxLen - 3) + "...";
    }

    /**
     * 简短 SHA-256（取前 16 位 hex）
     */
    private String sha256Short(String input) {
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
}
