package com.llm.testplatform.service;

import com.llm.testplatform.mapper.ChatSessionMapper;
import com.llm.testplatform.mapper.ChatMessageMapper;
import com.llm.testplatform.model.ChatSession;
import com.llm.testplatform.model.ChatMessage;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * 对话服务
 */
@Service
@Slf4j
@Transactional
public class ChatService {

    private final ChatSessionMapper chatSessionMapper;
    private final ChatMessageMapper chatMessageMapper;

    public ChatService(ChatSessionMapper chatSessionMapper, ChatMessageMapper chatMessageMapper) {
        this.chatSessionMapper = chatSessionMapper;
        this.chatMessageMapper = chatMessageMapper;
    }

    /**
     * 创建新的对话会话
     */
    public ChatSession createSession(String projectId, String title, String description) {
        ChatSession session = ChatSession.builder()
                .id(UUID.randomUUID().toString())
                .projectId(projectId)
                .title(title != null ? title : "新对话")
                .description(description)
                .messageCount(0)
                .lastMessageAt(LocalDateTime.now())
                .createdAt(LocalDateTime.now())
                .updatedAt(LocalDateTime.now())
                .build();

        chatSessionMapper.insert(session);
        log.info("对话会话已创建: sessionId={}, projectId={}", session.getId(), projectId);
        return session;
    }

    /**
     * 获取会话详情
     */
    public Optional<ChatSession> getSessionById(String sessionId) {
        return chatSessionMapper.findById(sessionId);
    }

    /**
     * 获取项目的所有会话
     */
    public List<ChatSession> getSessionsByProjectId(String projectId) {
        return chatSessionMapper.findByProjectId(projectId);
    }

    /**
     * 获取所有会话
     */
    public List<ChatSession> getAllSessions() {
        return chatSessionMapper.findAll();
    }

    /**
     * 删除会话（级联删除所有消息）
     */
    public void deleteSession(String sessionId) {
        // 先删除所有消息
        chatMessageMapper.deleteBySessionId(sessionId);
        // 再删除会话
        chatSessionMapper.deleteById(sessionId);
        log.info("对话会话已删除: sessionId={}", sessionId);
    }

    /**
     * 添加消息到会话
     */
    public ChatMessage addMessage(String sessionId, String role, String content, String dslJson, String runId, String testcaseId) {
        ChatMessage message = ChatMessage.builder()
                .id(UUID.randomUUID().toString())
                .sessionId(sessionId)
                .role(role)
                .content(content)
                .dslJson(dslJson)
                .runId(runId)
                .testcaseId(testcaseId)
                .createdAt(LocalDateTime.now())
                .build();

        chatMessageMapper.insert(message);

        // 更新会话的消息计数和最后消息时间
        updateSessionStats(sessionId);

        log.info("消息已添加: sessionId={}, messageId={}", sessionId, message.getId());
        return message;
    }

    /**
     * 获取会话的所有消息
     */
    public List<ChatMessage> getMessagesBySessionId(String sessionId) {
        return chatMessageMapper.findBySessionId(sessionId);
    }

    /**
     * 删除单条消息
     */
    public void deleteMessage(String messageId) {
        chatMessageMapper.deleteById(messageId);
        log.info("消息已删除: messageId={}", messageId);
    }

    /**
     * 更新会话统计信息
     */
    private void updateSessionStats(String sessionId) {
        Optional<ChatSession> sessionOpt = chatSessionMapper.findById(sessionId);
        if (sessionOpt.isPresent()) {
            ChatSession session = sessionOpt.get();
            session.setMessageCount(chatMessageMapper.countBySessionId(sessionId));
            session.setLastMessageAt(LocalDateTime.now());
            session.setUpdatedAt(LocalDateTime.now());
            chatSessionMapper.update(session);
        }
    }

    /**
     * 更新会话标题
     */
    public void updateSessionTitle(String sessionId, String title) {
        Optional<ChatSession> sessionOpt = chatSessionMapper.findById(sessionId);
        if (sessionOpt.isPresent()) {
            ChatSession session = sessionOpt.get();
            session.setTitle(title);
            session.setUpdatedAt(LocalDateTime.now());
            chatSessionMapper.update(session);
            log.info("会话标题已更新: sessionId={}, title={}", sessionId, title);
        }
    }
}
