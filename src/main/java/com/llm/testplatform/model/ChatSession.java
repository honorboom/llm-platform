package com.llm.testplatform.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * 对话会话实体
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ChatSession {
    private String id;
    private String projectId;
    private String title; // 会话标题
    private String description; // 会话描述
    private Integer messageCount; // 消息总数
    private LocalDateTime lastMessageAt; // 最后消息时间
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
