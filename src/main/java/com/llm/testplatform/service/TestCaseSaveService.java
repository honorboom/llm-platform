package com.llm.testplatform.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.llm.testplatform.mapper.ChatMessageMapper;
import com.llm.testplatform.mapper.TestCaseMapper;
import com.llm.testplatform.model.ChatMessage;
import com.llm.testplatform.model.TestCase;
import com.llm.testplatform.dsl.DslValidator;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.*;

/**
 * 测试用例保存服务 - 从对话中的DSL保存为测试用例
 */
@Service
@Slf4j
@Transactional
public class TestCaseSaveService {

    private final TestCaseMapper testCaseMapper;
    private final ChatMessageMapper chatMessageMapper;
    private final DslValidator dslValidator;
    private final ObjectMapper objectMapper;

    public TestCaseSaveService(TestCaseMapper testCaseMapper,
                              ChatMessageMapper chatMessageMapper,
                              DslValidator dslValidator,
                              ObjectMapper objectMapper) {
        this.testCaseMapper = testCaseMapper;
        this.chatMessageMapper = chatMessageMapper;
        this.dslValidator = dslValidator;
        this.objectMapper = objectMapper;
    }

    /**
     * 从聊天消息中提取DSL并保存为测试用例
     * @param messageId 对话消息ID
     * @param projectId 项目ID
     * @param testCaseName 测试用例名称
     * @return 保存的测试用例
     */
    public TestCase extractAndSaveDslFromMessage(String messageId, String projectId, String testCaseName) throws Exception {
        Optional<ChatMessage> messageOpt = chatMessageMapper.findById(messageId);
        if (messageOpt.isEmpty()) {
            throw new Exception("消息不存在: " + messageId);
        }

        ChatMessage message = messageOpt.get();

        // 如果消息中已经有dslJson，直接使用
        if (message.getDslJson() != null && !message.getDslJson().isEmpty()) {
            return saveDslAsTestCase(projectId, testCaseName, message.getDslJson(), messageId);
        }

        // 否则从消息内容中提取DSL JSON
        String dslJson = extractDslFromText(message.getContent());
        if (dslJson == null || dslJson.isEmpty()) {
            throw new Exception("消息中找不到有效的 DSL JSON");
        }

        // 验证DSL
        dslValidator.parseDsl(dslJson);

        return saveDslAsTestCase(projectId, testCaseName, dslJson, messageId);
    }

    /**
     * 直接保存DSL为测试用例
     */
    public TestCase saveDslAsTestCase(String projectId, String testCaseName, String dslJson, String sourceMessageId) throws Exception {
        // 验证DSL
        dslValidator.parseDsl(dslJson);

        TestCase testCase = TestCase.builder()
                .id(UUID.randomUUID().toString())
                .projectId(projectId)
                .name(testCaseName)
                .description("从对话中保存的测试用例")
                .dslJson(dslJson)
                .version(1)
                .createdAt(LocalDateTime.now())
                .updatedAt(LocalDateTime.now())
                .build();

        testCaseMapper.insert(testCase);

        log.info("测试用例已保存: testCaseId={}, projectId={}, name={}, sourceMessageId={}",
                testCase.getId(), projectId, testCaseName, sourceMessageId);

        return testCase;
    }

    /**
     * 从对话消息文本中提取DSL JSON
     */
    public String extractDslFromText(String text) {
        if (text == null || text.isEmpty()) {
            return null;
        }

        // 查找第一个 { 到最后一个 }
        int startIndex = text.indexOf('{');
        if (startIndex == -1) {
            return null;
        }

        int endIndex = text.lastIndexOf('}');
        if (endIndex == -1 || endIndex <= startIndex) {
            return null;
        }

        String jsonStr = text.substring(startIndex, endIndex + 1);

        // 验证是否为有效的JSON
        try {
            objectMapper.readValue(jsonStr, Object.class);
            return jsonStr;
        } catch (Exception e) {
            log.debug("提取的文本不是有效的JSON: {}", e.getMessage());
            return null;
        }
    }

    /**
     * 查询消息中是否包含DSL
     */
    public boolean containsDsl(String messageContent) {
        return extractDslFromText(messageContent) != null;
    }

    /**
     * 从AI消息中自动检测并保存DSL
     * @param sessionId 会话ID
     * @param projectId 项目ID
     * @return 保存的测试用例列表
     */
    public List<TestCase> autoSaveDslFromSession(String sessionId, String projectId) throws Exception {
        List<TestCase> savedCases = new ArrayList<>();

        // 获取会话中的所有Assistant消息
        List<ChatMessage> messages = chatMessageMapper.findBySessionId(sessionId);

        int caseIndex = 1;
        for (ChatMessage msg : messages) {
            if ("assistant".equals(msg.getRole()) && msg.getContent() != null) {
                String dslJson = extractDslFromText(msg.getContent());
                if (dslJson != null) {
                    try {
                        String testCaseName = "自动保存用例_" + caseIndex++;
                        TestCase testCase = saveDslAsTestCase(projectId, testCaseName, dslJson, msg.getId());
                        savedCases.add(testCase);
                    } catch (Exception e) {
                        log.warn("保存DSL失败: messageId={}, error={}", msg.getId(), e.getMessage());
                    }
                }
            }
        }

        return savedCases;
    }
}
