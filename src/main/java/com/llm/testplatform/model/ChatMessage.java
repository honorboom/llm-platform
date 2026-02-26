package com.llm.testplatform.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * 对话消息实体
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ChatMessage {
    private String id;
    private String sessionId;
    private String role; // user, assistant
    private String content; // 消息内容
    private String dslJson; // 如果是生成的 DSL，保存在这里
    private String runId; // 如果生成了运行，关联的运行 ID
    private String testcaseId; // 如果保存了测试用例，关联的测试用例 ID
    private LocalDateTime createdAt;
}
