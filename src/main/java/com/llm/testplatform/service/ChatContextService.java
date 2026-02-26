package com.llm.testplatform.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.llm.testplatform.llm.LlmProvider;
import com.llm.testplatform.mapper.ChatSessionMapper;
import com.llm.testplatform.mapper.ChatMessageMapper;
import com.llm.testplatform.mapper.PageSnapshotMapper;
import com.llm.testplatform.mapper.ProjectMapper;
import com.llm.testplatform.model.ChatMessage;
import com.llm.testplatform.model.ChatSession;
import com.llm.testplatform.model.PageSnapshot;
import com.llm.testplatform.model.Project;
import com.llm.testplatform.dsl.DslValidator;
import com.llm.testplatform.model.TestCase;
import com.llm.testplatform.util.ScreenshotEncoder;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 对话上下文记忆服务
 *
 * Claude API 限制：
 * - 最大 200,000 tokens（约 150,000 汉字）
 * - 建议保留 20% 用于输出（40,000 tokens）
 * - 实际可用于历史的 token：160,000
 */
@Service
@Slf4j
@Transactional
public class ChatContextService {

    // Token 相关常量
    private static final int MAX_TOKENS = 200000; // Claude API 最大 token 限制
    private static final int RESERVED_TOKENS = 40000; // 保留用于输出的 token
    private static final int MAX_HISTORY_TOKENS = MAX_TOKENS - RESERVED_TOKENS; // 160,000
    private static final int CONTEXT_WINDOW_SIZE = 20; // 保留的消息条数（防止 token 计算有误）

    @Value("${llm.model:claude-opus-4-6}")
    private String model;

    private final LlmProvider llmProvider;
    private final ChatService chatService;
    private final ChatSessionMapper chatSessionMapper;
    private final ChatMessageMapper chatMessageMapper;
    private final ObjectMapper objectMapper;
    private final PageAnalysisService pageAnalysisService;
    private final PageContextService pageContextService;
    private final ProjectMapper projectMapper;
    private final PageSnapshotMapper pageSnapshotMapper;
    private final DslValidator dslValidator;
    private final TestCaseSaveService testCaseSaveService;

    public ChatContextService(LlmProvider llmProvider, ChatService chatService,
                            ChatSessionMapper chatSessionMapper, ChatMessageMapper chatMessageMapper,
                            ObjectMapper objectMapper, PageAnalysisService pageAnalysisService,
                            PageContextService pageContextService, ProjectMapper projectMapper,
                            PageSnapshotMapper pageSnapshotMapper, DslValidator dslValidator,
                            TestCaseSaveService testCaseSaveService) {
        this.llmProvider = llmProvider;
        this.chatService = chatService;
        this.chatSessionMapper = chatSessionMapper;
        this.chatMessageMapper = chatMessageMapper;
        this.objectMapper = objectMapper;
        this.pageAnalysisService = pageAnalysisService;
        this.pageContextService = pageContextService;
        this.projectMapper = projectMapper;
        this.pageSnapshotMapper = pageSnapshotMapper;
        this.dslValidator = dslValidator;
        this.testCaseSaveService = testCaseSaveService;
    }

    /**
     * 发送消息并获取 AI 回复（支持上下文记忆 + 页面分析 + 用户选定快照）
     */
    public Map<String, Object> sendMessage(String sessionId, String userMessage, String testUrl, List<String> snapshotIds) throws Exception {
        // 1. 获取会话信息
        Optional<ChatSession> sessionOpt = chatSessionMapper.findById(sessionId);
        if (!sessionOpt.isPresent()) {
            throw new Exception("会话不存在: " + sessionId);
        }

        ChatSession session = sessionOpt.get();

        // 2. 自动检测并分析URL
        List<String> detectedUrls = detectUrlsInMessage(userMessage);
        for (String url : detectedUrls) {
            try {
                pageAnalysisService.analyzePage(session.getProjectId(), url, sessionId);
                log.info("自动分析页面: url={}", url);
            } catch (Exception e) {
                log.warn("页面分析失败: url={}, error={}", url, e.getMessage());
            }
        }

        // 3. 构建带上下文的对话历史
        List<ChatMessage> contextMessages = buildContextMessages(sessionId);

        // 4. 收集用户选定快照的截图（用于多模态 LLM 调用）
        List<LlmProvider.ContentBlock> imageBlocks = new ArrayList<>();
        if (snapshotIds != null && !snapshotIds.isEmpty()) {
            for (String snapshotId : snapshotIds) {
                Optional<PageSnapshot> snapshotOpt = pageSnapshotMapper.findById(snapshotId);
                if (snapshotOpt.isPresent() && snapshotOpt.get().getScreenshotPath() != null) {
                    String base64 = ScreenshotEncoder.encodeScreenshot(snapshotOpt.get().getScreenshotPath());
                    if (base64 != null) {
                        String mediaType = ScreenshotEncoder.getMediaType(snapshotOpt.get().getScreenshotPath());
                        imageBlocks.add(LlmProvider.ContentBlock.image(base64, mediaType));
                        log.info("已添加快照截图到 LLM 请求: snapshotId={}", snapshotId);
                    }
                }
            }
        }

        // 5. 调用 LLM 生成回复（有截图用多模态，无截图用纯文本）
        String systemPrompt = buildSystemPrompt(session, sessionId, testUrl, snapshotIds);
        String response;
        if (!imageBlocks.isEmpty()) {
            response = llmProvider.chatWithLlm(systemPrompt, userMessage, imageBlocks);
        } else {
            response = llmProvider.chatWithLlm(systemPrompt, userMessage);
        }

        // 5. 保存用户消息和 AI 回复（自动提取 DSL）
        chatService.addMessage(sessionId, "user", userMessage, null, null, null);
        String extractedDsl = extractDslJsonFromResponse(response);
        ChatMessage assistantMessage = chatService.addMessage(sessionId, "assistant", response, extractedDsl, null, null);
        if (extractedDsl != null) {
            log.info("从 LLM 回复中自动提取到 DSL: sessionId={}, messageId={}", sessionId, assistantMessage.getId());
        }

        // 5.1 如果提取到 DSL，自动保存到 test_cases 表
        String savedTestCaseId = null;
        String savedTestCaseName = null;
        if (extractedDsl != null) {
            try {
                String dslName = extractDslName(extractedDsl);
                savedTestCaseName = dslName != null ? dslName : "自动保存用例_" + System.currentTimeMillis();

                TestCase savedTestCase = testCaseSaveService.saveDslAsTestCase(
                        session.getProjectId(), savedTestCaseName, extractedDsl, assistantMessage.getId());
                savedTestCaseId = savedTestCase.getId();

                // 更新消息的 testcaseId 关联
                chatMessageMapper.updateTestcaseId(assistantMessage.getId(), savedTestCaseId);

                log.info("DSL 已自动保存为测试用例: testCaseId={}, name={}, messageId={}",
                        savedTestCaseId, savedTestCaseName, assistantMessage.getId());
            } catch (Exception e) {
                log.warn("自动保存 DSL 到测试用例失败（不影响消息保存）: messageId={}, error={}",
                        assistantMessage.getId(), e.getMessage());
            }
        }

        // 6. 检查历史记录是否过长，如果超过限制则清理
        pruneOldMessages(sessionId);

        Map<String, Object> result = new HashMap<>();
        result.put("sessionId", sessionId);
        result.put("response", response);
        result.put("messageId", assistantMessage.getId());
        result.put("contextSize", contextMessages.size());
        result.put("maxContextSize", CONTEXT_WINDOW_SIZE);
        if (extractedDsl != null) {
            result.put("dslJson", extractedDsl);
        }
        if (savedTestCaseId != null) {
            result.put("testCaseId", savedTestCaseId);
            result.put("testCaseName", savedTestCaseName);
        }

        // 添加页面上下文信息
        Map<String, Object> pageContext = pageContextService.getSessionPageContext(sessionId);
        result.put("pageContext", pageContext);

        log.info("消息处理完成: sessionId={}, contextSize={}, pageCount={}",
                sessionId, contextMessages.size(), pageContext.get("pageCount"));
        return result;
    }

    /**
     * 构建上下文消息（考虑 token 限制）
     */
    private List<ChatMessage> buildContextMessages(String sessionId) {
        List<ChatMessage> allMessages = chatMessageMapper.findBySessionId(sessionId);

        // 如果消息不超过上下文窗口大小，直接返回
        if (allMessages.size() <= CONTEXT_WINDOW_SIZE) {
            return allMessages;
        }

        // 否则返回最近的 N 条消息
        List<ChatMessage> contextMessages = new ArrayList<>();
        int startIndex = Math.max(0, allMessages.size() - CONTEXT_WINDOW_SIZE);
        for (int i = startIndex; i < allMessages.size(); i++) {
            contextMessages.add(allMessages.get(i));
        }

        log.debug("上下文消息数: {}/{}", contextMessages.size(), allMessages.size());
        return contextMessages;
    }

    /**
     * 构建系统提示（包含项目 URL 信息 + 用户选择的测试 URL + 上下文窗口大小的说明 + 页面信息 + 用户选定的快照）
     */
    private String buildSystemPrompt(ChatSession session, String sessionId, String testUrl, List<String> snapshotIds) {
        StringBuilder prompt = new StringBuilder();
        prompt.append("你是一个专业的测试自动化专家。\n");
        prompt.append("你的任务是帮助用户生成测试用例和编写测试脚本。\n\n");

        prompt.append("## 上下文信息：\n");
        prompt.append("- 项目 ID: ").append(session.getProjectId()).append("\n");
        prompt.append("- 会话标题: ").append(session.getTitle()).append("\n");

        // 新增：获取项目 URL 信息
        try {
            Optional<Project> projectOpt = projectMapper.findById(session.getProjectId());
            if (projectOpt.isPresent()) {
                Project project = projectOpt.get();

                // 添加项目 Base URL
                if (project.getBaseUrl() != null && !project.getBaseUrl().isEmpty()) {
                    prompt.append("- 项目 Base URL: ").append(project.getBaseUrl()).append("\n");
                }

                // 添加用户选择的测试 URL
                if (testUrl != null && !testUrl.isEmpty()) {
                    prompt.append("- 当前测试 URL: ").append(testUrl).append("\n");
                }

                // 添加允许的域名
                if (project.getAllowedDomains() != null && !project.getAllowedDomains().isEmpty()) {
                    prompt.append("- 允许的域名: ");
                    prompt.append(String.join(", ", project.getAllowedDomains())).append("\n");
                }
            }
        } catch (Exception e) {
            log.debug("获取项目信息失败", e);
        }

        prompt.append("- 最大上下文消息数: ").append(CONTEXT_WINDOW_SIZE).append("\n");
        prompt.append("- 最大 Token 限制: ").append(MAX_TOKENS).append(" tokens\n");
        prompt.append("- 保留用于输出的 Token: ").append(RESERVED_TOKENS).append(" tokens\n\n");

        prompt.append("## DSL 输出规范：\n");
        prompt.append("当用户要求生成测试用例、测试脚本或 DSL 时，必须遵循以下规范：\n");
        prompt.append("1. 输出格式：在回复中包含一个 ```json 代码块，内容为严格的 JSON 对象\n");
        prompt.append("2. 顶层必需字段：\"id\"（唯一标识如 tc-001）、\"dsl_version\": \"1.0\"、\"name\"、\"steps\" 数组\n");
        prompt.append("3. 步骤字段：每个 step 必须包含 \"id\"（如 s1、s2）和 \"type\"，参数放在 \"parameters\" 对象中\n");
        prompt.append("4. 所有 URL 必须是相对路径（/开头）或属于允许的域名\n");
        prompt.append("5. 选择器格式必须为以下之一（按优先级排列）：\n");
        prompt.append("   - data-testid=xxx （推荐，最稳定）\n");
        prompt.append("   - id=xxx           （通过 ID 定位）\n");
        prompt.append("   - name=xxx         （通过 name 属性定位）\n");
        prompt.append("   - css=css_selector （CSS 选择器）\n");
        prompt.append("   - text_exact=xxx   （精确文本匹配，推荐用于按钮/链接）\n");
        prompt.append("   - text=xxx         （文本子串匹配，容易匹配多个元素，慎用）\n");
        prompt.append("6. 选择器优先级：data-testid > id > name > css selector > text_exact > text\n");
        prompt.append("7. 如果用户提供了页面快照信息，必须直接使用其中的选择器\n");
        prompt.append("8. 重要：避免使用 text= 匹配短文本或常见文本，优先使用 id=、css= 等唯一性更好的选择器；如需文本匹配请用 text_exact=\n\n");

        prompt.append("## ⚠️ 严禁编造字段（极其重要）\n");
        prompt.append("- 绝对不允许编造 element_ref（如 el-xxx、el_xxx 等）。element_ref 只能在用户提供了页面快照且快照中包含 element_ref 数据时使用\n");
        prompt.append("- 绝对不允许编造 snapshot_ref（如 snap-xxx 等）。snapshot_ref 只能引用真实存在的快照 ID\n");
        prompt.append("- 如果没有页面快照数据，所有元素定位必须且只能使用 selector（如 css=、text_exact= 等）\n");
        prompt.append("- 不允许在 step 中使用 target 对象结构。所有参数必须放在 parameters 对象中\n");
        prompt.append("- 不允许使用 action 字段代替 type 字段。step 的操作类型字段名是 type（如 \"type\": \"ui.click\"）\n");
        prompt.append("- 违反以上规则会导致执行引擎无法定位元素，测试直接失败\n\n");

        prompt.append("## DSL 步骤类型（step.type 可选值）：\n");
        prompt.append("- ui.goto: 导航到 URL，parameters: {\"url\": \"/path\"}\n");
        prompt.append("- ui.click: 点击元素，parameters: {\"selector\": \"css=xxx\"}\n");
        prompt.append("- ui.fill: 填充输入框，parameters: {\"selector\": \"css=xxx\", \"value\": \"文本\"}\n");
        prompt.append("- ui.select: 下拉选择，parameters: {\"selector\": \"css=xxx\", \"value\": \"选项\"}\n");
        prompt.append("- ui.expect_visible: 期望元素可见，parameters: {\"selector\": \"css=xxx\"}\n");
        prompt.append("- ui.expect_text: 期望看到文本，parameters: {\"text\": \"xxx\"}\n");
        prompt.append("- ui.hover: 悬停元素，parameters: {\"selector\": \"css=xxx\"}\n");
        prompt.append("- ui.press: 按键操作，parameters: {\"key\": \"Enter\"}\n");
        prompt.append("- ui.wait_for: 等待元素，parameters: {\"selector\": \"css=xxx\"}\n");
        prompt.append("- net.expect_request: 期望捕获网络请求\n");
        prompt.append("- api.request: 发送 API 请求\n\n");

        prompt.append("## DSL 示例：\n");
        prompt.append("```json\n");
        prompt.append("{\n");
        prompt.append("  \"id\": \"tc-login-001\",\n");
        prompt.append("  \"dsl_version\": \"1.0\",\n");
        prompt.append("  \"name\": \"登录测试\",\n");
        prompt.append("  \"description\": \"验证用户登录功能\",\n");
        prompt.append("  \"steps\": [\n");
        prompt.append("    {\"id\": \"s1\", \"index\": 1, \"type\": \"ui.goto\", \"description\": \"打开登录页\", \"parameters\": {\"url\": \"/login\"}},\n");
        prompt.append("    {\"id\": \"s2\", \"index\": 2, \"type\": \"ui.fill\", \"description\": \"输入用户名\", \"parameters\": {\"selector\": \"css=input[name=username]\", \"value\": \"testuser\"}},\n");
        prompt.append("    {\"id\": \"s3\", \"index\": 3, \"type\": \"ui.fill\", \"description\": \"输入密码\", \"parameters\": {\"selector\": \"css=input[name=password]\", \"value\": \"{{password}}\"}},\n");
        prompt.append("    {\"id\": \"s4\", \"index\": 4, \"type\": \"ui.click\", \"description\": \"点击登录按钮\", \"parameters\": {\"selector\": \"css=button[type=submit]\"}},\n");
        prompt.append("    {\"id\": \"s5\", \"index\": 5, \"type\": \"ui.expect_visible\", \"description\": \"验证进入仪表盘\", \"parameters\": {\"selector\": \"css=.dashboard\"}}\n");
        prompt.append("  ]\n");
        prompt.append("}\n");
        prompt.append("```\n\n");

        prompt.append("## 对话指导原则：\n");
        prompt.append("1. 记住之前的对话内容和决定\n");
        prompt.append("2. 确保生成的 DSL 与之前的讨论保持一致\n");
        prompt.append("3. 如果用户未明确指定，使用之前讨论的项目配置和测试模式\n");
        prompt.append("4. 在生成 DSL 时，参考已分析的页面快照中的实际选择器\n");
        prompt.append("5. 针对项目的 Base URL 和用户选择的测试 URL 进行测试和分析\n");
        prompt.append("6. 敏感信息（密码、token）使用 {{key}} 模板引用\n");
        prompt.append("7. 当用户要求生成测试用例时，回复中必须包含 ```json 代码块的 DSL JSON，可以附带简要说明\n\n");

        // 新增：页面上下文
        try {
            @SuppressWarnings("unchecked")
            List<java.util.Map<String, Object>> pages = (List<java.util.Map<String, Object>>)
                    pageContextService.getSessionPageContext(sessionId).get("pages");

            if (pages != null && !pages.isEmpty()) {
                prompt.append("## 已分析的页面信息\n");
                prompt.append("你已获得以下页面的详细信息。可以直接使用这些选择器（selector）生成测试脚本：\n");

                for (java.util.Map<String, Object> page : pages) {
                    prompt.append("\n### ").append(page.get("title")).append("\n");
                    prompt.append("URL: ").append(page.get("url")).append("\n");

                    @SuppressWarnings("unchecked")
                    List<java.util.Map<String, Object>> elements = (List<java.util.Map<String, Object>>) page.get("elements");
                    if (elements != null && !elements.isEmpty()) {
                        prompt.append("**可用元素：**\n");
                        for (java.util.Map<String, Object> elem : elements) {
                            String label = (String) elem.get("label");
                            String selector = (String) elem.get("selector");
                            String type = (String) elem.get("type");
                            prompt.append("- ").append(label != null ? label : type).append(": `")
                                    .append(selector).append("` (").append(type).append(")\n");
                        }
                    }
                }
                prompt.append("\n");
            }
        } catch (Exception e) {
            log.debug("添加页面上下文失败", e);
        }

        // 新增：注入用户选定的快照数据
        if (snapshotIds != null && !snapshotIds.isEmpty()) {
            try {
                // 收集已有的会话快照URL，避免重复
                Set<String> existingUrls = new HashSet<>();
                try {
                    @SuppressWarnings("unchecked")
                    List<Map<String, Object>> sessionPages = (List<Map<String, Object>>)
                            pageContextService.getSessionPageContext(sessionId).get("pages");
                    if (sessionPages != null) {
                        for (Map<String, Object> p : sessionPages) {
                            existingUrls.add((String) p.get("url"));
                        }
                    }
                } catch (Exception ignored) {}

                prompt.append("## 用户选定的页面快照\n");
                prompt.append("以下是用户主动选择的页面快照数据，请优先使用这些页面的元素和选择器来生成测试用例 DSL：\n");

                for (String snapshotId : snapshotIds) {
                    Optional<PageSnapshot> snapshotOpt = pageSnapshotMapper.findById(snapshotId);
                    if (!snapshotOpt.isPresent()) continue;

                    PageSnapshot snapshot = snapshotOpt.get();

                    // 跳过已在会话上下文中的快照
                    if (existingUrls.contains(snapshot.getUrl())) continue;

                    prompt.append("\n### ").append(snapshot.getTitle() != null ? snapshot.getTitle() : "未命名页面").append("\n");
                    prompt.append("URL: ").append(snapshot.getUrl()).append("\n");
                    prompt.append("快照ID: ").append(snapshot.getId()).append("\n");

                    // 解析交互元素
                    if (snapshot.getInteractiveElements() != null && !snapshot.getInteractiveElements().isEmpty()) {
                        try {
                            @SuppressWarnings("unchecked")
                            List<Map<String, Object>> elements = objectMapper.readValue(
                                    snapshot.getInteractiveElements(),
                                    objectMapper.getTypeFactory().constructCollectionType(List.class, Map.class));

                            if (!elements.isEmpty()) {
                                prompt.append("**可用元素：**\n");
                                for (Map<String, Object> elem : elements) {
                                    String label = (String) elem.get("label");
                                    String selector = (String) elem.get("selector");
                                    String type = (String) elem.get("type");
                                    Boolean visible = (Boolean) elem.get("visible");
                                    if (visible != null && !visible) continue; // 跳过不可见元素
                                    prompt.append("- ").append(label != null ? label : (type != null ? type : "元素"))
                                            .append(": `").append(selector).append("` (").append(type).append(")\n");
                                }
                            }
                        } catch (Exception e) {
                            log.debug("解析快照交互元素失败: snapshotId={}", snapshotId, e);
                        }
                    }

                    // 解析表单
                    if (snapshot.getForms() != null && !snapshot.getForms().isEmpty()) {
                        try {
                            @SuppressWarnings("unchecked")
                            List<Map<String, Object>> forms = objectMapper.readValue(
                                    snapshot.getForms(),
                                    objectMapper.getTypeFactory().constructCollectionType(List.class, Map.class));

                            if (!forms.isEmpty()) {
                                prompt.append("**表单：**\n");
                                for (Map<String, Object> form : forms) {
                                    String name = (String) form.get("name");
                                    String selector = (String) form.get("selector");
                                    prompt.append("- ").append(name != null ? name : "表单")
                                            .append(": `").append(selector).append("`\n");
                                }
                            }
                        } catch (Exception e) {
                            log.debug("解析快照表单失败: snapshotId={}", snapshotId, e);
                        }
                    }

                    // 添加AI分析描述（如果有）
                    if (snapshot.getDescription() != null && !snapshot.getDescription().isEmpty()) {
                        prompt.append("**页面分析：**\n").append(snapshot.getDescription()).append("\n");
                    }
                }
                prompt.append("\n");

                log.info("已注入 {} 个用户选定的快照到系统提示", snapshotIds.size());
            } catch (Exception e) {
                log.warn("注入用户选定快照失败", e);
            }

            // 视觉分析指导（当有截图时）
            prompt.append("## 视觉信息\n");
            prompt.append("本次请求附带了页面截图，请结合截图中的视觉信息（布局、样式、文字内容）");
            prompt.append("和元素数据来生成更准确的测试用例。\n");
            prompt.append("截图中的元素位置和文字可以帮助你验证选择器的正确性。\n\n");
        }

        // 注入 Playwright 执行稳定性规则
        String stabilityRules = loadStabilityRules("/prompts/stability_rules_chat.txt");
        if (stabilityRules != null) {
            prompt.append("\n").append(stabilityRules).append("\n");
        }

        return prompt.toString();
    }

    /**
     * 清理过期的消息（当消息数超过上下文窗口时）
     */
    private void pruneOldMessages(String sessionId) {
        int totalMessages = chatMessageMapper.countBySessionId(sessionId);

        // 如果消息数超过限制，删除最早的消息
        if (totalMessages > CONTEXT_WINDOW_SIZE * 2) { // 允许的最大消息数是窗口大小的 2 倍
            List<ChatMessage> allMessages = chatMessageMapper.findBySessionId(sessionId);

            // 保留最近 CONTEXT_WINDOW_SIZE * 1.5 条消息
            int toDeleteCount = (int) (totalMessages - CONTEXT_WINDOW_SIZE * 1.5);
            for (int i = 0; i < toDeleteCount && i < allMessages.size(); i++) {
                chatMessageMapper.deleteById(allMessages.get(i).getId());
            }

            log.info("清理过期消息: sessionId={}, 删除数={}, 保留数={}",
                    sessionId, toDeleteCount, totalMessages - toDeleteCount);
        }
    }

    /**
     * 获取会话的上下文信息
     */
    public Map<String, Object> getContextInfo(String sessionId) {
        List<ChatMessage> messages = chatMessageMapper.findBySessionId(sessionId);
        int tokenCount = estimateTokenCount(messages);

        Map<String, Object> info = new HashMap<>();
        info.put("sessionId", sessionId);
        info.put("messageCount", messages.size());
        info.put("estimatedTokens", tokenCount);
        info.put("maxTokens", MAX_TOKENS);
        info.put("remainingTokens", MAX_TOKENS - tokenCount);
        info.put("contextWindowSize", CONTEXT_WINDOW_SIZE);
        info.put("tokenUsagePercent", String.format("%.2f%%", (tokenCount * 100.0 / MAX_TOKENS)));

        return info;
    }

    /**
     * 估计 Token 使用数量
     * 规则：1 个汉字 ≈ 0.5-0.7 个 token，1 个英文单词 ≈ 1-1.5 个 token
     */
    private int estimateTokenCount(List<ChatMessage> messages) {
        int totalTokens = 0;

        for (ChatMessage msg : messages) {
            String content = msg.getContent();
            int chineseChars = content.replaceAll("[^\u4e00-\u9fa5]", "").length();
            int englishWords = content.split("\\s+").length;

            // 估算：汉字按 0.6 token，英文按 1.3 token 计算
            totalTokens += (int) (chineseChars * 0.6 + englishWords * 1.3);
        }

        return totalTokens;
    }

    /**
     * 清空会话（保留会话，但删除所有消息）
     */
    public void clearSessionMessages(String sessionId) {
        chatMessageMapper.deleteBySessionId(sessionId);

        // 更新会话信息
        Optional<ChatSession> sessionOpt = chatSessionMapper.findById(sessionId);
        if (sessionOpt.isPresent()) {
            ChatSession session = sessionOpt.get();
            session.setMessageCount(0);
            chatSessionMapper.update(session);
            log.info("清空会话消息: sessionId={}", sessionId);
        }
    }

    /**
     * 检测消息中的URL
     */
    private List<String> detectUrlsInMessage(String message) {
        Pattern urlPattern = Pattern.compile(
            "https?://[^\\s)]+|www\\.[^\\s)]+"
        );
        Matcher matcher = urlPattern.matcher(message);
        List<String> urls = new ArrayList<>();
        while (matcher.find()) {
            urls.add(matcher.group());
        }
        return urls;
    }

    /**
     * 从 LLM 回复文本中提取 DSL JSON
     * 查找 ```json ... ``` 代码块或独立的 JSON 对象，验证包含 steps 字段
     */
    private String extractDslJsonFromResponse(String responseText) {
        if (responseText == null || responseText.isEmpty()) {
            return null;
        }

        try {
            // 策略 1：匹配 ```json ... ``` 代码块
            Pattern codeBlockPattern = Pattern.compile("```(?:json)?\\s*(\\{[\\s\\S]*?\\})\\s*```");
            Matcher codeBlockMatcher = codeBlockPattern.matcher(responseText);
            if (codeBlockMatcher.find()) {
                String candidate = codeBlockMatcher.group(1);
                if (isValidDslJson(candidate)) {
                    return candidate;
                }
            }

            // 策略 2：匹配独立的 JSON 对象（从第一个 { 到最后一个 }）
            int startIndex = responseText.indexOf('{');
            int endIndex = responseText.lastIndexOf('}');
            if (startIndex >= 0 && endIndex > startIndex) {
                String candidate = responseText.substring(startIndex, endIndex + 1);
                if (isValidDslJson(candidate)) {
                    return candidate;
                }
            }
        } catch (Exception e) {
            log.debug("从 LLM 回复中提取 DSL 失败: {}", e.getMessage());
        }

        return null;
    }

    /**
     * 验证 JSON 字符串是否为有效的 DSL（包含 steps 字段）
     */
    @SuppressWarnings("unchecked")
    private boolean isValidDslJson(String json) {
        try {
            Map<String, Object> map = objectMapper.readValue(json, Map.class);
            // DSL 必须包含 steps 字段
            if (map.containsKey("steps")) {
                Object steps = map.get("steps");
                if (steps instanceof List && !((List<?>) steps).isEmpty()) {
                    return true;
                }
            }
        } catch (Exception e) {
            // 不是有效 JSON
        }
        return false;
    }

    /**
     * 从 DSL JSON 中提取测试用例名称（name 字段）
     */
    /**
     * 从 classpath 加载稳定性规则 prompt 文件
     */
    private String loadStabilityRules(String resourcePath) {
        try (java.io.InputStream is = getClass().getResourceAsStream(resourcePath)) {
            if (is == null) {
                log.warn("稳定性规则文件未找到: {}", resourcePath);
                return null;
            }
            return new String(is.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        } catch (Exception e) {
            log.warn("加载稳定性规则文件失败: {}, error={}", resourcePath, e.getMessage());
            return null;
        }
    }

    @SuppressWarnings("unchecked")
    private String extractDslName(String dslJson) {
        try {
            Map<String, Object> map = objectMapper.readValue(dslJson, Map.class);
            Object name = map.get("name");
            if (name instanceof String && !((String) name).isEmpty()) {
                return (String) name;
            }
        } catch (Exception e) {
            log.debug("从 DSL 中提取名称失败: {}", e.getMessage());
        }
        return null;
    }
}
