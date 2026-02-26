package com.llm.testplatform.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.llm.testplatform.exception.ValidationException;
import com.llm.testplatform.llm.LlmProvider;
import com.llm.testplatform.dsl.DslValidator;
import com.llm.testplatform.dto.TestDsl;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * LLM 对话控制器
 */
@RestController
@RequestMapping("/api/llm")
@Slf4j
public class LlmController {

    private final LlmProvider llmProvider;
    private final DslValidator dslValidator;

    public LlmController(LlmProvider llmProvider, DslValidator dslValidator) {
        this.llmProvider = llmProvider;
        this.dslValidator = dslValidator;
    }

    /**
     * 根据测试意图生成 DSL
     */
    @PostMapping("/generate-dsl")
    public TestDsl generateDsl(@RequestBody GenerateDslRequest request) throws Exception {
        log.info("生成 DSL，意图: {}", request.getIntent());

        if (request.getIntent() == null || request.getIntent().trim().isEmpty()) {
            throw new ValidationException("意图不能为空");
        }

        try {
            // 调用 LLM Provider 生成 DSL（不需要项目信息）
            String dslJson = llmProvider.generateDsl(request.getIntent(), null, Arrays.asList());

            log.info("DSL 生成完成: {}", dslJson);

            // 解析 DSL
            TestDsl dsl = dslValidator.parseDsl(dslJson);

            // 基础安全校验（不依赖项目）
            List<String> defaultDomains = Arrays.asList(
                    "localhost", "127.0.0.1", "example.com"
            );
            dslValidator.validateDslSecurity(dsl, "http://localhost", defaultDomains);

            return dsl;
        } catch (ValidationException e) {
            throw e;
        } catch (Exception e) {
            log.error("生成 DSL 失败", e);
            throw new ValidationException("生成 DSL 失败: " + e.getMessage(), e);
        }
    }

    /**
     * 对话端点 - 返回纯文本回复
     */
    @PostMapping("/chat")
    public ChatResponse chat(@RequestBody ChatRequest request) throws Exception {
        log.info("======= 收到对话请求 =======");
        log.info("请求内容: {}", request.getIntent());

        if (request.getIntent() == null || request.getIntent().trim().isEmpty()) {
            log.warn("消息为空");
            throw new ValidationException("消息不能为空");
        }

        try {
            log.info("准备调用 LLM Provider 生成对话响应");

            // 构建详细的系统提示
            StringBuilder prompt = new StringBuilder();
            prompt.append("你是一个专业的测试自动化专家。\n");
            prompt.append("你的任务是帮助用户生成测试用例和编写测试脚本。\n\n");

            prompt.append("## 上下文信息：\n");
            prompt.append("- 最大上下文消息数: 10\n");
            prompt.append("- 最大 Token 限制: 4000 tokens\n");
            prompt.append("- 保留用于输出的 Token: 500 tokens\n\n");

            prompt.append("## 指导原则：\n");
            prompt.append("1. 记住之前的对话内容和决定\n");
            prompt.append("2. 确保生成的 DSL 与之前的讨论保持一致\n");
            prompt.append("3. 如果用户未明确指定，使用之前讨论的项目配置和测试模式\n");
            prompt.append("4. 在生成 DSL 时，参考之前的示例和模式\n\n");

            prompt.append("## 页面元素选择器规范：\n");
            prompt.append("当项目提供了页面快照信息时，你MUST优先使用这些预解析的选择器。\n");
            prompt.append("选择器优先级（从高到低）：\n");
            prompt.append("1. data-testid 属性 - 最稳定，用于测试专用标记\n");
            prompt.append("2. id 属性 - 通常唯一且稳定\n");
            prompt.append("3. name 属性 - 适用于表单元素\n");
            prompt.append("4. 文本内容匹配 - 用于按钮/链接等\n");
            prompt.append("5. CSS 选择器 - 最后手段，容易因页面变化而失效\n");
            prompt.append("避免使用 XPath，改用 CSS 选择器。\n\n");

            prompt.append("## DSL 生成规范：\n");
            prompt.append("生成的 DSL 必须是有效的 JSON 格式。\n");
            prompt.append("在 steps 中，每个步骤的 selector 字段应该：\n");
            prompt.append("- 使用项目提供的页面快照选择器\n");
            prompt.append("- 包含备用选择器（alternatives 数组）应对页面变化\n");
            prompt.append("- 包含清晰的步骤描述和预期结果\n");
            prompt.append("- 在可能的地方添加显式的等待和断言\n\n");

            prompt.append("## 测试最佳实践：\n");
            prompt.append("1. 添加适当的等待条件（等待元素可见、网络响应等）\n");
            prompt.append("2. 包含有意义的断言（验证结果、检查消息等）\n");
            prompt.append("3. 为失败场景添加错误处理\n");
            prompt.append("4. 使用清晰的步骤编号和说明\n");
            prompt.append("5. 参考项目提供的页面快照元素，确保选择器的有效性\n");

            String systemPrompt = prompt.toString();
            log.info("系统提示已更新（包含页面元素选择器规范）");

            String response = llmProvider.chatWithLlm(systemPrompt, request.getIntent());
            log.info("LLM 响应: {}", response);

            ChatResponse chatResponse = new ChatResponse();
            chatResponse.setContent(response);

            log.info("======= 对话请求处理完成 =======");
            return chatResponse;
        } catch (Exception e) {
            log.error("对话失败", e);
            throw new ValidationException("对话失败: " + e.getMessage(), e);
        }
    }

    /**
     * 对话请求 DTO
     */
    public static class GenerateDslRequest {
        private String intent;

        public String getIntent() {
            return intent;
        }

        public void setIntent(String intent) {
            this.intent = intent;
        }
    }

    /**
     * 对话请求 DTO
     */
    public static class ChatRequest {
        private String intent;

        public ChatRequest() {
        }

        public ChatRequest(String intent) {
            this.intent = intent;
        }

        public String getIntent() {
            return intent;
        }

        public void setIntent(String intent) {
            this.intent = intent;
        }
    }

    /**
     * 对话响应 DTO
     */
    public static class ChatResponse {
        private String content;

        public String getContent() {
            return content;
        }

        public void setContent(String content) {
            this.content = content;
        }
    }
}

