package com.llm.testplatform.listener;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.llm.testplatform.mapper.ChatMessageMapper;
import com.llm.testplatform.mapper.ChatSessionMapper;
import com.llm.testplatform.model.ChatMessage;
import com.llm.testplatform.model.ChatSession;
import com.llm.testplatform.model.Run;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.*;

/**
 * 对话执行回调 - 将执行结果写回到对话历史
 * 当从对话会话触发的测试执行完成后，将结果自动添加到对话中
 */
@Component
@Slf4j
public class ChatExecutionCallback implements ExecutionCallback {

    private final ChatMessageMapper chatMessageMapper;
    private final ChatSessionMapper chatSessionMapper;
    private final ObjectMapper objectMapper;

    public ChatExecutionCallback(ChatMessageMapper chatMessageMapper,
                               ChatSessionMapper chatSessionMapper,
                               ObjectMapper objectMapper) {
        this.chatMessageMapper = chatMessageMapper;
        this.chatSessionMapper = chatSessionMapper;
        this.objectMapper = objectMapper;
    }

    @Override
    public void onExecutionComplete(String runId, Run run) {
        try {
            // 检查 Run 是否有关联的会话 ID
            if (run.getCallbackSessionId() == null || run.getCallbackSessionId().isEmpty()) {
                log.debug("运行未关联会话，跳过回调: runId={}", runId);
                return;
            }

            String sessionId = run.getCallbackSessionId();
            Optional<ChatSession> sessionOpt = chatSessionMapper.findById(sessionId);
            if (!sessionOpt.isPresent()) {
                log.warn("会话不存在，无法回调: sessionId={}", sessionId);
                return;
            }

            ChatSession session = sessionOpt.get();

            // 生成执行结果消息
            String resultMessage = formatExecutionResult(run);

            // 保存到 chat_messages 表
            ChatMessage message = ChatMessage.builder()
                    .id(UUID.randomUUID().toString())
                    .sessionId(sessionId)
                    .role("assistant")  // 系统生成的消息
                    .content(resultMessage)
                    .runId(runId)
                    .createdAt(LocalDateTime.now())
                    .build();

            chatMessageMapper.insert(message);

            // 更新会话的最后消息时间和消息数
            session.setLastMessageAt(LocalDateTime.now());
            session.setMessageCount(session.getMessageCount() != null ? session.getMessageCount() + 1 : 1);
            chatSessionMapper.update(session);

            log.info("执行结果已回写到对话: sessionId={}, runId={}, messageId={}, result={}",
                    sessionId, runId, message.getId(), run.getResult());

        } catch (Exception e) {
            log.error("执行结果回调失败: runId={}", runId, e);
        }
    }

    /**
     * 格式化执行结果为可读的消息
     */
    private String formatExecutionResult(Run run) {
        StringBuilder msg = new StringBuilder();

        msg.append("**测试执行完成**\n\n");

        // 结果状态
        String resultEmoji = Run.RunResult.PASS.equals(run.getResult()) ? "✅" : "❌";
        msg.append(resultEmoji).append(" 执行结果: **").append(run.getResult()).append("**\n\n");

        // 执行摘要
        try {
            if (run.getSummaryJson() != null && !run.getSummaryJson().isEmpty()) {
                @SuppressWarnings("unchecked")
                Map<String, Object> summary = objectMapper.readValue(run.getSummaryJson(), Map.class);

                msg.append("**执行摘要：**\n");
                msg.append("- 总步骤数: ").append(summary.get("totalSteps")).append("\n");
                msg.append("- 通过: ").append(summary.get("passedCount")).append("\n");
                msg.append("- 失败: ").append(summary.get("failedCount")).append("\n");
                msg.append("- 耗时: ").append(summary.get("totalTimeMs")).append(" ms\n");
            }
        } catch (Exception e) {
            log.debug("解析执行摘要失败", e);
            msg.append("**执行摘要：** 无法获取\n");
        }

        msg.append("\n");

        // 状态信息
        msg.append("**运行信息：**\n");
        msg.append("- 运行 ID: `").append(run.getId()).append("`\n");
        msg.append("- 状态: ").append(run.getStatus()).append("\n");
        msg.append("- 耗时: ").append(run.getDurationMs() != null ? run.getDurationMs() : "N/A").append(" ms\n");

        // 如果有错误，显示错误信息
        if (run.getError() != null && !run.getError().isEmpty()) {
            msg.append("\n**错误信息：**\n");
            msg.append("```\n").append(run.getError()).append("\n```\n");
        }

        return msg.toString();
    }
}
