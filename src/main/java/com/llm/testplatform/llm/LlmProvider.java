package com.llm.testplatform.llm;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.llm.testplatform.exception.ValidationException;
import com.llm.testplatform.model.Project;
import com.llm.testplatform.dsl.DslValidator;
import lombok.extern.slf4j.Slf4j;
import okhttp3.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.*;

/**
 * LLM 提供者接口
 */
public interface LlmProvider {

    /**
     * 多模态内容块（支持文本和图片）
     */
    record ContentBlock(String type, String text, ImageSource imageSource) {
        record ImageSource(String type, String mediaType, String data) {}

        public static ContentBlock text(String text) {
            return new ContentBlock("text", text, null);
        }

        public static ContentBlock image(String base64Data, String mediaType) {
            return new ContentBlock("image", null, new ImageSource("base64", mediaType, base64Data));
        }
    }

    /**
     * 基于用户意图生成 DSL（旧接口，保留兼容）
     */
    String generateDsl(String intentText, Project project, List<String> dslExamples)
            throws Exception;

    /**
     * 对话方法（纯文本）
     */
    String chatWithLlm(String systemPrompt, String userMessage) throws Exception;

    /**
     * 对话方法（多模态：文本 + 图片）
     *
     * @param systemPrompt 系统提示
     * @param userMessage 用户消息文本
     * @param imageBlocks 图片内容块列表
     * @return LLM 回复文本
     */
    default String chatWithLlm(String systemPrompt, String userMessage,
                               List<ContentBlock> imageBlocks) throws Exception {
        return chatWithLlm(systemPrompt, userMessage);
    }

    /**
     * 通过 tool_use 生成 Plan IR（纯文本）
     *
     * @param systemPrompt 系统提示
     * @param userMessage 用户消息（含 elements 摘要和需求）
     * @param toolSchema Plan IR 的 JSON Schema（作为 tool input_schema）
     * @return LLM 通过 tool_use 输出的 Plan IR JSON 字符串
     */
    String generatePlanIrViaToolUse(String systemPrompt, String userMessage, String toolSchema) throws Exception;

    /**
     * 通过 tool_use 生成 Plan IR（多模态：文本 + 图片）
     *
     * @param systemPrompt 系统提示
     * @param userMessage 用户消息
     * @param imageBlocks 图片内容块列表
     * @param toolSchema Plan IR 的 JSON Schema
     * @return LLM 通过 tool_use 输出的 Plan IR JSON 字符串
     */
    default String generatePlanIrViaToolUse(String systemPrompt, String userMessage,
                                            List<ContentBlock> imageBlocks,
                                            String toolSchema) throws Exception {
        return generatePlanIrViaToolUse(systemPrompt, userMessage, toolSchema);
    }

    /**
     * 通过 tool_use 进行 Repair（修复 Plan IR）
     *
     * @param systemPrompt 系统提示
     * @param originalPlanIr 原始 Plan IR JSON
     * @param validationErrors 校验错误列表 JSON
     * @param toolSchema Plan IR 的 JSON Schema
     * @return 修复后的 Plan IR JSON 字符串
     */
    String repairPlanIrViaToolUse(String systemPrompt, String originalPlanIr,
                                   String validationErrors, String toolSchema) throws Exception;
}

/**
 * Anthropic Claude LLM 提供者实现
 *
 * 支持两种调用模式：
 * 1. 传统文本模式（chatWithLlm / generateDsl）
 * 2. tool_use 结构化输出模式（generatePlanIrViaToolUse / repairPlanIrViaToolUse）
 */
@Component
@Slf4j
class AnthropicLlmProvider implements LlmProvider {

    private static final String TOOL_NAME = "generate_test_plan";
    private static final String TOOL_DESCRIPTION = "根据页面元素和测试需求，生成结构化测试计划（Plan IR）";

    @Value("${llm.api-key:}")
    private String apiKey;

    @Value("${llm.base-url:https://api.anthropic.com}")
    private String baseUrl;

    @Value("${llm.model:claude-opus-4-6}")
    private String model;

    @Value("${llm.max-tokens:4096}")
    private int maxTokens;

    @Value("${llm.temperature:0.0}")
    private double temperature;

    private final OkHttpClient httpClient;
    private final ObjectMapper objectMapper;
    private final DslValidator dslValidator;

    public AnthropicLlmProvider(OkHttpClient httpClient, ObjectMapper objectMapper, DslValidator dslValidator) {
        this.httpClient = httpClient;
        this.objectMapper = objectMapper;
        this.dslValidator = dslValidator;
    }

    // ════════════════ 新接口：tool_use 结构化输出 ════════════════

    @Override
    public String generatePlanIrViaToolUse(String systemPrompt, String userMessage,
                                            String toolSchema) throws Exception {
        if (apiKey.isEmpty()) {
            throw new ValidationException("LLM API Key 未配置");
        }

        Map<String, Object> requestBody = buildToolUseRequest(systemPrompt, userMessage, toolSchema);
        String response = callApi(requestBody);
        return extractToolUseInput(response);
    }

    @Override
    public String generatePlanIrViaToolUse(String systemPrompt, String userMessage,
                                            List<ContentBlock> imageBlocks,
                                            String toolSchema) throws Exception {
        if (apiKey.isEmpty()) {
            throw new ValidationException("LLM API Key 未配置");
        }

        Map<String, Object> requestBody = buildToolUseRequest(systemPrompt, userMessage, imageBlocks, toolSchema);
        String response = callApi(requestBody);
        return extractToolUseInput(response);
    }

    @Override
    public String repairPlanIrViaToolUse(String systemPrompt, String originalPlanIr,
                                          String validationErrors, String toolSchema) throws Exception {
        if (apiKey.isEmpty()) {
            throw new ValidationException("LLM API Key 未配置");
        }

        String userMessage = buildRepairUserMessage(originalPlanIr, validationErrors);
        Map<String, Object> requestBody = buildToolUseRequest(systemPrompt, userMessage, toolSchema);
        String response = callApi(requestBody);
        return extractToolUseInput(response);
    }

    /**
     * 构建 tool_use 请求体（纯文本）
     */
    private Map<String, Object> buildToolUseRequest(String systemPrompt, String userMessage,
                                                      String toolSchemaJson) throws Exception {
        return buildToolUseRequest(systemPrompt, userMessage, null, toolSchemaJson);
    }

    /**
     * 构建 tool_use 请求体（支持多模态）
     */
    private Map<String, Object> buildToolUseRequest(String systemPrompt, String userMessage,
                                                      List<ContentBlock> imageBlocks,
                                                      String toolSchemaJson) throws Exception {
        // 解析 tool schema
        Object toolInputSchema = objectMapper.readValue(toolSchemaJson, Object.class);

        Map<String, Object> tool = new LinkedHashMap<>();
        tool.put("name", TOOL_NAME);
        tool.put("description", TOOL_DESCRIPTION);
        tool.put("input_schema", toolInputSchema);

        // 强制使用指定的 tool
        Map<String, Object> toolChoice = new LinkedHashMap<>();
        toolChoice.put("type", "tool");
        toolChoice.put("name", TOOL_NAME);

        // 构建消息 content（纯文本或多模态）
        Object messageContent = buildMessageContent(userMessage, imageBlocks);

        Map<String, Object> requestBody = new LinkedHashMap<>();
        requestBody.put("model", model);
        requestBody.put("max_tokens", maxTokens);
        requestBody.put("temperature", temperature);
        requestBody.put("system", systemPrompt);
        requestBody.put("messages", List.of(
                Map.of("role", "user", "content", messageContent)
        ));
        requestBody.put("tools", List.of(tool));
        requestBody.put("tool_choice", toolChoice);

        return requestBody;
    }

    /**
     * 从 API 响应中提取 tool_use 的 input（即 Plan IR JSON）
     */
    @SuppressWarnings("unchecked")
    private String extractToolUseInput(String response) throws Exception {
        Map<String, Object> respMap = objectMapper.readValue(response, Map.class);

        List<Map<String, Object>> content = (List<Map<String, Object>>) respMap.get("content");
        if (content == null || content.isEmpty()) {
            throw new ValidationException("E_LLM_EMPTY_RESPONSE: LLM 响应中无 content");
        }

        // 查找 tool_use 类型的 content block
        for (Map<String, Object> block : content) {
            if ("tool_use".equals(block.get("type"))) {
                Object input = block.get("input");
                if (input == null) {
                    throw new ValidationException("E_LLM_EMPTY_RESPONSE: tool_use block 中无 input");
                }
                // input 是一个 Map，序列化为 JSON 字符串返回
                String planIrJson = objectMapper.writeValueAsString(input);
                log.info("成功从 tool_use 提取 Plan IR: {} chars", planIrJson.length());
                return planIrJson;
            }
        }

        // 没找到 tool_use block — 可能 LLM 输出了普通文本
        String stopReason = (String) respMap.get("stop_reason");
        throw new ValidationException(
                "E_LLM_EMPTY_RESPONSE: LLM 未返回 tool_use 结果（stop_reason=" + stopReason + "）");
    }

    /**
     * 构建 repair 的用户消息
     */
    private String buildRepairUserMessage(String originalPlanIr, String validationErrors) {
        return "你之前生成的测试计划存在以下校验错误，请修复。\n\n" +
                "## 原始 Plan IR\n```json\n" + originalPlanIr + "\n```\n\n" +
                "## 校验错误列表\n```json\n" + validationErrors + "\n```\n\n" +
                "## 修复规则\n" +
                "1. 只修复列出的错误，不改变测试步骤的语义意图\n" +
                "2. 不添加新步骤，不删除现有步骤\n" +
                "3. 不改变步骤顺序\n" +
                "4. 通过 generate_test_plan 工具输出修复后的完整 Plan IR\n";
    }

    // ════════════════ 旧接口（保留兼容） ════════════════

    @Override
    public String generateDsl(String intentText, Project project, List<String> dslExamples)
            throws Exception {
        if (apiKey.isEmpty()) {
            throw new ValidationException("LLM API Key 未配置");
        }

        String systemPrompt = buildLegacySystemPrompt(project, dslExamples);
        String userPrompt = "请基于以下意图生成测试 DSL（必须是有效的 JSON）:\n\n" + intentText;

        Map<String, Object> requestBody = new LinkedHashMap<>();
        requestBody.put("model", model);
        requestBody.put("max_tokens", maxTokens);
        requestBody.put("system", systemPrompt);
        requestBody.put("messages", List.of(
                Map.of("role", "user", "content", userPrompt)
        ));

        String response = callApi(requestBody);
        return extractDslFromLegacyResponse(response);
    }

    @Override
    public String chatWithLlm(String systemPrompt, String userMessage) throws Exception {
        if (apiKey.isEmpty()) {
            throw new ValidationException("LLM API Key 未配置");
        }

        Map<String, Object> requestBody = new LinkedHashMap<>();
        requestBody.put("model", model);
        requestBody.put("max_tokens", maxTokens);
        requestBody.put("system", systemPrompt);
        requestBody.put("messages", List.of(
                Map.of("role", "user", "content", userMessage)
        ));

        String response = callApi(requestBody);
        return extractTextContent(response);
    }

    @Override
    public String chatWithLlm(String systemPrompt, String userMessage,
                               List<ContentBlock> imageBlocks) throws Exception {
        if (apiKey.isEmpty()) {
            throw new ValidationException("LLM API Key 未配置");
        }

        Object messageContent = buildMessageContent(userMessage, imageBlocks);

        Map<String, Object> requestBody = new LinkedHashMap<>();
        requestBody.put("model", model);
        requestBody.put("max_tokens", maxTokens);
        requestBody.put("system", systemPrompt);
        requestBody.put("messages", List.of(
                Map.of("role", "user", "content", messageContent)
        ));

        String response = callApi(requestBody);
        return extractTextContent(response);
    }

    // ════════════════ 多模态消息构建 ════════════════

    /**
     * 构建消息 content：如果有图片块则返回多模态 content 数组，否则返回纯文本字符串。
     *
     * Claude Vision API 格式：
     * "content": [
     *   {"type": "image", "source": {"type": "base64", "media_type": "image/png", "data": "..."}},
     *   {"type": "text", "text": "用户消息文本"}
     * ]
     */
    private Object buildMessageContent(String userMessage, List<ContentBlock> imageBlocks) {
        if (imageBlocks == null || imageBlocks.isEmpty()) {
            return userMessage;
        }

        List<Map<String, Object>> contentArray = new ArrayList<>();

        // 图片块放在前面，让 LLM 先"看"再"读"
        for (ContentBlock block : imageBlocks) {
            if ("image".equals(block.type()) && block.imageSource() != null) {
                Map<String, Object> imageBlock = new LinkedHashMap<>();
                imageBlock.put("type", "image");
                imageBlock.put("source", Map.of(
                        "type", block.imageSource().type(),
                        "media_type", block.imageSource().mediaType(),
                        "data", block.imageSource().data()
                ));
                contentArray.add(imageBlock);
            }
        }

        // 文本放在最后
        contentArray.add(Map.of("type", "text", "text", userMessage));

        log.info("构建多模态消息: {} 张图片 + 文本", contentArray.size() - 1);
        return contentArray;
    }

    // ════════════════ 通用 API 调用 ════════════════

    private String callApi(Map<String, Object> requestBody) throws IOException {
        String jsonBody = objectMapper.writeValueAsString(requestBody);

        String endpoint = baseUrl + "/v1/messages";
        log.info("调用 Anthropic API: endpoint={}, model={}", endpoint, model);

        Request request = new Request.Builder()
                .url(endpoint)
                .post(RequestBody.create(jsonBody, MediaType.get("application/json")))
                .addHeader("x-api-key", apiKey)
                .addHeader("anthropic-version", "2023-06-01")
                .build();

        try (Response response = httpClient.newCall(request).execute()) {
            if (!response.isSuccessful()) {
                String errorBody = response.body() != null ? response.body().string() : "No response body";
                log.error("API 错误响应: {} - {}", response.code(), errorBody);
                throw new ValidationException("LLM API 调用失败: " + response.code() + " " + errorBody);
            }

            String responseBody = response.body().string();
            log.debug("API 响应: {}", responseBody);
            return responseBody;
        }
    }

    // ════════════════ 响应解析工具 ════════════════

    @SuppressWarnings("unchecked")
    private String extractTextContent(String response) throws Exception {
        Map<String, Object> respMap = objectMapper.readValue(response, Map.class);
        List<Map<String, Object>> content = (List<Map<String, Object>>) respMap.get("content");

        if (content == null || content.isEmpty()) {
            throw new ValidationException("LLM 响应格式错误：未找到 content 数组");
        }

        for (Map<String, Object> block : content) {
            if ("text".equals(block.get("type"))) {
                String text = (String) block.get("text");
                if (text != null && !text.trim().isEmpty()) {
                    return text;
                }
            }
        }

        throw new ValidationException("LLM 响应内容为空");
    }

    private String extractDslFromLegacyResponse(String response) throws Exception {
        String content = extractTextContent(response);

        // 去除 markdown 包装
        String cleaned = content.trim();
        if (cleaned.startsWith("```")) {
            int firstNewline = cleaned.indexOf('\n');
            if (firstNewline > 0) cleaned = cleaned.substring(firstNewline + 1);
            if (cleaned.endsWith("```")) cleaned = cleaned.substring(0, cleaned.length() - 3);
            cleaned = cleaned.trim();
        }

        // 提取 JSON
        int jsonStart = cleaned.indexOf('{');
        int jsonEnd = cleaned.lastIndexOf('}');
        if (jsonStart < 0 || jsonEnd < 0 || jsonStart > jsonEnd) {
            throw new ValidationException("LLM 响应中未找到有效的 JSON");
        }

        String dslJson = cleaned.substring(jsonStart, jsonEnd + 1);
        dslValidator.validateDslJson(dslJson);
        return dslJson;
    }

    private String buildLegacySystemPrompt(Project project, List<String> dslExamples) {
        StringBuilder prompt = new StringBuilder();
        prompt.append("你是一个测试用例生成专家。\n");
        prompt.append("你的任务是根据用户描述，生成一个严格遵循 JSON Schema 的测试 DSL。\n\n");
        prompt.append("## 约束条件：\n");
        prompt.append("1. 必须输出仅有一个 JSON 对象\n");
        prompt.append("2. 所有 URL 必须是相对路径或属于: ").append(project.getAllowedDomains()).append("\n\n");

        prompt.append("## 示例：\n");
        for (String example : dslExamples) {
            prompt.append(example).append("\n\n");
        }

        return prompt.toString();
    }
}
